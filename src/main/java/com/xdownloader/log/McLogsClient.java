package com.xdownloader.log;

import com.xdownloader.http.Http;
import com.xdownloader.http.HttpPolicy;
import com.xdownloader.http.Json;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Uploads a plain-text log bundle to mclo.gs and returns the share URL. */
public final class McLogsClient {
    private static final String ENDPOINT = "https://api.mclo.gs/1/log";
    private static final int MAX_CONTENT_BYTES = 3 * 1024 * 1024;

    private final HttpPolicy policy;

    public McLogsClient(HttpPolicy policy) {
        this.policy = policy;
    }

    private static String tailBytes(String value, int maxBytes) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return value;
        }
        int start = bytes.length - maxBytes;
        while (start < bytes.length && (bytes[start] & 0xC0) == 0x80) {
            start++;
        }
        return new String(bytes, start, bytes.length - start, StandardCharsets.UTF_8);
    }

    public String upload(String content) throws IOException {
        if (content == null || content.isBlank()) {
            throw new IOException("Nothing to upload");
        }
        content = tailBytes(content, MAX_CONTENT_BYTES);
        String body = "content=" + URLEncoder.encode(content, StandardCharsets.UTF_8);
        Http.Response response = Http.postForm(ENDPOINT, body, policy);
        if (!response.successful()) {
            throw new IOException("mclo.gs returned HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        if (!Json.bool(root, "success", false)) {
            throw new IOException(Json.string(root, "error", "mclo.gs rejected the upload"));
        }
        String url = Json.string(root, "url");
        if (url == null || url.isBlank()) {
            throw new IOException("mclo.gs response had no URL");
        }
        return url;
    }
}
