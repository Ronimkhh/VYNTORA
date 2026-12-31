# UI Port Report — AbsentMotion UI → AI Motion (single-shell)

Date: 2026-12-26 (updated 2026-12-30: real AI editing enabled)
Scope: UI, UI navigation and non-effect UI behaviour only. Effects, renderer, effect presets,
shaders, LUTs, native engine code and export pipeline were **not** copied from SOURCE. SOURCE
(`AbsentMotion-main/`) and `Effects/` were left untouched; only TARGET (`AI Motion/`) was edited.

> **Build status:** no local JDK / Gradle / Android SDK / kotlinc exists on this device (standing
> rule: do not install them on the phone), so no Gradle build or test run could be executed here.
> Static verification (import/symbol resolution, bracket balance, named-argument matching, icon /
> palette / viewModel member checks, forbidden-call grep) passed. Push `AI Motion/` to GitHub so
> `.github/workflows/build.yml` runs `assembleDebug` + `testDebugUnitTest` on JDK 21.
> **No CI run has happened yet — build/test success is not claimed.**

---

## 1. SOURCE → TARGET file port table

SOURCE root: `AbsentMotion-main/AbsentMotion-main/shared/kotlin/app/absentmotion/`
TARGET root: `AI Motion/app/src/main/java/com/example/`

SOURCE is Kotlin Multiplatform Compose built on `XmlNode`, Skia and a native engine, so files were
ported as Compose-native rewrites against TARGET's own `ProjectDocument` / `LayerNode` /
`EffectCatalog` / `KeyframeEvaluator` / `ProjectRenderer`, not copied line-for-line. Icon files are
the only verbatim geometry ports.

