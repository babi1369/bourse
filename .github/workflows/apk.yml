package ir.bourse;
import org.json.*;
import javax.net.ssl.*;
import java.io.*;
import java.net.*;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.*;

class Market {
    static final String API = "https://cdn.tsetmc.com/api/";
    static SSLSocketFactory factory;

    /* گواهی ناقص سرور tsetmc را فقط برای همین سرور می‌پذیرد (داده‌ی عمومی، بدون رمز) */
    static synchronized SSLSocketFactory factory() throws Exception {
        if (factory == null) {
            TrustManager[] tm = {new X509TrustManager() {
                public void checkClientTrusted(X509Certificate[] c, String a) { }
                public void checkServerTrusted(X509Certificate[] c, String a) { }
                public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            }};
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, tm, new SecureRandom());
            factory = ctx.getSocketFactory();
        }
        return factory;
    }

    static JSONObject get(String path) throws Exception {
        HttpsURLConnection c = (HttpsURLConnection) new URL(API + path).openConnection();
        c.setSSLSocketFactory(factory());
        c.setHostnameVerifier((host, session) -> host.equals("cdn.tsetmc.com"));
        c.setRequestProperty("User-Agent", "Mozilla/5.0");
        c.setConnectTimeout(15000);
        c.setReadTimeout(20000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            return new JSONObject(out.toString("UTF-8"));
        }
    }

    static JSONArray watch() throws Exception {
        return get("ClosingPrice/GetMarketWatch?market=0&industrialGroup=&paperTypes%5B0%5D=1&paperTypes%5B1%5D=2&showTraded=false&withBestLimits=false&hEven=0&RefID=0").getJSONArray("marketwatch");
    }

    static class Stat {
        String ins, sym;
        double price, mu, sd, rsi, score, target, stop;
        int days;
        boolean up;
    }

    /* null = تاریخچه کافی نیست */
    static Stat analyze(String ins, String sym) throws Exception {
        JSONArray a = get("ClosingPrice/GetClosingPriceDailyList/" + ins + "/0").getJSONArray("closingPriceDailyList");
        List<JSONObject> d = new ArrayList<>(); // جدیدترین اول
        for (int i = 0; i < a.length() && d.size() < 60; i++) {
            JSONObject o = a.getJSONObject(i);
            if (o.optDouble("qTotTran5J", 0) > 0) d.add(o);
        }
        if (d.size() < 60) return null;
        double[] r = new double[60];
        double level = 1, sum = 0, var = 0, gain = 0, loss = 0, ma20 = 0, ma60 = 0;
        for (int i = 0; i < 60; i++) {
            JSONObject o = d.get(59 - i);
            double y = o.optDouble("priceYesterday", 0);
            r[i] = y > 0 ? Math.log(o.getDouble("pClosing") / y) : 0;
            level *= Math.exp(r[i]);
            sum += r[i];
            ma60 += level / 60;
            if (i >= 40) ma20 += level / 20;
            if (i >= 46) { if (r[i] > 0) gain += r[i]; else loss -= r[i]; }
        }
        Stat s = new Stat();
        s.ins = ins; s.sym = sym;
        s.price = d.get(0).getDouble("pDrCotVal");
        s.mu = sum / 60;
        for (double x : r) var += (x - s.mu) * (x - s.mu) / 59;
        s.sd = Math.sqrt(var);
        s.rsi = gain + loss == 0 ? 50 : 100 * gain / (gain + loss);
        s.up = level > ma20 && ma20 > ma60;
        s.score = s.sd == 0 ? 0 : s.mu / s.sd;
        s.target = Math.max(.08, Math.min(.30, 2 * s.sd * Math.sqrt(20)));
        s.stop = Math.max(.06, Math.min(.15, 2 * s.sd * Math.sqrt(5)));
        s.days = s.mu > 0 ? (int) Math.max(5, Math.min(60, s.target / s.mu)) : 0;
        return s;
    }
}
