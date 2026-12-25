package com.saroj.sargam;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class SargamWidgetProvider extends AppWidgetProvider {

    public static void updateAll(Context ctx, String title, String artist, boolean playing) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(ctx, SargamWidgetProvider.class));
        if (ids == null || ids.length == 0) return;

        for (int id : ids) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_sargam);
            rv.setTextViewText(R.id.w_title, (title == null || title.isEmpty()) ? "Sargam" : title);
            rv.setTextViewText(R.id.w_artist, (artist == null || artist.isEmpty()) ? "Tap to open" : artist);
            rv.setImageViewResource(R.id.w_play, playing ? R.drawable.ic_pause : R.drawable.ic_play);

            Intent open = new Intent(ctx, MainActivity.class);
            open.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            rv.setOnClickPendingIntent(R.id.w_root, PendingIntent.getActivity(ctx, 0, open, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));

            rv.setOnClickPendingIntent(R.id.w_prev, svcPi(ctx, MediaPlaybackService.ACTION_PREV, 11));
            rv.setOnClickPendingIntent(R.id.w_play, svcPi(ctx, playing ? MediaPlaybackService.ACTION_PAUSE : MediaPlaybackService.ACTION_PLAY, 12));
            rv.setOnClickPendingIntent(R.id.w_next, svcPi(ctx, MediaPlaybackService.ACTION_NEXT, 13));

            mgr.updateAppWidget(id, rv);
        }
    }

    private static PendingIntent svcPi(Context ctx, String act, int code) {
        Intent i = new Intent(ctx, MediaPlaybackService.class);
        i.setAction(act);
        return PendingIntent.getService(ctx, code, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        updateAll(context, "Sargam", "Tap to open", false);
    }
}
