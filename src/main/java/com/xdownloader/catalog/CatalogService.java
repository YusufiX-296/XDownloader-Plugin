package com.xdownloader.catalog;

import com.xdownloader.catalog.providers.CurseForgeProvider;
import com.xdownloader.catalog.providers.HangarProvider;
import com.xdownloader.catalog.providers.McTrProvider;
import com.xdownloader.catalog.providers.ModrinthProvider;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.log.OperationLog;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Aggregates every enabled marketplace and interleaves their results so no single
 * source owns the first page. Failures are reported alongside the results instead
 * of aborting the whole search.
 */
public final class CatalogService {
    private static final long CACHE_TTL_MILLIS = 120_000L;
    private static final int MAX_CACHE_ENTRIES = 64;

    private final Map<String, PluginProvider> providers = new LinkedHashMap<>();
    private final Map<String, CachedSearch> cache = new ConcurrentHashMap<>();
    private final PluginSettings settings;
    private final OperationLog log;

    public CatalogService(PluginSettings settings, OperationLog log) {
        this.settings = settings;
        this.log = log;
        providers.put("modrinth", new ModrinthProvider("modrinth", "Modrinth", settings.modrinthEnabled(),
                settings.modrinthBase(), settings, log));
        providers.put("hangar", new HangarProvider(settings.hangarEnabled(), settings.hangarBase(), settings, log));
        providers.put("curseforge", new CurseForgeProvider(settings.curseForgeEnabled(), settings.curseForgeKey(),
                settings.curseForgeBase(), settings, log));
        providers.put("mctr", new McTrProvider(true));
    }

    public record SearchReport(String query, List<CatalogEntry> entries, List<String> failures) {
        public boolean empty() {
            return entries.isEmpty();
        }
    }

    private record CachedSearch(long createdAt, SearchReport report) {
    }

    public PluginProvider provider(String id) {
        if (id == null) {
            return null;
        }
        return providers.get(id.toLowerCase(Locale.ROOT));
    }

    public Collection<PluginProvider> providers() {
        return providers.values();
    }

    public CatalogEntry lookup(String providerId, String id) throws IOException {
        PluginProvider provider = provider(providerId);
        if (provider == null || !provider.enabled()) {
            throw new IOException("Source unavailable: " + providerId);
        }
        return provider.lookup(id);
    }

    public List<VersionRef> versions(String providerId, CatalogEntry entry) throws IOException {
        PluginProvider provider = provider(providerId);
        if (provider == null || !provider.enabled()) {
            throw new IOException("Source unavailable: " + providerId);
        }
        return provider.versions(entry);
    }

    public SearchReport search(String query, int limit) {
        String normalized = query == null ? "" : query.trim();
        int safeLimit = Math.max(1, Math.min(40, limit));
        String key = normalized.toLowerCase(Locale.ROOT) + "|" + safeLimit;
        CachedSearch cached = cache.get(key);
        if (cached != null && System.currentTimeMillis() - cached.createdAt() < CACHE_TTL_MILLIS) {
            return cached.report();
        }
        SearchReport report = runSearch(normalized, safeLimit);
        if (cache.size() >= MAX_CACHE_ENTRIES) {
            cache.clear();
        }
        cache.put(key, new CachedSearch(System.currentTimeMillis(), report));
        return report;
    }

    public SearchReport searchFresh(String query, int limit) {
        cache.clear();
        return search(query, limit);
    }

    private SearchReport runSearch(String query, int limit) {
        List<List<CatalogEntry>> buckets = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        for (PluginProvider provider : providers.values()) {
            if (!provider.enabled() || !provider.searchable()) {
                continue;
            }
            try {
                List<CatalogEntry> results = provider.search(query, limit);
                if (!results.isEmpty()) {
                    buckets.add(results);
                }
            } catch (IOException | RuntimeException failure) {
                String reason = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
                failures.add(provider.displayName() + ": " + reason);
                log.warn("Search failed on " + provider.displayName() + ": " + reason);
            }
        }
        List<CatalogEntry> merged = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int index = 0;
        boolean added = true;
        while (added && merged.size() < limit) {
            added = false;
            for (List<CatalogEntry> bucket : buckets) {
                if (index < bucket.size() && merged.size() < limit) {
                    CatalogEntry candidate = bucket.get(index);
                    String identity = candidate.slug() == null || candidate.slug().isBlank()
                            ? candidate.displayName().toLowerCase(Locale.ROOT)
                            : candidate.slug().toLowerCase(Locale.ROOT);
                    if (seen.add(identity)) {
                        merged.add(candidate);
                    }
                    added = true;
                }
            }
            index++;
        }
        return new SearchReport(query, List.copyOf(merged), List.copyOf(failures));
    }
}
