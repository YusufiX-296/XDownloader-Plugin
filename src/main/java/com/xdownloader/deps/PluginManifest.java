package com.xdownloader.deps;

import java.util.List;

/** The dependency fields of plugin.yml or paper-plugin.yml. */
public record PluginManifest(
        String name,
        String version,
        List<String> required,
        List<String> optional) {

    public PluginManifest {
        required = List.copyOf(required);
        optional = List.copyOf(optional);
    }
}
