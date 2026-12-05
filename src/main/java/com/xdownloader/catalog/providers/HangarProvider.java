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
 * Hangar v1 (PaperMC). The API keys projects by slug while pages use
 * {@code owner/slug}; only the PAPER download channel is accepted.
 */
public final class HangarProvider implements PluginProvider {
    private final boolean enabled;
    private final String baseUrl;
    private final PluginSettings settings;
    private final OperationLog log;

    public HangarProvider(boolean enabled, String baseUrl, PluginSettings settings, OperationLog log) {
        this.enabled = enabled && baseUrl != null && !baseUrl.isBlank();
        this.baseUrl = baseUrl;
        this.settings = settings;
        this.log = log;
    }

    @Override
    public String id() {
        return "hangar";
    }

    @Override
    public String displayName() {
        return "Hangar";
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public List<CatalogEntry> search(String query, int limit) throws IOException {
        String value = query == null ? "" : query.trim();
        String url = baseUrl + "/projects?q=" + UrlCodec.query(value) + "&limit=" + Math.max(1, limit)
                + "&offset=0";
        Http.Response response = Http.get(url, Map.of("Accept", "application/json"), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("Hangar HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        List<CatalogEntry> entries = new ArrayList<>();
        for (Object element : Json.arrayField(root, "result")) {
            CatalogEntry entry = fromProject(Json.object(element));
            if (entry != null) {
                entries.add(entry);
            }
        }
        return entries;
    }

    @Override
    public CatalogEntry lookup(String slugOrId) throws IOException {
        String slug = slugOrId == null ? "" : slugOrId.trim();
        int slash = slug.lastIndexOf('/');
        if (slash >= 0) {
            slug = slug.substring(slash + 1);
        }
        String url = baseUrl + "/projects/" + UrlCodec.segment(slug);
        Http.Response response = Http.get(url, Map.of("Accept", "application/json"), settings.httpPolicy());
        if (response.successful()) {
            CatalogEntry entry = fromProject(Json.object(Json.parse(response.body())));
            if (entry != null) {
                return entry;
            }
        }
        List<CatalogEntry> matches = search(slug, 5);
        for (CatalogEntry entry : matches) {
            if (entry.slug().equalsIgnoreCase(slug)) {
                return entry;
            }
        }
        throw new IOException("Hangar project not found: " + slugOrId);
    }

    private CatalogEntry fromProject(Map<String, Object> project) {
        Map<String, Object> namespace = Json.objectField(project, "namespace");
        String owner = Json.string(namespace, "owner", "");
        String slug = Json.string(namespace, "slug", "");
        if (owner.isEmpty() || slug.isEmpty()) {
            return null;
        }
        String name = Json.string(project, "name", slug);
        Map<String, Object> stats = Json.objectField(project, "stats");
        long downloads = Json.longValue(stats, "downloads", 0L);
        long stars = Json.longValue(stats, "stars", 0L);
        return new CatalogEntry(
                "hangar",
                slug,
                slug,
                name,
                Json.string(project, "description", ""),
                downloads,
                Ratings.fromPopularity(downloads, stars),
                Json.string(project, "avatarUrl", ""),
                "https://hangar.papermc.io/" + owner + "/" + slug,
                "",
                owner);
    }

    @Override
    public List<VersionRef> versions(CatalogEntry entry) throws IOException {
        String slug = entry.id();
        int slash = slug.lastIndexOf('/');
        if (slash >= 0) {
            slug = slug.substring(slash + 1);
        }
        String url = baseUrl + "/projects/" + UrlCodec.segment(slug)
                + "/versions?limit=10&offset=0";
        Http.Response response = Http.get(url, Map.of("Accept", "application/json"), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("Hangar HTTP " + response.status());
        }
        Map<String, Object> root = Json.object(Json.parse(response.body()));
        List<VersionRef> versions = new ArrayList<>();
        for (Object element : Json.arrayField(root, "result")) {
            Map<String, Object> version = Json.object(element);
            String name = Json.string(version, "name");
            if (name == null) {
                continue;
            }
            Map<String, Object> downloads = Json.objectField(version, "downloads");
            Map<String, Object> paper = Json.object(downloads.get("PAPER"));
            Map<String, Object> fileInfo = Json.objectField(paper, "fileInfo");
            String downloadUrl = Json.string(paper, "downloadUrl");
            if (downloadUrl == null) {
                downloadUrl = baseUrl + "/projects/" + UrlCodec.segment(slug)
                        + "/versions/" + UrlCodec.segment(name) + "/PAPER/download";
            }
            Map<String, Object> dependencies = Json.objectField(version, "platformDependencies");
            List<String> paperVersions = Json.stringList(dependencies, "PAPER");
            versions.add(new VersionRef(
                    name,
                    downloadUrl,
                    Json.string(fileInfo, "name", entry.slug() + "-" + name + ".jar"),
                    Json.string(fileInfo, "sha256Hash"),
                    Json.longValue(fileInfo, "sizeBytes", 0L),
                    Json.string(version, "createdAt", ""),
                    String.join(", ", paperVersions),
                    "Paper"));
        }
        return versions;
    }
}
