# Contributing

Thank you for helping. All changes come in as **pull requests**, and the owner reviews every one before it is merged. Nobody pushes to `main` directly.

## Before you start
- For anything bigger than a small repair, open an issue first, so that no work is lost.
- Read [docs/SPEC.md](docs/SPEC.md) (what Radar must do) and [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) (how the parts fit).

## Rules for this project
- **Honest states.** Never show a guess, an old picture or a made-up result. No text may say "clear", "safe" or "free".
- **The reversing view comes first.** After another app has taken a camera, nothing opens again without a tap.
- **No internet permission**, also none that a library brings; the build checks it. No tracking, and no saved pictures.
- Java 17, no Kotlin, no new dependencies without an issue. Files below about 600 lines. The app starts at Android 8.0 (API 26).
- Texts for users go into the string resources, in plain English. Limits go into `Thresholds.java`.
- No AGPL code, no data for non-commercial use only, and no code that you may not give under the Apache License 2.0.
- No pictures of people or number plates, and no names, keys or local paths, in the repository.

## A good pull request
1. One subject, with a short text: what changes and why.
2. Tests for each new rule. Existing tests are not weakened to make a change pass.
3. `./gradlew testDebugUnitTest :radar-app:assembleRelease` succeeds.
4. Say what you tried on a real device: player, Android version, cameras. "Not tried" is a fine answer; a wrong one is not.

By sending a pull request you agree that your contribution is under the [Apache License 2.0](LICENSE), as its section 5 says.
