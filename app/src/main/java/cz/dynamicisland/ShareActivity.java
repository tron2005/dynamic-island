package cz.dynamicisland;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Cíl tlačítka Sdílet („Připnout do ostrůvku“): převezme text, odkaz nebo fotku, uloží je jako špendlík
 * a hned se zavře. Bez vlastního okna – uživatel zůstane v aplikaci, ze které sdílel.
 */
public class ShareActivity extends Activity {
    private static final String TAG = "DynamicIsland";
    /** Fotka se zmenší, ať zabírá málo místa a rychle se načte. */
    private static final int IMAGE_MAX_PX = 1600;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        if (in == null || !Intent.ACTION_SEND.equals(in.getAction())) {
            finish();
            return;
        }
        CharSequence cs = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
        String text = cs != null ? cs.toString().trim() : null;
        String subject = in.getStringExtra(Intent.EXTRA_SUBJECT);
        if (TextUtils.isEmpty(subject)) subject = in.getStringExtra(Intent.EXTRA_TITLE);
        // Předmět, který jen opakuje text (časté u odkazů), nepotřebujeme.
        if (subject != null && (subject.isBlank() || subject.trim().equals(text))) subject = null;
        String type = in.getType();
        Uri stream = in.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
        boolean image = stream != null && type != null && type.startsWith("image/");
        String source = sourcePackage();

        if (!image) {
            if (TextUtils.isEmpty(text)) {
                done(false);
                return;
            }
            Pin.save(this, text, subject, source, false);
            done(true);
            return;
        }
        // Fotku načíst mimo hlavní vlákno; okno se zavře, až bude uložená.
        final String t = text, s = subject;
        new Thread(() -> {
            boolean ok = saveImage(stream);
            new Handler(Looper.getMainLooper()).post(() -> {
                if (ok) Pin.save(this, t, s, source, true);
                done(ok);
            });
        }, "pin-image").start();
    }

    private boolean saveImage(Uri uri) {
        try {
            Bitmap bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), uri),
                    (decoder, info, src) -> {
                        int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                        int longer = Math.max(w, h);
                        if (longer > IMAGE_MAX_PX) {
                            float k = IMAGE_MAX_PX / (float) longer;
                            decoder.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
                        }
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                    });
            // Napřed vedle, pak přejmenovat: když se uložení nepovede, zůstane předchozí připnutá fotka celá.
            File tmp = File.createTempFile("pin", ".jpg", getCacheDir());
            boolean ok;
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                ok = bmp.compress(Bitmap.CompressFormat.JPEG, 88, out);
            }
            bmp.recycle();
            ok = ok && tmp.renameTo(Pin.imageFile(this));
            if (!ok) tmp.delete();
            return ok;
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "Fotku nejde připnout", e);
            return false;
        }
    }

    /** Aplikace, ze které se sdílelo (když ji Android prozradí). */
    private String sourcePackage() {
        Uri ref = getReferrer();
        if (ref == null || !"android-app".equals(ref.getScheme())) return null;
        String pkg = ref.getHost();
        if (pkg == null || pkg.equals(getPackageName()) || pkg.equals("android")
                || pkg.contains("intentresolver") || pkg.contains("systemui")) {
            return null;
        }
        return pkg;
    }

    private void done(boolean ok) {
        if (ok) {
            Toast.makeText(this, IslandService.get() != null ? R.string.pin_done : R.string.pin_done_off,
                    Toast.LENGTH_SHORT).show();
        } else {
            Toast.makeText(this, R.string.pin_failed, Toast.LENGTH_SHORT).show();
        }
        finish();
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
    }
}
