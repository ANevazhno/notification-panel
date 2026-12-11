package local.notificationpanel;

import android.util.JsonReader;
import android.util.JsonToken;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

/** Read-only Hermes protocol; HTTP error bodies and exception details never reach the UI. */
final class HermesDigestClient {
    static final int MAX_ADDRESS = 2048;
    static final int MAX_TOKEN = 1024;
    private static final int MIN_TOKEN = 32;
    static final long DEADLINE_MS = 15_000;
    private static final int IO_TIMEOUT_MS = 5_000;
    private static final int MAX_RESPONSE = 256 * 1024;
    private static final int MAX_TEXT = 100_000;
    private static final String PATH = "/v1/digest/latest";
    private static final Pattern BEARER = Pattern.compile("[A-Za-z0-9._~+/-]+=*");

    enum Status { OK, EMPTY, AUTH, NETWORK, REDIRECT, SERVER, INVALID }

    static final class Result {
        final Status status;
        final String generatedAt;
        final String text;

        Result(Status status) { this(status, "", ""); }

        Result(Status status, String generatedAt, String text) {
            this.status = status;
            this.generatedAt = generatedAt;
            this.text = text;
        }
    }

    static String origin(String address) {
        if (address.length() > MAX_ADDRESS) return null;
        try {
            URI uri = new URI(address);
            String path = uri.getRawPath();
            int port = uri.getPort();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null || !("".equals(path) || "/".equals(path))
                    || port == 0 || port > 65535) return null;
            return new URI("https", null, uri.getHost(), port, null, null, null).toASCIIString();
        } catch (URISyntaxException ignored) {
            return null;
        }
    }

    static boolean validToken(String token) {
        return token.length() >= MIN_TOKEN && token.length() <= MAX_TOKEN && BEARER.matcher(token).matches();
    }

    static final class Request {
        private boolean cancelled;
        private HttpsURLConnection active;

        Result fetch(String origin, String token) {
            HttpsURLConnection connection = null;
            try {
                connection = (HttpsURLConnection) new URL(origin + PATH).openConnection();
                synchronized (this) {
                    if (cancelled) return new Result(Status.NETWORK);
                    active = connection;
                }
                connection.setRequestMethod("GET");
                connection.setInstanceFollowRedirects(false);
                connection.setUseCaches(false);
                connection.setConnectTimeout(IO_TIMEOUT_MS);
                connection.setReadTimeout(IO_TIMEOUT_MS);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("Cache-Control", "no-store");
                connection.setRequestProperty("Authorization", "Bearer " + token);
                if (isCancelled()) return new Result(Status.NETWORK);
                int code = connection.getResponseCode();
                if (code == 401 || code == 403) return new Result(Status.AUTH);
                if (code == 404) return new Result(Status.EMPTY);
                if (code >= 300 && code < 400) return new Result(Status.REDIRECT);
                if (code != 200) return new Result(Status.SERVER);
                String type = connection.getHeaderField("Content-Type");
                String encoding = connection.getHeaderField("Content-Encoding");
                if (type == null || !"application/json".equalsIgnoreCase(type.split(";", 2)[0].trim())
                        || (encoding != null && !"identity".equalsIgnoreCase(encoding.trim()))
                        || connection.getContentLengthLong() > MAX_RESPONSE) return new Result(Status.INVALID);
                byte[] body;
                try (InputStream stream = connection.getInputStream()) {
                    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = stream.read(buffer)) != -1) {
                        if (isCancelled()) return new Result(Status.NETWORK);
                        if (count > MAX_RESPONSE - bytes.size()) return new Result(Status.INVALID);
                        bytes.write(buffer, 0, count);
                    }
                    body = bytes.toByteArray();
                }
                return parse(body);
            } catch (IOException | RuntimeException ignored) {
                return new Result(Status.NETWORK);
            } finally {
                synchronized (this) {
                    // Cancellation already owns the disconnect when it has detached this connection.
                    if (connection == active) active = null;
                    else if (cancelled) connection = null;
                }
                if (connection != null) disconnectQuietly(connection);
            }
        }

        synchronized boolean isCancelled() { return cancelled; }

        void cancel() {
            HttpsURLConnection connection;
            synchronized (this) {
                cancelled = true;
                connection = active;
                active = null;
            }
            // Some platform implementations may block in disconnect(); never call it from the UI.
            if (connection != null) new Thread(() -> disconnectQuietly(connection), "hermes-disconnect").start();
        }
    }

    private static void disconnectQuietly(HttpsURLConnection connection) {
        try { connection.disconnect(); } catch (RuntimeException ignored) { }
    }

    private static Result parse(byte[] bytes) {
        try {
            String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            try (JsonReader reader = new JsonReader(new StringReader(json))) {
                String generatedAt = null;
                String text = null;
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    if ("generatedAt".equals(key)) {
                        if (generatedAt != null || reader.peek() != JsonToken.STRING) return new Result(Status.INVALID);
                        generatedAt = reader.nextString();
                    } else if ("text".equals(key)) {
                        if (text != null || reader.peek() != JsonToken.STRING) return new Result(Status.INVALID);
                        text = reader.nextString();
                    } else {
                        reader.skipValue();
                    }
                }
                reader.endObject();
                if (reader.peek() != JsonToken.END_DOCUMENT || generatedAt == null || generatedAt.length() > 64
                        || text == null || text.length() > MAX_TEXT) return new Result(Status.INVALID);
                OffsetDateTime.parse(generatedAt);
                return new Result(Status.OK, generatedAt, text);
            }
        } catch (IOException | IllegalStateException | DateTimeParseException ignored) {
            return new Result(Status.INVALID);
        }
    }

    private HermesDigestClient() {}
}
