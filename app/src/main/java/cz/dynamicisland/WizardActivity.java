package cz.dynamicisland;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.List;

import rikka.shizuku.Shizuku;

/**
 * Průvodce prvním spuštěním: přivítání, dvě povolení, usazení kolem kamery, Shizuku (jen pro toho, kdo ji má)
 * a krátké vyzkoušení.
 * Každý krok jde přeskočit; průvodce se dá spustit znovu v záložce O aplikaci.
 */
public class WizardActivity extends Activity {

    private static final int WELCOME = 0, ACCESSIBILITY = 1, NOTIFICATIONS = 2, CALIBRATION = 3, DONE = 4,
            SHIZUKU = 5;
    private static final int[] BASIC = {WELCOME, ACCESSIBILITY, NOTIFICATIONS, CALIBRATION, DONE};
    private static final int[] WITH_SHIZUKU = {WELCOME, ACCESSIBILITY, NOTIFICATIONS, CALIBRATION, SHIZUKU, DONE};
    private static final String STATE_STEP = "step", STATE_TRIED_ACC = "tried_acc", STATE_TRIED_NOTIF = "tried_notif";

    private SharedPreferences sp;
    /** Kroky v pořadí; {@link #step} je jeden z nich, ne pořadí. */
    private int[] steps = BASIC;
    private int step = -1;
    private boolean resumed, triedAccessibility, triedNotifications;

