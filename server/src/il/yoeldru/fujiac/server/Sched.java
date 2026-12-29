// נכתב: 2026-12-29 22:20 (שעון ישראל)
// שרת הבית: מריץ את התזמונים מהמחשב (לא תלוי בטלפון). בודק כל 20 שניות.
package il.yoeldru.fujiac.server;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import il.yoeldru.fujiac.AcConfig;
import il.yoeldru.fujiac.AcState;

public class Sched implements Runnable {
    final Data data;
    final Control ctl;

    Sched(Data d, Control c) { data = d; ctl = c; }

    @Override
    public void run() {
        while (true) {
            try { tick(); } catch (Throwable t) { HomeServer.log("תזמון: " + t); }
            try { Thread.sleep(20000); } catch (InterruptedException e) { return; }
        }
    }

    void tick() {
        Calendar now = Calendar.getInstance();
        String today = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now.getTime());
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        int dow = now.get(Calendar.DAY_OF_WEEK) - 1;   // 0 = ראשון
        List<Object[]> due = new ArrayList<>();
        synchronized (data) {
            JSONArray a = data.schedules();
            boolean changed = false;
            for (int i = a.length() - 1; i >= 0; i--) {
                JSONObject s = a.optJSONObject(i);
                if (s == null || !s.optBoolean("enabled", true)) continue;
                int days = s.optInt("days", 0);
                if (days != 0 && (days & (1 << dow)) == 0) continue;
                for (String part : new String[]{"on", "off"}) {
                    if (!s.optBoolean(part + "On", false)) continue;
                    if (days == 0 && s.optBoolean("done_" + part)) continue;
                    int t = s.optInt(part + "Hour", 0) * 60 + s.optInt(part + "Minute", 0);
                    // מותר איחור של עד 3 דקות (למשל אם המחשב היה עסוק)
                    if (nowMin < t || nowMin > t + 3) continue;
                    String key = "srv_" + part;
                    if (today.equals(s.optString(key))) continue;
                    try {
                        s.put(key, today);
                        if (days == 0) s.put("done_" + part, true);
                    } catch (Exception ignored) {}
                    try { due.add(new Object[]{new JSONObject(s.toString()), part}); } catch (Exception ignored) {}
                    changed = true;
                }
                if (s.optBoolean("timer") && s.optBoolean("done_off")) { a.remove(i); continue; }
                if (days == 0 && (!s.optBoolean("onOn") || s.optBoolean("done_on")) && (!s.optBoolean("offOn") || s.optBoolean("done_off"))) {
                    try { s.put("enabled", false); } catch (Exception ignored) {}
                }
            }
            if (changed) { data.bump(); data.save(); }
        }
        for (Object[] d : due) fire((JSONObject) d[0], "on".equals(d[1]));
    }

    void fire(JSONObject s, boolean turnOn) {
        List<AcConfig> targets = new ArrayList<>();
        if (s.optInt("groupId") != 0) targets.addAll(data.members(data.group(s.optInt("groupId"))));
        if (targets.isEmpty()) { AcConfig one = data.ac(s.optInt("acId")); if (one != null) targets.add(one); }
        String title = s.optString("name", "").isEmpty() ? "תזמון" : s.optString("name");
        HomeServer.log("▶ " + title + " – " + (turnOn ? "הדלקה" : "כיבוי") + " (" + targets.size() + " מזגנים)");
        for (AcConfig ac : targets) {
            AcState st = ac.state.copy();
            if (!turnOn) st.power = false;
            else {
                if (s.optBoolean("useDefaults", false) && ac.defaults != null) st = ac.defaults.copy();
                else {
                    st.temp = s.optInt("temp", st.temp);
                    st.mode = s.optInt("mode", st.mode);
                    st.fan = s.optInt("fan", st.fan);
                    st.swing = s.optInt("swing", st.swing);
                }
                st.power = true;
            }
            final AcState fs = st;
            new Thread(() -> {
                for (int k = 0; k < 3; k++) {
                    try {
                        ctl.apply(ac, fs, fs.power);
                        AcConfig saved = data.ac(ac.id);
                        if (saved != null) { saved.state = fs; data.saveAc(saved); }
                        HomeServer.log("  ✓ " + ac.name);
                        return;
                    } catch (Exception e) {
                        HomeServer.log("  ✗ " + ac.name + ": " + e.getMessage());
                        try { Thread.sleep(5000); } catch (InterruptedException ignored) {}
                    }
                }
            }).start();
        }
    }
}
