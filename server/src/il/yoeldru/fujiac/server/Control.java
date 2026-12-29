// נכתב: 2026-12-29 22:15 (שעון ישראל)
// שרת הבית: שליחת פקודות למזגנים - פוג'יטסו דרך RM4 (IR), טורנדו דרך הענן. אותו קוד פרוטוקול כמו באפליקציה.
package il.yoeldru.fujiac.server;

import org.json.JSONObject;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import il.yoeldru.fujiac.AcConfig;
import il.yoeldru.fujiac.AcState;
import il.yoeldru.fujiac.core.AuxCloud;
import il.yoeldru.fujiac.core.BroadlinkDevice;
import il.yoeldru.fujiac.core.FujitsuIr;

public class Control {
    final Data data;
    private AuxCloud cloud;
    private final Map<String, BroadlinkDevice> cache = new HashMap<>();

    Control(Data d) { data = d; }

    synchronized AuxCloud cloud() throws IOException {
        JSONObject c = data.cloud();
        if (c == null || c.optString("user").isEmpty()) throw new IOException("אין חשבון Tornado בשרת – שלח את ההגדרות מהאפליקציה");
        if (cloud == null || !c.optString("user").equals(cloudUser)) {
            cloud = new AuxCloud(AuxCloud.AC_FREEDOM, c.optString("server", ""), c.optString("user"), c.optString("pass"));
            cloudUser = c.optString("user");
        }
        return cloud;
    }
    private String cloudUser = "";

    synchronized BroadlinkDevice device(AcConfig ac) {
        if (!ac.hasLocal()) return null;
        String key = ac.host + "|" + ac.mac;
        BroadlinkDevice d = cache.get(key);
        if (d == null) { d = ac.device(); cache.put(key, d); }
        return d;
    }

    void sendIr(AcConfig ac, byte[] ir) throws IOException {
        BroadlinkDevice d = device(ac);
        if (d == null) throw new IOException("ל" + ac.name + " לא הוגדר שלט חכם");
        try {
            d.sendIr(ir);
        } catch (IOException first) {
            // השלט עבר כתובת? חיפוש לפי MAC בכל הרשת
            int dot = ac.host.lastIndexOf('.');
            BroadlinkDevice f = dot > 0 ? BroadlinkDevice.sweep(ac.host.substring(0, dot + 1), d.macRaw, 4000) : null;
            if (f == null || f.host.equals(ac.host)) throw new IOException("השלט של " + ac.name + " לא עונה (" + ac.host + ")");
            ac.host = f.host;
            AcConfig saved = data.ac(ac.id);
            if (saved != null) { saved.host = f.host; data.saveAc(saved); }
            device(ac).sendIr(ir);
            HomeServer.log(ac.name + ": כתובת חדשה " + f.host);
        }
    }

    static final int[] CLOUD_MODE = {4, 0, 2, 3, 1};
    static final int[] CLOUD_FAN = {0, 3, 2, 1, 5};

    /** מצב מלא: הדלקה/כיבוי, טמפרטורה, מצב, מאוורר, נדנוד. */
    void apply(AcConfig ac, AcState s, boolean turnOn) throws IOException {
        if (ac.isWifi()) {
            if (!ac.hasCloud()) throw new IOException(ac.name + " לא מקושר לחשבון Tornado");
            Map<String, Integer> p = new LinkedHashMap<>();
            p.put("pwr", s.power ? 1 : 0);
            if (s.power) {
                p.put("ac_mode", CLOUD_MODE[Math.max(0, Math.min(4, s.mode))]);
                p.put("temp", s.temp * 10);
                p.put("ac_mark", CLOUD_FAN[Math.max(0, Math.min(4, s.fan))]);
                p.put("ac_vdir", (s.swing == 1 || s.swing == 3) ? 1 : 0);
                p.put("ac_hdir", (s.swing == 2 || s.swing == 3) ? 1 : 0);
            }
            cloud().set(ac.cloudDid, p);
        } else {
            byte[] ir = !s.power
                    ? FujitsuIr.toBroadlink(FujitsuIr.buildShort(ac.remoteId, FujitsuIr.CMD_TURN_OFF))
                    : FujitsuIr.toBroadlink(FujitsuIr.buildLong(ac.model, ac.remoteId, turnOn || ac.alwaysPower,
                    s.temp, s.mode, s.fan, s.swing));
            sendIr(ac, ir);
        }
    }

