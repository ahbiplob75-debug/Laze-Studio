# Kaze Studio — AI Story to Animated ASMR Video Studio

An Android (Kotlin + Jetpack Compose) studio that turns written stories or `.txt` scripts (Bengali, English, Japanese, Hindi, Spanish, French — up to 20 minutes) into hand-painted animated storyboards with layered procedural ASMR audio, voice narration, and direct on-device **MP4** & **SRT** export.

## Direct Download on Mobile
- After rendering in the **Produce** tab, Kaze Studio opens the **Exports** tab and saves verified files directly to:
  - **Gallery / Photos**: `Movies/KazeStudio/`
  - **Files / Downloads**: `Downloads/KazeStudio/`
- You can also use **Save As...** (Storage Access Framework) to pick any folder on any Android device with zero extra permissions, **Open** to play immediately, or **Share**.

## GitHub & APK Build
This repository is ready to push cleanly to GitHub:
- Keystores, `.env`, local caches, build folders, and debug logs are excluded in `.gitignore`.
- `.github/workflows/android-build.yml` automatically builds `app-debug.apk` on every push or manual workflow run and attaches it as a downloadable artifact (`kaze-studio-debug-apk`).
- Because `debug.keystore` is excluded from Git for security, the CI workflow automatically creates a temporary debug keystore inside the GitHub runner so builds never fail.

### Note on AI Features & Billing
- Story analysis uses **Firebase AI Logic** (`gemini-4-hydrogen` with automatic `gemini-3.5-flash-lite` fallback) — no client-side `GEMINI_API_KEY` is required.
- Runtime scene artwork generation (`gemini-nano-banana-2.1`) requires a Firebase Blaze plan.
- ASMR synthesis, TTS narration WAV rendering, MP4 (H.264/AAC) encoding, SRT generation, and direct downloads all run locally on your Android device.