| SOURCE file / group | TARGET file | Ported content | Notes |
|---|---|---|---|
| `ui/theme/Themes.kt`, `UiFont.kt`, `Am.kt`, `Motion.kt` | `ui/theme/Color.kt`, `Theme.kt`, `Type.kt` | Strict token palette (`#17191D`, `#22252B`, `#282C33`, `#30343B`, `#343941`, `#F3F4F6`/`#A1A6B0`/`#737B87`, `#91A9C9`/`#A7BAD4`/`#303B49`, `#383D46`, success `#7FA995`, warning `#D0AE78`, error `#C98282`), single dark `MaterialTheme`, Inter UI scale + platform monospace timecodes, motion speed local, `LocalReduceMotion` | Multi-palette/theme switching removed (fixed Studio Dark); legacy `AiMotionColors` field names kept as strict-token aliases so existing editor code compiles unchanged |
| `ui/onboarding/Onboarding.kt` | `ui/screens/OnboardingScreen.kt` | 3-page onboarding + `AppMark` | File retained but **not routed at launch** (single-shell launches straight into the Editor) |
| `ui/home/SettingsPage.kt`, `SettingsDrawer.kt` | `ui/screens/SettingsScreen.kt` | Category-list Settings + 9 focused sub-screens (Appearance, AI Provider, AI Agent, Editor, Storage & Performance, Privacy & Permissions, Capabilities, MCP & Skills, About) | Rewritten for Prompt 4; every sub-screen uses the shared studio kit and the shell keeps the bottom nav visible with Settings active |
| `ui/home/HomeScreen.kt`, `HomeIcons.kt`, `NewProjectSheet.kt` | `ui/screens/HomeScreen.kt` | Prompt 3 dashboard: wordmark + Home, New Project (existing `CreateProjectSheet`), Import Media, Continue Editing hero, Recent Projects (up to 4, See all → Projects tab, overflow Open/Pin/Rename/Duplicate/Details/Share/Delete), Quick Start previews (Kinetic Title, Social Reel, Promo Story), loading skeleton, error + Retry, empty state | Uses real `ProjectSummary` data only; Quick Start cards show an honest "UI preview only" toast and create no fake project |
| — (new for shell) | `ui/screens/ProjectsScreen.kt`, `ui/screens/ProjectUi.kt`, `ui/screens/AssetsScreen.kt`, `ui/screens/EditorEmptyScreen.kt` | Projects tab (search, All/Pinned/Recent filter chips, sort menu, adaptive grid, import project file, shared dialogs), shared project preview box/menus/dialogs, honest Assets placeholder, Editor empty state | `AssetsScreen` explains assets live inside projects instead of inventing a global list |
| `ui/home/AboutScreen.kt`, `WhatsNew.kt`, help content, `ui/tutorial/Tour.kt` copy | `ui/screens/AboutHelpScreens.kt` | About, Help accordion topics, Tutorial step reader, What's new cards, `InfoPage`/`InfoScreenHost` overlay | Full SOURCE interactive highlight tour engine was not ported; content adapted honestly |
| — (new for shell) | `ui/components/StudioComponents.kt` | Strict-palette kit: `studioClickable`, `StudioDivider`, `StudioCard`, `StudioButton` (+ styles), `StudioIconButton`, `StudioTextField` (with `visualTransformation` for masked keys), `StudioSlider`, `StudioSwitch`, `StudioChip`, `StudioSegmentedControl`, `StudioSectionTitle`, `StudioBadge`, `StudioEmptyState`, `StudioTopBar`, `StudioProgressBar`, `StudioDialog`, `StudioBottomSheet` (14 dp top corners), `StudioDropdownMenu`/`StudioMenuItem`, `StudioToast`, `StudioScreenBackground` | Compose BOM 2024.09.00 / Material3 1.3.0-compatible APIs only |
| — (new for shell) | `ui/components/AppBottomNav.kt`, `ui/icons/AppNavIcons.kt`, `model/UiModels.kt` | Single 5-tab bottom navigation (Home, Projects, AI Studio, Assets, Settings; 56 dp + system inset, `#17191D`, 1 dp `#30343B` top divider, 21 dp icon + 10 sp label, active `#91A9C9` on `#303B49` subtle indicator, inactive `#A1A6B0`), nav/settings line icons, route + placeholder preference models | Bottom nav is rendered only by the shell; screens never draw their own |
| `ui/agent/**` (six views, history, settings) | `ui/screens/AiStudioScreen.kt` | Immersive AI Studio route: main chat workspace, Plan & Confirmation, Live Execution & Progress, Project Understanding & Context, Generated Result & Review, AI Settings & Capabilities; history sheet (new/select/pin/rename/delete local sessions) | **Real AI editing** using TARGET `AiAgentOrchestrator` + `ProviderClients` + `AiPatchValidator`: Build sends prompts to the selected provider, validates the returned JSON patch and commits atomically; Plan returns a read-only plan with **Apply as Build**; live steps, cancel, retry, AI version revert and AI history list. Consent and project-structure permissions gate sending. |
| `ui/agent/settings/**` (behaviour, permissions, capabilities, skills/MCP) | `ui/screens/AiSharedPanels.kt` | Shared `AiAgentSettingsPanel` (Editing Behaviour, Confirmation Behaviour, Processing Preferences incl. cloud notice/consent, Project Access & Context Permissions, History & Activity, Capability Information), `ContextPermissionsCard`, `IntegrationsPanel` (Skills + MCP), settings rows/banners | Reused by both AI Studio ⚙ AI Settings & Capabilities and Settings → AI Agent. Cloud consent, default build mode/effort, tool permissions and keep-history are wired to the agent; project structure and selection/playhead are wired to requests; preview frames/media/attachments are disabled and labelled not sent. GitHub skill fetch and MCP initialize probe are real; live MCP tool calls are not executed yet. |
| `ui/editor/ChromeIcons.kt` | `ui/icons/ChromeIcons.kt` | Icon `ImageVector` geometry | Apache-2.0 header added |
| `ui/home/HomeIcons.kt` | `ui/icons/HomeIcons.kt` | Icon geometry | Same |
| `ui/editor/PanelIcons.kt` | `ui/icons/PanelIcons.kt` | Icon geometry | Same |
| `ui/editor/SelectionIcons.kt` | `ui/icons/SelectionIcons.kt` | Icon geometry | Same |
| `ui/editor/TextIcons.kt` | `ui/icons/TextIcons.kt` | Icon geometry | Same |
| `ui/editor/DrawingIcons.kt` | `ui/icons/DrawingIcons.kt` | Icon geometry | Same |
| `ui/editor/AudioIcons.kt` | `ui/icons/AudioIcons.kt` | Icon geometry | Same |
| `ui/editor/effects/EffectIcons.kt` | `ui/icons/EffectIcons.kt` | Icon geometry | Same |
| `ui/export/ExportIcons.kt` | `ui/icons/ExportIcons.kt` | Icon geometry | Same |
| `ui/camera/CameraIcons.kt` | `ui/icons/CameraIcons.kt` | Icon geometry | Camera capture UI itself excluded |
| `ui/editor/TimelineIcons.kt` | `ui/icons/TimelineIcons.kt` | Eye/lock/timing icon geometry | White-tinted stroke `ImageVector`s without SOURCE `Am` dependency |
| `ui/editor/MediaIcons.kt` | `ui/icons/MediaIcons.kt` | Grid/album/play Canvas icon primitives | Re-authored without `Am` dependency |
| `ui/editor/EditorScreen.kt`, top bar / play bar / preview / add sheet | `ui/screens/editor/EditorScreen.kt` | Existing TARGET editor preserved: top bar, preview canvas, transport, layer overflow, add-layer sheet, layers manager, project settings, text dialog, vector drawing overlay. Added **8-item `EditorToolDock`** (Add, Effects, Shapes, Text, Audio, Media, AI, More) directly above the shell bottom nav; More sheet exposes Layers / Project settings / Export MP4 / safe-frame guides | AI dock item opens the same pushed AI Studio route as the bottom-nav tab. `AlightTimelineWorkspace` signature unchanged (tests call it directly) |
| `ui/editor/Timeline.kt`, `PlayBar.kt`, `Reorder.kt`, `HandleHit.kt` | `ui/screens/editor/TimelinePanel.kt` | Timeline clips, ruler, playhead, layer gutter, trim handles, keyframe diamonds, layer reorder | Restyled to strict palette + card surfaces + 3 dp layer identity bar; TARGET engine behaviour unchanged |
| `ui/editor/effects/EffectBrowser.kt`, `EffectPages.kt`, `AddedEffectDialogs.kt`, `panels/EffectsPanel.kt`, `panels/EffectSettings.kt` | `ui/screens/editor/EffectsPanels.kt` | Effects stack, add-effect library overlay, categories, search, favourites/recent, parameter controls | Catalog-driven against TARGET `EffectCatalog`; no SOURCE effect definitions, presets or thumbnails copied |
| `ui/editor/panels/{MoveTransformPanel,...}.kt` | `ui/screens/editor/ToolPanels.kt`, `ContextualLayerPanel.kt`, `ColorPickerComponents.kt` | Move & transform, colour/fill, gradient, border & shadow, blending/opacity, edit shape, curve editor/easing, audio, speed/timing, layer presets | Existing TARGET panels retained; preset swatches remapped to the five muted layer hues |
| `ui/export/ExportScreen.kt`, `ExportDone.kt` | `ui/screens/editor/ExportSheet.kt` | Export sheet: quality/range/audio, progress, outcome states | Uses TARGET `ExportConfig` / `Mp4Exporter` only |
| SOURCE app shell / navigation | `MainActivity.kt` | Single-shell composition: outer `Column` with routed content + one `AppBottomNav` directly below. Launch in Editor (most recent project or Editor empty state), 5-tab routing, immersive AI Studio overlay route, Settings internal back stack, IME-driven nav hide/restore, `SaveableStateHolder` per destination, full-screen Info pages overlay, global toast | Old onboarding gate, old Home default and old floating AI bubble/FAB wiring removed |

