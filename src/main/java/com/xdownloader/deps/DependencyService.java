package com.xdownloader.deps;

import com.xdownloader.XDownloader;
import com.xdownloader.catalog.CatalogEntry;
import com.xdownloader.catalog.CatalogService;
import com.xdownloader.config.PluginSettings;
import com.xdownloader.log.OperationLog;
import com.xdownloader.state.InstalledPlugin;
import com.xdownloader.state.StateStore;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.bukkit.plugin.Plugin;

/** Scans installed jars and resolves missing dependencies against the catalogue. */
public final class DependencyService {
    private static final int MAX_JARS = 250;
    private static final int MAX_RESOLVES = 8;

    public record Installed(String name, String version, Path jar, PluginManifest manifest) {
        public String fileName() {
            return jar.getFileName().toString();
        }
    }

    public record Dependency(String name, boolean required, boolean present,
            String candidateProvider, String candidateId, String candidateName) {
    }

    public record Summary(Installed installed, int required, int optional, int missing) {
    }

    public record Report(Installed target, List<Dependency> dependencies, int missing) {
    }

    private final XDownloader plugin;
    private final PluginSettings settings;
    private final StateStore state;
    private final CatalogService catalog;
    private final OperationLog log;
    private volatile List<String> knownNames = List.of();

    public DependencyService(XDownloader plugin, PluginSettings settings, StateStore state,
            CatalogService catalog, OperationLog log) {
        this.plugin = plugin;
        this.settings = settings;
        this.state = state;
        this.catalog = catalog;
        this.log = log;
    }

    public List<Summary> scan() {
        List<Installed> installed = scanJars();
        Set<String> present = presentNames(installed);
        List<Summary> summaries = new ArrayList<>();
        for (Installed item : installed) {
            int required = item.manifest() == null ? 0 : item.manifest().required().size();
            int optional = item.manifest() == null ? 0 : item.manifest().optional().size();
            int missing = 0;
            if (item.manifest() != null) {
                for (String name : item.manifest().required()) {
                    if (!present.contains(normalize(name))) {
                        missing++;
                    }
                }
                for (String name : item.manifest().optional()) {
                    if (!present.contains(normalize(name))) {
                        missing++;
                    }
                }
            }
            summaries.add(new Summary(item, required, optional, missing));
        }
        summaries.sort(Comparator.comparing(summary -> summary.installed().name().toLowerCase(Locale.ROOT)));
        rememberNames(installed);
        return summaries;
    }

    public Report inspect(String query) {
        List<Installed> installed = scanJars();
        rememberNames(installed);
        Set<String> present = presentNames(installed);
        Installed target = find(installed, query);
        if (target == null) {
            return null;
        }
        if (target.manifest() == null) {
            return new Report(target, List.of(), 0);
        }
        List<Dependency> dependencies = new ArrayList<>();
        int resolved = 0;
        for (String name : target.manifest().required()) {
            boolean isPresent = present.contains(normalize(name));
            CatalogEntry candidate = isPresent ? null : candidate(name, resolved++);
            dependencies.add(dependency(name, true, isPresent, candidate));
        }
        for (String name : target.manifest().optional()) {
            boolean isPresent = present.contains(normalize(name));
            CatalogEntry candidate = isPresent ? null : candidate(name, resolved++);
            dependencies.add(dependency(name, false, isPresent, candidate));
        }
        int missing = 0;
        for (Dependency dependency : dependencies) {
            if (!dependency.present()) {
                missing++;
            }
        }
        return new Report(target, List.copyOf(dependencies), missing);
    }

    public List<String> knownNames() {
        return knownNames;
    }

    private void rememberNames(List<Installed> installed) {
        List<String> names = new ArrayList<>();
        for (Installed item : installed) {
            if (!names.contains(item.name())) {
                names.add(item.name());
            }
        }
        knownNames = List.copyOf(names);
    }

    private Dependency dependency(String name, boolean required, boolean present, CatalogEntry candidate) {
        if (candidate == null) {
            return new Dependency(name, required, present, null, null, null);
        }
        return new Dependency(name, required, present, candidate.provider(), candidate.id(),
                candidate.displayName());
    }

    private CatalogEntry candidate(String name, int index) {
        if (index >= MAX_RESOLVES) {
            return null;
        }
        try {
            CatalogService.SearchReport report = catalog.search(name, 6);
            CatalogEntry single = null;
            for (CatalogEntry entry : report.entries()) {
                if (normalize(entry.slug()).equals(normalize(name))
                        || normalize(entry.displayName()).equals(normalize(name))) {
                    return entry;
                }
                single = entry;
            }
            return report.entries().size() == 1 ? single : null;
        } catch (RuntimeException failure) {
            log.warn("Dependency lookup failed for " + name + ": " + failure.getMessage());
            return null;
        }
    }

    private Installed find(List<Installed> installed, String query) {
        String wanted = normalize(query);
        for (Installed item : installed) {
            if (normalize(item.name()).equals(wanted) || normalize(item.fileName()).equals(wanted)
                    || normalize(stripJar(item.fileName())).equals(wanted)) {
                return item;
            }
        }
        for (InstalledPlugin record : state.installed()) {
            if (normalize(record.name()).equals(wanted) || normalize(record.slug()).equals(wanted)
                    || normalize(record.fileName()).equals(wanted)) {
                for (Installed item : installed) {
                    if (item.fileName().equalsIgnoreCase(record.fileName())
                            || normalize(item.name()).equals(normalize(record.name()))) {
                        return item;
                    }
                }
            }
        }
        return null;
    }

    private List<Installed> scanJars() {
        Set<Path> paths = new LinkedHashSet<>();
        Path plugins = plugin.getDataFolder().getParentFile().toPath().toAbsolutePath().normalize();
        addJars(plugins, paths);
        try {
            addJars(settings.targetFolder(state).toAbsolutePath().normalize(), paths);
        } catch (RuntimeException failure) {
            log.warn("Dependency scan could not resolve the target folder: " + failure.getMessage());
        }
        List<Installed> installed = new ArrayList<>();
        for (Path path : paths) {
            PluginManifest manifest = ManifestReader.read(path);
            String fallback = stripJar(path.getFileName().toString());
            String name = manifest == null ? fallback : manifest.name();
            String version = manifest == null ? "-" : manifest.version();
            installed.add(new Installed(name, version == null ? "-" : version, path, manifest));
        }
        return installed;
    }

    private void addJars(Path folder, Set<Path> paths) {
        if (!Files.isDirectory(folder) || paths.size() >= MAX_JARS) {
            return;
        }
        try (Stream<Path> stream = Files.list(folder)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                    .limit(MAX_JARS - paths.size())
                    .forEach(path -> paths.add(path.toAbsolutePath().normalize()));
        } catch (IOException | RuntimeException failure) {
            log.warn("Dependency scan could not list " + folder + ": " + failure.getMessage());
        }
    }

    private Set<String> presentNames(List<Installed> installed) {
        Set<String> present = new LinkedHashSet<>();
        for (Installed item : installed) {
            present.add(normalize(item.name()));
            present.add(normalize(stripJar(item.fileName())));
            if (item.manifest() != null) {
                present.add(normalize(item.manifest().name()));
            }
        }
        for (Plugin loaded : plugin.getServer().getPluginManager().getPlugins()) {
            present.add(normalize(loaded.getName()));
        }
        return present;
    }

    private static String stripJar(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf(".jar");
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }
}
