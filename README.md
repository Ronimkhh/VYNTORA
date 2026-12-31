# AI Motion

AI Motion is an Android motion-graphics and video editor with a single-palette studio interface in one app shell: a persistent 5-tab bottom navigation (Home, Projects, AI Studio, Assets, Settings), a timeline editor with layers, effects and MP4 export, and an AI Studio workspace that edits the open project using a real AI provider of your choice (Google Gemini API key, OpenAI, Claude or an OpenAI-compatible endpoint) with atomic validated edits, undo and AI-version revert.

## Features

- Layer-based editor for shapes, text, images, video, vectors, groups and cameras
- Timeline with keyframes, easing curves, markers / beat markers and layer parenting
- **177 bitmap effects** loaded from a category-wise JSON catalog (`app/src/main/resources/effects_catalog.json`), covering:
  - Blur (24)
  - Colour & Light (24)
  - Glow & Light (13)
  - Drawing & Edge (13)
  - Distortion / Warp (36)
  - Matte / Mask / Key (13)
  - Opacity / Visibility (7)
  - Procedural (27)
  - Repeat (9)
  - Text (10)
  - 3D (1)
- Runtime-resolved effect definitions, parameter metadata and defaults
- MP4 export pipeline
- Studio UI system ported from AbsentMotion (Apache 2.0): strict dark palette, Inter type scale, monospace timecodes and hand-drawn vector icons (see `THIRD_PARTY_NOTICES.md`)
- Local-first project workflow: launches straight into the Editor (most recent project or an Editor empty state), Home dashboard with Continue Editing / Recent Projects / Quick Start previews, Projects list with search/filter/sort, and category-based Settings (Appearance, AI Provider, AI Agent, Editor, Storage & Performance, Privacy & Permissions, Capabilities, MCP & Skills, About)
- AI Studio route with six views (chat workspace, Plan & Confirmation, Live Execution & Progress, Project Understanding & Context, Generated Result & Review, AI Settings & Capabilities) and shared AI Agent settings. **Build mode** sends your prompt to the selected provider, parses the returned JSON patch, validates it with `AiPatchValidator` and commits it atomically to the project; **Plan mode** returns a read-only plan you can apply as Build. Every AI edit keeps an undo snapshot and an AI version entry that can be reverted.
- Fast path for simple edits: a tiny system prompt, compact project JSON, low-latency model + minimal/low reasoning effort, and a single network request. Complex requests get the full motion-graphics prompt.
- Honest behaviour: real provider connection tests and model fetching, real skill GitHub fetch and MCP initialize probe (live MCP tool calls are not executed yet), explicit cloud-processing consent gate, and non-AI placeholders clearly labelled session-only

## Using AI editing (one-time setup)

1. Open **Settings → AI Provider**.
2. Pick a provider. **Google (API Key)**, **OpenAI** and **Claude** work with a normal API key; OpenAI-compatible services can use the OpenAI provider with a custom endpoint. Built-in Gemini uses Firebase AI Logic with App Check and needs a registered App Check debug token in debug builds (or verified reCAPTCHA setup in release).
3. Paste the API key and tap **Save API key**. Optionally tap **Test connection** and **Fetch models** (both make real requests), or type an exact model ID and tap **Use this model ID**.
4. Open **AI Studio** (dock AI button or bottom-nav tab). Toggle **Allow cloud AI processing** on in the composer or in AI Settings & Capabilities.
5. Keep **Mode: Build** and send a prompt such as "Add a pink circle in the center". The assistant edits the open project; use Undo in the Editor or **Revert last AI version** in Generated Result & Review if needed. Use **Plan** mode first if you want a review step.

Prompts are sent only when you tap send with consent enabled. Preview frames, media files and attachments are not uploaded.

## Project layout

```
app/src/main/java/com/example/
  effects/        Effect catalog (JSON loader), models, keyframes
  engine/         Renderer and core kernels
  engine/effects/ Generated implementations of the 177 Effects-pack kernels
  model/          Project, layer and effect data models
  ui/             Compose UI (single-shell nav, Home, Projects, AI Studio, Assets, Settings, editor)
  viewmodel/      App state and project mutations
app/src/main/resources/effects_catalog.json   Category-wise effect catalog
```

## Building the APK

The recommended way to build is GitHub Actions; no local Android SDK is required.

1. Push the repository to GitHub.
2. Open **Actions → Build Debug APK → Run workflow** (or simply push a commit).
3. After the run finishes:
   - Download `ai-motion-debug-apk` from the workflow run's **Artifacts** section, or
   - Open the rolling pre-release **`debug-latest`** on the repository's **Releases** page and download `app-debug.apk` directly in a browser.

The APK is signed with the repository's stable update key (`keystore/ai-motion-debug.p12`) and CI assigns an increasing `versionCode` (`100000 + run_number`), so each new download installs over the previous one as an update. Builds installed before this key was introduced were signed with an ephemeral runner key and need one uninstall before updates work. See `keystore/README.md` for the optional CI signing-secret override.

## Local build (optional)

Requirements: JDK 17+ and Android SDK Platform 36.

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
# APK: app/build/outputs/apk/debug/app-debug.apk
```

## Effect catalog format

`effects_catalog.json` is grouped by category and each effect contains its parameter definitions:

```json
{
  "version": 1,
  "categories": [
    {
      "id": "BLUR",
      "effects": [
        {
          "id": "gaussian_blur",
          "name": "Gaussian Blur",
          "category": "BLUR",
          "description": "Animated glow behind the subject",
          "params": [
            { "type": "float", "id": "strength", "label": "Strength", "min": 0.0, "max": 100.0, "default": 15.0, "unit": "px" }
          ]
        }
      ]
    }
  ]
}
```

Supported parameter types are `float`, `color`, `bool`, `enum` and `point`.
