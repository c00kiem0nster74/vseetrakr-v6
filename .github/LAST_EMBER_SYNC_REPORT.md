### 🚨 Upstream Ember Updates Detected

New functional logic is available from `zebfross/watch-on-vseebox-tv`.

#### Upstream Commits:
```text
1f148a9 Autopilot setup: skip the settings stub, give the manual route
```

#### Functional Files Needing Review:
```text
README.md
app/src/main/AndroidManifest.xml
app/src/main/java/app/ember/tv/data/Diagnostics.kt
app/src/main/java/app/ember/tv/launch/AutopilotSetup.kt
app/src/main/java/app/ember/tv/launch/UltraAutopilot.kt
app/src/main/java/app/ember/tv/ui/Watch.kt
app/src/main/java/app/ember/tv/ui/account/AutopilotPrompt.kt
```

---

### 🤖 Google AI Studio UI-Locked Prompt
Copy and paste the prompt below into Google AI Studio (Build Mode) connected to `c00kiem0nster74/vseetrakr-v6`:

```text
Act as a senior Android TV Kotlin developer. Refactor the backend logic in vSeeTrakr to incorporate the following functional changes from upstream target (1f148a9d804791e4a5d7b6eaf5eea6ba8ee6b4dc).

STRICT UI GUARDRAIL: Do NOT modify any files ending in Screen.kt, Overlay.kt, Theme.kt, Type.kt, or EmberAppRoot.kt. Preserve all custom layout structures, poster sizing, D-pad focus states, and color definitions.

Files to process:
README.md
app/src/main/AndroidManifest.xml
app/src/main/java/app/ember/tv/data/Diagnostics.kt
app/src/main/java/app/ember/tv/launch/AutopilotSetup.kt
app/src/main/java/app/ember/tv/launch/UltraAutopilot.kt
app/src/main/java/app/ember/tv/ui/Watch.kt
app/src/main/java/app/ember/tv/ui/account/AutopilotPrompt.kt
```
