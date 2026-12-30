// נכתב: 2026-11-05 07:54 (שעון ישראל) · עודכן: 2026-12-30 17:35 - טיימר בזמן חופשי · 2026-12-29 21:50 - צבעים חמים, מתגים ירוקים, יעד לטיימר · 2026-12-27 22:20 - מסך נקי ומרווח · 2026-12-26 18:40 - כיווץ קבוצות + הזזת תזמונים למעלה/למטה
// מסך תזמונים: הדלקה/כיבוי בשעה קבועה בימים נבחרים, קבוצות תזמונים, תזכורת שבת/חג וטיימר כיבוי מהיר.
package il.yoeldru.fujiac;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Calendar;

public class SchedulesActivity extends Activity {
    private Store store;
    private LinearLayout list, holyCard;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        initWarm();
        // ניקוי טיימרים ישנים שכבר בוצעו (לפני שהם נמחקו אוטומטית)
        JSONArray all0 = store.list(Store.SCHEDULES);
        for (int i = all0.length() - 1; i >= 0; i--) {
            JSONObject x = all0.optJSONObject(i);
            if (x.optBoolean("timer") && !x.optBoolean("enabled", true)) all0.remove(i);
        }
        store.saveList(Store.SCHEDULES, all0);
        LinearLayout col = Ui.screen(this);
        ((android.view.View) col.getParent()).setBackgroundColor(W_BG);
        getWindow().setStatusBarColor(W_BG);
        getWindow().setNavigationBarColor(W_BG);
        col.addView(Ui.text(this, "⏰ תזמונים", 22, Ui.TEXT, true));
        Ui.spacer(col, 14);

        LinearLayout timer = wcard();
        timer.addView(Ui.label(this, "⏱️ כיבוי אוטומטי בעוד…"));
        // על איזה מזגן? ברירת מחדל: מה שנבחר במסך הראשי (2026-12-29)
        timerAcId = store.current().id;
        timerGroupId = store.currentGroup();
        timerTargetBtn = wsoft("");
        timerTargetBtn.setTextSize(15);
        timerTargetBtn.setOnClickListener(v -> pickTimerTarget());
        timer.addView(timerTargetBtn, new LinearLayout.LayoutParams(-1, -2));
        updateTimerTarget();
        Ui.spacer(timer, 8);
        LinearLayout tr = Ui.row(this);
        int[] mins = {30, 60, 90, 120, 180};
        String[] labels = {"½ שעה", "שעה", "1.5 ש׳", "שעתיים", "3 ש׳"};
        for (int k = 0; k < mins.length; k++) {
            final int m = mins[k];
            Button btn = wsoft(labels[k]);
            btn.setTextSize(12.5f);
            btn.setOnClickListener(v -> offTimer(m));
            Ui.addWeighted(tr, btn, 3);
        }
        timer.addView(tr);
        // זמן חופשי: בעוד X שעות ודקות, או בשעה מסוימת (2026-12-30)
        Ui.spacer(timer, 6);
        LinearLayout tr2 = Ui.row(this);
        Button inBtn = wsoft("⏳ בעוד… (בחר זמן)");
        inBtn.setOnClickListener(v -> pickDuration());
        Button atBtn = wsoft("🕐 בשעה…");
        atBtn.setOnClickListener(v -> pickClock());
        Ui.addWeighted(tr2, inBtn, 3);
        Ui.addWeighted(tr2, atBtn, 3);
        timer.addView(tr2);
        col.addView(timer);

        holyCard = wcard();
        col.addView(holyCard);
        renderHoly();

        Button add = wprimary("＋ תזמון חדש");
        add.setOnClickListener(v -> editDialog());
        col.addView(add, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(col, 18);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        col.addView(list);
        render();
        // שרת הבית: משיכת תזמונים ששונו מהמחשב
        HomeLink.pull(this, err -> { if (err == null && !isFinishing()) render(); });
        Ui.fitAll(timer);
        checkExactPermission();
    }

