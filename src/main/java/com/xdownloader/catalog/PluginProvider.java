package com.xdownloader.catalog;

import java.io.IOException;
import java.util.List;

public interface PluginProvider {
    String id();

    String displayName();

    boolean enabled();

    /** False for sources that can only be reached through an explicit link. */
    default boolean searchable() {
        return true;
    }

    List<CatalogEntry> search(String query, int limit) throws IOException;

    CatalogEntry lookup(String slugOrId) throws IOException;

    List<VersionRef> versions(CatalogEntry entry) throws IOException;
}
