# XDownloader

Chat-first plugin catalogue and installer for Paper, Spigot and Bukkit servers.
Search Modrinth and Hangar, install a jar, watch a live progress bar, check for
updates, verify files and share logs without leaving Minecraft.

XDownloader has its own identity, layout and command surface. It is not a fork or
a reskin of another portal plugin.

## Requirements

- Java 17 or newer.
- Paper, Spigot or Bukkit 1.16+ (api-version 1.16).
- Outbound HTTPS access to the marketplace APIs and to mclo.gs for `/xd log`.
- CurseForge is optional and needs a personal API key.

Tested with Paper 1.20.1 build 196 on Java 25; compiled against Paper API 1.20.1 and uses
only Bukkit APIs plus the Bungee chat components bundled with Paper/Spigot.

## Install

1. Put `XDownloader-1.0.0.jar` into the server `plugins` directory.
2. Start the server.
3. Join as an operator. The first-install notice is shown once:

   `XDownloader İndirildi! XDownloaderi Kurmak için /xd setup komudunu kullanın. | XDownloader has been downloaded! Use the /xd setup command to install XDownloader.`

   The notice is not repeated after setup is completed.
4. Run `/xd setup` and follow the buttons.

The wizard asks for:

1. Interface language: English, Russian, Spanish, German, French, Portuguese or Turkish.
2. Access mode: Default (all OPs) or Player Selection (explicit names).
3. Download folder. The default is the server `plugins` directory; any folder inside
   the server root is accepted.

Completion is localized. Turkish shows `XDownloader Kurulumu başarıyla tamamlandı!`.

## Commands

| Command | What it does |
| --- | --- |
| `/xd` | Help, or the setup wizard while setup is incomplete. |
| `/xd setup` | Language, access and folder wizard. |
| `/xd resetup` | Reopen the wizard without deleting installed files. |
| `/xd download [query]` | Search the catalogue; an exact name or single result downloads immediately. `/xd indir` is the same node. |
| `/xd install <source> <id>` | Install a catalogue entry directly. |
| `/xd detail <source> <id>` | Full detail card with icon link and description. |
| `/xd update [name|all]` | Check one registered plugin, or all of them. |
| `/xd updatelist [refresh]` | Dedicated update screen with UPDATE buttons. |
| `/xd deps [plugin]` | Show installed, present and missing dependencies for one plugin or all of them. |
| `/xd allow add|remove|list [player]` | Manage the Player Selection allow-list. Admin only. |
| `/xd undo` | Roll back the latest reversible download, replacement, staged update, allow-list change or config change. Admin only. |
| `/xd configure curseforge_api <key>` | Store a CurseForge API key, reload it and keep the key out of chat output. Admin only. |
| `/xd history [page]` | Show recorded downloads, sources, targets, statuses and timestamps. |
| `/xd repair` | Verify registered jars and re-download broken ones. |
| `/xd log` | Upload the plugin log bundle to mclo.gs and print the URL. |
| `/xd link <url>` | Resolve Modrinth, modrinth.black, Hangar, CurseForge, MC-TR or a direct jar URL. |
| `/xd reload` | Reload `config.yml` and rebuild the services. |
| `/xd help` | Command list. |

Root aliases: `/xdownloader`, `/xdl`.

Sources for `/xd install` and `/xd detail`: `modrinth`, `hangar`, `curseforge`.
CurseForge only appears when an API key is configured.

## Permissions

| Node | Default | Meaning |
| --- | --- | --- |
| `xdownloader.use` | op | Use catalogue, download, update, repair, log and link commands. |
| `xdownloader.admin` | op | Setup, resetup, reload, `/xd allow`, `/xd undo` and `/xd configure`, plus every normal command. |
| `xdownloader.*` | op | Both of the above. |

Every child command is gated. An unauthorized sender gets the localized denial
(Turkish default: `Bunu Yapmaya yetkin yok.`). In Player Selection mode only the
listed names are authorized; admins and the console keep access.

## Catalogue and downloads

- `/xd download <name>`: one exact slug/display-name match, or a single search hit,
  goes straight to version resolution and the real asynchronous jar download.
  Ambiguous searches render the catalogue; every row has a working Download button.