    private ViewGroup dots, extra, content;
    private View hero, iconCircle, skip;
    private ScrollView scroll;
    private ImageView icon;
    private TextView title, body, status;
    private Button primary, secondary;
    private final OnBackInvokedCallback back = this::goBack;
    private final Shizuku.OnBinderReceivedListener shizukuReceived = () -> runOnUiThread(this::refreshShizuku);
    private final Shizuku.OnBinderDeadListener shizukuDead = () -> runOnUiThread(this::refreshShizuku);
    private final Shizuku.OnRequestPermissionResultListener shizukuPermission =
            (code, result) -> runOnUiThread(this::refreshShizuku);

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_wizard);
        sp = Prefs.sp(this);
        dots = findViewById(R.id.dots);
        extra = findViewById(R.id.extra);
        content = findViewById(R.id.content);
        scroll = findViewById(R.id.scroll);
        hero = findViewById(R.id.hero);
        iconCircle = findViewById(R.id.icon_circle);
        icon = findViewById(R.id.icon);
        title = findViewById(R.id.title);
        body = findViewById(R.id.body);
        status = findViewById(R.id.status);
        primary = findViewById(R.id.primary);
        secondary = findViewById(R.id.secondary);
        skip = findViewById(R.id.skip);
        skip.setOnClickListener(v -> finishWizard());

        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back);

        if (state != null) {
            triedAccessibility = state.getBoolean(STATE_TRIED_ACC);
            triedNotifications = state.getBoolean(STATE_TRIED_NOTIF);
        }
        showStep(state != null ? state.getInt(STATE_STEP, WELCOME) : WELCOME, false);
        try {
            Shizuku.addBinderReceivedListenerSticky(shizukuReceived);
            Shizuku.addBinderDeadListener(shizukuDead);
            Shizuku.addRequestPermissionResultListener(shizukuPermission);
        } catch (Throwable ignored) {
        }
    }

    @Override
    protected void onDestroy() {
        try {
            Shizuku.removeBinderReceivedListener(shizukuReceived);
            Shizuku.removeBinderDeadListener(shizukuDead);
            Shizuku.removeRequestPermissionResultListener(shizukuPermission);
        } catch (Throwable ignored) {
        }
        super.onDestroy();
    }

    @Override
    protected void onResume() {
        super.onResume();
        resumed = true;
        render();   // po návratu ze systémového nastavení ukáže, jestli je povoleno
        updateCalibrating();
    }

    @Override
    protected void onPause() {
        resumed = false;
        updateCalibrating();
        super.onPause();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt(STATE_STEP, step);
        out.putBoolean(STATE_TRIED_ACC, triedAccessibility);
        out.putBoolean(STATE_TRIED_NOTIF, triedNotifications);
    }

    // ------------------------------------------------------------------ kroky

    private void goBack() {
        int i = position();
        if (i > 0) showStep(steps[i - 1], true);
        else finishWizard();
    }

    private void next() {
        int i = position();
        if (i + 1 < steps.length) showStep(steps[i + 1], true);
        else finishWizard();
    }

    /** Kolikátý krok je vidět. Shizuku jde mezitím odinstalovat, pak se z jejího kroku jde na konec. */
    private int position() {
        for (int i = 0; i < steps.length; i++) if (steps[i] == step) return i;
        return steps.length - 1;
    }

    private void showStep(int s, boolean animate) {
        int before = position();
        boolean first = step < 0;
        step = s;
        render();
        boolean forward = first || position() > before;
        scroll.scrollTo(0, 0);
        if (animate) {
            content.setAlpha(0f);
            content.setTranslationX(dp(forward ? 32 : -32));
            content.animate().alpha(1f).translationX(0f).setDuration(220).start();
        }
        updateCalibrating();
    }

    private void render() {
        steps = ShizukuSupport.installed(this) ? WITH_SHIZUKU : BASIC;
        step = steps[position()];
        renderDots();
        extra.removeAllViews();
        hero.setVisibility(step == WELCOME ? View.VISIBLE : View.GONE);
        iconCircle.setVisibility(step == WELCOME ? View.GONE : View.VISIBLE);
        status.setVisibility(View.GONE);
        secondary.setVisibility(View.GONE);
        skip.setVisibility(step == DONE ? View.INVISIBLE : View.VISIBLE);

        switch (step) {
            case WELCOME:
                title.setText(R.string.wizard_welcome_title);
                body.setText(R.string.wizard_welcome_text);
                setPrimary(R.string.wizard_start, this::next);
                break;
            case ACCESSIBILITY:
                permissionStep(Permissions.accessibility(this), R.drawable.ic_accessibility,
                        R.string.wizard_acc_title, R.string.wizard_acc_text, triedAccessibility, () -> {
                            triedAccessibility = true;
                            Permissions.openAccessibility(this);
                        });
                break;
            case NOTIFICATIONS:
                permissionStep(Permissions.notifications(this), R.drawable.ic_bell,
                        R.string.wizard_notif_title, R.string.wizard_notif_text, triedNotifications, () -> {
                            triedNotifications = true;
                            Permissions.openNotifications(this);
                        });
                break;
            case CALIBRATION:
                calibrationStep();
                break;
            case SHIZUKU:
                shizukuStep();
                break;
            default:
                doneStep();
                break;
        }
    }

    private void permissionStep(boolean granted, int iconRes, int titleRes, int textRes, boolean tried,
                                Runnable open) {
        icon.setImageResource(iconRes);
        title.setText(titleRes);
        body.setText(textRes);
        status.setVisibility(View.VISIBLE);
        status.setText(granted ? R.string.wizard_granted : R.string.wizard_not_granted);
        status.setTextColor(getColor(granted ? R.color.ok : R.color.text_secondary));
        if (granted) {
            setPrimary(R.string.wizard_next, this::next);
            return;
        }
        setPrimary(R.string.wizard_open_settings, open);
        secondary.setVisibility(View.VISIBLE);
        secondary.setText(R.string.wizard_not_now);
        secondary.setOnClickListener(v -> next());
        // Teprve když to jednou nevyšlo, poradíme s „omezeným nastavením“ – napoprvé by jen mátlo.
        if (tried) {
            LinearLayout card = card();
            card.addView(text(R.string.wizard_restricted));
            Button info = button(R.string.app_info, v -> Permissions.openAppInfo(this));
            card.addView(info, topMargin(12));
            extra.addView(card);
        }
    }

    private void calibrationStep() {
        icon.setImageResource(R.drawable.ic_target);
        title.setText(R.string.wizard_cal_title);
        setPrimary(R.string.wizard_next, this::next);
        if (IslandService.get() == null) {
            body.setText(R.string.wizard_cal_no_service);
            return;
        }
        if (!sp.getBoolean(Prefs.ENABLED, true)) {
            body.setText(R.string.wizard_cal_off);
            return;
        }
        body.setText(R.string.wizard_cal_text);
        setPrimary(R.string.wizard_cal_ok, this::next);
        LinearLayout card = card();
        List<Runnable> resets = Rows.addCalibrationSliders(this, sp, card, false);
        card.addView(button(R.string.reset, v -> Rows.resetCalibration(sp, resets)), topMargin(12));
        extra.addView(card);

        // Telefon, na kterém jsme ostrůvek ještě nezkoušeli: ať může snadno poslat údaje.
        Device device = Device.detect();
        if (!device.tested) {
            LinearLayout help = card();
            help.addView(text(getString(R.string.cal_untested, device.name)));
            help.addView(button(R.string.report_share, v -> startActivity(Device.shareReport(this))), topMargin(12));
            extra.addView(help, topMargin(12));
        }
    }

    /** Kdo má Shizuku, rozhodne se tady, jestli ji ostrůvek smí používat. Zapnutí se hned i dokončí. */
    private void shizukuStep() {
        icon.setImageResource(R.drawable.ic_bolt);
        title.setText(R.string.wizard_shizuku_title);
        body.setText(R.string.wizard_shizuku_text);
        LinearLayout card = card();
        card.addView(text(ShizukuSupport.extras(this)));
        extra.addView(card);
        secondary.setVisibility(View.VISIBLE);
        if (!sp.getBoolean(Prefs.USE_SHIZUKU, false)) {
            setPrimary(R.string.wizard_shizuku_on, () -> useShizuku(true));
            secondary.setText(R.string.wizard_not_now);
            secondary.setOnClickListener(v -> next());
            return;
        }
        secondary.setText(R.string.wizard_shizuku_later);
        secondary.setOnClickListener(v -> next());
        int state = ShizukuSupport.state(this), say;
        switch (state) {
            case ShizukuSupport.READY:
                say = R.string.wizard_shizuku_enabled;
                setPrimary(R.string.wizard_next, this::next);
                secondary.setText(R.string.wizard_shizuku_off);
                secondary.setOnClickListener(v -> useShizuku(false));
                break;
            case ShizukuSupport.NO_PERMISSION:
                boolean denied = ShizukuSupport.deniedForever();
                say = denied ? R.string.shizuku_denied : R.string.shizuku_no_permission;
                if (denied) setPrimary(R.string.shizuku_open, () -> ShizukuSupport.open(this));
                else setPrimary(R.string.shizuku_allow, ShizukuSupport::requestPermission);
                break;
            case ShizukuSupport.PREPARING:
                say = R.string.shizuku_preparing;
                setPrimary(R.string.wizard_next, this::next);
                ShizukuSupport.grantAsync(this, this::refreshShizuku);
                break;
            case ShizukuSupport.GRANT_FAILED:
                say = R.string.shizuku_failed;
                setPrimary(R.string.shizuku_retry, () -> ShizukuSupport.grantAsync(this, this::refreshShizuku));
                break;
            default:
                say = R.string.shizuku_not_running;
                setPrimary(R.string.shizuku_open, () -> ShizukuSupport.open(this));
        }
        status.setVisibility(View.VISIBLE);
        status.setGravity(Gravity.CENTER_HORIZONTAL);
        status.setText(say);
        status.setTextColor(getColor(state == ShizukuSupport.READY ? R.color.ok
                : state == ShizukuSupport.GRANT_FAILED ? R.color.error : R.color.text_secondary));
    }

    private void useShizuku(boolean on) {
        sp.edit().putBoolean(Prefs.USE_SHIZUKU, on).apply();
        // Služba to udělá taky; tady pro případ, že zrovna neběží (vypnutí musí vrátit systém).
        ShizukuSupport.apply(this, Prefs.load(this), IslandService.get() != null);
        if (on) ShizukuSupport.ensureAccessibility(this);
        ShizukuSupport.syncOtpAsync(this, this::refreshShizuku);
        render();
    }

    private void refreshShizuku() {
        if (!isDestroyed() && step == SHIZUKU) render();
    }

    private void doneStep() {
        icon.setImageResource(R.drawable.ic_check);
        title.setText(R.string.wizard_done_title);
        body.setText(Permissions.all(this) ? R.string.wizard_done_text : R.string.wizard_done_missing);
        setPrimary(R.string.wizard_finish, this::finishWizard);
        // Samsung a další umí aplikace uspávat – doporučíme běh na pozadí bez omezení.
        if (Device.strictBattery() && !Permissions.background(this)) {
            LinearLayout card = card();
            card.addView(text(R.string.wizard_battery));
            card.addView(button(R.string.wizard_battery_button, v -> Permissions.requestBackground(this)),
                    topMargin(12));
            extra.addView(card, topMargin(0));
        }
        IslandService s = IslandService.get();
        if (s != null && sp.getBoolean(Prefs.ENABLED, true)) addTryButtons();
        if (!ShizukuSupport.installed(this)) {
            Button what = new Button(this, null, 0, R.style.LinkButton);
            what.setText(R.string.wizard_shizuku_link);
            what.setGravity(Gravity.CENTER);
            what.setMinHeight(dp(48));
            what.setOnClickListener(v -> ShizukuSupport.explain(this));
            extra.addView(what, topMargin(extra.getChildCount() > 0 ? 16 : 0));
        }
    }

    private void addTryButtons() {
        TextView label = text(R.string.wizard_try);
        label.setGravity(Gravity.CENTER_HORIZONTAL);
        extra.addView(label, topMargin(extra.getChildCount() > 0 ? 20 : 0));
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button music = button(R.string.test_media, v -> {
            IslandService svc = IslandService.get();
            if (svc != null) svc.testMedia();
        });
        Button notif = button(R.string.test_notification, v -> {
            IslandService svc = IslandService.get();
            if (svc != null) svc.testNotification();
        });
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        row.addView(music, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        half2.setMarginStart(dp(8));
        row.addView(notif, half2);
        extra.addView(row, topMargin(12));
    }

    private void finishWizard() {
        sp.edit().putBoolean(Prefs.ONBOARDING_DONE, true).apply();
        finish();
    }

    /** Kalibrační zvýraznění ostrůvku jen v kroku „Sedí ostrůvek kolem kamery?“. */
    private void updateCalibrating() {
        IslandService s = IslandService.get();
        if (s != null) s.setCalibrating(resumed && step == CALIBRATION);
    }

    // ------------------------------------------------------------------ pomocné

    private void renderDots() {
        int at = position();
        while (dots.getChildCount() < steps.length) dots.addView(new View(this));
        while (dots.getChildCount() > steps.length) dots.removeViewAt(0);
        for (int i = 0; i < steps.length; i++) {
            View dot = dots.getChildAt(i);
            boolean on = i == at;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(on ? 24 : 8), dp(8));
            lp.setMarginEnd(dp(6));
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(on || i < at ? R.drawable.bg_step_dot_active : R.drawable.bg_step_dot);
            dot.setAlpha(i < at ? 0.5f : 1f);
        }
        dots.setContentDescription(getString(R.string.wizard_step, at + 1, steps.length));
    }

    private void setPrimary(int text, Runnable action) {
        primary.setText(text);
        primary.setOnClickListener(v -> action.run());
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this, null, 0, R.style.Card);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        return card;
    }

    private TextView text(int res) {
        return text(getString(res));
    }

    private TextView text(CharSequence s) {
        TextView t = new TextView(this, null, 0, R.style.RowSubtitle);
        t.setText(s);
        t.setLineSpacing(dp(2), 1f);
        return t;
    }

    private Button button(int text, View.OnClickListener click) {
        Button b = new Button(this, null, 0, R.style.TonalButton);
        b.setText(text);
        b.setOnClickListener(click);
        return b;
    }

    private LinearLayout.LayoutParams topMargin(int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(dp);
        return lp;
    }

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
