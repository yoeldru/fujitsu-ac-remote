// נכתב: 2026-12-29 22:15 (שעון ישראל)
// שרת הבית: אחסון ההגדרות (מזגנים, קבוצות, תזמונים, חשבון ענן) בקובץ data.json במחשב.
package il.yoeldru.fujiac.server;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

import il.yoeldru.fujiac.AcConfig;

public class Data {
    static final String PREFIX = "FUJIAC1:";
    final File file;
    JSONObject root;

    Data(File dir) throws Exception {
        dir.mkdirs();
        file = new File(dir, "data.json");
        if (file.exists()) root = new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        else root = new JSONObject();
        for (String k : new String[]{"acs", "groups", "schedules"}) if (root.optJSONArray(k) == null) root.put(k, new JSONArray());
        if (!root.has("rev")) root.put("rev", 1);
    }

    synchronized void save() {
        try {
            File tmp = new File(file.getParentFile(), "data.json.tmp");
            Files.write(tmp.toPath(), root.toString(1).getBytes(StandardCharsets.UTF_8));
            if (file.exists()) file.delete();
            tmp.renameTo(file);
        } catch (Exception e) { HomeServer.log("שמירה נכשלה: " + e); }
    }

    synchronized JSONArray acs() { return root.optJSONArray("acs"); }
    synchronized JSONArray groups() { return root.optJSONArray("groups"); }
    synchronized JSONArray schedules() { return root.optJSONArray("schedules"); }
    synchronized int rev() { return root.optInt("rev", 1); }

    synchronized void bump() {
        try { root.put("rev", rev() + 1); } catch (Exception ignored) {}
    }

    synchronized List<AcConfig> acList() {
        List<AcConfig> out = new ArrayList<>();
        JSONArray a = acs();
        for (int i = 0; i < a.length(); i++) out.add(AcConfig.fromJson(a.optJSONObject(i)));
        return out;
    }

    synchronized AcConfig ac(int id) {
        for (AcConfig a : acList()) if (a.id == id) return a;
        return null;
    }

    synchronized void saveAc(AcConfig ac) {
        JSONArray a = acs();
        try {
            for (int i = 0; i < a.length(); i++)
                if (a.optJSONObject(i).optInt("id") == ac.id) { a.put(i, ac.toJson()); break; }
        } catch (Exception ignored) {}
        save();
    }

    synchronized JSONObject group(int id) {
        JSONArray g = groups();
        for (int i = 0; i < g.length(); i++) if (g.optJSONObject(i).optInt("id") == id) return g.optJSONObject(i);
        return null;
    }

    synchronized List<AcConfig> members(JSONObject g) {
        List<AcConfig> out = new ArrayList<>();
        JSONArray ids = g == null ? null : g.optJSONArray("acs");
        for (int i = 0; ids != null && i < ids.length(); i++) { AcConfig a = ac(ids.optInt(i)); if (a != null) out.add(a); }
        return out;
    }

    synchronized JSONObject cloud() { return root.optJSONObject("cloud"); }

    synchronized void setSchedules(JSONArray s) throws Exception {
        root.put("schedules", s);
        bump();
        save();
    }

    /** מייבא קוד יצוא מהאפליקציה (FUJIAC1:...). מזגנים, קבוצות, תזמונים וחשבון הענן. */
    synchronized void importCode(String code) throws Exception {
        JSONObject o = decode(code);
        if (o.optJSONArray("acs") != null && o.optJSONArray("acs").length() > 0) root.put("acs", o.optJSONArray("acs"));
        if (o.optJSONArray("groups") != null) root.put("groups", o.optJSONArray("groups"));
        if (o.optJSONArray("schedules") != null) root.put("schedules", o.optJSONArray("schedules"));
        if (o.optJSONObject("cloud") != null) root.put("cloud", o.optJSONObject("cloud"));
        bump();
        save();
    }

    synchronized String exportCode() throws Exception {
        JSONObject o = new JSONObject();
        o.put("app", "fujiac");
        o.put("version", 1);
        o.put("acs", acs());
        o.put("groups", groups());
        o.put("schedules", schedules());
        int max = 0;
        for (JSONArray arr : new JSONArray[]{acs(), groups(), schedules()})
            for (int i = 0; i < arr.length(); i++) max = Math.max(max, arr.optJSONObject(i).optInt("id"));
        o.put("next_id", max + 1);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bos)) { gz.write(o.toString().getBytes(StandardCharsets.UTF_8)); }
        return PREFIX + Base64.getEncoder().encodeToString(bos.toByteArray());
    }

    static JSONObject decode(String text) throws Exception {
        String t = text == null ? "" : text.trim();
        int i = t.indexOf(PREFIX);
        if (i >= 0) {
            String b64 = t.substring(i + PREFIX.length()).split("\\s")[0];
            byte[] gz = Base64.getMimeDecoder().decode(b64);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz))) {
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            t = out.toString("UTF-8");
        }
        JSONObject o = new JSONObject(t);
        if (!"fujiac".equals(o.optString("app"))) throw new Exception("זה לא קוד הגדרות של האפליקציה");
        return o;
    }
}
