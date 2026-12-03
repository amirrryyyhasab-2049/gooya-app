package app.gooya.tts.tts;

import java.nio.charset.StandardCharsets;

/**
 * توکن Sec-MS-GEC نسخهٔ ۲ (از اکتبر ۲۰۲۶ مایکروسافت فقط همین را می‌پذیرد؛ توکن نسخهٔ ۱ خطای ۴۰۳ می‌دهد).
 * پورت جاوا از edge-tts 7.3.1 (drm.py) و راستی‌آزمایی‌شده با توکن ضبط‌شده از خود مرورگر Edge.
 * خروجی: «۱۶ هگز CS64» + «-» + «۶۴ هگز SHA-256».
 */
final class SecMsGec {

    private static final long WIN_EPOCH = 11644473600L;
    private static final String TRUSTED_CLIENT_TOKEN = "6A5AA1D4EAFF4E9FB37E23D68491D6F4";

    private static final int[] SHA256_INITIAL = {
            0x6A09E667, 0xBB67AE85, 0x3C6EF372, 0xA54FF53A, 0x510E527F, 0x9B05688C, 0x1F83D9AB, 0x5BE0CD19};
    private static final int[] SHA256_STATE = {
            0xFD9FBEA2, 0x91243CE7, 0xBE499094, 0xCD2E1E0A, 0x6C006F49, 0x04BD35AB, 0xFEB0A7E4, 0x03EFFBD2};
    private static final int[] SHA256_SCHEDULE = {
            0xEB24BF9E, 0x1558691F, 0xA0C09EE2, 0x0CFA32BA, 0xA622EE8C, 0xD1DD9491, 0xC0DD25A0,
            0xF9E70AB6, 0xF0C31573, 0x7058CE4E, 0x7188E606, 0x00E5AB33, 0xD258B060, 0x72766564};
    private static final int[] K = {
            0x428A2F98, 0x71374491, 0xB5C0FBCF, 0xE9B5DBA5, 0x3956C25B, 0x59F111F1, 0x923F82A4, 0xAB1C5ED5,
            0xD807AA98, 0x12835B01, 0x243185BE, 0x550C7DC3, 0x72BE5D74, 0x80DEB1FE, 0x9BDC06A7, 0xC19BF174,
            0xE49B69C1, 0xEFBE4786, 0x0FC19DC6, 0x240CA1CC, 0x2DE92C6F, 0x4A7484AA, 0x5CB0A9DC, 0x76F988DA,
            0x983E5152, 0xA831C66D, 0xB00327C8, 0xBF597FC7, 0xC6E00BF3, 0xD5A79147, 0x06CA6351, 0x14292967,
            0x27B70A85, 0x2E1B2138, 0x4D2C6DFC, 0x53380D13, 0x650A7354, 0x766A0ABB, 0x81C2C92E, 0x92722C85,
            0xA2BFE8A1, 0xA81A664B, 0xC24B8B70, 0xC76C51A3, 0xD192E819, 0xD6990624, 0xF40E3585, 0x106AA070,
            0x19A4C116, 0x1E376C08, 0x2748774C, 0x34B0BCB5, 0x391C0CB3, 0x4ED8AA4A, 0x5B9CCA4F, 0x682E6FF3,
            0x748F82EE, 0x78A5636F, 0x84C87814, 0x8CC70208, 0x90BEFFFA, 0xA4506CEB, 0xBEF9A3F7, 0xC67178F2};
    private static final int ADJUSTMENT = 0xC9DC06A7;
    private static final int SIGMA0_ADJ = 0x059C0B80;
    private static final int SIGMA1_ADJ = 0x000B92C0;

    private static final int[][] CS64_COEFF = {
            {0xE82E91B1, 0xB32700D0}, {0x44DE24C6, 0x88DFF51D}, {0x3BEB65BC, 0x29514038},
            {0xC89C5933, 0xB328CBDF}, {0x8D1EC211, 0xD405B4D5}, {0x314EF5D5, 0x26E55F3C},
            {0xE92491B1, 0x607801C6}, {0xF0A5B9D5, 0x82B2C1FB}, {0x06064CF3, 0xFA51A3DA},
            {0xDA79FA60, 0x207CC464}, {0xBED20560, 0x3C3C74F3}, {0x89F9C9F8, 0xD2D14B61},
            {0x35FA38C6, 0xBB04A2C1}, {0xCB49E3C6, 0xC5626167}};
    private static final int CS64_FACTOR = 0x82893933;
    private static final int CS64_ADJ0 = 0xF2F90B1A;
    private static final int CS64_ADJ1 = 0x0B1A0000;

