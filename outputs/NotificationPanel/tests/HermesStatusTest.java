package local.notificationpanel;

import android.content.SharedPreferences;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.cert.Certificate;
import java.util.HashMap;
import java.util.Map;
import javax.net.ssl.HttpsURLConnection;

/** JVM only. Every request is handled by a connection double, never a socket. */
public final class HermesStatusTest {
    private static final String BASE = "https://panel.example.invalid";
    private static final String JSON = "{\"devices\":[{\"online\":true,\"name\":\"private\"},"
            + "{\"online\":false}],\"services\":[{\"ok\":false},{\"ok\":true},{\"ok\":true}],"
            + "\"jobs\":[{\"id\":\"job-private\",\"state\":\"done\"},{\"id\":9},{},{\"id\":null}],"
            + "\"other\":{\"secret\":\"ignored\"}}";
    private static final String SUMMARY = "Устройства в сети 1/2  ·  Службы в норме 2/3\nЗаданий в сводке 2";
    private static int checks;

    private static void check(boolean ok, String name) {
        if (!ok) throw new AssertionError(name);
        checks++;
    }

    private static final class Fake extends HttpsURLConnection {
        int calls, reads, code = 200;
        boolean closed;
        String mime = "application/json; charset=utf-8";
        byte[] body = JSON.getBytes(StandardCharsets.UTF_8);
        Fake() throws Exception { super(new URL(BASE)); }
        public void connect() { throw new AssertionError("real connection"); }
        public boolean usingProxy() { return false; }
        public String getCipherSuite() { return null; }
        public Certificate[] getLocalCertificates() { return null; }
        public Certificate[] getServerCertificates() { return null; }
        public void disconnect() { closed = true; }
        public int getResponseCode() { return code; }
        public long getContentLengthLong() { return -1; }
        public String getContentType() { return mime; }
        public InputStream getInputStream() { reads++; return new ByteArrayInputStream(body); }
        String run() throws Exception {
            return HermesStatus.fetch(BASE + "/", url -> {
                if (++calls != 1 || !url.toString().equals(BASE + "/api/status"))
                    throw new AssertionError("wrong endpoint or retry");
                return this;
            });
        }
        void reject() throws Exception {
            try { run(); throw new AssertionError("accepted bad response"); }
            catch (IOException expected) { check(closed && calls == 1, "disconnected without retry"); }
        }
    }

    private static void transport() throws Exception {
        for (String base : new String[]{null, "", "http://host", "file:///x", "//host",
                "https://login@host", "https://x:pass@host", "https://host:65536",
                BASE + "?token=x", BASE + "#x", BASE + "/api/status", BASE + "/../",
                BASE + "\\@other", BASE + "/%2f", BASE + "\nHost: other"}) {
            try {
                HermesStatus.fetch(base, url -> { throw new AssertionError("opened invalid origin"); });
                throw new AssertionError("bad origin");
            } catch (IOException expected) { checks++; }
        }
        check((BASE + ":8443").equals(HermesStatus.origin(BASE + ":8443/")), "explicit port");
        Fake ok = new Fake();
        check(SUMMARY.equals(ok.run()), "only the requested counts");
        check(ok.closed && ok.calls == 1 && ok.reads == 1, "one request");
        check(ok.getRequestMethod().equals("GET") && !ok.getDoOutput(), "GET only");
        check(!ok.getUseCaches() && !ok.getInstanceFollowRedirects(), "no cache or redirect");
        check(ok.getConnectTimeout() > 0 && ok.getReadTimeout() > 0, "timeouts");
        check(ok.getRequestProperties().size() == 2 && "application/json".equals(ok.getRequestProperty("Accept"))
                && "no-store".equals(ok.getRequestProperty("Cache-Control")), "no credentials or user data");
        for (int code : new int[]{301, 302, 303, 307, 308, 401, 403, 429, 500}) {
            Fake error = new Fake(); error.code = code; error.reject();
            check(error.reads == 0, "no error or redirect body");
        }
        Fake html = new Fake(); html.mime = "text/html"; html.reject();
        Fake huge = new Fake(); huge.body = new byte[HermesStatus.LIMIT + 1]; huge.reject();
        Fake badUtf = new Fake(); badUtf.body = new byte[]{(byte)0xff}; badUtf.reject();
        for (String bad : new String[]{"", "{}", "[]", JSON + "{}", JSON.replace("true", "\"true\""),
                JSON.replace("online", "name2"), JSON.replace("jobs", "tasks"), JSON.replace("ok", "status")}) {
            try { HermesStatus.aggregate(bad); throw new AssertionError("accepted bad schema"); }
            catch (IOException | org.json.JSONException expected) { checks++; }
        }
        check(HermesStatus.aggregate("{\"devices\":[],\"services\":[],\"jobs\":[]}")
                .equals("Устройства в сети 0/0  ·  Службы в норме 0/0\nЗаданий в сводке 0"), "empty snapshot");
    }

