package com.programmersbox.kmpuiviews.translation.bergamot

import com.programmersbox.kmpuiviews.translation.TranslationUnavailable
import io.ktor.client.HttpClient
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Runs Bergamot (Marian) translation on desktop through the downloaded JNI library. */
interface BergamotRuntime {
    /** A pinned library exists for this OS, or `BERGAMOT_JNI_LIB` is set. */
    val isSupported: Boolean

    /** Pinned download size; null when unsupported. */
    val libraryBytes: Long?

    /** The library was loaded into this process in this run (a loaded file can't be freed until restart). */
    val isLoaded: Boolean

    /** The installed library is the pinned one (or an override is set). */
    suspend fun isInstalled(): Boolean

    /** [isInstalled] as it changes: on install, uninstall, and when a damaged library is deleted. */
    val installed: StateFlow<Boolean>

    /** Downloads and verifies the pinned library; no-op if installed. */
    suspend fun install(onBytes: (done: Long, total: Long) -> Unit)
    suspend fun uninstall()
    suspend fun translate(text: String, model: BergamotModelFiles): String

    /** Frees that direction's loaded model, if loaded. */
    suspend fun release(directionKey: String)
}

/**
 * One Bergamot model: the int8 model, the optional shortlist, and the vocabs (same file twice for a shared vocab).
 * [key] names the direction (e.g. `ja-en`); loaded models are cached by it.
 */
data class BergamotModelFiles(val key: String, val model: File, val lex: File?, val srcVocab: File, val trgVocab: File)

/** A pinned JNI library published as a release asset by the bergamot-jni workflow. */
data class BergamotLibraryAsset(val url: String, val sha256: String, val bytes: Long)

private const val BERGAMOT_JNI_RELEASE = "https://github.com/jakepurple13/OtakuWorld/releases/download/bergamot-jni-0.1.0/"

/**
 * Pinned libraries keyed by [bergamotPlatformKey], from the `bergamot-jni-0.1.0` release (its SHA256SUMS), built from
 * mozilla/translations@8eada038fd45bbf6fa58a412b22f80c79887fabc.
 */
val pinnedBergamotLibraries: Map<String, BergamotLibraryAsset> = mapOf(
    "linux-x64" to BergamotLibraryAsset(
        BERGAMOT_JNI_RELEASE + "libbergamot_jni-linux-x64.so",
        "82f09ecb9d79c0d62b0f296083bffb0d8e409ca3ff46adb21b2a3259bb6e2293",
        12127360,
    ),
    "macos-arm64" to BergamotLibraryAsset(
        BERGAMOT_JNI_RELEASE + "libbergamot_jni-macos-arm64.dylib",
        "b563a00e7bf1913c16a09262250945c859308adebecbb820a6b46f4723f6199e",
        7507040,
    ),
    "macos-x64" to BergamotLibraryAsset(
        BERGAMOT_JNI_RELEASE + "libbergamot_jni-macos-x64.dylib",
        "199aba08f6f1748564298606152ca2da4130380af6ad187ee10f14e9d5a34ef3",
        8025936,
    ),
    "windows-x64" to BergamotLibraryAsset(
        BERGAMOT_JNI_RELEASE + "libbergamot_jni-windows-x64.dll",
        "2d89a73893b6c469c7c42095af4b22385bbb037b7151628cd3689f12dfb551e6",
        6712832,
    ),
)

/** `macos-arm64`, `macos-x64`, `windows-x64`, `linux-x64`, or null for other platforms. */
fun bergamotPlatformKey(
    osName: String = System.getProperty("os.name"),
    arch: String = System.getProperty("os.arch"),
): String? {
    val os = when {
        osName.startsWith("Mac") -> "macos"
        osName.startsWith("Windows") -> "windows"
        osName.startsWith("Linux") -> "linux"
        else -> return null
    }
    val cpu = when (arch) {
        "aarch64", "arm64" -> "arm64"
        "amd64", "x86_64" -> "x64"
        else -> return null
    }
    return "$os-$cpu".takeIf { it != "windows-arm64" && it != "linux-arm64" }
}

/**
 * Bergamot joins translated sentences with the whitespace that followed each source sentence. Japanese and Chinese
 * put none after `。`, so English output comes back glued: "quietly.Then she laughed." This adds a space where
 * `.`/`!`/`?` (plus an optional closing curly quote or bracket) after a lowercase letter or digit runs straight into
 * a capitalized word, an opening curly quote, or `(`.
 *
 * Left alone: decimals ("3.14"), abbreviations ("e.g. this", "U.S.A."), all-caps words after a dot ("Node.JS",
 * "example.COM"), and anything next to a straight `"`, which can't be told apart as opening or closing
 * (`quietly."Then` stays as is).
 */
fun spaceBetweenSentences(text: String): String = sentenceGlue.replace(text, "$1 ")

