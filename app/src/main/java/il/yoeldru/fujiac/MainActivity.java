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
    private LinearLayout updateCard, moreBody, panelBox;
    private Button gear, pickerBtn;
    private TextView modeVal, fanVal, swingVal, moreArrow;
    private TextView updateText;
    private TextView tempView, statusView, offHint, homeStatus;
    private HomeStatus.Result lastHome;
    private Button powerBtn, offBtn;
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
        renderAcs();
        refresh();
        readLive();
        readOthers();
        checkHome();
        h.removeCallbacks(liveTick);
        h.postDelayed(liveTick, 60_000);
        UpdateUi.quietCheck(info -> {
            boolean has = info != null && info.isNewer();
            updateCard.setVisibility(has ? android.view.View.VISIBLE : android.view.View.GONE);
            gear.setText(has ? "⚙️🔴\nהגדרות" : "⚙️\nהגדרות");
            if (has) updateText.setText("🔴 עדכון זמין – גרסה 1.0." + info.build);
        });
    }

    private void build() {
        LinearLayout col = Ui.screen(this);

        // ===== כותרת נקייה (2026-12-27): בחירת מזגן ברשימה נפתחת + אייקונים עם כיתוב מתחת =====
        LinearLayout head = Ui.row(this);
        pickerBtn = Ui.button(this, "", Ui.ACCENT_SOFT, Ui.ACCENT);
        pickerBtn.setTextSize(18);
        pickerBtn.setOnClickListener(v -> openPicker());
        head.addView(pickerBtn, new LinearLayout.LayoutParams(0, -2, 1f));
        Button sched = iconBtn("⏰\nתזמונים");
        sched.setOnClickListener(v -> startActivity(new Intent(this, SchedulesActivity.class)));
        gear = iconBtn("⚙️\nהגדרות");
        gear.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(Ui.dp(this, 64), -2);
        ilp.setMarginStart(Ui.dp(this, 6));
        head.addView(sched, ilp);
        LinearLayout.LayoutParams ilp2 = new LinearLayout.LayoutParams(Ui.dp(this, 64), -2);
        ilp2.setMarginStart(Ui.dp(this, 6));
        head.addView(gear, ilp2);
        col.addView(head);
        // מצב מחשב הבית (Tailscale) - לחיצה: בדיקה מחדש / פתיחת Tailscale (2026-12-29)
        homeStatus = Ui.text(this, "🖥️ בודק את מחשב הבית…", 12.5f, Ui.MUTED, false);
        homeStatus.setPadding(Ui.dp(this, 4), Ui.dp(this, 8), Ui.dp(this, 4), 0);
        homeStatus.setOnClickListener(v -> {
            if (lastHome != null && !lastHome.phoneVpn && !lastHome.pcOnline) {
                android.content.Intent i = getPackageManager().getLaunchIntentForPackage("com.tailscale.ipn");
                if (i != null) { startActivity(i); return; }
            }
            checkHome();
        });
        col.addView(homeStatus, new LinearLayout.LayoutParams(-1, -2));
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

        // ===== כרטיס ראשי: טמפרטורה, מצב והפעלה =====
        LinearLayout main = Ui.card(this);
        main.setGravity(Gravity.CENTER_HORIZONTAL);
        // הדמיית המזגן: מסך קטן עם כל הבחירות, כולל אם התצוגה דולקת (2026-12-27)
        panelBox = new LinearLayout(this);
        panelBox.setOrientation(LinearLayout.VERTICAL);
        main.addView(panelBox, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(main, 6);
        LinearLayout tRow = Ui.row(this);
        tRow.setGravity(Gravity.CENTER);
        Button minus = Ui.soft(this, "−");
        minus.setTextSize(30);
        Button plus = Ui.soft(this, "+");
        plus.setTextSize(30);
        tempView = Ui.text(this, "24°", 78, Ui.TEXT, true);
        tempView.setGravity(Gravity.CENTER);
        // ב-RTL: פלוס מימין, מינוס משמאל
        tRow.addView(plus, new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        tRow.addView(tempView, new LinearLayout.LayoutParams(0, -2, 1f));
        tRow.addView(minus, new LinearLayout.LayoutParams(Ui.dp(this, 68), Ui.dp(this, 68)));
        plus.setOnClickListener(v -> changeTemp(1));
        minus.setOnClickListener(v -> changeTemp(-1));
        main.addView(tRow);
        offHint = Ui.text(this, "", 14, Ui.MUTED, false);
        offHint.setGravity(Gravity.CENTER);
        main.addView(offHint, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(main, 16);
        // שני כפתורים קבועים: הדלקה וכיבוי שולחים תמיד
        LinearLayout pr = Ui.row(this);
        powerBtn = Ui.button(this, "הדלק", Ui.ON, Color.WHITE);
        powerBtn.setTextSize(21);
        powerBtn.setOnClickListener(v -> setPower(true));
        offBtn = Ui.button(this, "כבה", Ui.OFF, Color.WHITE);
        offBtn.setTextSize(21);
        offBtn.setOnClickListener(v -> setPower(false));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(0, Ui.dp(this, 66), 1f);
        plp.setMarginEnd(Ui.dp(this, 5));
        pr.addView(powerBtn, plp);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(0, Ui.dp(this, 66), 1f);
        olp.setMarginStart(Ui.dp(this, 5));
        pr.addView(offBtn, olp);
        main.addView(pr);
        Ui.spacer(main, 16);
        // מצב ומאוורר - רשימות נפתחות
        LinearLayout dd = Ui.row(this);
        String[] modeItems = new String[5];
        for (int i = 0; i < 5; i++) modeItems[i] = AcState.MODE_ICONS[i] + "  " + AcState.MODE_NAMES[i];
        LinearLayout modeBox = dropBox("מצב", i -> { st.mode = i; changed(); }, modeItems, () -> st.mode);
        modeVal = (TextView) modeBox.getTag();
        LinearLayout fanBox = dropBox("מאוורר", i -> { st.fan = i; changed(); }, AcState.FAN_NAMES, () -> st.fan);
        fanVal = (TextView) fanBox.getTag();
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(0, -2, 1f);
        dl.setMarginEnd(Ui.dp(this, 5));
        dd.addView(modeBox, dl);
        LinearLayout.LayoutParams dl2 = new LinearLayout.LayoutParams(0, -2, 1f);
        dl2.setMarginStart(Ui.dp(this, 5));
        dd.addView(fanBox, dl2);
        main.addView(dd);
        Ui.spacer(main, 12);
        // 💡 תצוגה + ⭐ ברירת מחדל - בהישג יד (2026-12-27)
        LinearLayout qr = Ui.row(this);
        Button disp = Ui.soft(this, "💡 תצוגה");
        disp.setTextSize(17);
        disp.setOnClickListener(v -> toggleDisplay());
        disp.setOnLongClickListener(v -> {
            if (targets.size() == 1 && !targets.get(0).isWifi()) learnDisplay(targets.get(0));
            return true;
        });
        Button defBtn = Ui.soft(this, "⭐ ברירת מחדל");
        defBtn.setTextSize(17);
        defBtn.setOnClickListener(v -> defaultsMenu());
        LinearLayout.LayoutParams q1 = new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f);
        q1.setMarginEnd(Ui.dp(this, 5));
        qr.addView(disp, q1);
        LinearLayout.LayoutParams q2 = new LinearLayout.LayoutParams(0, Ui.dp(this, 54), 1f);
        q2.setMarginStart(Ui.dp(this, 5));
        qr.addView(defBtn, q2);
        main.addView(qr);
        col.addView(main);

        // ===== "עוד" - מתקפל: תריסים, מצבים מיוחדים, תצוגה, ברירת מחדל, כפתורים נלמדים =====
        LinearLayout more = Ui.card(this);
        LinearLayout moreHead = Ui.row(this);
        moreHead.addView(Ui.text(this, "עוד: תריסים, אקונומי, עוצמתי", 14, Ui.MUTED, false), new LinearLayout.LayoutParams(0, -2, 1f));
        moreArrow = Ui.text(this, "▾", 18, Ui.MUTED, true);
        moreHead.addView(moreArrow);
        moreHead.setOnClickListener(v -> setMoreOpen(moreBody.getVisibility() != android.view.View.VISIBLE));
        more.addView(moreHead);
        moreBody = new LinearLayout(this);
        moreBody.setOrientation(LinearLayout.VERTICAL);
        Ui.spacer(moreBody, 10);
        LinearLayout swingBox = dropBox("נדנוד תריסים", i -> { st.swing = i; changed(); }, AcState.SWING_NAMES, () -> st.swing);
        swingVal = (TextView) swingBox.getTag();
        moreBody.addView(swingBox, new LinearLayout.LayoutParams(-1, -2));
        Ui.spacer(moreBody, 8);
        moreBody.addView(Ui.text(this, "כיוון ידני – כל לחיצה זזה צעד", 12.5f, Ui.MUTED, false));
        LinearLayout stepRow = Ui.row(this);
        Button vert = Ui.soft(this, "↕️ למעלה/למטה");
        Button horiz = Ui.soft(this, "↔️ ימינה/שמאלה");
        vert.setOnClickListener(v -> sendShort(FujitsuIr.CMD_STEP_VERT, "התריס האנכי זז צעד"));
        horiz.setOnClickListener(v -> sendShort(FujitsuIr.CMD_STEP_HORIZ, "התריס האופקי זז צעד"));
        Ui.addWeighted(stepRow, vert, 4);
        Ui.addWeighted(stepRow, horiz, 4);
        moreBody.addView(stepRow);
        Ui.spacer(moreBody, 8);
        LinearLayout exRow = Ui.row(this);
        Button eco = Ui.soft(this, "🍃 אקונומי");
        Button pow = Ui.soft(this, "⚡ עוצמתי");
        eco.setOnClickListener(v -> sendShort(FujitsuIr.CMD_ECONO, "מצב אקונומי הוחלף"));
        pow.setOnClickListener(v -> sendShort(FujitsuIr.CMD_POWERFUL, "מצב עוצמתי הוחלף"));
        Ui.addWeighted(exRow, eco, 3);
        Ui.addWeighted(exRow, pow, 3);
        moreBody.addView(exRow);
        Ui.spacer(moreBody, 8);
        Button learn = Ui.soft(this, "🎓 כפתורים נלמדים");
        learn.setOnClickListener(v -> startActivity(new Intent(this, LearnActivity.class)));
        moreBody.addView(learn, new LinearLayout.LayoutParams(-1, -2));
        more.addView(moreBody);
        col.addView(more);
        setMoreOpen(store.list("ui_more_open").length() > 0);
        Ui.spacer(col, 10);
        Ui.fitAll(col);   // כל כפתור: שתי שורות וכתב קטן יותר אם צריך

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

    /** הכפתור העליון: שם המזגן/הקבוצה הנבחרים עם חיווי דולק/כבוי. */
    private void renderAcs() {
        boolean on = group != null ? groupAnyOn() : (store.ac(ac.id) != null && store.ac(ac.id).state.power);
        pickerBtn.setText((on ? "🟢  " : "⚪  ") + title() + (store.acs().size() > 1 ? "   ▾" : ""));
        Ui.fitTwoLines(pickerBtn);
    }

    /** רשימה נפתחת: כל המזגנים והקבוצות עם חיווי. לחיצה ארוכה על מזגן = כיבוי מהיר, על קבוצה = עריכה. */
    private void openPicker() {
        List<AcConfig> all = store.acs();
        if (all.size() < 2) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 14);
        box.setPadding(p, p / 2, p, p / 2);
        AlertDialog[] dlg = new AlertDialog[1];
        for (AcConfig a0 : all) {
            AcConfig a = store.ac(a0.id);
            boolean sel = group == null && a.id == ac.id;
            Button b = pickRow((a.state.power ? "🟢  " : "⚪  ") + a.name, sel);
            b.setOnClickListener(v -> { dlg[0].dismiss(); switchTo(a.id); });
            b.setOnLongClickListener(v -> { dlg[0].dismiss(); quickOff(a); return true; });
            box.addView(b, rowLp());
        }
        JSONArray groups = store.groups();
        for (int i = 0; i < groups.length(); i++) {
            JSONObject g = groups.optJSONObject(i);
            boolean anyOn = false;
            for (AcConfig t : store.members(g)) anyOn |= t.state.power;
            boolean sel = group != null && group.optInt("id") == g.optInt("id");
            Button b = pickRow((anyOn ? "🟢  " : "⚪  ") + "👥 " + g.optString("name"), sel);
            b.setOnClickListener(v -> { dlg[0].dismiss(); switchToGroup(g.optInt("id")); });
            b.setOnLongClickListener(v -> { dlg[0].dismiss(); GroupUi.edit(this, g, id -> afterGroupEdit(id)); return true; });
            box.addView(b, rowLp());
        }
        box.addView(Ui.text(this, "לחיצה ארוכה על מזגן – כיבוי מהיר · על קבוצה – עריכה", 12, Ui.MUTED, false));
        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(box);
        dlg[0] = new AlertDialog.Builder(this).setTitle("בחר מזגן או קבוצה").setView(sv)
                .setPositiveButton("＋ קבוצה חדשה", (d, w) -> GroupUi.edit(this, null, id -> afterGroupEdit(id)))
                .setNegativeButton("סגור", null).create();
        dlg[0].show();
    }

    /** מצייר הדמיה של המזגן הנבחר (או של כל מזגן בקבוצה). */
    private void renderPanels() {
        panelBox.removeAllViews();
        if (group != null) {
            for (AcConfig t : targets) {
                AcConfig f = store.ac(t.id);
                if (f != null) panelBox.addView(panel(f.state, f.name, true), panelLp());
            }
        } else panelBox.addView(panel(st, null, false), panelLp());
    }

    private LinearLayout.LayoutParams panelLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 6);
        return lp;
    }

    /** "יחידת מזגן" קטנה: מסך דיגיטלי (נכבה כשהתצוגה כבויה), מצב, מאוורר, נדנוד ותצוגה. */
    private android.view.View panel(AcState s, String name, boolean small) {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        android.graphics.drawable.GradientDrawable bg = Ui.round(Ui.BG, Ui.dp(this, 14));
        bg.setStroke(Ui.dp(this, 1), Ui.LINE);
        body.setBackground(bg);
        int p = Ui.dp(this, small ? 8 : 12);
        body.setPadding(p, p, p, Ui.dp(this, 6));
        LinearLayout r = Ui.row(this);
        // המסך הדיגיטלי
        LinearLayout scr = new LinearLayout(this);
        scr.setOrientation(LinearLayout.VERTICAL);
        scr.setGravity(Gravity.CENTER);
        scr.setBackground(Ui.round(0xFF101418, Ui.dp(this, 10)));
        int sp = Ui.dp(this, 6);
        scr.setPadding(sp, sp, sp, sp);
        boolean lit = s.power && s.display;
        int glow = s.mode == FujitsuIr.MODE_HEAT ? 0xFFFFB45C : 0xFF5CE1FF;
        TextView big = Ui.text(this, !s.power ? "OFF" : lit ? s.temp + "°" : "· · ·", small ? 20 : 26, lit ? glow : 0xFF3A424A, true);
        big.setGravity(Gravity.CENTER);
        scr.addView(big);
        if (lit) {
            TextView ic = Ui.text(this, AcState.MODE_ICONS[s.mode], small ? 11 : 13, glow, false);
            ic.setGravity(Gravity.CENTER);
            scr.addView(ic);
        }
        r.addView(scr, new LinearLayout.LayoutParams(Ui.dp(this, small ? 78 : 96), -2));
        // פרטים
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.setPadding(Ui.dp(this, 10), 0, 0, 0);
        if (name != null) info.addView(Ui.text(this, (s.power ? "🟢 " : "⚪ ") + name, 13.5f, Ui.TEXT, true));
        float fs = small ? 12 : 13.5f;
        info.addView(Ui.text(this, AcState.MODE_ICONS[s.mode] + " " + AcState.MODE_NAMES[s.mode] + "  ·  🌀 " + AcState.FAN_NAMES[s.fan], fs, Ui.TEXT, false));
        info.addView(Ui.text(this, "↕️ נדנוד: " + AcState.SWING_NAMES[s.swing], fs, Ui.MUTED, false));
        info.addView(Ui.text(this, s.display ? "💡 תצוגה דולקת" : "🌑 תצוגה כבויה", fs, s.display ? Ui.TEXT : Ui.MUTED, s.display));
        r.addView(info, new LinearLayout.LayoutParams(0, -2, 1f));
        body.addView(r);
        // פס התריס
        TextView slot = Ui.text(this, s.power && s.swing != 0 ? "〰 〰 〰 〰 〰" : "", 9, Ui.MUTED, false);
        slot.setIncludeFontPadding(false);
        slot.setGravity(Gravity.CENTER);
        slot.setBackground(Ui.round(Ui.LINE, Ui.dp(this, 3)));
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, Ui.dp(this, 14));
        sl.setMargins(Ui.dp(this, 30), Ui.dp(this, 8), Ui.dp(this, 30), 0);
        body.addView(slot, sl);
        return body;
    }

    /** מוסיף כפתור לרשת של 3 בשורה (שורה חדשה כל 3) - בלי גלילה הצידה. */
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

    private Button pickRow(String text, boolean sel) {
        Button b = Ui.button(this, text, sel ? Ui.ACCENT : Ui.ACCENT_SOFT, sel ? Color.WHITE : Ui.ACCENT);
        b.setTextSize(16);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return b;
    }

    private LinearLayout.LayoutParams rowLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = Ui.dp(this, 6);
        return lp;
    }

    private Button iconBtn(String text) {
        // רקע כרטיס + מסגרת + טקסט רגיל - נראה בבירור גם במצב כהה (2026-12-29)
        Button b = Ui.button(this, text, Ui.CARD, Ui.TEXT);
        android.graphics.drawable.GradientDrawable bg = Ui.round(Ui.CARD, Ui.dp(this, 14));
        bg.setStroke(Ui.dp(this, 1), Ui.MUTED);
        b.setBackground(bg);
        b.setTextSize(11.5f);
        b.setPadding(0, Ui.dp(this, 6), 0, Ui.dp(this, 6));
        b.setMinHeight(0); b.setMinimumHeight(0);
        return b;
    }

    interface IntGetter { int get(); }

    /** קופסת "רשימה נפתחת": כותרת קטנה + הערך הנוכחי + ▾. ה-TextView של הערך נשמר ב-tag. */
    private LinearLayout dropBox(String label, Ui.Segmented.OnPick pick, String[] items, IntGetter cur) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 14);
        box.setPadding(p, p / 2, p, p / 2);
        android.graphics.drawable.GradientDrawable bg = Ui.round(Color.TRANSPARENT, Ui.dp(this, 12));
        bg.setStroke(Ui.dp(this, 1), Ui.ACCENT_SOFT);
        box.setBackground(bg);
        box.addView(Ui.text(this, label, 13, Ui.MUTED, false));
        LinearLayout r = Ui.row(this);
        TextView val = Ui.text(this, "", 19, Ui.TEXT, true);
        r.addView(val, new LinearLayout.LayoutParams(0, -2, 1f));
        r.addView(Ui.text(this, "▾", 16, Ui.MUTED, true));
        box.addView(r);
        box.setTag(val);
        box.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(label)
                .setSingleChoiceItems(items, cur.get(), (d, w) -> { d.dismiss(); pick.pick(w); })
                .setNegativeButton("ביטול", null).show());
        return box;
    }

    private void setMoreOpen(boolean open) {
        moreBody.setVisibility(open ? android.view.View.VISIBLE : android.view.View.GONE);
        moreArrow.setText(open ? "▴" : "▾");
        store.saveList("ui_more_open", open ? new JSONArray().put(1) : new JSONArray());
    }

    // ===== ברירת מחדל לכל מזגן (2026-12-27) =====
    /** שומר את המצב הנוכחי כברירת המחדל של המזגן (או של כל מזגן בקבוצה). */
    private void saveDefaults() {
        String who = group != null ? "כל המזגנים בקבוצה" : ac.name;
        new AlertDialog.Builder(this).setTitle("⭐ ברירת מחדל ל" + who)
                .setMessage(st.temp + "° · " + AcState.MODE_NAMES[st.mode] + " · מאוורר " + AcState.FAN_NAMES[st.fan]
                        + " · נדנוד " + AcState.SWING_NAMES[st.swing]
                        + "\n\nתופעל בלחיצה על \"הדלק\" כשהמזגן כבוי, ובתזמוני הדלקה שמסומן בהם \"ברירת מחדל\".")
                .setPositiveButton("שמור", (d, w) -> {
                    for (AcConfig t : targets) {
                        AcConfig f = store.ac(t.id);
                        if (f == null) continue;
                        f.defaults = st.copy();
                        f.defaults.power = true;
                        store.saveAc(f);
                    }
                                status("⭐ ברירת המחדל נשמרה");
                })
                .setNegativeButton("ביטול", null).show();
    }

    /** ⭐: הדלקה בברירת המחדל, או שמירת המצב הנוכחי כברירת מחדל. */
    private void defaultsMenu() {
        AcConfig f0 = store.ac(targets.get(0).id);
        if (f0 == null || f0.defaults == null) { saveDefaults(); return; }
        AcState d = f0.defaults;
        new AlertDialog.Builder(this).setTitle("⭐ ברירת מחדל")
                .setItems(new String[]{"הדלק בברירת המחדל (" + d.temp + "° " + AcState.MODE_NAMES[d.mode] + ")",
                        "💾 שמור את המצב הנוכחי כברירת מחדל"}, (x, w) -> {
                    if (w == 0) applyDefaultsAndSend(); else saveDefaults();
                }).setNegativeButton("ביטול", null).show();
    }

    /** מפעיל את ברירת המחדל של כל מזגן ביעד (מי שאין לו - נשאר עם המצב הנוכחי) ושולח הדלקה. */
    private boolean applyDefaultsAndSend() {
        boolean any = false;
        List<AcConfig> ts = new ArrayList<>();
        for (AcConfig t : targets) {
            AcConfig f = store.ac(t.id);
            if (f == null) continue;
            AcState s2 = (f.defaults != null ? f.defaults : st).copy();
            if (f.defaults != null) any = true;
            s2.power = true;
            f.state = s2;
            store.saveState(f.id, s2);
            t.state = s2.copy();
            ts.add(f);
        }
        if (!any) return false;
        st = ts.get(0).state.copy();
        refresh();
        renderAcs();
        status("שולח ברירת מחדל…");
        Multi m = new Multi(ts.size(), "✓ הודלק בברירת המחדל" + (ts.size() > 1 ? " (" + ts.size() + " מזגנים)" : ""));
        for (AcConfig f : ts) Remote.apply(f, f.state, true, err -> m.done(f, err));
        return true;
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

    private void checkHome() {
        HomeStatus.check(this, r -> {
            if (isFinishing()) return;
            lastHome = r;
            homeStatus.setText(r.text);
            homeStatus.setTextColor(r.level == 2 ? Ui.ON : r.level == 1 ? 0xFFD9772B : Ui.OFF);
        });
    }

    /** רענון החיווי כל דקה כל עוד המסך פתוח. */
    private final Runnable liveTick = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (!pending) { readLive(); readOthers(); checkHome(); }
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
        renderPanels();
        modeVal.setText(AcState.MODE_ICONS[st.mode] + "  " + AcState.MODE_NAMES[st.mode]);
        fanVal.setText(AcState.FAN_NAMES[st.fan]);
        swingVal.setText(AcState.SWING_NAMES[st.swing]);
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
        // הדלקה כשהמזגן כבוי → ברירת המחדל של כל מזגן (אם נקבעה)
        if (on && !st.power) { needOn.clear(); if (applyDefaultsAndSend()) return; }
        st.power = on;
        saveAll();
        refresh();
        renderAcs();
        sendState(on);
    }

    /** כיבוי מהיר של מזגן אחד (לחיצה ארוכה על השם שלו), בלי לעבור אליו. */
    private void quickOff(AcConfig a) {
        new AlertDialog.Builder(this).setTitle("לכבות את " + a.name + "?")
                .setPositiveButton("כבה", (d, w) -> {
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
        for (AcConfig t : ts) Remote.command(t, FujitsuIr.CMD_DISPLAY, err -> {
            if (err == null) {   // זוכרים שהתצוגה הוחלפה
                AcConfig f = store.ac(t.id);
                if (f != null) { f.state.display = !f.state.display; store.saveState(f.id, f.state); }
                if (targets.size() > 0 && targets.get(0).id == t.id) st.display = f != null ? f.state.display : !st.display;
                for (AcConfig x : targets) if (x.id == t.id && f != null) x.state = f.state.copy();
                refresh();
            }
            m.done(t, err);
        });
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

}