---

## 2. Excluded SOURCE effects and modules (with reasons)

**No SOURCE effect implementation was copied.** TARGET `engine/effects/`,
`engine/EffectKernels*` and `resources/effects_catalog.json` remain the sole effect engine.

| Excluded SOURCE area | Reason |
|---|---|
| `shared/kotlin/app/absentmotion/effects/**`, `engine/**`, `export/**` | Effect definitions/math, render pipeline, GPU/media internals and export pipeline — TARGET engine already owns these |
| `shared/cpp/**` (incl. `deepfilter`), any GLSL/shaders, filters, LUTs | Native/GPU effect rendering internals — explicitly excluded |
| `shared/assets/effects/**` (definitions, i18n, thumbnails), `effect-packs/**`, `effect-packs.json`, `presets/**`, `third_party/**` | SOURCE effect presets, thumbnails, packs and bundled third-party effect code/assets — replaced by TARGET `EffectCatalog` |
| `ui/editor/effects/{AiBrowser,AiMarkRow,EnhanceCompare,MediaLooks}.kt` | AI-driven effect tools/looks — not ported; AI Studio here is a local UI preview only |
| `ui/editor/{AudioEffectsPanel,BeatLinkSheet,LoopSheet,RecordSheet,VoiceSheet,CaptionsSheet,FaceEditor,CropOverlay,...}` | Depend on excluded audio/capture/beat/face/tracking engine features |
| 3D/camera/bones/advanced-engine panels (`CameraPanel`, `ModelPanel`, `PathPins`, etc.) | Need engine capabilities outside TARGET's effect engine; TARGET panels cover core transform/fill/stroke/shadow/blend/effects/shape/easing/audio/speed/presets |
| `ui/camera/**`, camera capture / media-browser backends | Outside scope; media import uses Android Photo Picker |
| `ui/home/{CommunityTab,TemplatesTab,ToolsTab,ToolKit,...}` | Community network, template, user-JS tool backends — excluded; Home Quick Start cards are UI-only previews |
| `ui/home/{DeviceSend,BackupUi,CrashLogsUi,UpdateCheck,InstallSite,ReportSheet,...}` | Device send/QR, backup, crash/update/network flows — excluded |
| Standalone media tools (`CompressScreen`, `GifScreen`, `TrimScreen`, `ThemeMaker`, etc.) | Need excluded native/network backends; custom theming conflicts with strict palette |
| `ui/adaptive/**`, `ui/editor/desk/**`, `Desk*`, `WideHome.kt`, `DeskHome.kt` | Desktop/wide adaptive layouts not applicable to TARGET phone UI |
| SOURCE preset/element packs beyond TARGET saved elements; SOURCE appId/package/branding/icon/Kotlin/Gradle/native setup | Must keep TARGET identity and stack |
| Interactive highlight tour overlay engine (`ui/tutorial/*` host, sample-media actions) | Tied to SOURCE tour host/practice project; tutorial content ported as a step reader |

