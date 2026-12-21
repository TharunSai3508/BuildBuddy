# BuildBuddy — Implementation Plan for Claude Code

Dec 2, 2026 · @Tharun

## Overview

BuildBuddy (working name) is a Gradle plugin with four fun features, an Android Studio plugin that installs it for every project on the machine, and an optional desktop companion that lets the build pet roam the whole screen. The pet design is final: the interactive prototype `docs/prototype/pets.html` is the spec for every pet, home, animation and behaviour.

| Deliverable | What it does | Where it runs |
| --- | --- | --- |
| buildbuddy-gradle | Records every build, runs the Pet and Achievement engines, generates Wrapped reports, and (opt-in) generates the What's New screen | Inside every Gradle build, through a machine-wide init script |
| buildbuddy-studio | Installs and updates the Gradle plugin, draws the live pet and its home over the Terminal and Build tool windows, pops achievement notifications, renders the Wrapped card | Android Studio |
| buildbuddy-companion (optional, Windows first) | A transparent, always-on-top window where the same pet roams the whole desktop, jumps between window edges and naps in its home in the bottom-right corner | Desktop, launched by the IDE plugin or at login |

The four features:

- **Gradle Wrapped** — monthly and yearly "Spotify Wrapped" style report of your builds, shareable as a card.
- **Build Pet** — a live, code-drawn cat, dog, panda or storm dragon that roams your IDE (or desktop), reacts to every build, naps in its own home when you're idle or a build is slow, and grows from newborn (or egg) to Legend.
- **Achievements** — unlockable badges for build moments (Night Owl, Phoenix, Speed Demon).
- **What's New** — generates an in-app "What's new in this version" dialog for Android apps. Off by default, enabled per project with a boolean.

**Goals**

- Works in every Gradle project on the machine after one IDE plugin install, including terminal builds.
- Adds under 50 ms to a build and is configuration-cache compatible.
- Fully local: no network calls, no telemetry. Data lives in `~/.buildbuddy/`.
- The pet animates at 60 fps using under 2% of one CPU core, and stops drawing whenever it is hidden.

**Non-goals for v1**

- No team leaderboards or cloud sync.
- No running on CI (auto-disabled when the `CI` environment variable is set).
- No changes to user code or build files, except the What's New feature when explicitly enabled.

**The one rule above all others:** BuildBuddy must never fail or noticeably slow a build. Every entry point is wrapped so that any error is logged at info level and swallowed.

## Clean architecture

All feature logic lives in pure Kotlin modules with no Gradle or IntelliJ dependencies; the Gradle plugin and the IDE plugin are thin adapters around that core. This keeps the fun logic fully unit-testable and lets both hosts share one source of truth.

**Layers (dependencies point inward only)**

1. **Domain** — data models and pure engines (Pet, Achievements, Wrapped aggregation). Input in, result out, no I/O, clock injected.
2. **Data** — reading and writing `~/.buildbuddy/` (build log, state, config). Knows files, not Gradle or the IDE.
3. **Presentation** — turns domain results into console text and the Wrapped HTML card, and holds the pet simulation and vector drawing code. Pets draw through a small `PetCanvas` interface, so the same code runs in every host.
4. **Hosts** — the Gradle plugin, the Android Studio plugin and the desktop companion. They collect events, call the core, and show results; the two UI hosts each supply a `PetCanvas` adapter.

**Modules**

| Module | Layer | Depends on | Contents |
| --- | --- | --- | --- |
| core-model | Domain | nothing | BuildRecord, PetState, PetSpecies, Achievement, WrappedReport, BuddyConfig, LiveBuild |
| core-engine | Domain | core-model | PetEngine (mood, xp, stage), AchievementEngine + rule catalogue, WrappedAggregator |
| core-store | Data | core-model | BuildLogStore (JSONL), StateStore, ConfigStore, LiveStore, UiStateStore, BuddyPaths |
| core-render | Presentation | core-model | ConsoleRenderer (one-line pet mood, growth and badge lines), WrappedHtmlRenderer, WhatsNewSourceRenderer |
| core-pet | Presentation | core-model | PetCanvas interface; pet simulation (behaviour state machine, physics, platforms, dragon spine, growth); vector drawing of the four species and four homes; speech bubbles and particles |
| gradle-plugin | Host | core-model, core-engine, core-store, core-render; Gradle API; AGP gradle-api (compileOnly) | Settings plugin, collector, live-build marker, Wrapped task, What's New generator |
| studio-plugin | Host | all core-\*, IntelliJ Platform | Installer, settings UI, Java2D PetCanvas, pet overlay, status bar widget, notifications, Wrapped tool window, companion launcher |
| companion-app | Host | core-model, core-store, core-pet; Compose Multiplatform Desktop; JNA | Transparent desktop window, Skia PetCanvas, window-edge platforms, click-through, tray icon |
| fixtures | Test | none | Sample projects for TestKit: plain JVM, Android app, failing build, included build |

**Dependency rules (put these in CLAUDE.md)**

- core-\* modules never import `org.gradle.*`, `com.android.*`, `com.intellij.*`, `java.awt.*`, `androidx.compose.*` or Skia.
- Hosts never contain feature logic. If an `if` decides whether an achievement unlocks, it belongs in core-engine; if it decides where the pet walks, it belongs in core-pet.
- core-pet draws only through `PetCanvas`. Adding a host means writing one adapter, never touching pet code.
- Only the Gradle plugin writes `builds-*.jsonl`, `state.json` and `live.json`. Only the host showing the pet writes `ui-state.json`. The IDE writes `config.json` (single-writer rule, no file races).
- Keep core-\* dependency-free beyond the Kotlin stdlib. The Gradle plugin jar is injected into every build on the machine, so any extra library can clash with a user's own classpath. If a library is unavoidable, shade and relocate it. The Gradle plugin jar does not include core-pet.
- Compile with Java 17 and a Kotlin `apiVersion` that matches the stdlib bundled in the oldest supported Gradle version.

**Repo layout**

