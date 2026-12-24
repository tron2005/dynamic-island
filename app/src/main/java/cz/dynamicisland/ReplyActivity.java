package cz.dynamicisland;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.Log;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

/**
 * Odpověď na zprávu z ostrůvku: malé okno s polem na psaní nad aplikací, ve které uživatel je.
 * Odpověď jde do aplikace stejně jako z lišty oznámení (RemoteInput), nic neprochází přes nás.
 */
public class ReplyActivity extends Activity {
    private static final String TAG = "DynamicIsland";
    private static final String EXTRA_PENDING = "pending", EXTRA_INPUT = "input", EXTRA_TITLE = "title",
            EXTRA_TEXT = "text";
    private static final String STATE_DRAFT = "draft";

    /** @param pi null = zkouška z nastavení (nic se neodešle) */
    static Intent intent(Context c, PendingIntent pi, RemoteInput input, CharSequence title, CharSequence text) {
        return new Intent(c, ReplyActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION
                        | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
                .putExtra(EXTRA_PENDING, pi)
                .putExtra(EXTRA_INPUT, input)
                .putExtra(EXTRA_TITLE, title)
                .putExtra(EXTRA_TEXT, text);
    }

    private PendingIntent pending;
    private RemoteInput input;
    private EditText field;
    private AlertDialog dialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        pending = in.getParcelableExtra(EXTRA_PENDING, PendingIntent.class);
        input = in.getParcelableExtra(EXTRA_INPUT, RemoteInput.class);
        if (input == null) {
            finish();
            return;
        }
        CharSequence title = in.getCharSequenceExtra(EXTRA_TITLE);
        CharSequence text = in.getCharSequenceExtra(EXTRA_TEXT);

        field = new EditText(this);
        field.setHint(R.string.reply_hint);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT);
        field.setMaxLines(5);
        int pad = Ui.dp(this, 24);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(pad, Ui.dp(this, 8), pad, 0);
        box.addView(field);
        // Rozepsaná odpověď přežije otočení telefonu i to, když Android okno mezitím zavře.
        if (savedInstanceState != null) {
            field.setText(savedInstanceState.getCharSequence(STATE_DRAFT));
            field.setSelection(field.length());
        }

        AlertDialog d = new AlertDialog.Builder(this)
                .setTitle(TextUtils.isEmpty(title) ? getString(R.string.reply) : getString(R.string.reply_to, title))
                .setMessage(text)
                .setView(box)
                .setPositiveButton(R.string.reply_send, (dlg, w) -> send(field.getText()))
                .setNegativeButton(R.string.backup_cancel, null)
                .create();
        d.setOnDismissListener(dlg -> close());
        field.setImeOptions(EditorInfo.IME_ACTION_SEND);
        field.setOnEditorActionListener((v, actionId, ev) -> {
            if (actionId != EditorInfo.IME_ACTION_SEND) return false;
            send(field.getText());
            d.dismiss();
            return true;
        });
        if (d.getWindow() != null) {
            d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        dialog = d;
        d.show();
        field.requestFocus();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        if (field != null) out.putCharSequence(STATE_DRAFT, field.getText().toString());
    }

    @Override
    protected void onDestroy() {
        if (dialog != null && dialog.isShowing()) {
            dialog.setOnDismissListener(null);   // okno se jen staví znovu, odpověď nekončí
            dialog.dismiss();
        }
        super.onDestroy();
    }

    private void send(CharSequence text) {
        if (TextUtils.isEmpty(text) || TextUtils.getTrimmedLength(text) == 0) return;
        if (pending == null) {
            Toast.makeText(this, R.string.reply_test_sent, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent fill = new Intent();
        Bundle results = new Bundle();
        results.putCharSequence(input.getResultKey(), text.toString().trim());
        RemoteInput.addResultsToIntent(new RemoteInput[]{input}, fill, results);
        RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT);
        try {
            ActivityOptions o = ActivityOptions.makeBasic();
            o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
            pending.send(this, 0, fill, null, null, null, o.toBundle());
            Toast.makeText(this, R.string.reply_sent, Toast.LENGTH_SHORT).show();
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            Log.w(TAG, "Odpověď nejde odeslat", e);
            Toast.makeText(this, R.string.reply_failed, Toast.LENGTH_LONG).show();
        }
    }

    private void close() {
        finish();
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
    }
}