private val sentenceGlue = Regex("""(?<=[\p{Ll}\p{Nd}])([.!?]+[”’)\]]?)(?=\p{Lu}(?!\p{Lu})|[“‘(])""")

/** The Marian options Firefox uses for its Bergamot models, plus this model's files. */
internal fun bergamotConfigYaml(model: BergamotModelFiles): String = buildString {
    fun quote(file: File) = "\"" + file.absolutePath.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    appendLine("models: [${quote(model.model)}]")
    appendLine("vocabs: [${quote(model.srcVocab)}, ${quote(model.trgVocab)}]")
    model.lex?.let { appendLine("shortlist: [${quote(it)}, false]") }
    appendLine("beam-size: 1")
    appendLine("normalize: 1.0")
    appendLine("word-penalty: 0")
    appendLine("max-length-break: 128")
    appendLine("mini-batch-words: 1024")
    appendLine("workspace: 128")
    appendLine("max-length-factor: 2.0")
    appendLine("skip-cost: true")
    appendLine("quiet: true")
    appendLine("quiet-translation: true")
    appendLine("gemm-precision: int8shiftAlphaAll")
    appendLine("alignment: soft")
}

private val sha256Hex = Regex("[0-9a-f]{64}")

/**
 * Bergamot through the JNI library. The library is, in order: [libraryOverride] (env `BERGAMOT_JNI_LIB` by
 * default), or the copy of [asset] installed under [installRoot] as `bergamot_jni-<sha16>.<ext>`, with its sha in
 * `library.sha256`. A new sha gets a new file name, so a loaded (or, on Windows, locked) old file is never
 * overwritten; construction sweeps the old ones.
 *
 * The library loads on the first [translate], once, after its sha256 is checked against [asset]. Every native call is
 * serialized and runs on [io]; up to [maxLoadedModels] models stay loaded, least recently used freed first.
 *
 * [install] downloads with [client] (configure it with [installBergamotTimeouts], so a stalled socket fails and a read
 * can be cancelled); with none, it makes one per install and closes it after. Construction makes no request.
 */