    private void checkExactPermission() {
        if (Build.VERSION.SDK_INT >= 31) {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            if (!am.canScheduleExactAlarms()) {
                new AlertDialog.Builder(this).setTitle("הרשאה לתזמון מדויק")
                        .setMessage("כדי שהמזגן יופעל בדיוק בשעה שנקבעה, אשר את ההרשאה 'התראות ותזכורות'.")
                        .setPositiveButton("פתח הגדרות", (d, w) -> startActivity(new Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + getPackageName()))))
                        .setNegativeButton("לא עכשיו", null).show();
            }
        }
    }

    private int timerAcId, timerGroupId;
    private Button timerTargetBtn;

    private String timerTargetName() {
        JSONObject g = timerGroupId != 0 ? store.group(timerGroupId) : null;
        if (g != null) return "👥 " + g.optString("name");
        AcConfig a = store.ac(timerAcId);
        return a != null ? a.name : "מזגן";
    }

    private void updateTimerTarget() {
        timerTargetBtn.setText("על: " + timerTargetName() + "  ▾");
    }

    private void pickTimerTarget() {
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<int[]> ids = new java.util.ArrayList<>();
        for (AcConfig a : store.acs()) { names.add(a.name); ids.add(new int[]{a.id, 0}); }
        JSONArray gs = store.groups();
        for (int i = 0; i < gs.length(); i++) {
            JSONObject g = gs.optJSONObject(i);
            names.add("👥 " + g.optString("name"));
            ids.add(new int[]{store.acs().get(0).id, g.optInt("id")});
        }
        new AlertDialog.Builder(this).setTitle("לכבות את…")
                .setItems(names.toArray(new String[0]), (d, w) -> {
                    timerAcId = ids.get(w)[0];
                    timerGroupId = ids.get(w)[1];
                    updateTimerTarget();
                    Ui.fitTwoLines(timerTargetBtn);
                }).show();
    }

    /** בחירת משך חופשי: שעות + דקות. */
    private void pickDuration() {
        LinearLayout box = Ui.row(this);
        box.setGravity(android.view.Gravity.CENTER);
        android.widget.NumberPicker hp = new android.widget.NumberPicker(this);
        hp.setMinValue(0); hp.setMaxValue(23); hp.setValue(1);
        android.widget.NumberPicker mp = new android.widget.NumberPicker(this);
        String[] mv = new String[12];
        for (int i = 0; i < 12; i++) mv[i] = String.valueOf(i * 5);
        mp.setMinValue(0); mp.setMaxValue(11); mp.setDisplayedValues(mv); mp.setValue(0);
        LinearLayout hcol = new LinearLayout(this); hcol.setOrientation(LinearLayout.VERTICAL);
        hcol.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        hcol.addView(Ui.text(this, "שעות", 14, Ui.MUTED, true)); hcol.addView(hp);
        LinearLayout mcol = new LinearLayout(this); mcol.setOrientation(LinearLayout.VERTICAL);
        mcol.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        mcol.addView(Ui.text(this, "דקות", 14, Ui.MUTED, true)); mcol.addView(mp);
        box.addView(hcol, new LinearLayout.LayoutParams(0, -2, 1f));
        box.addView(mcol, new LinearLayout.LayoutParams(0, -2, 1f));
        new AlertDialog.Builder(this).setTitle("⏳ לכבות את " + timerTargetName() + " בעוד…").setView(box)
                .setPositiveButton("הפעל טיימר", (d, w) -> {
                    int total = hp.getValue() * 60 + mp.getValue() * 5;
                    if (total <= 0) { Toast.makeText(this, "בחר זמן גדול מאפס", Toast.LENGTH_SHORT).show(); return; }
                    offTimer(total);
                }).setNegativeButton("ביטול", null).show();
    }

    /** בחירת שעה מדויקת לכיבוי (היום, או מחר אם השעה כבר עברה). */
    private void pickClock() {
        Calendar now = Calendar.getInstance();
        android.app.TimePickerDialog tp = new android.app.TimePickerDialog(this, (v, h, m) -> {
            Calendar t = Calendar.getInstance();
            t.set(Calendar.HOUR_OF_DAY, h); t.set(Calendar.MINUTE, m); t.set(Calendar.SECOND, 0);
            if (!t.after(Calendar.getInstance())) t.add(Calendar.DAY_OF_MONTH, 1);
            int mins = (int) Math.max(1, Math.round((t.getTimeInMillis() - System.currentTimeMillis()) / 60000.0));
            offTimer(mins);
        }, (now.get(Calendar.HOUR_OF_DAY) + 1) % 24, 0, true);
        tp.setTitle("🕐 לכבות את " + timerTargetName() + " בשעה…");
        tp.show();
    }

    private void offTimer(int minutes) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.MINUTE, minutes);
        try {
            JSONObject s = new JSONObject();
            s.put("id", store.nextId());
            s.put("enabled", true);
            s.put("onOn", false);
            s.put("offOn", true);
            s.put("offHour", c.get(Calendar.HOUR_OF_DAY));
            s.put("offMinute", c.get(Calendar.MINUTE));
            s.put("days", 0);
            s.put("timer", true);
            s.put("acId", timerAcId);
            s.put("groupId", timerGroupId);
            save(s);
            Toast.makeText(this, String.format(targetName(s) + " יכובה ב-%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE)),
                    Toast.LENGTH_LONG).show();
        } catch (Exception ignored) {}
    }

    // ===== צבעים חמים לעמוד התזמונים (2026-12-29) =====
    private static int W_ACCENT, W_SOFT, W_TEXT, W_CARD, W_BG;

    private void initWarm() {
        boolean d = Ui.dark();
        W_ACCENT = d ? 0xFFFFA45C : 0xFFD9772B;   // כתום-ענבר
        W_SOFT = d ? 0xFF3D2A1C : 0xFFFCE9D8;     // אפרסק
        W_TEXT = d ? 0xFFFFC79A : 0xFF8A4416;     // חום חם לטקסט על אפרסק
        W_CARD = d ? Ui.CARD : 0xFFFFFBF6;        // שמנת
        W_BG = d ? Ui.BG : 0xFFF8EFE4;            // רקע חם
    }

    private Button wsoft(String t) { return Ui.button(this, t, W_SOFT, W_TEXT); }

    private Button wprimary(String t) { return Ui.button(this, t, W_ACCENT, 0xFFFFFFFF); }

    private LinearLayout wcard() {
        LinearLayout c = Ui.card(this);
        c.setBackground(Ui.round(W_CARD, Ui.dp(this, 18)));
        return c;
    }

    private String targetName(JSONObject s) {
        JSONObject g = s.optInt("groupId") != 0 ? store.group(s.optInt("groupId")) : null;
        if (g != null) return "👥 " + g.optString("name");
        AcConfig a = store.ac(s.optInt("acId"));
        return a != null ? a.name : "מזגן";
    }

    private void save(JSONObject s) {
        JSONArray a = store.list(Store.SCHEDULES);
        boolean replaced = false;
        for (int i = 0; i < a.length(); i++) {
            if (a.optJSONObject(i).optInt("id") == s.optInt("id")) {
                try { a.put(i, s); } catch (Exception ignored) {}
                replaced = true;
            }
        }
        if (!replaced) a.put(s);
        store.saveList(Store.SCHEDULES, a);
        Scheduler.apply(this, s);
        render();
        renderHoly();
    }

    private void render() {
        list.removeAllViews();
        JSONArray a = store.list(Store.SCHEDULES);
        if (a.length() == 0) {
            list.addView(Ui.text(this, "אין תזמונים עדיין.", 14, Ui.MUTED, false));
            return;
        }
        // קודם הקבוצות (כל אחת עם כותרת ומתג לכל הקבוצה), ואחריהן תזמונים בלי קבוצה
        java.util.List<String> groups = SchedGroups.names(this);
        for (String g : groups) {
            java.util.List<JSONObject> members = new java.util.ArrayList<>();
            for (int i = 0; i < a.length(); i++) if (SchedGroups.of(a.optJSONObject(i)).equals(g)) members.add(a.optJSONObject(i));
            boolean collapsed = isCollapsed(g);
            list.addView(groupHeader(g, members, collapsed));
            if (!collapsed)
                for (int k = 0; k < members.size(); k++)
                    list.addView(scheduleCard(members.get(k), true, k > 0, k < members.size() - 1));
            Ui.spacer(list, 14);
        }
        java.util.List<JSONObject> loose = new java.util.ArrayList<>();
        for (int i = 0; i < a.length(); i++) if (SchedGroups.of(a.optJSONObject(i)).isEmpty()) loose.add(a.optJSONObject(i));
        if (!groups.isEmpty() && !loose.isEmpty()) list.addView(Ui.text(this, "ללא קבוצה", 14, Ui.MUTED, true));
        for (int k = 0; k < loose.size(); k++)
            list.addView(scheduleCard(loose.get(k), false, k > 0, k < loose.size() - 1));
        Ui.spacer(list, 6);
        Ui.fitAll(list);
        list.addView(Ui.text(this, "לחיצה – עריכה · לחיצה ארוכה – מחיקה\nקבוצה: לחיצה – כיווץ · לחיצה ארוכה – אפשרויות\nהתזמונים פועלים מהטלפון – הוא צריך להיות בבית ומחובר ל-Wi-Fi.", 11.5f, Ui.MUTED, false));
    }

    /** כותרת קבוצה: שם, כמה פעילים, ומתג שמפעיל / מבטל את כל התזמונים בקבוצה בבת אחת. */
    private android.view.View groupHeader(String g, java.util.List<JSONObject> members, boolean collapsed) {
        int active = 0;
        for (JSONObject s : members) if (s.optBoolean("enabled", true)) active++;
        boolean anyOn = active > 0;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 10);
        box.setPadding(p + Ui.dp(this, 4), p, p + Ui.dp(this, 4), p);
        box.setBackground(Ui.round(anyOn ? W_ACCENT : W_SOFT, Ui.dp(this, 14)));
        LinearLayout r = Ui.row(this);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        int fg = anyOn ? 0xFFFFFFFF : W_TEXT;
        texts.addView(Ui.text(this, (collapsed ? "◀  " : "▼  ") + g, 17, fg, true));
        texts.addView(Ui.text(this, active + "/" + members.size() + " פעילים" + (anyOn ? "" : " · מבוטלת"), 12, fg, false));
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        Ui.styleSwitch(sw);   // ירוק = פעיל, אפור = כבוי
        sw.setChecked(anyOn);
        sw.setOnCheckedChangeListener((v, on) -> {
            int n = SchedGroups.setEnabled(this, g, on);
            Toast.makeText(this, (on ? "✅ הופעלו " : "⛔ בוטלו ") + n + " תזמונים בקבוצה \"" + g + "\"", Toast.LENGTH_SHORT).show();
            render();
            renderHoly();
        });
        r.addView(sw);
        box.addView(r);
        box.setOnClickListener(v -> { setCollapsed(g, !isCollapsed(g)); render(); });
        box.setOnLongClickListener(v -> { groupMenu(g); return true; });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 10);
        box.setLayoutParams(lp);
        return box;
    }

    private void groupMenu(String g) {
        new AlertDialog.Builder(this).setTitle("קבוצה \"" + g + "\"")
                .setItems(new String[]{"✏️ שינוי שם", "📂 פירוק הקבוצה (התזמונים נשארים)", "🗑️ מחיקת הקבוצה עם כל התזמונים",
                        "⬆️ הזזת הקבוצה למעלה", "⬇️ הזזת הקבוצה למטה"}, (d, w) -> {
                    if (w == 3 || w == 4) {
                        moveGroup(g, w == 3 ? -1 : 1);
                    } else if (w == 0) {
                        android.widget.EditText et = new android.widget.EditText(this);
                        et.setText(g);
                        new AlertDialog.Builder(this).setTitle("שם חדש לקבוצה").setView(et)
                                .setPositiveButton("שמור", (d2, w2) -> {
                                    String nn = et.getText().toString().trim();
                                    if (!nn.isEmpty()) { SchedGroups.rename(this, g, nn); render(); renderHoly(); }
                                }).setNegativeButton("ביטול", null).show();
                    } else if (w == 1) {
                        SchedGroups.rename(this, g, "");
                        render(); renderHoly();
                    } else {
                        new AlertDialog.Builder(this).setTitle("למחוק את כל התזמונים בקבוצה \"" + g + "\"?")
                                .setPositiveButton("מחק הכול", (d2, w2) -> {
                                    JSONArray a = store.list(Store.SCHEDULES);
                                    for (int i = a.length() - 1; i >= 0; i--) {
                                        if (SchedGroups.of(a.optJSONObject(i)).equals(g)) {
                                            Scheduler.cancel(this, a.optJSONObject(i).optInt("id"));
                                            a.remove(i);
                                        }
                                    }
                                    store.saveList(Store.SCHEDULES, a);
                                    render(); renderHoly();
                                }).setNegativeButton("ביטול", null).show();
                    }
                }).show();
    }

    private android.view.View scheduleCard(JSONObject s, boolean inGroup, boolean canUp, boolean canDown) {
        LinearLayout card = wcard();
        int cp = Ui.dp(this, 12);
        card.setPadding(cp + Ui.dp(this, 2), cp, cp + Ui.dp(this, 2), cp);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(-1, -2);
        if (inGroup) clp.setMarginStart(Ui.dp(this, 12));
        clp.bottomMargin = Ui.dp(this, 10);
        card.setLayoutParams(clp);
        LinearLayout r = Ui.row(this);
        boolean en = s.optBoolean("enabled", true);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        String nm = s.optString("name", "").trim();
        if (nm.isEmpty() && s.optBoolean("timer")) nm = "⏱️ טיימר כיבוי – " + targetName(s);
        if (!nm.isEmpty()) {
            // כותרת בולטת: מודגשת, גדולה ובצבע הדגשה
            TextView title = Ui.text(this, nm, 16.5f, en ? W_ACCENT : Ui.MUTED, true);
            title.setPadding(0, 0, 0, Ui.dp(this, 2));
            texts.addView(title);
        }
        TextView t = Ui.text(this, Scheduler.describe(s, store.acs().size() > 1 ? targetName(s) : null), 13.5f, en ? Ui.TEXT : Ui.MUTED, false);
        t.setLineSpacing(Ui.dp(this, 2), 1f);
        texts.addView(t);
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        Ui.styleSwitch(sw);   // ירוק = פעיל, אפור = כבוי
        sw.setChecked(en);
        sw.setOnCheckedChangeListener((v, on) -> {
            try { s.put("enabled", on); s.remove("done_on"); s.remove("done_off"); } catch (Exception ignored) {}
            save(s);
        });
        r.addView(sw);
        // חיצים להזזה למעלה / למטה בתוך אותה קבוצה
        LinearLayout arrows = new LinearLayout(this);
        arrows.setOrientation(LinearLayout.VERTICAL);
        Button up = wsoft("▲"), down = wsoft("▼");
        for (Button b2 : new Button[]{up, down}) {
            b2.setTextSize(14);
            b2.setPadding(0, 0, 0, 0);
            b2.setMinWidth(0); b2.setMinimumWidth(0);
            b2.setMinHeight(0); b2.setMinimumHeight(0);
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(Ui.dp(this, 40), Ui.dp(this, 34));
            al.topMargin = Ui.dp(this, 2);
            arrows.addView(b2, al);
        }
        up.setVisibility(canUp ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
        down.setVisibility(canDown ? android.view.View.VISIBLE : android.view.View.INVISIBLE);
        up.setOnClickListener(v -> moveSchedule(s.optInt("id"), -1));
        down.setOnClickListener(v -> moveSchedule(s.optInt("id"), 1));
        LinearLayout.LayoutParams arl = new LinearLayout.LayoutParams(-2, -2);
        arl.setMarginStart(Ui.dp(this, 6));
        r.addView(arrows, arl);
        card.addView(r);
        card.setOnClickListener(v -> { if (!s.optBoolean("timer")) editDialog(s); });
        card.setOnLongClickListener(v -> {
            new AlertDialog.Builder(this).setTitle("למחוק את התזמון?")
                    .setPositiveButton("מחק", (d, w) -> delete(s.optInt("id")))
                    .setNegativeButton("ביטול", null).show();
            return true;
        });
        return card;
    }

    // ===== סדר וכיווץ =====
    private boolean isCollapsed(String g) {
        JSONArray a = store.list("sched_collapsed");
        for (int i = 0; i < a.length(); i++) if (a.optString(i).equals(g)) return true;
        return false;
    }

    private void setCollapsed(String g, boolean c) {
        JSONArray a = store.list("sched_collapsed"), out = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.optString(i).equals(g)) out.put(a.optString(i));
        if (c) out.put(g);
        store.saveList("sched_collapsed", out);
    }

    /** מזיז תזמון צעד אחד למעלה (-1) או למטה (+1) בתוך הקבוצה שלו (או בתוך "ללא קבוצה"). */
    private void moveSchedule(int id, int dir) {
        JSONArray a = store.list(Store.SCHEDULES);
        int from = -1;
        for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i).optInt("id") == id) from = i;
        if (from < 0) return;
        String g = SchedGroups.of(a.optJSONObject(from));
        int to = from + dir;
        while (to >= 0 && to < a.length() && !SchedGroups.of(a.optJSONObject(to)).equals(g)) to += dir;
        if (to < 0 || to >= a.length()) return;
        try {
            JSONObject tmp = a.optJSONObject(from);
            a.put(from, a.optJSONObject(to));
            a.put(to, tmp);
        } catch (Exception ignored) {}
        store.saveList(Store.SCHEDULES, a);
        render();
    }

    /** מזיז קבוצה שלמה למעלה / למטה בין הקבוצות. */
    private void moveGroup(String g, int dir) {
        java.util.List<String> order = SchedGroups.names(this);
        int i = order.indexOf(g), j = i + dir;
        if (i < 0 || j < 0 || j >= order.size()) return;
        order.set(i, order.get(j));
        order.set(j, g);
        JSONArray a = store.list(Store.SCHEDULES), out = new JSONArray();
        for (String name : order)
            for (int k = 0; k < a.length(); k++) if (SchedGroups.of(a.optJSONObject(k)).equals(name)) out.put(a.optJSONObject(k));
        for (int k = 0; k < a.length(); k++) if (SchedGroups.of(a.optJSONObject(k)).isEmpty()) out.put(a.optJSONObject(k));
        store.saveList(Store.SCHEDULES, out);
        render();
    }

    // ===== תזכורת לפני שבת וחג =====
    private void renderHoly() {
        if (holyCard == null) return;
        holyCard.removeAllViews();
        HolyReminder.Cfg cfg = HolyReminder.load(this);
        LinearLayout r = Ui.row(this);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.addView(Ui.text(this, "🕯️ תזכורת לפני שבת וחג", 15.5f, Ui.TEXT, true));
        String sub;
        if (!cfg.enabled) sub = "כבויה";
        else {
            HolyReminder.Occ n = HolyReminder.next(this);
            sub = n == null ? "אין מועד קרוב" : "הבאה: " + HolyReminder.whenText(n.when);
        }
        texts.addView(Ui.text(this, sub, 13, Ui.MUTED, false));
        r.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        Switch sw = new Switch(this);
        Ui.styleSwitch(sw);   // ירוק = פעיל, אפור = כבוי
        sw.setChecked(cfg.enabled);
        sw.setOnCheckedChangeListener((v, on) -> {
            HolyReminder.Cfg c2 = HolyReminder.load(this);
            c2.enabled = on;
            HolyReminder.save(this, c2);
            if (on) askNotifPermission();
            renderHoly();
        });
        r.addView(sw);
        holyCard.addView(r);
        holyCard.setOnClickListener(v -> holyDialog());

    }

    private void askNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 77);
    }

    private void holyDialog() {
        HolyReminder.Cfg cfg = HolyReminder.load(this);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        v.setPadding(p, p / 2, p, 0);
        v.setLayoutDirection(LinearLayout.LAYOUT_DIRECTION_RTL);

        v.addView(Ui.text(this, "ביום שלפני שבת או יום טוב תקפוץ התראה – גם כשהאפליקציה סגורה. ימי החג נבדקים ב-Hebcal (לוח ארץ ישראל). חג שצמוד לשבת מקבל תזכורת אחת, ביום שלפני.", 13, Ui.MUTED, false));
        Ui.spacer(v, 8);

        android.widget.CheckBox en = cb("🔔 תזכורת פעילה", cfg.enabled);
        android.widget.CheckBox sh = cb("🕯️ בערב שבת (יום שישי)", cfg.shabbat);
        android.widget.CheckBox yt = cb("🍷 בערב יום טוב", cfg.yomtov);
        v.addView(en); v.addView(sh); v.addView(yt);
        Ui.spacer(v, 8);

        final int[] tm = {cfg.hour, cfg.minute};
        LinearLayout tr = Ui.row(this);
        tr.addView(Ui.text(this, "שעת התזכורת", 16, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
        Button tb = wsoft(fmt(tm));
        tb.setTextSize(18);
        tb.setOnClickListener(x -> pickTime(tm, tb));
        tr.addView(tb);
        v.addView(tr);
        Ui.spacer(v, 10);

        // קבוצת תזמונים להפעלה מתוך ההתראה
        java.util.List<String> gs = SchedGroups.names(this);
        final String[] grp = {cfg.schedGroup};
        if (!gs.isEmpty()) {
            v.addView(Ui.label(this, "כפתור בהתראה להפעלת קבוצת תזמונים"));
            android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
            java.util.List<String> opts = new java.util.ArrayList<>();
            opts.add("");
            opts.addAll(gs);
            int rid = 3000;
            for (String g : opts) {
                android.widget.RadioButton rb = new android.widget.RadioButton(this);
                rb.setText(g.isEmpty() ? "בלי" : "📁 " + g);
                rb.setTextSize(15);
                rb.setTextColor(Ui.TEXT);
                rb.setId(rid++);
                rb.setOnClickListener(x -> grp[0] = g);
                rg.addView(rb);
                if (g.equals(grp[0]) || (g.isEmpty() && !gs.contains(grp[0]))) rb.setChecked(true);
            }
            v.addView(rg);
        } else {
            v.addView(Ui.text(this, "טיפ: אם תשים תזמונים בקבוצה (למשל \"שבת\"), תוכל להפעיל אותה ישר מההתראה.", 12.5f, Ui.MUTED, false));
        }
        Ui.spacer(v, 10);

        // תאריכים נוספים
        v.addView(Ui.label(this, "תאריכים נוספים"));
        final JSONArray extra = cfg.extra;
        LinearLayout exList = new LinearLayout(this);
        exList.setOrientation(LinearLayout.VERTICAL);
        v.addView(exList);
        Runnable[] paint = new Runnable[1];
        paint[0] = () -> {
            exList.removeAllViews();
            if (extra.length() == 0) exList.addView(Ui.text(this, "אין", 13, Ui.MUTED, false));
            for (int i = 0; i < extra.length(); i++) {
                JSONObject e = extra.optJSONObject(i);
                final int idx = i;
                LinearLayout row = Ui.row(this);
                String lbl = e.optString("label", "").trim();
                String[] ymd = e.optString("date").split("-");
                String txt = (ymd.length == 3 ? Integer.parseInt(ymd[2]) + "/" + Integer.parseInt(ymd[1]) + "/" + ymd[0] : e.optString("date"))
                        + String.format(" %02d:%02d", e.optInt("hour"), e.optInt("minute")) + (lbl.isEmpty() ? "" : " · " + lbl);
                row.addView(Ui.text(this, "📅 " + txt, 15, Ui.TEXT, false), new LinearLayout.LayoutParams(0, -2, 1f));
                Button del = wsoft("✕");
                del.setOnClickListener(x -> { extra.remove(idx); paint[0].run(); });
                row.addView(del);
                exList.addView(row);
            }
        };
        paint[0].run();
        Button addEx = wsoft("＋ הוסף תאריך");
        addEx.setOnClickListener(x -> {
            Calendar now = Calendar.getInstance();
            new android.app.DatePickerDialog(this, (dp, y, m, d) -> {
                int[] t2 = {tm[0], tm[1]};
                new android.app.TimePickerDialog(this, (tp, h, mi) -> {
                    android.widget.EditText et = new android.widget.EditText(this);
                    et.setHint("כותרת (לא חובה), למשל: אורחים בשבת");
                    new AlertDialog.Builder(this).setTitle("כותרת לתזכורת").setView(et)
                            .setPositiveButton("הוסף", (d3, w3) -> {
                                try {
                                    JSONObject e = new JSONObject();
                                    e.put("date", String.format(java.util.Locale.US, "%04d-%02d-%02d", y, m + 1, d));
                                    e.put("hour", h); e.put("minute", mi);
                                    e.put("label", et.getText().toString().trim());
                                    extra.put(e);
                                } catch (Exception ignored) {}
                                paint[0].run();
                            }).setNegativeButton("ביטול", null).show();
                }, t2[0], t2[1], true).show();
            }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show();
        });
        v.addView(addEx, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(v, 10);

        Button test = wsoft("🔔 שלח התראת בדיקה עכשיו");
        test.setOnClickListener(x -> {
            askNotifPermission();
            HolyReminder.Occ n = HolyReminder.next(this);
            HolyReminder.show(this, n != null ? n.title : "🕯️ בדיקת תזכורת", "בדיקה: כך תיראה התזכורת לפני שבת וחג.");
        });
        v.addView(test, new LinearLayout.LayoutParams(-1, -2));
        Button refresh = wsoft("🔄 רענן לוח חגים מ-Hebcal");
        refresh.setOnClickListener(x -> {
            Toast.makeText(this, "מוריד לוח חגים…", Toast.LENGTH_SHORT).show();
            new Thread(() -> {
                boolean ok = HolyReminder.fetch(this);
                HolyReminder.schedule(this);
                runOnUiThread(() -> {
                    Toast.makeText(this, ok ? "✅ לוח החגים עודכן" : "לא הצלחתי להתחבר ל-Hebcal", Toast.LENGTH_LONG).show();
                    renderHoly();
                });
            }).start();
        });
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
        rl.topMargin = Ui.dp(this, 6);
        v.addView(refresh, rl);
        Ui.spacer(v, 12);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        new AlertDialog.Builder(this).setTitle("תזכורת לפני שבת וחג").setView(sv)
                .setPositiveButton("שמור", (d, w) -> {
                    HolyReminder.Cfg c2 = HolyReminder.load(this);
                    c2.enabled = en.isChecked();
                    c2.shabbat = sh.isChecked();
                    c2.yomtov = yt.isChecked();
                    c2.hour = tm[0]; c2.minute = tm[1];
                    c2.schedGroup = grp[0] == null ? "" : grp[0];
                    c2.extra = extra;
                    HolyReminder.save(this, c2);
                    if (c2.enabled) askNotifPermission();
                    HolyReminder.refreshAsync(this, false);
                    renderHoly();
                    Toast.makeText(this, "נשמר", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("ביטול", null).show();
    }

    private android.widget.CheckBox cb(String text, boolean on) {
        android.widget.CheckBox c = new android.widget.CheckBox(this);
        c.setText(text);
        c.setTextSize(16);
        c.setTextColor(Ui.TEXT);
        c.setChecked(on);
        return c;
    }

    private void delete(int id) {
        Scheduler.cancel(this, id);
        JSONArray a = store.list(Store.SCHEDULES);
        for (int i = a.length() - 1; i >= 0; i--) if (a.optJSONObject(i).optInt("id") == id) a.remove(i);
        store.saveList(Store.SCHEDULES, a);
        render();
    }

    private void editDialog() { editDialog(null); }

    private void editDialog(JSONObject existing) {
        AcState cur = store.current().state;
        final JSONObject s;
        try {
            if (existing != null) s = existing;
            else {
                s = new JSONObject();
                s.put("id", store.nextId());
                s.put("enabled", true);
                s.put("onOn", true); s.put("onHour", 7); s.put("onMinute", 0);
                s.put("offOn", false); s.put("offHour", 8); s.put("offMinute", 0);
                s.put("days", 0x7F);
                s.put("acId", store.current().id);
                s.put("temp", cur.temp); s.put("mode", cur.mode); s.put("fan", cur.fan); s.put("swing", cur.swing);
            }
        } catch (Exception e) { return; }
        Scheduler.normalize(s);

        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        v.setPadding(p, p / 2, p, 0);
        v.setLayoutDirection(LinearLayout.LAYOUT_DIRECTION_RTL);

        // שם התזמון (לא חובה)
        android.widget.EditText nameEt = new android.widget.EditText(this);
        nameEt.setHint("שם התזמון (לא חובה), למשל: לילה בחדר הורים");
        nameEt.setText(s.optString("name", ""));
        nameEt.setTextColor(Ui.TEXT);
        nameEt.setHintTextColor(Ui.MUTED);
        v.addView(nameEt);
        Ui.spacer(v, 8);

        // קבוצת תזמונים (לא חובה) – כדי להפעיל / לבטל כמה תזמונים יחד
        v.addView(Ui.label(this, "קבוצת תזמונים (לא חובה)"));
        android.widget.EditText grpEt = new android.widget.EditText(this);
        grpEt.setHint("למשל: שבת, חורף, חופש");
        grpEt.setText(SchedGroups.of(s));
        grpEt.setTextColor(Ui.TEXT);
        grpEt.setHintTextColor(Ui.MUTED);
        v.addView(grpEt);
        java.util.List<String> existingGroups = SchedGroups.names(this);
        if (!existingGroups.isEmpty()) {
            // כפתורי בחירה מהירה, 3 בשורה (בלי גלילה הצידה)
            java.util.List<String> opts = new java.util.ArrayList<>(existingGroups);
            opts.add("");
            LinearLayout chips = null;
            for (int i = 0; i < opts.size(); i++) {
                if (i % 3 == 0) {
                    chips = Ui.row(this);
                    LinearLayout.LayoutParams rl2 = new LinearLayout.LayoutParams(-1, -2);
                    rl2.topMargin = Ui.dp(this, 4);
                    v.addView(chips, rl2);
                }
                final String g = opts.get(i);
                Button chip = wsoft(g.isEmpty() ? "בלי קבוצה" : "📁 " + g);
                chip.setTextSize(13);
                Ui.fitTwoLines(chip);   // שם ארוך: 2 שורות וכתב קטן יותר, בלי "…"
                chip.setOnClickListener(x -> grpEt.setText(g));
                Ui.addWeighted(chips, chip, 3);
            }
            for (int k = opts.size() % 3; k != 0 && k < 3; k++) {  // ריפוד השורה האחרונה כדי שהכפתורים יהיו ברוחב שווה
                android.view.View sp = new android.view.View(this);
                Ui.addWeighted(chips, sp, 3);
            }
        }
        Ui.spacer(v, 8);

        // בחירת יעד: מזגן בודד או קבוצה
        java.util.List<AcConfig> all = store.acs();
        org.json.JSONArray groups = store.groups();
        final int[] acId = {s.optInt("acId", store.current().id)};
        final int[] groupId = {s.optInt("groupId", existing == null ? store.currentGroup() : 0)};
        if (all.size() > 1) {
            v.addView(Ui.label(this, "על מה התזמון?"));
            android.widget.RadioGroup rg = new android.widget.RadioGroup(this);
            int rid = 1000;
            for (int i = 0; i < groups.length(); i++) {
                JSONObject g = groups.optJSONObject(i);
                android.widget.RadioButton rb = new android.widget.RadioButton(this);
                rb.setText("👥 " + g.optString("name"));
                rb.setTextSize(16);
                rb.setId(rid++);
                final int gid = g.optInt("id");
                rb.setOnClickListener(x -> groupId[0] = gid);
                rg.addView(rb);
                if (groupId[0] == gid) rb.setChecked(true);
            }
            for (AcConfig a : all) {
                android.widget.RadioButton rb = new android.widget.RadioButton(this);
                rb.setText(a.name);
                rb.setTextSize(16);
                rb.setId(rid++);
                rb.setOnClickListener(x -> { groupId[0] = 0; acId[0] = a.id; });
                rg.addView(rb);
                if (groupId[0] == 0 && acId[0] == a.id) rb.setChecked(true);
            }
            v.addView(rg);
            Ui.spacer(v, 8);
        }

        // שעת הדלקה ושעת כיבוי - כל אחת אפשר לסמן או לא
        final boolean[] onOn = {Scheduler.partOn(s, Scheduler.ON)}, offOn = {Scheduler.partOn(s, Scheduler.OFF)};
        final int[] onT = {Scheduler.hour(s, Scheduler.ON), Scheduler.minute(s, Scheduler.ON)};
        final int[] offT = {Scheduler.hour(s, Scheduler.OFF), Scheduler.minute(s, Scheduler.OFF)};
        LinearLayout onOpts = new LinearLayout(this);
        onOpts.setOrientation(LinearLayout.VERTICAL);

        LinearLayout onRow = Ui.row(this);
        android.widget.CheckBox onCb = new android.widget.CheckBox(this);
        onCb.setText("🟢 הדלקה בשעה");
        onCb.setTextColor(Ui.TEXT);
        onCb.setTextSize(16);
        onCb.setChecked(onOn[0]);
        Button onTime = wsoft(fmt(onT));
        onTime.setTextSize(18);
        onTime.setOnClickListener(x -> pickTime(onT, onTime));
        onRow.addView(onCb, new LinearLayout.LayoutParams(0, -2, 1f));
        onRow.addView(onTime);
        v.addView(onRow);

        LinearLayout offRow = Ui.row(this);
        android.widget.CheckBox offCb = new android.widget.CheckBox(this);
        offCb.setText("🔴 כיבוי בשעה");
        offCb.setTextColor(Ui.TEXT);
        offCb.setTextSize(16);
        offCb.setChecked(offOn[0]);
        Button offTime = wsoft(fmt(offT));
        offTime.setTextSize(18);
        offTime.setOnClickListener(x -> pickTime(offT, offTime));
        offRow.addView(offCb, new LinearLayout.LayoutParams(0, -2, 1f));
        offRow.addView(offTime);
        LinearLayout.LayoutParams orl = new LinearLayout.LayoutParams(-1, -2);
        orl.topMargin = Ui.dp(this, 6);
        v.addView(offRow, orl);

        onCb.setOnCheckedChangeListener((b2, c2) -> {
            onOn[0] = c2;
            onTime.setEnabled(c2);
            onTime.setAlpha(c2 ? 1f : 0.4f);
            onOpts.setVisibility(c2 ? android.view.View.VISIBLE : android.view.View.GONE);
        });
        offCb.setOnCheckedChangeListener((b2, c2) -> {
            offOn[0] = c2;
            offTime.setEnabled(c2);
            offTime.setAlpha(c2 ? 1f : 0.4f);
        });
        onTime.setEnabled(onOn[0]); onTime.setAlpha(onOn[0] ? 1f : 0.4f);
        offTime.setEnabled(offOn[0]); offTime.setAlpha(offOn[0] ? 1f : 0.4f);
        Ui.spacer(v, 10);

        v.addView(Ui.label(this, "ימים (בלי בחירה = פעם אחת)"));
        final int[] days = {s.optInt("days")};
        LinearLayout dr = Ui.row(this);
        Button[] db = new Button[7];
        for (int i = 0; i < 7; i++) {
            final int d = i;
            db[i] = wsoft(Scheduler.DAY_NAMES[i]);
            db[i].setPadding(0, 0, 0, 0);
            db[i].setOnClickListener(x -> { days[0] ^= (1 << d); paintDays(db, days[0]); });
            Ui.addWeighted(dr, db[i], 2);
        }
        paintDays(db, days[0]);
        v.addView(dr);
        Ui.spacer(v, 10);

        onOpts.setVisibility(onOn[0] ? android.view.View.VISIBLE : android.view.View.GONE);
        onOpts.addView(Ui.label(this, "הגדרות ההדלקה"));
        // ⭐ ברירת המחדל של כל מזגן (2026-12-27) - בתזמון חדש מסומן מראש
        android.widget.CheckBox useDef = new android.widget.CheckBox(this);
        useDef.setText("⭐ ברירת המחדל של כל מזגן");
        useDef.setTextSize(16);
        useDef.setTextColor(Ui.TEXT);
        useDef.setChecked(existing == null || s.optBoolean("useDefaults", false));
        onOpts.addView(useDef);
        onOpts.addView(Ui.text(this, "מזגן שלא נקבעה לו ברירת מחדל יקבל את ההגדרות שלמטה.", 12, Ui.MUTED, false));
        LinearLayout manual = new LinearLayout(this);
        manual.setOrientation(LinearLayout.VERTICAL);
        onOpts.addView(manual);
        useDef.setOnCheckedChangeListener((cb, on) -> manual.setAlpha(on ? 0.5f : 1f));
        manual.setAlpha(useDef.isChecked() ? 0.5f : 1f);
        manual.addView(Ui.label(this, "טמפרטורה"));
        NumberPicker np = new NumberPicker(this);
        np.setMinValue(16); np.setMaxValue(30);
        np.setValue(s.optInt("temp", 24));
        manual.addView(np);
        manual.addView(Ui.label(this, "מצב"));
        final int[] mode = {s.optInt("mode", 1)}, fan = {s.optInt("fan", 0)}, swing = {s.optInt("swing", 0)};
        Ui.Segmented ms = new Ui.Segmented(this, AcState.MODE_NAMES, i -> mode[0] = i);
        ms.select(mode[0]);
        manual.addView(ms.view);
        Ui.spacer(manual, 8);
        manual.addView(Ui.label(this, "מאוורר"));
        Ui.Segmented fs = new Ui.Segmented(this, AcState.FAN_NAMES, i -> fan[0] = i);
        fs.select(fan[0]);
        manual.addView(fs.view);
        Ui.spacer(manual, 8);
        manual.addView(Ui.label(this, "נדנוד תריסים"));
        Ui.Segmented ss = new Ui.Segmented(this, AcState.SWING_NAMES, i -> swing[0] = i);
        ss.select(swing[0]);
        manual.addView(ss.view);
        v.addView(onOpts);
        Ui.spacer(v, 12);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(v);
        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "תזמון חדש" : "עריכת תזמון")
                .setView(sv)
                .setPositiveButton("שמור", (d, w) -> {
                    if (!onOn[0] && !offOn[0]) {
                        Toast.makeText(this, "סמן הדלקה, כיבוי או שניהם", Toast.LENGTH_LONG).show();
                        return;
                    }
                    try {
                        s.put("onOn", onOn[0]); s.put("onHour", onT[0]); s.put("onMinute", onT[1]);
                        s.put("offOn", offOn[0]); s.put("offHour", offT[0]); s.put("offMinute", offT[1]);
                        s.remove("done_on"); s.remove("done_off");
                        s.put("days", days[0]);
                        s.put("temp", np.getValue());
                        s.put("mode", mode[0]);
                        s.put("fan", fan[0]);
                        s.put("swing", swing[0]);
                        s.put("useDefaults", useDef.isChecked());
                        s.put("enabled", true);
                        s.put("acId", acId[0]);
                        s.put("name", nameEt.getText().toString().trim());
                        s.put("sgroup", grpEt.getText().toString().trim());
                        s.put("groupId", groupId[0]);
                    } catch (Exception ignored) {}
                    save(s);
                })
                .setNegativeButton("ביטול", null)
                .show();
    }

    private static String fmt(int[] t) { return String.format("%02d:%02d", t[0], t[1]); }

    private void pickTime(int[] t, Button b) {
        new android.app.TimePickerDialog(this, (tp, h, m) -> { t[0] = h; t[1] = m; b.setText(fmt(t)); },
                t[0], t[1], true).show();
    }

    private void paintDays(Button[] db, int days) {
        for (int i = 0; i < 7; i++) {
            boolean on = (days & (1 << i)) != 0;
            db[i].setBackground(Ui.round(on ? W_ACCENT : W_SOFT, Ui.dp(this, 10)));
            db[i].setTextColor(on ? 0xFFFFFFFF : W_ACCENT);
        }
    }
}
