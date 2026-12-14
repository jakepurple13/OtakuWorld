#!/usr/bin/env python3
"""Smoke test for a Bergamot JNI library: load it from a JVM and translate ja -> en.

Usage: python3 -I scripts/ci/bergamot_smoke.py <path-to-library>

Downloads Firefox's latest desktop ja->en model (major version <= 2) into a temp folder whose name has a space and
a non-ASCII letter, checks every file's sha256, writes the same YAML config the app writes, and runs
scripts/ci/bergamot-smoke/.../BergamotNative.java against the library. Passes when the JVM exits 0 and the output
contains "sword". On Windows it also fails if the DLL depends on a non-system C/C++ runtime.
Standard library only.
"""
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import time
import urllib.request

RECORDS_URL = "https://firefox.settings.services.mozilla.com/v1/buckets/main/collections/translations-models/records"
ATTACHMENTS_URL = "https://firefox-settings-attachments.cdn.mozilla.net/"
JAVA_SOURCE = os.path.join(
    os.path.dirname(os.path.abspath(__file__)),
    "bergamot-smoke", "com", "programmersbox", "kmpuiviews", "translation", "bergamot", "BergamotNative.java",
)
FORBIDDEN_DLLS = re.compile(r"(?i)^(vcruntime|msvcp|vcomp|libstdc\+\+|libgcc|libwinpthread|libgomp)")


def fail(message):
    print("FAIL: " + message)
    sys.exit(1)


def fetch(url):
    request = urllib.request.Request(url, headers={"User-Agent": "bergamot-jni-smoke"})
    with urllib.request.urlopen(request, timeout=120) as response:
        return response.read()


def version_key(version):
    return tuple(int(part) for part in version.split("."))


def pick_records(records):
    def desktop(record):
        expression = record.get("filter_expression") or ""
        return "env.appinfo.OS == 'Android'" not in expression and "env.channel ==" not in expression

    candidates = [
        r for r in records
        if r.get("fromLang") == "ja" and r.get("toLang") == "en" and desktop(r)
        and version_key(r["version"])[0] <= 2
    ]
    if not candidates:
        fail("no ja->en desktop model records")
    best = max(version_key(r["version"]) for r in candidates)
    chosen = [r for r in candidates if version_key(r["version"]) == best]
    print("ja->en model version " + ".".join(map(str, best)) + ": " + ", ".join(r["fileType"] for r in chosen))
    return chosen


def quote(path):
    return '"' + path.replace("\\", "\\\\").replace('"', '\\"') + '"'


def config_yaml(files):
    """Same keys and values as the app's bergamotConfigYaml."""
    src_vocab = files.get("srcvocab") or files["vocab"]
    trg_vocab = files.get("trgvocab") or files["vocab"]
    lines = [
        "models: [" + quote(files["model"]) + "]",
        "vocabs: [" + quote(src_vocab) + ", " + quote(trg_vocab) + "]",
    ]
    if "lex" in files:
        lines.append("shortlist: [" + quote(files["lex"]) + ", false]")
    lines += [
        "beam-size: 1",
        "normalize: 1.0",
        "word-penalty: 0",
        "max-length-break: 128",
        "mini-batch-words: 1024",
        "workspace: 128",
        "max-length-factor: 2.0",
        "skip-cost: true",
        "quiet: true",
        "quiet-translation: true",
        "gemm-precision: int8shiftAlphaAll",
        "alignment: soft",
    ]
    return "\n".join(lines) + "\n"


def check_windows_dependencies(library):
    output = subprocess.run(["dumpbin", "/dependents", library], capture_output=True, text=True, check=True).stdout
    print(output)
    dlls = [line.strip() for line in output.splitlines() if line.strip().lower().endswith(".dll")]
    dlls = [d for d in dlls if os.path.basename(d).lower() != os.path.basename(library).lower()]
    bad = [d for d in dlls if FORBIDDEN_DLLS.match(d)]
    if bad:
        fail("library depends on non-system runtime DLLs: " + ", ".join(bad))
    print("dependencies ok: " + ", ".join(dlls))


def main():
    # Windows consoles default to cp1252, which can't print the JVM's output (non-ASCII paths, U+FFFD).
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")
    if len(sys.argv) != 2:
        fail("usage: bergamot_smoke.py <path-to-library>")
    library = os.path.abspath(sys.argv[1])
    if not os.path.isfile(library):
        fail("no such library: " + library)
    print("library: " + library + " (" + str(os.path.getsize(library)) + " bytes)")

    if sys.platform == "win32":
        check_windows_dependencies(library)

    records = json.loads(fetch(RECORDS_URL))["data"]
    chosen = pick_records(records)

    root = tempfile.mkdtemp()
    try:
        models_dir = os.path.join(root, "models dir ü")
        os.mkdir(models_dir)
        files = {}
        for record in chosen:
            attachment = record["attachment"]
            data = fetch(ATTACHMENTS_URL + attachment["location"])
            digest = hashlib.sha256(data).hexdigest()
            if digest != attachment["hash"]:
                fail(attachment["filename"] + ": sha256 " + digest + " != " + attachment["hash"])
            path = os.path.join(models_dir, attachment["filename"])
            with open(path, "wb") as f:
                f.write(data)
            files[record["fileType"]] = path
        config = os.path.join(models_dir, "config.yml")
        with open(config, "w", encoding="utf-8") as f:
            f.write(config_yaml(files))

        start = time.monotonic()
        try:
            result = subprocess.run(
                ["java", JAVA_SOURCE, library, config],
                capture_output=True, timeout=120,
            )
        except subprocess.TimeoutExpired:
            fail("java timed out after 120 s")
        elapsed_ms = int((time.monotonic() - start) * 1000)
        stdout = result.stdout.decode("utf-8", errors="replace")
        stderr = result.stderr.decode("utf-8", errors="replace")
        print("--- stdout ---\n" + stdout)
        print("--- stderr ---\n" + stderr)
        print("exit code " + str(result.returncode) + ", " + str(elapsed_ms) + " ms")
        if result.returncode != 0:
            fail("java exited with " + str(result.returncode))
        if "sword" not in stdout.lower():
            fail('translation does not contain "sword"')
        if "bad-input-ok" not in stdout:
            fail("bad-input checks did not finish")
        print("PASS")
    finally:
        shutil.rmtree(root, ignore_errors=True)


if __name__ == "__main__":
    main()
