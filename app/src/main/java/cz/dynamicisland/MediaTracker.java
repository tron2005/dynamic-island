package cz.dynamicisland;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sleduje všechny aktivní mediální relace (Spotify, YouTube Music, podcasty…) a vybírá tu,
 * která právě hraje. Vyžaduje přístup k oznámením (NotificationListener).
 */
final class MediaTracker implements MediaSessionManager.OnActiveSessionsChangedListener {

    interface Listener {
        void onMediaChanged(MediaInfo info);
    }

    private final Context ctx;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MediaSessionManager msm;
    private final ComponentName component;
    private final LinkedHashMap<MediaSession.Token, Tracked> tracked = new LinkedHashMap<>();
    private final Map<String, Object[]> appCache = new HashMap<>();
    /** Ikony vlastních tlačítek podle „balíček/id“, ať se při každé změně stavu nenačítají znovu. */
    private final Map<String, Drawable> iconCache = new HashMap<>();
    private MediaController current;
    private boolean started;
    private Bitmap accentSource;
    private int accent = Color.WHITE;

    private final class Tracked extends MediaController.Callback {
        final MediaController controller;

        Tracked(MediaController c) {
            controller = c;
        }

        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            pick();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            if (isCurrent(controller)) publish();
        }

        @Override
        public void onSessionDestroyed() {
            Tracked t = tracked.remove(controller.getSessionToken());
            if (t != null) controller.unregisterCallback(t);
            pick();
        }
    }

    MediaTracker(Context ctx, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;
        this.msm = ctx.getSystemService(MediaSessionManager.class);
        this.component = new ComponentName(ctx, NotificationListener.class);
    }

    /** @return false, pokud ještě není povolen přístup k oznámením. */
    boolean start() {
        if (started) return true;
        try {
            msm.addOnActiveSessionsChangedListener(this, component, handler);
            started = true;
            onActiveSessionsChanged(msm.getActiveSessions(component));
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }

    boolean isStarted() {
        return started;
    }

    void stop() {
        if (started) {
            try {
                msm.removeOnActiveSessionsChangedListener(this);
            } catch (RuntimeException ignored) {
            }
        }
        for (Tracked t : tracked.values()) t.controller.unregisterCallback(t);
        tracked.clear();
        current = null;
        started = false;
    }

    @Override
    public void onActiveSessionsChanged(List<MediaController> controllers) {
        LinkedHashMap<MediaSession.Token, Tracked> next = new LinkedHashMap<>();
        if (controllers != null) {
            for (MediaController c : controllers) {
                MediaSession.Token token = c.getSessionToken();
                Tracked t = tracked.remove(token);
                if (t == null) {
                    t = new Tracked(c);
                    c.registerCallback(t, handler);
                }
                next.put(token, t);
            }
        }
        for (Iterator<Tracked> it = tracked.values().iterator(); it.hasNext(); ) {
            Tracked t = it.next();
            t.controller.unregisterCallback(t);
            it.remove();
        }
        tracked.putAll(next);
        pick();
    }

    private boolean isCurrent(MediaController c) {
        return current != null && current.getSessionToken().equals(c.getSessionToken());
    }

    /** Přednost má hrající relace (v pořadí priority systému), jinak zůstane poslední. */
    private void pick() {
        MediaController best = null;
        for (Tracked t : tracked.values()) {
            PlaybackState ps = t.controller.getPlaybackState();
            if (ps != null && isPlayingState(ps.getState())) {
                best = t.controller;
                break;
            }
        }
        if (best == null && current != null && tracked.containsKey(current.getSessionToken())) {
            best = current;
        }
        current = best;
        publish();
    }

    private void publish() {
        listener.onMediaChanged(current == null ? null : build(current));
    }

    static boolean isPlayingState(int s) {
        return s == PlaybackState.STATE_PLAYING
                || s == PlaybackState.STATE_BUFFERING
                || s == PlaybackState.STATE_CONNECTING
                || s == PlaybackState.STATE_FAST_FORWARDING
                || s == PlaybackState.STATE_REWINDING
                || s == PlaybackState.STATE_SKIPPING_TO_NEXT
                || s == PlaybackState.STATE_SKIPPING_TO_PREVIOUS
                || s == PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM;
    }

    private MediaInfo build(MediaController c) {
        MediaInfo i = new MediaInfo();
        i.controller = c;
        i.packageName = c.getPackageName();
        i.sessionActivity = c.getSessionActivity();

        Object[] app = appCache.get(i.packageName);
        if (app == null) {
            PackageManager pm = ctx.getPackageManager();
            CharSequence label = i.packageName;
            Drawable icon = null;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(i.packageName, 0);
                label = pm.getApplicationLabel(ai);
                icon = pm.getApplicationIcon(ai);
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            app = new Object[]{label, icon};
            appCache.put(i.packageName, app);
        }
        i.appName = (CharSequence) app[0];
        i.appIcon = (Drawable) app[1];

        MediaMetadata md = c.getMetadata();
        if (md != null) {
            i.title = first(md.getText(MediaMetadata.METADATA_KEY_TITLE),
                    md.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            i.artist = first(md.getText(MediaMetadata.METADATA_KEY_ARTIST),
                    md.getText(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                    md.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
            i.art = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
            if (i.art == null) i.art = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
            if (i.art == null) i.art = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
            i.duration = md.getLong(MediaMetadata.METADATA_KEY_DURATION);
        }
        PlaybackState ps = c.getPlaybackState();
        if (ps != null) {
            i.playing = isPlayingState(ps.getState());
            i.position = ps.getPosition();
            i.positionUpdateTime = ps.getLastPositionUpdateTime();
            i.speed = ps.getPlaybackSpeed() == 0f ? 1f : ps.getPlaybackSpeed();
            i.canSeek = (ps.getActions() & PlaybackState.ACTION_SEEK_TO) != 0;
            List<PlaybackState.CustomAction> custom = ps.getCustomActions();
            if (custom != null) {
                for (PlaybackState.CustomAction ca : custom) {
                    Drawable icon = customIcon(i.packageName, ca.getIcon());
                    if (icon == null) continue;
                    MediaInfo.Custom mc = new MediaInfo.Custom();
                    mc.name = ca.getName();
                    mc.icon = icon;
                    String action = ca.getAction();
                    android.os.Bundle extras = ca.getExtras();
                    mc.run = () -> {
                        try {
                            c.getTransportControls().sendCustomAction(action, extras);
                        } catch (RuntimeException ignored) {
                        }
                    };
                    i.custom.add(mc);
                }
            }
        }
        if (i.art != accentSource) {
            accentSource = i.art;
            accent = accentFrom(i.art);
        }
        i.accent = accent;
        return i;
    }

    /** Ikona vlastního tlačítka z prostředků hudební aplikace. */
    private Drawable customIcon(String pkg, int res) {
        if (res == 0) return null;
        String key = pkg + "/" + res;
        if (iconCache.containsKey(key)) return iconCache.get(key);
        Drawable d = null;
        try {
            d = ctx.getPackageManager().getResourcesForApplication(pkg).getDrawable(res, null);
        } catch (PackageManager.NameNotFoundException | RuntimeException ignored) {
        }
        if (iconCache.size() > 64) iconCache.clear();
        iconCache.put(key, d);
        return d;
    }

    private static CharSequence first(CharSequence... values) {
        for (CharSequence v : values) if (!TextUtils.isEmpty(v)) return v;
        return null;
    }

    /** Nejsytější dostatečně světlá barva obalu – pro ekvalizér. */
    static int accentFrom(Bitmap src) {
        if (src == null) return Color.WHITE;
        try {
            Bitmap b = src.getConfig() == Bitmap.Config.HARDWARE ? src.copy(Bitmap.Config.ARGB_8888, false) : src;
            Bitmap s = Bitmap.createScaledBitmap(b, 24, 24, true);
            float[] hsv = new float[3];
            float best = -1f;
            int bestColor = Color.WHITE;
            for (int y = 0; y < s.getHeight(); y++) {
                for (int x = 0; x < s.getWidth(); x++) {
                    int c = s.getPixel(x, y);
                    Color.colorToHSV(c, hsv);
                    float score = hsv[1] * (hsv[2] < 0.3f ? 0.1f : hsv[2]);
                    if (score > best) {
                        best = score;
                        bestColor = c;
                    }
                }
            }
            Color.colorToHSV(bestColor, hsv);
            if (hsv[1] < 0.18f) return Color.WHITE;
            hsv[1] = Math.min(hsv[1], 0.8f);
            hsv[2] = Math.max(hsv[2], 0.88f);
            return Color.HSVToColor(hsv);
        } catch (Throwable t) {
            return Color.WHITE;
        }
    }
}