---

## 3. Single-shell behaviour delivered

### One shell, one bottom nav
- Exactly five items, in order: **Home, Projects, AI Studio, Assets, Settings** (`AppBottomTab`).
- Rendered once by `MainActivity` (`AppBottomNav`) below the routed content. No screen draws its own
  nav; no floating 3-button window, bubble or FAB exists anywhere.
- Style: `#17191D` background, 1 dp `#30343B` top divider, 56 dp row + navigation-bar inset, 21 dp
  line icon + 10 sp label, active `#91A9C9` on `#303B49` subtle indicator, inactive `#A1A6B0`.
  No badges, gradients or oversized pills.
- Visibility: shown on Home, Projects, Assets, Settings and Editor; hidden on the whole AI Studio
  route (all six views and AI Studio-opened settings); hidden while the IME is visible and restored
  when it closes (`WindowInsets.ime`).
- While inside the Editor, the **Projects** tab is active (per shell spec). Tapping Projects opens
  the Projects list; opening a project / Continue Editing returns to the Editor.

### Launch & back behaviour
- `AppViewModel` starts in `AppMode.EDITOR`; init refreshes local projects and opens the most
  recent (`lastOpenedAtMs`) one if available; otherwise the Editor empty state appears with a
  primary **New project** action, **Open projects**, and **Import project file**.
- Switching tabs stops playback and flushes the active project; project/playhead/selection/undo/
  redo/unsaved state live in `AppViewModel`/`ProjectRepository` and survive tab switches. The
  shell wraps destinations in `rememberSaveableStateHolder`, so saveable UI state such as timeline
  and list scroll positions is restored after visiting another tab.
- Back from Home/Projects/Assets returns to the Editor (`handleTabBack()`); Back inside Settings
  pops the Settings sub-screen stack first, then returns to the Editor. Inside the Editor the
  existing BackHandler chain is kept (overlays → tool → selection → layer → `onExitEditor()`).
- AI Studio has a single pushed stack: sub-view → previous AI Studio view → main → origin screen.
  Top-left Back and system Back call the same `aiStudioBack()`. Origin is recorded at open time and
  can be Editor, Home, Projects, Assets or Settings — it is never hardcoded to Home. Returning
  restores the origin screen and its bottom nav.
- Shared settings follow the route group: AI Studio → gear pushes `AiStudioView.SETTINGS` (nav
  hidden, Back stays inside AI Studio); Settings → AI Agent pushes `SettingsRoute.AI_AGENT` (nav
  visible, Back returns to Settings list).

### AI Studio (real AI editing, all six views)
- Reached from the Editor tool dock **AI** button and the **AI Studio** bottom-nav tab via the same
  `openAiStudio()` route, carrying current project/selection/playhead context in the context strip.
