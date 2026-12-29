// נכתב: 2026-12-29 22:50 (שעון ישראל)
// חיבור לשרת הבית במחשב: שליחת ההגדרות, סנכרון תזמונים (דחיפה ומשיכה). כשהתזמונים רצים במחשב - הטלפון לא מריץ אותם.
package il.yoeldru.fujiac;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public final class HomeLink {
    private HomeLink() {}

    public interface Cb { void done(String err); }

    /** בזמן משיכה מהשרת לא דוחפים בחזרה. */
    static volatile boolean pulling = false;

    static JSONObject call(String base, String method, String path, JSONObject body) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(base.replaceAll("/+$", "") + path).openConnection();
        try {
            con.setConnectTimeout(5000);
            con.setReadTimeout(20000);
            con.setRequestMethod(method);
            if (body != null) {
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream o = con.getOutputStream()) { o.write(body.toString().getBytes(StandardCharsets.UTF_8)); }
            }
            int code = con.getResponseCode();
            InputStream in = code < 400 ? con.getInputStream() : con.getErrorStream();
            String t = in == null ? "" : new String(readAll(in), StandardCharsets.UTF_8);
            JSONObject r = t.isEmpty() ? new JSONObject() : new JSONObject(t);
            if (code >= 400 || !r.optBoolean("ok", true)) throw new IOException(r.optString("error", "שגיאה מהשרת (" + code + ")"));
            return r;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("אין חיבור לשרת הבית: " + e.getMessage());
        } finally {
            con.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
        return b.toByteArray();
    }

    private static void bg(Runnable r) { new Thread(r, "homelink").start(); }

    private static void ui(Cb cb, String err) {
        if (cb != null) new Handler(Looper.getMainLooper()).post(() -> cb.done(err));
    }

    /** שולח את כל ההגדרות (מזגנים, קבוצות, תזמונים, חשבון טורנדו) לשרת. */
    public static void pushAll(Context c, Cb cb) {
        Store st = new Store(c);
        String url = st.serverUrl();
        String code = st.exportCode(true, true);
        bg(() -> {
            try {
                call(url, "POST", "/api/import", new JSONObject().put("code", code));
                ui(cb, null);
            } catch (Exception e) { ui(cb, e.getMessage()); }
        });
    }

    /** דוחף רק את התזמונים (נקרא אוטומטית אחרי כל שינוי, כשהתזמונים רצים במחשב). */
    public static void pushSchedules(Context c) {
        Store st = new Store(c);
        if (!st.serverMode() || pulling) return;
        String url = st.serverUrl();
        JSONArray a = st.list(Store.SCHEDULES);
        bg(() -> {
            try { call(url, "PUT", "/api/schedules", new JSONObject().put("schedules", a)); }
            catch (Exception ignored) {}
        });
    }

    /** מושך מהשרת את התזמונים והקבוצות (כדי ששינויים מהמחשב יופיעו בטלפון). */
    public static void pull(Context c, Cb cb) {
        Store st = new Store(c);
        if (!st.serverMode()) { ui(cb, null); return; }
        String url = st.serverUrl();
        bg(() -> {
            try {
                JSONObject r = call(url, "GET", "/api/export", null);
                JSONObject o = Store.decode(r.optString("code"));
                pulling = true;
                try {
                    if (o.optJSONArray("schedules") != null) st.saveList(Store.SCHEDULES, o.optJSONArray("schedules"));
                    if (o.optJSONArray("groups") != null) st.saveList(Store.GROUPS, o.optJSONArray("groups"));
                    st.bumpNextId(o.optInt("next_id", 1));
                } finally { pulling = false; }
                ui(cb, null);
            } catch (Exception e) { ui(cb, e.getMessage()); }
        });
    }
}