```
buildbuddy/
├── CLAUDE.md
├── settings.gradle.kts
├── gradle/libs.versions.toml
├── core-model/
├── core-engine/
├── core-store/
├── core-render/
├── core-pet/
│   └── src/main/kotlin/dev/buildbuddy/pet/
│       ├── PetCanvas.kt   (drawing interface)
│       ├── shapes/        (capsule, blob, ik, tuft, rimTop, shape groups)
│       ├── quadruped/     (cat and dog bodies, poses, walk cycle)
│       ├── panda/         (bear build, markings, bamboo)
│       ├── dragon/        (spine, scales, lightning, pearl, egg)
│       ├── homes/         (box, kennel, bamboo hut, pagoda + HomeGeometry)
│       ├── behaviour/     (state machine, physics, platforms, growth)
│       └── fx/            (bubbles, hearts, tears, sparks, zzz)
├── gradle-plugin/
│   └── src/main/kotlin/dev/buildbuddy/gradle/
│       ├── BuildBuddySettingsPlugin.kt
│       ├── collect/      (BuildService, Flow action, live.json marker)
│       ├── wrapped/      (buildbuddyWrapped task)
│       └── whatsnew/     (AGP integration, source generator)
├── studio-plugin/
│   └── src/main/kotlin/dev/buildbuddy/studio/
│       ├── install/      (jar + init script installer)
│       ├── settings/
│       ├── pet/          (Java2DPetCanvas, overlay, status bar widget)
│       ├── companion/    (launches the desktop companion)
│       ├── achievements/ (notifications)
│       └── wrapped/      (tool window)
├── companion-app/
│   └── src/main/kotlin/dev/buildbuddy/companion/
│       ├── Main.kt       (single instance, tray icon)
│       ├── SkiaPetCanvas.kt
│       └── win32/        (JNA: window edges, click-through, work area)
├── fixtures/
└── docs/
    ├── PLAN.md
    ├── decisions.md
    └── prototype/pets.html   (the finalized pet prototype: the spec)
```

A diagram of how the layers and hosts fit together follows at the end of this plan.

## Shared core: build record, log and state

Every feature except What's New is computed from one append-only log of `BuildRecord`s, so getting this record right first makes everything else easy.

**`BuildRecord` (one per root build)**

| Field | Type | Notes |
| --- | --- | --- |
| `v` | Int | Schema version, starts at 1 |
| `id` | String | Random UUID |
| `startedAt` / `finishedAt` | Epoch ms | Local time zone stored separately as `zone` for "2 a.m." stats |
| `durationMs` | Long | Wall time of the build |
| `outcome` | Enum | `SUCCESS`, `FAILURE` |
| `projectKey` | String | SHA-256 of the root project path, so stats work per project without storing paths |
| `projectName` | String | Root project name, for display only |
| `requestedTasks` | List | From `startParameter.taskNames`, e.g. `assembleDebug` |
| `tasksExecuted` / `tasksUpToDate` / `tasksFromCache` | Int | From task completion events |
| `slowestTask` | Path + ms | For "your slowest task" stats |
| `failedTaskPath` | String? | Path only |
| `failureType` | String? | Exception class name only, never the message (messages can contain secrets or paths) |
| `invokedFrom` | Enum | `IDE` or `CLI` |
| `gradleVersion` / `agpVersion` | String | `agpVersion` null for non-Android builds |

**Files in `~/.buildbuddy/`** (overridable with `BUILDBUDDY_HOME`)

