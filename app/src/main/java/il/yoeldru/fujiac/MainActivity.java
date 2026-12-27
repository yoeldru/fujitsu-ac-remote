// נכתב: 2026-11-05 07:54 (שעון ישראל) · עודכן: 2026-12-27 11:00 - כפתורי הדלק/כבה תמיד פעילים ובצבע מלא · 2026-12-27 17:50 - שמות ארוכים בשתי שורות בכתב קטן יותר · בלי גלילה לרוחב, חיווי דולק/כבוי חי לטורנדו
// המסך הראשי: הדלקה/כיבוי, טמפרטורה, מצב, מאוורר, תריסים, מועדפים.
package il.yoeldru.fujiac;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import il.yoeldru.fujiac.core.FujitsuIr;

public class MainActivity extends Activity {
    private Store store;
    private AcConfig ac;
    /** המזגנים שהמסך שולט בהם עכשיו: מזגן אחד, או כל חברי הקבוצה. */
    private List<AcConfig> targets;
    private JSONObject group;
    /** מזגנים בקבוצה שהיו כבויים - בשליחה הבאה יקבלו פקודת הדלקה. */
    private final Set<Integer> needOn = new HashSet<>();
    private AcState st;
    private LinearLayout acRow, updateCard;
    private Button gear;
    private TextView updateText;
    private TextView tempView, statusView, titleView, offHint;
    private Button powerBtn, offBtn;
    private Ui.Segmented modeSeg, fanSeg, swingSeg;
    private LinearLayout favRow;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean pending = false;
    private final Runnable pendingSend = () -> { pending = false; sendState(false); };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        store = new Store(this);
        load();
        build();
        if (!ac.hasDevice()) startActivity(new Intent(this, SettingsActivity.class));
        // תזכורת לפני שבת וחג: רענון לוח Hebcal ברקע + הרשאת התראות (אנדרואיד 13+)
        HolyReminder.refreshAsync(this, false);
        if (android.os.Build.VERSION.SDK_INT >= 33 && HolyReminder.load(this).enabled
                && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 77);
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
        titleView.setText(title());
        renderAcs();
        refresh();
        renderFavorites();
        readLive();
        readOthers();
        h.removeCallbacks(liveTick);
        h.postDelayed(liveTick, 60_000);
        UpdateUi.quietCheck(info -> {
            boolean has = info != null && info.isNewer();
            updateCard.setVisibility(has ? android.view.View.VISIBLE : android.view.View.GONE);
            gear.setText(has ? "⚙️ הגדרות 🔴" : "⚙️ הגדרות");
            if (has) updateText.setText("🔴 עדכון זמין – גרסה 1.0." + info.build);
        });
    }

    private void build() {
        LinearLayout col = Ui.screen(this);

        // כותרת
        LinearLayout head = Ui.row(this);
        titleView = Ui.text(this, title(), 24, Ui.TEXT, true);
        head.addView(titleView, new LinearLayout.LayoutParams(0, -2, 1f));
        gear = Ui.soft(this, "⚙️ הגדרות");
        gear.setTextSize(13);
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        head.addView(gear);
        col.addView(head);
        Ui.spacer(col, 10);

        // כרטיס עדכון (מוצג רק כשיש גרסה חדשה)
        updateCard = Ui.card(this);
        updateCard.setBackground(Ui.round(Ui.ACCENT_SOFT, Ui.dp(this, 18)));
        LinearLayout ur = Ui.row(this);
        updateText = Ui.text(this, "🔴 עדכון זמין", 15, Ui.ACCENT, true);
        ur.addView(updateText, new LinearLayout.LayoutParams(0, -2, 1f));
        Button upd = Ui.primary(this, "עדכן");
        upd.setOnClickListener(v -> { if (UpdateUi.lastInfo != null) UpdateUi.offer(this, UpdateUi.lastInfo); });
        ur.addView(upd);
        updateCard.addView(ur);
        updateCard.setVisibility(android.view.View.GONE);
        col.addView(updateCard);

        // בחירת מזגן או קבוצה (מוצג כשיש יותר ממזגן אחד)
        // בלי גלילה הצידה: הכפתורים נשברים לשורות של 3 (2026-12-27)
        acRow = new LinearLayout(this);
        acRow.setOrientation(LinearLayout.VERTICAL);
        col.addView(acRow, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(col, 10);

        // כרטיס ראשי: טמפרטורה + הפעלה
        LinearLayout main = Ui.card(this);
        main.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout tRow = Ui.row(this);
        tRow.setGravity(Gravity.CENTER);
        Button minus = Ui.soft(this, "−");
        minus.setTextSize(28);
        Button plus = Ui.soft(this, "+");
        plus.setTextSize(28);
        tempView = Ui.text(this, "24°", 64, Ui.TEXT, true);
        tempView.setGravity(Gravity.CENTER);
        // ב-RTL: פלוס מימין, מינוס משמאל
        tRow.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        tRow.addView(tempView, new LinearLayout.LayoutParams(0, -2, 1f));
        tRow.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 64), Ui.dp(this, 64)));
        plus.setOnClickListener(v -> changeTemp(1));
        minus.setOnClickListener(v -> changeTemp(-1));
        main.addView(tRow);
        offHint = Ui.text(this, "", 13, Ui.MUTED, false);
        offHint.setGravity(Gravity.CENTER);
        main.addView(offHint, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(main, 10);
        // שני כפתורים קבועים: הדלקה וכיבוי שולחים תמיד, בלי קשר למה שהאפליקציה חושבת
        // (למשל כשמישהו הדליק מהשלט המקורי)
        LinearLayout pr = Ui.row(this);
        powerBtn = Ui.button(this, "⏻  הדלק", Ui.ON, Color.WHITE);
        powerBtn.setTextSize(18);
        powerBtn.setOnClickListener(v -> setPower(true));
        offBtn = Ui.button(this, "⏻  כבה", Ui.OFF, Color.WHITE);
        offBtn.setTextSize(18);
        offBtn.setOnClickListener(v -> setPower(false));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f);
        plp.setMarginEnd(Ui.dp(this, 5));
        pr.addView(powerBtn, plp);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, Ui.dp(this, 56), 1f);
        olp.setMarginStart(Ui.dp(this, 5));
        pr.addView(offBtn, olp);
        main.addView(pr);
        col.addView(main);

        // מצב
        LinearLayout modeCard = Ui.card(this);
        modeCard.addView(Ui.label(this, "מצב"));
        String[] modes = new String[5];
        for (int i = 0; i < 5; i++) modes[i] = AcState.MODE_ICONS[i] + "\n" + AcState.MODE_NAMES[i];
        modeSeg = new Ui.Segmented(this, modes, i -> { st.mode = i; changed(); });
        modeCard.addView(modeSeg.view);
        Ui.spacer(modeCard, 14);
        modeCard.addView(Ui.label(this, "מהירות מאוורר"));
        fanSeg = new Ui.Segmented(this, AcState.FAN_NAMES, i -> { st.fan = i; changed(); });
        modeCard.addView(fanSeg.view);
        col.addView(modeCard);

        // תריסים
        LinearLayout louver = Ui.card(this);
        louver.addView(Ui.label(this, "תריסים – נדנוד אוטומטי"));
        swingSeg = new Ui.Segmented(this, AcState.SWING_NAMES, i -> { st.swing = i; changed(); });
        louver.addView(swingSeg.view);
        Ui.spacer(louver, 14);
        louver.addView(Ui.label(this, "תריסים – כיוון ידני (כל לחיצה = צעד אחד)"));
        LinearLayout stepRow = Ui.row(this);
        Button vert = Ui.primary(this, "↕️  למעלה / למטה");
        Button horiz = Ui.primary(this, "↔️  ימינה / שמאלה");
        vert.setOnClickListener(v -> sendShort(FujitsuIr.CMD_STEP_VERT, "התריס האנכי זז צעד"));
        horiz.setOnClickListener(v -> sendShort(FujitsuIr.CMD_STEP_HORIZ, "התריס האופקי זז צעד"));
        Ui.addWeighted(stepRow, vert, 4);
        Ui.addWeighted(stepRow, horiz, 4);
        louver.addView(stepRow);
        col.addView(louver);

        // מיוחדים
        LinearLayout extra = Ui.card(this);
        extra.addView(Ui.label(this, "מצבים מיוחדים"));
        LinearLayout exRow = Ui.row(this);
        Button eco = Ui.soft(this, "🍃 אקונומי");
        Button pow = Ui.soft(this, "⚡ עוצמתי");
        eco.setOnClickListener(v -> sendShort(FujitsuIr.CMD_ECONO, "מצב אקונומי הוחלף"));
        pow.setOnClickListener(v -> sendShort(FujitsuIr.CMD_POWERFUL, "מצב עוצמתי הוחלף"));
        Ui.addWeighted(exRow, eco, 4);
        Ui.addWeighted(exRow, pow, 4);
        extra.addView(exRow);
        Ui.spacer(extra, 8);
        // תצוגת המזגן (המסך/הנוריות) - כדי שלא יפריע לישון
        Button disp = Ui.soft(this, "💡 הדלק / כבה תצוגה במזגן");
        disp.setOnClickListener(v -> toggleDisplay());
        disp.setOnLongClickListener(v -> {
            if (targets.size() == 1 && !targets.get(0).isWifi()) learnDisplay(targets.get(0));
            return true;
        });
        extra.addView(disp, new LinearLayout.LayoutParams(-1, -2));
        col.addView(extra);

        // מועדפים
        LinearLayout fav = Ui.card(this);
        LinearLayout favHead = Ui.row(this);
        favHead.addView(Ui.label(this, "מועדפים"), new LinearLayout.LayoutParams(0, -2, 1f));
        Button saveFav = Ui.soft(this, "＋ שמור מצב נוכחי");
        saveFav.setTextSize(12.5f);
        saveFav.setOnClickListener(v -> addFavorite());
        favHead.addView(saveFav);
        fav.addView(favHead);
        Ui.spacer(fav, 6);
        favRow = new LinearLayout(this);
        favRow.setOrientation(LinearLayout.VERTICAL);
        fav.addView(favRow, new LinearLayout.LayoutParams(-1, -2));
        col.addView(fav);

        // ניווט
        LinearLayout nav = Ui.row(this);
        Button sched = Ui.soft(this, "⏰ תזמונים וטיימר");
        Button learn = Ui.soft(this, "🎓 כפתורים נלמדים");
        sched.setOnClickListener(v -> startActivity(new Intent(this, SchedulesActivity.class)));
        learn.setOnClickListener(v -> startActivity(new Intent(this, LearnActivity.class)));
        Ui.addWeighted(nav, sched, 4);
        Ui.addWeighted(nav, learn, 4);
        col.addView(nav);
        Ui.spacer(col, 14);

        statusView = Ui.text(this, "", 13, Ui.MUTED, false);
        statusView.setGravity(Gravity.CENTER);
        col.addView(statusView, new LinearLayout.LayoutParams(-1, -2));
    }

    private void load() {
        int gid = store.currentGroup();
        group = gid != 0 ? store.group(gid) : null;
        List<AcConfig> m = store.members(group);
        if (group != null && !m.isEmpty()) {
            targets = m;
            ac = m.get(0);
            st = ac.state.copy();
            boolean anyOn = false;
            for (AcConfig t : m) anyOn |= t.state.power;
            st.power = anyOn;
        } else {
            group = null;
            ac = store.current();
            targets = Collections.singletonList(ac);
            st = ac.state.copy();
        }
    }

    private String title() {
        return group != null ? "👥 " + group.optString("name") : ac.name;
    }

    private void renderAcs() {
        acRow.removeAllViews();
        List<AcConfig> all = store.acs();
        acRow.setVisibility(all.size() > 1 ? android.view.View.VISIBLE : android.view.View.GONE);
        chipCount = 0;
        // קבוצות
        JSONArray groups = store.groups();
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.optJSONObject(i);
            List<AcConfig> m = store.members(g);
            boolean anyOn = false;
            for (AcConfig t : m) anyOn |= t.state.power;
            boolean sel = group != null && group.optInt("id") == g.optInt("id");
            Button b = chip((anyOn ? "🟢 " : "⚪ ") + "👥 " + g.optString("name"), sel);
            b.setOnClickListener(v -> switchToGroup(g.optInt("id")));
            b.setOnLongClickListener(v -> {
                GroupUi.edit(this, g, id -> afterGroupEdit(id));
                return true;
            });
            addChip(b);
        }
        // מזגנים בודדים
        for (AcConfig a : all) {
            boolean sel = group == null && a.id == ac.id;
            Button b = chip((a.state.power ? "🟢 " : "⚪ ") + a.name, sel);
            b.setOnClickListener(v -> switchTo(a.id));
            b.setOnLongClickListener(v -> { quickOff(a); return true; });
            addChip(b);
        }
        if (all.size() > 1) {
            Button add = chip("＋ קבוצה", false);
            add.setOnClickListener(v -> GroupUi.edit(this, null, id -> afterGroupEdit(id)));
            addChip(add);
        }
        padChips(acRow, chipCount);
    }

    private int chipCount = 0;

    /** מוסיף כפתור לרשת של 3 בשורה (שורה חדשה כל 3). */
    private void addToGrid(LinearLayout box, android.view.View v, int index) {
        LinearLayout row;
        if (index % 3 == 0) {
            row = Ui.row(this);
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, -2);
            if (index > 0) rl.topMargin = Ui.dp(this, 6);
            box.addView(row, rl);
        } else row = (LinearLayout) box.getChildAt(box.getChildCount() - 1);
        if (v instanceof android.widget.TextView) Ui.fitTwoLines((android.widget.TextView) v);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        if (index % 3 != 2) lp.setMarginEnd(Ui.dp(this, 6));
        row.addView(v, lp);
    }

    /** משלים את השורה האחרונה ברווחים, כדי שכל הכפתורים יהיו ברוחב שווה. */
    private void padChips(LinearLayout box, int count) {
        for (int i = count; i % 3 != 0; i++) addToGrid(box, new android.view.View(this), i);
    }

    private Button chip(String text, boolean sel) {
        Button b = Ui.button(this, text, sel ? Ui.ACCENT : Ui.ACCENT_SOFT, sel ? Color.WHITE : Ui.ACCENT);
        b.setTextSize(14);
        return b;
    }

    private void addChip(Button b) {
        addToGrid(acRow, b, chipCount++);
    }

    private void afterGroupEdit(int id) {
        if (id != 0) store.setCurrentGroup(id);
        reloadScreen();
    }

    private void flushPending() {
        if (pending) { h.removeCallbacks(pendingSend); pending = false; sendState(false); }
    }

    private void switchTo(int id) {
        if (group == null && id == ac.id) return;
        flushPending();  // שינוי שממתין נשלח למזגן/לקבוצה הקודמים לפני המעבר
        store.setCurrentGroup(0);
        store.setCurrent(id);
        reloadScreen();
    }

    private void switchToGroup(int gid) {
        if (group != null && group.optInt("id") == gid) return;
        flushPending();
        store.setCurrentGroup(gid);
        reloadScreen();
    }

    private void reloadScreen() {
        needOn.clear();
        load();
        titleView.setText(title());
        renderAcs();
        refresh();
        status("");
        readLive();
    }

    /** מזגני Wi-Fi מדווחים את המצב האמיתי שלהם - מעדכנים את המסך (גם אם שינו בשלט הרגיל). */
    private String ambientText = "";

    private void readLive() {
        ambientText = "";
        for (AcConfig t : new ArrayList<>(targets)) {
            if (!t.isWifi()) continue;
            final int acId = t.id;
            Remote.auxRead(t, (stat, err) -> {
                if (isFinishing()) return;
                AcConfig fresh = store.ac(acId);
                if (fresh == null) return;
                if (stat == null) {
                    if (targets.size() == 1) status("✗ " + fresh.name + ": " + err);
                    return;
                }
                fresh.state = Remote.toAppState(stat, fresh.state);
                store.saveAc(fresh);
                boolean stillHere = false;
                for (AcConfig x : targets) if (x.id == acId) stillHere = true;
                if (!stillHere || pending) return;
                if (stat.ambient != null) ambientText = String.format(java.util.Locale.US, "🌡️ בחדר %.1f° · ", stat.ambient);
                if (stat.viaCloud) ambientText = "☁️ " + ambientText;
                if (targets.size() == 1) {
                    load();
                } else if (fresh.state.power) {
                    st.power = true;
                }
                refresh();
                renderAcs();
            });
        }
    }

    /** חיווי דולק/כבוי אמיתי לכל מזגני ה-Wi-Fi (טורנדו) ברשימה, גם אלה שלא נבחרו (2026-12-27). */
    private void readOthers() {
        for (AcConfig t : store.acs()) {
            if (!t.isWifi()) continue;
            boolean isTarget = false;
            for (AcConfig x : targets) if (x.id == t.id) isTarget = true;
            if (isTarget) continue;   // את הנבחרים כבר קורא readLive
            final int acId = t.id;
            Remote.auxRead(t, (stat, err) -> {
                if (isFinishing() || stat == null) return;
                AcConfig fresh = store.ac(acId);
                if (fresh == null) return;
                boolean was = fresh.state.power;
                fresh.state = Remote.toAppState(stat, fresh.state);
                store.saveAc(fresh);
                if (was != fresh.state.power) renderAcs();
            });
        }
    }

    /** רענון החיווי כל דקה כל עוד המסך פתוח. */
    private final Runnable liveTick = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (!pending) { readLive(); readOthers(); }
            h.postDelayed(this, 60_000);
        }
    };

    @Override
    protected void onPause() {
        super.onPause();
        h.removeCallbacks(liveTick);
    }

    /** שומר את המצב המוצג לכל המזגנים שבשליטה. */
    private void saveAll() {
        for (AcConfig t : targets) {
            if (st.power && !t.state.power) needOn.add(t.id);
            t.state = st.copy();
            store.saveState(t.id, t.state);
        }
    }

    private void refresh() {
        tempView.setText(st.temp + "°");
        tempView.setTextColor(st.power ? (st.mode == FujitsuIr.MODE_HEAT ? Ui.HEAT : Ui.ACCENT) : Ui.MUTED);
        // שני הכפתורים תמיד בצבע מלא ותמיד לחיצים (2026-12-27): אי אפשר לדעת בוודאות מה מצב המזגן,
        // אז אפשר לשלוח הדלקה/כיבוי שוב בכל רגע. המצב האחרון שנשלח מוצג בשורת המצב.
        powerBtn.setBackground(Ui.round(Ui.ON, Ui.dp(this, 16)));
        offBtn.setBackground(Ui.round(Ui.OFF, Ui.dp(this, 16)));
        powerBtn.setAlpha(1f);
        offBtn.setAlpha(1f);
        powerBtn.setEnabled(true);
        offBtn.setEnabled(true);
        String members = "";
        if (group != null) {
            StringBuilder sb = new StringBuilder();
            for (AcConfig t : targets) { if (sb.length() > 0) sb.append(" + "); sb.append(t.name); }
            members = sb + " · ";
        }
        offHint.setText(ambientText + members + (st.power ? "נשלחה הדלקה · " + AcState.MODE_NAMES[st.mode]
                : (group != null ? "כבויים" : "המזגן כבוי") + " · השינויים יישלחו בהדלקה"));
        modeSeg.select(st.mode);
        fanSeg.select(st.fan);
        swingSeg.select(st.swing);
    }

    private void changeTemp(int d) {
        int t = Math.max(16, Math.min(30, st.temp + d));
        if (t == st.temp) return;
        st.temp = t;
        changed();
    }

    /** שינוי במצב: נשמר ונשלח (באיחור קצר כדי לאחד לחיצות רצופות). */
    private void changed() {
        saveAll();
        refresh();
        if (!st.power) return;
        h.removeCallbacks(pendingSend);
        pending = true;
        h.postDelayed(pendingSend, 350);
        status("…");
    }

    /** הדלקה או כיבוי - נשלח תמיד, גם אם האפליקציה כבר חושבת שזה המצב. */
    private void setPower(boolean on) {
        h.removeCallbacks(pendingSend);
        pending = false;
        st.power = on;
        saveAll();
        refresh();
        renderAcs();
        sendState(on);
    }

    /** כיבוי מהיר של מזגן אחד (לחיצה ארוכה על השם שלו), בלי לעבור אליו. */
    private void quickOff(AcConfig a) {
        new AlertDialog.Builder(this).setTitle("לכבות את " + a.name + "?")
                .setPositiveButton("⏻ כבה", (d, w) -> {
                    AcConfig fresh = store.ac(a.id);
                    if (fresh == null) return;
                    fresh.state.power = false;
                    store.saveState(fresh.id, fresh.state);
                    for (AcConfig t : targets) if (t.id == fresh.id) st.power = groupAnyOn();
                    refresh();
                    renderAcs();
                    status("שולח…");
                    Remote.apply(fresh, fresh.state, false,
                            err -> status(err == null ? "✓ " + fresh.name + " כובה" : "✗ " + fresh.name + ": " + err));
                })
                .setNegativeButton("ביטול", null).show();
    }

    private boolean groupAnyOn() {
        boolean any = false;
        for (AcConfig t : targets) { AcConfig f = store.ac(t.id); if (f != null && f.state.power) any = true; }
        return any;
    }

    private void sendState(boolean turnOn) {
        final String what = st.summary();
        final AcState snap = st.copy();
        List<AcConfig> ts = new ArrayList<>(targets);
        status("שולח…");
        Multi m = new Multi(ts.size(), "✓ נשלח" + (ts.size() > 1 ? " ל-" + ts.size() + " מזגנים" : "") + ": " + what);
        for (AcConfig t : ts) {
            boolean on = turnOn || needOn.remove(t.id);
            Remote.apply(t, snap, on, err -> m.done(t, err));
        }
    }

    private void sendShort(int cmd, String okMsg) {
        if (!st.power) { status("הדלק קודם את " + (group != null ? "המזגנים" : "המזגן")); return; }
        status("שולח…");
        List<AcConfig> ts = new ArrayList<>(targets);
        Multi m = new Multi(ts.size(), "✓ " + okMsg + (ts.size() > 1 ? " (" + ts.size() + " מזגנים)" : ""));
        for (AcConfig t : ts) Remote.command(t, cmd, err -> m.done(t, err));
    }

    /** הדלקה/כיבוי של תצוגת המזגן. במזגן Wi-Fi - ישירות; במזגן IR - בקוד שנלמד מהשלט המקורי. */
    private void toggleDisplay() {
        List<AcConfig> ts = new ArrayList<>();
        for (AcConfig t : targets) { AcConfig f = store.ac(t.id); if (f != null) ts.add(f); }
        List<AcConfig> missing = new ArrayList<>();
        for (AcConfig t : ts) if (!t.isWifi() && (t.displayCode == null || t.displayCode.isEmpty())) missing.add(t);
        if (!missing.isEmpty()) {
            AcConfig first = missing.get(0);
            new AlertDialog.Builder(this).setTitle("💡 כפתור התצוגה של " + first.name)
                    .setMessage("למזגן הזה אין פקודת תצוגה מובנית, אז לומדים אותה פעם אחת מהשלט המקורי:\n"
                            + "לחץ \"למד עכשיו\", כוון את השלט המקורי אל השלט החכם ולחץ בו על כפתור התצוגה "
                            + "(Display / Light / 💡).")
                    .setPositiveButton("למד עכשיו", (d, w) -> learnDisplay(first))
                    .setNegativeButton("ביטול", null).show();
            return;
        }
        status("שולח…");
        Multi m = new Multi(ts.size(), "✓ התצוגה הוחלפה" + (ts.size() > 1 ? " (" + ts.size() + " מזגנים)" : ""));
        for (AcConfig t : ts) Remote.command(t, FujitsuIr.CMD_DISPLAY, err -> m.done(t, err));
    }

    /** לימוד כפתור התצוגה מהשלט המקורי דרך ה-RM4 של המזגן (לחיצה ארוכה על הכפתור = לימוד מחדש). */
    private void learnDisplay(AcConfig ac) {
        status("🔴 כוון את השלט המקורי אל השלט החכם ולחץ על כפתור התצוגה (30 שניות)…");
        final int acId = ac.id;
        Remote.NET.execute(() -> {
            byte[] code = null;
            String err = null;
            try {
                il.yoeldru.fujiac.core.BroadlinkDevice d = Remote.device(ac);
                if (d == null) throw new Exception("ל" + ac.name + " לא הוגדר שלט חכם");
                d.enterLearning();
                long end = System.currentTimeMillis() + 30000;
                while (code == null && System.currentTimeMillis() < end) {
                    Thread.sleep(1000);
                    code = d.checkLearned();
                }
                if (code == null) err = "לא נקלט קוד – נסה שוב, קרוב יותר לשלט החכם";
            } catch (Exception e) {
                err = e.getMessage();
            }
            final byte[] fc = code;
            final String fe = err;
            h.post(() -> {
                if (fc == null) { status("✗ " + fe); return; }
                AcConfig a = store.ac(acId);
                if (a == null) return;
                a.displayCode = il.yoeldru.fujiac.core.FujitsuIr.hex(fc);
                store.saveAc(a);
                status("✓ כפתור התצוגה של " + a.name + " נלמד. מעכשיו \"💡\" שולט בתצוגה.");
            });
        });
    }

    /** מאחד את תוצאות השליחה לכמה מזגנים לשורת סטטוס אחת. */
    private class Multi {
        int left;
        final String ok;
        final List<String> errs = new ArrayList<>();
        Multi(int n, String ok) { left = n; this.ok = ok; }
        void done(AcConfig t, String err) {
            if (err != null) errs.add((targets.size() > 1 ? t.name + ": " : "") + err);
            if (--left == 0) status(errs.isEmpty() ? ok : "✗ " + String.join(" · ", errs));
        }
    }

    private void status(String s) { statusView.setText(s); }

    // ----- מועדפים -----
    private void addFavorite() {
        EditText name = new EditText(this);
        name.setHint("למשל: לילה, בוקר, חום");
        new AlertDialog.Builder(this)
                .setTitle("שמירת מועדף")
                .setMessage(st.temp + "° · " + AcState.MODE_NAMES[st.mode] + " · מאוורר " + AcState.FAN_NAMES[st.fan])
                .setView(name)
                .setPositiveButton("שמור", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) n = st.temp + "° " + AcState.MODE_NAMES[st.mode];
                    try {
                        JSONArray a = store.list(Store.FAVORITES);
                        JSONObject o = st.toJson();
                        o.put("name", n);
                        a.put(o);
                        store.saveList(Store.FAVORITES, a);
                    } catch (Exception ignored) {}
                    renderFavorites();
                })
                .setNegativeButton("ביטול", null).show();
    }

    private void renderFavorites() {
        favRow.removeAllViews();
        JSONArray a = store.list(Store.FAVORITES);
        if (a.length() == 0) {
            favRow.addView(Ui.text(this, "עדיין אין מועדפים", 13, Ui.MUTED, false));
            return;
        }
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            final int idx = i;
            AcState f = AcState.fromJson(o);
            Button b = Ui.soft(this, o.optString("name") + "\n" + f.temp + "° " + AcState.MODE_ICONS[f.mode]);
            b.setTextSize(13);
            b.setOnClickListener(v -> {
                st = f.copy();
                st.power = true;
                saveAll();
                refresh();
                renderAcs();
                sendState(false);
            });
            b.setOnLongClickListener(v -> {
                new AlertDialog.Builder(this).setTitle("למחוק את \"" + o.optString("name") + "\"?")
                        .setPositiveButton("מחק", (d, w) -> {
                            JSONArray arr = store.list(Store.FAVORITES);
                            arr.remove(idx);
                            store.saveList(Store.FAVORITES, arr);
                            renderFavorites();
                        }).setNegativeButton("ביטול", null).show();
                return true;
            });
            addToGrid(favRow, b, i);
        }
        padChips(favRow, a.length());
    }
}
