// JNI shim around bergamot-translator for com.programmersbox.kmpuiviews.translation.bergamot.BergamotNative.
//
//   static native long   loadModel(String yamlConfig)
//   static native String translate(long handle, String text)
//   static native void   freeModel(long handle)
//
// Every entry point turns C++ exceptions (and marian's ABORTs, which throw once setThrowExceptionOnAbort is on)
// into java.lang.IllegalStateException, so bad input never takes the JVM down.
// Strings cross as UTF-16 (GetStringChars/NewString): JNI's "UTF" functions use modified UTF-8, which breaks emoji.

#include <jni.h>

#include <cstdint>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <unordered_set>
#include <vector>

#include "common/logging.h"
#include "translator/parser.h"
#include "translator/response.h"
#include "translator/response_options.h"
#include "translator/service.h"
#include "translator/translation_model.h"

namespace {

using marian::bergamot::BlockingService;
using marian::bergamot::Response;
using marian::bergamot::ResponseOptions;
using marian::bergamot::TranslationModel;
using ModelPtr = std::shared_ptr<TranslationModel>;

// One process-wide service, created on first load and never destroyed: a JNI library is never unloaded, and running
// its destructor during JVM exit ends in std::terminate. BlockingService is not thread-safe: translations are serialized.
std::mutex serviceMutex;
BlockingService *service = nullptr;

// Live handles. A handle is a heap pointer to a shared_ptr, checked against this set before use.
std::mutex handlesMutex;
std::unordered_set<ModelPtr *> handles;


// UTF-16 -> UTF-8. Unpaired surrogates become U+FFFD.
std::string toUtf8(JNIEnv *env, jstring value) {
  if (value == nullptr) throw std::invalid_argument("null string");
  const jsize length = env->GetStringLength(value);
  const jchar *chars = env->GetStringChars(value, nullptr);
  if (chars == nullptr) throw std::runtime_error("GetStringChars failed");
  struct Release {
    JNIEnv *env;
    jstring value;
    const jchar *chars;
    ~Release() { env->ReleaseStringChars(value, chars); }
  } release{env, value, chars};
  std::string out;
  out.reserve(static_cast<size_t>(length) * 3);
  for (jsize i = 0; i < length; ++i) {
    uint32_t cp = chars[i];
    if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < length && chars[i + 1] >= 0xDC00 && chars[i + 1] <= 0xDFFF) {
      cp = 0x10000 + ((cp - 0xD800) << 10) + (chars[i + 1] - 0xDC00);
      ++i;
    } else if (cp >= 0xD800 && cp <= 0xDFFF) {
      cp = 0xFFFD;
    }
    if (cp < 0x80) {
      out.push_back(static_cast<char>(cp));
    } else if (cp < 0x800) {
      out.push_back(static_cast<char>(0xC0 | (cp >> 6)));
      out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else if (cp < 0x10000) {
      out.push_back(static_cast<char>(0xE0 | (cp >> 12)));
      out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    } else {
      out.push_back(static_cast<char>(0xF0 | (cp >> 18)));
      out.push_back(static_cast<char>(0x80 | ((cp >> 12) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | ((cp >> 6) & 0x3F)));
      out.push_back(static_cast<char>(0x80 | (cp & 0x3F)));
    }
  }
  return out;
}

// UTF-8 -> UTF-16 Java string. Invalid sequences become U+FFFD.
jstring toJava(JNIEnv *env, const std::string &utf8) {
  std::vector<jchar> out;
  out.reserve(utf8.size());
  const auto *s = reinterpret_cast<const unsigned char *>(utf8.data());
  const size_t n = utf8.size();
  size_t i = 0;
  while (i < n) {
    const unsigned char c = s[i];
    uint32_t cp;
    size_t extra;
    if (c < 0x80) {
      cp = c;
      extra = 0;
    } else if ((c & 0xE0) == 0xC0) {
      cp = c & 0x1F;
      extra = 1;
    } else if ((c & 0xF0) == 0xE0) {
      cp = c & 0x0F;
      extra = 2;
    } else if ((c & 0xF8) == 0xF0) {
      cp = c & 0x07;
      extra = 3;
    } else {
      out.push_back(0xFFFD);
      ++i;
      continue;
    }
    bool valid = true;
    for (size_t k = 1; k <= extra; ++k) {
      if (i + k >= n || (s[i + k] & 0xC0) != 0x80) {
        valid = false;
        break;
      }
      cp = (cp << 6) | (s[i + k] & 0x3F);
    }
    static const uint32_t minimum[] = {0, 0x80, 0x800, 0x10000};
    if (!valid || cp < minimum[extra] || cp > 0x10FFFF || (cp >= 0xD800 && cp <= 0xDFFF)) {
      out.push_back(0xFFFD);
      ++i;
      continue;
    }
    i += extra + 1;
    if (cp >= 0x10000) {
      cp -= 0x10000;
      out.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
      out.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
    } else {
      out.push_back(static_cast<jchar>(cp));
    }
  }
  return env->NewString(out.data(), static_cast<jsize>(out.size()));
}

// ThrowNew takes modified UTF-8, but e.what() is standard UTF-8 (it can hold a model path like "models dir ü"):
// build the message with toJava and call the IllegalStateException(String) constructor instead.
void throwIllegalState(JNIEnv *env, const char *message) {
  if (env->ExceptionCheck()) return;  // A Java exception is already pending.
  jclass cls = env->FindClass("java/lang/IllegalStateException");
  if (cls == nullptr) return;
  jmethodID init = env->GetMethodID(cls, "<init>", "(Ljava/lang/String;)V");
  if (init == nullptr) return;
  jstring text = nullptr;
  try {
    text = toJava(env, message);
  } catch (...) {
  }
  if (text == nullptr) {
    env->ExceptionClear();
    env->ThrowNew(cls, "Native error");
    return;
  }
  auto exception = static_cast<jthrowable>(env->NewObject(cls, init, text));
  if (exception != nullptr) env->Throw(exception);
}

ModelPtr findModel(jlong handle) {
  auto *ptr = reinterpret_cast<ModelPtr *>(static_cast<intptr_t>(handle));
  std::lock_guard<std::mutex> lock(handlesMutex);
  if (ptr == nullptr || handles.count(ptr) == 0) throw std::invalid_argument("Unknown model handle");
  return *ptr;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_programmersbox_kmpuiviews_translation_bergamot_BergamotNative_loadModel(
    JNIEnv *env, jclass, jstring yamlConfig) {
  try {
    marian::setThrowExceptionOnAbort(true);
    const std::string yaml = toUtf8(env, yamlConfig);
    {
      std::lock_guard<std::mutex> lock(serviceMutex);
      if (!service) {
        BlockingService::Config config;
        config.cacheSize = 0;
        config.logger.level = "off";
        service = new BlockingService(config);
      }
    }
    // As translator_cli.cpp does from a file: parse the YAML into marian options, then build the model.
    auto options = marian::bergamot::parseOptionsFromString(yaml, /*validate=*/false);
    auto model = std::make_shared<TranslationModel>(options, /*replicas=*/1);
    auto *handle = new ModelPtr(std::move(model));
    {
      std::lock_guard<std::mutex> lock(handlesMutex);
      handles.insert(handle);
    }
    return static_cast<jlong>(reinterpret_cast<intptr_t>(handle));
  } catch (const std::exception &e) {
    throwIllegalState(env, e.what());
  } catch (...) {
    throwIllegalState(env, "Unknown native error");
  }
  return 0;
}

JNIEXPORT jstring JNICALL Java_com_programmersbox_kmpuiviews_translation_bergamot_BergamotNative_translate(
    JNIEnv *env, jclass, jlong handle, jstring text) {
  try {
    ModelPtr model = findModel(handle);
    std::string source = toUtf8(env, text);
    std::vector<std::string> sources;
    sources.push_back(std::move(source));
    ResponseOptions responseOptions;  // HTML off, no alignments or scores.
    std::vector<ResponseOptions> options{responseOptions};
    std::vector<Response> responses;
    {
      std::lock_guard<std::mutex> lock(serviceMutex);
      if (!service) throw std::runtime_error("No model loaded");
      responses = service->translateMultiple(model, std::move(sources), options);
    }
    if (responses.empty()) throw std::runtime_error("No translation returned");
    return toJava(env, responses.front().target.text);
  } catch (const std::exception &e) {
    throwIllegalState(env, e.what());
  } catch (...) {
    throwIllegalState(env, "Unknown native error");
  }
  return nullptr;
}

JNIEXPORT void JNICALL Java_com_programmersbox_kmpuiviews_translation_bergamot_BergamotNative_freeModel(JNIEnv *env,
                                                                                                         jclass,
                                                                                                         jlong handle) {
  try {
    auto *ptr = reinterpret_cast<ModelPtr *>(static_cast<intptr_t>(handle));
    {
      std::lock_guard<std::mutex> lock(handlesMutex);
      if (ptr == nullptr || handles.erase(ptr) == 0) return;  // 0 or unknown handle: no-op.
    }
    // An in-flight translate holds its own reference, so the model outlives it.
    delete ptr;
  } catch (const std::exception &e) {
    throwIllegalState(env, e.what());
  } catch (...) {
    throwIllegalState(env, "Unknown native error");
  }
}

}  // extern "C"
