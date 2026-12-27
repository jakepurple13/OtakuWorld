package com.programmersbox.animeworldtv.ui;

import io.github.alexzhirkevich.qrose.matrix.Matrix2D;
import io.github.alexzhirkevich.qrose.matrix.qr.QrErrorCorrection;
import io.github.alexzhirkevich.qrose.matrix.qr.QrMaskPattern;
import io.github.alexzhirkevich.qrose.matrix.qr.internals.QRCode;

/**
 * The modules of a QR code. From 930 bytes on, qrose itself makes every code as big as they get, with 177 modules in a row,
 * which are too small for a camera. Its class that takes a size is internal, so only Java can use it.
 */
final class QrModules {
    /**
     * Has 125 modules in a row and holds 1,465 bytes. Versions 25 and 26 are big enough for 1,200 letters too, but the
     * reader in the tests, zxing, misses them in most pictures.
     */
    private static final int BIGGEST_VERSION = 27;

    private QrModules() {
    }

    /** @throws IllegalArgumentException if the text is too long */
    static Matrix2D of(String text) {
        int version = Math.min(QRCode.typeForDataAndECL(text, QrErrorCorrection.L), BIGGEST_VERSION);
        return new QRCode(text, QrErrorCorrection.L).encode(version, QrMaskPattern.PATTERN000);
    }
}
