package com.xdownloader.link;

import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.CatalogService;
import com.xdownloader.catalog.VersionRef;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.http.Http;
import com.xdownloader.http.UrlGuard;
import com.xdownloader.update.UpdateService;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a marketplace or forum URL into a concrete jar URL.
 *
 * <p>Marketplace pages are resolved through their API instead of scraping, which
 * keeps the result exact. Forum pages without an API are fetched and scanned for
 * the first absolute .jar link, bounded to 200 candidates.
 */
public final class LinkResolver {
    private static final Pattern JAR_HREF = Pattern.compile(
            "(?i)href\\s*=\\s*[\"']([^\"']+\\.jar(?:\\?[^\"']*)?)[\"']");
    private static final int MAX_SCAN_BYTES = 2 * 1024 * 1024;

    private final PluginSettings settings;
    private final CatalogService catalog;

    public LinkResolver(PluginSettings settings, CatalogService catalog) {
        this.settings = settings;
        this.catalog = catalog;
    }

    public record Resolved(String downloadUrl, String fileName, String version, String source) {
    }

    public Resolved resolve(String rawUrl) throws IOException {
        URI uri = UrlGuard.requireSafe(rawUrl, settings.httpPolicy().allowPrivateHosts());
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getPath() == null ? "" : uri.getPath();
        String lowerPath = path.toLowerCase(Locale.ROOT);
        if (lowerPath.endsWith(".jar")) {
            return direct(uri, "Direct");
        }
        List<String> segments = segments(path);
        if (hostMatches(host, "modrinth.com")) {
            String slug = slugAfter(segments, "plugin", "project", "datapack", "mod");
            return marketplace("modrinth", slug, "Modrinth");
        }
        if (hostMatches(host, "modrinth.black")) {
            String slug = slugAfter(segments, "plugin", "project");
            return marketplace("modrinth", slug, "modrinth.black");
        }
        if (hostMatches(host, "hangar.papermc.io")) {
            if (segments.size() >= 2) {
                return marketplace("hangar", segments.get(0) + "/" + segments.get(1), "Hangar");
            }
            throw new IOException("Hangar URL needs an owner and project");
        }
        if (hostMatches(host, "curseforge.com")) {
            String slug = slugAfter(segments, "bukkit-plugins", "mc-mods", "minecraft");
            return marketplace("curseforge", slug, "CurseForge");
        }
        return scanPage(uri, labelFor(host));
    }

    private static String labelFor(String host) {
        if (hostMatches(host, "mc-tr.com")) {
            return "MC-TR";
        }
        return "Direct";
    }

    private Resolved marketplace(String providerId, String slug, String label) throws IOException {
        if (slug == null || slug.isBlank()) {
            throw new IOException("Could not read a project name from the URL");
        }
        CatalogEntry entry = catalog.lookup(providerId, slug);
        List<VersionRef> versions = catalog.versions(providerId, entry);
        VersionRef latest = UpdateService.latest(versions);
        if (latest == null) {
            throw new IOException("No downloadable version at " + label);
        }
        return new Resolved(latest.downloadUrl(), latest.fileName(), latest.version(), label);
    }

    private Resolved scanPage(URI uri, String label) throws IOException {
        Http.Response response = Http.get(uri.toString(), Map.of("Accept", "text/html"), settings.httpPolicy());
        if (!response.successful()) {
            throw new IOException("Page returned HTTP " + response.status());
        }
        String body = response.body();
        if (body.length() > MAX_SCAN_BYTES) {
            body = body.substring(0, MAX_SCAN_BYTES);
        }
        Matcher matcher = JAR_HREF.matcher(body);
        int scanned = 0;
        while (matcher.find() && scanned < 200) {
            scanned++;
            String href = matcher.group(1).replace("&amp;", "&");
            URI candidate;
            try {
                candidate = uri.resolve(href);
            } catch (IllegalArgumentException failure) {
                continue;
            }
            String scheme = candidate.getScheme() == null ? "" : candidate.getScheme().toLowerCase(Locale.ROOT);
            if ((scheme.equals("http") || scheme.equals("https"))
                    && candidate.getPath() != null
                    && candidate.getPath().toLowerCase(Locale.ROOT).endsWith(".jar")) {
                return direct(candidate, label);
            }
        }
        throw new IOException("No .jar link found on the page");
    }

    private static Resolved direct(URI uri, String label) {
        String path = uri.getPath() == null ? "" : uri.getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        name = URLDecoder.decode(name, StandardCharsets.UTF_8);
        if (name.isBlank()) {
            name = "download.jar";
        }
        return new Resolved(uri.toString(), name, "", label);
    }

    private static boolean hostMatches(String host, String domain) {
        return host.equals(domain) || host.endsWith("." + domain);
    }

    private static List<String> segments(String path) {
        return java.util.Arrays.stream(path.split("/"))
                .filter(part -> !part.isBlank())
                .toList();
    }

    private static String slugAfter(List<String> segments, String... markers) {
        for (int index = 0; index < segments.size(); index++) {
            for (String marker : markers) {
                if (segments.get(index).equalsIgnoreCase(marker) && index + 1 < segments.size()) {
                    return segments.get(index + 1);
                }
            }
        }
        return segments.isEmpty() ? "" : segments.get(segments.size() - 1);
    }
}
