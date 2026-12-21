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

/**
 * Průvodce prvním spuštěním: přivítání, dvě povolení, usazení kolem kamery a krátké vyzkoušení.
 * Každý krok jde přeskočit; průvodce se dá spustit znovu v záložce O aplikaci.
 */
public class WizardActivity extends Activity {

    private static final int WELCOME = 0, ACCESSIBILITY = 1, NOTIFICATIONS = 2, CALIBRATION = 3, DONE = 4;
    private static final int STEPS = 5;
    private static final String STATE_STEP = "step", STATE_TRIED_ACC = "tried_acc", STATE_TRIED_NOTIF = "tried_notif";

    private SharedPreferences sp;
    private int step = -1;
    private boolean resumed, triedAccessibility, triedNotifications;

    private ViewGroup dots, extra, content;
    private View hero, iconCircle, skip;
    private ScrollView scroll;
    private ImageView icon;
    private TextView title, body, status;
    private Button primary, secondary;
    private final OnBackInvokedCallback back = this::goBack;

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

        for (int i = 0; i < STEPS; i++) dots.addView(new View(this));
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, back);

        if (state != null) {
            triedAccessibility = state.getBoolean(STATE_TRIED_ACC);
            triedNotifications = state.getBoolean(STATE_TRIED_NOTIF);
        }
        showStep(state != null ? state.getInt(STATE_STEP, WELCOME) : WELCOME, false);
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
        if (step > WELCOME) showStep(step - 1, true);
        else finishWizard();
    }

    private void next() {
        if (step + 1 < STEPS) showStep(step + 1, true);
        else finishWizard();
    }

    private void showStep(int s, boolean animate) {
        boolean forward = s > step;
        step = Math.max(WELCOME, Math.min(DONE, s));
        render();
        scroll.scrollTo(0, 0);
        if (animate) {
            content.setAlpha(0f);
            content.setTranslationX(dp(forward ? 32 : -32));
            content.animate().alpha(1f).translationX(0f).setDuration(220).start();
        }
        updateCalibrating();
    }

    private void render() {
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
        if (s == null || !sp.getBoolean(Prefs.ENABLED, true)) return;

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
        for (int i = 0; i < STEPS; i++) {
            View dot = dots.getChildAt(i);
            boolean on = i == step;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(on ? 24 : 8), dp(8));
            lp.setMarginEnd(dp(6));
            dot.setLayoutParams(lp);
            dot.setBackgroundResource(on || i < step ? R.drawable.bg_step_dot_active : R.drawable.bg_step_dot);
            dot.setAlpha(i < step ? 0.5f : 1f);
        }
        dots.setContentDescription(getString(R.string.wizard_step, step + 1, STEPS));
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
