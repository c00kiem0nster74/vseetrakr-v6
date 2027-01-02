### 🚨 Upstream Ember Updates Detected

New functional logic is available from `zebfross/watch-on-vseebox-tv`.

#### Upstream Commits:
```text
bb9aaa8 Autopilot: re-offer it after a restart, and don't decline for good
c598b4e 0.1.62
6d25d62 Heat VOD: wait out slow splashes when Usage access is blind
d933e12 0.1.61
08fa9d5 Play on TV: find Heat VOD left open, and open after the splash wait if blind
539d08d 0.1.60
8b3ce00 Autopilot: offer to turn it back on after an update
4f1a559 Home: keep the For you row when a filter is picked
5ca78bb 0.1.59
dcebade Play on TV / Heat VOD: recover a hung splash and stop trusting a dead autopilot
e7efd38 0.1.58
48b0049 Home: keep the For you row's place and focus; chips go up to search
40703ac 0.1.57
de28688 Home: keep focus targets attached; use Calendar before API 26
64f3f6c 0.1.56
a173a78 Dialogs: focus the first button once the dialog window has focus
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
app/src/main/java/app/ember/tv/data/Diagnostics.kt
app/src/main/java/app/ember/tv/launch/AutopilotSetup.kt
app/src/main/java/app/ember/tv/launch/HeatVodLaunchActivity.kt
app/src/main/java/app/ember/tv/launch/HeatVodReady.kt
app/src/main/java/app/ember/tv/launch/LiveLauncher.kt
app/src/main/java/app/ember/tv/launch/LiveTuner.kt
app/src/main/java/app/ember/tv/launch/PlayListener.kt
app/src/main/java/app/ember/tv/launch/WatchLauncher.kt
app/src/main/java/app/ember/tv/ui/account/AccountScreens.kt
app/src/main/java/app/ember/tv/ui/account/AutopilotPrompt.kt
app/src/main/java/app/ember/tv/ui/account/PlayOnTvPrompt.kt
app/src/main/java/app/ember/tv/ui/components/Dialogs.kt
app/src/main/java/app/ember/tv/ui/search/FilterBar.kt
app/src/main/java/app/ember/tv/ui/title/TitlePage.kt
```

---

### 🤖 Google AI Studio UI-Locked Prompt
Copy and paste the prompt below into Google AI Studio (Build Mode) connected to `c00kiem0nster74/vseetrakr-v6`:

```text
Act as a senior Android TV Kotlin developer. Refactor the backend logic in vSeeTrakr to incorporate the following functional changes from upstream target (bb9aaa8856e6f68cee09c94b9a5ef01f8061dd0f).

STRICT UI GUARDRAIL: Do NOT modify any files ending in Screen.kt, Overlay.kt, Theme.kt, Type.kt, or EmberAppRoot.kt. Preserve all custom layout structures, poster sizing, D-pad focus states, and color definitions.

Files to process:
app/build.gradle.kts
app/src/main/java/app/ember/tv/MainActivity.kt
app/src/main/java/app/ember/tv/data/Diagnostics.kt
app/src/main/java/app/ember/tv/launch/AutopilotSetup.kt
app/src/main/java/app/ember/tv/launch/HeatVodLaunchActivity.kt
app/src/main/java/app/ember/tv/launch/HeatVodReady.kt
app/src/main/java/app/ember/tv/launch/LiveLauncher.kt
app/src/main/java/app/ember/tv/launch/LiveTuner.kt
app/src/main/java/app/ember/tv/launch/PlayListener.kt
app/src/main/java/app/ember/tv/launch/WatchLauncher.kt
app/src/main/java/app/ember/tv/ui/account/AccountScreens.kt
app/src/main/java/app/ember/tv/ui/account/AutopilotPrompt.kt
app/src/main/java/app/ember/tv/ui/account/PlayOnTvPrompt.kt
app/src/main/java/app/ember/tv/ui/components/Dialogs.kt
app/src/main/java/app/ember/tv/ui/search/FilterBar.kt
app/src/main/java/app/ember/tv/ui/title/TitlePage.kt
```
