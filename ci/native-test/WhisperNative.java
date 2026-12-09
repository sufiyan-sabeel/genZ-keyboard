package com.genz.keyboard.voiceflow;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Host-side smoke test for the JNI bridge.
 *
 * It declares the same native methods, in the same package, as the Kotlin object, so the symbols
 * exported by whisper_jni.cpp resolve exactly as they will on Android. Run on a desktop JVM it
 * proves three things the Kotlin compile cannot: the bridge links, the model loads, and whisper
 * actually produces text from a WAV file.
 */
public final class WhisperNative {

    public static native long init(String path, int threads);

    public static native String transcribe(long ctx, float[] pcm, String language);

    public static native void free(long ctx);

    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        String model = args[1];
        String wav = args[2];

        long ctx = init(model, 4);
        if (ctx == 0L) {
            System.out.println("RESULT: INIT_FAILED");
            System.exit(2);
        }
        float[] pcm = readWav(new File(wav));
        System.out.println("SAMPLES: " + pcm.length + " (" + (pcm.length / 16000.0) + " s at 16 kHz)");

        long started = System.currentTimeMillis();
        String text = transcribe(ctx, pcm, "en");
        long elapsed = System.currentTimeMillis() - started;
        free(ctx);

        System.out.println("TRANSCRIPT: " + text);
        System.out.println("TIME_MS: " + elapsed);

        if (text == null || text.trim().isEmpty()) {
            System.out.println("RESULT: EMPTY_TRANSCRIPT");
            System.exit(3);
        }
        if (!text.toLowerCase().contains("country")) {
            System.out.println("RESULT: UNEXPECTED_TEXT");
            System.exit(4);
        }
        System.out.println("RESULT: OK");
    }

    /** Minimal RIFF reader for 16-bit PCM mono WAV, which is what AudioCapture produces. */
    private static float[] readWav(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            byte[] header = new byte[12];
            in.readFully(header);
            if (header[0] != 'R' || header[1] != 'I' || header[2] != 'F' || header[3] != 'F') {
                throw new IOException("not a RIFF file");
            }
            int channels = 1;
            int bits = 16;
            long dataAt = -1;
            long dataLen = 0;
            while (in.getFilePointer() + 8 <= in.length()) {
                byte[] id = new byte[4];
                byte[] sizeBytes = new byte[4];
                in.readFully(id);
                in.readFully(sizeBytes);
                long size = (sizeBytes[0] & 0xFFL) | ((sizeBytes[1] & 0xFFL) << 8)
                        | ((sizeBytes[2] & 0xFFL) << 16) | ((sizeBytes[3] & 0xFFL) << 24);
                String chunk = new String(id, "US-ASCII");
                if ("fmt ".equals(chunk)) {
                    byte[] fmt = new byte[(int) Math.min(size, 16)];
                    in.readFully(fmt);
                    channels = (fmt[2] & 0xFF) | ((fmt[3] & 0xFF) << 8);
                    bits = (fmt[14] & 0xFF) | ((fmt[15] & 0xFF) << 8);
                    in.seek(in.getFilePointer() + size - fmt.length);
                } else if ("data".equals(chunk)) {
                    dataAt = in.getFilePointer();
                    dataLen = size;
                    break;
                } else {
                    in.seek(in.getFilePointer() + size + (size % 2));
                }
            }
            if (dataAt < 0) throw new IOException("no data chunk");
            if (bits != 16) throw new IOException("expected 16-bit PCM, got " + bits);

            byte[] raw = new byte[(int) dataLen];
            in.seek(dataAt);
            in.readFully(raw);
            int frames = raw.length / 2;
            float[] out = new float[frames / Math.max(channels, 1)];
            int frame = 0;
            for (int i = 0; i + 1 < raw.length; i += 2) {
                short s = (short) ((raw[i] & 0xFF) | (raw[i + 1] << 8));
                if (frame % channels == 0) out[frame / channels] = s / 32768f;
                frame++;
            }
            return out;
        }
    }
}
