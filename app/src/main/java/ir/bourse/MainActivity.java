package ir.bourse;
import android.app.*;
import android.app.job.*;
import android.content.*;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.*;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    static final double BUY_FEE = 0.0037, SELL_FEE = 0.0088; // کارمزد تقریبی
    SharedPreferences sp;
    LinearLayout out;
    final Map<String, Market.Stat> found = new HashMap<>();

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        sp = getSharedPreferences("d", 0);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(1);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(24, 24, 24, 24);
        root.setFitsSystemWindows(true);
        button(root, "سرمایه من", v -> askCapital());
        button(root, "اسکن بازار و پیشنهاد", v -> scan());
        button(root, "ثبت خرید", v -> addBuy());
        button(root, "به‌روزرسانی سبد", v -> portfolio());
        out = new LinearLayout(this);
        out.setOrientation(1);
        ScrollView sv = new ScrollView(this);
        sv.addView(out);
        root.addView(sv);
        setContentView(root);
        requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
        getSystemService(JobScheduler.class).schedule(new JobInfo.Builder(1, new ComponentName(this, CheckJob.class))
                .setPeriodic(15 * 60 * 1000).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
        if (!sp.contains("cap")) askCapital();
    }

    void button(LinearLayout p, String t, View.OnClickListener l) {
        Button x = new Button(this);
        x.setText(t);
        x.setOnClickListener(l);
        p.addView(x);
    }
    TextView text(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(16);
        v.setPadding(0, 16, 0, 16);
        out.addView(v);
        return v;
    }
    EditText field(LinearLayout p, String hint, boolean number) {
        EditText e = new EditText(this);
        e.setHint(hint);
        if (number) e.setInputType(InputType.TYPE_CLASS_NUMBER);
        p.addView(e);
        return e;
    }
    void dialog(String title, View v, Runnable ok) {
        new AlertDialog.Builder(this).setTitle(title).setView(v)
                .setPositiveButton("ثبت", (d, w) -> {
                    try { ok.run(); } catch (Exception e) { Toast.makeText(this, "ورودی نادرست", 1).show(); }
                }).setNegativeButton("انصراف", null).show();
    }
    void askCapital() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(1);
        EditText e = field(l, "مبلغ به ریال", true);
        dialog("سرمایه اولیه", l, () -> sp.edit().putLong("cap", Long.parseLong(e.getText().toString())).apply());
    }

    void scan() {
        out.removeAllViews();
        TextView status = text("در حال دریافت بازار...");
        new Thread(() -> {
            try {
                JSONArray w = Market.watch();
                ExecutorService pool = Executors.newFixedThreadPool(6);
                List<Future<Market.Stat>> jobs = new ArrayList<>();
                for (int i = 0; i < w.length(); i++) {
                    JSONObject o = w.getJSONObject(i);
                    String ins = o.getString("insCode"), sym = o.getString("lva");
                    jobs.add(pool.submit(() -> Market.analyze(ins, sym)));
                }
                pool.shutdown();
                List<Market.Stat> all = new ArrayList<>();
                int done = 0, rising = 0;
                for (Future<Market.Stat> f : jobs) {
                    try {
                        Market.Stat s = f.get();
                        if (s != null) { all.add(s); if (s.up) rising++; }
                    } catch (Exception ignored) { }
                    int n = ++done;
                    runOnUiThread(() -> status.setText("تحلیل " + n + " از " + jobs.size()));
                }
                double breadth = all.isEmpty() ? 0 : (double) rising / all.size();
                List<Market.Stat> best = new ArrayList<>();
                for (Market.Stat s : all) if (s.up && s.mu > 0 && s.rsi < 75) best.add(s);
                best.sort((x, y) -> Double.compare(y.score, x.score));
                if (best.size() > 5) best = best.subList(0, 5);
                List<Market.Stat> top = best;
                runOnUiThread(() -> show(top, breadth, all.size()));
            } catch (Exception e) {
                runOnUiThread(() -> status.setText("خطا: " + e.getMessage() + "\nفیلترشکن را خاموش کنید."));
            }
        }).start();
    }

    void show(List<Market.Stat> top, double breadth, int count) {
        out.removeAllViews();
        double cap = sp.getLong("cap", 0) * (breadth < .4 ? .5 : 1), inv = 0;
        for (Market.Stat s : top) inv += 1 / s.sd;
        text(String.format("%d سهم تحلیل شد. %.0f٪ بازار صعودی است.%s", count, breadth * 100,
                breadth < .4 ? "\nبازار ضعیف است؛ نصف سرمایه نقد بماند." : ""));
        for (Market.Stat s : top) {
            found.put(s.sym, s);
            double money = Math.min(cap * (1 / s.sd) / inv, cap * .3);
            text(String.format("%s | قیمت %,.0f\nمبلغ پیشنهادی: %,.0f (حدود %,d سهم)\nنگهداری: حدود %d روز کاری\nهدف +%.0f٪ | حد ضرر -%.0f٪ | RSI %.0f",
                    s.sym, s.price, money, (long) (money / (s.price * (1 + BUY_FEE))), s.days, s.target * 100, s.stop * 100, s.rsi));
        }
        if (top.isEmpty()) text("فعلاً سهمی شرایط خرید ندارد.");
    }

    JSONArray holdings() {
        try { return new JSONArray(sp.getString("hold", "[]")); } catch (JSONException e) { return new JSONArray(); }
    }

    void addBuy() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(1);
        EditText sym = field(l, "نماد", false), qty = field(l, "تعداد سهم", true), price = field(l, "قیمت خرید هر سهم (ریال)", true);
        dialog("ثبت خرید", l, () -> {
            String name = norm(sym.getText().toString());
            long q = Long.parseLong(qty.getText().toString()), p = Long.parseLong(price.getText().toString());
            new Thread(() -> {
                String msg = "نماد پیدا نشد";
                try {
                    JSONArray w = Market.watch();
                    for (int i = 0; i < w.length(); i++) {
                        JSONObject o = w.getJSONObject(i);
                        if (!norm(o.getString("lva")).equals(name)) continue;
                        Market.Stat s = Market.analyze(o.getString("insCode"), name);
                        JSONObject h = new JSONObject().put("ins", o.getString("insCode")).put("sym", name)
                                .put("qty", q).put("price", p).put("date", LocalDate.now().toEpochDay())
                                .put("days", s == null || s.days == 0 ? 30 : s.days);
                        sp.edit().putString("hold", holdings().put(h).toString()).apply();
                        msg = "ثبت شد";
                        break;
                    }
                } catch (Exception e) { msg = "خطا: " + e.getMessage(); }
                String m = msg;
                runOnUiThread(() -> Toast.makeText(this, m, 1).show());
            }).start();
        });
    }
    static String norm(String s) { return s.trim().replace('ی', 'ي').replace('ک', 'ك'); }

    void portfolio() {
        out.removeAllViews();
        TextView total = text("در حال به‌روزرسانی...");
        JSONArray h = holdings();
        new Thread(() -> {
            double cost = 0, value = 0;
            int failed = 0;
            for (int i = 0; i < h.length(); i++) {
                try {
                    JSONObject o = h.getJSONObject(i);
                    double now = Market.get("ClosingPrice/GetClosingPriceInfo/" + o.getString("ins"))
                            .getJSONObject("closingPriceInfo").getDouble("pDrCotVal");
                    double c = o.getDouble("qty") * o.getDouble("price") * (1 + BUY_FEE);
                    double v = o.getDouble("qty") * now * (1 - SELL_FEE);
                    cost += c; value += v;
                    String line = String.format("%s | قیمت %,.0f\nسود/زیان: %,.0f (%.1f٪)", o.getString("sym"), now, v - c, (v / c - 1) * 100);
                    int index = i;
                    runOnUiThread(() -> {
                        TextView t = text(line + "\n(برای حذف، نگه دارید)");
                        t.setOnLongClickListener(x -> {
                            JSONArray a = holdings();
                            a.remove(index);
                            sp.edit().putString("hold", a.toString()).apply();
                            portfolio();
                            return true;
                        });
                    });
                } catch (Exception e) { failed++; }
            }
            String sum = cost == 0 ? "داده‌ای برای نمایش نیست" : String.format("کل سبد: %,.0f\nسود/زیان کل: %,.0f (%.1f٪)", value, value - cost, (value / cost - 1) * 100);
            if (failed > 0) sum += "\n" + failed + " سهم دریافت نشد";
            String s = sum;
            runOnUiThread(() -> total.setText(s));
            try { CheckJob.check(this); } catch (Exception ignored) { }
        }).start();
    }
}
