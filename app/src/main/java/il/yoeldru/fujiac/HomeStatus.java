// נכתב: 2026-12-29 23:40 (שעון ישראל)
// בדיקת מצב "מחשב הבית": האם המחשב הנייח דולק ומחובר ל-Tailscale (דרך כתובת ה-100.x שלו),
// האם Tailscale בטלפון פעיל, והאם הטלפון בכלל ברשת הבית.
package il.yoeldru.fujiac;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.Socket;

public final class HomeStatus {
    private HomeStatus() {}

    public static final class Result {
        public boolean pcOnline, serverRunning, phoneVpn, atHome;
        public String text;
        public int level;   // 2 = ירוק, 1 = כתום, 0 = אדום/אפור
    }

    public interface Cb { void done(Result r); }

    /** 1 = מחובר, 0 = המחשב ענה אבל הפורט סגור (דולק), -1 = אין תשובה. */
    static int probe(String host, int port, int timeout) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), timeout);
            return 1;
        } catch (ConnectException e) {
            String m = String.valueOf(e.getMessage());
            return m.contains("refused") ? 0 : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    static boolean phoneVpn(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : cm.getAllNetworks()) {
                NetworkCapabilities nc = cm.getNetworkCapabilities(n);
                if (nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    public static void check(Context ctx, Cb cb) {
        Context c = ctx.getApplicationContext();
        Store st = new Store(c);
        new Thread(() -> {
            Result r = new Result();
            Uri u = Uri.parse(st.serverUrl());
            String host = u.getHost() == null ? "100.108.23.92" : u.getHost();
            int port = u.getPort() > 0 ? u.getPort() : 8080;
            r.phoneVpn = phoneVpn(c);
            int pc = probe(host, port, 2500);
            r.pcOnline = pc >= 0;
            r.serverRunning = pc == 1;
            if (!r.pcOnline) r.atHome = probe("192.168.150.1", 80, 1200) == 1;
            if (r.pcOnline) {
                r.level = 2;
                r.text = "🖥️ מחשב הבית: 🟢 פעיל" + (r.serverRunning ? " · שרת הבית פועל" : "");
            } else if (!r.phoneVpn && r.atHome) {
                r.level = 1;
                r.text = "🖥️ אתה ברשת הבית · Tailscale בטלפון כבוי, אז אי אפשר לבדוק את המחשב";
            } else if (!r.phoneVpn) {
                r.level = 0;
                r.text = "🖥️ Tailscale בטלפון כבוי – לחץ כאן כדי להפעיל";
            } else {
                r.level = 0;
                r.text = "🖥️ מחשב הבית: 🔴 לא זמין – כבוי, בלי אינטרנט, או ש-Tailscale בו לא מחובר";
            }
            new Handler(Looper.getMainLooper()).post(() -> cb.done(r));
        }, "homestatus").start();
    }
}