- Views: main chat workspace (welcome card, prompt ideas, composer, live job card, workspace views),
  Plan & Confirmation, Live Execution & Progress, Project Understanding & Context (reads real local
  project/layer/playhead state + `ContextPermissionsCard`), Generated Result & Review (latest result
  + AI versions with Revert), and AI Settings & Capabilities (AI Provider shortcut card,
  Agent & capabilities tab = shared `AiAgentSettingsPanel`; Skills & MCP tab = shared
  `IntegrationsPanel`). Workspace view cards remain reachable whether or not the chat has messages.
- **Composer** sits above the keyboard/safe area with no bottom navigation beneath it. Mode chips
  Build/Plan and Effort Low/Medium/High map to `AgentBuildMode` / `AgentEffortLevel`; send calls
  `viewModel.sendChatPrompt(text)` for real; while a job runs, the composer shows a Cancel button
  and the live job card shows phase + steps. Inline strips let the user turn on cloud-processing
  consent, fix project-structure permission, or jump to AI Provider settings when an API key is
  missing.
- **Real edit pipeline:** `sendChatPrompt` → `AiAgentOrchestrator.executePrompt` → provider call
  (Firebase AI Logic for built-in Gemini or direct HTTPS for Google API key / OpenAI / Claude /
  OpenAI-compatible endpoint) → JSON patch parsed and permission-checked → `AiPatchValidator` →
  `ProjectRepository.applyAiDraftAtomically` (atomic save, undo snapshot, `AiVersionEntry`) →
  preview and timeline reload. Failures and timeouts show their real error text with a Retry button.
- **Plan mode** asks the model for a plan with `operationsJson: "[]"` and does not modify the
  project; Plan & Confirmation shows the plan summary + steps and **Apply as Build** re-runs the same
  prompt in Build mode (no duplicate user bubble) and jumps to Live Execution & Progress.
- **Fast path:** `AiPromptClassifier` sends simple single-step prompts through a compact system
  prompt, compact project JSON, `gemini-3.5-flash-lite` + minimal thinking (built-in) or
  `temperature 0.1`, compact schema and low/no reasoning effort (external). Default effort is
  **Low** for speed. OpenAI reasoning models use `max_completion_tokens` + `reasoning_effort=low`
  on the fast path; Claude thinking budgets are sized so `max_tokens` always exceeds the budget.
- **Consent / permissions:** sending is blocked with a clear message unless “Allow cloud AI
  processing” is on; “Project structure” off blocks sending; “Selection and playhead” toggles
  whether selected layer + playhead time are included. “Keep local history” off stops new chats
  from being written to History. Preview frames, media analysis and attachments are disabled with
  “Not sent in this version” copy.
- **No fake success:** connection tests for built-in Gemini run a real minimal Firebase AI
  generation; external providers make a real `/models` request. Model fetching and MCP probes are
  real network calls whose result (success or error) is displayed; no placeholder “Connected”
  status is fabricated.

### Home, Projects, Assets
- Home implements Prompt 3: loading skeleton, error + Retry, clean empty state ("Your studio starts
  here." + New project + Import media), populated state with Continue Editing hero card, Recent
  Projects (up to 4 cards, See all → Projects tab, overflow actions), and three Quick Start preview
  cards. No fake projects, stats, hero ads or rainbow thumbnails; only real `ProjectSummary` data.
- Import Media opens the active project (or most recent / creates a blank project when none) and
  adds the picked media through the existing import flow.
- Projects tab adds search, All/Pinned/Recent filter chips, sort menu (recent/name/layers), adaptive
  grid, project-file import and the shared rename/duplicate/details/delete/share/pin flows.
- Assets tab is an honest placeholder: assets live inside projects; no invented library.

### Settings (Prompt 4)
Category list (icon, title, one-line description, chevron) opening focused sub-screens, back arrow
on each, bottom nav visible with Settings active:
1. **Appearance** — fixed Studio Dark (palette swatches, no light/alternate themes), Reduce motion
   toggle (drives `LocalReduceMotion`, which collapses/shortens shared UI animations), motion speed
   (existing editor pref), compact timeline rows placeholder.
2. **AI Provider** — provider dropdown, model dropdown, exact model ID field + "Use this model ID"
   (real selection with background capability analysis), masked API key with show/hide eye toggle +
   Save API key / Clear key (encrypted vault), optional custom endpoint + Save endpoint (disabled
   for built-in Gemini), connection status (Not tested / Testing… / Connected / Failed with the
   real message), **Test connection** (real minimal Gemini generation for built-in, real `GET
   /models` for API-key providers), **Fetch models** (real provider `/models` call updating the
   model list), and a built-in Gemini App Check note.
3. **AI Agent** — the same shared `AiAgentSettingsPanel` used by AI Studio's gear (Editing
   Behaviour incl. default build mode/effort applied when AI Studio opens and tool permissions
   enforced by the agent; Confirmation Behaviour with honest Build/Plan note; Processing
   Preferences with cloud notice, real consent gate, preview-frames marked not sent, and real
   keep-history toggle; Project Access & Context Permissions; History & Activity; Capability
   Information).
