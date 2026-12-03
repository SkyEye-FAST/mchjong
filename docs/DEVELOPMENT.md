# Development

Use JDK 21 to develop on `main`, and run the commands below from the repository
root with its checked-in Gradle wrapper. On Windows, use `gradlew.bat` in place
of `./gradlew`. Read [AGENTS.md](../AGENTS.md) before making changes.

## Build and run

Build a distributable Fabric JAR with:

```sh
./gradlew :fabric:assemble --warning-mode fail
```

The output is written to `fabric/build/libs`. To test the mod interactively, run
`:fabric:runClient` with the same Gradle wrapper; use `:fabric:runServer` for a
development server. Replace the `fabric` task prefix with `forge` or `neoforge`
to work on another loader. Each loader writes artifacts under its own
`build/libs` directory. The `build` task also runs the project's checks, whereas
`assemble` is the packaging task.

When working on an optional integration, add its dependency to the development
runtime with the corresponding Gradle property. Recipe viewers use
`-PrecipeBrowser=jei`, `-PrecipeBrowser=emi` or `-PrecipeBrowser=rei`. Ponder and
maid integrations use `-PwithPonder=true` and `-PwithMaid=true`; Fabric's Mod Menu
integration uses `-PwithModMenu=true`, and NeoForge's Create integration uses
`-PwithCreate=true`. Check the [integration table](../README.md#optional-integrations)
for loader availability. Patchouli uses `-PwithPatchouli=true`. Dependency versions are set in
[gradle.properties](../gradle.properties), not in these command-line properties.

## Source organization

| Module | Responsibility |
| --- | --- |
| `engine` | Rules, scoring adapters, game and room state, bot decisions and replay records; no Minecraft dependency |
| `common` | Shared Minecraft items, worlds, networking, menus, rendering and localization |
| `hongkong` | Hong Kong mahjong as a variant module outside the core: its engine half in `hongkong/src` and its Minecraft half in `hongkong/common/src` |
| `bundle` | The single library jar the loaders embed and Maven Central publishes for other mods: the engine, the variant modules' engine halves and their relocated private runtime |
| `fabric`, `forge`, `neoforge` | Platform registration and lifecycle adapters |
| `art` | Asset and server-data generators |

Hand-analysis changes start at the engine's analyzer adapters. The algorithms and
scoring definitions for MCR, Taiwanese, Zung Jung and Hong Kong mahjong are
maintained in [mcr-mahjong](https://github.com/SkyEye-FAST/mcr-mahjong),
[taiwan-mahjong](https://github.com/SkyEye-FAST/taiwan-mahjong),
[zung-jung-mahjong](https://github.com/SkyEye-FAST/zung-jung-mahjong) and
[hong-kong-mahjong](https://github.com/SkyEye-FAST/hong-kong-mahjong), respectively.
MChjong integrates those libraries with its own game progression, room settings
and physical tables. Consult the library documentation for scoring behavior
instead of maintaining another copy here.

A variant module depends on the core; `engine` and `common` never reference it. The
module may use only core declarations marked `@VariantApi`, the experimental API that
other mods use as well; see [Variant API](VARIANT_API.md). Marking another
declaration for a module, or changing a marked one, changes that API, so record it
in the changelog. A module's `VariantModule` and `ClientVariantModule` are listed in
`META-INF/services`, and the loaders' entry points call them before anything reads a
variant registry: the first read freezes a registry, and a later registration fails.
Keep a module's engine and Minecraft halves in different packages, because the engine
half ships in the embedded library jar and Forge and NeoForge reject a package split
across two jars. Language strings of a bundled module stay in the shared language
files, which hold one file per locale.

Client actions are requests, not authority to change a game or inventory. The
server must identify the sender and validate the table, permissions and current
decision before applying a request. For inventory requests, validate the complete
operation before moving items. A transformation changes only its intended
components and must preserve the item's other components and stored contents.

Private saves are not network views. Before serializing a live view, remove any
information its recipient is not allowed to see, including future wall identities
and random seeds. Hints and computer opponents use only the player's own hand and
public information, even when room settings reveal other hands to human players.
Completed replay records may include the original concealed information, so they
are retrieved through the separate, participant-authorized replay path.

Client resources under `art/generated/assets` are checked in. Edit generator
inputs, run `:art:generateAssets`, and commit the affected outputs. Server data
under `build/generated/data` is generated during resource processing and is not
checked in. See [Custom content](ASSETS.md) when changing the resource formats
used by pack authors.

## Verification

Select checks for the actual change as required by
[AGENTS.md](../AGENTS.md#validation). For example, compile the Fabric sources
with the first command below, or select an individual engine test with the second:

```sh
./gradlew :fabric:compileJava --warning-mode fail
./gradlew :engine:test --tests '*McrSettlementTest' --warning-mode fail
```

The optional Create integration test checks native basin transactions, output
capacity and sequenced assembly using Create's installed APIs. Run it with Create
enabled; the default test run does not compile or execute this suite:

```sh
./gradlew :neoforge:test -PwithCreate=true --tests '*CreateProcessingTest' --warning-mode fail
```

Changes to inventory menus or equipment handling can also be checked in an
isolated Minecraft world. The existing checks in `fabric/src/smoke` use a real
server player to verify menu permissions, item transfers and equipment removal:

```sh
./gradlew :fabric:runSmokeClient --warning-mode fail
```

A run writes its result under `fabric/build/smoke/evidence` and its game log
under `fabric/build/smoke/run/logs`. Inspect the current result and report which
checks completed. For appearance and interaction changes, use the relevant
loader's `runClient` task and inspect the affected screen directly.

To compare a mahjong table layout without playing to the same state by hand,
run the interface preview. It places an automatic table in an isolated world,
seats the player against computer players and captures the table screen in the
seated and immersive views at several window sizes:

```sh
./gradlew :fabric:runUiPreview --warning-mode fail
```

The screenshots are written to `fabric/build/preview/screens`, named after the
GUI size and view, for example `480x270-immersive.png`. Optional Gradle
properties select what is captured:

| Property | Effect |
| --- | --- |
| `previewVariant` | `riichi` (default), `mcr`, `sichuan`, `taiwan`, `zung_jung` or `hong_kong` |
| `previewScene` | `table` (default) stops on the player's first turn. `midhand` uses autoplay to fill the rivers, then stops autoplay before capture. `results` plays a rigged Riichi mahjong win and captures its settlement. `replay` ends that match and captures its replay in the middle and at the end of the hand. |
| `previewSizes` | Comma-separated windows as `width`x`height`@`GUI scale`; the default covers 480 x 270, 640 x 360, 427 x 240, 480 x 300 and 640 x 270 GUI sizes |
| `previewLanguage` | Client language, `zh_cn` by default |
| `previewPreset` | Rule preset for `table` and `midhand`, as accepted by `/mchjong debug start` |
| `previewPanelText` | Display Panel Text setting, `seats` (default) or `viewer` |
| `previewSettleTicks` | Client ticks to wait before the first capture. In `midhand`, this sets how long autoplay runs. |
| `previewStay` | `true` keeps the client open after the captures |

To check that handbook text fits in each language, run Patchouli in an isolated
client. The check opens the selected spreads, measures the laid-out text at its
normal size and checks that each locale supplies its referenced translation keys.

```sh
./gradlew :fabric:runHandbookCheck -PwithPatchouli=true --warning-mode fail
```

| Property | Effect |
| --- | --- |
| `handbookEntries` | `all` (default), one category ID such as `mcr`, or comma-separated entry IDs such as `mcr_calls,mcr_tiles`. IDs may include the `mchjong:` namespace. |
| `handbookLocales` | Comma-separated locales. The default is `en_us,ja_jp,zh_cn,zh_tw`. |
| `handbookScreenshots` | `true` saves a screenshot of each selected spread. The default is `false`. |

Read `fabric/build/handbook/evidence/report.txt` for the per-locale totals and
the list of issues. `OVERFLOW` rows give the number of lines that exceed the
available text area. `MISSING` rows identify keys absent or blank in the selected
locale. Either result fails the task. Example pages share their text across a spread,
so overflow appears on its right page. Page indices are zero-based. Look for
`screens/<locale>/<namespace>/<entry>/pages-<first-page-index>.png` under the same
evidence directory when screenshots are enabled. Each run replaces the evidence.
The game log is under `fabric/build/handbook/run/logs`.

`./gradlew buildAll --warning-mode fail` builds all current-profile loaders and
runs the aggregate checks. The [snapshot workflow](../.github/workflows/snapshot.yml)
currently invokes it on pushes and pull requests. That CI behavior does not make
a local full build necessary for each edit.

## Ports

Features are developed on `main` and ported to `compat/1.20.1` and
`compat/26.1.2` only when synchronization is requested. Use a clean worktree for
each port and the same committed `main` revision for both updates. Retain each
port's own toolchains, dependencies and platform adaptations.

Each synchronization merge records its source `main` commit as the second parent.
Use that parent of the port's previous synchronization merge to identify the
changes since its last update. The ordinary merge base is unsuitable because
earlier return merges may make it a port commit instead. Record the new source
relationship with Git's `ours` merge strategy, then apply the diff between the
old and new source commits, excluding `.github/compat-*-ref`. The merge records
ancestry; applying the diff performs the actual content update. Resolve platform
differences and validate the affected behavior before signing the merge commit.

After both ports are verified, merge their tips back into main with `ours` to
preserve main's profile. Update `.github/compat-1.20.1-ref` and
`.github/compat-26.1.2-ref` to those exact tips in the return commit. Main must
descend from both tips. The release workflow builds the pinned revisions, not
the ports' unreviewed latest commits.

## Releases

For an explicit release, choose a version from the actual changes or the requested
target. At the release commit, `gradle.properties` must still contain
`mod_version=x.y.z-SNAPSHOT`, while the Git tag must be `x.y.z`. Move the
Unreleased changelog entries into `## [x.y.z] - YYYY-MM-DD`, update the changelog
links, and leave an empty Unreleased section for subsequent development.

The [release workflow](../.github/workflows/release.yml) removes the snapshot
suffix for the published artifacts. It builds the tagged `main` revision and
both pinned ports, uploads the engine of each Minecraft version to Maven Central
as `top.skyeyefast:mchjong-engine:x.y.z+<Minecraft version>`, then publishes to
GitHub Releases, Modrinth and CurseForge. Publishing requires the `MODRINTH_TOKEN`
and `CURSEFORGE_TOKEN` repository secrets, and for Maven Central the
`CENTRAL_PORTAL_USERNAME`, `CENTRAL_PORTAL_PASSWORD`, `MAVEN_CENTRAL_SIGNING_KEY`
and `MAVEN_CENTRAL_SIGNING_PASSWORD` secrets. A rerun skips any engine version
that Central already has or is still publishing.
After publication, advance `main` to the next patch snapshot for development.
