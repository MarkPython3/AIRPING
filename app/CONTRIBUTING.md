# Contributing to AirPing

Pick the issue for the phase you are working on. Branch from `develop` using a short name such as `feat/offline-messaging`. Keep `main` for demo-ready checkpoints and merge changes through pull requests.

Use Conventional Commits such as `feat: add verified peer chat`, `fix: reject malformed UTF-8` or `docs: record device test steps`. Link your PR to the issue and include the actual build, test and lint outcomes. Record physical two-phone direct and three-phone relay results separately. Update the issue when the PR merges or when physical verification remains open. Stack work on an unmerged dependency only when necessary and document when to retarget it to `develop`. Publish only to the authorized AirPing GitHub repository, which is public. Review the files and commit history for secrets, personal data and machine-specific settings before pushing.

Run these tasks before submitting.

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The Android CI workflow compiles, tests, lints and uploads a short-lived debug APK. Hosted jobs for pushes and pull requests run only when repository variable `AIRPING_ENABLE_HOSTED_CI` is set to `true`. Use manual dispatch or enable automatic jobs only after verifying that hosted usage fits a zero-overage budget. Local Gradle checks require no GitHub Actions minutes.
