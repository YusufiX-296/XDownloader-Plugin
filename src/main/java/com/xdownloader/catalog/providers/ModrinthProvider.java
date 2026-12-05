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
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Modrinth v2. The same class serves {@code modrinth.black} through a different
 * base URL, so a mirror with the documented API works without new code.
 */
public final class ModrinthProvider implements PluginProvider {
    private final String id;
    private final String displayName;
    private final boolean enabled;
    private final String baseUrl;
    private final PluginSettings settings;
    private final OperationLog log;

    public ModrinthProvider(String id, String displayName, boolean enabled, String baseUrl,
            PluginSettings settings, OperationLog log) {
        this.id = id;
        this.displayName = displayName;
        this.enabled = enabled && baseUrl != null && !baseUrl.isBlank();
        this.baseUrl = baseUrl;
        this.settings = settings;
        this.log = log;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String displayName() {
        return displayName;
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public List<CatalogEntry> search(String query, int limit) throws IOException {
        String value = query == null ? "" : query.trim();
        String index = value.isEmpty() ? "downloads" : "relevance";
        String facets = "[[\"project_type:plugin\"]]";
        String url = baseUrl + "/search?query=" + UrlCodec.query(value) + "&limit=" + Math.max(1, limit)
                + "&index=" + index + "&facets=" + UrlCodec.query(facets);
        Http.Response response = Http.get(url, headers(), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("Modrinth HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        List<CatalogEntry> entries = new ArrayList<>();
        for (Object element : Json.arrayField(root, "hits")) {
            Map<String, Object> hit = Json.object(element);
            String projectId = Json.string(hit, "project_id");
            if (projectId == null) {
                continue;
            }
            String slug = Json.string(hit, "slug", projectId);
            String name = Json.string(hit, "title", slug);
            long downloads = Json.longValue(hit, "downloads", 0L);
            long follows = Json.longValue(hit, "follows", 0L);
            entries.add(new CatalogEntry(
                    id,
                    projectId,
                    slug,
                    name,
                    Json.string(hit, "description", ""),
                    downloads,
                    Ratings.fromPopularity(downloads, follows),
                    Json.string(hit, "icon_url", ""),
                    "https://modrinth.com/plugin/" + slug,
                    Json.string(hit, "latest_version", ""),
                    Json.string(hit, "author", "")));
        }
        return entries;
    }

    @Override
    public CatalogEntry lookup(String slugOrId) throws IOException {
        String url = baseUrl + "/project/" + UrlCodec.segment(slugOrId);
        Http.Response response = Http.get(url, headers(), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("Modrinth HTTP " + response.status());
        }
        Map<String, Object> project = Json.object(Json.parse(response.body()));
        String projectId = Json.string(project, "id");
        if (projectId == null) {
            throw new IOException("Modrinth project not found");
        }
        String slug = Json.string(project, "slug", slugOrId);
        long downloads = Json.longValue(project, "downloads", 0L);
        long follows = Json.longValue(project, "followers", 0L);
        return new CatalogEntry(
                id,
                projectId,
                slug,
                Json.string(project, "title", slug),
                Json.string(project, "description", ""),
                downloads,
                Ratings.fromPopularity(downloads, follows),
                Json.string(project, "icon_url", ""),
                "https://modrinth.com/plugin/" + slug,
                "",
                "");
    }

    @Override
    public List<VersionRef> versions(CatalogEntry entry) throws IOException {
        String url = baseUrl + "/project/" + UrlCodec.segment(entry.id()) + "/version?loaders="
                + UrlCodec.query("[\"paper\",\"spigot\",\"bukkit\"]");
        Http.Response response = Http.get(url, headers(), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("Modrinth HTTP " + response.status());
        }
        List<VersionRef> versions = new ArrayList<>();
        for (Object element : Json.array(Json.parse(response.body()))) {
            Map<String, Object> version = Json.object(element);
            String versionNumber = Json.string(version, "version_number");
            Map<String, Object> file = primaryFile(version);
            if (versionNumber == null || file == null) {
                continue;
            }
            String downloadUrl = Json.string(file, "url");
            if (downloadUrl == null) {
                continue;
            }
            versions.add(new VersionRef(
                    versionNumber,
                    downloadUrl,
                    Json.string(file, "filename", entry.slug() + "-" + versionNumber + ".jar"),
                    null,
                    Json.longValue(file, "size", 0L),
                    Json.string(version, "date_published", ""),
                    String.join(", ", Json.stringList(version, "game_versions")),
                    String.join("/", Json.stringList(version, "loaders"))));
        }
        versions.sort(Comparator.comparing(VersionRef::published, Comparator.nullsFirst(Comparator.naturalOrder()))
                .reversed());
        return versions;
    }

    private static Map<String, Object> primaryFile(Map<String, Object> version) {
        List<Object> files = Json.arrayField(version, "files");
        Map<String, Object> fallback = null;
        for (Object element : files) {
            Map<String, Object> file = Json.object(element);
            String name = Json.string(file, "filename", "").toLowerCase(Locale.ROOT);
            if (!name.endsWith(".jar")) {
                continue;
            }
            if (Json.bool(file, "primary", false)) {
                return file;
            }
            if (fallback == null) {
                fallback = file;
            }
        }
        return fallback;
    }

    private Map<String, String> headers() {
        return Map.of("Accept", "application/json");
    }
}
