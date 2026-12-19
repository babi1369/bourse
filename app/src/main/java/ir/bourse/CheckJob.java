package ir.bourse;
import android.app.*;
import android.app.job.*;
import android.content.*;
import org.json.*;
import java.time.LocalDate;

public class CheckJob extends JobService {
    @Override public boolean onStartJob(JobParameters p) {
        new Thread(() -> {
            try { check(this); } catch (Exception ignored) { }
            jobFinished(p, false);
        }).start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters p) { return true; }

    static void check(Context c) throws Exception {
        SharedPreferences sp = c.getSharedPreferences("d", 0);
        JSONArray h = new JSONArray(sp.getString("hold", "[]"));
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("s", "هشدار فروش", NotificationManager.IMPORTANCE_HIGH));
        for (int i = 0; i < h.length(); i++) {
            JSONObject o = h.getJSONObject(i);
            Market.Stat s = Market.analyze(o.getString("ins"), o.getString("sym"));
            if (s == null) continue;
            double buy = o.getDouble("price"), peak = Math.max(o.optDouble("peak", buy), s.price);
            o.put("peak", peak);
            long held = LocalDate.now().toEpochDay() - o.getLong("date");
            String why = s.price <= peak * (1 - s.stop) ? "حد ضرر متحرک فعال شد"
                    : s.price >= buy * (1 + s.target) ? "به هدف قیمتی رسید"
                    : !s.up && s.mu < 0 ? "روند نزولی شده"
                    : held >= o.optInt("days", 30) * 7 / 5 ? "زمان نگهداری پیشنهادی تمام شد" : null;
            String key = "a" + s.ins + LocalDate.now();
            if (why != null && !sp.getBoolean(key, false)) {
                nm.notify(s.ins.hashCode(), new Notification.Builder(c, "s")
                        .setSmallIcon(android.R.drawable.ic_dialog_alert)
                        .setContentTitle("بررسی فروش " + s.sym).setContentText(why).build());
                sp.edit().putBoolean(key, true).apply();
            }
        }
        // فقط اگر کاربر در این فاصله سبد را تغییر نداده باشد
        if (new JSONArray(sp.getString("hold", "[]")).length() == h.length())
            sp.edit().putString("hold", h.toString()).apply();
    }
}
