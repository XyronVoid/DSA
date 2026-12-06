package com.priyanshu.teer;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.Calendar;

/**
 * One friendly reminder a day, made entirely on the phone: no server and no internet.
 * It stays quiet on any day the player has already opened the game.
 */
public class Reminders extends BroadcastReceiver {
    private static final String PREFS = "reminders";
    private static final String KEY_ON = "on";
    private static final String KEY_ASKED = "asked";
    private static final String KEY_LAST_OPEN = "lastOpenDay";
    private static final String CHANNEL = "daily";
    private static final int NOTIFICATION_ID = 1;
    /** The hour of the day (24h, phone's own time) the reminder goes out at. */
    private static final int HOUR = 19;

    private static final String[] LINES = {
            "Your arrows are waiting. One quick level?",
            "A fresh daily puzzle is ready for you.",
            "Two minutes, one board. Fancy a round?",
            "Your streak would love a visit today.",
            "A little puzzle break does wonders. Come play.",
            "The next picture is not going to reveal itself.",
            "You were on a roll. Pick up where you left off?",
            "Today's board is a good one. Come and see.",
    };

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isOn(Context c) {
        return prefs(c).getBoolean(KEY_ON, false);
    }

    /** True the first time only, so the permission question is asked once and never nagged. */
    static boolean shouldAsk(Context c) {
        if (prefs(c).getBoolean(KEY_ASKED, false)) return false;
        prefs(c).edit().putBoolean(KEY_ASKED, true).apply();
        return true;
    }

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 33
                || c.checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED;
    }

    /** Called whenever the game comes to the front. */
    static void noteOpened(Context c) {
        prefs(c).edit().putInt(KEY_LAST_OPEN, today()).apply();
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
    }

    /** Turns the daily reminder on or off and (re)books the alarm to match. */
    static void set(Context c, boolean on) {
        prefs(c).edit().putBoolean(KEY_ON, on).apply();
        schedule(c);
    }

    static void schedule(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent fire = PendingIntent.getBroadcast(c, 0, new Intent(c, Reminders.class),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(fire);
        if (!isOn(c)) return;

        Calendar at = Calendar.getInstance();
        at.set(Calendar.HOUR_OF_DAY, HOUR);
        at.set(Calendar.MINUTE, 0);
        at.set(Calendar.SECOND, 0);
        at.set(Calendar.MILLISECOND, 0);
        if (at.getTimeInMillis() <= System.currentTimeMillis()) at.add(Calendar.DAY_OF_YEAR, 1);
        // Inexact on purpose: it needs no special permission and is kind to the battery.
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, at.getTimeInMillis(), AlarmManager.INTERVAL_DAY, fire);
    }

    private static int today() {
        Calendar now = Calendar.getInstance();
        return now.get(Calendar.YEAR) * 1000 + now.get(Calendar.DAY_OF_YEAR);
    }

    @Override
    public void onReceive(Context c, Intent intent) {
        // Alarms do not survive a restart of the phone, so they are booked again after one.
        if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
            schedule(c);
            return;
        }
        if (!isOn(c) || !allowed(c)) return;
        if (prefs(c).getInt(KEY_LAST_OPEN, 0) == today()) return;
        show(c);
    }

    private static void show(Context c) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Daily reminder", NotificationManager.IMPORTANCE_DEFAULT));
            b = new Notification.Builder(c, CHANNEL);
        } else {
            b = legacyBuilder(c);
        }
        PendingIntent open = PendingIntent.getActivity(c, 0,
                new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String line = LINES[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % LINES.length];
        b.setSmallIcon(R.drawable.ic_stat_teer)
                .setColor(0xFFFFB23E)
                .setContentTitle(c.getString(R.string.app_name))
                .setContentText(line)
                .setStyle(new Notification.BigTextStyle().bigText(line))
                .setContentIntent(open)
                .setAutoCancel(true);
        try {
            nm.notify(NOTIFICATION_ID, b.build());
        } catch (SecurityException ignored) {
            // The permission was taken away between the check and now.
        }
    }

    @SuppressWarnings("deprecation")
    private static Notification.Builder legacyBuilder(Context c) {
        return new Notification.Builder(c);
    }
}