- Modrinth search uses plugins only and requests Paper, Spigot and Bukkit versions.
- Hangar uses its v1 API and only accepts the `PAPER` download channel.
- CurseForge uses game id 432, class id 5 and `x-api-key`; without a key the
  provider disables itself and the other sources keep working.
- MC-TR and other forum pages are scanned for the first bounded absolute `.jar`
  link; marketplaces are resolved through their APIs instead of page scraping.
- The default target is the server `plugins` directory. Relative paths resolve
  against the server root, never against the plugin data folder.
- Downloads stream to a sibling `.part` file, enforce the response size limit and
  move atomically when complete. Writes and reads are off the server thread.
- Every jar is opened as a ZIP and checked for `plugin.yml` or `paper-plugin.yml`
  before it is accepted. A wrong file is discarded, never installed.
- The SSRF guard allows only HTTP(S), blocks loopback, link-local, site-local,
  multicast, ULA and `.local` hosts, and re-checks every redirect hop. Private
  hosts stay blocked unless `http.allow-private-hosts` is explicitly enabled.

## Dependencies

`/xd deps` reads `plugin.yml` and `paper-plugin.yml` from installed jars. It
shows `depend` entries as required, `softdepend` entries as optional, and Paper
`dependencies.server` or `dependencies.bootstrap` rows by their `required` flag.
Each dependency is marked present or missing; a missing row gets a SEARCH button,
and an exact catalogue match gets an INSTALL button that runs the normal download
flow. `/xd deps <plugin>` opens one plugin as a detail card.

## Allow-list

`/xd allow add <player>`, `/xd allow remove <player>` and `/xd allow list` manage
the Player Selection allow-list. All three are admin only. Names are validated as
Minecraft names, written to `state.yml` immediately, and every result is localized.
An unauthorized sender receives the normal localized denial, Turkish default
`Bunu Yapmaya yetkin yok.`

## Undo

`/xd undo` is a single-step rollback for administrators. Each reversible action pushes
one entry onto `<dataFolder>/undo.yml` and, where a jar is replaced, a byte copy under
`<dataFolder>/undo/`. The stack keeps the latest 20 actions and caps backups at 512 MiB.

- A plain download is removed again; the registry row is removed with it.
- A replacement restores the previous jar and registry row. A jar the server holds open
  is queued through `staging` and applied at the next restart, exactly like an update.
- A staged update removes the staged jar, cancels its cleanup queue entries and restores
  the previous registry row. Once the staged bytes have been applied, the entry reports
  that the action can no longer be undone.
- An allow-list addition is removed, an addition rollback is refused if the player was
  re-added manually, and the inverse applies to removals.
- A config change is reverted only while the current value still matches the fingerprinted
  value written by `/xd configure`; otherwise it reports a stale action.

Every attempt is written to `history.yml` as `undo`. Old backups are released as the
stack ages out. The stack survives restarts; backups live beside it in the data folder.

## CurseForge API key

`/xd configure curseforge_api <key>` replaces the `providers.curseforge.api-key` value
in `config.yml` without rewriting the file's comments, reloads the provider services,
and records the previous value for `/xd undo`. The confirmation shows only a mask
(`****` plus the last four characters). Player command input for this subcommand is
intercepted before dispatch so the pasted key is not written to the server command log;
the key is never printed by the plugin's own chat or log paths. The same command works
from the console.

## Download history

Every successful or failed download, direct link, update, update check, update
list check, repair, configuration change and undo is appended to `history.yml`. Each row stores the plugin or
file name, version, source URL, target folder, status and timestamp. The newest
rows are shown first, `/xd history <page>` pages through them, and the store keeps
the latest 500 entries. Source URLs are stripped of query strings and fragments
before storage. `ui.history-page-size` controls the page size.

## Update and restart semantics

An update stages the new jar under `<dataFolder>/staging` and records a pending
operation. It is applied on the next shutdown, after the server has released the
old jar, so the running server is never rewritten underneath itself.

At the following startup the staged jar is moved into the target folder. Replaced
jars and renamed data directories go through `pending-cleanup.yml`, which retries
on the next startup after the old plugin is no longer running and keeps entries
that a Windows lock still blocks. An active plugin data directory is retained for
a later restart; the new plugin data directory is never deleted. If the host
force-kills the JVM before the shutdown hook runs, the reconciler applies the same
swap on the next startup; the cleanup queue runs immediately after it and logs
every removed path and every retained retry for `/xd log`.

