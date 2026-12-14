package com.programmersbox.kmpuiviews.translation.bergamot;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * CI smoke test for the Bergamot JNI library (run by scripts/ci/bergamot_smoke.py as a single-file source launch).
 * Same package, class and native signatures as the app's Kotlin `object BergamotNative`.
 *
 * Usage: java BergamotNative.java <library> <yaml config>
 */
public final class BergamotNative {
    static native long loadModel(String yamlConfig);

    static native String translate(long handle, String text);

    static native void freeModel(long handle);

    public static void main(String[] args) throws Exception {
        System.load(Path.of(args[0]).toAbsolutePath().toString());
        String config = Files.readString(Path.of(args[1]), StandardCharsets.UTF_8);

        long handle = loadModel(config);
        String result = translate(handle, "彼は静かに剣を抜いた。");
        System.out.println(result);
        freeModel(handle);
        freeModel(handle); // Already freed: no-op.
        freeModel(0);

        expectIllegalState("translate with handle 0", () -> translate(0, "x"));
        expectIllegalState("loadModel with a missing model", () -> loadModel("models: [\"/nope\"]"));
        System.out.println("bad-input-ok");
    }

    private static void expectIllegalState(String what, Runnable call) {
        try {
            call.run();
        } catch (IllegalStateException e) {
            System.out.println(what + " threw: " + e.getMessage());
            return;
        }
        System.out.println(what + " did not throw IllegalStateException");
        System.exit(1);
    }
}
