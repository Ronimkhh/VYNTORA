# STACK_MAP — AbsentMotion 6.1.1 UI to AI Motion / VYNTORA

Phase: **Phase 1 only — documentation and mapping. No TARGET code, resources, Gradle files or workflows are changed by this phase.**

This document maps the SOURCE UI stack to the TARGET stack, names the package/import and resource rewrites, lists dependency and API gaps, defines the planned `ui/transplant/adapters/` boundaries, records the no-copy exclusions, and states acceptance criteria for the 5-tab single shell and its tab-switch geometry.

## 0. Sources and citation convention

| Short name | Root |
|---|---|
| SOURCE | `/storage/emulated/0/AI Motion/AbsentMotion-main/AbsentMotion-main/` (read-only; pinned in `SOURCE_PIN.md`) |
| TARGET | `/storage/emulated/0/AI Motion/AI Motion/` (GitHub `Ronimkhh/VYNTORA`, branch `main`, baseline commit `fef3939`) |

Citations use repo-relative paths with line numbers:

- Paths starting with `shared/kotlin/app/absentmotion/ui/` and `android/` are relative to SOURCE root.
- Paths starting with `app/src/main/java/com/example/`, plus `app/build.gradle.kts`, `gradle/libs.versions.toml`, `.github/workflows/build.yml` and `docs/`, are relative to TARGET root.

The SOURCE UI set is **221 shared UI files / 70,990 lines / 1,293 composables** plus **14 Android host UI files / 2,912 lines / 27 composables**; details and every file anchor are in `INVENTORY.md`.

## 1. Stack comparison

| Dimension | SOURCE (AbsentMotion 6.1.1) | TARGET (AI Motion / VYNTORA) | Transplant consequence |
|---|---|---|---|
| UI language | Kotlin + Jetpack Compose, shared Kotlin Multiplatform-ish UI sources consumed by the Android module (`android/build.gradle.kts:138-156`). | Kotlin + Jetpack Compose, single Android app module (`:app` in `settings.gradle.kts`). | Near-literal Composable transplant is possible after package/import rewrite and adapter replacement. |
| Android namespace | `app.absentmotion` (`android/build.gradle.kts:29`); application id `app.absentmotion` with test/tester variants (`:43`). | `com.example` (`app/build.gradle.kts:12`); applicationId `com.aistudio.aimotion.kxmpzq` (`:16`). | Keep TARGET ids. Never copy the SOURCE package, applicationId or variant ids. |
| Kotlin | `2.4.21` (`build.gradle.kts:2`, `:7`). | `2.4.21` (`gradle/libs.versions.toml` `kotlin`). | Same compiler version; language/API compatibility risk is low. |
| Android Gradle Plugin | `9.4.1` (`build.gradle.kts:6`). | `9.1.1` (`gradle/libs.versions.toml` `agp`). | TARGET stays on its pinned AGP unless a later change is justified and CI-verified. |
| Gradle wrapper | `9.8.2` (`gradle/wrapper/gradle-wrapper.properties:3`, checksum at `:4`). | `9.3.1` (`gradle/wrapper/gradle-wrapper.properties:3`). | Build scripts from SOURCE are not copied; only TARGET Gradle files are used. |
| Compose BOM | `2026.09.00` (`android/build.gradle.kts:255`). | `2024.09.00` (`gradle/libs.versions.toml` `composeBom`). | **Largest API gap.** Sources may call Compose APIs introduced after the TARGET BOM. Later phases must compile in CI and backport or bump the BOM deliberately. |
| Compose artifacts | `ui`, `foundation`, `material3` (`android/build.gradle.kts:256-258`). | `ui`, `ui-graphics`, `material3`, `material-icons-core`, `material-icons-extended`, `ui-tooling-preview` (`app/build.gradle.kts:84-89`). | Material3 is present in both; TARGET's Material icon dependencies are not a licence to replace hand-built SOURCE icons. |
| Activity Compose | `1.13.0` (`android/build.gradle.kts:259`). | `1.10.1` (`gradle/libs.versions.toml` `activityCompose`). | Version gap to validate with `BackHandler`, `enableEdgeToEdge` and `ComponentActivity` usage. |
| Java toolchain | Java `17` source/target (`android/build.gradle.kts:104-105`). | Java `11` source/target (`app/build.gradle.kts:49-50`); CI runs JDK 21 (`.github/workflows/build.yml:25-29`). | SOURCE Kotlin/Java 17-only syntax must not enter TARGET code; TARGET builds under Java 11 bytecode rules in CI. |
| compileSdk / targetSdk | compile/target `37` (`android/build.gradle.kts:39`, `:47`). | compileSdk `36` with `minorApiLevel = 1` (`app/build.gradle.kts:13`); targetSdk `36` (`:18`). | SOURCE calls to API 37-only platform APIs must be guarded or kept behind adapters. |
| minSdk | default `33` (`android/build.gradle.kts:46`); compat flavors `26` (`:123`, `:131`). | `24` (`app/build.gradle.kts:17`). | **Large runtime gap.** APIs, permissions, locale config and media behaviour from API 26-37 need guards or fallbacks for API 24-25. |
| Flavors | `foss` (default minSdk 33), `compat` (minSdk 26), `compat32` (minSdk 26, armeabi-v7a) (`android/build.gradle.kts:113-136`). | Single debug/release app, no product flavors (`app/build.gradle.kts:35-47`). | SOURCE flavor conditions and `BuildConfig.COMPATIBLE` logic do not carry over. |
| Native build | NDK `30.0.16248370` (`android/build.gradle.kts:40`); CMake `3.31.6` pointing at `shared/cpp/CMakeLists.txt` (`:58-63`); JNI/legacy packaging (`:31-33`); abi filters (`:118`, `:124`, `:132`). | No externalNativeBuild, NDK, CMake or native libs. | Entire SOURCE native stack is excluded. All rendering/export goes through TARGET Kotlin engine. |
| Source layout | Shared `shared/kotlin` added as Kotlin source dir and `shared/res` as res dir (`android/build.gradle.kts:138-143`); assets under `shared/assets` processed by `packLanguages` (`:159-212`, `:225-235`). | Single-module `app/src/main/java`, `app/src/main/res`, `app/src/main/assets` layout. | Destination paths mirror TARGET's module layout; no shared KMP directory is introduced. |
| App assembly | `settings.gradle.kts` root project `AbsentMotion`, includes `:app` at `android` (`settings.gradle.kts:14-16`). | Root project `AI Motion`, includes `:app` (`settings.gradle.kts`). | No settings or root build file copied from SOURCE. |
| Warning policy | All non-test Kotlin compile tasks set `allWarningsAsErrors = true` (`android/build.gradle.kts:237-239`). | No equivalent all-warnings-as-errors rule observed in `app/build.gradle.kts`. | SOURCE code may contain deprecation/warning signals that TARGET tolerates; do not suppress warnings silently when transplanting. |
| Animation / physics library | `org.dyn4j:dyn4j:5.0.2` (`android/build.gradle.kts:254`). | None. | Physics engine is non-UI logic and excluded. UI interaction effects must use Compose animation primitives in the motion adapter. |
| Camera | `camera-camera2:1.6.2`, `camera-view:1.6.2` (`android/build.gradle.kts:260-261`). | Catalog has CameraX `1.5.0` entries, but dependencies are commented out (`app/build.gradle.kts:80-83`). | Camera host UI is gated; see `CameraAdapter`. |
| Media / file helpers | `exifinterface:1.4.2`, `profileinstaller:1.4.0`, `zxing:core:3.5.4`, `brotli:dec:0.1.2` (`android/build.gradle.kts:262-265`). | No direct equivalents in `app/build.gradle.kts` dependencies. | Only add a dependency in a later phase if a retained UI feature needs it; no blind dependency copy. |
| Coroutines | core/android `1.9.0` (`android/build.gradle.kts:266-267`). | core/android `1.10.2` (`app/build.gradle.kts:112-113` via catalog). | Keep TARGET versions. |
| Data / networking | No Retrofit, OkHttp, Moshi, Room, Coil, DataStore, Firebase or Navigation Compose in SOURCE `android/build.gradle.kts:253-271`. | Retrofit `2.12.0`, converter-moshi, OkHttp/logging `4.10.0`, Moshi `1.15.2`, Coil `2.7.0`, DataStore `1.1.7`, Firebase BOM `35.1.0` with AI + AppCheck, lifecycle `2.8.7`, core-ktx `1.18.0` (`app/build.gradle.kts:76-133`, `gradle/libs.versions.toml`). | All TARGET data, network, AI and media-loading services stay TARGET-owned. SOURCE UI imports of `library`, `ai`, `media`, `platform` are redirected through adapters. |
| Optional catalog deps | n/a | Navigation Compose `2.8.9`, Room `2.7.0`, Accompanist permissions `0.37.3`, Play Services location `21.3.0`, CameraX `1.5.0`, Firebase Auth/Firestore, credentials, Google ID exist in `gradle/libs.versions.toml` but are commented out in `app/build.gradle.kts:78-118`. | Do not enable commented dependencies as part of a UI transplant unless the phase explicitly requires and tests them. |
| Tests | JUnit `4.13.2`, kxml2 `2.3.0`, org.json (`android/build.gradle.kts:268-270`). | JUnit4, Robolectric `4.16.1`, Compose UI test junit4, AndroidX test core/runner, coroutines test (`app/build.gradle.kts:119-131`); existing tests in `app/src/test/java/com/example/`. | TARGET test stack is the verification base. No local JDK/SDK/Gradle on the phone; builds/tests run in GitHub Actions. |
| CI | SOURCE workflows exist under SOURCE `.github/workflows`, not used by TARGET. | `.github/workflows/build.yml`: push/PR/manual triggers (`:3-6`), `contents: write` (`:8-9`), JDK 21 (`:25-29`), `./gradlew assembleDebug --stacktrace` (`:37-38`), artifact upload (`:40-46`), `./gradlew testDebugUnitTest --stacktrace` (`:48-49`), rolling `debug-latest` asset upload (`:52-68`). | Every push, including a docs-only push, triggers a CI build. Verification is CI-only from this phone. |