    private static SharedPreferences memory(Map<String,Object> data) {
        ClassLoader loader = HermesStatusTest.class.getClassLoader();
        SharedPreferences.Editor editor = (SharedPreferences.Editor) Proxy.newProxyInstance(loader,
                new Class<?>[]{SharedPreferences.Editor.class}, (proxy, method, args) -> {
                    if (method.getName().startsWith("put")) data.put((String) args[0], args[1]);
                    else if (method.getName().equals("clear")) data.clear();
                    else if (method.getName().equals("apply")) return null;
                    else throw new AssertionError(method);
                    return proxy;
                });
        return (SharedPreferences) Proxy.newProxyInstance(loader, new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("edit")) return editor;
                    if (method.getName().startsWith("get")) return data.getOrDefault(args[0], args[1]);
                    throw new AssertionError(method);
                });
    }

    private static void lifecycle() {
        Map<String,Object> data = new HashMap<>();
        SharedPreferences local = memory(data);
        check(HermesCard.begin(local) < 0, "disabled by default");
        HermesCard.configure(local, true, BASE);
        long first = HermesCard.begin(local);
        check(first >= 0 && HermesCard.begin(local) < 0, "ignore second tap");
        HermesCard.complete(local, first, SUMMARY, 1000);
        check(!data.toString().contains("job-private") && SUMMARY.equals(data.get("counts")), "aggregates only");
        check(!HermesStatus.stale(1000, 300999, false) && HermesStatus.stale(1000, 301000, false), "expiry");
        check(HermesStatus.stale(1000, 999, false), "clock rollback");
        local = memory(data);
        HermesCard.complete(local, HermesCard.begin(local), null, 2000);
        check(local.getLong("last_success", 0) == 1000 && SUMMARY.equals(data.get("counts")), "preserved");
        check(HermesStatus.label(1000, 2000, local.getBoolean("failed", false), false, false)
                .contains("устарели"), "failure");
        HermesCard.complete(local, HermesCard.begin(local), SUMMARY, 3000);
        check(local.getLong("last_success", 0) == 3000 && !local.getBoolean("failed", true)
                && HermesStatus.label(3000, 3001, false, local.getBoolean("restored", false), false)
                .equals("Связь восстановлена"), "recovery");
        long old = HermesCard.begin(local);
        HermesCard.configure(local, true, "https://other.invalid");
        HermesCard.configure(local, true, BASE);
        HermesCard.complete(local, old, SUMMARY, 4000);
        check(!data.containsKey("counts") && !data.containsKey("last_success"), "discard old response");
        long cancelled = HermesCard.begin(local);
        HermesCard.configure(local, false, "");
        HermesCard.complete(local, cancelled, SUMMARY, 5000);
        check(HermesCard.begin(local) < 0 && !data.containsKey("counts") && !data.containsValue(BASE), "forget");
    }

    public static void main(String[] args) throws Exception {
        transport();
        lifecycle();
        System.out.println("PASS HermesStatus: " + checks + " checks, synthetic transport");
    }
}