4. **Editor** — default aspect ratio, default frame rate, snapping default, autosave interval,
   timeline row density, default preview quality for new projects (labelled to distinguish it from
   playback quality).
5. **Storage & Performance** — playback preview quality Auto/720p/540p with 4 GB helper, proxy
   quality Auto/720p/540p, cache used/quota (256 MB) + Clear Cache with confirm dialog (deletes
   cache dir children only, never projects), available/total storage, read-only device summary
   (Android version, RAM, GLES tier, CPU cores).
6. **Privacy & Permissions** — device media access status read via `ContextCompat` (manifest
   declares no media permissions, so it reads "Not granted" and explains the system picker) +
   Open system app settings; cloud AI consent toggle shared with AI Agent; plain-language list of
   what would be sent; link to AI Agent for context permissions (no duplicate toggles); explicit
   "No silent uploads" copy.
7. **Capabilities** — device info, core feature support badges (Timeline editor / MP4 export /
   Media import / AI editing & cloud providers Available; MCP remote tools Partial; Voice input Not available),
   Coming Soon list (Expressions, Puppet / Mesh, Advanced 3D, Tracking & Rotoscoping, Optical Flow,
   Advanced Particles) with restrained "Coming Soon" pills and no enable controls.
8. **MCP & Skills** — skills/MCP management via shared `IntegrationsPanel`: local skill file
   import/remove, real GitHub raw-file skill fetch (`importSkillFromGitHub`), real MCP server save +
   initialize probe (`addAndTestMcpServer` with optional Authorization header), remove; live MCP
   tool invocation by the agent is labelled as not yet executed.
9. **About** — app mark, app name, version from `BuildConfig`, description, licences summary,
   Licences & credits / Help & gestures / Tutorial / What's new buttons opening the existing
   full-screen info pages.

---

## 4. TARGET files created / modified

### Created
- `THIRD_PARTY_NOTICES.md`, `UI_PORT_REPORT.md`
- `app/src/main/java/com/example/model/UiModels.kt`
- `app/src/main/java/com/example/ui/components/StudioComponents.kt`,
  `ui/components/AppBottomNav.kt`
- `app/src/main/java/com/example/ui/icons/AppNavIcons.kt` (new line icons) plus adapted icon files
  `AudioIcons.kt`, `CameraIcons.kt`, `ChromeIcons.kt`, `DrawingIcons.kt`, `EffectIcons.kt`,
  `ExportIcons.kt`, `HomeIcons.kt`, `MediaIcons.kt`, `PanelIcons.kt`, `SelectionIcons.kt`,
  `TextIcons.kt`, `TimelineIcons.kt` under `ui/icons/`
- `app/src/main/java/com/example/ui/screens/ProjectUi.kt`
- `app/src/main/java/com/example/ui/screens/EditorEmptyScreen.kt`
- `app/src/main/java/com/example/ui/screens/AiSharedPanels.kt`
- `app/src/main/java/com/example/ui/screens/AiStudioScreen.kt`
- `app/src/main/java/com/example/ui/screens/AssetsScreen.kt`
- `app/src/main/java/com/example/ui/screens/AboutHelpScreens.kt`
- `app/src/main/java/com/example/ui/screens/OnboardingScreen.kt` (retained, not routed at launch)

### Rewritten / replaced
- `app/src/main/java/com/example/MainActivity.kt` — single-shell composition, bottom nav, IME
  handling, AI Studio overlay route, Settings stack, info overlay host, toast, create-project sheet.
- `app/src/main/java/com/example/ui/screens/HomeScreen.kt` — Prompt 3 dashboard + shared
  `CreateProjectSheet`.
- `app/src/main/java/com/example/ui/screens/ProjectsScreen.kt` — new Projects tab (replacing the old
  `ProjectsScreen.kt`).
- `app/src/main/java/com/example/ui/screens/SettingsScreen.kt` — Prompt 4 category list + 9 focused
  screens.