## 2. Package, import and resource mapping

### 2.1 SOURCE UI import footprint

SOURCE shared UI files import these TARGET-relevant packages (counts are import lines in the 221-file shared UI tree):

| SOURCE package imported by UI | Import lines | TARGET replacement route |
|---|---:|---|
| `app.absentmotion.editor.*` | 628 | Editor view state and intents through `EditorUiBridge`, backed by `AppViewModel`; no SOURCE `EditorState` types in UI code. |
| `app.absentmotion.model.*` | 510 | `com.example.model.*` UI view models / `ProjectModels.kt` / `AiPatchModels.kt`; SOURCE scene/layer/keyframe models are not copied. |
| `app.absentmotion.platform.*` | 307 | `PlatformAdapter` backed by Android and TARGET services. |
| `app.absentmotion.library.*` | 208 | `ProjectLibraryAdapter` over `data/ProjectRepository.kt:36`, `data/SettingsRepository.kt:26`, `data/KeyVault.kt:14`. |
| `app.absentmotion.export.*` | 175 | `ExportAdapter` over `engine/Mp4Exporter.kt:55`. |
| `app.absentmotion.ai.*` | 151 | `AiAdapter` over `ai/AiAgentOrchestrator.kt:113`, `ai/ProviderClients.kt:24`, `data/AiPatchValidator.kt:18`. |
| `app.absentmotion.tools.*` | 141 | TARGET-owned or feature-gated tool surfaces; SOURCE tool binaries and downloaders excluded. |
| `app.absentmotion.audio.*` | 90 | TARGET audio/export path through bridge; SOURCE DSP and audio models excluded. |
| `app.absentmotion.media.*` | 64 | TARGET media picker/Coil/ProjectRepository path through platform adapter. |
| `app.absentmotion.effects.*` | 60 | `EffectsAdapter` over `effects/EffectCatalog.kt:13` and `EffectCatalogModels.kt`. |
| `app.absentmotion.i18n.*` | 56 | `ResourceAdapter` and TARGET `com.example.R`. |
| `app.absentmotion.engine.*` | 23 | `ProjectRenderer` (`engine/ProjectRenderer.kt:50`) and `Mp4Exporter` behind adapters; no SOURCE `EngineThread`/`NativeEngine`. |
| `app.absentmotion.desk.*` | 15 | `AdaptiveAdapter`; desktop-only launcher/menu UI is excluded from Android transplant. |
| `app.absentmotion.globalState` | 14 | Replace with TARGET StateFlow/CompositionLocal/view model state; SOURCE global mutable state helpers are not copied. |
| `app.absentmotion.fonts.*` | 14 | `FontAdapter` over TARGET `ui/theme/Type.kt`. |
| `app.absentmotion.brushes.*` | 3 | TARGET drawing/rendering adapters; no SOURCE brush/engine code copied. |
| `app.absentmotion.R` | 157 | Rewrite to `com.example.R`; resource keys through `ResourceAdapter` and brand scrub. |

### 2.2 Package and destination map

| SOURCE area | SOURCE files / lines | Planned TARGET destination | Mapping rule |
|---|---:|---|---|
| `ui/*.kt` root (`AppDialog.kt`, `HoldName.kt`, `RiskDialog.kt`) | 3 / 337 | `com.example.ui.components` or `com.example.ui.screens.common` | Copy dialog chrome and geometry; bodies use TARGET strings and models. |
| `ui/adaptive/` | 2 / 134 | `com.example.ui.transplant.adaptive` | Keep width/height thresholds and `LocalWide`/`LocalTablet` observers; replace brand logo; no desktop launcher. |
| `ui/camera/` icon file | 1 / 27 | `com.example.ui.icons.camera` (or existing `ui/icons/CameraIcons.kt`) | Icon geometry only; host `CameraScreen` is gated by `CameraAdapter`. |
| `ui/editor/` direct | 78 / 25,040 | `com.example.ui.screens.editor` (phone + wide) | Copy layout/draw order/gesture geometry; replace `EditorState`, engine, export, AI, library and resource references through adapters. |
| `ui/editor/desk/` | 14 / 2,335 | `com.example.ui.screens.editor.desk` only for surfaces reused by `WideEditorBody`; others deferred or excluded | Desktop home/menu pieces (`DeskHome`, `DeskSheetHost`) are not part of the phone single shell. |
| `ui/editor/effects/` | 12 / 4,520 | `com.example.ui.screens.editor.effects` | Effect browser chrome copied as UI; data comes from TARGET `EffectCatalog`. No SOURCE effect packs/thumbnails. |
| `ui/editor/panels/` | 34 / 11,244 | `com.example.ui.screens.editor.panels` | Copy parameter panel layout and controls; bind to TARGET `EffectParamDef` and layer models. |
| `ui/export/` | 6 / 3,198 | `com.example.ui.screens.export` | Keep layout; wire only real TARGET export capabilities through `ExportAdapter`. Preset sharing is feature-gated on TARGET capability. |
| `ui/home/` | 55 / 19,818 | `com.example.ui.screens.home` plus top-level destination files in `com.example.ui.screens` | Home, projects, settings, themes, about/help, templates and community/tool chrome are mapped per surface. Community downloader/updater logic excluded; no brand marks or third-party social glyphs copied. |
| `ui/onboarding/` | 3 / 870 | `com.example.ui.screens.onboarding` | Keep step layout and motion; first-run persistence goes through TARGET `SettingsRepository`/`AppViewModel`. |
| `ui/tutorial/` | 8 / 2,094 | `com.example.ui.screens.tutorial` | Keep spotlight/coach-card UI; tutorial content is TARGET-authored and strings migrated or rewritten. |
| `ui/theme/` | 5 / 1,373 | `com.example.ui.transplant.tokens`, `com.example.ui.transplant.motion`, `com.example.ui.transplant.fonts` | Token and motion definitions are transplanted as data/code under Apache-2.0 attribution; TARGET `ui/theme` stays the integration surface. |
| `android/src/main/kotlin/app/absentmotion/ui/camera/CameraScreen.kt` | 1 / 574 | `com.example.ui.transplant.platform.camera` | Android-only host UI behind `CameraAdapter`; not brought in until camera dependency and permissions are added and wired. |
| `android/src/main/kotlin/app/absentmotion/ui/editor/EditorDrop.kt`, `android/src/main/kotlin/app/absentmotion/ui/editor/panels/EffectRuler.kt` | 2 / 366 | `com.example.ui.screens.editor` / platform drag-drop adapter | `EffectRuler` panel UI can port; drag-drop depends on TARGET input handling and is optional if unsupported. |
| `android/src/main/kotlin/app/absentmotion/ui/home/` (`DeviceSendPlatform.kt`, `HelpScreen.kt`, `HomeFileDrop.kt`, `ProjectQrPicture.kt`, `UnsupportedPhone.kt`, `UpdateDialog.kt`, `UpdateService.kt`, `UpdateVerify.kt`, `UpdatedReceiver.kt`, `Updater.kt`) | 10 / 1,890 | `com.example.ui.transplant.platform` and `com.example.ui.screens.home` only where the feature exists in TARGET | Updater/receiver/service code is excluded (no self-update). `HelpScreen` and `UnsupportedPhone` UI can be adapted to TARGET's own help/capability flows. Device-send/QR requires TARGET feature ownership; do not copy SOURCE sharing transport. |
| `android/src/main/kotlin/app/absentmotion/ui/tutorial/Grip.kt` | 1 / 82 | `com.example.ui.transplant.platform` | Host gesture grip helper; evaluate against TARGET tutorial host. |
| `android/src/main/kotlin/app/absentmotion/MainActivity.kt` host shell | 1 file (routing at `:310-436`) | `com.example.MainActivity` + `ShellAdapter` | Do **not** copy the Activity; reproduce the route behaviours inside TARGET's 5-tab single shell and existing ViewModel contract. |
| `shared/res/` | 32 files | `app/src/main/res/` through `ResourceAdapter` | Migrate keys after brand scrub; default English first, then approved locales. |
| `shared/assets/` | 10,823 files | Only licence-cleared subsets, in a later assets phase | No blanket asset copy. Effects/fonts/help/tutorial/community packs are audited separately. |

