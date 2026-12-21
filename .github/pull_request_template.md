<!-- Pull requests go to `develop`, not `main`. -->

## What and why

<!-- What does this change, and why? Link the issue if there is one (e.g. "Closes #12"). -->

## Type of change

- [ ] Bug fix
- [ ] New feature or achievement
- [ ] Pet look or behaviour (see the checklist below)
- [ ] Refactor or cleanup, no change in behaviour
- [ ] Docs, build or CI

## How it was tested

<!-- Tests you added, and anything you checked by hand (pet lab, runIde, a real project). -->

## Checklist

- [ ] `gradlew check` passes locally
- [ ] Tests are included for the change
- [ ] BuildBuddy still can't fail a build: new entry points catch their errors and log at info
- [ ] Works with `--configuration-cache` (cold and on a cache hit), and nothing reads a file during configuration
- [ ] No new third-party runtime dependency in `core-*` or `gradle-plugin`
- [ ] Non-obvious decisions are recorded in `docs/decisions.md`

**If this touches a pet or a home:**

- [ ] It still matches the prototype (`docs/prototype/pets.html`); screenshots from the pet lab are below
- [ ] Any golden record changes are intended and explained

## Screenshots

<!-- For anything visible: the pet, the Wrapped card, IDE settings. Delete if not relevant. -->
