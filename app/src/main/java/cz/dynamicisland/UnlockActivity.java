package cz.dynamicisland;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.KeyguardManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;

/**
 * Neviditelný mezikrok na zamčené obrazovce: požádá o odemknutí (otisk prstu, kód) a teprve pak
 * otevře aplikaci. Bez něj by se aplikace spustila schovaná za zámkem a nebylo by nic vidět.
 * Akce bez okna (pauza, další skladba…) jdou dál přímo, bez odemykání.
 */
public class UnlockActivity extends Activity {
    private static final String TAG = "DynamicIsland";
    private static final String EXTRA_PENDING = "pending";
    private static final String EXTRA_TARGET = "target";
    private static final String EXTRA_CANCEL = "cancel";
    private static final String EXTRA_EXPAND = "expand";

    static Intent forPending(Context c, PendingIntent pi) {
        return base(c).putExtra(EXTRA_PENDING, pi);
    }

    /** Oznámení ze spořiče: po odemčení otevřít a teprve pak ho z lišty odebrat ({@code cancelKey}, může být null). */
    static Intent forNotification(Context c, PendingIntent pi, String cancelKey) {
        return forPending(c, pi).putExtra(EXTRA_CANCEL, cancelKey);
    }

    /** Živá aktivita na zamčeném telefonu: po odemčení ji v ostrůvku rozbalit. */
    static Intent forLive(Context c, String key) {
        return base(c).putExtra(EXTRA_EXPAND, key);
    }

    static Intent forIntent(Context c, Intent target) {
        return base(c).putExtra(EXTRA_TARGET, target);
    }

    private static Intent base(Context c) {
        return new Intent(c, UnlockActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_NO_ANIMATION | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {          // obnovené po otočení apod. – žádost už běží nebo skončila
            close();
            return;
        }
        KeyguardManager km = getSystemService(KeyguardManager.class);
        if (km == null || !km.isKeyguardLocked()) {
            proceed();
            return;
        }
        km.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
            @Override
            public void onDismissSucceeded() {
                proceed();
            }

            @Override
            public void onDismissCancelled() {
                close();
            }

            @Override
            public void onDismissError() {
                close();
            }
        });
    }

    private void proceed() {
        try {
            PendingIntent pi = getIntent().getParcelableExtra(EXTRA_PENDING, PendingIntent.class);
            Intent target = getIntent().getParcelableExtra(EXTRA_TARGET, Intent.class);
            if (pi != null) {
                ActivityOptions o = ActivityOptions.makeBasic();
                o.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED);
                pi.send(this, 0, null, null, null, null, o.toBundle());
                NotificationListener.cancel(getIntent().getStringExtra(EXTRA_CANCEL));
            } else if (target != null) {
                startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            String live = getIntent().getStringExtra(EXTRA_EXPAND);
            IslandService s = IslandService.get();
            if (live != null && s != null) s.expandLive(live);
        } catch (PendingIntent.CanceledException | RuntimeException e) {
            Log.w(TAG, "Po odemknutí nejde aplikaci otevřít", e);
        }
        close();
    }

    private void close() {
        finish();
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0);
    }
}