### Modified
- `app/src/main/java/com/example/viewmodel/AppViewModel.kt` — `AppMode.ASSETS`, launch in
  `AppMode.EDITOR`, project loading/error/retry, auto-open most recent project, bottom-tab routing,
  back handling, Settings stack, AI Studio stack/origin, local placeholder prefs + local provider/
  MCP wrappers, `duplicateProject`, `importMediaFromHome`, `shareProject`, `createNewProject`.
- `app/src/main/java/com/example/data/ProjectRepository.kt` — `duplicateProject(projectId)`.
- `app/src/main/java/com/example/data/SettingsRepository.kt` — `updateProviderKeyLocal`,
  `updateProviderEndpointLocal` (no network).
- `app/src/main/java/com/example/ui/theme/Color.kt`, `Theme.kt`, `Type.kt` — strict palette, single
  theme, Inter + mono scale, `LocalReduceMotion` and `reduceMotion` theme parameter.
- `app/src/main/java/com/example/ui/components/AiMotionAnimations.kt` — respects
  `LocalReduceMotion` (`durationScaled`, `iosSpring`, `StaggeredReveal`).
- `app/src/main/java/com/example/ui/screens/editor/EditorScreen.kt` — added `onOpenAiStudio` and
  `bottomInsetHandledByShell` parameters, conditional navigation-bar inset, 8-item
  `EditorToolDock`, More sheet; earlier restyle/gesture work preserved.
- `app/src/main/java/com/example/ui/screens/editor/TimelinePanel.kt`, `EffectsPanels.kt`,
  `ContextualLayerPanel.kt`, `ColorPickerComponents.kt`, `ExportSheet.kt` — earlier strict-palette /
  icon restyle preserved; engine behaviour untouched.
- `app/src/main/res/values/colors.xml`, `themes.xml` — strict palette window/theme resources.
- `app/src/test/java/com/example/AiMotionCoreTest.kt` — theme assertion for the single strict
  palette.
- `.github/workflows/build.yml` — added `testDebugUnitTest` step after APK upload (JDK 21).
- `README.md` — updated for single-shell, real AI editing setup steps and tests.

### Deleted
- `app/src/main/java/com/example/ui/screens/AgentChatScreen.kt` (old TARGET AI chat; replaced by the
  new single-shell `AiStudioScreen` with real AI editing).
- `app/src/main/java/com/example/ui/components/FloatingAiBubble.kt` (old floating AI bubble; shell
  has no bubble/FAB).
- `app/src/main/res/font/newsreader.ttf` (unused serif; Inter-only typography).

### Dependencies added
- **None.** `app/build.gradle.kts` and `gradle/libs.versions.toml` are unchanged.

---

## 5. Effect-engine API signatures

The ported UI uses only the existing TARGET `EffectCatalog` API
(`all`, `recommended`, `byId`, `paramsFor`, `byCategory`, `search`) and existing
`ProjectRenderer.renderFrame(project, timeMs, width, height, fastPreview)` through
`AppViewModel`. No new effect-engine API was required or added.

Optional future hooks (proposed signatures only, **not implemented**), useful for real effect /
layer thumbnails in the effect browser and project cards:

```kotlin
// com.example.engine (or com.example.effects)
object EffectThumbnailRenderer {
    /** Render one effect on a small placeholder/base image for a catalog card thumbnail. */
    fun renderEffectThumbnail(
        effectId: String,
        params: Map<String, EffectParamValue> = emptyMap(),
        base: Bitmap? = null,
        widthPx: Int,
        heightPx: Int,
        timeMs: Long = 0L
    ): Bitmap?
}

// com.example.engine.ProjectRenderer
/** Render a single layer's isolated content at timeMs for timeline/layer thumbnails. */
fun renderLayerThumbnail(
    project: ProjectDocument,
    layerId: String,
    timeMs: Long,
    widthPx: Int,
    heightPx: Int
): Bitmap?
```

Optional metadata on `EffectDefinition` (catalog JSON, engine-owned):
`val thumbnailKey: String? = null`, `val iconKey: String? = null` — UI falls back to an icon glyph
when absent.

---

## 6. Build result and definition-of-done checklist