    /** פקודה קצרה: display / econo / powerful / vert / horiz */
    void command(AcConfig ac, String name) throws IOException {
        int cmd;
        switch (name) {
            case "display": cmd = FujitsuIr.CMD_DISPLAY; break;
            case "econo": cmd = FujitsuIr.CMD_ECONO; break;
            case "powerful": cmd = FujitsuIr.CMD_POWERFUL; break;
            case "vert": cmd = FujitsuIr.CMD_STEP_VERT; break;
            case "horiz": cmd = FujitsuIr.CMD_STEP_HORIZ; break;
            default: throw new IOException("פקודה לא מוכרת");
        }
        if (ac.isWifi()) {
            Map<String, Integer> p = new HashMap<>();
            Map<String, Integer> cur = cloud().get(ac.cloudDid);
            if (cmd == FujitsuIr.CMD_DISPLAY) p.put("scrdisp", cur.getOrDefault("scrdisp", 1) == 1 ? 0 : 1);
            else if (cmd == FujitsuIr.CMD_ECONO) p.put("ac_slp", cur.getOrDefault("ac_slp", 0) == 1 ? 0 : 1);
            else if (cmd == FujitsuIr.CMD_POWERFUL) p.put("ac_mark", 4);
            else if (cmd == FujitsuIr.CMD_STEP_VERT) p.put("ac_vdir", cur.getOrDefault("ac_vdir", 0) == 1 ? 0 : 1);
            else p.put("ac_hdir", cur.getOrDefault("ac_hdir", 0) == 1 ? 0 : 1);
            cloud().set(ac.cloudDid, p);
            return;
        }
        if (cmd == FujitsuIr.CMD_DISPLAY) {
            if (ac.displayCode == null || ac.displayCode.isEmpty())
                throw new IOException("למזגן הזה עוד לא נלמד כפתור התצוגה – למד אותו באפליקציה ושלח שוב את ההגדרות למחשב");
            sendIr(ac, FujitsuIr.unhex(ac.displayCode));
            return;
        }
        sendIr(ac, FujitsuIr.toBroadlink(FujitsuIr.buildShort(ac.remoteId, cmd)));
    }

    /** קריאת מצב אמיתי (רק מזגני טורנדו). מעדכן את המצב השמור. */
    AcState read(AcConfig ac) throws IOException {
        if (!ac.isWifi() || !ac.hasCloud()) return ac.state;
        Map<String, Integer> m = cloud().get(ac.cloudDid);
        AcState s = ac.state.copy();
        int pwr = m.containsKey("pwr") ? m.get("pwr") : m.getOrDefault("ac_pwr", 0);
        s.power = pwr == 1;
        int t = m.containsKey("temp") ? m.get("temp") : m.getOrDefault("ac_temp", 240);
        s.temp = Math.round(t / 10f);
        int cm = m.getOrDefault("ac_mode", 0);
        for (int i = 0; i < CLOUD_MODE.length; i++) if (CLOUD_MODE[i] == cm) s.mode = i;
        int f = m.getOrDefault("ac_mark", 0);
        for (int i = 0; i < CLOUD_FAN.length; i++) if (CLOUD_FAN[i] == f) s.fan = i;
        boolean v = m.getOrDefault("ac_vdir", 0) == 1, h = m.getOrDefault("ac_hdir", 0) == 1;
        s.swing = v && h ? 3 : v ? 1 : h ? 2 : 0;
        s.display = m.getOrDefault("scrdisp", 1) == 1;
        AcConfig saved = data.ac(ac.id);
        if (saved != null) { saved.state = s; data.saveAc(saved); }
        return s;
    }
}
