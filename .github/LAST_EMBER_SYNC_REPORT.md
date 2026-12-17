### 🚨 Upstream Ember Updates Detected

New functional logic is available from `zebfross/watch-on-vseebox-tv`.

#### Upstream Commits:
```text
1971c5b 0.1.55
81fda15 Watch a show at its next episode from the TV app
ec6005b Play on TV: tune live channels in Heat Live (0.1.54)
16d3f21 Live tuning: include Backup by Heat
767cba8 0.1.53
```

#### Functional Files Needing Review:
```text
app/build.gradle.kts
app/src/main/java/app/ember/tv/MainActivity.kt
app/src/main/java/app/ember/tv/launch/LiveLauncher.kt
app/src/main/java/app/ember/tv/launch/LiveTuner.kt
app/src/main/java/app/ember/tv/launch/PlayListener.kt
app/src/main/java/app/ember/tv/ui/title/TitlePage.kt
```

---

### 🤖 Google AI Studio UI-Locked Prompt
Copy and paste the prompt below into Google AI Studio (Build Mode) connected to `c00kiem0nster74/vseetrakr-v6`:

```text
Act as a senior Android TV Kotlin developer. Refactor the backend logic in vSeeTrakr to incorporate the following functional changes from upstream target (1971c5bbcf4a6faa84451e0fed021c72f6756809).

STRICT UI GUARDRAIL: Do NOT modify any files ending in Screen.kt, Overlay.kt, Theme.kt, Type.kt, or EmberAppRoot.kt. Preserve all custom layout structures, poster sizing, D-pad focus states, and color definitions.

Files to process:
app/build.gradle.kts
app/src/main/java/app/ember/tv/MainActivity.kt
app/src/main/java/app/ember/tv/launch/LiveLauncher.kt
app/src/main/java/app/ember/tv/launch/LiveTuner.kt
app/src/main/java/app/ember/tv/launch/PlayListener.kt
app/src/main/java/app/ember/tv/ui/title/TitlePage.kt
```
