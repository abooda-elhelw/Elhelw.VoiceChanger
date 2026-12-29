package com.elhelw.voicechanger;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** Minimal 16-bit mono PCM WAV writer. */
public final class Wav {

    private Wav() {}

    public static void write(File f, short[] pcm, int sampleRate) throws IOException {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            write(fos, pcm, sampleRate);
        } finally {
            fos.close();
        }
    }

    /** 44-byte WAV header for streaming: write it first with dataLen 0, then patch it. */
    public static byte[] header(int dataLen, int sampleRate) {
        byte[] h = new byte[44];
        putAscii(h, 0, "RIFF");
        putInt(h, 4, 36 + dataLen);
        putAscii(h, 8, "WAVE");
        putAscii(h, 12, "fmt ");
        putInt(h, 16, 16);
        putShort(h, 20, 1);
        putShort(h, 22, 1);
        putInt(h, 24, sampleRate);
        putInt(h, 28, sampleRate * 2);
        putShort(h, 32, 2);
        putShort(h, 34, 16);
        putAscii(h, 36, "data");
        putInt(h, 40, dataLen);
        return h;
    }

    public static void write(OutputStream os, short[] pcm, int sampleRate) throws IOException {
        int dataLen = pcm.length * 2;
        byte[] h = new byte[44];
        putAscii(h, 0, "RIFF");
        putInt(h, 4, 36 + dataLen);
        putAscii(h, 8, "WAVE");
        putAscii(h, 12, "fmt ");
        putInt(h, 16, 16);
        putShort(h, 20, 1);
        putShort(h, 22, 1);
        putInt(h, 24, sampleRate);
        putInt(h, 28, sampleRate * 2);
        putShort(h, 32, 2);
        putShort(h, 34, 16);
        putAscii(h, 36, "data");
        putInt(h, 40, dataLen);
        os.write(h);
        byte[] buf = new byte[8192];
        int bi = 0;
        for (int i = 0; i < pcm.length; i++) {
            short v = pcm[i];
            buf[bi++] = (byte) (v & 0xff);
            buf[bi++] = (byte) ((v >> 8) & 0xff);
            if (bi == buf.length) {
                os.write(buf, 0, bi);
                bi = 0;
            }
        }
        if (bi > 0) os.write(buf, 0, bi);
        os.flush();
    }

    private static void putAscii(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) b[off + i] = (byte) s.charAt(i);
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >> 8) & 0xff);
        b[off + 2] = (byte) ((v >> 16) & 0xff);
        b[off + 3] = (byte) ((v >> 24) & 0xff);
    }

    private static void putShort(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xff);
        b[off + 1] = (byte) ((v >> 8) & 0xff);
    }
}
