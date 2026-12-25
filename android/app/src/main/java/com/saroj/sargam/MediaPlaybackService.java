package com.saroj.sargam;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * Foreground music service. It keeps Sargam alive while the screen is locked or the app is in the
 * background, shows the notification with controls, and owns the media session used by the lock
 * screen, Bluetooth headsets and the system media controls.
 */
public class MediaPlaybackService extends Service {

    public static final String ACTION_UPDATE = "com.saroj.sargam.UPDATE";
    public static final String ACTION_PLAY = "com.saroj.sargam.PLAY";
    public static final String ACTION_PAUSE = "com.saroj.sargam.PAUSE";
    public static final String ACTION_NEXT = "com.saroj.sargam.NEXT";
    public static final String ACTION_PREV = "com.saroj.sargam.PREV";
    public static final String ACTION_STOP = "com.saroj.sargam.STOP";

    private static final String CHANNEL_ID = "sargam_playback";
    private static final int NOTIF_ID = 4711;
    private static final long IDLE_STOP_MS = 30L * 60L * 1000L;
    private static final long WAKE_MS = 6L * 60L * 60L * 1000L;

    private static Bitmap art;

    public static void setArt(Bitmap b) {
        art = b;
    }

    private MediaSession session;
    private PowerManager.WakeLock wakeLock;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable idleStop = new Runnable() {
        @Override
        public void run() {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
    };

    private String title = "";
    private String artist = "";
    private String album = "";
    private boolean playing = false;
    private long positionMs = 0;
    private long durationMs = 0;
    private float speed = 1f;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        session = new MediaSession(this, "Sargam");
        setSessionFlags();
        session.setCallback(new MediaSession.Callback() {
            @Override
            public void onPlay() {
                SargamMediaPlugin.emit("play", 0);
            }

            @Override
            public void onPause() {
                SargamMediaPlugin.emit("pause", 0);
            }

            @Override
            public void onSkipToNext() {
                SargamMediaPlugin.emit("next", 0);
            }

            @Override
            public void onSkipToPrevious() {
                SargamMediaPlugin.emit("prev", 0);
            }

            @Override
            public void onSeekTo(long pos) {
                SargamMediaPlugin.emit("seekTo", pos / 1000.0);
            }

            @Override
            public void onStop() {
                handleStop();
            }
        });
        session.setActive(true);

        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sargam:playback");
            wakeLock.setReferenceCounted(false);
        }
    }

    @SuppressWarnings("deprecation")
    private void setSessionFlags() {
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_UPDATE.equals(action)) {
            String t = intent.getStringExtra("title");
            String a = intent.getStringExtra("artist");
            String al = intent.getStringExtra("album");
            title = t == null ? "" : t;
            artist = a == null ? "" : a;
            album = al == null ? "" : al;
            playing = intent.getBooleanExtra("playing", false);
            positionMs = (long) (intent.getDoubleExtra("position", 0.0) * 1000.0);
            durationMs = (long) (intent.getDoubleExtra("duration", 0.0) * 1000.0);
            speed = (float) intent.getDoubleExtra("speed", 1.0);
            applyState();
        } else if (ACTION_PLAY.equals(action)) {
            SargamMediaPlugin.emit("play", 0);
        } else if (ACTION_PAUSE.equals(action)) {
            SargamMediaPlugin.emit("pause", 0);
        } else if (ACTION_NEXT.equals(action)) {
            SargamMediaPlugin.emit("next", 0);
        } else if (ACTION_PREV.equals(action)) {
            SargamMediaPlugin.emit("prev", 0);
        } else if (ACTION_STOP.equals(action)) {
            handleStop();
        }
        return START_NOT_STICKY;
    }

    private void applyState() {
        MediaMetadata.Builder mb = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs);
        if (art != null) {
            mb.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        }
        session.setMetadata(mb.build());

        long actions = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(actions)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        positionMs, playing ? speed : 0f, SystemClock.elapsedRealtime())
                .build());

        SargamWidgetProvider.updateAll(this, title, artist, playing);
        Notification n = buildNotification();
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, n);
        }

        handler.removeCallbacks(idleStop);
        if (playing) {
            if (wakeLock != null) {
                wakeLock.acquire(WAKE_MS);
            }
        } else {
            if (wakeLock != null && wakeLock.isHeld()) {
                wakeLock.release();
            }
            handler.postDelayed(idleStop, IDLE_STOP_MS);
        }
    }

    private Notification buildNotification() {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        Intent open = new Intent(this, MainActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent content = PendingIntent.getActivity(this, 0, open,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);

        b.setSmallIcon(R.drawable.ic_stat_music)
                .setContentTitle(title)
                .setContentText(artist)
                .setContentIntent(content)
                .setDeleteIntent(servicePi(ACTION_STOP, 5))
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setOngoing(playing)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setCategory(Notification.CATEGORY_TRANSPORT);
        if (album.length() > 0) {
            b.setSubText(album);
        }
        if (art != null) {
            b.setLargeIcon(art);
        }

        b.addAction(action(R.drawable.ic_prev, "Previous", ACTION_PREV, 1));
        if (playing) {
            b.addAction(action(R.drawable.ic_pause, "Pause", ACTION_PAUSE, 2));
        } else {
            b.addAction(action(R.drawable.ic_play, "Play", ACTION_PLAY, 2));
        }
        b.addAction(action(R.drawable.ic_next, "Next", ACTION_NEXT, 3));
        b.addAction(action(R.drawable.ic_close, "Stop", ACTION_STOP, 4));

        b.setStyle(new Notification.MediaStyle()
                .setMediaSession(session.getSessionToken())
                .setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    private Notification.Action action(int iconRes, String label, String act, int code) {
        return new Notification.Action.Builder(Icon.createWithResource(this, iconRes), label, servicePi(act, code)).build();
    }

    private PendingIntent servicePi(String act, int code) {
        Intent i = new Intent(this, MediaPlaybackService.class);
        i.setAction(act);
        return PendingIntent.getService(this, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Music playback", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) {
                nm.createNotificationChannel(ch);
            }
        }
    }

    private void handleStop() {
        SargamMediaPlugin.emit("stop", 0);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override
    public void onTaskRemoved(Intent rootIntent) {
        // Keep playing after the app is swiped away if music is actively playing.
        if (!playing) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
        }
        super.onTaskRemoved(rootIntent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(idleStop);
        if (wakeLock != null && wakeLock.isHeld()) {
            wakeLock.release();
        }
        if (session != null) {
            session.setActive(false);
            session.release();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
