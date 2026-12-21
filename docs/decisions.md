# Decisions

Non-obvious choices and what forced them. Newest at the bottom of each phase.

## Phase 0 — Scaffold

**The repo keeps the IntelliJ plugin template's root, but the IDE plugin moved to
`studio-plugin/`.** The template puts the plugin at the root; the plan wants eight modules.
The root is now an aggregator that owns only `group`, `version` and the architecture guard.

**`checkCorePurity` is a real task, not a convention.** The layering rule ("core modules never
import `org.gradle.*`, `com.intellij.*`, `java.awt.*`, …") is the thing that keeps the pet code
portable, so it is enforced by `gradlew check` rather than by review.

**The Kotlin stdlib is declared explicitly in every module.** The Kotlin Gradle plugin did not
add it implicitly in this setup (`compileClasspath` came back empty), so each module names it.
`gradle-plugin` takes it as `compileOnly`: at runtime the stdlib comes from the Gradle
distribution, and shipping a second copy inside an init-script jar would be a classpath hazard
for every build on the machine.

**CI runs `check` on Ubuntu and Windows (added 2026-12-21).** `.github/workflows/ci.yml`, JDK 17,
`gradle/actions/setup-gradle` for caching (the IntelliJ Platform download is large). `check`
includes the TestKit functional tests; the Android ones skip themselves when the runner has no
SDK with `platforms/android-35`, so a missing SDK never fails CI. `verifyPlugin` is not part of
`check` (it downloads three IDEs) and stays a manual step. `gradlew` is committed executable
(`git update-index --chmod=+x`), since a commit from Windows would otherwise leave it 644.

## Phase 1 — Core model and store

**A hand-rolled JSON codec.** The plugin jar is injected into every build on the machine, so a
JSON library on that classpath could clash with the user's own. Our schemas are small and nearly
flat, so `core-store/Json.kt` is the cheaper trade. Decoders never throw on a missing or
wrongly-typed field; they fall back. That is what lets an old plugin read a new file.

**One lock for the whole home directory.** `BuddyLock` takes an exclusive `FileChannel` lock on
`~/.buildbuddy/.buddy.lock` and the JVM monitor underneath it (two builds in one daemon would
otherwise hit `OverlappingFileLockException`). The log append and the `state.json`
read-modify-write both run inside it, so two builds finishing at the same instant cannot
interleave. If the lock cannot be taken at all, the work still runs: losing a record is better
than failing a build.

**`projectKey` is a truncated SHA-256 of the normalised path.** Per-project stats without ever
storing where anyone's code lives.

**Failures record the exception class name only.** Messages routinely carry absolute paths and
sometimes secrets, and these records sit on disk for years.

## Phase 2 — Gradle collector

**The init script applies the plugin by CLASS, not by id.** This is the item the plan flagged to
confirm early, and the answer is that id resolution does not work: an init script's `classpath`
is not part of a settings script's plugin-resolution scope, so
`settings.pluginManager.apply("dev.buildbuddy.settings")` fails with `UnknownPluginException` on
Gradle 9.9.2. `apply(BuildBuddySettingsPlugin)` against the class on the initscript classloader
works. `InitScriptTemplate` in core-store is the single source of truth for that script, shared
by the IDE installer and the functional tests.

**Registration waits for `settingsEvaluated`.** The init script applies us from
`beforeSettings`, before the settings script has run, so `settings.rootProject.name` is still the
directory name at that point. Everything that needs the real project name registers in
`settingsEvaluated`.

**Nothing reads a file during configuration.** Forcing the build service to exist at
configuration time made `state.json` a configuration cache input, and since every build rewrites
it, every build then invalidated the cache. The collector is now created the way Gradle wants —
when the first task finishes — and the `live.json` entry appears a few milliseconds into the
build instead of at time zero. The feature it feeds has a threshold of tens of seconds, so that
costs nothing.

**Build start time is recovered, not guessed.** The build service is created at execution time,
which would miss the configuration phase. The settings plugin stamps `configuredAt` into the
service parameters; the service uses it when it is plausibly recent and falls back to its own
creation time otherwise. On a configuration cache hit the stamp is stale — and there was no
configuration phase to miss, so the fallback is the right answer anyway.

**AGP version detection is best-effort.** It is read reflectively from the project's own
buildscript classloader in `beforeProject`. On a configuration cache hit that callback does not
run and the field is recorded as absent. It is a display-only field, so the gap is acceptable.

**Console glyphs degrade to ASCII.** A Windows console on a legacy code page renders `◆` as `?`.
`ConsoleGlyphs.forCharset` checks whether the default charset can encode the pretty set and
falls back when it cannot.

## Phase 3-4 — Engines and Wrapped

**`core-render` depends on `core-engine`.** The plan's table lists only `core-model`, but the
console renderer prints what the engines decided (`PetOutcome`, `Unlock`). Dependencies still
point inward only, so the rule behind the table holds.

**`BuildProcessor` runs inside the locked state update.** The pet rules, the history fold and the
achievement evaluation all happen inside `StateStore.update`, so what the console prints is
exactly what was saved, even when two builds finish together.

**History is a rolling summary, not the log.** Achievement rules read `HistorySummary` (totals,
clean runs, weekend builds, seven days of per-day project sets, per-project medians), so the
after-build work stays constant-time no matter how large the log grows.

## Phase 6 — The pet port

**A new `render-java2d` module holds the AWT adapter.** The plan's table has the pet drawing in
`core-pet` and the hosts drawing it directly, but the Java2D adapter is needed twice: by the IDE
overlay and by the pet lab. `core-pet` may not import `java.awt.*`, and the pet lab is not part of
the IDE plugin, so the adapter lives in its own module that both depend on. The rule behind the
table — pet code draws only through `PetCanvas`, a new host is a new adapter — is unchanged.

**`PetWorld` replaced the per-pet world objects.** The quadruped simulation and the dragon both
need the same canvas size, floor line, unit radius and scale, and the prototype keeps them in page
globals. One small mutable object passed to both is the honest translation; the host sets its size
each frame.

**Golden tests record draw calls, not pixels.** `core-pet` cannot open a raster, and pixel
comparison would make the tests depend on the JDK's rasteriser. `RecordingCanvas` logs every
operation with its paint and transform, and each figure reduces to one line: operation counts, the
device-space bounding box and a SHA-256 digest of the call sequence. A changed constant, a dropped
shape or a drifting transform all move that line. Rewrite the file with
`gradlew :core-pet:test -Dbuildbuddy.updateGolden=true` and read the diff before committing it.

**Java2D fakes Canvas2D's shadow with concentric outlines.** `shadowBlur` has no Java2D equivalent
short of an offscreen blur, which an overlay repainting at 60 Hz cannot afford. The adapter strokes
six progressively wider, fainter round outlines under the shape. Canvas2D measures the blur in
device pixels and does not transform the shadow, so the adapter divides the blur by the current
scale first; without that the dragon's glow grows with the dragon and swallows it.

**The sick panda is drawn through the prototype's own filter, as colour matrices.** The prototype
washes the panda out with Canvas2D's `filter = saturate(0.6) sepia(0.35) hue-rotate(40deg)`. The
first port mixed `PandaPalette` 40% toward olive `#9AB56E` instead, which missed the ~20 colours
the panda draws outside its palette (eyes, blush, bamboo, shading) and looked far greener than the
spec. Those three CSS functions are per-pixel colour matrices, so `FilteredCanvas` maps every
fill, stroke, gradient stop and shadow colour through the Filter Effects spec's matrices instead:
the same picture with no per-pixel pass, and a cached lookup per colour, only while sick. The
stages are applied one by one with a clamp between them, because browsers clamp between filter
functions; one pre-multiplied matrix overshoots on the white fur. The effect is subtle by design
(black and white have little colour to shift); the slow walk and the bubble carry the sickness.
The user delegated the choice on 2026-12-08 ("what looks good and doesn't affect performance").
`quad.panda.sick` is now a golden figure; it was not guarded before.

**`pandaSit` and `pandaBack` were not ported.** They exist in the prototype's quadruped section but
are unreachable: `drawQuad` always routes PANDA to `drawPanda`, which has its own poses.

**Reference images are rendered, not captured.** `gradlew :render-java2d:renderReferences` writes
one PNG per figure plus an index page into `render-java2d/build/pet-reference`, for opening beside
`docs/prototype/pets.html`. They are build output, not committed: the golden records are what the
tests guard.

## Phase 5 — IDE install and settings

**The state watcher compares file content, not timestamps.** `state.json`, `live.json` and
`config.json` are a few kilobytes together, so `SnapshotReader` simply reads all three and
publishes only when the text differs from the last read. A timestamp can hide a rewrite that
lands in the same tick (two-second resolution on FAT, coarse on network drives), and a missed
update would leave the pet ignoring a build.

**Two triggers, one debounced read.** IDE builds announce themselves through
`ExternalSystemTaskNotificationListener`; terminal builds are only visible as file changes, so a
`java.nio` `WatchService` watches `~/.buildbuddy` too. Both just request a read; a 250 ms
`Debouncer` collapses the burst of writes at the end of a build into one. On build end the
watcher looks again 1.5 s later, because Gradle's flow action can write `state.json` after the
IDE has heard the build finish. A plain `WatchService` rather than the VFS: the home folder is
outside every project, and adding it as a VFS watch root would make the IDE index-refresh it.

**`SnapshotReader` and `Debouncer` hold no IntelliJ types.** They are the parts with logic in
them, so they are tested with plain JUnit against a temp home; the service around them is wiring.

**The settings page never reads a file on the EDT more than once.** The dialog polls
`isModified()` several times a second on the EDT, so it compares against the config captured in
`reset()` (taken from the watcher's latest snapshot when there is one). Writing `config.json`,
installing or removing the init script and the install-status line all run on a pooled thread.

**JUnit 4 is a test runtime dependency of studio-plugin.** The IntelliJ test framework's JUnit 5
launcher still loads `junit.framework.TestCase`, and test discovery fails without it.

**Release notes come from the root `CHANGELOG.md`.** The changelog plugin looks in the module
directory by default and found nothing, which broke `patchPluginXml`.

## Phase 7 — Pet overlay and achievements in the IDE

**The page runtime is ported into core-pet as `PetDirector`.** The prototype keeps the speech
bubble queue, the pointer (click, drag, throw), the reaction to a finished build (`reactTo`) and
the slow-build nap in page code around the sim. Those decide what the pet does, so by the "hosts
contain no feature logic" rule they belong in core-pet, not in the IDE overlay; the desktop
companion will reuse them unchanged. The bubble is drawn through `PetCanvas` from the prototype's
CSS (white, 10 px corners, bold 12.5 px, 2.1 s per line, at most two waiting).

**A host learns about builds by diffing `state.json`.** The Gradle plugin saves only the result of
`PetEngine`, not the reaction, so `BuildEvents.between(old, new)` in core-engine works backwards
from the two states: the build count says a build landed, the fail streak says how it went, the
xp says whether it was faster (only when exactly one build landed — two builds could make 25 xp
either way), the stage says whether it grew, and new ids in `unlocked` are the badges. The data
class `BuildEvent` sits in core-model so core-pet can consume it without depending on core-engine.

**Homebody: the dragon earns it too.** The prototype only unlocks it when a quadruped walks
through its door; the dragon coils up instead and could never earn the badge. It now unlocks the
first time the dragon falls asleep in its pagoda. Homebody is written to `ui-state.json`, which
the state watcher now also reads, so the notifier treats it like any other unlock.

**Reduced motion follows the plan, not the prototype.** The prototype's `prefers-reduced-motion`
only stops wandering; the plan says reduced motion "keeps the pet at home, where it still reacts
to builds". The director sends the pet home quietly and answers builds from there with a bubble
and particles, without waking it.

**The Legend aura was missing from the port.** `PetScene.draw` now paints the prototype's golden
radial glow behind a Legend quadruped, with a test.

**The overlay is a `JLayeredPane.PALETTE_LAYER` child of the frame, sized to the tool window's
content.** A component inside the tool window would be laid out by it; the glass pane would
swallow events. `contains()` delegates to `PetDirector.hit`, so Swing hands every event outside
the pet, its home and the bubble to the component underneath. Eyes follow the mouse anywhere over
the frame through an `AWTEventListener` registered only while the layer animates.

**One overlay animates at a time.** Each project frame has its own `PetOverlay`, but its timer
runs only while that frame is active and a Terminal or Build window is showing. An inactive
frame keeps its last still. The simulation steps at a fixed 1/60 s with catch-up capped at
0.25 s, so a breakpoint or a sleeping laptop does not fast-forward the pet.

**Achievement balloons remember a timestamp, not a set.** `BuddyPluginSettings` stores the unlock
time of the newest balloon shown; `UnlockFeed.since` returns everything newer from both files.
A first run that finds a backlog from terminal builds shows the newest three and one summary
balloon. With achievements turned off the mark still advances, so turning them back on does not
replay old badges.

**Not yet measured: the 2% CPU budget.** The layer only repaints its own bounds and stops when
hidden or unfocused, but the cost of drawing a full pet at 60 Hz in Java2D has not been profiled
in a real IDE; that is the plan's "Manual + JFR" check.

## Phase 8 — The BuildBuddy tool window

**The IDE renders Wrapped itself and writes nothing to `~/.buildbuddy/wrapped`.** `WrappedCards`
calls the same `WrappedAggregator` and `WrappedHtmlRenderer` as the Gradle task, so the two cannot
disagree, but the `wrapped/` folder belongs to the task (single-writer rule). The preview is
loaded straight into the browser; "Open in Browser" writes a temp file.

**The preview zooms the card; the saved image does not.** The card is a fixed 1080 × 1350 page.
`CardHtml.fitToPanel` injects a few lines of script into a copy that zoom it to the panel and keep
it fitted on resize. "Save as Image" loads the untouched card into a hidden off-screen JCEF browser
and asks Chromium for a PNG through DevTools' `Page.captureScreenshot`, so the image is pixel for
pixel what the card looks like. On a HiDPI screen it comes out at the screen's scale.

**JCEF is an optional dependency.** In 2026.2 JCEF is its own bundled plugin,
`com.intellij.modules.jcef`. BuildBuddy declares it `optional`, and every JCEF type lives in one
class, `JcefCardView`, loaded by name through the `CardView` interface only when JCEF is present
and supported. Without it the Wrapped tab still works through "Open in Browser" (the plan's
fallback), and "Save as Image" is disabled with a tooltip.

**The period picker defaults to last month.** The phase's goal is saving last month's card; the
picker offers the last twelve months and the current and previous years (`WrappedPeriods`).

**Gallery rules are core logic.** `AchievementGallery` in core-engine decides what each tile shows:
unlocked badges in full with their date, locked ones greyed, locked hidden ones as "???". The
achievement balloons link to it with "All achievements".

**Not verifiable without a real IDE:** the off-screen capture and the JCEF preview compile against
the 2026.2 API and the no-JCEF path is tested headless, but the image export itself has only run
in the compiler's head. It needs one manual "Save as Image" in `runIde`.

## IDE compatibility — since-build 231

**The IDE plugin supports 231 (2023.1, Android Studio Hedgehog) and newer, and is compiled against
2023.1.** Compiling against the oldest supported platform means nothing newer can slip in unnoticed;
`verifyPlugin` checks the zip against IntelliJ IDEA 2023.1.7, Android Studio Hedgehog 2023.1.1 and
IntelliJ IDEA 2026.2.5.1, and all three report Compatible (2026-12-08). 231 is the floor: older
IDEs bundle Kotlin 1.7, which no current Kotlin compiler can target.

**Every module is held to the Kotlin 1.8 API, so the compiler is Kotlin 2.2.** Our code runs on
someone else's stdlib (Gradle 8.1 ships 1.8.10, IntelliJ 2023.1 ships 1.8.20). Kotlin 2.4 no
longer accepts `apiVersion = 1.8`, so the project builds with 2.2.21. Consequences: enum
`entries` is replaced by `values()`, and gradle-plugin passes `-Xskip-metadata-version-check`
only to read the Gradle 9.9 API jars (Kotlin 2.4 metadata); the code it emits still targets 1.8.

**What 2023.1 cannot do, and how BuildBuddy copes:**
- No `onStart(projectPath, id)` on `ExternalSystemTaskNotificationListener`, so the IDE build
  listener is gone. Nothing is lost: every build ends with the Gradle plugin rewriting
  `state.json`, which the file watcher already sees.
- JCEF is part of the core platform in 2023.1 and a separate plugin in 2026.2. The optional
  `com.intellij.modules.jcef` dependency is unresolved on 231 (a verifier warning, harmless:
  the classes are on the core classpath and `JcefCardView` is loaded by name either way).
- JCEF's DevTools client is reached by reflection; where it is missing, "Save as Image" is
  disabled with a tooltip and "Open in Browser" still works.
- The settings search index (`buildSearchableOptions`) needs 2023.3+ and is turned off; the
  settings page is still found by its name.
- The verifier lists a few deprecated APIs (`StatusBarWidget.getPresentation`,
  `FileSaverDescriptor(String, String, String[])`, `DynamicPluginListener.checkUnloadPlugin`).
  Their replacements do not exist in 2023.1, so they stay until the floor moves.

## Install fixes found on a real machine (2026-12-08)

**The plugin jar's `jar` task depends on the core jars explicitly and checks its own contents.**
`from({ embed.filter { it.isFile } ... })` hid the dependency on the core modules' jars from
Gradle, and the `isFile` filter silently dropped any that were not built yet. A rebuild of
core-store produced a plugin jar without engine and render classes; installed, every build
failed to record with `NoClassDefFoundError`, and because BuildBuddy swallows its own errors
nobody noticed. Now the task `dependsOn(embed)`, has no filter, and fails if any of the five
`dev/buildbuddy/*` packages is absent from the jar.

**Installs take `BuddyLock`.** Each project's start-up activity installs, and two IDEs may start
together; they raced on the jar move, and Windows refused to replace a jar the winner (or the
virus scanner) still had open. Installs now run one at a time under the cross-process lock and
re-check the state once inside it, and a jar already in place that is byte for byte ours counts
as installed.

## Phase 9 — What's New

**With no notes, an empty class is still generated.** The plan says "nothing is generated", but
the app's own code calls `BuildBuddyWhatsNew.showIfNew(this)`, so a missing class would break
the app's compile, which is exactly the failure BuildBuddy promises never to cause. The class is
written with `ITEMS = {}`, its dialog never shows, and the build output says why.

**The recording kill switches do not turn What's New off.** `buildbuddy.enabled=false` and
`BUILDBUDDY_DISABLED` are about BuildBuddy keeping records; the generated class is part of the
app. Only `buildbuddy.whatsNew` decides. (The init script still skips everything on CI and with
`BUILDBUDDY_DISABLED`; see the open question below.)

**AGP is reached by reflection, by public API name.** The init script's classloader cannot see
the classes AGP was loaded with, so `androidComponents.onVariants`,
`variant.sources.java.addGeneratedSourceDirectory`, `namespace` and `outputs` are called by
name on AGP's public interfaces. The task itself names no AGP type, so the configuration cache
can store it. The compile-only `gradle-api` dependency is kept as documentation of the surface.

**Git through a ValueSource, not `providers.exec`.** No git, no repository or no tags must give
fewer notes, not a failed build; a ValueSource with `ExecOperations` catches all of that. It is
wired lazily into the task, so it runs at execution time and only when the flag is on.

**Notes:** curated lines may use `-`, `*`, `+` or `1.` bullets; `#` headings and `<!--` lines are
skipped. Commits: `feat`/`fix`, any case, optional `(scope)` and `!`, first letter raised,
duplicates once, at most 8. Every note is cut at 200 characters. Non-ASCII is written as
`\uXXXX` escapes so the class compiles whatever the app's source encoding, except CR and LF,
which Java would decode before lexing.

**The IDE edits the project's `gradle.properties` through the document API**, so the change can
be undone and does not overwrite unsaved edits, then offers a Gradle sync.

**Open question: builds without BuildBuddy installed.** What's New arrives through the init
script, which only exists on machines where the IDE plugin installed it. A CI server or a
teammate without BuildBuddy has no generated class, so an app calling it will not compile
there. The fix is to let a project apply `dev.buildbuddy.settings` in `settings.gradle` once it
is on the Plugin Portal (Phase 11), with the init script stepping aside when it is.

## Phase 10 — Desktop companion (2026-12-09)

- **Java2D, not Compose/Skia.** The pet already draws through `render-java2d` (goldens, pet lab,
  IDE overlay). Skia would add ~30 MB of native libs and a second renderer to keep pixel-identical.
  Java2D on a translucent `JWindow` is enough for one small pet.
- **Two small windows, not one per monitor.** A full-screen translucent window costs a full-screen
  `UpdateLayeredWindow` every frame. Instead a home window and a pet window are sized each frame
  to what they draw, measured by `BoundsCanvas` (a `PetCanvas` that only collects bounds, in
  core-pet so it is pure and tested). Window sizes grow in 48 px steps and shrink only when well
  past what is needed: resizing a layered window reallocates it, moving it does not.
- **Primary monitor only, for now.** The world is the primary monitor's work area, so the taskbar
  is the floor and the home sits bottom-right. Multi-monitor is left for later.
- **`core-host`.** `SnapshotReader`, `Debouncer` and `PetSession` moved out of studio-plugin so the
  IDE and the companion share them. `CompanionLock` (single instance) lives in core-store, since
  both the IDE (is it running?) and the companion (take the lock) need it.
- **No config.json means the desktop.** Run on its own (the MSI, a shortcut), the companion shows
  the pet; once config.json exists it follows `petLives` and quits when that is not `desktop`.
  The IDE only ever starts it (`CompanionLauncher`, on settings or state change, Windows only).
- **Paint pacing (`PaintPacer`).** The simulation steps at 60 Hz; painting is 60/s only while held
  or falling, 30/s while moving or talking, 10/s while still. The IDE overlay uses it too.
- **C1 only (`-XX:TieredStopAtLevel=1`).** The pose functions compile to 100+ KB methods; C2 spent
  most of the process's CPU recompiling them for minutes (one compile of `poseSit` took 1.7 s).
  C1 code is fast enough for this drawing and removes the warm-up burst.
- **Repaint only what changed.** `BoundsCanvas` keeps a 64-bit fingerprint of every call and
  argument. A layer whose fingerprint and window position match the last paint is not repainted:
  the pixels would be identical, so this is lossless. The cat and dog homes go from 10 repaints
  a second to none while the pet is out.
- **Paint benchmark** (`gradlew :companion-app:paintBench`): `run <dir>` times painting and saves
  frames, `compare <a> <b>` diffs two runs pixel by pixel, `loop <n>` replays the companion's loop
  (pacing, fingerprints, home and pet) for two minutes per pet. Seeded, so runs are comparable.
- **Tried and dropped, no gain:** Marlin tile and sub-pixel settings, `-Dsun.java2d.d3d=false`,
  and C2 with only our code excluded (about 20% faster per paint in the benchmark, lost in the
  noise of a real run, and it needs a directives file shipped next to the jars).
- **Not done, because they change the look (owner asked for none):**
  - *Images of pose parts.* The poses draw each frame as one interleaved run of fills, strokes,
    clips and body-relative gradients, so a part cannot be lifted out without restructuring the
    ported pose code. Pasting cached parts at whole-pixel offsets also changes the anti-aliased
    edges.
  - *20 paints a second while moving.* About a third less painting for a moving pet, but the
    motion is visibly less smooth. `PaintPacer(movingEvery = 3)` turns it on if wanted.
  - *Merging the dragon's strokes.* It paints ~330 small strokes a frame, and per-call setup in
    the rasteriser dominates. One path per colour would change the edges where strokes overlap.
- **Where the CPU goes now (painting only, `loop` benchmark, 30/s moving):** cat ~5%, dog ~6%,
  panda ~11-17% (its bamboo sways, so the whole home repaints), dragon ~22-30%. On top of that,
  Windows' layered-window updates add ~5% of kernel time. The plan's 2% is not reachable with the
  pets drawn as vectors at this size without a visible trade-off.
- **MSI not built.** jpackage needs WiX on the PATH and it is not installed here. The plugin zip
  bundles the companion (`companion/` next to `lib/`), which is how most users get it.