| File | Writer | Contents |
| --- | --- | --- |
| builds-\<year>.jsonl | Gradle plugin | One JSON line per build; a new file each year keeps files small |
| state.json | Gradle plugin | Pet state (species, xp, stage, mood, condition), unlocked achievements, per-project last-built dates and median durations |
| live.json | Gradle plugin | Builds in progress: id, project, start time, expected duration (the project's median). An entry is added when a build starts and removed when it ends |
| config.json | IDE plugin (or user by hand) | Feature toggles, pet species and name, nap rules, where the pet lives, console output on/off |
| ui-state.json | The host showing the pet (IDE or companion) | Pet position, whether it is at home, UI-only unlocks such as Homebody |
| lib/buildbuddy-gradle-\<ver>.jar | IDE plugin | The Gradle plugin jar used by the init script |
| wrapped/\<period>.html | Gradle plugin | Generated Wrapped cards |

**config.json** (defaults shown; the prototype's settings panel prints the same shape)

```json
{
  "enabled": true,
  "pet": { "type": "dragon", "name": "Léi" },
  "home": "bottom-right",
  "napAfterSeconds": 300,
  "napDuringSlowBuilds": true,
  "petLives": "ide",
  "reducedMotion": false,
  "consoleOutput": true,
  "achievements": true,
  "wrappedNudge": true
}
```

`pet.type` is `cat`, `dog`, `panda` or `dragon`. `petLives` is `ide` (overlay inside Android Studio) or `desktop` (companion app on the whole screen).

**Concurrency and safety**

- Several projects can build at the same time. Appends use a `FileChannel` lock on the log file; `state.json` is updated read-modify-write under the same lock, then written to a temp file and atomically renamed.
- A corrupt or unknown line is skipped, never fatal. Unknown fields are ignored so older plugins can read newer logs.
- JSON is written by a tiny hand-rolled encoder in `core-store` (the schema is flat), which avoids adding a JSON library to everyone's build classpath.

## Feature 1: Gradle Wrapped

Wrapped turns a month or year of build records into a short, funny, shareable story about how you spent your time waiting for Gradle.

**What the user sees**

- Terminal: `./gradlew buildbuddyWrapped` (defaults to the current month; `-Pperiod=2026` for a year) prints a compact summary and the path of the HTML card.
- Android Studio: a "BuildBuddy" tool window with a Wrapped tab, a period picker, and a "Save as image" button.
- Optional nudge: on the first build of a new month, a one-line hint that last month's Wrapped is ready.

**Stats on the card (v1)**

| Stat | How it is computed |
| --- | --- |
| Total time waited | Sum of `durationMs`, shown in hours and as a fun unit ("= 37 cups of coffee at 5 min each") |
| Builds and success rate | Count by `outcome` |
| Longest build | Max `durationMs`, with date, weekday and time |
| Fastest real build | Min duration where `tasksExecuted > 0` (no-op builds don't count) |
| Favourite hour and weekday | Mode of local start hour and weekday |
| Most failed task | Mode of `failedTaskPath` |
| Best green streak | Longest run of consecutive `SUCCESS` |
| Cache hero | `tasksFromCache` / all tasks, as "tasks you never had to run" |
| Top projects | Top 3 `projectName` by build time |
| Your build personality | One title picked by rules, e.g. Night Owl (more than 30% of builds after 22:00), The Optimist (retries right after failures), The Speedrunner (median under 15 s) |

**Design**

- `WrappedAggregator.aggregate(records, period, zone): WrappedReport` in `core-engine`. Pure function, easy to test with hand-made record lists.
- `WrappedHtmlRenderer.render(report): String` in `core-render`. One self-contained HTML file (inline CSS, no external assets) designed as a 1080×1350 card so it screenshots well for social posts.
- Gradle side: a `buildbuddyWrapped` task registered on the root project only. It reads the log, aggregates, prints the console summary, and writes `wrapped/<period>.html`. Declare the period as an input property and the log file as an input file so the task stays configuration-cache compatible.
- IDE side: the tool window calls the same aggregator and renderer and shows the HTML in a JCEF browser. "Save as image" renders the card to PNG.
- If there are fewer than 10 builds in the period, show a friendly "not enough builds yet" card instead of thin stats.

## Feature 2: Build Pet

The pet is a live, code-drawn creature that roams the IDE (or the desktop), reacts to every build, naps in its own home when you're idle or a build is slow, and grows through five stages. The design is final: port `docs/prototype/pets.html` as the spec, keeping its shapes, constants and timings, rather than redesigning.

**Species and homes (v1)**

| Species | Default name | Home | Routine at home | Personality |
| --- | --- | --- | --- | --- |
| Cat | Mochi | Cardboard box | Climbs in, loafs on the cushion, curls up (rest → sleep) | Grooms when it pauses; walks at 56 px/s |
| Dog | Biscuit | Wooden kennel with a name plate | Flops by the kennel, chin on paws, dozes (rest → sleep) | Pants with its tongue out when happy; 68 px/s |
| Panda | Bao | Bamboo hut with a thatched roof | Munches bamboo, rolls onto its back, naps (sit → rest → sleep) | Slow and round; 38 px/s |
| Storm dragon | Léi | Pagoda on a storm cloud, with lanterns and lightning | Coils around the shrine and sleeps, crackling softly | Flies anywhere, chases a pearl, leaves a lightning trail |

Speeds are at base scale and drop to 60% when sad and 40% when sick. The home always sits in the bottom-right corner of the pet's area, drawn at a per-species width from `HomeGeometry` (box 1.42, kennel 1.52, hut 1.12, pagoda 1.0 × the home size), which also defines the rest spot and the door.

**What the user sees**

- **In Android Studio** (`petLives: "ide"`, the default): the pet walks along the bottom of the Terminal or Build tool window, drawn on a transparent overlay above its content, with its home in the bottom-right corner.
- **On the desktop** (`petLives: "desktop"`): the companion app takes over. The pet roams the whole screen, jumps onto the top edges of open windows, falls when a window moves away, and goes home to the bottom-right corner above the taskbar. The dragon flies freely.
- **After each build**: a success makes it hop with hearts (a bigger hop and fireworks after fixing a broken build); a failure brings tears and a rest pose; five failures in a row make it look sick. A speech bubble says what happened ("+15 xp, faster than usual!", "Oh no, again… (3 in a row)", "You fixed it!").
- **In the console**: one line instead of a sprite, e.g. `◆ Mochi is happy  (+10 xp)`, plus a line when it grows ("✦ Mochi grew into a Junior!", "✦ Léi hatched from the dragon egg!") and one per new achievement.
- **Interaction**: its eyes follow the mouse. Click the pet to wake it or call it out; click the home to send it in or call it out; drag to pick it up and throw it, and it falls with gravity and squashes on landing.
- **Status bar**: a small pet icon stays as a quick view; the tooltip shows name, stage and mood, and a click opens pet settings (species, name, nap rules, IDE or desktop).

**Behaviour of the cat, dog and panda** (`behaviour/` in core-pet)

| State | What happens | Leaves to |
| --- | --- | --- |
| wander | Walks to a random spot on its current surface. On the desktop, 60% of targets are on another window edge, reached by a jump | pause on arrival; fall if the surface disappears |
| pause | Stands, sits or rests for a few seconds (the cat grooms, the dog pants) | wander |
| goHome | Walks to the home door; on the desktop it first hops down to the floor | enter |
| enter | Steps through the door and fades in | home |
| home | Plays the species routine and ends asleep, with zzz | exit when a build ends, the pet or home is clicked |
| exit | Steps out and stretches, shakes off or yawns | pause |
| fall | Ballistic flight with gravity 1,500 px/s²; a jump's flight time is 0.38 s + distance / 1,100 px/s, clamped to 0.42–0.95 s | land |
| land | A short squash, clamped to 0–1 | pause |
| held | Dangles under the cursor while dragged | fall on release, keeping the throw speed |

**The storm dragon** is a separate procedural engine: a follow-the-leader spine of segments with scales, crest, antlers, whiskers and legs. It flies, chases a pearl, does celebration loops, can be dragged and thrown, and leaves a lightning trail. To go home it always flies to the pagoda first, then coils and sleeps. At the Egg stage it sits as an egg that wobbles on green builds, shivers on failures, and hatches on the first green build.

**When the pet goes home, and when it comes out**

- No build for `napAfterSeconds` (default 300; the prototype uses 20 so you can see it).
- A build runs past its expected duration (2× the project's median, or 60 s with no history) and `napDuringSlowBuilds` is on. The host sees this from `live.json`.
- The user clicks the home.
- It comes out when a build ends ("Huh? Is it done?" after a slow one, then the normal reaction), or when the pet or home is clicked.

**State** (`PetState` in `state.json`)

| Field | Range | Meaning |
| --- | --- | --- |
| `species` | cat, dog, panda, dragon | From `config.json`; switching species keeps xp and stage |
| `mood` | 0–100 | Very happy at 75+, sad below 40 or while `failStreak` > 0 |
| `xp` | 0+ | Drives the growth stage |
| `stage` | 0–4 | Newborn, Baby, Junior, Senior, Legend (dragon: Egg, Hatchling, Junior, Senior, Legend) |
| `condition` | Normal, Sick, Lonely | Sick at 5+ failures in a row; Lonely after 7+ days without builds |
| `failStreak` | 0+ | Consecutive failures |
| `lastBuildAt` | Epoch ms | For loneliness |

**Rules** (`PetEngine.onBuild(state, record, history): PetState`)

| Event | Effect |
| --- | --- |
| Successful build | +10 xp, +6 mood, hop with hearts |
| Faster than your median for that project | +5 extra xp, "faster than usual" |
| First success after a fail streak | +14 extra mood, big hop and fireworks, "You fixed it!" |
| Failed build | −9 mood, `failStreak` +1, tears and a rest pose |
| 5 or more failures in a row | Sick: green tint, slow walk, "I don't feel so good…" until the next success |
| Build longer than its expected duration | Goes home to wait (if `napDuringSlowBuilds`) |
| No builds for 7+ days | Lonely, computed when read (no background job) |

Mood drifts slowly back toward 60, so a bad day is forgotten. The pet never dies and never loses a stage.

**Growth**

- Stage thresholds: 0, 50, 300, 1,500 and 5,000 xp (about 5, 30, 150 and 500 green builds). The prototype uses 0, 10, 60, 150 and 400 so stages show up in a demo.
- Size grows with the stage, eased over about half a second: body scale = 0.58 + 0.54 × g, where g = stage / 4. Head scale = 1 + 0.3 × (1 − g), so young pets are big-headed.
- The dragon grows longer: 16, 16, 24, 32 and 42 spine segments.
- A Legend gets a golden aura and sparkles. Each new stage is celebrated with stars and a bubble ("I grew into a Junior!").

**Rendering design**

- No sprites or image files: every pet and home is drawn each frame from vector paths, exactly as in the prototype. AI images and 3D renders were tried and rejected.
- Techniques to port: shape groups drawn as one silhouette (one outline pass, then fills) for a sticker look; tapered `capsule()` limbs; Catmull-Rom `blob()` bodies; two-bone `ik()` legs with a planted-foot walk cycle; fur `tuft()`s, a `rimTop()` highlight on single-contour shapes, fur strokes and toe lines. The panda has its own bear build: black saddle over shoulders, chest and front legs, white neck, black hind legs, teardrop eye patches and toe-bean paw pads.
- `PetCanvas` covers what the prototype uses from Canvas2D: path building (move, line, quad, cubic, arc, ellipse, close), linear and radial gradients, fill, stroke with width, cap and join, transforms, save/restore, global alpha and text for bubbles. Adapters: `Java2DPetCanvas` (`Graphics2D` + `Path2D.Float`, antialiasing on) and `SkiaPetCanvas` (Compose `DrawScope` / Skia).
- Simulation runs on a fixed 60 Hz step with an injected clock and random seed, separate from drawing, so it is deterministic in tests.
- `reducedMotion` keeps the pet at home, where it still reacts to builds. Drawing stops when the overlay or companion window is hidden or minimized.
- Port file by file from the prototype: the dragon engine to `dragon/`, the cat and dog renderer (quad4) to `quadruped/`, panda.js to `panda/`, homes.js to `homes/`, and the runtime to `behaviour/`. Port first with the same constants, then tidy up.

## Feature 3: Achievements

Achievements are data-driven rules evaluated after every build; each unlocks once, is stored with its date, and is celebrated in the console and as an IDE notification.

**What the user sees**

- Terminal: a one-line banner, e.g. `🏆 Achievement unlocked: Phoenix — green build after 5 failures`.
- Android Studio: a balloon notification with the badge and an "All achievements" link to the tool window gallery, where locked ones show as greyed silhouettes (hidden ones show as "???").

**Starter catalogue (v1, 14 achievements)**

| Achievement | Rule | Hidden |
| --- | --- | --- |
| Hello, Gradle | First recorded build | No |
| Night Owl | Build started between 00:00 and 04:00 | No |
| Early Bird | Build started between 05:00 and 07:00 | No |
| Phoenix | Success right after 5+ consecutive failures | No |
| Speed Demon | Success in under 10 s with at least 1 task executed | No |
| Marathon | A single build over 10 minutes | No |
| Century | 100 builds total | No |
| Thousand Builds | 1,000 builds total | No |
| Cache Whisperer | 90%+ tasks from cache, at least 20 tasks | No |
| Weekend Warrior | 10 builds on Saturdays or Sundays | No |
| Clean Freak | Ran `clean` 50 times | Yes |
| Archaeologist | Built a project not built for 365+ days | Yes |
| Friday Deployer | `assembleRelease` or `bundleRelease` on Friday after 17:00 | Yes |
| Polyglot Day | 5 different projects built on the same day | Yes |

Keep the tone celebratory. No achievements that shame the user (for example "100 failures").

One extra achievement comes from the pet itself: **Homebody** (your pet went home for its first nap). Naps happen in the UI, not in Gradle, so the host showing the pet unlocks it, stores it in `ui-state.json`, and shows it like any other unlock.

**Design**

- `Achievement` = `id`, `title`, `description`, `icon`, `hidden`, and a `rule: (record, history) -> Boolean`. The catalogue is a Kotlin list in `core-engine`, one small object per achievement, so adding one is a single-file change with its own unit test.
- `AchievementEngine.evaluate(state, record, history): List<Unlock>` only checks achievements not yet unlocked, so cost stays tiny.
- `history` is a lightweight summary kept in `state.json` (total builds, clean count, weekend count, per-project last-built dates), not the full log. This keeps the after-build work fast no matter how big the log grows.
- Unlocks are written to `state.json` with a timestamp. The IDE remembers the last unlock it showed (in its own settings, not in `state.json`) so a notification is shown exactly once, even for unlocks earned from the terminal.

## Feature 4: What's New (opt-in)

What's New generates a ready-to-use "What's new in this version" dialog for Android apps at build time, and does nothing unless the project sets `buildbuddy.whatsNew=true`.

**Turning it on**

```properties
# <project>/gradle.properties
buildbuddy.whatsNew=true
```

- Missing or `false` means the feature is completely inert: no task registered, no generated code.
- The Android Studio project settings page has a checkbox that adds or removes this one line in the project's `gradle.properties`, then offers a Gradle sync. The IDE never writes it to `~/.gradle/gradle.properties`, which would enable it for every project.
- `-Pbuildbuddy.whatsNew=false` on the command line overrides it for a one-off build.

**Where the notes come from**

1. A curated file `whatsnew.md` in the app module, if present. One bullet per line. This is the recommended source.
2. Otherwise, git commit subjects since the last tag (`git log <lastTag>..HEAD --pretty=%s`), keeping only `feat:` and `fix:` commits, stripping the prefix, and capping at 8 items.
3. If neither gives anything, nothing is generated and a lifecycle log line explains why.

Commit messages can contain ticket IDs or internal names, and they end up inside a shipped APK. The curated file is preferred for that reason, and the generated list should be visible in the build output so the developer sees exactly what will ship.

**What gets generated**

A Java class (Java so it works in Kotlin and Java apps alike) in `<namespace>.buildbuddy`:

```java
public final class BuildBuddyWhatsNew {
    public static final String VERSION_NAME = "2.4.0";
    public static final int VERSION_CODE = 240;
    public static final String[] ITEMS = { "Dark mode for settings", "Fixed crash on login" };

    /** Shows an AlertDialog once per versionCode. Call from your main Activity. */
    public static void showIfNew(android.app.Activity activity) { ... }
}
```

- The developer adds one line, `BuildBuddyWhatsNew.showIfNew(this)`, in their main Activity. No manifest changes and no bytecode injection, so behaviour is explicit and predictable.
- `showIfNew` uses only framework classes (`AlertDialog`, `SharedPreferences`), so it adds no library dependency to the app.

**Design**

- In the settings plugin, read the flag with `providers.gradleProperty("buildbuddy.whatsNew")`. If true, for each project apply `pluginManager.withPlugin("com.android.application")`.
- Use only the public AGP `gradle-api` (`androidComponents.onVariants`), compiled as `compileOnly`, so it works on AGP 8.x and 9.x and survives AGP 10.
- Register a cacheable `GenerateWhatsNewTask` per variant. Inputs: notes file, git output (via `providers.exec`, which is configuration-cache safe), `variant.namespace`, version name and code from `variant.outputs`. Output: a source directory.
- Wire it with `variant.sources.java?.addGeneratedSourceDirectory(task, GenerateWhatsNewTask::outputDir)`.
- The note-collection and Java-source generation logic live in `core-engine` and `core-render` as pure functions; the task only gathers inputs and writes the file.

## Gradle plugin integration

The Gradle plugin is a **settings plugin** applied to every build by one small init script in `$GRADLE_USER_HOME/init.d/`, so no user project needs any change.

**The init script** (written by the IDE plugin; Groovy because it compiles faster than `.kts` on every build)

```groovy
// buildbuddy.gradle — managed by BuildBuddy for Android Studio.
// Delete this file, or set BUILDBUDDY_DISABLED=1, to turn BuildBuddy off.
initscript {
    dependencies {
        classpath files("C:/Users/<you>/.buildbuddy/lib/buildbuddy-gradle-0.1.0.jar")
    }
}

if (System.getenv("CI") == null && System.getenv("BUILDBUDDY_DISABLED") == null) {
    beforeSettings { settings ->
        try {
            settings.pluginManager.apply("dev.buildbuddy.settings")
        } catch (Throwable t) {
            logger.info("BuildBuddy skipped: ${t.message}")
        }
    }
}
```

- Resolve the folder from the `GRADLE_USER_HOME` environment variable first, falling back to `~/.gradle`.
- Write paths with forward slashes, which Gradle accepts on Windows and avoids backslash escaping.
- The jar path includes the version, so an IDE plugin update writes a new jar and rewrites the script in one step.

**Inside `BuildBuddySettingsPlugin`**

1. Exit early if `settings.gradle.parent != null`. `buildSrc` and included builds also evaluate settings, and without this check one build would be counted several times.
2. Exit early if `buildbuddy.enabled=false` is set as a Gradle property.
3. Register a shared `BuildService` (`BuddyCollector`) and subscribe it with `BuildEventsListenerRegistry.onTaskCompletion`. It counts executed, up-to-date and from-cache tasks and tracks the slowest task.
4. When the build service starts, add an entry to `live.json` (build id, project, start time, the project's median duration from `state.json`). This is how the pet knows a build is running long, even for terminal builds. The entry is removed at the end of the build; entries older than 6 hours are treated as stale.
5. Register a Flow API action (`FlowScope.always`) that receives `FlowProviders.buildWorkResult`. It runs once at the end of every build, success or failure, builds the `BuildRecord`, appends it to the log, runs the Pet and Achievement engines, saves `state.json`, removes the `live.json` entry and prints the one-line pet mood and any badges.
6. Capture configuration-time values (requested tasks, project name, IDE or CLI, Gradle and AGP versions) as provider parameters, never as live `Project` references.
7. On the root project only, register the `buildbuddyWrapped` task. If `buildbuddy.whatsNew=true`, hook What's New into Android app modules.

**Compatibility and safety**

| Concern | Decision |
| --- | --- |
| Minimum Gradle | 8.1 (needed for the Flow API; all current AGP versions need Gradle 8+) |
| AGP | Only the public `gradle-api`, `compileOnly`; tested on AGP 8.x and 9.x |
| Configuration cache | Required to pass with `--configuration-cache` on and off. With a cache hit settings aren't re-evaluated, so start time must be taken when the build service starts, not when the plugin is applied |
| Never break a build | Every listener, flow action and file operation is wrapped in try/catch and logged at info level |
| Performance | Target under 50 ms added per build. All heavy work (Wrapped) only runs when its task is requested |
| CI | Disabled when `CI` is set |
| Kill switches | `BUILDBUDDY_DISABLED` env var, `buildbuddy.enabled=false` property, or delete the init script |
| Classpath | No third-party runtime dependencies in the jar |

**For terminal-only users**

Publish the same plugin to the Gradle Plugin Portal so people without the IDE plugin can add it themselves, either through their own init script or with `plugins { id("dev.buildbuddy.settings") version "x.y.z" }` in `settings.gradle.kts`.

One item to confirm early in phase 2: that `FlowScope` and `FlowProviders` can be injected into a settings plugin on every Gradle version you support. If not, fall back to a project-level plugin applied to the root project for the Flow action.

## Android Studio plugin integration

The IDE plugin installs and manages the Gradle side, then reads `~/.buildbuddy/` to draw the live pet, show achievements and render Wrapped. It never hooks the build itself.

Build it with the IntelliJ Platform Gradle Plugin 2.x targeting an Android Studio release, and bundle the `gradle-plugin` jar inside the IDE plugin's distribution.

**Components**

| Component | IntelliJ extension point | Responsibility |
| --- | --- | --- |
| BuddyInstaller | App-level service + startup activity | On IDE start, compare the bundled jar version with `~/.buildbuddy/lib`. Copy the jar and (re)write the init script if missing or outdated. Remove the init script when the plugin is disabled or uninstalled (`DynamicPluginListener`) |
| WelcomeNotifier | Notification group | First run only: explains that a Gradle init script was installed for all projects, with "Open settings" and "Turn off" actions. Transparency matters because it changes global Gradle setup |
| BuddyAppSettings | applicationConfigurable | Master on/off; pet species picker with live thumbnails, name, "goes home to nap after", nap during slow builds, where the pet lives (Android Studio or whole screen), reduced motion; toggles for console output, Achievements and Wrapped nudge. Writes `config.json` |
| WhatsNewProjectSettings | projectConfigurable | The What's New checkbox. Adds or removes `buildbuddy.whatsNew=true` in the project's `gradle.properties`, then offers a sync |
| BuddyStateWatcher | App-level service | Re-reads `state.json` and `live.json` when a build starts or ends (`ExternalSystemTaskNotificationListener`) plus a debounced file watcher for terminal builds. Publishes changes on a message bus topic |
| PetOverlay | Per-project service; a transparent `JComponent` layered over the Terminal and Build tool window content | Runs the core-pet simulation and draws it with `Java2DPetCanvas` on a 60 fps Swing timer. The floor is the bottom of the tool window and the home sits bottom-right. Follows whichever of the two windows is visible; stops the timer when neither is |
| PetStatusBarWidget | statusBarWidgetFactory | Small pet icon; tooltip with name, stage and mood; click opens pet settings |
| CompanionLauncher | App-level service | When `petLives` is `desktop`, starts the companion app (bundled with the plugin) if it isn't running and hides the overlay; when switched back, asks the companion to quit |
| AchievementNotifier | Notification group | Shows a balloon for each unlock newer than the last one shown, including Homebody. Stores "last shown" in its own `PersistentStateComponent` |
| BuddyToolWindow | toolWindow | Tabs: Wrapped (JCEF renders the HTML card, period picker, "Save as image"), Achievements gallery, Pet details |

**IDE rules**

- All file reads happen off the UI thread; UI updates use the message bus.
- The IDE never writes `builds-*.jsonl`, `state.json` or `live.json`.
- The overlay must not get in the way: it passes every mouse event through to the terminal except over the pet or its home (override `contains()`), and never takes keyboard focus.
- Only one overlay animates at a time across open project windows: the one in the focused frame.
- If JCEF is unavailable, the Wrapped tab falls back to opening the HTML file in the default browser.
- Handle a custom `GRADLE_USER_HOME` and paths with spaces (common on Windows).

## Desktop companion (optional)

The companion is a small desktop app that gives the pet the whole screen, Shimeji-style: it walks the taskbar, jumps onto window title bars, falls when you drag a window away, and naps in its home in the bottom-right corner. It shares core-pet with the IDE, so behaviour and drawing are identical; build it after the IDE overlay works, Windows first.

**How it works**

| Concern | Decision |
| --- | --- |
| Toolkit | Compose Multiplatform Desktop; pets drawn on a Compose `Canvas` through `SkiaPetCanvas` |
| Window | One undecorated, transparent, always-on-top window per monitor, covering the monitor's work area (the screen minus the taskbar); not shown in the taskbar or Alt+Tab |
| Click-through | Windows: JNA sets `WS_EX_LAYERED` and toggles `WS_EX_TRANSPARENT` every frame, based on whether the cursor is over the pet, its home or a bubble. Everywhere else, clicks reach the apps underneath |
| Platforms | Windows: `EnumWindows` for visible, non-minimized, non-cloaked top-level windows; bounds from `DwmGetWindowAttribute(DWMWA_EXTENDED_FRAME_BOUNDS)`. The visible part of each top edge is a platform (parts hidden by windows in front are cut out). Refreshed 4 times a second; the floor is the top of the taskbar |
| Home | Bottom-right corner of the primary monitor's work area |
| Data | Watches `state.json`, `live.json` and `config.json` with a `WatchService`; writes only `ui-state.json` |
| Lifecycle | Single instance (lock file in `~/.buildbuddy/`). Started by the IDE's CompanionLauncher, or at login if the user picks it. Tray icon menu: Send home, Call out, Pet settings, Quit |
| Packaging | Bundled inside the IDE plugin and also packaged as an MSI with Compose's `packageMsi` for people without the IDE plugin |
| Later | macOS (`NSWindow.ignoresMouseEvents`, Accessibility API for window bounds) and Linux (X11 only; Wayland does not allow this) |

In the prototype, the "Whole screen" mode shows this behaviour, with page panels standing in for windows.

## End-to-end integration

In the final product the Gradle plugin is the only part that touches builds and writes build data; Android Studio installs it once, then only reads `~/.buildbuddy/` to animate the pet and show results, handing the pet to the desktop companion when the user picks "whole screen".

&#91;embedded content: BuildBuddy end to end · Gradle side, IDE side, desktop companion, shared core and local data\]

Read it top to bottom: the installer puts the init script in place, every build runs the settings plugin, the Flow action calls the shared core and writes the result, and the IDE's state watcher picks it up for the pet overlay, balloons and Wrapped window. In whole-screen mode the IDE launches the companion, which reads the same files and draws the same pet with core-pet.

**A single build, step by step**

1. You press Run in Android Studio or type `gradlew assembleDebug`.
2. Gradle runs `init.d/buildbuddy.gradle`, which applies the settings plugin from the local jar.
3. The settings plugin checks it is the root build and not on CI, then registers the collector and Flow action. If `buildbuddy.whatsNew=true`, it also hooks What's New into Android app modules.
4. The build service starts and adds the build to `live.json`.
5. Tasks run; the collector counts them. If the build runs past its expected duration, the pet (in the IDE overlay or the companion) walks home to nap.
6. The build ends; the Flow action builds a `BuildRecord`, appends it to the log, runs the Pet and Achievement engines, saves `state.json`, clears the `live.json` entry, and prints the mood line and any badges.
7. The state watcher sees the change: the pet wakes if it was napping, plays its reaction (hearts, tears, fireworks, growing), and any new achievement balloon appears.
8. Later, `gradlew buildbuddyWrapped` or the Wrapped tool window aggregates the log into the card.

## Testing strategy

Most tests are fast unit tests on the pure core; a smaller set of TestKit and IDE tests proves the hosts are wired correctly.

| Level | Tool | What it covers |
| --- | --- | --- |
| Core unit | JUnit 5, fixed Clock | Every pet rule, every achievement (unlock and not-unlock case), Wrapped stats from hand-made record lists, JSONL round-trip, corrupt-line skipping, What's New note filtering |
| Pet simulation | JUnit 5, fixed clock and random seed | Every state transition in the behaviour table; goes home after `napAfterSeconds` and when a build passes its expected duration; wakes on build end; jump arcs land on the target platform; falls when a platform disappears; squash stays in 0–1; growth scale and dragon segment counts per stage |
| Pet drawing | Golden images | Each species × pose (walk, stand, sit, rest, sleep, held) × stage, and each home, rendered with `Java2DPetCanvas` at a fixed time and compared with reference PNGs rendered from the prototype with Playwright (small pixel tolerance) |
| Rendering | Snapshot tests | Console output, Wrapped HTML and generated Java source compared against checked-in expected files |
| Gradle functional | Gradle TestKit + fixtures/ | Plugin applied via `--init-script`; a record is written for success and failure; one record per build with an included build or `buildSrc`; `live.json` entry added and removed; passes with `--configuration-cache` (first run and cache hit); `CI=true` writes nothing; `buildbuddyWrapped` output |
| Version matrix | TestKit `withGradleVersion` | Oldest supported Gradle (8.1) and latest; AGP 8.x and 9.x for What's New |
| What's New | TestKit on the Android fixture | Flag off → task not registered; flag on → class generated and the app compiles; curated file beats git log |
| IDE | BasePlatformTestCase | Installer writes jar and script into a temp `GRADLE_USER_HOME`; settings toggle edits `gradle.properties`; notifier shows each unlock once; overlay passes clicks through except over the pet |
| Performance | Manual + JFR | Overlay and companion under 2% of one core while animating, 0% when hidden |
| Manual | Real Android Studio on Windows | Path with spaces, custom `GRADLE_USER_HOME`, uninstall removes the script; companion on two monitors, taskbar on each edge, display scaling at 100% and 150% |

**Hard rule:** tests never touch the real `~/.gradle` or `~/.buildbuddy`. Every test sets `BUILDBUDDY_HOME` and `GRADLE_USER_HOME` to a temp folder.

Run CI on GitHub Actions with Windows and Ubuntu runners, since path handling is the most likely source of bugs.

## Phased implementation plan

Twelve phases (0–11), each small enough for one or two Claude Code sessions and each ending in something you can run; do not start a phase until the previous one's "Done when" passes.

**Phase 0 — Scaffold**

- [ ] Multi-module Gradle repo with version catalog, Java 17 toolchain, the modules from the architecture section
- [ ] `CLAUDE.md` with architecture rules and commands (see the last section)
- [ ] GitHub Actions CI on Windows and Ubuntu running `check`

Done when: `gradlew check` passes locally and on CI with empty modules.

**Phase 1 — Core model and store**

- [ ] `BuildRecord`, `PetState`, `PetSpecies, Achievement, BuddyConfig, LiveBuild` in `core-model`
- [ ] `BuddyPaths`, `BuildLogStore` (locked append, yearly files), `StateStore` (atomic write), `ConfigStore`, LiveStore, UiStateStore, minimal JSON encoder and decoder
- [ ] Unit tests: round-trip, corrupt lines skipped, concurrent appends from two threads

Done when: core tests pass and no `core-*` module depends on anything beyond the Kotlin stdlib.

**Phase 2 — Gradle collector**

- [ ] `BuildBuddySettingsPlugin` with root-build check and kill switches
- [ ] `BuddyCollector` build service and Flow action writing a `BuildRecord`, plus the live.json marker
- [ ] Hand-written init script in `docs/` for manual install
- [ ] TestKit tests on the JVM and Android fixtures, with configuration cache on and off

Done when: building any of your own projects from the terminal and from Android Studio adds exactly one correct line to `builds-2026.jsonl`.

**Phase 3 — Pet and Achievements in the console**

- [ ] PetEngine with all rules (species, mood, xp, stage, conditions) and the one-line console mood
- [ ] `AchievementEngine` + the 14 starter achievements, each with tests
- [ ] Flow action runs both engines and saves `state.json`

Done when: builds print the pet's mood line, and forcing a Night Owl (fake clock in a test) or a Phoenix (5 failing builds then a fix) shows the banner.

**Phase 4 — Wrapped in Gradle**

- [ ] `WrappedAggregator`, `WrappedHtmlRenderer`, `buildbuddyWrapped` task
- [ ] A sample log generator in tests to produce a realistic month

Done when: `gradlew buildbuddyWrapped` prints the summary and writes an HTML card that looks good as a screenshot.

**Phase 5 — IDE plugin: install and settings**

- [ ] Plugin project targeting Android Studio, bundling the Gradle jar
- [ ] `BuddyInstaller`, `WelcomeNotifier`, `BuddyAppSettings`
- [ ] Clean removal of the init script on disable or uninstall

Done when: installing the IDE plugin in a fresh Android Studio makes every project record builds with zero changes to the projects.

**Phase 6 — Pet renderer (core-pet)**

- [ ] Add the prototype as `docs/prototype/pets.html`; render reference PNGs of every species × pose × stage and each home with Playwright
- [ ] `PetCanvas` and `Java2DPetCanvas`, plus a small Swing "pet lab" window in a test source set that shows any species, pose and stage
- [ ] Port shapes, quadruped, panda, dragon and homes with the prototype's constants, with golden-image tests
- [ ] Port the behaviour state machine, physics, platforms, growth and effects, with simulation tests

Done when: the pet lab and the prototype look the same side by side, and the golden and simulation tests pass.

**Phase 7 — IDE plugin: pet overlay and achievements**

- [ ] BuddyStateWatcher (`state.json` + `live.json`) and PetOverlay over the Terminal and Build tool windows, with click-through, drag and throw
- [ ] Pet settings (species with thumbnails, name, nap rules, reduced motion) and PetStatusBarWidget
- [ ] AchievementNotifier, including Homebody

Done when: the pet reacts within a second of a build ending, walks home during a slow build and after `napAfterSeconds` without builds, and an unlock earned in the terminal shows once in the IDE.

**Phase 8 — IDE plugin: Wrapped tool window**

- [ ] `BuddyToolWindow` with Wrapped tab (JCEF, period picker, Save as image) and Achievements gallery

Done when: you can save last month's card as a PNG from the IDE.

**Phase 9 — What's New (opt-in)**

- [ ] Flag reading, AGP `onVariants` hook, `GenerateWhatsNewTask`, Java source generator
- [ ] `WhatsNewProjectSettings` checkbox in the IDE
- [ ] TestKit tests on AGP 8.x and 9.x

Done when: with the flag off nothing changes; with it on, an Android fixture app shows the dialog once per version.

**Phase 10 — Desktop companion (Windows)**

- [ ] companion-app with `SkiaPetCanvas`, one transparent window per monitor, JNA click-through
- [ ] Window-edge platforms, taskbar floor, home in the bottom-right corner
- [ ] CompanionLauncher in the IDE, tray menu, single instance, MSI packaging

Done when: switching to "whole screen" in the IDE moves the pet onto the desktop, where it jumps onto windows, falls when one is dragged away and naps at home during a slow build, while clicks anywhere else reach the apps underneath.

**Phase 11 — Polish and release**

- [ ] README with screenshots, privacy note ("everything stays on your machine"), how to turn it off
- [ ] Record a short GIF of each pet for the README and Marketplace page
- [ ] Publish the Gradle plugin to the Gradle Plugin Portal and the IDE plugin to JetBrains Marketplace

Done when: a friend installs it from the Marketplace and gets a pet without reading any docs.

## Working with Claude Code

Give Claude Code this plan plus a short `CLAUDE.md`, then drive it one phase per session with plan mode first and tests before code.

**Suggested `CLAUDE.md`**

```markdown
# BuildBuddy

Fun Gradle plugin (Wrapped, Build Pet, Achievements, opt-in What's New)
+ Android Studio plugin that installs it for all projects via an init script
+ optional desktop companion where the pet roams the whole screen.
Full plan: docs/PLAN.md
Pet spec: docs/prototype/pets.html (finalized; open it in a browser)

## Architecture rules
- core-* modules: pure Kotlin. Never import org.gradle.*, com.android.*,
  com.intellij.*, java.awt.*, androidx.compose.* or Skia.
- Hosts (gradle-plugin, studio-plugin, companion-app) contain no feature logic.
- core-pet draws only through PetCanvas. New host = new adapter, not new pet code.
- Only gradle-plugin writes builds-*.jsonl, state.json and live.json.
  The pet host writes ui-state.json. studio-plugin writes config.json.
- No third-party runtime deps in core-* or gradle-plugin.
- Inject Clock (and Random for core-pet) everywhere time or chance matters.

## Pet rules
- The prototype is the spec: port shapes, constants and timings as they are.
  Don't redesign pets or homes; ask before changing anything visible.
- Port first, tidy second, with golden-image tests guarding the look.
- Simulation on a fixed 60 Hz step, separate from drawing.
- Stop drawing when hidden; stay under 2% of one CPU core while animating.
- Overlays pass clicks through except over the pet, its home or a bubble.

## Safety rules
- BuildBuddy must never fail a build: wrap every entry point, log at info.
- Must pass with --configuration-cache.
- Tests never touch the real ~/.gradle or ~/.buildbuddy:
  always set GRADLE_USER_HOME and BUILDBUDDY_HOME to a temp dir.
- What's New does nothing unless buildbuddy.whatsNew=true.

## Commands (Windows)
- Build + tests:      gradlew.bat check
- Gradle plugin FT:   gradlew.bat :gradle-plugin:functionalTest
- Pet lab:            gradlew.bat :core-pet:runPetLab
- Run IDE sandbox:    gradlew.bat :studio-plugin:runIde
- Run companion:      gradlew.bat :companion-app:run

## Workflow
- Work only on the current phase in docs/PLAN.md.
- Write tests first, then code. Run check before saying a task is done.
- Record non-obvious decisions in docs/decisions.md.
```

**How to run each phase**

1. Export this doc as Markdown into the repo as `docs/PLAN.md`.
2. Start a session in plan mode: "Read docs/PLAN.md and CLAUDE.md. Plan phase 2 only. List files you will create and the tests you will write. Don't write code yet."
3. Review and adjust the plan, then let it implement.
4. Check the phase's "Done when" yourself (for example, build a real project and look at `builds-2026.jsonl`), then tick the boxes and commit.
5. Start a fresh session for the next phase so the context stays focused.

**Prompts that work well for this project**

- "Add the achievement Lunch Break: a build started between 12:00 and 13:00. One file in the catalogue plus a unit test for both outcomes. Don't touch other modules."
- "Run the functional tests with --configuration-cache twice and fix anything that fails on the second (cache hit) run."
- "Review gradle-plugin against the rules in CLAUDE.md and list any violations before changing anything."

**Where to stay hands-on yourself**

The init script, the root-build check, and the AGP `onVariants` wiring are where your Gradle and AGP experience matters most. Review those diffs line by line, and compare the pet lab against the prototype by eye after every pet port. Let Claude Code move faster on the core engines, Wrapped rendering and IDE settings UI.
