package local.notificationpanel;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;
import org.json.JSONTokener;

/** Only aggregates cross the boundary from the status response into the UI. */
final class HermesStatus {
    static final int LIMIT = 256 * 1024;
    static final long FRESH_MS = 5 * 60_000L;

    static String origin(String input) {
        if (input == null || input.length() > 300) return null;
        try {
            URI uri = URI.create(input.trim());
            String path = uri.getRawPath();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || uri.getRawAuthority().endsWith(":")
                    || uri.getPort() == 0 || uri.getPort() > 65535
                    || uri.getHost().contains("%") || !("".equals(path) || "/".equals(path))) return null;
            return "https://" + uri.getRawAuthority();
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    interface Transport {
        HttpsURLConnection open(URL url) throws IOException;
    }

    static String fetch(String address, Transport transport) throws Exception {
        String base = origin(address);
        if (base == null) throw new IOException();
        HttpsURLConnection c = transport.open(new URL(base + "/api/status"));
        try {
            c.setInstanceFollowRedirects(false);
            c.setRequestMethod("GET");
            c.setUseCaches(false);
            c.setAllowUserInteraction(false);
            c.setConnectTimeout(5000);
            c.setReadTimeout(7000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Cache-Control", "no-store");
            if (c.getResponseCode() != 200 || c.getContentLengthLong() > LIMIT) throw new IOException();
            String mime = c.getContentType();
            if (mime == null || !"application/json".equalsIgnoreCase(mime.split(";", 2)[0].trim()))
                throw new IOException();
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] chunk = new byte[4096];
                for (int n; (n = in.read(chunk)) != -1;) {
                    if (body.size() + n > LIMIT) throw new IOException();
                    body.write(chunk, 0, n);
                }
                return aggregate(StandardCharsets.UTF_8.newDecoder()
                        .decode(ByteBuffer.wrap(body.toByteArray())).toString());
            }
        } finally {
            c.disconnect();
        }
    }

    static String aggregate(String body) throws Exception {
        JSONTokener input = new JSONTokener(body);
        Object value = input.nextValue();
        if (!(value instanceof JSONObject) || input.nextClean() != 0) throw new IOException();
        JSONObject root = (JSONObject) value;
        String devices = ratio(root.getJSONArray("devices"), "online");
        String services = ratio(root.getJSONArray("services"), "ok");
        JSONArray jobs = root.getJSONArray("jobs");
        int count = 0;
        for (int i = 0; i < jobs.length(); i++) {
            JSONObject job = jobs.optJSONObject(i);
            Object id = job == null ? null : job.opt("id");
            if (id instanceof Number || (id instanceof String && !((String) id).trim().isEmpty())) count++;
        }
        // The jobs list is a panel snapshot, not an execution queue.
        return "Устройства в сети " + devices + "  ·  Службы в норме " + services
                + "\nЗаданий в сводке " + count;
    }

    private static String ratio(JSONArray rows, String key) throws Exception {
        int ok = 0;
        for (int i = 0; i < rows.length(); i++) {
            Object value = rows.getJSONObject(i).opt(key);
            // Do not turn a string "false" or a missing measurement into a healthy reading.
            if (!(value instanceof Boolean)) throw new IOException();
            if ((Boolean) value) ok++;
        }
        return ok + "/" + rows.length();
    }

    static boolean stale(long success, long now, boolean failed) {
        return success > 0 && (failed || now < success || now - success >= FRESH_MS);
    }

    static String label(long success, long now, boolean failed, boolean restored, boolean loading) {
        if (loading) return stale(success, now, failed) ? "Проверка · данные устарели" : "Проверяем Mini…";
        if (success == 0) return failed ? "Нет ответа от Mini" : "Связь ещё не проверена";
        if (failed) return "Нет ответа · данные устарели";
        if (stale(success, now, false)) return "Данные устарели";
        return restored ? "Связь восстановлена" : "Mini на связи";
    }
}
