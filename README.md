# BuildBuddy

[![CI](https://github.com/TharunSai3508/BuildBuddy/actions/workflows/ci.yml/badge.svg)](https://github.com/TharunSai3508/BuildBuddy/actions/workflows/ci.yml)

A little fun for every Gradle build. BuildBuddy gives you a pet that lives in Android Studio
and reacts to your builds, unlockable achievements, a "Wrapped"-style report of the time you
spent waiting on Gradle, and an opt-in "What's new" dialog for your Android apps.

Install the Android Studio plugin once and it works in every Gradle project on the machine,
including builds you run from the terminal. No project changes are needed.

> **Status:** pre-release (0.1.0). Everything below is implemented, but the plugins are not on
> JetBrains Marketplace or the Gradle Plugin Portal yet; build them from source for now.

## Features

### Build Pet

A code-drawn cat, dog, panda or storm dragon walks along the bottom of the Terminal and Build
tool windows, with its own home in the corner.

- **Reacts to every build:** it hops with hearts on a success, gets fireworks when you fix a
  broken build, cries on a failure, and looks sick after five failures in a row.
- **Naps:** it goes home after five quiet minutes, or while a build runs much longer than usual,
  and comes out when the build ends.
- **Grows** with experience from Newborn to Legend (the dragon starts as an egg).
- **Can be played with:** its eyes follow the mouse, and you can click it, pick it up and throw it.
- **Optional desktop mode (Windows):** the pet leaves the IDE and roams the whole screen, walking
  the taskbar and jumping onto window title bars.

The overlay passes clicks through to the terminal everywhere except over the pet, its home or
its speech bubble.

### Achievements

Fourteen badges for build moments, such as Night Owl, Phoenix (green after five failures) and
Speed Demon (green in under ten seconds), plus a few hidden ones. Unlocks print in the console
and pop up as a notification in the IDE, even when earned from the terminal.

### Gradle Wrapped

A monthly or yearly report of your builds, styled after Spotify Wrapped: total time waited,
success rate, longest build, favourite hour, best green streak, cache savings, top projects and
your "build personality". It renders as a 1080 × 1350 card you can save as a PNG.

```
gradlew buildbuddyWrapped               # this month
gradlew buildbuddyWrapped -Pperiod=2026 # a whole year
```

It is also in Android Studio under **View → Tool Windows → BuildBuddy**.

### What's New (opt-in)

Generates a ready-to-use "What's new in this version" dialog for an Android app. It does nothing
unless you turn it on for a project:

```properties
# gradle.properties of the project
buildbuddy.whatsNew=true
```

Notes come from a `whatsnew.md` file in the app module (one bullet per line), or, if there is
none, from your `feat:` and `fix:` commit subjects since the last git tag. Then call this once
from your main Activity:

```java
BuildBuddyWhatsNew.showIfNew(this);
```

The dialog shows once per `versionCode` and uses only framework classes, so it adds no library
to your app. Commit subjects end up in the shipped APK, so prefer the curated `whatsnew.md`.

> The generated class only exists on machines where BuildBuddy is installed. Don't enable this
> for an app that CI or teammates build without BuildBuddy until the plugin is on the Gradle
> Plugin Portal.

## Install from source

Requirements: JDK 17 or newer to build; Android Studio Hedgehog (2023.1) or IntelliJ IDEA 2023.1
or newer; Gradle 8.1 or newer in your projects.

```
gradlew :studio-plugin:buildPlugin
```

Then in Android Studio: **Settings → Plugins → ⚙ → Install Plugin from Disk…** and pick the zip in
`studio-plugin/build/distributions/`.

On first start the plugin copies its Gradle plugin jar to `~/.buildbuddy/lib/` and writes an init
script to `~/.gradle/init.d/buildbuddy.gradle` (or under `GRADLE_USER_HOME`). A notification
tells you it did. Settings live under **Settings → Tools → BuildBuddy**.

Terminal-only users can install by hand: copy [`docs/buildbuddy.init.gradle`](docs/buildbuddy.init.gradle)
into `~/.gradle/init.d/`, build the jar with `gradlew :gradle-plugin:jar`, and point the script's
classpath at it.

## Privacy

Everything stays on your machine. BuildBuddy makes no network calls and has no telemetry.

Build records live in `~/.buildbuddy/` (override with `BUILDBUDDY_HOME`). They store no paths
(projects are identified by a hash) and no error messages (only the exception class name), since
messages often contain paths or secrets.

## Turning it off

BuildBuddy is designed never to fail or noticeably slow a build: every entry point catches its
own errors and logs them at info level. If you still want it off:

| To turn off | Do this |
| --- | --- |
| Everywhere | Untick **Enable BuildBuddy** in its settings, or delete `~/.gradle/init.d/buildbuddy.gradle` |
| For one shell or build | Set the environment variable `BUILDBUDDY_DISABLED=1` |
| For one project | Add `buildbuddy.enabled=false` to its `gradle.properties` |
| On CI | Nothing to do: it is off whenever `CI` is set |

Disabling or uninstalling the IDE plugin removes the init script.

## Project layout

Feature logic is pure Kotlin in `core-*` modules; the Gradle plugin, the IDE plugin and the
desktop companion are thin hosts around it. The `checkCorePurity` task fails the build if a core
module imports Gradle, IntelliJ, AWT or Compose types.

| Module | What it holds |
| --- | --- |
| `core-model` | Data types: build records, pet state, achievements, config |
| `core-engine` | Pet rules, achievement catalogue, Wrapped aggregation, What's New notes |
| `core-store` | Reading and writing `~/.buildbuddy/` with locking and atomic writes |
| `core-render` | Console lines, the Wrapped HTML card, the generated What's New source |
| `core-pet` | Pet simulation and vector drawing through the `PetCanvas` interface |
| `core-host` | State watching and pet session code shared by the IDE and the companion |
| `render-java2d` | `PetCanvas` for Java2D, plus the pet lab |
| `gradle-plugin` | The settings plugin applied to every build by the init script |
| `studio-plugin` | The Android Studio / IntelliJ plugin |
| `companion-app` | The Windows desktop companion |

The pet design is specified by an interactive prototype, [`docs/prototype/pets.html`](docs/prototype/pets.html);
open it in a browser. The plan is in [`docs/PLAN.md`](docs/PLAN.md) and the reasoning behind
non-obvious choices in [`docs/decisions.md`](docs/decisions.md).

## Development

| Task | Command |
| --- | --- |
| Build and run all tests | `gradlew check` |
| Gradle plugin functional tests | `gradlew :gradle-plugin:functionalTest` |
| Try the IDE plugin in a sandbox IDE | `gradlew :studio-plugin:runIde` |
| Build the IDE plugin zip | `gradlew :studio-plugin:buildPlugin` |
| Open the pet lab (every species, pose and stage) | `gradlew :render-java2d:runPetLab` |
| Render pet reference PNGs | `gradlew :render-java2d:renderReferences` |
| Update the pet golden records | `gradlew :core-pet:test -Dbuildbuddy.updateGolden=true` |

Tests never touch your real `~/.gradle` or `~/.buildbuddy`; they set `GRADLE_USER_HOME` and
`BUILDBUDDY_HOME` to temp folders. BuildBuddy must pass with `--configuration-cache`, on a cold
run and on a cache hit.

## Contributing

Open pull requests against the **`develop`** branch, not `main`. CI must pass and the maintainer
must approve before a pull request is merged. `develop` is merged into `main` for releases.

## License

Copyright 2026 TharunSai3508. Licensed under the [Apache License 2.0](LICENSE).
