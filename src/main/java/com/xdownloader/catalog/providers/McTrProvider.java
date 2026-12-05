package com.xdownloader.catalog.providers;

import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.PluginProvider;
import com.xdownloader.catalog.VersionRef;
import java.io.IOException;
import java.util.List;

/**
 * MC-TR publishes releases on forum threads and has no public catalogue API.
 *
 * <p>It therefore has no search surface and is resolved only when a member pastes
 * an MC-TR link into {@code /xd link}, where the page is read for its .jar target.
 */
public final class McTrProvider implements PluginProvider {
    private final boolean enabled;

    public McTrProvider(boolean enabled) {
        this.enabled = enabled;
    }

    @Override
    public String id() {
        return "mctr";
    }

    @Override
    public String displayName() {
        return "MC-TR";
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public boolean searchable() {
        return false;
    }

    @Override
    public List<CatalogEntry> search(String query, int limit) throws IOException {
        throw new IOException("MC-TR has no public search API; use /xd link with a thread URL");
    }

    @Override
    public CatalogEntry lookup(String slugOrId) throws IOException {
        throw new IOException("MC-TR is link-only; use /xd link with a thread URL");
    }

    @Override
    public List<VersionRef> versions(CatalogEntry entry) throws IOException {
        throw new IOException("MC-TR is link-only; use /xd link with a thread URL");
    }
}
