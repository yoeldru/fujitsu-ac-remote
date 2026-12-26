// נכתב: 2026-12-26 18:20 (שעון ישראל)
// מקבל את התראת "ערב שבת / ערב חג" (גם כשהאפליקציה סגורה), מציג הודעה וקובע את המועד הבא.
// מטפל גם בכפתורי ההתראה: הפעלה / ביטול של קבוצת תזמונים.
package il.yoeldru.fujiac;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import java.util.List;

public class HolyReceiver extends BroadcastReceiver {
    public static final String ACTION_FIRE = "il.yoeldru.fujiac.HOLY_FIRE";
    public static final String ACTION_GROUP_ON = "il.yoeldru.fujiac.HOLY_GROUP_ON";
    public static final String ACTION_GROUP_OFF = "il.yoeldru.fujiac.HOLY_GROUP_OFF";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        Context c = ctx.getApplicationContext();
        String action = intent.getAction();
        if (ACTION_GROUP_ON.equals(action) || ACTION_GROUP_OFF.equals(action)) {
            String g = intent.getStringExtra("group");
            boolean on = ACTION_GROUP_ON.equals(action);
            int n = SchedGroups.setEnabled(c, g, on);
            ((NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE)).cancel(HolyReminder.NOTIF_ID);
            Toast.makeText(c, (on ? "✅ הופעלו " : "⛔ בוטלו ") + n + " תזמונים בקבוצה \"" + g + "\"", Toast.LENGTH_LONG).show();
            return;
        }
        if (!ACTION_FIRE.equals(action)) return;

        // מה בדיוק הגיע עכשיו? (מועדים שזמנם עבר בדקות האחרונות)
        long now = System.currentTimeMillis();
        List<HolyReminder.Occ> list = HolyReminder.upcoming(c, now - 30 * 60 * 1000L, 3);
        HolyReminder.Occ hit = null;
        for (HolyReminder.Occ o : list) if (o.when <= now + 60 * 1000L) { hit = o; break; }
        if (hit != null) HolyReminder.show(c, hit.title, hit.text);
        HolyReminder.pruneExtra(c);

        // מרענן את נתוני Hebcal אם צריך, וקובע את ההתראה הבאה
        PendingResult pr = goAsync();
        new Thread(() -> {
            try {
                if (HolyReminder.needsRefresh(c)) HolyReminder.fetch(c);
                HolyReminder.schedule(c);
            } finally {
                pr.finish();
            }
        }).start();
    }
}
