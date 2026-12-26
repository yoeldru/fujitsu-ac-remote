// נכתב: 2026-12-26 18:20 (שעון ישראל)
// קבוצות תזמונים: כל תזמון יכול להשתייך לקבוצה בשם (שדה "sgroup"), ואפשר להפעיל / לבטל את כל הקבוצה בבת אחת.
package il.yoeldru.fujiac;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

public final class SchedGroups {
    private SchedGroups() {}

    public static String of(JSONObject s) { return s.optString("sgroup", "").trim(); }

    /** שמות הקבוצות לפי סדר הופעה. */
    public static List<String> names(Context c) {
        List<String> out = new ArrayList<>();
        JSONArray a = new Store(c).list(Store.SCHEDULES);
        for (int i = 0; i < a.length(); i++) {
            String g = of(a.optJSONObject(i));
            if (!g.isEmpty() && !out.contains(g)) out.add(g);
        }
        return out;
    }

    public static boolean exists(Context c, String g) { return names(c).contains(g); }

    /** מפעיל / מבטל את כל התזמונים בקבוצה. מחזיר כמה תזמונים שונו. */
    public static int setEnabled(Context c, String g, boolean on) {
        Store st = new Store(c);
        JSONArray a = st.list(Store.SCHEDULES);
        int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (!of(s).equals(g)) continue;
            try {
                s.put("enabled", on);
                s.remove("done_on"); s.remove("done_off");
            } catch (Exception ignored) {}
            n++;
        }
        st.saveList(Store.SCHEDULES, a);
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (of(s).equals(g)) Scheduler.apply(c, s);
        }
        return n;
    }

    /** שינוי שם קבוצה (שם ריק = פירוק הקבוצה; התזמונים נשארים). */
    public static void rename(Context c, String from, String to) {
        Store st = new Store(c);
        JSONArray a = st.list(Store.SCHEDULES);
        for (int i = 0; i < a.length(); i++) {
            JSONObject s = a.optJSONObject(i);
            if (of(s).equals(from)) try { s.put("sgroup", to == null ? "" : to.trim()); } catch (Exception ignored) {}
        }
        st.saveList(Store.SCHEDULES, a);
        HolyReminder.Cfg cfg = HolyReminder.load(c);
        if (from.equals(cfg.schedGroup)) { cfg.schedGroup = to == null ? "" : to.trim(); HolyReminder.save(c, cfg); }
    }
}
