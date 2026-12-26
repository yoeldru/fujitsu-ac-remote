// נכתב: 2026-12-26 18:20 (שעון ישראל)
// תזכורת לפני שבת ויום טוב: בודק ב-Hebcal (לוח ארץ ישראל) מתי יש ימי יום טוב, ובצהרי היום שלפני
// (ערב שבת / ערב חג) מקפיץ התראה – גם כשהאפליקציה סגורה. אפשר לשנות שעה, להוסיף תאריכים נוספים
// ולבטל את התזכורת של שבת, של יום טוב או את כולה.
package il.yoeldru.fujiac;

import android.app.AlarmManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public final class HolyReminder {
    private HolyReminder() {}

    public static final String CHANNEL = "holy_reminder";
    static final int ALARM_CODE = 7_000_001;
    static final int NOTIF_ID = 7001;
    private static final long DAY = 24L * 3600 * 1000;

    // ----- הגדרות (נשמרות כ-JSON תחת המפתח "holy") -----
    public static final class Cfg {
        public boolean enabled = true;     // כל התזכורת
        public boolean shabbat = true;     // ערב שבת
        public boolean yomtov = true;      // ערב יום טוב
        public int hour = 12, minute = 0;  // שעת התזכורת ביום שלפני
        public String schedGroup = "";     // קבוצת תזמונים שאפשר להפעיל ישר מההתראה
        public JSONArray extra = new JSONArray(); // תאריכים נוספים: {date:"yyyy-MM-dd", hour, minute, label}

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("enabled", enabled); o.put("shabbat", shabbat); o.put("yomtov", yomtov);
                o.put("hour", hour); o.put("minute", minute);
                o.put("schedGroup", schedGroup); o.put("extra", extra);
            } catch (Exception ignored) {}
            return o;
        }

        static Cfg from(JSONObject o) {
            Cfg c = new Cfg();
            if (o == null) return c;
            c.enabled = o.optBoolean("enabled", true);
            c.shabbat = o.optBoolean("shabbat", true);
            c.yomtov = o.optBoolean("yomtov", true);
            c.hour = o.optInt("hour", 12);
            c.minute = o.optInt("minute", 0);
            c.schedGroup = o.optString("schedGroup", "");
            JSONArray e = o.optJSONArray("extra");
            if (e != null) c.extra = e;
            return c;
        }
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("fujiac", Context.MODE_PRIVATE);
    }

    public static Cfg load(Context c) {
        try { return Cfg.from(new JSONObject(prefs(c).getString("holy", "{}"))); }
        catch (Exception e) { return new Cfg(); }
    }

    public static void save(Context c, Cfg cfg) {
        prefs(c).edit().putString("holy", cfg.toJson().toString()).apply();
        schedule(c);
    }

    // ----- נתוני Hebcal (מטמון) -----
    static String fmtDate(Calendar c) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(c.getTime());
    }

    /** מפה: תאריך → שם החג בעברית, לימי יום טוב בלבד (לוח ארץ ישראל). */
    static JSONObject yomtovDays(Context c) {
        try { return new JSONObject(prefs(c).getString("holy_yt", "{}")); }
        catch (Exception e) { return new JSONObject(); }
    }

    static boolean needsRefresh(Context c) {
        long fetched = prefs(c).getLong("holy_yt_at", 0);
        return System.currentTimeMillis() - fetched > 14 * DAY;
    }

    /** מוריד מ-Hebcal את ימי היום טוב לשנה הקרובה. רץ ברקע בלבד. */
    static boolean fetch(Context c) {
        HttpURLConnection con = null;
        try {
            Calendar s = Calendar.getInstance();
            Calendar e = Calendar.getInstance();
            e.add(Calendar.DAY_OF_MONTH, 400);
            String url = "https://www.hebcal.com/hebcal?v=1&cfg=json&maj=on&min=off&mod=off&nx=off&ss=off&mf=off&c=off&s=off&i=on"
                    + "&start=" + fmtDate(s) + "&end=" + fmtDate(e);
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(10000);
            con.setReadTimeout(15000);
            con.setRequestProperty("User-Agent", "fujiac-android");
            if (con.getResponseCode() != 200) return false;
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (InputStream in = con.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            }
            JSONArray items = new JSONObject(bos.toString("UTF-8")).optJSONArray("items");
            JSONObject map = new JSONObject();
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null || !it.optBoolean("yomtov")) continue;
                String d = it.optString("date");
                if (d.length() < 10) continue;
                String name = it.optString("hebrew", it.optString("title"));
                map.put(d.substring(0, 10), name);
            }
            prefs(c).edit().putString("holy_yt", map.toString())
                    .putLong("holy_yt_at", System.currentTimeMillis()).apply();
            return true;
        } catch (Exception ex) {
            return false;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    /** מרענן ברקע אם צריך ואז קובע מחדש את ההתראה. */
    public static void refreshAsync(Context ctx, boolean force) {
        Context c = ctx.getApplicationContext();
        if (!force && !needsRefresh(c)) { schedule(c); return; }
        new Thread(() -> { fetch(c); schedule(c); }).start();
    }

    // ----- חישוב מועדים -----
    /** מועד תזכורת אחד: הזמן וטקסט. */
    public static final class Occ {
        public long when;
        public String title, text;
    }

    private static Calendar dayStart(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c;
    }

    /**
     * כל מועדי התזכורת הקרובים (ממוינים). רצף של ימים קדושים (שבת + יום טוב צמודים) נחשב אחד,
     * והתזכורת היא ביום שלפני תחילת הרצף – כך חג ביום ראשון מקבל תזכורת ביום שישי ולא בשבת.
     */
    public static List<Occ> upcoming(Context c, long now, int maxDays) {
        Cfg cfg = load(c);
        List<Occ> out = new ArrayList<>();
        if (!cfg.enabled) return out;
        JSONObject yt = yomtovDays(c);
        Calendar d = dayStart(now);
        d.add(Calendar.DAY_OF_MONTH, 1); // מחר הוא היום הראשון שיכול להיות קדוש
        boolean prevHoly = isHoly(yesterdayOf(d), yt);
        for (int i = 0; i < maxDays; i++) {
            boolean holy = isHoly(d, yt);
            if (holy && !prevHoly) {
                // תחילת רצף: אוספים את כל ימי הרצף
                boolean hasShabbat = false, hasYt = false;
                List<String> names = new ArrayList<>();
                Calendar k = (Calendar) d.clone();
                while (isHoly(k, yt)) {
                    String key = fmtDate(k);
                    if (k.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY) hasShabbat = true;
                    if (yt.has(key)) {
                        hasYt = true;
                        String n = yt.optString(key);
                        if (!names.contains(n)) names.add(n);
                    }
                    k.add(Calendar.DAY_OF_MONTH, 1);
                }
                if ((hasShabbat && cfg.shabbat) || (hasYt && cfg.yomtov)) {
                    Calendar eve = (Calendar) d.clone();
                    eve.add(Calendar.DAY_OF_MONTH, -1);
                    eve.set(Calendar.HOUR_OF_DAY, cfg.hour);
                    eve.set(Calendar.MINUTE, cfg.minute);
                    if (eve.getTimeInMillis() > now) {
                        Occ o = new Occ();
                        o.when = eve.getTimeInMillis();
                        String what;
                        if (hasYt && cfg.yomtov) {
                            what = String.join(" · ", names);
                            if (hasShabbat) what += " ושבת";
                        } else what = "שבת";
                        o.title = "🕯️ מחר " + what;
                        o.text = "צריך מזגנים ב" + (hasYt && cfg.yomtov ? "חג" : "שבת") + "? זה הזמן לכוון תזמונים.";
                        out.add(o);
                    }
                }
            }
            prevHoly = holy;
            d.add(Calendar.DAY_OF_MONTH, 1);
        }
        // תאריכים נוספים שהוגדרו ידנית
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US);
        for (int i = 0; i < cfg.extra.length(); i++) {
            JSONObject e = cfg.extra.optJSONObject(i);
            if (e == null) continue;
            try {
                long t = f.parse(String.format(Locale.US, "%s %02d:%02d", e.optString("date"),
                        e.optInt("hour", cfg.hour), e.optInt("minute", cfg.minute))).getTime();
                if (t <= now) continue;
                Occ o = new Occ();
                o.when = t;
                String lbl = e.optString("label", "").trim();
                o.title = "🔔 " + (lbl.isEmpty() ? "תזכורת מזגנים" : lbl);
                o.text = "לכוון מזגנים? זה הזמן לבדוק את התזמונים.";
                out.add(o);
            } catch (Exception ignored) {}
        }
        out.sort((a, b) -> Long.compare(a.when, b.when));
        return out;
    }

    private static Calendar yesterdayOf(Calendar d) {
        Calendar y = (Calendar) d.clone();
        y.add(Calendar.DAY_OF_MONTH, -1);
        return y;
    }

    private static boolean isHoly(Calendar d, JSONObject yt) {
        return d.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || yt.has(fmtDate(d));
    }

    /** מוחק תאריכים נוספים שכבר עברו. */
    static void pruneExtra(Context c) {
        Cfg cfg = load(c);
        String today = fmtDate(Calendar.getInstance());
        JSONArray keep = new JSONArray();
        for (int i = 0; i < cfg.extra.length(); i++) {
            JSONObject e = cfg.extra.optJSONObject(i);
            if (e != null && e.optString("date").compareTo(today) >= 0) keep.put(e);
        }
        if (keep.length() != cfg.extra.length()) {
            cfg.extra = keep;
            prefs(c).edit().putString("holy", cfg.toJson().toString()).apply();
        }
    }

    // ----- התראה מתוזמנת -----
    private static PendingIntent alarmPi(Context c) {
        Intent i = new Intent(c, HolyReceiver.class);
        i.setAction(HolyReceiver.ACTION_FIRE);
        return PendingIntent.getBroadcast(c, ALARM_CODE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** קובע התראה למועד הקרוב (או מבטל אם אין / כבוי). */
    public static void schedule(Context ctx) {
        Context c = ctx.getApplicationContext();
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = alarmPi(c);
        am.cancel(pi);
        List<Occ> up = upcoming(c, System.currentTimeMillis(), 400);
        if (up.isEmpty()) return;
        long t = up.get(0).when;
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t, pi);
        }
    }

    public static Occ next(Context c) {
        List<Occ> up = upcoming(c, System.currentTimeMillis(), 400);
        return up.isEmpty() ? null : up.get(0);
    }

    public static String whenText(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        String day = Scheduler.DAY_NAMES[c.get(Calendar.DAY_OF_WEEK) - 1];
        return String.format(Locale.US, "יום %s %d/%d בשעה %02d:%02d", day,
                c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1,
                c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
    }

    static void ensureChannel(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "תזכורת לפני שבת וחג",
                        NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("תזכורת לכוון מזגנים ביום שלפני שבת או יום טוב");
                nm.createNotificationChannel(ch);
            }
        }
    }

    /** מציג את ההתראה: לחיצה פותחת את התזמונים; כפתורים להפעלת/ביטול קבוצת התזמונים שנבחרה. */
    public static void show(Context ctx, String title, String text) {
        Context c = ctx.getApplicationContext();
        ensureChannel(c);
        Intent open = new Intent(c, SchedulesActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent openPi = PendingIntent.getActivity(c, 7002, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new android.app.Notification.Builder(c, CHANNEL)
                : new android.app.Notification.Builder(c);
        b.setSmallIcon(android.R.drawable.ic_popup_reminder)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                .setContentIntent(openPi)
                .setAutoCancel(true);
        Cfg cfg = load(c);
        String g = cfg.schedGroup;
        if (g != null && !g.isEmpty() && SchedGroups.exists(c, g)) {
            b.addAction(new android.app.Notification.Action.Builder(null, "✅ הפעל \"" + g + "\"",
                    groupPi(c, HolyReceiver.ACTION_GROUP_ON, g, 7003)).build());
            b.addAction(new android.app.Notification.Action.Builder(null, "⛔ בטל \"" + g + "\"",
                    groupPi(c, HolyReceiver.ACTION_GROUP_OFF, g, 7004)).build());
        }
        b.addAction(new android.app.Notification.Action.Builder(null, "פתח תזמונים", openPi).build());
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        try { nm.notify(NOTIF_ID, b.build()); } catch (SecurityException ignored) {}
    }

    private static PendingIntent groupPi(Context c, String action, String group, int code) {
        Intent i = new Intent(c, HolyReceiver.class);
        i.setAction(action);
        i.putExtra("group", group);
        return PendingIntent.getBroadcast(c, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