class BergamotJniRuntime(
    private val installRoot: File,
    private val libraryOverride: File? = System.getenv("BERGAMOT_JNI_LIB")?.let(::File),
    private val platformKey: String? = bergamotPlatformKey(),
    private val asset: BergamotLibraryAsset? = platformKey?.let(pinnedBergamotLibraries::get),
    private val native: BergamotNativeApi = JniBergamotNative,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    maxLoadedModels: Int = 2,
    private val client: HttpClient? = null,
) : BergamotRuntime {

    private val maxLoadedModels = maxLoadedModels.coerceAtLeast(1)
    private val marker get() = File(installRoot, "library.sha256")
    private val extension = when (platformKey?.substringBefore('-')) {
        "macos" -> "dylib"
        "windows" -> "dll"
        else -> "so"
    }

    /** Guards every native call and the state below. */
    private val mutex = Mutex()
    private val installMutex = Mutex()
    @Volatile
    private var loaded = false
    private var loadFailure: TranslationUnavailable? = null
    private val models = LinkedHashMap<String, Long>(4, 0.75f, true)


    override val isSupported: Boolean get() = asset != null || libraryOverride != null

    override val libraryBytes: Long? get() = asset?.bytes

    override val isLoaded: Boolean get() = loaded

    private val _installed = MutableStateFlow(false)
    override val installed: StateFlow<Boolean> = _installed.asStateFlow()

    init {
        runCatching {
            val keep = markerSha()?.let { libraryFile(it).name }
            installRoot.listFiles()?.forEach { file ->
                if (file.name.endsWith(".part") || file.name.startsWith("bergamot_jni-") && file.name != keep) {
                    file.delete()
                }
            }
        }
        publishInstalled()
    }

    override suspend fun isInstalled(): Boolean = withContext(io) { publishInstalled() }

    override suspend fun install(onBytes: (done: Long, total: Long) -> Unit) = installMutex.withLock {
        withContext(io) {
            if (isInstalledNow()) return@withContext
            val asset = asset ?: throw BergamotDownloadError("There's no offline translator for this computer")
            installRoot.mkdirs()
            val target = libraryFile(asset.sha256)
            val part = File(installRoot, target.name + ".part")
            try {
                val sha256 = download(asset, part, onBytes)
                if (sha256 != asset.sha256) throw BergamotDownloadError("The offline translator download was damaged (checksum mismatch)")
                Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
                marker.writeText(asset.sha256)
                publishInstalled()
            } finally {
                part.delete()
            }
        }
    }

    override suspend fun uninstall(): Unit = installMutex.withLock {
        mutex.withLock {
            withContext(io) {
                while (models.isNotEmpty()) freeEldest()
                val sha = markerSha()
                marker.delete()
                // A loaded library can be locked (Windows); then the next start's sweep removes it.
                sha?.let { libraryFile(it).delete() }
                publishInstalled()
            }
        }
    }

    override suspend fun translate(text: String, model: BergamotModelFiles): String = mutex.withLock {
        withContext(io) {
            ensureLoaded()
            val handle = handleFor(model)
            ensureActive()
            spaceBetweenSentences(nativeCall { translate(handle, text) })
        }
    }

    override suspend fun release(directionKey: String) = mutex.withLock {
        withContext(io) {
            val handle = models[directionKey] ?: return@withContext
            ensureActive()
            models.remove(directionKey)
            nativeCall { freeModel(handle) }
        }
    }

    private fun isInstalledNow(): Boolean =
        libraryOverride != null || asset != null && markerSha() == asset.sha256 && libraryFile(asset.sha256).isFile

    /**
     * Reads [isInstalledNow] into [installed] and returns it. Compare-and-set: if another publish lands between the
     * disk read and the write (an uninstall racing an [isInstalled]), the disk is read again, so a stale value never wins.
     */
    private fun publishInstalled(): Boolean {
        var now = false
        _installed.update {
            now = isInstalledNow()
            now
        }
        return now
    }

    private fun markerSha(): String? = marker.takeIf { it.isFile }?.readText()?.trim()?.takeIf(sha256Hex::matches)

    private fun libraryFile(sha256: String) = File(installRoot, "bergamot_jni-${sha256.take(16)}.$extension")

    private fun CoroutineScope.ensureLoaded() {
        loadFailure?.let { throw it }
        if (loaded) return
        val library = libraryOverride ?: verifiedLibrary() ?: throw notInstalled()
        ensureActive()
        try {
            native.load(library)
        } catch (e: LinkageError) {
            throw unavailable(e)
        } catch (e: SecurityException) {
            throw unavailable(e)
        }
        loaded = true
    }

    /** Not remembered: the next [BergamotDownloads.missing] sees the library as missing and installs it again. */
    private fun notInstalled() =
        TranslationUnavailable("The offline translator isn't installed. Install it in Settings → Translation.", retryable = true)

    /**
     * The installed library, if its bytes still hash to the pinned sha256. A changed file is deleted with its marker,
     * so [isInstalled] turns false and the next install fetches it again. Hashes once per load attempt.
     */
    private fun CoroutineScope.verifiedLibrary(): File? {
        val file = markerSha()?.let(::libraryFile)?.takeIf { it.isFile } ?: return null
        val expected = asset?.sha256 ?: return file
        ensureActive()
        if (sha256Of(file) == expected) return file
        file.delete()
        marker.delete()
        publishInstalled()
        return null
    }

    private fun sha256Of(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun unavailable(e: Throwable): TranslationUnavailable {
        val reason = e.message ?: e::class.simpleName
        return TranslationUnavailable(
            "The offline translator couldn't start on this computer ($reason). Pick Ollama or Custom in Settings → Translation."
        ).also { loadFailure = it }
    }

    private fun CoroutineScope.handleFor(model: BergamotModelFiles): Long {
        models[model.key]?.let { return it }
        while (models.size >= maxLoadedModels) freeEldest()
        ensureActive()
        val handle = nativeCall { loadModel(bergamotConfigYaml(model)) }
        models[model.key] = handle
        return handle
    }

    private fun CoroutineScope.freeEldest() {
        ensureActive()
        val (key, handle) = models.entries.first()
        models.remove(key)
        nativeCall { freeModel(handle) }
    }

    /** JNI binds lazily, so a missing symbol surfaces here as a [LinkageError]: remembered like a load failure. */
    private inline fun <T> nativeCall(block: BergamotNativeApi.() -> T): T = try {
        native.block()
    } catch (e: IllegalStateException) {
        throw IOException("Offline translation failed: ${e.message}", e)
    } catch (e: LinkageError) {
        throw unavailable(e)
    }

    /** Streams [asset] into [part]; returns its sha256 as lowercase hex. Reads suspend, so cancelling stops a stalled one. */
    private suspend fun download(asset: BergamotLibraryAsset, part: File, onBytes: (Long, Long) -> Unit): String {
        val owned = if (client == null) HttpClient { installBergamotTimeouts() } else null
        try {
            return (client ?: owned!!).prepareGet(asset.url).execute { response ->
                if (!response.status.isSuccess()) {
                    throw BergamotDownloadError("Downloading the offline translator failed: HTTP ${response.status.value}")
                }
                val channel = response.bodyAsChannel()
                val digest = MessageDigest.getInstance("SHA-256")
                var written = 0L
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = channel.readAvailable(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        written += read
                        onBytes(written, asset.bytes)
                    }
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
        } finally {
            owned?.close()
        }
    }
}