### 2.3 Import rewrite rules for transplanted UI files

1. `package app.absentmotion.ui.<area>` becomes the TARGET package chosen in section 2.2; do not keep `app.absentmotion` anywhere in TARGET.
2. `import app.absentmotion.R` and `R.string.*` / `R.plurals.*` rewrite to `com.example.R`; string access goes through the resource layer once migrated.
3. `import app.absentmotion.ui.<area>.<name>` rewrites only after that named UI file is ported; unresolved imports block the port instead of being stubbed.
4. Every non-UI `app.absentmotion.*` import is forbidden in transplanted UI files and must be replaced by a TARGET type delivered by an adapter interface. The only permitted SOURCE-derived packages are `com.example.ui.transplant.tokens`, `.motion`, `.adaptive`, `.strings` and `.adapters`.
5. `UiText`-style runtime strings from `app.absentmotion.i18n` are replaced by TARGET `ResourceAdapter` values, not copied as a parallel translation system.
6. The following tokens must never appear in TARGET code after transplant: `app.absentmotion`, `EngineThread`, `NativeEngine`, `AbsentMotion` brand text (except attribution/licence copy in notices and credits), `absproj` and SOURCE effect asset ids. Each later phase adds a grep gate for these tokens.

## 3. Dependency and API gaps to close in later phases

| Gap | Evidence | Risk | Planned handling |
|---|---|---|---|
| Compose BOM `2024.09.00` vs `2026.09.00` | TARGET `gradle/libs.versions.toml`; SOURCE `android/build.gradle.kts:255` | Missing newer Compose APIs in copied UI; binary/API differences in foundation/lazy/autosize APIs | Compile in CI first; backport calls where small; if a BOM bump is required, make it a separate TARGET change with full `assembleDebug` + `testDebugUnitTest` verification. Never edit SOURCE to fit TARGET. |
| compile/target SDK 36 vs 37; minSdk 24 vs 33 (26 compat) | TARGET `app/build.gradle.kts:13-18`; SOURCE `android/build.gradle.kts:39`, `:46-47`, `:123`, `:131` | API 26-37 calls, permission changes, locale APIs, foreground-service behaviour, media permissions | Keep platform calls behind `PlatformAdapter`; add version guards for API 24-25; test on CI toolchain and document device coverage. Do not raise TARGET minSdk without explicit approval. |
| Java 11 vs Java 17 | TARGET `app/build.gradle.kts:49-50`; SOURCE `android/build.gradle.kts:104-105` | Java 17 language/library APIs in copied helper code | Use Kotlin equivalents and Java 11-compatible APIs only. |
| Activity Compose 1.10.1 vs 1.13.0 | TARGET catalog vs SOURCE `android/build.gradle.kts:259` | Back handling, edge-to-edge and Activity result API differences | Validate each usage in `ShellAdapter`/`PlatformAdapter`; do not bump without CI evidence. |
| CameraX absent | TARGET `app/build.gradle.kts:80-83` commented; target manifest has only `INTERNET` at `app/src/main/AndroidManifest.xml:5` | CameraScreen cannot compile or capture; permissions missing | Port camera icon geometry only; hide camera entry points until CameraX 1.5.0 (or approved version), CAMERA/RECORD_AUDIO permissions and runtime request are added in a dedicated phase. |
| ZXing, Brotli, ExifInterface, ProfileInstaller absent | TARGET dependencies omit them; SOURCE `android/build.gradle.kts:262-265` | QR sharing, raw preview/HEIC handling, baseline profile helpers | Do not add blindly. QR/device send is out of scope unless TARGET owns that feature; profile installer is performance work for a later phase; Exif only if media import needs it. |
| Fonts: 1 family vs 50 families | TARGET `app/src/main/res/font/inter.ttf` and `ui/theme/Type.kt:13-21`; SOURCE 50 families / 125 files under `shared/assets/fonts/` | Missing font choices; licence exposure if copied wholesale | `FontAdapter` starts with TARGET Inter + Mono; add only fonts whose bundled licences are retained and whose UI usage is migrated. Keep `WholeWords`/`OneLineFirst` autosize helpers independently of font assets. |
| Localization: 1 string / 1 locale vs 3,720 keys / 31 locale folders | TARGET `app/src/main/res/values/strings.xml`; SOURCE `shared/res/values/strings.xml` and `values-*` | 2,467 distinct referenced keys unresolved; brand leakage; locale config API gap | Migrate default English first with brand scrubbing; add `bn` and other approved locales as reviewed resource sets; build a missing-key check in CI. SOURCE `locales_config.xml` is API 33-era and must be adapted for minSdk 24. |
| Material Icons extended present in TARGET, unused in SOURCE UI | SOURCE shared UI has zero Material icon imports; TARGET `app/build.gradle.kts:84-85` | Temptation to substitute Material icons and lose SOURCE geometry | Keep hand-built icons; Material icons may remain only for unported TARGET components until replaced or removed in cleanup. |
| Navigation Compose absent / commented in TARGET | TARGET `app/build.gradle.kts:95`; SOURCE uses state-driven host routing (`android/src/main/kotlin/app/absentmotion/MainActivity.kt:310-436`) | Routing mismatch and duplicated back stacks | `ShellAdapter` maps SOURCE route behaviours onto TARGET `AppMode`/`AppBottomTab`/`AiStudioView`/`SettingsRoute`; no navigation dependency required for Phase 2. |
| Export capability: SOURCE multi-format engine vs TARGET MP4 | TARGET `engine/Mp4Exporter.kt:27-53` exposes `ExportQuality`, `ExportConfig` (width, height, fps, quality, includeAudio, startMs, endMs), `ExportProgress`, `ExportOutcome`; SOURCE ExportScreen covers video, GIF, picture, template and preset share (`INVENTORY.md` section 2.2) | Transplanted export UI could offer non-working formats | `ExportAdapter` exposes only MP4 export and genuine TARGET options. Unsupported output kinds are disabled with a clear reason, never faked. |
| Effects data: SOURCE 260-plus effect/asset ecosystem vs TARGET catalog | SOURCE `shared/assets/effects/` 933 files plus packs; TARGET `effects/EffectCatalog.kt:13`, `EffectCatalogModels.kt:7-95`, `engine/effects/` 179 kernels | Mismatched ids, parameter schemas and thumbnails | Populate effect browser from TARGET `EffectCatalog`; mark `EffectSupportLevel.FULL` vs `APPROXIMATE`; hide or label unavailable SOURCE effects; never copy SOURCE effect art/thumbnails in this transplant. |
| Preview/render path: SOURCE engine thread vs TARGET `ProjectRenderer` | TARGET `engine/ProjectRenderer.kt:50-66` renders frames from `ProjectDocument`; SOURCE uses `EngineThread` and native engine in UI imports | Blocking UI, wrong frame timing, duplicate render engines | `EditorUiBridge` subscribes to TARGET preview state (`previewBitmap` in `MainActivity.kt:87`) and calls `ProjectRenderer`/ViewModel actions; no direct engine calls from Composable functions. Preview latency tuning is a later phase. |
| Testing/CI differences | TARGET `.github/workflows/build.yml:37-49`; tests at `app/src/test/java/com/example/` | Regressions only visible after CI; no local Gradle on phone | Every later code phase ends with a pushed commit, a green CI run, APK artifact and `testDebugUnitTest`; document CI run id. Shell/geometry tests are added to the CI-run unit test suite where Robolectric/Compose supports them. |
| Brand/credit surface | TARGET `THIRD_PARTY_NOTICES.md` already has an AbsentMotion UI section; TARGET `SettingsScreen.kt:1362-1372` opens About for licences; SOURCE `NOTICE` requires exact credit where licences/credits are listed | Attribution may drift or be incomplete | Final cleanup phase aligns TARGET credits (`THIRD_PARTY_NOTICES.md`, About/Licences UI) with `SOURCE_PIN.md` section 6, keeps the AbsentMotion NOTICE credit and records third-party assets used. |

