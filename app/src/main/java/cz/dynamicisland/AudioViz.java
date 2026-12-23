package cz.dynamicisland;

import android.media.audiofx.Visualizer;
import android.os.SystemClock;
import android.util.Log;

/**
 * Vizualizér podle skutečné hudby (Přehrávač → Podle skutečné hudby). Android dává ostrůvku spektrum
 * zvuku, který telefon právě přehrává – výstup do reproduktoru nebo sluchátek, ne mikrofon. Povolení
 * k mikrofonu k tomu Android vyžaduje i tak. Nic se nenahrává, neukládá ani neposílá: zhruba 20× za
 * vteřinu se jen spočítá, jak silná jsou jednotlivá pásma (basy … výšky), a podle toho se hýbou sloupce.
 *
 * Běží jen tehdy, když je hudba vidět v ostrůvku a hraje. Když Android data nedá (nebo je ticho),
 * sloupce se hýbou jako dřív, naslepo v rytmu přehrávání.
 */
final class AudioViz {
    private AudioViz() {}

    private static final String TAG = "DynamicIsland";
    static final int BANDS = 16;
    private static final float LOW_HZ = 45f, HIGH_HZ = 14000f;
    /** Po kolika ms ticha se přejde zpátky na animaci naslepo. */
    private static final long SILENCE_MS = 1500;
    private static final long RETRY_MS = 30_000;

    private static Visualizer visualizer;
    private static final float[] bands = new float[BANDS];
    private static final float[] raw = new float[BANDS];
    private static int[] edges;
    private static int edgesFor;
    private static float peak = 0.3f;
    private static long lastSound, failedAt, frames;
    private static String lastError;

    /** Spustí snímání; false, když to Android nedovolil (zkusí se zase za chvíli). */
    static boolean start() {
        if (visualizer != null) return true;
        long now = SystemClock.elapsedRealtime();
        if (failedAt != 0 && now - failedAt < RETRY_MS) return false;
        Visualizer v = null;
        try {
            v = new Visualizer(0);   // 0 = všechno, co telefon právě přehrává
            v.setEnabled(false);
            int[] range = Visualizer.getCaptureSizeRange();
            v.setCaptureSize(Math.max(range[0], Math.min(1024, range[1])));
            int rate = Math.min(Visualizer.getMaxCaptureRate(), 20_000);
            v.setDataCaptureListener(new Visualizer.OnDataCaptureListener() {
                @Override
                public void onWaveFormDataCapture(Visualizer vis, byte[] waveform, int samplingRate) {
                }

                @Override
                public void onFftDataCapture(Visualizer vis, byte[] fft, int samplingRate) {
                    onFft(fft, samplingRate);
                }
            }, rate, false, true);
            if (v.setEnabled(true) != Visualizer.SUCCESS) throw new IllegalStateException("nelze zapnout");
            visualizer = v;
            failedAt = 0;
            lastError = null;
            Log.i(TAG, "Vizualizér: snímá skutečnou hudbu");
            return true;
        } catch (RuntimeException e) {
            if (v != null) v.release();
            failedAt = now;
            lastError = e.getMessage();
            Log.w(TAG, "Vizualizér: Android nedal zvuk (" + e.getMessage() + ")");
            return false;
        }
    }

    static void stop() {
        Visualizer v = visualizer;
        if (v == null) return;
        visualizer = null;
        try {
            v.setEnabled(false);
        } catch (RuntimeException ignored) {
        }
        v.release();
        lastSound = 0;
        java.util.Arrays.fill(bands, 0f);
    }

    /** Po změně povolení nebo volby: zkusit to hned, ne až za půl minuty. */
    static void resetRetry() {
        failedAt = 0;
    }

    private static void onFft(byte[] fft, int samplingRateMilliHz) {
        int size = fft.length;          // počet vzorků; užitečných frekvencí je polovina
        int bins = size / 2;
        if (bins < BANDS + 2) return;
        float binHz = samplingRateMilliHz / 1000f / size;
        if (edges == null || edgesFor != size * 31 + samplingRateMilliHz) {
            edges = new int[BANDS + 1];
            float high = Math.min(HIGH_HZ, binHz * (bins - 1));
            int prev = 0;
            for (int b = 0; b <= BANDS; b++) {
                float f = (float) (LOW_HZ * Math.pow(high / LOW_HZ, b / (double) BANDS));
                int k = Math.max(1, Math.min(bins - 1, Math.round(f / binHz)));
                if (k <= prev) k = Math.min(bins - 1, prev + 1);
                edges[b] = k;
                prev = k;
            }
            edgesFor = size * 31 + samplingRateMilliHz;
        }
        float loudest = 0f;
        for (int b = 0; b < BANDS; b++) {
            float m = 0f;
            for (int k = edges[b]; k < Math.max(edges[b] + 1, edges[b + 1]); k++) {
                float re = fft[2 * k], im = fft[2 * k + 1];
                m = Math.max(m, re * re + im * im);
            }
            // Logaritmicky (jako ucho) a výšky trochu přidat – v hudbě bývají slabší.
            float v = (float) (Math.log10(1 + Math.sqrt(m)) / Math.log10(129)) * (1f + 0.45f * b / BANDS);
            raw[b] = v;
            loudest = Math.max(loudest, v);
        }
        // Samo se přizpůsobí hlasitosti: nejsilnější pásmo za poslední chvíli je „plný sloupec“.
        peak = Math.max(loudest, peak * 0.993f);
        float norm = Math.max(0.3f, peak);
        for (int b = 0; b < BANDS; b++) {
            bands[b] = Math.max(0f, Math.min(1f, (raw[b] / norm - 0.12f) / 0.88f));
        }
        frames++;
        if (loudest > 0.06f) lastSound = SystemClock.uptimeMillis();
    }

    /**
     * Pásma rozdělená do {@code out.length} sloupců (0–1). False, když teď nic nehraje nahlas nebo
     * snímání neběží – sloupce se pak hýbou naslepo.
     */
    static boolean read(float[] out) {
        if (visualizer == null || SystemClock.uptimeMillis() - lastSound > SILENCE_MS) return false;
        int n = out.length;
        for (int i = 0; i < n; i++) {
            int from = i * BANDS / n, to = Math.max(from + 1, (i + 1) * BANDS / n);
            float m = 0f;
            for (int b = from; b < to; b++) m = Math.max(m, bands[b]);
            out[i] = m;
        }
        return true;
    }

    /** Řádek do Diagnostiky. */
    static String debugState() {
        long quiet = lastSound == 0 ? -1 : (SystemClock.uptimeMillis() - lastSound) / 1000;
        return "vizualizér: " + (visualizer != null ? "snímá, snímků=" + frames + ", zvuk před " + quiet + " s"
                : failedAt != 0 ? "nedostal zvuk (" + lastError + ")" : "neběží");
    }
}
