package com.xdownloader.catalog.providers;

import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.PluginProvider;
import com.xdownloader.catalog.Ratings;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.http.Http;
import com.xdownloader.http.Json;
import com.xdownloader.log.OperationLog;
import com.xdownloader.util.UrlCodec;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * CurseForge v1 (Bukkit plugins, classId 5).
 *
 * <p>Requires an API key in config; without one the provider reports disabled and
 * every other source keeps working.
 */
public final class CurseForgeProvider implements PluginProvider {
    private final boolean enabled;
    private final String apiKey;
    private final String baseUrl;
    private final PluginSettings settings;
    private final OperationLog log;

    public CurseForgeProvider(boolean enabled, String apiKey, String baseUrl, PluginSettings settings,
            OperationLog log) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.enabled = enabled && !this.apiKey.isEmpty() && baseUrl != null && !baseUrl.isBlank();
        this.baseUrl = baseUrl;
        this.settings = settings;
        this.log = log;
    }

    @Override
    public String id() {
        return "curseforge";
    }

    @Override
    public String displayName() {
        return "CurseForge";
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public List<CatalogEntry> search(String query, int limit) throws IOException {
        String value = query == null ? "" : query.trim();
        String url = baseUrl + "/mods/search?gameId=432&classId=5&searchFilter=" + UrlCodec.query(value)
                + "&pageSize=" + Math.max(1, limit) + "&sortField=2&sortOrder=desc";
        Http.Response response = Http.get(url, headers(), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("CurseForge HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        List<CatalogEntry> entries = new ArrayList<>();
        for (Object element : Json.arrayField(root, "data")) {
            CatalogEntry entry = fromMod(Json.object(element));
            if (entry != null) {
                entries.add(entry);
            }
        }
        return entries;
    }

    @Override
    public CatalogEntry lookup(String slugOrId) throws IOException {
        String value = slugOrId == null ? "" : slugOrId.trim();
        if (value.matches("\\d+")) {
            Http.Response direct = Http.get(baseUrl + "/mods/" + UrlCodec.segment(value), headers(),
                    settings.httpPolicy());
            if (direct.successful()) {
                CatalogEntry entry = fromMod(Json.objectField(Json.object(Json.parse(direct.body())), "data"));
                if (entry != null) {
                    return entry;
                }
            }
        }
        String url = baseUrl + "/mods/search?gameId=432&classId=5&slug=" + UrlCodec.query(value)
                + "&pageSize=5";
        Http.Response response = Http.get(url, headers(), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("CurseForge HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        for (Object element : Json.arrayField(root, "data")) {
            CatalogEntry entry = fromMod(Json.object(element));
            if (entry != null) {
                return entry;
            }
        }
        for (CatalogEntry match : search(value, 5)) {
            if (match.slug().equalsIgnoreCase(value)) {
                return match;
            }
        }
        throw new IOException("CurseForge project not found: " + slugOrId);
    }

    private CatalogEntry fromMod(Map<String, Object> mod) {
        String id = Json.string(mod, "id");
        if (id == null) {
            Object raw = mod.get("id");
            if (raw instanceof Number number) {
                id = Long.toString(number.longValue());
            }
        }
        if (id == null) {
            return null;
        }
        Map<String, Object> links = Json.objectField(mod, "links");
        Map<String, Object> logo = Json.objectField(mod, "logo");
        long downloads = Json.longValue(mod, "downloadCount", 0L);
        String slug = Json.string(mod, "slug", id);
        String author = "";
        List<Object> authors = Json.arrayField(mod, "authors");
        if (!authors.isEmpty()) {
            author = Json.string(Json.object(authors.get(0)), "name", "");
        }
        return new CatalogEntry(
                "curseforge",
                id,
                slug,
                Json.string(mod, "name", slug),
                Json.string(mod, "summary", ""),
                downloads,
                Ratings.fromPopularity(downloads, 0L),
                Json.string(logo, "url", ""),
                Json.string(links, "websiteUrl", "https://www.curseforge.com/minecraft/bukkit-plugins/" + slug),
                "",
                author);
    }

    @Override
    public List<VersionRef> versions(CatalogEntry entry) throws IOException {
        String url = baseUrl + "/mods/" + UrlCodec.segment(entry.id())
                + "/files?pageSize=20&sortField=2&sortOrder=desc";
        Http.Response response = Http.get(url, headers(), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("CurseForge HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        List<VersionRef> versions = new ArrayList<>();
        for (Object element : Json.arrayField(root, "data")) {
            Map<String, Object> file = Json.object(element);
            String downloadUrl = Json.string(file, "downloadUrl");
            String fileName = Json.string(file, "fileName");
            if (downloadUrl == null || fileName == null || !fileName.toLowerCase().endsWith(".jar")) {
                continue;
            }
            versions.add(new VersionRef(
                    Json.string(file, "displayName", fileName),
                    downloadUrl,
                    fileName,
                    null,
                    Json.longValue(file, "fileLength", 0L),
                    Json.string(file, "fileDate", ""),
                    String.join(", ", Json.stringList(file, "gameVersions")),
                    Json.string(file, "releaseType", "")));
        }
        return versions;
    }

    private Map<String, String> headers() {
        return Map.of("Accept", "application/json", "x-api-key", apiKey);
    }
}
