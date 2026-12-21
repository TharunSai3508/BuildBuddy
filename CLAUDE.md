# BuildBuddy

Fun Gradle plugin (Wrapped, Build Pet, Achievements, opt-in What's New)
+ Android Studio plugin that installs it for all projects via an init script
+ optional desktop companion where the pet roams the whole screen.
Full plan: docs/PLAN.md
Pet spec: docs/prototype/pets.html (finalized; open it in a browser)
Decisions and their reasons: docs/decisions.md

## Architecture rules
- core-* modules: pure Kotlin. Never import org.gradle.*, com.android.*,
  com.intellij.*, java.awt.*, javax.swing.*, androidx.compose.* or Skia.
  The root `checkCorePurity` task fails the build if one slips in.
- Hosts (gradle-plugin, studio-plugin, companion-app) contain no feature logic.
- core-pet draws only through PetCanvas. New host = new adapter, not new pet code.
- Only gradle-plugin writes builds-*.jsonl, state.json and live.json.
  The pet host writes ui-state.json. studio-plugin writes config.json.
- No third-party runtime deps in core-* or gradle-plugin. The plugin jar is a fat
  jar of our own classes only; the Kotlin stdlib comes from Gradle.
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
- Must pass with --configuration-cache, cold and on a hit.
- Never read a file during Gradle's configuration phase. Gradle turns it into a
  configuration cache input, and our files change every build, so doing so would
  invalidate the user's configuration cache on every single build.
- Tests never touch the real ~/.gradle or ~/.buildbuddy:
  always set GRADLE_USER_HOME and BUILDBUDDY_HOME to a temp dir.
- What's New does nothing unless buildbuddy.whatsNew=true.

## Commands (Windows)
- Build + tests:      gradlew.bat check
- Gradle plugin FT:   gradlew.bat :gradle-plugin:functionalTest
- Pet lab:            gradlew.bat :render-java2d:runPetLab
- Pet reference PNGs: gradlew.bat :render-java2d:renderReferences
- Update pet goldens: gradlew.bat :core-pet:test -Dbuildbuddy.updateGolden=true
- Run IDE sandbox:    gradlew.bat :studio-plugin:runIde
- Build IDE plugin:   gradlew.bat :studio-plugin:buildPlugin

## Workflow
- Work only on the current phase in docs/PLAN.md.
- Write tests first, then code. Run check before saying a task is done.
- Record non-obvious decisions in docs/decisions.md.