    private SecMsGec() {}

    /** توکن برای زمان یونیکس (ثانیه) — اصلاح اختلاف ساعت را فراخواننده انجام می‌دهد. */
    static String generate(long unixSeconds) {
        long ticks = unixSeconds + WIN_EPOCH;
        ticks -= ticks % 300;
        ticks *= 10_000_000L;
        byte[] data = (ticks + TRUSTED_CLIENT_TOKEN).getBytes(StandardCharsets.US_ASCII);
        byte[] digest = sha256Digest(data);
        int[] cs = cs64(data, digest);
        return hexLe(cs[0]) + hexLe(cs[1]) + "-" + hexBytes(digest);
    }

    // ---------------------------------------------------------------- SHA-256 (نسخهٔ اصلاح‌شده)

    private static int sigma0(int x) { return Integer.rotateRight(x, 7) ^ Integer.rotateRight(x, 18) ^ (x >>> 3); }
    private static int sigma1(int x) { return Integer.rotateRight(x, 17) ^ Integer.rotateRight(x, 19) ^ (x >>> 10); }

    private static void expand(int[] w, int from) {
        for (int i = from; i < 64; i++) {
            w[i] = sigma1(w[i - 2]) + w[i - 7] + sigma0(w[i - 15]) + w[i - 16];
        }
    }

    private static int[] rounds(int[] state, int[] w, int first, int[] k) {
        int a = state[0], b = state[1], c = state[2], d = state[3], e = state[4], f = state[5], g = state[6], h = state[7];
        for (int i = first; i < 64; i++) {
            int t1 = h + (Integer.rotateRight(e, 6) ^ Integer.rotateRight(e, 11) ^ Integer.rotateRight(e, 25))
                    + (g ^ (e & (f ^ g))) + k[i] + w[i];
            int t2 = (Integer.rotateRight(a, 2) ^ Integer.rotateRight(a, 13) ^ Integer.rotateRight(a, 22))
                    + ((a & b) | (c & (a | b)));
            h = g; g = f; f = e; e = d + t1; d = c; c = b; b = a; a = t1 + t2;
        }
        return new int[]{a, b, c, d, e, f, g, h};
    }

    private static int[] sha256Init(byte[] first7) {
        int[] w = new int[64];
        w[14] = ((first7[0] & 0xFF) << 16) | ((first7[1] & 0xFF) << 8) | (first7[2] & 0xFF);
        w[15] = ((first7[3] & 0xFF) << 24) | ((first7[4] & 0xFF) << 16) | ((first7[5] & 0xFF) << 8) | (first7[6] & 0xFF);
        for (int index = 16; index < 30; index++) {
            int value = SHA256_SCHEDULE[index - 16];
            if (index - 2 >= 14) value += (index == 16) ? (sigma1(w[index - 2]) ^ SIGMA1_ADJ) : sigma1(w[index - 2]);
            if (index - 7 >= 14) value += w[index - 7];
            if (index - 15 >= 14) value += (index == 29) ? (sigma0(w[index - 15]) ^ SIGMA0_ADJ) : sigma0(w[index - 15]);
            w[index] = value;
        }
        w[30] = sigma1(w[28]) + w[23] + sigma0(w[15]) + w[14] + ADJUSTMENT - K[14];
        expand(w, 31);
        int[] blockK = K.clone();
        blockK[14] = ADJUSTMENT;
        int[] working = rounds(SHA256_STATE, w, 14, blockK);
        int[] out = new int[8];
        for (int i = 0; i < 8; i++) out[i] = SHA256_INITIAL[i] + working[i];
        return out;
    }

