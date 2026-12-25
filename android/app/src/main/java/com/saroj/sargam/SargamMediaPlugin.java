package com.saroj.sargam;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Base64;

import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * Bridge between the web player and the Android music service.
 * The page tells the service what is playing. The service sends button presses back.
 */
@CapacitorPlugin(name = "SargamMedia")
public class SargamMediaPlugin extends Plugin {

    private static SargamMediaPlugin instance;

    @Override
    public void load() {
        instance = this;
    }

    @Override
    protected void handleOnDestroy() {
        if (instance == this) {
            instance = null;
        }
        super.handleOnDestroy();
    }

    /** Called by the service when a notification or lock screen button is pressed. */
    public static void emit(String action, double position) {
        SargamMediaPlugin p = instance;
        if (p == null) {
            return;
        }
        JSObject data = new JSObject();
        data.put("action", action);
        data.put("position", position);
        p.notifyListeners("action", data);
    }

    private static double num(PluginCall call, String name, double def) {
        Double v = call.getDouble(name, def);
        return v == null ? def : v;
    }

    @PluginMethod
    public void update(PluginCall call) {
        try {
            Context ctx = getContext();
            if (call.hasOption("artwork")) {
                Bitmap bmp = null;
                String art = call.getString("artwork", "");
                if (art != null && art.length() > 0) {
                    byte[] bytes = Base64.decode(art, Base64.DEFAULT);
                    bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                }
                MediaPlaybackService.setArt(bmp);
            }
            Intent i = new Intent(ctx, MediaPlaybackService.class);
            i.setAction(MediaPlaybackService.ACTION_UPDATE);
            i.putExtra("title", call.getString("title", ""));
            i.putExtra("artist", call.getString("artist", ""));
            i.putExtra("album", call.getString("album", ""));
            i.putExtra("playing", Boolean.TRUE.equals(call.getBoolean("playing", false)));
            i.putExtra("position", num(call, "position", 0.0));
            i.putExtra("duration", num(call, "duration", 0.0));
            i.putExtra("speed", num(call, "speed", 1.0));
            ContextCompat.startForegroundService(ctx, i);
        } catch (Exception ignored) {
            // Never let a notification problem stop the music.
        }
        call.resolve();
    }

    @PluginMethod
    public void stop(PluginCall call) {
        try {
            Context ctx = getContext();
            ctx.stopService(new Intent(ctx, MediaPlaybackService.class));
        } catch (Exception ignored) {
        }
        call.resolve();
    }

    @PluginMethod
    public void status(PluginCall call) {
        Context c = getContext();
        JSObject r = new JSObject();
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        r.put("unrestricted", pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()));
        r.put("notifications", NotificationManagerCompat.from(c).areNotificationsEnabled());
        call.resolve(r);
    }

    @PluginMethod
    public void batterySettings(PluginCall call) {
        Context c = getContext();
        Activity act = getActivity();
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        try {
            Intent i;
            if (pm != null && !pm.isIgnoringBatteryOptimizations(c.getPackageName())) {
                i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + c.getPackageName()));
            } else {
                i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
            }
            if (act != null) {
                act.startActivity(i);
            } else {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            }
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + c.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(i);
            } catch (Exception ignored) {
            }
        }
        call.resolve();
    }
}