## 4. TARGET UI surface before transplant

TARGET currently has **37 `.kt` files / 18,906 lines** under `app/src/main/java/com/example/ui/`. These are TARGET-owned bootstrap UI and stay in place during Phase 1. Later phases replace or re-host them as follows:

| TARGET current file | Anchor | SOURCE counterpart / direction |
|---|---|---|
| `ui/theme/Color.kt` | `StudioPalette` at `ui/theme/Color.kt:14`; `StrictThemeColors` at `:112` | Replaced at call sites by `TokenMotionAdapter`; TARGET `StudioPalette` remains the fallback until `tokens.app` is approved. |
| `ui/theme/Theme.kt` | `LocalAiMotionColors` at `:13`, `LocalAnimationSpeed` at `:14`, `LocalReduceMotion` at `:17`, `AiMotionTheme` at `:60-74` | Becomes the composition-local hosting surface for transplanted motion/tokens; `themeId` stays accepted for compatibility. |
| `ui/theme/Type.kt` | `InterFontFamily` at `:13-18`, `AppText` at `:53`, `Typography` at `:80` | Enters `FontAdapter`; SOURCE typography/text fitting definitions map onto these text styles. |
| `ui/components/AppBottomNav.kt` | `AppBottomNav` at `:50`; tags `app_bottom_nav` at `:60`, `app_nav_<tab>` at `:82` | Kept as the single shell navigation; restyled to final tokens; visibility and geometry hardened per section 7. |
| `ui/components/StudioComponents.kt`, `AiMotionAnimations.kt` | Directory `ui/components/` | Reused only where not conflicting with SOURCE motion tokens; motion primitives move behind `TokenMotionAdapter`. |
| `ui/icons/*.kt` (13 files plus `AppNavIcons.kt`) | Directory `ui/icons/`; adapted-geometry headers reference Apache-2.0 and `THIRD_PARTY_NOTICES.md`; counts audited 2026-12-31 | Audit line-by-line against SOURCE `INVENTORY.md` Appendix C: 258 `ImageVector` properties and procedural glyphs; keep `AppNavIcons` as TARGET-authored. |
| `ui/screens/HomeScreen.kt` | `HomeScreen` at `:81`; `CreateProjectSheet` at `:741` | Replace with SOURCE `home/HomeScreen.kt:204` structure (and related home composables) bound through adapters; preserve TARGET create-project and project actions. |
| `ui/screens/ProjectsScreen.kt` | `ProjectsScreen` at `:63` | Replace with SOURCE projects pane/card/selection structure; keep TARGET repository actions and loading/error states. |
| `ui/screens/AssetsScreen.kt` | `AssetsScreen` at `:44` | Map to SOURCE assets/library UI; TARGET asset data remains repository-owned. |
| `ui/screens/SettingsScreen.kt` | `SettingsScreen` at `:102`; About settings section at `:1330` | Replace settings chrome with SOURCE `home/SettingsPage.kt:119` / `home/SettingsDrawer.kt:109` structure; keep TARGET preference routes and licence links. |
| `ui/screens/AiStudioScreen.kt`, `AiSharedPanels.kt` | `AiStudioScreen` at `:95`; AI views in `UiModels.kt:18-25` | Rebuilt later as AI Agent phase over TARGET AI pipeline; not replaced by SOURCE AI internals. |
| `ui/screens/OnboardingScreen.kt` | `:90` | Replace with SOURCE `onboarding/Onboarding.kt:144` layout; TARGET completion persistence. |
| `ui/screens/EditorEmptyScreen.kt` | `:43` | Kept as the direct-to-Editor empty state or restyled within SOURCE editor shell; no fake project creation. |
| `ui/screens/AboutHelpScreens.kt`, `ProjectUi.kt` | `InfoScreenHost` at `AboutHelpScreens.kt:53`; `InfoPage` at `:50` | About/help/tutorial/whats-new hosts mapped to SOURCE `home/AboutScreen.kt:72`, `home/HelpScreen.kt:57` (host) and tutorial surfaces; credit content kept. |
| `ui/screens/editor/EditorScreen.kt` | `EditorScreen` at `:204` | Full SOURCE editor transplant host: phone body and `WideEditorBody`; existing TARGET interaction handling is bridged by `EditorUiBridge`. |
| `ui/screens/editor/TimelinePanel.kt` | `AlightTimelineWorkspace` at `:151` | Replace with SOURCE `editor/Timeline.kt:393` structure and geometry. |
| `ui/screens/editor/EffectsPanels.kt` | `EffectsStackPanel` at `:122`, `EffectParamsPanel` at `:551`, `EffectsLibraryOverlay` at `:828` | Replace with SOURCE `editor/effects/EffectBrowser.kt:254` and `editor/panels/EffectsPanel.kt:102` structure, bound to `EffectCatalog`. |
| `ui/screens/editor/ToolPanels.kt` | `LeftToolRail` at `:115`, `MoveTransformPanel` at `:290`, `ColorFillPanel` at `:694`, `BorderShadowPanel` at `:937`, `BlendingOpacityPanel` at `:1188`, `EditShapePanel` at `:1268`, `CurveGraphEditorPanel` at `:1424`, `AudioEditPanel` at `:1584` | Corresponding SOURCE panels under `editor/panels/` (for example `MoveTransformPanel.kt`, `ColorFillPanel.kt`, `EffectSettings.kt` at `:1028` swatches, easing/audio panels); preserve TARGET callbacks. |
| `ui/screens/editor/ContextualLayerPanel.kt`, `ColorPickerComponents.kt`, `TimelineGestureController.kt`, `ExportSheet.kt` | Directory `ui/screens/editor/`; `ExportMp4Sheet` at `ExportSheet.kt:64` | Merge into the transplanted editor/export implementation or retire after feature parity; export sheet bound to `ExportAdapter`. |

