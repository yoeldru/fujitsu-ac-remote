// נכתב: 2026-12-29 22:25 (שעון ישראל)
// שרת הבית למזגנים: רץ ברקע במחשב הנייח, מגיש דף ניהול בדפדפן (פורט 8080) ומריץ את התזמונים.
package il.yoeldru.fujiac.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileWriter;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.Executors;

import il.yoeldru.fujiac.AcConfig;
import il.yoeldru.fujiac.AcState;

public class HomeServer {
    public static final String VERSION = "1.0";
    static Data data;
    static Control ctl;
    static File logFile;
    static final Deque<String> LOG = new ArrayDeque<>();

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0]
                : (System.getenv("ProgramData") != null ? System.getenv("ProgramData") + File.separator + "ACHomeServer"
                : System.getProperty("user.home") + File.separator + ".achome");
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8080;
        data = new Data(new File(dir));
        logFile = new File(dir, "server.log");
        ctl = new Control(data);
        HttpServer s = HttpServer.create(new InetSocketAddress(port), 0);
        s.setExecutor(Executors.newFixedThreadPool(8));
        s.createContext("/", HomeServer::handle);
        s.start();
        Thread t = new Thread(new Sched(data, ctl), "sched");
        t.setDaemon(false);
        t.start();
        log("שרת הבית הופעל – פורט " + port + ", נתונים ב-" + dir);
    }

    static synchronized void log(String m) {
        String line = new SimpleDateFormat("dd/MM HH:mm:ss").format(new Date()) + "  " + m;
        System.out.println(line);
        LOG.addFirst(line);
        while (LOG.size() > 200) LOG.removeLast();
        try (FileWriter w = new FileWriter(logFile, StandardCharsets.UTF_8, true)) { w.write(line + "\r\n"); } catch (Exception ignored) {}
    }

    static void handle(HttpExchange x) {
        try {
            route(x);
        } catch (Throwable t) {
            try { json(x, 500, new JSONObject().put("ok", false).put("error", String.valueOf(t.getMessage()))); } catch (Exception ignored) {}
        }
    }

    static void route(HttpExchange x) throws Exception {
        String path = x.getRequestURI().getPath();
        String m = x.getRequestMethod();
        if (path.equals("/") || path.equals("/index.html")) { resource(x, "/web/index.html", "text/html; charset=utf-8"); return; }
        if (path.equals("/api/data") && m.equals("GET")) { json(x, 200, dataJson()); return; }
        if (path.equals("/api/log")) { json(x, 200, new JSONObject().put("log", new JSONArray(LOG))); return; }
        if (path.equals("/api/export") && m.equals("GET")) { json(x, 200, new JSONObject().put("code", data.exportCode()).put("rev", data.rev())); return; }
        JSONObject body = m.equals("POST") || m.equals("PUT") ? readJson(x) : new JSONObject();
        if (path.equals("/api/import")) {
            data.importCode(body.optString("code"));
            log("ההגדרות התקבלו מהאפליקציה");
            json(x, 200, new JSONObject().put("ok", true).put("rev", data.rev()));
            return;
        }
        if (path.equals("/api/schedules") && m.equals("PUT")) {
            data.setSchedules(body.optJSONArray("schedules"));
            json(x, 200, new JSONObject().put("ok", true).put("rev", data.rev()));
            return;
        }
        String[] p = path.split("/");   // "", api, ac, {id}, action
        if (p.length >= 5 && p[2].equals("ac")) {
            AcConfig ac = data.ac(Integer.parseInt(p[3]));
            if (ac == null) throw new Exception("מזגן לא נמצא");
            switch (p[4]) {
                case "apply": {
                    AcState s = AcState.fromJson(body.optJSONObject("state"));
                    if (body.optBoolean("useDefaults") && ac.defaults != null) { s = ac.defaults.copy(); s.power = true; }
                    s.display = ac.state.display;
                    ctl.apply(ac, s, s.power && (body.optBoolean("turnOn") || !ac.state.power));
                    ac.state = s;
                    data.saveAc(ac);
                    log((s.power ? "הדלקה " : "כיבוי ") + ac.name + " (מהדפדפן)");
                    break;
                }
                case "cmd": {
                    ctl.command(ac, body.optString("cmd"));
                    if ("display".equals(body.optString("cmd")) && !ac.isWifi()) {
                        ac.state.display = !ac.state.display;
                        data.saveAc(ac);
                    }
                    break;
                }
                case "refresh": ctl.read(ac); break;
                default: throw new Exception("פעולה לא מוכרת");
            }
            json(x, 200, new JSONObject().put("ok", true).put("ac", acJson(data.ac(ac.id))));
            return;
        }
        if (p.length >= 5 && p[2].equals("group") && p[4].equals("apply")) {
            JSONObject g = data.group(Integer.parseInt(p[3]));
            List<AcConfig> ms = data.members(g);
            StringBuilder errs = new StringBuilder();
            for (AcConfig ac : ms) {
                try {
                    AcState s = AcState.fromJson(body.optJSONObject("state"));
                    if (body.optBoolean("useDefaults") && ac.defaults != null) { s = ac.defaults.copy(); s.power = true; }
                    s.display = ac.state.display;
                    ctl.apply(ac, s, s.power);
                    ac.state = s;
                    data.saveAc(ac);
                } catch (Exception e) { errs.append(ac.name).append(": ").append(e.getMessage()).append("\n"); }
            }
            json(x, 200, new JSONObject().put("ok", errs.length() == 0).put("error", errs.toString()));
            return;
        }
        json(x, 404, new JSONObject().put("ok", false).put("error", "לא נמצא"));
    }

    static JSONObject acJson(AcConfig a) throws Exception {
        JSONObject o = new JSONObject();
        o.put("id", a.id); o.put("name", a.name); o.put("wifi", a.isWifi());
        o.put("state", a.state.toJson());
        o.put("hasDefaults", a.defaults != null);
        if (a.defaults != null) o.put("defaults", a.defaults.toJson());
        o.put("hasDisplay", a.isWifi() || (a.displayCode != null && !a.displayCode.isEmpty()));
        return o;
    }

    static JSONObject dataJson() throws Exception {
        JSONArray acs = new JSONArray();
        for (AcConfig a : data.acList()) acs.put(acJson(a));
        return new JSONObject().put("acs", acs).put("groups", data.groups()).put("schedules", data.schedules())
                .put("rev", data.rev()).put("version", VERSION).put("hasCloud", data.cloud() != null);
    }

    static JSONObject readJson(HttpExchange x) throws Exception {
        try (InputStream in = x.getRequestBody()) {
            String t = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
            return t.isEmpty() ? new JSONObject() : new JSONObject(t);
        }
    }

    static void json(HttpExchange x, int code, JSONObject o) throws Exception {
        send(x, code, o.toString().getBytes(StandardCharsets.UTF_8), "application/json; charset=utf-8");
    }

    static void resource(HttpExchange x, String name, String type) throws Exception {
        try (InputStream in = HomeServer.class.getResourceAsStream(name)) {
            if (in == null) { send(x, 404, "missing".getBytes(), "text/plain"); return; }
            send(x, 200, in.readAllBytes(), type);
        }
    }

    static void send(HttpExchange x, int code, byte[] b, String type) throws Exception {
        x.getResponseHeaders().set("Content-Type", type);
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(code, b.length);
        try (OutputStream o = x.getResponseBody()) { o.write(b); }
    }
}