    private static byte[] sha256Digest(byte[] data) {
        int length = 57 + data.length;
        int padLen = Math.floorMod(55 - length, 64);
        int restLen = data.length - 7;
        byte[] padded = new byte[restLen + 1 + padLen + 8];
        System.arraycopy(data, 7, padded, 0, restLen);
        padded[restLen] = (byte) 0x80;
        long bits = (long) length * 8L;
        for (int i = 0; i < 8; i++) padded[padded.length - 1 - i] = (byte) (bits >>> (8 * i));
        int[] state = sha256Init(java.util.Arrays.copyOf(data, 7));
        for (int off = 0; off < padded.length; off += 64) {
            int[] w = new int[64];
            for (int i = 0; i < 16; i++) {
                int p = off + i * 4;
                w[i] = ((padded[p] & 0xFF) << 24) | ((padded[p + 1] & 0xFF) << 16) | ((padded[p + 2] & 0xFF) << 8) | (padded[p + 3] & 0xFF);
            }
            expand(w, 16);
            int[] working = rounds(state, w, 0, K);
            for (int i = 0; i < 8; i++) state[i] += working[i];
        }
        byte[] out = new byte[32];
        for (int i = 0; i < 8; i++) {
            out[i * 4] = (byte) (state[i] >>> 24);
            out[i * 4 + 1] = (byte) (state[i] >>> 16);
            out[i * 4 + 2] = (byte) (state[i] >>> 8);
            out[i * 4 + 3] = (byte) state[i];
        }
        return out;
    }

    // ---------------------------------------------------------------- CS64

    private static int rol16(int v) { return (v << 16) | (v >>> 16); }

    private static int leInt(byte[] b, int p) {
        return (b[p] & 0xFF) | ((b[p + 1] & 0xFF) << 8) | ((b[p + 2] & 0xFF) << 16) | ((b[p + 3] & 0xFF) << 24);
    }

    private static int[] cs64(byte[] data, byte[] digest) {
        int keyA = leInt(digest, 0) | 1;
        int keyB = leInt(digest, 4) | 1;
        int[] factors = {keyA * CS64_FACTOR, keyB * CS64_FACTOR};

        int padded = 1 + data.length;
        int nWords = (padded + 3) / 4;
        if (nWords % 2 != 0) nWords++;
        byte[] buf = new byte[nWords * 4];
        System.arraycopy(data, 0, buf, 1, data.length);

        int total = CS64_COEFF.length + nWords;
        int[] terms = new int[total];
        int[] offsets = new int[total];
        for (int i = 0; i < CS64_COEFF.length; i++) {
            terms[i] = CS64_COEFF[i][0] * factors[i % 2];
            offsets[i] = CS64_COEFF[i][1];
        }
        for (int i = 0; i < nWords; i++) {
            int word = leInt(buf, i * 4);
            int term = word * ((i % 2 == 0) ? keyA : keyB);
            int offset = rol16(word) * ((i % 2 == 0) ? 0xEF0569FB : 0xC31713DB);
            if (i == 0) {
                term += CS64_ADJ0 * factors[0];
                offset += CS64_ADJ1;
            }
            terms[CS64_COEFF.length + i] = term;
            offsets[CS64_COEFF.length + i] = offset;
        }

        int swapAcc = 0, swapLast = 0, state = 0, acc = 0;
        for (int i = 0; i < total; i += 2) {
            int x = terms[i], y = terms[i + 1];
            int t = rol16(offsets[i] + x);
            int q = t * 0x76F50F34;
            swapAcc += rol16(q) * 0xC3EFEA97 + q;
            t = rol16(offsets[i + 1] + y);
            q = t * 0x1881CE3C;
            swapLast = rol16(q) * 0x35BD1EC9 + q;
            swapAcc += swapLast;

            state = state * keyA + x;
            state = rol16(state) * 0xCF98B111;
            state = rol16(state) * 0x87085B9F;
            state = rol16(state) * 0x12CEB96D;
            state = rol16(state) * 0x257E1D83;
            acc += state;
            t = state * keyB + y;
            t = rol16(t) * 0xA27416F5;
            t = rol16(t) * 0xD38396FF;
            state = rol16(rol16(t) * 0x7C932B89) * 0xBFA49F69;
            acc += state;
        }
        return new int[]{swapLast ^ state, swapAcc ^ acc};
    }

    // ---------------------------------------------------------------- hex

    private static String hexLe(int v) {
        StringBuilder sb = new StringBuilder(8);
        for (int i = 0; i < 4; i++) sb.append(String.format("%02X", (v >>> (8 * i)) & 0xFF));
        return sb.toString();
    }

    private static String hexBytes(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02X", x & 0xFF));
        return sb.toString();
    }
}
