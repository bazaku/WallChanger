# Add CI and Dependency Hygiene Implementation Plan

**Goal:** Make the project’s passing checks reproducible on every change and
upgrade catalog dependencies deliberately instead of accumulating lint update
warnings.

**Current evidence:** There is no repository CI workflow. The local JVM suite
passes, but lint currently fails on an existing error and reports 57 warnings.
Lint also reports available updates for AGP, Compose, Room, Lifecycle,
Navigation, Glance, DocumentFile, and test libraries.

## CI file map

| File | Role |
|---|---|
| `.github/workflows/android.yml` | New pull-request/push workflow |
| `gradle/wrapper/` | Use the checked-in Gradle wrapper; do not install a second Gradle |
| `gradle.properties` | Only add CI-specific settings if required and documented |

## CI implementation steps

- [ ] Choose a supported JDK version for AGP 9.3.2 and pin it in CI. Avoid
  relying on the local Android Studio JBR/JDK 25 environment.
- [ ] Configure Android SDK packages required by compile/target SDK 37.
- [ ] Run `./gradlew test lint assembleDebug` on pull requests and pushes.
- [ ] Upload lint and test reports on failure.
- [ ] Add `connectedAndroidTest` only when the workflow provisions a reliable
  emulator; keep it separate from the fast JVM/lint job if necessary.
- [ ] Keep secrets, signing, and release publishing out of the validation job.

## Dependency update steps

- [ ] Fix the lint error before using lint as a required CI gate.
- [ ] Create a dependency-update branch/PR that changes only
  `gradle/libs.versions.toml` and necessary compatibility code.
- [ ] Upgrade foundational components in compatible batches: AGP/Kotlin/KSP,
  Compose, Room, Lifecycle/Activity, Navigation, Glance, and test libraries.
- [ ] Review release notes for Room migrations, Compose API changes, AGP/JDK
  requirements, and KSP compatibility before each batch.
- [ ] Run `./gradlew test lint assembleDebug` after every batch and inspect the
  generated APK/build reports.
- [ ] Remove obsolete template resources and address low-risk warnings in a
  separate cleanup change rather than hiding them with a broad baseline.

## Acceptance criteria

- A clean checkout can run the documented validation commands in CI.
- Pull requests fail on compilation, tests, or lint errors.
- Dependency upgrades are reviewable, tested, and catalog-based.
- No release signing credentials are required for ordinary validation.