Update checks run asynchronously on the configured interval and after a join when
`updates.notify-on-join` is true. The chat notice is sent only once per new
version: `Bir Plugin Güncellendi! Bakmak için /xd updatelist` (localized).

## Repair

`/xd repair` checks each registered plugin for:

- the target file exists;
- the file is non-empty;
- the ZIP/JAR header is valid;
- a Bukkit plugin descriptor is present;
- the recorded SHA-256 matches when one was recorded;
- the recorded size matches when one was recorded.

Broken files are re-downloaded from the original provider. A same-name repair is
written in place; when Windows holds the loaded jar against a rename, the engine
keeps a `.rollback` copy, streams the verified bytes into the target and verifies
the result before releasing the copy. A renamed repair writes the new jar and
queues the old one for cleanup. `/xd undo` restores the pre-repair bytes from the
undo backup.

## Configuration

`config.yml` holds technical settings; `state.yml` holds setup answers, the player
allow-list and the installed registry. Do not hand-edit `state.yml` while the
server is running.

Key options:

- `http.connect-timeout-seconds`, `http.read-timeout-seconds`, `http.max-download-mb`.
- `http.allow-private-hosts` (keep false on public servers).
- `ui.page-size`, `ui.history-page-size`, `ui.progress-bar-segments`,
  `ui.progress-update-millis`.
- `updates.enabled`, `updates.check-interval-minutes`, `updates.notify-on-join`.
- `download.target-folder` (server-relative; default `plugins`).
- `providers.modrinth`, `providers.hangar`, `providers.curseforge`.

`/xd reload` re-reads `config.yml`; provider and HTTP changes take effect for the
next operation. Language and access changes are made through the wizard.

## Log upload

`/xd log` builds a bundle containing the plugin version, setup state, the bounded
operation log and the last 400 kB of `logs/latest.log`, then POSTs it to
`https://api.mclo.gs/1/log`. The returned URL is clickable in chat. The bundle is
truncated to 3 MB of UTF-8 before upload. Anyone with the URL can read it; remove
secrets from the log before uploading if the server log contains them.

## Build

~~~bash
gradle build --console=plain
# or, with the wrapper:
./gradlew build --console=plain
~~~

Output: `build/libs/XDownloader-1.0.0.jar`.

Requirements: JDK 17+ and network access to `repo.papermc.io`. The build is
reproducible, compiles with `-Xlint:all -Xlint:-processing`, expands the version
into `plugin.yml`, and produces no warnings.

## Layout

~~~text
src/main/java/com/xdownloader/
  XDownloader.java          plugin wiring and lifecycle
  catalog/                  providers, search interleaving, ratings
  cleanup/                  persistent pending-cleanup queue for old jars and folders
  command/                  one class per /xd child plus the router
  config/                   languages, messages, access control, settings
  deps/                     plugin manifest reader and dependency resolver
  download/                 async engine, install/update service, startup reconciler
  history/                  bounded download history and pagination
  http/                     HTTP client, SSRF guard, dependency-free JSON
  link/                     marketplace and forum URL resolver
  listener/                 first-install notice and join update notice
  log/                      bounded operation log and mclo.gs client
  repair/                   integrity verification and repair
  state/                    state.yml and installed-plugin registry
  ui/                       frames, buttons, progress meter, screens
  update/                   update checks and notification cache
  util/                     Folia scheduler bridge, digests, names, semver, jar inspector
src/main/resources/
  plugin.yml  config.yml  lang/{en,tr,ru,es,de,fr,pt}.yml
~~~

## Notes

- No runtime dependencies beyond the server API.
- No obfuscation, reflection into other plugins, hidden network calls or
  anti-analysis behaviour.
- Marketplace terms are respected: APIs are used where offered, downloads are
  the official files, and no paywalled or author-opted-out file is bypassed.
- Folia is detected by class name and scheduled through its region scheduler;
  Paper/Spigot use the normal Bukkit scheduler.

## License

MIT. See `LICENSE`.
