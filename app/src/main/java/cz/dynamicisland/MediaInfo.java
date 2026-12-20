package cz.dynamicisland;

import android.app.PendingIntent;
import android.graphics.Bitmap;
import android.graphics.drawable.Drawable;
import android.media.session.MediaController;
import android.os.SystemClock;

/** Snímek stavu právě hrajícího média. */
final class MediaInfo {
    String packageName;
    CharSequence appName, title, artist;
    Drawable appIcon;
    Bitmap art;
    int accent = 0xFFFFFFFF;
    boolean playing, canSeek, test;
    long duration, position, positionUpdateTime;
    float speed = 1f;
    MediaController controller;
    PendingIntent sessionActivity;

    long currentPosition() {
        long p = position;
        if (playing && positionUpdateTime > 0) {
            p += (long) ((SystemClock.elapsedRealtime() - positionUpdateTime) * speed);
        }
        if (duration > 0) p = Math.min(p, duration);
        return Math.max(0, p);
    }
}
