package cz.dynamicisland;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.util.Linkify;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Celý připnutý obsah v okně nad aktuální aplikací: fotka, text s klikacími odkazy
 * a tlačítka Kopírovat a Odepnout. Otevírá se klepnutím na rozbalený špendlík v ostrůvku.
 */
public class PinActivity extends Activity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Pin pin = Pin.load(this);
        if (pin == null) {
            finish();
            return;
        }
        int pad = Ui.dp(this, 24);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);

        Bitmap bmp = pin.loadImage(this, 1600);
        if (bmp != null) {
            ImageView img = new ImageView(this);
            img.setImageBitmap(bmp);
            img.setAdjustViewBounds(true);
            img.setMaxHeight(Math.round(getResources().getDisplayMetrics().heightPixels * 0.55f));
            img.setContentDescription(getString(R.string.pin_photo));
            Ui.round(img, Ui.dp(this, 16));
            box.addView(img, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        if (!TextUtils.isEmpty(pin.text)) {
            TextView tv = new TextView(this);
            tv.setText(pin.text);
            tv.setTextSize(16);
            tv.setTextIsSelectable(true);
            Linkify.addLinks(tv, Linkify.WEB_URLS | Linkify.PHONE_NUMBERS | Linkify.EMAIL_ADDRESSES);
            tv.setPadding(0, bmp != null ? Ui.dp(this, 16) : 0, 0, 0);
            box.addView(tv);
        }
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);

        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle(!TextUtils.isEmpty(pin.subject) ? pin.subject : getString(R.string.pin_title))
                .setView(scroll)
                .setNeutralButton(R.string.pin_unpin, (d, w) -> {
                    Pin.clear(this);
                    Toast.makeText(this, R.string.pin_unpinned, Toast.LENGTH_SHORT).show();
                });
        if (!TextUtils.isEmpty(pin.text)) {
            b.setPositiveButton(R.string.pin_copy, (d, w) -> copy(pin.text));
            b.setNegativeButton(R.string.pin_close, null);
        } else {
            b.setPositiveButton(R.string.pin_close, null);
        }
        AlertDialog dialog = b.create();
        dialog.setOnDismissListener(d -> finish());
        dialog.show();
    }

    private void copy(String text) {
        ClipboardManager cm = getSystemService(ClipboardManager.class);
        if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(getString(R.string.pin_title), text));
    }

    /** Otevře okno se špendlíkem (i ze služby ostrůvku). */
    static Intent intent(android.content.Context c) {
        return new Intent(c, PinActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK
                        | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    static Intent view(Uri uri) {
        return new Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }
}