No TARGET file in this table is renamed, moved or edited during Phase 1.

## 5. Planned adapter boundaries under `ui/transplant/adapters/`

All paths in this section are **planned** for Phase 2 and later; nothing here is created in Phase 1. The rule is one-way: transplanted UI code may depend on TARGET packages and on `com.example.ui.transplant.*` pure UI helpers, while TARGET services never depend on transplanted SOURCE internals or on `app.absentmotion`.

Planned package skeleton (no code yet):

```text
app/src/main/java/com/example/ui/transplant/
  tokens/      source palette snapshots, app-sampled tokens, token resolver
  motion/      motion constants, easing, presence, press, window fade, theme fade host
  adaptive/    LocalWide, LocalTablet, isTablet, tabletEditor, width breakpoints
  fonts/       font registry and WholeWords/OneLineFirst autosize helpers
  adapters/    EditorUiBridge.kt, TokenMotionAdapter.kt, PlatformAdapter.kt,
               ResourceAdapter.kt, EffectsAdapter.kt, ExportAdapter.kt,
               AiAdapter.kt, FontAdapter.kt, CameraAdapter.kt,
               ShellAdapter.kt, AdaptiveAdapter.kt, ProjectLibraryAdapter.kt
```

| Adapter | SOURCE concern absorbed | TARGET types and services behind it | Contract rules |
|---|---|---|---|
| **Tokens and motion** — `TokenMotionAdapter` | `ui/theme/Am.kt` (`Palette` 65 fields at `:10-75`, `Am` at `:496`, built-in palettes at `:282`, `:347`, `:370`, `:435`, `Themes.kt`, `Motion.kt`) | `ui/transplant/tokens`, `ui/transplant/motion`; CompositionLocal hosts in TARGET `ui/theme/Theme.kt` | Keep SOURCE token names and numeric values initially as `tokens.source`; later mode resolves to screenshot-sampled `tokens.app` without changing call sites. Host palette through CompositionLocal/state rather than a mutable global singleton. Preserve durations and easings from `INVENTORY.md` D.4. Respect `LocalReduceMotion`/`AnimationSpeed` for non-essential animation; never animate layout bounds. |
| **Editor UI bridge** — `EditorUiBridge` | `ui/editor/**` 138 files / 43,139 lines including `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:98`, `ui/editor/WideEditor.kt:116`, `ui/editor/Preview.kt:423`, `ui/editor/Timeline.kt:393`, panels; SOURCE `EditorState`/engine concepts seen in UI imports | `AppViewModel` (`viewmodel/AppViewModel.kt`), `model/ProjectModels.kt`, `effects/KeyframeEvaluator.kt`, `effects/TimelineOperations.kt`, `engine/ProjectRenderer.kt:50`, `data/ProjectRepository.kt:36` | Expose immutable editor UI state plus intent callbacks grouped as playback, selection, layer edit, timeline edit, effect edit, keyframe/easing, export, project settings and AI lock. Map every callback to an existing `AppViewModel` method; no UI-owned engine writes, no `EditorState`/`EngineThread`/`NativeEngine` leak. Preserve preview frame state from `viewModel.previewBitmap` and flush-on-exit behaviour. Phone and wide bodies share one bridge. |
| **Platform** — `PlatformAdapter` | `app.absentmotion.platform.*` (307 import lines), host drop targets (`android/src/main/kotlin/app/absentmotion/ui/editor/EditorDrop.kt:24`, `android/src/main/kotlin/app/absentmotion/ui/home/HomeFileDrop.kt:22`, `android/src/main/kotlin/app/absentmotion/ui/home/ProjectQrPicture.kt:28`), system bar/haptics helpers in `MainActivity.kt:317-327` | Android SDK, TARGET `MainActivity` insets and `AppHaptics` equivalents, SAF pickers, clipboard, share intents, `BackHandler` | No SOURCE platform abstraction copied. Unsupported platform capabilities hide or disable their UI and expose a TARGET explanation. Own edge-to-edge insets in one place (shell versus route) and keep `minSdk 24` guards. No updater/receiver/service code. |
| **i18n and resources** — `ResourceAdapter` | `R.string.*` (2,467 distinct keys), `R.plurals.*`, `app.absentmotion.i18n.*` (56 import lines), `shared/res/values*/strings.xml` | `com.example.R`, `app/src/main/res/values/strings.xml` and approved locale folders; TARGET formatting helpers such as `formatBytes`/timecode where needed | Brand-scrub every migrated string (remove AbsentMotion name, links, social handles and product claims). Default English first; Bengali and other locales only after review. Reject missing keys at CI; keep plurals and format specifiers type-safe. Do not carry SOURCE `locales_config.xml` unchanged because of API level. |
| **Effects** — `EffectsAdapter` | `ui/editor/effects/**` (12 files / 4,520 lines), `ui/editor/panels/**` effect rows, `editor/effects/EffectBrowser.kt:254`; 11 `EffectIcons` | `effects/EffectCatalog.kt:13`, `effects/EffectCatalogModels.kt` (`EffectCategory`, `EffectSupportLevel`, `EffectParamDef`, `EffectDefinition`), `engine/ProjectRenderer.kt`, `engine/effects/*` kernels | Build categories, parameters and favourites from TARGET catalog. Support only TARGET parameter kinds (float, colour, bool, enum, point). Never copy SOURCE effect ids, presets, LUTs, shaders, kernels, thumbnails or effect packs. Show unsupported effects as unavailable or omit them; thumbnails only from a later licensed/generated thumbnail pass. |
| **Export** — `ExportAdapter` | `ui/export/**` (6 files / 3,198 lines), `export/ExportScreen.kt:254`, `PresetShareScreen` at `:1761` | `engine/Mp4Exporter.kt:27-55` (`ExportQuality`, `ExportConfig`, `ExportProgress`, `ExportOutcome`), `AppViewModel.startMp4Export`, `cancelMp4Export`, `exportOutcome` | Map controls to real MP4 settings (width, height, fps, quality, audio include, start/end). Keep progress, cancel and failure outcomes truthful. Disable GIF/image/template/preset-share affordances unless TARGET gains a real backend; a disabled control must state why. No SOURCE exporter, FFmpeg, native codec or preset-sharing transport. |
| **AI** — `AiAdapter` | SOURCE AI-adjacent UI states and `app.absentmotion.ai.*` import references (151 lines); no SOURCE AI logic reused | `ai/AiAgentOrchestrator.kt:113`, `ai/ProviderClients.kt:24`, `data/AiPatchValidator.kt:18`, `model/AiPatchModels.kt`, `model/UiModels.kt`, `viewmodel/AppViewModel.kt` | Keep TARGET provider/model fetch-test-apply-revert pipeline, API-key storage in `KeyVault`, cloud-processing consent gate and AI project lock. Rebuild AI Studio/AI Agent UI in its own later phase against TARGET state (`ChatMessage`, `AiJobPhase`, `ChatChangeCard`, `WorkedStep`, `AiStudioView`). No SOURCE prompts, models, weights, inference, or provider configs. |
| **Fonts** — `FontAdapter` | `ui/theme/UiFont.kt` (`UiFonts` at `:23`, `LocalUiFont` at `:48`, `UiFontHost` at `:54`, `UiFontTheme` at `:64`), `ui/theme/WholeWords.kt` (`WholeWords` at `:11`, `OneLineFirst` at `:22`, `STEP` at `:34`) | `ui/theme/Type.kt` (`InterFontFamily` at `:13-18`, `MonoFontFamily` at `:21`, `AppText`, `Typography` at `:80`), `res/font/inter.ttf`, later approved font files | Keep TARGET Inter + Mono as the baseline. Port autosize text-fitting helpers as pure UI code with attribution. Add a font only with its licence file and notices entry; no bulk copy of the 125 SOURCE font files and no SOURCE downloader. |
| **Camera** — `CameraAdapter` | `ui/camera/CameraIcons.kt`, host `android/src/main/kotlin/app/absentmotion/ui/camera/CameraScreen.kt:147` and `shared/kotlin/app/absentmotion/ui/editor/MediaTab.kt:680` | TARGET `ui/icons/CameraIcons.kt` (geometry already adapted), CameraX if enabled, TARGET media add path (`AppViewModel.addMediaFromUri` in `MainActivity.kt:214`) | Icon geometry can be audited now; capture UI is gated. Enable only after CameraX dependency, CAMERA/RECORD_AUDIO permissions and runtime request, API 24-25 fallback, and wired capture result are implemented and CI-tested. Otherwise hide camera entry points. No SOURCE camera engine or preview pipeline copied. |
| **Shell and routing** — `ShellAdapter` | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:310-436` route behaviours (DeskHome, HomeScreen, TemplateEditor, ExportScreen, PresetShareScreen, LowMemoryNotice, EditorScreen, Onboarding, overlays, dialogs) | `com.example.MainActivity:56-398`; `AppMode` (`AppViewModel.kt:78-85`), `AppBottomTab` (`model/UiModels.kt:9-15`), `AiStudioView` (`:18-25`), `SettingsRoute` (`:28-39`), `AppViewModel` mode functions (`:341-455`, `:533-572`), `SaveableStateProvider` (TARGET `MainActivity.kt:125-133`, `:139`) | Keep one Activity and one Compose host. Five tabs only: Home, Projects, AI Studio, Assets, Settings. Editor is full-screen with no bottom navigation. AI Studio is an immersive pushed route with bottom navigation hidden. Onboarding sits above the shell while pending. Do not copy SOURCE host overlays that belong to excluded features (desktop menus, updater, project link import). |
| **Adaptive layout** — `AdaptiveAdapter` | `ui/editor/WideEditor.kt:97-107` (`LocalWide`, `LocalTablet`, `isTablet` at smallest width >= 600 dp, `tabletEditor` when tablet and width >= 768 dp), `adaptive/Adaptive.kt` and `adaptive/DeskLayout.kt` thresholds (`WideFrom = 720.dp` at `Adaptive.kt:44`) | TARGET `LocalConfiguration` in `MainActivity.kt`, phone vs wide editor host, existing `Adaptive` threshold policy | Host `LocalWide`/`LocalTablet` at the shell for both home and editor, matching SOURCE breakpoints. Port both phone editor and `WideEditorBody`; no desktop `DeskHome` or desktop window chrome. Wide and phone editors both hide bottom navigation. |
| **Project library** — `ProjectLibraryAdapter` | `app.absentmotion.library.*` (208 import lines), SOURCE project pickers, sort/filter/rename/delete dialogs, backup/crash-log chrome | `data/ProjectRepository.kt:36`, `data/SettingsRepository.kt:26`, `data/KeyVault.kt:14`, `viewmodel/AppViewModel.kt` project actions, TARGET `ProjectJsonCodec.kt:6` | Present TARGET projects and settings in SOURCE layout. Never read or write SOURCE `absproj`/XML formats. Backup, recently deleted and crash-log surfaces port only when backed by TARGET storage and consent rules; otherwise they are omitted from navigation. |

Adapter boundary enforcement for later phases:

- Only files under `com.example.ui.transplant.*` may contain SOURCE-derived token names or geometry comments; screen files import the adapter layer, not `app.absentmotion`.
- Every adapter is pure Kotlin/Compose glue with no Android `Context` in its model types where avoidable; platform-backed implementations live beside `PlatformAdapter`.
- Each adapter ships with TARGET unit tests for its mappings (token field coverage, effect param mapping, export config mapping, shell route state, resource key coverage).
- A grep gate rejects `app.absentmotion`, `EngineThread`, `NativeEngine`, `Scene`, `PropRef` and SOURCE effect ids in TARGET source outside documentation and third-party notice text.

## 6. No-copy exclusions

The UI transplant copies **UI structure, dimensions, draw order, interaction behaviour and icon geometry only**, with attribution and licence compliance. The following SOURCE material is excluded without exception:

1. **Native engine and C++:** all of `shared/cpp/` (91 files), CMake files, JNI wrappers, `libamengine.so`, `libwhisper_jni.so`, Skia patches, shader/GL/Vulkan code, NDK settings and ABI packaging from `android/build.gradle.kts`.
2. **Renderers, exporters and codecs:** SOURCE engine thread, `NativeEngine`, video/GIF/image exporters, preset and project exporters, FFmpeg/tool binaries, downloader add-on and update service/receiver/updater code.
3. **AI:** SOURCE AI models, weights, inference code, prompts, tool schemas, model downloads and machine-learning model assets listed in SOURCE `THIRD_PARTY_NOTICES.md`.
4. **Project format and data layers:** SOURCE project store, `absproj`/scene XML models, library persistence, settings storage and global-state helpers. TARGET uses `data/` and `model/ProjectJsonCodec.kt`.
5. **Audio DSP and recording engine:** SOURCE audio processing, beat models, voice/music separation, noise reduction and waveform engine code. UI chrome may be ported; processing stays TARGET-owned or is omitted.
6. **3D, physics and procedural engine internals:** dyn4j physics, 3D renderer, model loaders, particles engine, tracking models, brushes engine and effect kernels.
7. **Effects, LUTs, shaders, presets and effect art:** everything under SOURCE `shared/assets/effects/` (933 files, 63,210,307 bytes) and `shared/assets/effect-packs/`, plus SOURCE effect definitions and category data. TARGET `EffectCatalog` and its kernels are authoritative; thumbnails come from a later audit/generation phase.
8. **Packages, app ids and build identity:** `app.absentmotion` package/applicationId, test/tester ids, SOURCE Gradle settings/wrapper/AGP versions, `version.properties`, flavor setup, manifest permissions/components, launcher and notification icons (`android/src/main/res/drawable/ic_launcher_*`, `ic_notification.xml`, `mipmap-anydpi-v26/ic_launcher.xml`).
9. **Branding and third-party brand marks:** `AbsentMotion` wordmark/logo (`adaptive/Adaptive.kt:84`, `:95`; `home/HomeTitle.kt:31`, `:56`, `:96`), brand strings and links, Discord/TikTok/YouTube glyphs (`home/HomeIcons.kt:18-20`), `DiscordBlue`/`YouTubeRed` colours (`home/AboutScreen.kt:156-157`). Required AbsentMotion attribution belongs only in licence/credits/notice surfaces.
10. **Third-party assets without cleared licences:** SOURCE fonts (125 files under 50 families), help/tutorial images, community packs, faces/emoji/beats/motions/tracking data, `shared/assets/` as a whole, and third-party effect art. Each asset needs its own licence check, notices entry and approval before entering TARGET.
11. **Excluded feature families:** community backend/downloader, device-send/QR transport, project import links, updater, desktop `DeskHome`/menu/window handling, and other non-Android platform folders (`pc/`, `ios/`, `linux/`, `macos/`, `windows/`, `site/`, `testdata/`, `tools/`, `third_party/`).
12. **SOURCE text outside `ui/`:** only UI files are candidates for literal porting. non-UI packages under `shared/kotlin/app/absentmotion/` (`ai`, `audio`, `effects`, `engine`, `export`, `library`, `media`, `model`, `platform`, `tools` and their siblings) are not copied; only the adapter contracts and pure UI helpers named in section 5 may be introduced.

TARGET logic that must remain authoritative throughout every phase: `effects/EffectCatalog.kt`, `effects/EffectCatalogModels.kt`, `effects/KeyframeEvaluator.kt`, `effects/TimelineOperations.kt`, `engine/ProjectRenderer.kt`, `engine/Mp4Exporter.kt`, `engine/effects/*`, `ai/AiAgentOrchestrator.kt`, `ai/ProviderClients.kt`, `data/ProjectRepository.kt`, `data/SettingsRepository.kt`, `data/KeyVault.kt`, `data/AiPatchValidator.kt`, `model/ProjectModels.kt`, `model/ProjectJsonCodec.kt`, `model/AiPatchModels.kt`, `model/UiModels.kt`, `viewmodel/AppViewModel.kt` and `MainActivity.kt`.

## 7. Single-shell contract and tab-switch geometry acceptance criteria

This section is the acceptance contract for the shell phase (Phase 2) and every later phase that touches navigation. It records current gaps without changing code in Phase 1.

### 7.1 Required product behaviour

1. **One Activity, one Compose host.** `MainActivity` remains the single Activity (`MainActivity.kt:56-65`); no Navigation Compose graph or extra shell Activity is introduced.
2. **Five tabs, fixed order:** `Home`, `Projects`, `AI Studio`, `Assets`, `Settings` (`model/UiModels.kt:9-15`; rendered by `AppBottomNav.kt:50-105`). Labels and order do not change with route state.
3. **Direct-to-Editor launch:** the app opens in the Editor state, not Home. Current anchor: `_appMode = MutableStateFlow(AppMode.EDITOR)` (`AppViewModel.kt:118`); onboarding completion sets `AppMode.EDITOR` (`:383-386`); system back from a top-level tab returns to Editor (`:367-375`). Preserve this after the shell transplant.
4. **No bottom navigation inside Editor:** when `AppMode.EDITOR` is active, neither the phone editor nor `WideEditorBody` shows `AppBottomNav`; the editor occupies the full shell minus system bars it owns. Leaving the editor restores the shell on the previously relevant tab.
5. **AI Studio is immersive:** `aiStudioOpen == true` renders `AiStudioScreen` with no bottom navigation (`MainActivity.kt:105`, `:142-144`); closing it restores the recorded origin route.
6. **Keyboard hides navigation:** while the IME is open, `AppBottomNav` is hidden and content uses bottom inset padding; when the IME closes the shell returns to the exact previous geometry (`MainActivity.kt:103-105`).
7. **Onboarding overlays the shell until complete;** it is not a sixth tab.
8. **State preservation:** `SaveableStateProvider` keeps tab scroll/selection state (`MainActivity.kt:123-139`); switching tabs must not recreate persistent project state or reset the shell.

### 7.2 Current TARGET gaps to close in the shell phase

| Finding | Current anchor | Required change in shell phase |
|---|---|---|
| Editor shows bottom navigation | `navVisible = !aiStudioOpen && !imeVisible && appMode != AppMode.AGENT` (`MainActivity.kt:105`) does not exclude `AppMode.EDITOR`; active tab maps `EDITOR` to `PROJECTS` (`:108-109`); nav is rendered under the editor (`:346-351`) and editor is told `bottomInsetHandledByShell = navVisible` (`:260`). | Exclude `AppMode.EDITOR` from `navVisible`; stop mapping Editor to the Projects tab; render editor full-screen with its own bottom inset handling. |
| Navigation slot participates in layout height | Nav is a sibling in a `Column` after a `Modifier.weight(1f)` content `Box` (`MainActivity.kt:136-139`, `:346-351`); showing/hiding it changes the weighted content viewport. | Own the nav slot dimensions in the shell so hiding/showing never resizes or shifts the content viewport during tab switches; reserve or overlay the nav deterministically. |
| Per-screen inset handling can differ | `AppBottomNav` applies `navigationBarsPadding()` (`AppBottomNav.kt:59`); individual screens and editor paths add their own `statusBarsPadding`/`navigationBarsPadding` (for example TARGET `ui/screens/editor/EditorScreen.kt:465`, `:867`). | Make the shell the single owner of top/bottom inset consumption for top-level tabs; routes that hide nav (Editor, AI Studio, onboarding overlay) explicitly own their insets. Add a lint/test check for double inset consumption. |
| IME state derived from insets per recomposition | `imeVisible = WindowInsets.ime.getBottom(density) > 0` (`MainActivity.kt:103-105`). | Keep the hide-when-IME-open behaviour, but make the nav hide/show transition independent of content measurement during tab switches; verify no intermediate bounds frame while IME animates. |
| Info page and toast layering | Info pages are drawn above the `Column` in the root `Box` (`MainActivity.kt:354-358`); toast padding depends on `navVisible` (`:360-377`). | Preserve overlay layering; avoid using the toast/nav padding to reserve content height. |
| Tab destination state key uses route strings | `destinationKey` computed from route (`MainActivity.kt:126-133`), with AI Studio and AGENT sharing `"ai_studio"`. | Keep stable per-tab keys; ensure Editor and AI Studio do not unintentionally reset shell tab state; test that repeated tab switches retain each destination's saved state. |

### 7.3 Tab-switch jitter: measurable acceptance criteria

For a fixed device configuration (same screen size, font scale, orientation, gesture/navigation mode, and IME closed), these criteria must hold after the shell phase:

1. **Bottom navigation box invariance.** The composable tagged `app_bottom_nav` (`AppBottomNav.kt:60`) has, on every frame after any tab tap and during ten repeated cycles through all five tabs in both directions: left = 0 px, width = full window width, height = 56 dp + current navigation-bar inset, bottom = window bottom, and identical top position. No frame may show an intermediate height, width, x offset or y offset. Each item tagged `app_nav_home`, `app_nav_projects`, `app_nav_ai_studio`, `app_nav_assets`, `app_nav_settings` keeps identical bounds and icon/label centering across tab switches.
2. **Content viewport invariance.** For Home, Projects, Assets and Settings, the top-level destination root occupies the same bounds on every frame of a switch: same left/top/right, bottom = nav top, no re-measure jump. Differences in child content height or loading/empty state must not move the destination root or the nav.
3. **No horizontal jitter.** Neither content nor nav items shift horizontally between tabs, including labels of different text widths; item widths remain weighted equally with fixed gap.
4. **No vertical jitter from insets.** Insets are consumed once and do not change when the active tab changes. Switching to/from AI Studio or Editor hides the nav cleanly in a single composition change; these two routes never show a blank placeholder strip where the nav used to be.
5. **No nav inside Editor.** Both phone editor and wide editor have zero `app_bottom_nav` nodes; the editor root bottom equals window bottom and its own inset padding is applied exactly once.
6. **Direct-to-Editor.** On a cold launch without pending onboarding, the first composed destination is `AppMode.EDITOR` and `app_bottom_nav` is absent; on a cold launch with pending onboarding, onboarding shows first and completion lands in Editor with nav absent.
7. **State retention.** Ten tab cycles preserve each tab's saved scroll position and state (through `SaveableStateProvider`), and do not recreate `AppViewModel`, repositories or project state.
8. **Motion compliance.** Tab switching does not animate geometry or content size. Any crossfade added later uses the motion adapter durations and is disabled or reduced under `LocalReduceMotion`; `LocalAnimationSpeed` scales allowed animation only.
9. **Automated coverage.** The shell phase adds unit/Robolectric/Compose tests under `app/src/test/java/com/example/` that assert nav visibility per route, tab order/labels, direct-to-Editor routing and stable bounds across tab switches. Because the phone has no local JDK/SDK/Gradle, the tests must pass in GitHub Actions `testDebugUnitTest`, alongside `assembleDebug` and APK upload.

### 7.4 Shell implementation constraints for later phases

- Do not use `AnimatedContent` or per-tab size animations that change the root viewport; if a visual transition is required, it must be a pure alpha/colour animation inside a fixed-size container.
- Do not let each top-level screen call `enableEdgeToEdge`, change `SystemBars` brightness, or add conflicting `statusBarsPadding`/`navigationBarsPadding`; route such needs through the shell/PlatformAdapter.
- Keep the nav's divider, height, icon size, label style and active indicator tied to the final token layer; the current temporary values (`AppBottomNav.kt:45-47`, `:66-69`, `:90`) are not frozen design decisions.
- Keep `bottomInsetHandledByShell` as an explicit contract between shell and editor; if the editor owns insets, pass `false` and do not add an extra spacer.
- Any new route added later must declare a nav-visibility policy in `ShellAdapter` and be covered by the route table in tests.

## 8. Token, motion and typography policy for later phases

The master prompt requires palette tokens in stages: `tokens.source` first, then `tokens.app` sampled from screenshots. This phase defines the ordering and forbids bypassing it.

1. **`tokens.source`:** `Palette` names and values from `shared/kotlin/app/absentmotion/ui/theme/Am.kt:10-75`, built-in palettes (`:282`, `:347`, `:370`, `:435`), `Am` accessor semantics (`:496-577`), and SOURCE motion constants and primitives from `Motion.kt` (`INVENTORY.md` Appendix D). These are migration scaffolding and must be attributed.
2. **`tokens.app`:** sampled from TARGET screenshots (not yet available in Phase 1). Sampling, naming and contrast validation are a later phase; screenshots must cover Home, Projects, AI Studio, Assets, Settings, Editor, WideEditor, onboarding, settings sub-screen, sheet, dialog and dark/light states as applicable.
3. **Resolver:** transplanted screens reference semantic roles, not raw palette field names, once `tokens.app` exists; switching from `tokens.source` to `tokens.app` must not alter layout, only resolved colours.
4. **Reduce motion:** `LocalReduceMotion` (`ui/theme/Theme.kt:17`) disables non-essential enter/exit/press/theme-fade animations; motion required for state comprehension remains but is shortened. `LocalAnimationSpeed` (`Theme.kt:14`) scales allowed durations. No motion token bypasses these locals.
5. **Spring motion:** later phases introduce spring primitives only where SOURCE specifies them or where interaction needs them; they are registered in the motion adapter and documented, not scattered as inline `spring()` calls.
6. **Typography:** `WholeWords`/`OneLineFirst` autosize (SOURCE `WholeWords.kt:11`, `:22`, step `0.25f` at `:34`) is UI behaviour and is ported with attribution. Font families come only from `FontAdapter`; no implicit fallback to Material default fonts.

## 9. Build, verification and Phase 1 stop gate

- **Local environment:** the phone has no JDK, Android SDK or Gradle. No local Gradle command can be run. Phase 1 validation is documentation-only: file generation, schema/count checks, SHA-256 re-verification and banned-placeholder grep.
- **CI:** TARGET CI is `.github/workflows/build.yml`; a push triggers `assembleDebug` (debug APK), artifact upload, `testDebugUnitTest`, and the rolling `debug-latest` release upload on non-PR runs. Future code phases must record the resulting run id and result. A docs-only push also triggers CI because `on: push` has no path filter (`.github/workflows/build.yml:3-4`).
- **Placeholder policy:** delivered TARGET code must not contain placeholder markers such as the banned comments listed in the master prompt. Phase 1 docs describe the policy without reproducing those markers; a case-sensitive grep over `docs/ui-transplant/` confirms they are absent.
- **SOURCE integrity:** before Phase 2, re-verify the pinned hashes and full-tree digest in `SOURCE_PIN.md` section 7; if SOURCE drifted, re-pin before transplanting.
- **Phase 1 stop gate:** after writing `SOURCE_PIN.md`, `INVENTORY.md` and `STACK_MAP.md`, stop. Do not scaffold `ui/transplant/`, do not edit `MainActivity.kt` or any screen, do not change Gradle/dependencies/resources/tests, and do not begin Phase 2 until the user approves the next phase.

## 10. Later phase checklist (not started)

| Later phase | Scope fixed by the master prompt | Depends on this Phase 1 map |
|---|---|---|
| Phase 2: shell hardening and tokens | Fix Editor bottom-nav visibility and tab-switch jitter; establish `tokens.source` and motion adapter; shell tests | Sections 5, 7, 8 |
| Phase 3: palettes from screenshots | Sample `tokens.app` from TARGET screenshots; contrast and theme validation | Section 8 |
| Phase 4: Editor transplant | Phone editor plus `WideEditorBody`; preview, timeline, panels, gestures, dialogs; bridge all actions to `AppViewModel` | Section 5 Editor bridge, adaptive adapter |
| Phase 5: AI Agent rebuild | Rebuild AI Studio/AI Agent UI over TARGET provider/model pipeline, consent gate and apply/revert flow | Section 5 AI adapter |
| Phase 6: providers/models and preview latency | Paginated provider/model pipeline UI and preview latency work without regressing UI geometry | Sections 3, 5 |
| Phase 7: effects audit and thumbnails | Audit SOURCE icons/effects against TARGET `EffectCatalog`; generate or license thumbnails; no SOURCE art copy | Section 5 Effects adapter, section 6 |
| Phase 8: cleanup and NOTICE | Remove temporary TARGET UI/THEME scaffolding, verify no placeholder markers or forbidden dependencies, align `THIRD_PARTY_NOTICES.md` and credits with SOURCE `NOTICE`, confirm CI green | Sections 3, 6, 9 |

### 10.1 Local implementation pass (uncommitted, awaiting CI)

Applied locally after Phase 1; not yet compiled or pushed (CI is deferred until explicit approval):

- **Shell (Phase 2):** `MainActivity` excludes `AppMode.EDITOR` from `navVisible`, overlays `AppBottomNav` in the root `Box` with a deterministic top-level bottom reserve so the content viewport never resizes during tab switches, and passes `bottomInsetHandledByShell = false` to the Editor.
- **Editor (Phase 4 partial):** `EditorScreen` hides the system status bar while composed and restores it on exit; top bar pads for the status-bar inset when visible; preview is a bounded, fitted, rounded stage (phone: 156–292 dp by selection/tool state). Landscape/wide layouts use a side-by-side preview + transport/timeline/dock split driven by `EditorLayoutPolicy` (tablet 600 dp smallest width, tablet editor 768 dp, wide/rail editor 840 dp, landscape fallback 600 dp); timeline area is weight-constrained and clipped.
- **Preview latency (Phase 6):** `AppViewModel` conflates active project, playhead, fast-drag and playback state with `collectLatest`, renders off the main thread, and uses 288 px fast / 540 px playing / 720 px idle preview dimensions.
- **Provider/model (Phase 6):** ProviderClients fetches the full provider model list (deduplicated, no 25/30-item truncation); Settings → AI Provider and AI Studio settings both open the shared searchable, paginated (40 per page) `ModelPickerDialog` over that real list (`filterProviderModels` is unit-tested), while AI Studio settings keeps a quick switch row for the first 24 models.
- **Tokens/motion (Phase 2):** `ui/transplant/tokens/SourceTokens.kt` and `ui/transplant/motion/MotionTokens.kt` add `tokens.source` data and reduce-motion/animation-speed aware motion tokens; `Theme.kt` provides `LocalMotionTokens` and `LocalSourcePalette` without changing the fixed Studio Dark palette.
- **Effects/NOTICE (Phase 7/8 partial):** effect library cards draw original procedural thumbnails from `EffectCatalog` category metadata; `THIRD_PARTY_NOTICES.md` and the About credits record the adapted token/motion files and procedural thumbnails.
- **Update packaging:** `app/build.gradle.kts` gives debug and fallback release builds a stable bundled PKCS#12 update key (`keystore/ai-motion-debug.p12`) and reads `VERSION_CODE`/`VERSION_NAME` from the environment; the CI workflow derives `100000 + run_number`, restores optional signing secrets (JKS or PKCS12, shared by debug and release), and only updates the rolling `debug-latest` release from `main`.
- **Tests added:** `TransplantTokensTest`, `EditorLayoutPolicyTest`, `ModelPickerFilterTest` cover motion scaling, adaptive editor thresholds/preview bounds, and provider model filtering.

Each later phase must update these docs when a mapping, adapter signature or source pin changes.