### Build / verification result
- Local Gradle build/tests: **not run** — no JDK, Gradle, Android SDK or kotlinc on this device.
- Static verification performed on final sources:
  - Bracket/paren/brace balance passed on all `app/src/main/java/**/*.kt`.
  - All `com.example.*` imports resolve to declarations (except generated `R`/`BuildConfig`).
  - Named arguments in new/modified UI files match project composable/function parameter names.
  - Every `viewModel.*` member referenced by the shell/screens exists on `AppViewModel`.
  - Icon-object members, `StudioPalette.*`, `AppText.*` references exist; no unknown enum entries.
  - Real-AI wiring verified by inspection: composer send calls `viewModel.sendChatPrompt`;
    Settings AI Provider calls `testProviderConnection` / `fetchProviderModels` /
    `selectProviderAndModelLocal` / `saveProviderKeyLocal` / `saveProviderEndpointLocal` in a
    coroutine with real success/error state; Skills & MCP calls `importSkillFromGitHub` /
    `addAndTestMcpServer`; built-in Gemini `testConnection` performs a real Firebase AI
    generation instead of returning a canned "Connected".
  - Strict palette preserved; new UI uses only `StudioPalette` tokens.
- GitHub Actions: **not yet run** (workflow updated to build debug APK then run
  `testDebugUnitTest`). Fix any compiler diagnostics reported by CI; no build success is claimed
  until that run is green.

### Definition of done
| Item | Status |
|---|---|
| SOURCE untouched, `Effects/` untouched | ✅ |
| No SOURCE effect implementation/shader/LUT/preset/native/export/appId/branding copied | ✅ |
| TARGET effect engine/catalog used for all effect UI | ✅ (`EffectCatalog`, `EffectsLibraryOverlay`, effect stack/params) |
| Strict palette + Inter/mono typography + single line-icon family (Apache 2.0 attribution) | ✅ (`THIRD_PARTY_NOTICES.md`, About credits) |
| One persistent 5-tab bottom nav (Home, Projects, AI Studio, Assets, Settings) with exact spec | ✅ |
| No floating 3-button window/bubble/FAB | ✅ (`FloatingAiBubble.kt`, `AgentChatScreen.kt` deleted) |
| Launch lands in Editor; resumes most recent project or shows Editor empty state with New project | ✅ |
| Editor inside shell: existing top bar, preview, transport, timeline, panels, sheets, 8-item tool dock + engine behaviour intact | ✅ |
| Switching tabs preserves project/playhead/undo/unsaved work (+ saveable scroll state) | ✅ |
| Bottom nav active mapping: Projects active in Editor; hidden on AI Studio + sub-views/settings; hides on keyboard | ✅ |
| Back from tabs returns to Editor; Settings sub-screens pop; Editor keeps existing back | ✅ |
| AI Studio route shared by dock AI button & nav tab, records origin (Editor/Home/Projects/Assets/Settings), same stack for arrow & system Back | ✅ |
| AI Studio all six views reachable + intact; composer sends real prompts; Plan/Apply as Build, live progress, cancel, retry, AI version revert; composer above keyboard/safe area; no nav beneath | ✅ |
| Shared AI Agent settings/capabilities reused in AI Studio gear and Settings → AI Agent (AI Studio nav hidden, Back stays in AI Studio; global Settings nav visible, Back returns to Settings) | ✅ |
| Skills & MCP preserved and functional (local import, GitHub skill fetch, MCP save + real initialize probe; live MCP tool calls not executed yet) | ✅ |
| Prompt 3 Home: wordmark + Home, New Project, Import Media, Continue Editing, Recent Projects, See all, overflow, Quick Start previews, loading/error/empty states, real data only | ✅ |
| Prompt 4 Settings: 9 categories in order, focused sub-screens, back arrow, nav visible with Settings active, all specified controls/helpers/honest placeholders | ✅ |
| Real AI editing wired (provider request → JSON patch → validator → atomic commit → undo/revert), consent-gated, no fake success | ✅ |
| Non-AI placeholder preferences labelled local/session-only; connection/model/MCP statuses reflect real requests | ✅ |
| TARGET files created/modified/deleted listed; API signatures & exclusions documented | ✅ (this report) |
| No new Gradle dependencies | ✅ |
| CI build + unit tests green | ⏳ requires push + GitHub Actions run |

### Pushing to CI
From `AI Motion/` root, with a git remote pointing at the target GitHub repository:

```bash
git init
git add -A
git commit -m "Single-shell UI: persistent 5-tab nav, Home, Projects, AI Studio preview, Settings"
git branch -M main
git remote add origin <your-repo-url>
git push -u origin main
```

Then open **Actions → Build Debug APK**. The workflow runs `assembleDebug` (JDK 21), uploads
`ai-motion-debug-apk`, then runs `testDebugUnitTest`; share any failing step log for fixes.
