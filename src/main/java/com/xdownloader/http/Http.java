package com.xdownloader.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Small blocking HTTP client on {@link HttpURLConnection}.
 *
 * <p>Chosen over {@code java.net.http.HttpClient} because the plugin supports
 * Minecraft versions whose JVM floor is Java 17 for modern servers but whose
 * hosting panels occasionally pin older runtimes; {@code HttpURLConnection} is
 * available everywhere. Redirects are followed manually so headers survive and
 * every hop is re-checked by {@link UrlGuard}.
 */
public final class Http {
    public static final String USER_AGENT = "XDownloader/1.0 (Minecraft server plugin)";
    private static final int MAX_REDIRECTS = 6;
    private static final int BUFFER_SIZE = 64 * 1024;
    private static final long MAX_JSON_BYTES = 8L * 1024 * 1024;

    private Http() {
    }

    public interface Progress {
        void onProgress(long read, long total);
    }

    public record Response(int status, String body, String finalUrl) {
        public boolean successful() {
            return status >= 200 && status < 300;
        }
    }

    public static Response get(String url, Map<String, String> headers, HttpPolicy policy) throws IOException {
        HttpURLConnection connection = connect(url, "GET", headers, policy);
        boolean complete = false;
        try {
            int status = connection.getResponseCode();
            String body = readBody(connection, policy);
            complete = true;
            return new Response(status, body, connection.getURL().toString());
        } finally {
            if (!complete) {
                connection.disconnect();
            }
        }
    }

    public static Response postForm(String url, String formBody, HttpPolicy policy) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        headers.put("Accept", "application/json");
        HttpURLConnection connection = connect(url, "POST", headers, policy);
        boolean complete = false;
        try {
            byte[] payload = formBody.getBytes(StandardCharsets.UTF_8);
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
            int status = connection.getResponseCode();
            String body = readBody(connection, policy);
            complete = true;
            return new Response(status, body, connection.getURL().toString());
        } finally {
            if (!complete) {
                connection.disconnect();
            }
        }
    }

    /**
     * Streams {@code url} into {@code destination}, writing through a sibling
     * {@code .part} file so a half-finished download is never mistaken for a plugin.
     *
     * @return the final URL after redirects
     */
    public static String download(String url, Path destination, Map<String, String> headers, HttpPolicy policy,
            Progress progress) throws IOException {
        HttpURLConnection connection = connect(url, "GET", headers, policy);
        Path temp = null;
        boolean complete = false;
        try {
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) {
                throw new IOException("HTTP " + status + " from " + connection.getURL());
            }
            long total = connection.getContentLengthLong();
            if (total > policy.maxBytes()) {
                throw new IOException("Remote file is larger than the configured limit");
            }
            Path parent = destination.toAbsolutePath().getParent();
            Files.createDirectories(parent);
            temp = parent.resolve(destination.getFileName().toString() + ".part");
            Files.deleteIfExists(temp);
            long read = 0;
            try (InputStream input = connection.getInputStream();
                    OutputStream output = Files.newOutputStream(temp, StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[BUFFER_SIZE];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    read += count;
                    if (read > policy.maxBytes()) {
                        throw new IOException("Download exceeded the configured size limit");
                    }
                    output.write(buffer, 0, count);
                    if (progress != null) {
                        progress.onProgress(read, total);
                    }
                }
            }
            if (read == 0) {
                throw new IOException("Remote file was empty");
            }
            move(temp, destination);
            complete = true;
            return connection.getURL().toString();
        } catch (IOException failure) {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // Nothing else to do: the temp file is outside the plugin registry.
                }
            }
            throw failure;
        } finally {
            if (!complete) {
                connection.disconnect();
            }
        }
    }

    private static void move(Path source, Path destination) throws IOException {
        try {
            Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException fallback) {
            Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static HttpURLConnection connect(String url, String method, Map<String, String> headers, HttpPolicy policy)
            throws IOException {
        String current = url;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            URI uri = UrlGuard.requireSafe(current, policy.allowPrivateHosts());
            URL target = uri.toURL();
            HttpURLConnection connection = (HttpURLConnection) target.openConnection();
            connection.setConnectTimeout(policy.connectTimeoutMs());
            connection.setReadTimeout(policy.readTimeoutMs());
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setRequestMethod(method);
            connection.setRequestProperty("User-Agent", USER_AGENT);
            connection.setRequestProperty("Accept", "application/json, text/plain, */*");
            connection.setRequestProperty("Accept-Encoding", "identity");
            if (headers != null) {
                for (Map.Entry<String, String> entry : headers.entrySet()) {
                    connection.setRequestProperty(entry.getKey(), entry.getValue());
                }
            }
            int status = connection.getResponseCode();
            if (status != 301 && status != 302 && status != 303 && status != 307 && status != 308) {
                return connection;
            }
            String location = connection.getHeaderField("Location");
            connection.disconnect();
            if (location == null || location.isBlank()) {
                throw new IOException("Redirect without a Location header from " + current);
            }
            current = uri.resolve(location).toString();
            if (method.equals("POST") && status == 303) {
                method = "GET";
            }
        }
        throw new IOException("Too many redirects");
    }

    private static String readBody(HttpURLConnection connection, HttpPolicy policy) throws IOException {
        InputStream stream;
        if (connection.getResponseCode() >= 400) {
            stream = connection.getErrorStream();
        } else {
            stream = connection.getInputStream();
        }
        if (stream == null) {
            return "";
        }
        long limit = Math.min(policy.maxBytes(), MAX_JSON_BYTES);
        try (InputStream input = stream; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[BUFFER_SIZE];
            long read = 0;
            int count;
            while ((count = input.read(buffer)) != -1) {
                read += count;
                if (read > limit) {
                    throw new IOException("Response body exceeded the size limit");
                }
                output.write(buffer, 0, count);
            }
            return output.toString(StandardCharsets.UTF_8);
        }
    }
}
