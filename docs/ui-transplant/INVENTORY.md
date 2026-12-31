# UI Inventory — AbsentMotion 6.1.1

Phase 1 reference inventory for the VYNTORA / AI Motion UI transplant. This document records the SOURCE UI as it exists; it does not authorise copying non-UI code, and no product code is changed by this phase.

- SOURCE root: `/storage/emulated/0/AI Motion/AbsentMotion-main/AbsentMotion-main/`
- Version pin: `versionName=6.1.1`, `versionCode=83` (`version.properties:1-2`)
- Immutable pin details: `docs/ui-transplant/SOURCE_PIN.md`
- Stack and adapter decisions: `docs/ui-transplant/STACK_MAP.md`
- SOURCE has no `.git`; this inventory is pinned by version plus SHA-256 manifest hashes.

## 0. Reading conventions

- Unless a path is shown in full, a path such as `editor/Timeline.kt` means `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt`.
- Composable citations are `Name:line` where `line` is the `@Composable` annotation line. This keeps every entry inside a single file section unambiguous as `path:line`.
- Non-composable token citations point at the declaration line.
- Counts are extracted from source text, not hand estimated. The composable count covers named function declarations carrying `@Composable`. It excludes type-use annotations on lambda parameters and excludes `@Composable` getter properties; those still appear in their file entries.
- SOURCE `ui/` files use package root `app.absentmotion.ui`. Android-only host UI lives outside that tree under `android/src/main/kotlin/app/absentmotion/ui` and is listed separately in Appendix B.

## 1. Coverage summary

### 1.1 Shared Compose UI tree (`shared/kotlin/app/absentmotion/ui/`)

| Area | Files | Lines | `@Composable` functions | Files with composables |
|---|---:|---:|---:|---:|
| Root (`ui/*.kt`) | 3 | 337 | 4 | 3 |
| `adaptive/` | 2 | 134 | 5 | 1 |
| `camera/` | 1 | 27 | 0 | 0 |
| `editor/` direct | 78 | 25,040 | 371 | 63 |
| `editor/desk/` | 14 | 2,335 | 65 | 12 |
| `editor/effects/` | 12 | 4,520 | 62 | 10 |
| `editor/panels/` | 34 | 11,244 | 228 | 33 |
| `export/` | 6 | 3,198 | 79 | 5 |
| `home/` | 55 | 19,818 | 414 | 48 |
| `onboarding/` | 3 | 870 | 23 | 1 |
| `theme/` | 5 | 1,373 | 23 | 2 |
| `tutorial/` | 8 | 2,094 | 19 | 3 |
| **Total** | **221** | **70,990** | **1,293** | **181** |

Consolidated directory totals: `editor/` is 138 files, 43,139 lines, 726 composables across 118 files; `home/` is 55 files, 19,818 lines, 414 composables across 48 files; `export/` is 6 files, 3,198 lines, 79 composables; `tutorial/` is 8 files, 2,094 lines, 19 composables; `theme/` is 5 files, 1,373 lines, 23 composables; `onboarding/` is 3 files, 870 lines, 23 composables; root is 3 files, 337 lines, 4 composables; `adaptive/` is 2 files, 134 lines, 5 composables; `camera/` is 1 file, 27 lines, 0 composables.

Files without composables: 40 of 221. Those 40 non-emitting files remain listed in Appendix A because their state, resource, token and helper surfaces are still part of the transplant boundary.

### 1.2 Android-only host UI (`android/src/main/kotlin/app/absentmotion/ui/`)

14 files, 2,912 lines, 27 `@Composable`-annotated functions in 9 files. The other five files are Android update and input helpers with no composables. Full listing is in Appendix B. `MainActivity.kt` and `ImportActivity.kt` sit one level above this tree and are host routing, not reusable UI.

### 1.3 Combined UI surface

Shared UI plus Android-only host UI is 235 files, 73,902 lines, 1,320 `@Composable`-annotated functions, with 190 files carrying at least one composable. `MainActivity.kt` is not included in these counts.

## 2. Application host and route map

### 2.1 Shared host shell

| Host responsibility | Anchor | Notes |
|---|---|---|
| Compose entry point | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:310` | `setContent` starts the Compose host. |
| Theme host | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:311` | `ThemeFadeHost { UiFontHost(settings) {` wraps the app. |
| System theme follow | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:312` | `FollowSystemTheme(settings)`. |
| System bar and background sync | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:314-318` | Light/dark system bar policy follows the home and editor surfaces; window background tracks `Am.HomeBg`. |
| Editor font-scale clamp and density | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:319-327` | `EDITOR_FONT_LIMIT` for editor, wider `UI_FONT_LIMIT` for home; `dense` density is passed to editor route and embedded template editor. |
| Press indication and haptics | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:322-327` | `PressIndication(Am.PressEditor, soft = softPress)` and `PressIndication(Am.PressHome, soft = softPress)`; `AppHaptics` wired through `LocalHapticFeedback`. |
| Home adaptive host locals | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:343` | `LocalWide` set from `tabletEditor(config.smallestScreenWidthDp, config.screenWidthDp)` and `LocalTablet` from `isTablet(config.smallestScreenWidthDp)`. |
| Desktop home route | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:348` | Renders `DeskHome` when `deskLayout` is true. |
| Phone home route | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:360` | Renders `HomeScreen` otherwise. |
| Template editor overlay | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:371` | Renders `TemplateEditor` for the selected template id from home. |
| Export from project list | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:373` | Renders `ExportScreen` with `fromProjectList = true`. |
| Preset share route | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:374` | Renders `PresetShareScreen` when `PresetSharing.preset` is non-null. |
| Low-memory notice | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:375` | Calls `LowMemoryNotice()`. |
| Template editor embedded in editor | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:380` | Renders `TemplateEditor` for an `EmbedRequest.templateId` request. |
| Editor adaptive host locals | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:383` | Sets `LocalWide`, `LocalTablet`, `LocalVibration` and `LocalDensity` before the editor route. |
| Editor route | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:384` | `key(open) { Ltr { DeskTyping.Track { EditorScreen(open, onExit = ::closeEditor) } } }`. |
| Export overlay inside editor | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:387` | Renders `ExportScreen` when `open.exportOpen` is true. |
| Onboarding overlay | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:393` | Renders `Onboarding(settings, page, { engine })` while a first-run page is pending. |
| Opening overlay | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:401` | Shows `OpeningOverlay` while opening or opening a project. |
| Added-effect dialogs | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:402` | Renders the global `AddedEffectDialogs`. |
| Project link dialog | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:419` | Renders `ProjectLinkDialog` for a pending `projectLinkInput`. |
| Mobile data dialog | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:431` | Calls `MobileDataDialog()`. |
| Device send host | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:432` | Calls `DeviceSendHost()`. |
| User tools host | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:433` | Calls `ToolHost()`. |
| Desktop sheet host | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:435` | Renders `DeskSheetHost` for the current `deskSheet`. |
| Unsupported phone dialog | `android/src/main/kotlin/app/absentmotion/MainActivity.kt:436` | Renders `UnsupportedPhone` for the current engine problem. |

### 2.2 Route-level screens and page hosts

These are the top-level or near-top-level surfaces a person navigates to. Sheet, dialog and panel composables below them are covered in Appendix A.

| Surface | Composable anchor | Role |
|---|---|---|
| Phone home | `shared/kotlin/app/absentmotion/ui/home/HomeScreen.kt:204` | Phone home with projects, import, community, templates and tools entries. |
| Desktop home | `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt:137` | Desktop layout of the home workspace. |
| Wide home pieces | `shared/kotlin/app/absentmotion/ui/home/WideHome.kt:60` | Wide project grid and dialog pills shared by home surfaces. |
| Template editor | `shared/kotlin/app/absentmotion/ui/home/TemplateEditor.kt:287` | Template slot editor from home and embedded in the editor. |
| Settings page | `shared/kotlin/app/absentmotion/ui/home/SettingsPage.kt:119` | Full settings page with appearance, theme, AI and advanced sections. |
| Settings drawer | `shared/kotlin/app/absentmotion/ui/home/SettingsDrawer.kt:109` | In-editor and home quick settings drawer. |
| About and licences | `shared/kotlin/app/absentmotion/ui/home/AboutScreen.kt:72` | About, credits, links and licence page host. |
| Themes page | `shared/kotlin/app/absentmotion/ui/home/ThemesPage.kt:37` | Built-in and imported theme browser. |
| Theme maker | `shared/kotlin/app/absentmotion/ui/home/ThemeMaker.kt:123` | Palette editing screen. |
| Crash logs | `shared/kotlin/app/absentmotion/ui/home/CrashLogsUi.kt:61` | Crash list and details foreground page. |
| Recent deletion dialog | `shared/kotlin/app/absentmotion/ui/home/RecentlyDeleted.kt:34` | Recently deleted projects/items dialog. |
| Templates tab | `shared/kotlin/app/absentmotion/ui/home/TemplatesTab.kt:84` | Templates, presets and saved cards tab. |
| Community tab | `shared/kotlin/app/absentmotion/ui/home/CommunityTab.kt:517` | Community browse, share, detail and install flows. |
| Tools tab | `shared/kotlin/app/absentmotion/ui/home/ToolsTab.kt:220` | Tools hub, downloader, link and engine cards. |
| Compress tool | `shared/kotlin/app/absentmotion/ui/home/CompressScreen.kt:114` | Video/picture compression tool flow. |
| Convert image tool | `shared/kotlin/app/absentmotion/ui/home/ConvertImageScreen.kt:25` | Picture conversion flow. |
| Enhance image tool | `shared/kotlin/app/absentmotion/ui/home/EnhanceImageScreen.kt:52` | Image enhance flow. |
| Extract audio tool | `shared/kotlin/app/absentmotion/ui/home/ExtractAudioScreen.kt:31` | Audio extraction flow. |
| Frame grab tool | `shared/kotlin/app/absentmotion/ui/home/FrameGrabScreen.kt:59` | Still frame capture flow. |
| GIF tool | `shared/kotlin/app/absentmotion/ui/home/GifScreen.kt:32` | GIF creation flow. |
| Merge tool | `shared/kotlin/app/absentmotion/ui/home/MergeScreen.kt:57` | Clip merge flow. |
| Smooth slow-mo tool | `shared/kotlin/app/absentmotion/ui/home/SmoothSlowmoScreen.kt:115` | Slow-motion planning and model gate flow. |
| Split layers tool | `shared/kotlin/app/absentmotion/ui/home/SplitLayersScreen.kt:150` | Subject split and part editor flow. |
| Trim tool | `shared/kotlin/app/absentmotion/ui/home/TrimScreen.kt:31` | Video trim flow. |
| Device send host | `shared/kotlin/app/absentmotion/ui/home/DeviceSend.kt:468` | Project sharing via code, QR and LAN picker. |
| User tools host | `shared/kotlin/app/absentmotion/ui/home/UserTools.kt:797` | Installed custom tool host and permission/review dialogs. |
| Editor | `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:98` | Editor route entry. Chooses wide or phone body. |
| Wide editor body | `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:116` | Wide layout with phone canvas preview, side panels and side rail. |
| Phone editor body | `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:384` | Portrait editor with top bar, preview, lower panel and timeline. |
| Preview canvas | `shared/kotlin/app/absentmotion/ui/editor/Preview.kt:423` | Preview surface, overlays, zoom, space view and gizmos. |
| Timeline | `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:393` | Track rows, clips, ruler, playhead and gestures. |
| Preset screen | `shared/kotlin/app/absentmotion/ui/editor/PresetScreen.kt:148` | Preset preview and save/load surface. |
| Cutout fix | `shared/kotlin/app/absentmotion/ui/editor/CutoutFixScreen.kt:618` | Cutout correction workspace. |
| Face session panel | `shared/kotlin/app/absentmotion/ui/editor/FaceEditor.kt:173` | Face tracking and object tracking editor surface. |
| Export screen | `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt:254` | Video, GIF, image and template export flow. |
| Preset share screen | `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt:1760` | Preset sharing and export flow. |
| Onboarding | `shared/kotlin/app/absentmotion/ui/onboarding/Onboarding.kt:144` | First-run onboarding steps. |
| Tutorial host | `shared/kotlin/app/absentmotion/ui/tutorial/TutorialHost.kt:104` | Spotlight, coach cards, offers and tutorial picker overlay. |

Android-only route-like screens: `CameraScreen:147` (`android/src/main/kotlin/app/absentmotion/ui/camera/CameraScreen.kt`, opened from `editor/MediaTab.kt:680`), `HelpScreen:57` (`android/src/main/kotlin/app/absentmotion/ui/home/HelpScreen.kt`), `UpdateDialog:63` and `UpdateFlowDialog:124` (`android/src/main/kotlin/app/absentmotion/ui/home/UpdateDialog.kt`), `UnsupportedPhone:111` (`android/src/main/kotlin/app/absentmotion/ui/home/UnsupportedPhone.kt`).

## 3. UI feature groups at a glance

- **Shell and root overlays:** `AppDialog.kt`, `HoldName.kt`, `RiskDialog.kt`, plus `adaptive/Adaptive.kt` and `adaptive/DeskLayout.kt`.
- **Home, library and sharing:** project grids, templates, community, tools, theme maker, settings, backup, crash logs, sharing and downloader. Largest files are `home/CommunityTab.kt` (1,581 lines), `home/HomeScreen.kt` (1,374 lines), and `home/SettingsDrawer.kt` (1,166 lines).
- **Editor:** 138 files, split into direct editor files, 14 desktop files, 12 effect-browser files and 34 parameter-panel files. Largest files are `editor/Timeline.kt` (3,381 lines), `editor/Preview.kt` (1,480 lines), `editor/effects/EffectBrowser.kt` (1,314 lines), `editor/panels/MoveTransformPanel.kt` (1,166 lines), and `editor/DrawingEditor.kt` (1,105 lines).
- **Export:** 6 files, 79 composables; `export/ExportScreen.kt` alone is 1,823 lines.
- **Onboarding, tutorial and theme:** 16 files across three areas, 97 composables, 4,337 lines.

## Appendix A — Complete shared UI file and composable inventory

Every `.kt` file under the shared UI tree is listed once. Each bullet gives `path:line-count` and all named `@Composable` declarations in that file as `Name:line`.

### A.1 Root UI files

- `shared/kotlin/app/absentmotion/ui/AppDialog.kt` (133 lines) — `AppDialog:57`, `DialogButtons:115`
- `shared/kotlin/app/absentmotion/ui/HoldName.kt` (158 lines) — `BoxScope.HoldName:53`
- `shared/kotlin/app/absentmotion/ui/RiskDialog.kt` (46 lines) — `RiskDialog:27`


### A.2 Adaptive

- `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt` (105 lines) — `AdaptiveWindow:52`, `Modifier.scrimTap:57`, `AdaptiveWindow:63`, `AppLogo:94`, `adaptiveWindowIsWide:101`
- `shared/kotlin/app/absentmotion/ui/adaptive/DeskLayout.kt` (29 lines) — no `@Composable` function


### A.3 Camera icons

- `shared/kotlin/app/absentmotion/ui/camera/CameraIcons.kt` (27 lines) — no `@Composable` function


### A.4 Editor direct

- `shared/kotlin/app/absentmotion/ui/editor/AddLibrary.kt` (79 lines) — `rememberAddLibrary:31`
- `shared/kotlin/app/absentmotion/ui/editor/AddPopup.kt` (448 lines) — `AddButton:108`, `AddPopup:130`, `TabPage:186`, `TabButton:218`, `ShapePages:242`, `Modifier.scrollShade:279`, `ProjectToolsGrid:304`, `TemplatePage:343`, `TemplateCell:373`, `QuickBar:385`, `QuickItem:396`, `ProjectToolsPreview:420`
- `shared/kotlin/app/absentmotion/ui/editor/AudioEffectsPanel.kt` (314 lines) — `AudioEffectsPanel:95`, `EffectList:129`, `EffectRow:167`, `EffectDetail:187`, `ParamSlider:234`, `ChoiceRow:279`, `FrameButton:295`
- `shared/kotlin/app/absentmotion/ui/editor/AudioIcons.kt` (33 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/AudioTab.kt` (425 lines) — `AudioTab:104`, `ActionTile:201`, `AccessNotice:216`, `SoundLibrary:226`, `shelfLabel:330`, `FilesRow:335`, `SoundLibraryEmpty:343`, `SoundRow:351`, `WaveformArt:375`
- `shared/kotlin/app/absentmotion/ui/editor/AudioTimeline.kt` (83 lines) — `LoadWaveforms:31`
- `shared/kotlin/app/absentmotion/ui/editor/BeatLinkSheet.kt` (272 lines) — `BeatLinkSheet:59`, `BeatTagPill:252`
- `shared/kotlin/app/absentmotion/ui/editor/BeatMarkerSheet.kt` (884 lines) — `BeatSheetShell:98`, `BeatSheetHeader:132`, `BeatWaveformPreview:157`, `BeatSegmentedRow:227`, `BeatSliderRow:268`, `BeatTempoChip:349`, `BeatIntensitySlider:370`, `BeatScrollingTimeline:432`, `BeatMarkerSheet:569`
- `shared/kotlin/app/absentmotion/ui/editor/BrushBrowser.kt` (281 lines) — `BrushBrowser:136`
- `shared/kotlin/app/absentmotion/ui/editor/CameraUi.kt` (153 lines) — `CameraTip:64`, `CameraMovesSheet:85`
- `shared/kotlin/app/absentmotion/ui/editor/CaptionsSheet.kt` (639 lines) — `CaptionsSheet:163`, `SetupScreen:321`, `LanguageBrowser:437`, `CaptionColours:466`, `ColumnScope.CenteredPanel:483`, `GroupTitle:491`, `PreviewSample:496`, `ColumnScope.ConfirmScreen:520`, `ColumnScope.WorkingScreen:538`, `Line:574`, `Choices:582`, `Steps:599`, `Action:610`, `SourcePickBar:621`
- `shared/kotlin/app/absentmotion/ui/editor/ChromeIcons.kt` (194 lines) — `TopButton:41`, `BarButton:47`, `LayerParentIcon:176`
- `shared/kotlin/app/absentmotion/ui/editor/CropOverlay.kt` (171 lines) — `CropAutoView:91`, `CropOverlay:126`
- `shared/kotlin/app/absentmotion/ui/editor/CutoutFixScreen.kt` (751 lines) — `CutoutFixScreen:618`, `CutoutFixContent:635`, `FixBar:652`, `BarPill:661`, `FixCanvas:669`, `FixControls:693`, `FixChoices:735`, `FixLabel:749`
- `shared/kotlin/app/absentmotion/ui/editor/DeskDrop.kt` (47 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/DrawingEditor.kt` (1,105 lines) — `DrawingEditor:136`, `DrawingSession:194`, `PointSession:203`, `PointTopBar:210`, `DrawingBar:246`, `DrawingTimeBar:274`, `FrameStepButton:304`, `EdgeSwipesOff:394`, `FreehandOverlay:417`, `FreehandSession:660`, `MaskControls:728`, `TopButton:740`, `DrawingTopRow:752`, `LayersPopup:770`, `SizeRow:796`, `ToolCells:813`, `SlimBar:825`, `BrushPopover:848`, `BrushDock:861`, `SideSliders:873`, `UprightSlider:893`, `FreehandPanel:912`, `BrushLookRows:963`, `BrushSettings:994`, `PercentRow:1021`, `ZoomGroup:1032`, `DrawColorPicker:1045`, `Modifier.dragPoint:1087`
- `shared/kotlin/app/absentmotion/ui/editor/DrawingIcons.kt` (140 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/DrawingKeys.kt` (85 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/EditorMenus.kt` (971 lines) — `MenuPopup:178`, `MenuRow:194`, `LayerMenu:233`, `TransformMenu:366`, `TransformControlsMenu:390`, `CopyPasteMenu:403`, `rememberProxied:481`, `rememberProxyMakeable:490`, `LabelColours:499`, `LabelSwatch:519`, `ProjectSettingsPopup:579`, `SettingsPanel:594`, `GroupSettingsPanel:747`, `AspectRow:769`, `AspectButton:784`, `AdvancedFold:797`, `SettingRow:811`, `Dropdown:828`, `PickRow:860`, `Swatch:875`, `CustomSize:896`, `SavedSizesButton:919`, `SizeField:952`
- `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt` (639 lines) — `EditorScreen:98`, `EditorSession:136`, `EditorUpkeep:149`, `EditorBody:164`, `EditorMain:195`, `SplitHost:255`, `SmoothSlowmoHost:274`, `CutoutFixHost:305`, `UserToolPanel:312`, `EditorTools:327`, `SlideOver:371`, `PhoneEditorBody:384`, `liftsForKeyboard:438`, `EditorState.showsTools:463`, `LowerPanels:466`, `Playback:516`, `PlaybackLoop:526`
- `shared/kotlin/app/absentmotion/ui/editor/EditorTopBar.kt` (287 lines) — `EditorTopBar:79`, `RowScope.GroupCrumbs:226`, `Modifier.crumbHover:246`, `NameField:253`
- `shared/kotlin/app/absentmotion/ui/editor/ElementUi.kt` (195 lines) — `rememberStore:66`, `rememberSaveToMyElements:82`, `ElementPicker:95`, `ElementCard:126`, `ElementProperties:140`, `PropertyButton:188`
- `shared/kotlin/app/absentmotion/ui/editor/FaceEditor.kt` (183 lines) — `FaceOverlay:57`, `FaceLooking:68`, `ObjectOverlay:107`, `FacePanel:151`, `FaceSession:173`
- `shared/kotlin/app/absentmotion/ui/editor/FavouriteStar.kt` (40 lines) — `FavouriteStar:24`
- `shared/kotlin/app/absentmotion/ui/editor/FontBrowser.kt` (559 lines) — `FontBrowser:65`, `GridSlider:340`, `DrawerLabel:370`, `FontIconButton:406`, `rememberFontFamily:414`, `FontPreview:423`, `SectionDivider:434`, `AddButton:443`, `DaFontPanel:454`
- `shared/kotlin/app/absentmotion/ui/editor/GestureEdges.kt` (30 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/GradientHandles.kt` (63 lines) — `GradientHandles:18`
- `shared/kotlin/app/absentmotion/ui/editor/HandleHit.kt` (20 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/HistoryNotes.kt` (178 lines) — `HistoryNotes:80`, `SmoothUpdates:88`, `HistoryNoteRow:114`
- `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt` (917 lines) — `LayerTools:164`, `PanelRail:291`, `RailButton:305`, `TileRows:325`, `SmallTool:467`, `ToolButton:483`, `LayerPanel:514`, `FrameButton:774`, `ValueKeypad:782`, `KeypadBox:866`, `KeyGrid:883`, `KeyCap:907`, `KeyText:914`
- `shared/kotlin/app/absentmotion/ui/editor/LevelMeter.kt` (90 lines) — `LevelMeter:27`, `LevelMeter:30`, `LevelMeter:33`, `masterLevels:41`, `levels:48`
- `shared/kotlin/app/absentmotion/ui/editor/LiveLinkUi.kt` (518 lines) — `BoxScope.LiveEditorLink:222`, `BannerShell:250`, `BannerButton:259`, `LockBanner:267`, `ActiveChip:284`, `HostDialog:293`, `LiveLinkPhoneHost:329`, `PhoneList:342`, `PhoneScan:375`, `PhoneType:393`, `PhoneConnecting:420`, `PhoneProblem:440`, `timeLeft:450`, `LiveLinkRow:461`, `LiveLinkSettingsDialog:468`
- `shared/kotlin/app/absentmotion/ui/editor/LoopSheet.kt` (146 lines) — `refLabel:50`, `LoopSheet:64`
- `shared/kotlin/app/absentmotion/ui/editor/MediaBrowser.kt` (307 lines) — `MediaBrowser:108`, `Header:193`, `Drop:235`, `Stage:243`, `CutStrip:264`
- `shared/kotlin/app/absentmotion/ui/editor/MediaIcons.kt` (42 lines) — `MediaGridIcon:16`, `MediaAlbumArrow:26`, `MediaPlayIcon:34`
- `shared/kotlin/app/absentmotion/ui/editor/MediaInbox.kt` (161 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/MediaInfoDialog.kt` (97 lines) — `MediaInfoDialog:32`
- `shared/kotlin/app/absentmotion/ui/editor/MediaPicks.kt` (179 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/MediaTab.kt` (699 lines) — `MediaTab:424`, `MediaTile:562`, `BoxScope.MediaPickBar:594`, `AddOrderIcons:616`, `AddOrderNames:632`, `ColumnScope.MediaSquare:663`, `EditorCamera:677`
- `shared/kotlin/app/absentmotion/ui/editor/Meters.kt` (186 lines) — `MasterMeter:116`, `DeskMasterMeter:131`, `MeterReadout:139`, `ChannelMeter:152`, `Bar:167`
- `shared/kotlin/app/absentmotion/ui/editor/MidiMarkersDialog.kt` (104 lines) — `MidiMarkersDialog:57`
- `shared/kotlin/app/absentmotion/ui/editor/MissingMedia.kt` (178 lines) — `MissingMediaCheck:89`
- `shared/kotlin/app/absentmotion/ui/editor/MotionPreviews.kt` (497 lines) — `rememberMotionPictures:121`
- `shared/kotlin/app/absentmotion/ui/editor/MotionSheets.kt` (538 lines) — `TransitionButton:145`, `AnimateButton:176`, `TransitionSheet:210`, `TransitionSheet:214`, `AnimationSheet:274`, `AnimationSheet:278`, `AnimationChoices:286`, `CategoryRow:363`, `CategoryChip:379`, `MotionSheet:408`, `TileGrid:435`, `Tile:457`, `DurationLine:504`, `rememberClock:536`
- `shared/kotlin/app/absentmotion/ui/editor/PanelIcons.kt` (115 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/PasteStylePanel.kt` (242 lines) — `StylePasteHost:64`, `PasteStylePopup:100`, `PasteStylePanel:124`, `StyleToggleTile:178`, `StyleToggleRow:209`, `ActionTextButton:227`
- `shared/kotlin/app/absentmotion/ui/editor/PlayBar.kt` (52 lines) — `PlayBar:30`
- `shared/kotlin/app/absentmotion/ui/editor/PlaybackControl.kt` (73 lines) — `PlaybackControl:34`
- `shared/kotlin/app/absentmotion/ui/editor/PointEditor.kt` (506 lines) — `PointOverlay:126`, `PointPanel:317`, `PanelButton:352`, `Trackpad:357`, `LockButton:438`, `ContourArrow:449`, `PointList:461`, `HandleChip:487`, `PlusCell:499`
- `shared/kotlin/app/absentmotion/ui/editor/PresetScreen.kt` (433 lines) — `PresetScreen:148`, `Scrubber:353`, `RenamePresetDialog:395`, `PresetSavedDialog:413`
- `shared/kotlin/app/absentmotion/ui/editor/Preview.kt` (1,480 lines) — `previewFacts:259`, `Preview:423`, `SpaceHud:894`, `SpaceTools:914`, `SpaceToolButton:931`, `CanvasZoomHud:939`, `SwipeHint:984`, `MultiSelectionBox:1182`, `rememberZoomGlide:1237`, `ColliderOverlay:1377`, `ColliderDots:1418`, `LayerPointsOverlay:1443`
- `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt` (183 lines) — `PreviewModePanel:55`, `ModeCell:89`, `ZoomBlock:98`, `PixelIcon:133`, `GridIcon:145`, `SoloIcon:150`, `CameraIcon:162`, `CanvasZoomIcon:174`
- `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt` (734 lines) — `RecordSheet:130`, `RoundIconButton:659`, `TakeSeekBar:686`
- `shared/kotlin/app/absentmotion/ui/editor/RecordingKeyframeButton.kt` (69 lines) — `RecordingKeyframeButton:29`
- `shared/kotlin/app/absentmotion/ui/editor/ReframeSheet.kt` (90 lines) — `ReframeSheet:39`, `Heading:85`
- `shared/kotlin/app/absentmotion/ui/editor/RenderPreview.kt` (327 lines) — `PreRenderCell:127`, `PreRenderBadge:171`, `CachedFrame:184`, `CacheFollower:193`, `previewNotes:217`, `RenderPreviewNotes:250`, `AutomaticPreview:284`, `Note:320`
- `shared/kotlin/app/absentmotion/ui/editor/Reorder.kt` (199 lines) — `rememberHaptic:46`, `rememberReorder:52`, `Modifier.reorderSlot:145`, `Modifier.reorderLift:162`, `Modifier.reorderGrip:180`
- `shared/kotlin/app/absentmotion/ui/editor/RowDrag.kt` (59 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/SafeZones.kt` (35 lines) — `SafeZoneOverlay:27`
- `shared/kotlin/app/absentmotion/ui/editor/SearchField.kt` (133 lines) — `debounced:75`, `SearchField:85`, `NoMatches:127`
- `shared/kotlin/app/absentmotion/ui/editor/SelectionIcons.kt` (55 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/ShapeThumbnail.kt` (142 lines) — `ShapeThumbnail:27`, `layerPicture:40`, `LayerThumbnail:44`, `FrameThumbnail:60`, `ShapeIcon:78`, `rememberShapePicture:88`, `mediaStripPicture:116`
- `shared/kotlin/app/absentmotion/ui/editor/SoundShelfGrid.kt` (99 lines) — `SoundShelfGrid:49`, `SoundShelfTile:71`
- `shared/kotlin/app/absentmotion/ui/editor/SoundTracksDialog.kt` (74 lines) — `SoundTracksDialog:34`, `TrackRow:65`
- `shared/kotlin/app/absentmotion/ui/editor/StillLayer.kt` (13 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/StretchSheet.kt` (118 lines) — `StretchSheet:58`
- `shared/kotlin/app/absentmotion/ui/editor/StructureUi.kt` (639 lines) — `ObjectTile:140`, `rememberObjectImport:155`, `ObjectPage:194`, `ObjectTiles:203`, `MultiBar:358`, `MultiTopBar:493`, `SelectionButton:582`, `ChoiceList:590`, `ParentMenu:608`, `MultiParentMenu:618`
- `shared/kotlin/app/absentmotion/ui/editor/TextEditor.kt` (420 lines) — `TextFontBrowser:93`, `TextEditor:105`, `TextContent:240`, `FontStrip:284`, `FontStyleRows:314`, `axisLabel:386`, `AxisName:395`, `AxisValue:399`, `AxisRow:406`
- `shared/kotlin/app/absentmotion/ui/editor/TextIcons.kt` (50 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/ThumbnailIdentity.kt` (34 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt` (3,381 lines) — `timelineFacts:359`, `Timeline:393`, `TimingStrip:520`, `TimelineSurface:542`, `DesktopTimelineMenu:548`, `LockMenu:655`, `MarkSheet:671`, `DesktopTimelineRename:706`, `RowSemantics:728`, `TrackSemantics:759`, `HeaderPictures:815`
- `shared/kotlin/app/absentmotion/ui/editor/TimelineIcons.kt` (51 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/ToolEditor.kt` (139 lines) — `rememberToolButtons:67`, `ToolTicks:98`, `rememberToolBadges:121`, `ToolBadges:129`
- `shared/kotlin/app/absentmotion/ui/editor/TrackEditor.kt` (226 lines) — `TrackOverlay:67`, `TrackPanel:143`, `Choices:177`, `TargetChoice:194`, `ActionChip:214`, `TrackSession:223`
- `shared/kotlin/app/absentmotion/ui/editor/VideoThumbnails.kt` (146 lines) — `videoLayerPicture:66`, `videoStripPicture:72`
- `shared/kotlin/app/absentmotion/ui/editor/VoiceSheet.kt` (174 lines) — `VoiceSheet:67`, `Picked:170`
- `shared/kotlin/app/absentmotion/ui/editor/VolumePanel.kt` (197 lines) — `VolumePanel:88`, `VolumeMain:103`, `VolumeSlider:159`
- `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt` (424 lines) — `WideEditorBody:116`, `RailKeyControls:175`, `RailTimeTools:207`, `RailEditorBody:226`, `BoxScope.SideFrame:375`, `SidePanels:384`, `PhoneScreen:394`


### A.5 Editor desktop

- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskChrome.kt` (228 lines) — `Modifier.deskCursor:66`, `DeskCursorHost:70`, `SizedBox:75`, `modalFade:84`, `DeskDialog:97`, `deskShortcut:134`, `DeskIcon:139`, `DeskSheetHost:145`, `DeskTip:163`, `DeskNameField:168`, `DeskParentButton:196`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskEmbed.kt` (42 lines) — `DeskTemplateEmbed:22`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskFolderIcon.kt` (40 lines) — `rememberDeskFolderIcon:33`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskFolders.kt` (137 lines) — `ColumnScope.DeskFolderContent:52`, `DeskFolderRow:100`, `DeskFolderTile:115`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskLibrary.kt` (410 lines) — `DeskLibraryRail:89`, `DeskLibrary:111`, `DeskGrid:151`, `DeskTile:160`, `DeskProjectTools:187`, `DeskToolRow:195`, `DeskIconTile:211`, `Modifier.deskDrag:216`, `DeskContext:292`, `DeskObjects:325`, `DeskElementPicker:351`, `DeskTemplates:388`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskMedia.kt` (166 lines) — `DeskMedia:40`, `DeskAudio:75`, `Modifier.libraryDropZone:128`, `AskOnce:136`, `DeskFileAction:150`, `deskRemove:157`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskMulti.kt` (186 lines) — `DeskToolTile:71`, `DeskMulti:98`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskProject.kt` (264 lines) — `DeskProject:54`, `DeskProjectPanel:67`, `DeskHeading:103`, `DeskSettings:108`, `DeskSetting:174`, `DeskChip:182`, `DeskSwatch:189`, `DeskSelect:200`, `DeskSavedSizes:215`, `DeskNumber:242`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskScrollbar.kt` (131 lines) — `Modifier.deskVerticalScroll:38`, `Modifier.deskScrollbar:42`, `Modifier.deskScrollbar:46`, `Modifier.deskScrollbar:59`, `Modifier.bar:77`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskSoundBrowser.kt` (153 lines) — `DeskSoundBrowser:43`, `DeskSoundRow:127`
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskTimelineControls.kt` (8 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskTimelineRuler.kt` (24 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/desk/DeskWorkspace.kt` (417 lines) — `DeskWorkspace:82`, `DeskWorkspaceBody:90`, `DeskDropGhost:212`, `DeskDivider:225`, `DeskInspectorRail:259`, `RowScope.DeskTopBar:270`, `DeskTimecode:291`, `DeskTransport:297`, `DeskInspector:342`, `DeskLayerArea:380`
- `shared/kotlin/app/absentmotion/ui/editor/desk/ShortcutMenu.kt` (129 lines) — `ShortcutItems:42`, `ShortcutMenuBox:104`


### A.6 Editor effects

- `shared/kotlin/app/absentmotion/ui/editor/effects/AddedEffectDialogs.kt` (748 lines) — `rememberAddedEffectPicker:513`, `AddedEffectDialogs:522`, `EffectTotal:601`, `ProjectEffectsDialog:619`, `EffectDialogButton:715`, `AddedEffectPreviewRow:718`
- `shared/kotlin/app/absentmotion/ui/editor/effects/AiBrowser.kt` (718 lines) — `AiBackdrop:119`, `AiTile:202`, `SubjectPicker:254`, `AiVideoDialog:292`, `missingBytes:341`, `AiStemsDialog:345`, `AiDepthDialog:362`, `AiChoice:381`, `AiNoiseDialog:393`, `AiCutoutDialog:426`, `CutoutQualityChoice:456`, `AiEnhanceDialog:511`, `EnhanceSwitch:598`, `AiProgressDialog:606`, `AiSmoothDialog:636`, `Pills:703`
- `shared/kotlin/app/absentmotion/ui/editor/effects/AiMarkRow.kt` (77 lines) — `AiMarkRow:54`
- `shared/kotlin/app/absentmotion/ui/editor/effects/AudioBrowser.kt` (114 lines) — `AudioBackdrop:47`, `AudioTile:65`, `AudioFolderTile:75`, `WaveRow:91`
- `shared/kotlin/app/absentmotion/ui/editor/effects/EffectBrowser.kt` (1,314 lines) — `rememberRecommended:316`, `NeonLabel:346`, `AnimatedNewCategoryLabel:356`, `EffectBrowser:389`, `BrowserBody:402`, `BrowserButton:854`, `SectionHeading:862`, `PackMergeMenu:874`, `RecommendedEffects:895`, `DeskEffectsHome:922`, `EffectsCategoryTile:959`, `DeskTab:999`, `EffectTile:1006`, `packCovers:1048`, `OfficialPackTile:1129`, `FolderCategoryTile:1164`, `AddedCreatorTile:1179`, `AddedCreatorMenu:1201`, `BoxScope.AddedThumbnailBadge:1216`, `AddedEffectBadge:1222`, `AddEffectTile:1227`, `AddedEffectsEmpty:1236`, `Thumbnail:1249`, `Modifier.effectSwipe:1278`
- `shared/kotlin/app/absentmotion/ui/editor/effects/EffectIcons.kt` (33 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/effects/EffectPage.kt` (162 lines) — `EffectPage:76`, `SettingNames:135`, `PageTitle:149`, `EffectShow:152`
- `shared/kotlin/app/absentmotion/ui/editor/effects/EffectPages.kt` (136 lines) — `Modifier.pageSwipe:56`, `PageDots:92`
- `shared/kotlin/app/absentmotion/ui/editor/effects/EnhanceCompare.kt` (196 lines) — `EnhanceCompare:138`
- `shared/kotlin/app/absentmotion/ui/editor/effects/MediaLooks.kt` (39 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/effects/QuickEffectsPalette.kt` (681 lines) — `QuickEffectsPalette:302`, `QuickEffectRow:594`
- `shared/kotlin/app/absentmotion/ui/editor/effects/RemoveDialog.kt` (302 lines) — `AiRemoveDialog:143`, `RemovePicker:256`


### A.7 Editor panels

- `shared/kotlin/app/absentmotion/ui/editor/panels/AdjustTextPanel.kt` (93 lines) — `AdjustTextPanel:65`
- `shared/kotlin/app/absentmotion/ui/editor/panels/BlendingPanel.kt` (267 lines) — `BlendingPanel:93`, `MaskBrushRows:187`, `Tick:204`, `Chevron:209`, `OpacitySlider:223`
- `shared/kotlin/app/absentmotion/ui/editor/panels/BoneDynamicsSheet.kt` (122 lines) — `BoneDynamicsSheet:50`
- `shared/kotlin/app/absentmotion/ui/editor/panels/BonesSection.kt` (199 lines) — `RowScope.BoneChoice:116`, `BoneRow:124`, `BonesSection:130`, `JointRow:166`
- `shared/kotlin/app/absentmotion/ui/editor/panels/BorderShadowPanel.kt` (596 lines) — `BorderShadowLifetime:114`, `sizeParam:131`, `alphaParam:133`, `positionParam:135`, `BorderShadowTabs:152`, `BorderShadowPanel:171`, `RailBorderShadowTabs:197`, `ColourEditor:226`, `TitleRow:254`, `ColourRow:271`, `StrokeTab:283`, `Choices:364`, `EndPicker:468`, `BorderTab:500`, `Folding:571`, `ShadowTab:582`
- `shared/kotlin/app/absentmotion/ui/editor/panels/CameraPanel.kt` (378 lines) — `CameraPanel:126`, `SortRow:155`, `LookAtRows:212`, `ViewCone:249`, `CameraSizeTab:287`, `FieldRows:335`, `NumberRow:348`, `SwitchRow:364`, `Choice:372`
- `shared/kotlin/app/absentmotion/ui/editor/panels/CardSwap.kt` (73 lines) — `CardSwap:34`, `Modifier.cardBounds:48`, `Modifier.cardAway:62`
- `shared/kotlin/app/absentmotion/ui/editor/panels/ColorFillPanel.kt` (572 lines) — `ColorFillPanel:85`, `MediaFitRow:116`, `FillTabs:136`, `RowScope.FillTab:184`, `ColorPicker:206`, `ColumnScope.PickerButton:248`, `MiniPickerIcon:253`, `PaletteView:270`, `MiniPicker:345`, `RelativeRingDrag:462`, `RelativeDiscDrag:507`, `DragArea:549`
- `shared/kotlin/app/absentmotion/ui/editor/panels/CropPanel.kt` (327 lines) — `CropPanel:97`, `CropPageContent:259`, `SideButton:310`, `CropButton:318`
- `shared/kotlin/app/absentmotion/ui/editor/panels/EasingIcons.kt` (140 lines) — `LoopStepIcon:36`, `ReverseIcon:48`, `ChevronIcon:60`, `CurveThumb:72`
- `shared/kotlin/app/absentmotion/ui/editor/panels/EasingPanel.kt` (564 lines) — `EasingPanel:113`, `ColumnScope.Cell:141`, `LeftColumn:149`, `Graph:221`, `CyclicBar:286`, `CyclicRow:336`, `CyclicModeChip:354`, `StretchButton:364`, `Presets:427`, `Families:461`, `OverflowMenu:493`, `MenuRow:511`, `MyCurves:530`
- `shared/kotlin/app/absentmotion/ui/editor/panels/EdgePanel.kt` (62 lines) — `EdgeSlider:32`, `EdgePanel:47`
- `shared/kotlin/app/absentmotion/ui/editor/panels/EditShapePanel.kt` (376 lines) — `EditShapePanel:68`, `AdvancedRow:96`, `LabelTile:168`, `ValueTile:182`, `NumberRow:192`, `PairRow:217`, `CountRow:260`, `CountSlider:301`, `ToggleRow:347`
- `shared/kotlin/app/absentmotion/ui/editor/panels/EffectSettings.kt` (1,045 lines) — `EffectSettings:111`, `EffectRow:180`, `rowCut:265`, `sectionTitle:282`, `SectionBar:305`, `MixPiecesRow:322`, `PropertyLabel:332`, `EffectNumbers:355`, `EffectWheel:449`, `HotColorWheel:501`, `EffectSlider:569`, `ValueBox:621`, `BlipVoice:628`, `AudioSourceRow:642`, `TextPhysicsColliderRow:648`, `LayerPickRow:656`, `EffectChoice:686`, `EffectText:747`, `EffectPalette:765`, `FaceTrackRow:807`, `StabilizerRow:870`, `PaletteButton:902`, `PalettePresetRow:908`, `PaletteStrip:916`, `PaletteSwatches:933`, `EffectColor:975`, `Swatches:1028`
- `shared/kotlin/app/absentmotion/ui/editor/panels/EffectsPanel.kt` (551 lines) — `EffectsPanel:102`, `CopyEffectsDialog:294`, `EffectAccordionItem:319`, `EffectHeaderActions:455`, `Modifier.deleteWhenHovered:531`, `EffectFrameButton:545`
- `shared/kotlin/app/absentmotion/ui/editor/panels/FrameGrid.kt` (169 lines) — `FrameGridButton:74`, `FrameGrid:82`, `FrameCell:123`, `GridTool:142`, `RowScope.Choice:150`, `FitText:167`
- `shared/kotlin/app/absentmotion/ui/editor/panels/FramePanel.kt` (128 lines) — `FramePanel:53`, `FrameStrip:99`, `Part:115`, `Step:122`
- `shared/kotlin/app/absentmotion/ui/editor/panels/FullColorPicker.kt` (399 lines) — `FullColorPicker:104`, `FullColorPicker:116`, `TopTab:226`, `Wheel:231`, `ColourCard:277`, `HexText:285`, `SliderRow:295`, `EyedropperLoupe:342`
- `shared/kotlin/app/absentmotion/ui/editor/panels/GradientPanel.kt` (95 lines) — `GradientPanel:46`
- `shared/kotlin/app/absentmotion/ui/editor/panels/InlineValue.kt` (278 lines) — `slot:82`, `InlineValue:145`, `TypedValue:221`, `DeskTypedValue:226`, `HexField:248`
- `shared/kotlin/app/absentmotion/ui/editor/panels/LightPanel.kt` (110 lines) — `LightPanel:56`, `numbers:89`
- `shared/kotlin/app/absentmotion/ui/editor/panels/ModelPanel.kt` (50 lines) — `ModelPanel:32`
- `shared/kotlin/app/absentmotion/ui/editor/panels/ModelPosePanel.kt` (129 lines) — `PosePanel:66`
- `shared/kotlin/app/absentmotion/ui/editor/panels/ModelTexturesPanel.kt` (197 lines) — `rememberModelFacts:75`, `TexturesPanel:92`, `MaterialRow:158`, `RowPill:191`
- `shared/kotlin/app/absentmotion/ui/editor/panels/MoveTransformPanel.kt` (1,166 lines) — `MoveTransformPanel:137`, `PositionTab:184`, `MovePadGuide:308`, `ValueCell:315`, `TrackpadCorners:404`, `RotationTab:423`, `LegacyRotationTab:471`, `layerBox:557`, `TransformSummary:570`, `SizeTab:599`, `SkewTab:679`, `TiltTab:726`, `PivotTab:793`, `pivotHandle:850`, `FlipHint:876`, `AxesTab:881`, `TrackpadHint:926`, `FollowSnaps:1019`
- `shared/kotlin/app/absentmotion/ui/editor/panels/NumberText.kt` (22 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/editor/panels/PaletteSheet.kt` (309 lines) — `rememberPaletteLibrary:80`, `ColourPalette.label:98`, `PaletteChip:101`, `PaletteSheet:144`, `PaletteRow:180`, `PaletteEditor:194`, `SheetChip:300`
- `shared/kotlin/app/absentmotion/ui/editor/panels/PanelParts.kt` (422 lines) — `PhoneFit:87`, `PanelIcon:117`, `NumberBox:123`, `Caption:142`, `RulerSpinner:166`, `Modifier.typeOnDoubleTap:358`, `DoubleTapToType:382`
- `shared/kotlin/app/absentmotion/ui/editor/panels/PathPins.kt` (250 lines) — `TextPathHint:117`, `PuppetSection:159`, `rememberPinsFull:245`
- `shared/kotlin/app/absentmotion/ui/editor/panels/SpeedCurvePanel.kt` (363 lines) — `CurvePresets:110`, `CurveTile:128`, `SpeedCurveEditor:161`, `CurveGraph:215`, `CurveStrip:248`
- `shared/kotlin/app/absentmotion/ui/editor/panels/SpeedPanel.kt` (579 lines) — `SpeedPanel:135`, `SmoothButton:177`, `SpeedTabs:187`, `RemapTime:207`, `RemapPresetButton:260`, `RemapGraph:283`, `NormalSpeed:380`, `MethodChip:423`, `SpeedValue:450`, `RampChip:462`, `RetimeButtons:483`, `RetimeGlyph:512`, `StretchRow:544`, `StretchButton:556`
- `shared/kotlin/app/absentmotion/ui/editor/panels/SpriteControllerPanel.kt` (821 lines) — `SpriteControllerPanel:179`, `SizeHandle:216`, `TimeBar:258`, `RecordLoop:326`, `SteerPad:381`, `Joystick:396`, `RecordButton:466`, `HoldButton:478`, `SpriteSetup:499`, `StateTile:645`, `SettingRow:661`, `Chip:669`, `Choice:679`, `rememberSpriteImage:704`, `SpriteThumb:713`, `RenameStateDialog:733`, `SpriteSheetDialog:748`, `GridStepper:811`
- `shared/kotlin/app/absentmotion/ui/editor/panels/StyleParts.kt` (208 lines) — `NativeOverlayLayer:78`, `ThinSwitch:92`, `ThinSlider:115`, `PanelSwitch:145`, `ColourSwatch:148`, `EndGlyph:174`
- `shared/kotlin/app/absentmotion/ui/editor/panels/Turning.kt` (184 lines) — `TurnHook:128`, `TurnTab:137`


### A.8 Export

- `shared/kotlin/app/absentmotion/ui/export/ExportDone.kt` (101 lines) — `DoneScreen:31`, `BottomButton:87`
- `shared/kotlin/app/absentmotion/ui/export/ExportIcons.kt` (56 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/export/ExportPreview.kt` (414 lines) — `ExportMediaPreview:104`, `Modifier.fadeInWhen:116`, `StillImage:122`, `SequencePreview:142`, `StepButton:156`, `GifPreview:164`, `FilePreview:192`, `VideoPreview:207`, `SeekBar:390`
- `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt` (1,823 lines) — `ExportScreen:254`, `AiSmoothHint:442`, `TitleBar:471`, `CustomizeButton:484`, `freeText:492`, `InfoBlock:499`, `InfoRow:515`, `Divider:525`, `ScrollArea:530`, `TemplateToggle:545`, `ExportSwitch:560`, `ExportBar:572`, `OptionCard:590`, `SizedOptionCard:602`, `Radio:634`, `GifBadge:645`, `ResolutionDropdown:655`, `PageFrame:676`, `VideoPage:688`, `VideoFields:715`, `AudioSettingsPage:751`, `AudioFields:763`, `EvenLoudness:785`, `AudioOnlyPage:791`, `AudioOnlyFields:805`, `WarningCard:832`, `Field:847`, `RangeField:871`, `FileNameField:896`, `Hint:922`, `Ends:927`, `NavRow:937`, `Segments:954`, `StepSlider:977`, `ExportSlider:981`, `FrameRateField:1006`, `SmoothingFields:1015`, `FormatPage:1041`, `FormatFields:1058`, `Chips:1105`, `Chip:1112`, `BoxScope.RunningPanel:1121`, `leftText:1149`, `RunningTitle:1152`, `DeskExport:1173`, `DeskStat:1379`, `DeskButton:1387`, `KindChip:1396`, `DeskStill:1409`, `BundlePage:1429`, `BundleFields:1444`, `SaveInField:1471`, `CommunityFields:1496`, `TextBox:1564`, `ThumbnailPicker:1605`, `PickerStill:1665`, `SquareChooser:1738`, `PresetShareScreen:1760`, `PlaceholderField:1766`, `PlaceholderRow:1800`, `PresetStill:1813`
- `shared/kotlin/app/absentmotion/ui/export/ExportSession.kt` (718 lines) — `rememberNotifyAsk:162`, `rememberExportSession:216`, `rememberPresetShare:708`
- `shared/kotlin/app/absentmotion/ui/export/SmoothingHelp.kt` (86 lines) — `SmoothingHelp:42`, `Section:59`, `aiSmoothEstimate:67`, `aiSmoothNote:79`


### A.9 Home

- `shared/kotlin/app/absentmotion/ui/home/AboutScreen.kt` (280 lines) — `AboutScreen:72`, `AboutPage:88`, `DiscordButton:159`, `BrandButton:163`, `Link:177`, `Body:186`, `TitleBar:189`, `LicencesPage:208`
- `shared/kotlin/app/absentmotion/ui/home/BackupUi.kt` (257 lines) — `BackupRows:70`
- `shared/kotlin/app/absentmotion/ui/home/CommunityGuidelines.kt` (27 lines) — `CommunityGuidelines:19`
- `shared/kotlin/app/absentmotion/ui/home/CommunityTab.kt` (1,581 lines) — `CommunityBrowseControls:385`, `CommunityShareCard:472`, `CommunityFormLine:506`, `CommunityTab:517`, `ToolCommunityLogo:680`, `ThemeCommunityPreview:689`, `CommunityErrorState:710`, `CommunityMessageState:760`, `CommunityCategoryBar:789`, `CommunityItemsPage:843`, `CommunityDayHeader:920`, `CommunityGridCard:927`, `CommunityItemSheet:994`, `CommunityEffectTotal:1160`, `CommunityItemDetails:1166`, `CommunityEffectTiles:1241`, `CommunityPackBundleSheet:1270`, `CommunityBundleEffectTiles:1452`, `CommunityEffectThumb:1476`, `communityDownloadLabel:1490`, `CommunityDownloadBadge:1497`, `CommunitySkeletonGrid:1558`, `communityCells:1580`
- `shared/kotlin/app/absentmotion/ui/home/CompatibleNotes.kt` (49 lines) — `LowMemoryNotice:23`, `compatibleNote:44`
- `shared/kotlin/app/absentmotion/ui/home/CompressScreen.kt` (450 lines) — `CompressScreen:114`, `ResultPreview:229`, `PickCard:279`, `CompressBar:322`, `BarText:379`, `CustomPanel:383`, `Label:431`, `Chips:434`, `ToolChip:441`
- `shared/kotlin/app/absentmotion/ui/home/ConvertImageScreen.kt` (59 lines) — `ConvertImageScreen:25`
- `shared/kotlin/app/absentmotion/ui/home/CrashLogsUi.kt` (163 lines) — `CrashLogsScreen:61`, `CrashList:80`, `CrashDetails:131`
- `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt` (882 lines) — `DeskHome:137`, `DeskHeader:293`, `ImportMore:372`, `DeskTab:386`, `ProjectsPane:396`, `rememberProjectThumb:597`, `DeskCard:611`, `DeskEmpty:679`, `DeskConfirm:704`, `DeskImportReport:719`, `DeskTemplates:741`, `DeskRename:828`, `rememberHomePicture:850`, `Modifier.timelineBack:864`, `HomePicture:878`
- `shared/kotlin/app/absentmotion/ui/home/DeskKit.kt` (299 lines) — `DeskModal:80`, `DeskDialogHeader:139`, `DeskDivider:149`, `DeskIconButton:154`, `DeskButton:165`, `DeskMenuSurface:203`, `DeskPopupMenu:212`, `DeskMenuItem:220`, `DeskMenuDivider:237`, `Modifier.onSecondaryPress:242`, `DeskDropdown:259`, `DeskMessage:291`
- `shared/kotlin/app/absentmotion/ui/home/DeskNewProject.kt` (328 lines) — `DeskNewProject:71`, `TypeToggle:154`, `Segment:165`, `NameRow:174`, `AspectTile:193`, `FormRow:213`, `Swatch:224`, `CustomSize:231`, `NumberField:241`, `DeskSavedSizes:254`, `DeskSizeName:304`
- `shared/kotlin/app/absentmotion/ui/home/DeviceSend.kt` (849 lines) — `DeviceSendHost:468`, `factsText:482`, `ProjectLine:489`, `PlanLine:508`, `QrCode:517`, `CodeServer:530`, `CodeBox:539`, `CodeHints:548`, `FullPage:571`, `DarkPanel:587`, `CodeScreen:599`, `ScanScreen:643`, `Finder:659`, `MovingDialog:674`, `DoneDialog:715`, `ProblemDialog:750`, `HelpDialog:773`, `SendScreen:789`, `SendRow:829`
- `shared/kotlin/app/absentmotion/ui/home/EmptyProjectsArt.kt` (90 lines) — `EmptyProjectsArt:21`
- `shared/kotlin/app/absentmotion/ui/home/EnhanceImageScreen.kt` (137 lines) — `EnhanceImageScreen:52`
- `shared/kotlin/app/absentmotion/ui/home/ExtractAudioScreen.kt` (92 lines) — `ExtractAudioScreen:31`
- `shared/kotlin/app/absentmotion/ui/home/FoldersUi.kt` (390 lines) — `rememberFolderSave:113`, `FolderDialogs:125`, `FolderLine:180`, `FolderNameDialog:192`, `folderCount:221`, `FolderPictures:224`, `FolderCard:237`, `FolderFact:277`, `EmptyFolder:285`, `MovePill:295`, `Modifier.dragsToFolders:324`, `BoxScope.FolderDragGhost:364`
- `shared/kotlin/app/absentmotion/ui/home/FrameGrabScreen.kt` (122 lines) — `FrameGrabScreen:59`
- `shared/kotlin/app/absentmotion/ui/home/GifScreen.kt` (89 lines) — `GifScreen:32`
- `shared/kotlin/app/absentmotion/ui/home/HomeIcons.kt` (107 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/HomeImport.kt` (309 lines) — `HomeImportRow:64`, `importStyle:79`, `importLines:82`, `importTextSize:85`, `LinkImportButton:115`, `LinkCameraScan:198`, `LinkMenuRow:216`, `HomeImportButton:228`, `homeFileDropArea:242`, `HomeImportPillHost:285`, `ToastPill:302`
- `shared/kotlin/app/absentmotion/ui/home/HomeScreen.kt` (1,374 lines) — `HomeScreen:204`, `TopBar:454`, `SelectionBar:514`, `BarButton:534`, `HomeSearchField:542`, `SearchButton:548`, `ProjectsPane:562`, `ImportDialog:742`, `ImportButtons:774`, `ImportReports:782`, `CommunityCard:794`, `DateLabel:823`, `Chips:868`, `ListHeader:880`, `SortRow:911`, `ProjectCard:922`, `BoxScope.SquareProject:1014`, `BoxScope.SquareCaption:1035`, `MenuRow:1051`, `Fact:1108`, `rememberThumb:1134`, `Thumbnail:1156`, `EmptyState:1184`, `promptText:1219`, `BottomBar:1245`, `BarItem:1320`, `RefMenu:1343`
- `shared/kotlin/app/absentmotion/ui/home/HomeTitle.kt` (109 lines) — `HomeTitle:55`
- `shared/kotlin/app/absentmotion/ui/home/Hover.kt` (42 lines) — `Modifier.hoverFill:27`, `Modifier.deskPress:35`
- `shared/kotlin/app/absentmotion/ui/home/HttpCache.kt` (48 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/InstallSite.kt` (33 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/MergeScreen.kt` (134 lines) — `MergeScreen:57`, `ClipRow:104`, `RowButton:126`
- `shared/kotlin/app/absentmotion/ui/home/MobileDataDialog.kt` (22 lines) — `MobileDataDialog:11`
- `shared/kotlin/app/absentmotion/ui/home/NewProjectSheet.kt` (911 lines) — `NewProjectSheet:309`, `SheetBody:365`, `TimelineChoice:403`, `ColumnScope.ProjectFields:423`, `TypeToggle:472`, `Segment:486`, `NameField:496`, `AspectRow:515`, `AspectButton:530`, `savedPagesFor:545`, `SavedPage:570`, `SavedTile:590`, `MarqueeText:623`, `FormRow:670`, `SizeRow:684`, `ResolutionField:692`, `FrameRateField:701`, `BackgroundField:710`, `DropdownField:720`, `PickRow:748`, `Swatch:763`, `CustomSize:770`, `NumberField:785`, `SavedSizeStrip:801`, `SizeNameDialog:851`, `FromImageChips:880`
- `shared/kotlin/app/absentmotion/ui/home/PackUpdateAlert.kt` (69 lines) — `PackUpdateAlert:31`
- `shared/kotlin/app/absentmotion/ui/home/PresetsPage.kt` (180 lines) — `rememberPresetLoader:75`, `PresetTools:119`, `PresetToolButton:169`
- `shared/kotlin/app/absentmotion/ui/home/ProjectFacts.kt` (4 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/ProjectLinkDialog.kt` (759 lines) — `ProjectLinkDialog:494`, `ProjectQrRow:716`, `LinkPreviewCard:736`, `LinkProjectCard:741`
- `shared/kotlin/app/absentmotion/ui/home/ProjectSafetyUi.kt` (469 lines) — `OpeningOverlay:93`, `VersionHistory:157`, `SquareDialog:249`, `ColumnScope.Confirmation:273`, `Rule:289`, `SquareButton:294`, `VersionRow:307`, `ClosedDialog:374`, `OpenFailedDialog:425`, `SafetyNotice:456`
- `shared/kotlin/app/absentmotion/ui/home/RecentlyDeleted.kt` (84 lines) — `RecentlyDeletedDialog:34`, `deleteNote:74`
- `shared/kotlin/app/absentmotion/ui/home/ReportSheet.kt` (217 lines) — `rememberReportLinks:112`, `ReportDialog:159`, `ReportLinkButton:204`, `CrashReportDialog:212`
- `shared/kotlin/app/absentmotion/ui/home/SettingsDrawer.kt` (1,166 lines) — `SettingsDrawer:109`, `DrawerTitle:143`, `DrawerCog:149`, `QuickItem:160`, `quickLabel:204`, `QuickCard:223`, `AppCard:228`, `Pill:253`, `EditorSettings:266`, `CustomizationRows:272`, `CustomizationAppearanceRows:279`, `CustomizationBehaviorRows:292`, `ExportCustomizeRow:325`, `EditorRows:332`, `EditorBehaviorRows:339`, `EditorNewRows:368`, `CenterPositionRow:375`, `EditorEmojiRow:382`, `PlaybackSettings:463`, `PreviewRows:471`, `PreviewCopyRows:484`, `PlaybackAdvancedRows:502`, `ProjectsSettings:534`, `ProjectFileRows:546`, `ProjectNewRows:555`, `MobileDataRow:564`, `DemoModeRow:569`, `AiRows:574`, `ChoicesBlock:582`, `PreviewCopiesRow:608`, `CaptionModelRow:625`, `FolderRows:643`, `ExportFolderRows:656`, `defaultFolder:665`, `defaultBundles:671`, `rememberFolderChoice:678`, `folderView:689`, `rememberBundleFolderPicker:703`, `DownloaderRow:707`, `AiModelRows:733`, `CutoutRows:767`, `AiGpuRow:805`, `Divider:839`, `UpdateSettings:845`, `LinkRow:861`, `Modifier.beside:868`, `ActionRow:879`, `SwitchRow:897`, `RefSwitch:911`, `DurationRow:915`, `ThemeRow:947`, `HomePictureRows:982`, `PickerBox:1024`, `PickerRow:1041`, `SettingLabel:1054`, `AccentRow:1059`, `AccentPicker:1083`, `FontRow:1094`, `ThemeItem:1114`, `ThemeItem:1125`, `OptionRow:1140`, `Choices:1151`
- `shared/kotlin/app/absentmotion/ui/home/SettingsPage.kt` (444 lines) — `SettingsPage:119`, `Header:172`, `Modifier.pressable:190`, `Appear:198`, `Badge:205`, `summary:212`, `SettingsBubble:216`, `BubbleDivider:224`, `Main:229`, `AppCard:258`, `CardButton:279`, `WideTile:290`, `SectionRow:310`, `SupportCard:326`, `Page:359`, `String.keptLeftToRight:442`
- `shared/kotlin/app/absentmotion/ui/home/Shimmer.kt` (60 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/SmoothSlowmoScreen.kt` (565 lines) — `SmoothSlowmoScreen:115`, `SlowmoModelGate:360`, `ModelChoice:430`, `SmoothSlowmoCompare:444`, `CompareToggleButton:501`, `EditorSlowmoBar:518`
- `shared/kotlin/app/absentmotion/ui/home/SplitLayersScreen.kt` (858 lines) — `SplitLayersScreen:150`, `SplitModelCard:363`, `SplitPartsView:391`, `SplitPartEditor:699`, `EditorIconButton:773`, `EditorModePill:784`, `PartTile:813`
- `shared/kotlin/app/absentmotion/ui/home/TemplateEditor.kt` (537 lines) — `TemplateEditor:287`, `TopBar:456`, `Hint:469`, `Track:477`, `SlotCell:509`, `Ask:529`
- `shared/kotlin/app/absentmotion/ui/home/TemplatesTab.kt` (344 lines) — `TemplatesTab:84`, `EmptyText:193`, `SubChip:200`, `chipSize:203`, `Chip:216`, `Card:226`, `TemplateCard:235`, `Fact:272`, `Menu:281`, `rememberPresetPicture:301`, `rememberFileBitmap:314`, `RenameDialog:329`
- `shared/kotlin/app/absentmotion/ui/home/ThemeMaker.kt` (218 lines) — `ThemeMaker:123`
- `shared/kotlin/app/absentmotion/ui/home/ThemesPage.kt` (76 lines) — `ThemesPage:37`
- `shared/kotlin/app/absentmotion/ui/home/ToolKit.kt` (280 lines) — `rememberToolWork:159`, `rememberVideoPick:174`, `ToolBar:196`, `ToolProgress:239`, `ToolResult:251`, `SoundResult:262`
- `shared/kotlin/app/absentmotion/ui/home/ToolRange.kt` (227 lines) — `RangePicker:77`, `Stepper:206`
- `shared/kotlin/app/absentmotion/ui/home/ToolsCustomize.kt` (663 lines) — `CustomizeToolsSheet:180`, `ProjectToolsEditor:340`, `BlockGrid:386`, `ToolBlock:400`, `DragGrip:432`, `DragHandle:439`, `CustomizeQuickSheet:485`, `CustomizeExportSheet:505`, `QuickEditor:545`, `QuickLine:598`, `QuickToggle:611`, `Inert:623`, `CheckMark:631`, `CustomizeRow:642`
- `shared/kotlin/app/absentmotion/ui/home/ToolsTab.kt` (1,057 lines) — `ToolsCustomizeButton:203`, `ToolsTab:220`, `AddMoreTools:327`, `AddToolsSheet:341`, `ToolGrid:370`, `ToolCard:383`, `ToolsFooter:420`, `ToolSheet:441`, `SectionTitle:502`, `ChoiceRow:507`, `FoldedChoices:526`, `BigButton:549`, `DownloaderScreen:616`, `LinkCard:842`, `EngineCard:891`, `QualityRow:925`, `SupportBlock:961`, `DownloadBar:992`
- `shared/kotlin/app/absentmotion/ui/home/TrimScreen.kt` (82 lines) — `TrimScreen:31`
- `shared/kotlin/app/absentmotion/ui/home/UpdateCheck.kt` (361 lines) — `outdatedNow:248`, `OutdatedHint:254`, `UpdateAskDialog:294`, `WideUpdateCard:327`, `UpdateOfferContent:343`, `detail:346`
- `shared/kotlin/app/absentmotion/ui/home/UpdateDownload.kt` (357 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/UpdateSource.kt` (122 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/home/UserTools.kt` (804 lines) — `rememberUserTools:127`, `ToolLogoIcon:140`, `ToolHeader:147`, `TrustLine:160`, `Line:171`, `Heading:181`, `ToolPermissions:184`, `ToolModelAsk:220`, `ToolModelsSection:238`, `ToolReviewDialog:299`, `toolStatus:342`, `AddedToolsSection:351`, `rememberToolFilePicker:384`, `ToolPage:404`, `UserToolOpener:497`, `UserToolScreen:515`, `ToolPanel:618`, `OutputRow:660`, `ToolField:693`, `ColourField:725`, `MediaField:743`, `FileField:761`, `ToolVerificationWarning:767`, `ToolHost:797`
- `shared/kotlin/app/absentmotion/ui/home/WhatsNew.kt` (501 lines) — `WhatsNewCard:204`, `WhatsNewPinned:256`, `Unfold:272`, `WhatsNewHeader:279`, `WhatsNewLabel:294`, `WhatsNewItem:302`, `Chevron:318`, `CurrentWhatsNew:441`, `ChangelogButton:452`, `ChangelogIcon:464`, `WhatsNewDialog:472`, `MarkdownBody:487`
- `shared/kotlin/app/absentmotion/ui/home/WideHome.kt` (81 lines) — `AccentPill:37`, `DialogPill:51`, `ProjectGrid:60`


### A.10 Onboarding

- `shared/kotlin/app/absentmotion/ui/onboarding/LookSketch.kt` (227 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/onboarding/Onboarding.kt` (597 lines) — `Onboarding:144`, `StepSwap:189`, `LookStep:197`, `lookNames:228`, `widestWord:231`, `lookRows:239`, `LookChoices:248`, `LookChoice:279`, `SystemLook:322`, `LookCard:338`, `LanguageStep:359`, `CheckStep:377`, `UpdateChoice:436`, `Results:451`, `LanguageDialog:488`, `LanguageList:506`, `LanguageRow:544`, `Heading:562`, `Label:568`, `Card:571`, `Footer:576`, `FilledButton:581`, `PlainButton:590`
- `shared/kotlin/app/absentmotion/ui/onboarding/PhoneCheck.kt` (46 lines) — no `@Composable` function


### A.11 Theme

- `shared/kotlin/app/absentmotion/ui/theme/Am.kt` (578 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/theme/Motion.kt` (537 lines) — `animatedColor:95`, `Modifier.animatedBackground:98`, `Modifier.fadeBackground:104`, `Modifier.enterFade:110`, `Modifier.enterOnce:122`, `Modifier.scrimClose:132`, `rememberWindowFade:159`, `Modifier.windowFadeIn:170`, `Reveal:177`, `Presence:202`, `Modifier.presence:217`, `Modifier.presenceScrim:242`, `Swap:267`, `FadeOver:330`, `Modifier.pressShape:454`, `Modifier.pressScale:457`, `Hold:481`, `FollowSystemTheme:490`, `ThemeFadeHost:500`, `Modifier.enterZoom:527`
- `shared/kotlin/app/absentmotion/ui/theme/Themes.kt` (143 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt` (79 lines) — `TextStyle.withUiFont:50`, `UiFontHost:53`, `UiFontTheme:63`
- `shared/kotlin/app/absentmotion/ui/theme/WholeWords.kt` (36 lines) — no `@Composable` function


### A.12 Tutorial

- `shared/kotlin/app/absentmotion/ui/tutorial/Gate.kt` (76 lines) — `InputGate:60`
- `shared/kotlin/app/absentmotion/ui/tutorial/Guide.kt` (89 lines) — `rememberPointerFlight:83`
- `shared/kotlin/app/absentmotion/ui/tutorial/Tour.kt` (464 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/tutorial/TourActions.kt` (263 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/tutorial/TourDesktop.kt` (191 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/tutorial/TourSession.kt` (293 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/tutorial/Tutorial.kt` (199 lines) — no `@Composable` function
- `shared/kotlin/app/absentmotion/ui/tutorial/TutorialHost.kt` (519 lines) — `TutorialHost:104`, `TourRunner:148`, `rememberReducedMotion:191`, `ScaledFonts:210`, `Spotlight:217`, `CoachCard:316`, `Pill:352`, `CardIcon:366`, `CardButton:374`, `PausedBanner:386`, `OfferDialog:404`, `OfferActions:436`, `OfferLink:446`, `Question:453`, `TutorialRows:466`, `TutorialPicker:485`, `CourseChoice:503`


## Appendix B — Android-only host UI inventory

These files live under `android/src/main/kotlin/app/absentmotion/ui/` rather than the shared KMP tree. They depend directly on Android APIs and are generally platform wrappers, drop targets, camera, updater and help screens.

- `android/src/main/kotlin/app/absentmotion/ui/camera/CameraScreen.kt` (574 lines) — `CameraScreen:147`, `Permitted:184`, `CameraBody:254`, `Blink:530`, `TopButton:542`, `ModeTab:553`, `Shutter:560`
- `android/src/main/kotlin/app/absentmotion/ui/editor/EditorDrop.kt` (55 lines) — `Modifier.editorDrop:24`
- `android/src/main/kotlin/app/absentmotion/ui/editor/panels/EffectRuler.kt` (311 lines) — `EffectRuler:32`
- `android/src/main/kotlin/app/absentmotion/ui/home/DeviceSendPlatform.kt` (182 lines) — `SendPermitted:92`, `SendScanner:125`, `QrPreview:132`
- `android/src/main/kotlin/app/absentmotion/ui/home/HelpScreen.kt` (141 lines) — `HelpScreen:57`
- `android/src/main/kotlin/app/absentmotion/ui/home/HomeFileDrop.kt` (59 lines) — `homeFileDropTarget:22`
- `android/src/main/kotlin/app/absentmotion/ui/home/ProjectQrPicture.kt` (53 lines) — `rememberQrPicturePickers:18`, `projectQrDropTarget:28`
- `android/src/main/kotlin/app/absentmotion/ui/home/UnsupportedPhone.kt` (168 lines) — `UnsupportedPhone:111`, `Fact:154`, `Action:162`
- `android/src/main/kotlin/app/absentmotion/ui/home/UpdateDialog.kt` (229 lines) — `UpdateDialog:63`, `rememberUpdateNotifyAsk:107`, `UpdateFlowDialog:124`, `UpdateCard:179`, `Body:210`, `Buttons:214`, `Secondary:219`, `Primary:224`
- `android/src/main/kotlin/app/absentmotion/ui/home/UpdateService.kt` (203 lines) — no `@Composable` function
- `android/src/main/kotlin/app/absentmotion/ui/home/UpdateVerify.kt` (88 lines) — no `@Composable` function
- `android/src/main/kotlin/app/absentmotion/ui/home/UpdatedReceiver.kt` (42 lines) — no `@Composable` function
- `android/src/main/kotlin/app/absentmotion/ui/home/Updater.kt` (725 lines) — no `@Composable` function
- `android/src/main/kotlin/app/absentmotion/ui/tutorial/Grip.kt` (82 lines) — no `@Composable` function

Host routing outside this directory: `MainActivity.kt` and `ImportActivity.kt` are in `android/src/main/kotlin/app/absentmotion/`. `ImportActivity` is an `Activity` host (`ImportActivity.kt:30`) and does not add Compose composables.

## Appendix C — Icon inventory

### C.1 `ImageVector` icon objects

The shared UI defines 258 icon properties across 11 icon-object files. Two further `*Icons.kt` files, `editor/MediaIcons.kt` and `editor/panels/EasingIcons.kt`, declare no icon properties and hold Canvas-drawn glyph functions listed in C.2. Icons are hand-built `ImageVector` instances; size, viewport and stroke geometry are part of the transplant contract and must be copied exactly rather than replaced with Material icons.

#### CameraIcons — 7 icons

Source: `shared/kotlin/app/absentmotion/ui/camera/CameraIcons.kt:11`

`Camera:12`, `Switch:14`, `Flash:16`, `FlashOff:18`, `Timer:20`, `TimerOff:21`, `Grid:22`

#### AudioIcons — 5 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/AudioIcons.kt:13`

`Speaker:14`, `Note:17`, `Level:20`, `Beat:23`, `BeatMarker:24`

#### ChromeIcons — 45 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/ChromeIcons.kt:78`

`Exit:79`, `Back:80`, `Gear:81`, `Share:84`, `Trash:85`, `More:86`, `Undo:89`, `Redo:90`, `SkipBack:91`, `SkipForward:92`, `Play:93`, `PlayRepeat:94`, `Pause:95`, `Transition:98`, `CopyPaste:99`, `PreviewMode:102`, `PreviewModeOpen:103`, `PreviewCamera:104`, `Plus:108`, `Minus:109`, `ShapeTab:111`, `MediaTab:113`, `AudioTab:115`, `ObjectTab:116`, `TemplateTab:118`, `Freehand:121`, `VectorDrawing:123`, `TextTool:126`, `Captions:127`, `CloseThick:129`, `NullObject:131`, `AssetProject:132`, `ImportSvg:134`, `Model3d:137`, `Close:140`, `Fullscreen:141`, `ChevronDown:142`, `Pencil:143`, `SelectAll:146`, `Duplicate:147`, `SavePreset:149`, `Copy:151`, `Paste:153`, `PasteStyle:155`, `ChevronRight:159`

#### DrawingIcons — 21 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/DrawingIcons.kt:12`

`Pen:13`, `Brush:17`, `Fill:21`, `Eraser:28`, `PathClosed:33`, `PathOpen:39`, `VertexCurved:45`, `VertexSharp:51`, `DeletePoint:59`, `AddPoint:63`, `SizeDot:67`, `Layers:73`, `CutOut:78`, `Tune:83`, `Contours:87`, `Prev:91`, `Next:95`, `AngleLock:99`, `AngleLockOn:107`, `DistanceLock:115`, `DistanceLockOn:122`

#### PanelIcons — 60 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/PanelIcons.kt:12`

`Speed:13`, `Animate:14`, `TrimLeft:15`, `Split:17`, `TrimRight:18`, `AudioMuted:20`, `PaintBucket:23`, `BorderShadow:26`, `Blending:27`, `Crop:28`, `MoveTransform:29`, `EditShape:30`, `Star:31`, `StarFilled:32`, `Effects:33`, `Turtle:37`, `Rabbit:38`, `Snail:40`, `Walk:41`, `Horse:42`, `Cheetah:43`, `Camera:45`, `Back:48`, `TabStroke:49`, `TabBorder:50`, `Keyframe:51`, `KeyframeRemove:52`, `Easing:53`, `More:54`, `TabMove:55`, `TabRotate:56`, `TabTilt:57`, `TabSize:58`, `Magnet:59`, `Floor:60`, `TabPivot:61`, `Pin:62`, `TabSkew:63`, `Link:64`, `Unlink:65`, `FillNone:67`, `FillGradient:68`, `FillMedia:70`, `AddColor:72`, `Eyedropper:73`, `Palette:75`, `ColorWheel:79`, `RgbSliders:80`, `Saturation:81`, `Brightness:82`, `Opacity:84`, `CheckCircle:85`, `Backspace:87`, `Check:89`, `Mic:90`, `Bot:91`, `Screenshot:92`, `Reverse:93`, `Textures:94`, `Bone:96`

#### SelectionIcons — 13 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/SelectionIcons.kt:11`

`Cancel:12`, `Next:13`, `Previous:14`, `Group:15`, `Mask:18`, `Exclude:21`, `ToProject:24`, `EnterGroup:25`, `Align:26`, `DistributeHorizontal:40`, `DistributeVertical:42`, `SameTime:44`, `InARow:47`

#### TextIcons — 17 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/TextIcons.kt:11`

`Edit:12`, `Adjust:13`, `Left:14`, `Centre:15`, `Right:16`, `Justify:17`, `Tick:18`, `Menu:19`, `Search:20`, `Import:21`, `Cloud:22`, `Recent:23`, `Down:24`, `Up:26`, `DownOutline:28`, `ViewAll:29`, `FilledStar:37`

#### TimelineIcons — 5 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/TimelineIcons.kt:12`

`Eye:21`, `EyeOff:23`, `LockOpen:30`, `Lock:32`, `LockTiming:34`

#### EffectIcons — 11 icons

Source: `shared/kotlin/app/absentmotion/ui/editor/effects/EffectIcons.kt:11`

`Close:12`, `Search:13`, `Add:14`, `Added:15`, `Expand:16`, `Expanded:17`, `MoreVert:18`, `Grip:19`, `Eye:20`, `EyeOff:22`, `Recent:24`

#### ExportIcons — 19 icons

Source: `shared/kotlin/app/absentmotion/ui/export/ExportIcons.kt:11`

`Close:12`, `Back:13`, `ChevronRight:14`, `ChevronDown:15`, `Info:16`, `Help:17`, `Video:18`, `Package:20`, `Frame:22`, `Sequence:24`, `Xml:26`, `Lock:27`, `Warning:29`, `File:31`, `Play:34`, `Pause:35`, `Prev:38`, `Next:39`, `Share:40`

#### HomeIcons — 55 icons

Source: `shared/kotlin/app/absentmotion/ui/home/HomeIcons.kt:12`

`Menu:13`, `ChevronUp:14`, `ChevronDown:15`, `ChevronRight:16`, `Close:17`, `Discord:18`, `TikTok:19`, `YouTube:20`, `Plus:21`, `ClearCircle:22`, `More:23`, `Pencil:25`, `Upload:27`, `Link:29`, `Picture:30`, `Split:31`, `FrameGrab:32`, `Slowmo:33`, `QrScan:34`, `ImportFile:35`, `ProjectImporter:36`, `ArrowDown:37`, `Devices:38`, `Wifi:40`, `Aspect:42`, `Resolution:43`, `Folder:44`, `FrameRate:45`, `Select:48`, `Export:50`, `Duplicate:51`, `Delete:53`, `Pin:55`, `Replace:57`, `CropFill:58`, `CropFit:59`, `CropStretch:60`, `Squares:63`, `Rows:64`, `ProjectsTab:66`, `ProjectsTabOff:68`, `TemplatesTabOn:70`, `ToolsTab:72`, `CommunityTab:73`, `CommunityTabOn:74`, `ToolsTabOn:75`, `Compress:76`, `Audio:78`, `Gif:79`, `ImageConvert:80`, `Merge:82`, `Trim:83`, `Notes:84`, `Download:85`, `TemplatesTab:86`

Object icon total: **258** properties across **11** files. `camera/` has 7, `Audio` 5, `Chrome` 45, `Drawing` 21, `Panel` 60, `Selection` 13, `Text` 17, `Timeline` 5, `Effect` 11, `Export` 19, `Home` 55.

`editor/ChromeIcons.kt` also has a non-icon Canvas helper: `LayerParentIcon:177` and `drawLayerParent:181` (see C.2).

### C.2 Procedural and Canvas-drawn icons

| Icon or helper | Path and line | Notes |
|---|---|---|
| MediaGridIcon / drawMediaGrid | `shared/kotlin/app/absentmotion/ui/editor/MediaIcons.kt:17, editor/MediaIcons.kt:19` | 9-cell white media grid. |
| MediaAlbumArrow / drawMediaAlbumArrow | `shared/kotlin/app/absentmotion/ui/editor/MediaIcons.kt:27, editor/MediaIcons.kt:29` | Down chevron for media album. |
| MediaPlayIcon / drawMediaPlay | `shared/kotlin/app/absentmotion/ui/editor/MediaIcons.kt:35, editor/MediaIcons.kt:37` | White filled play triangle. |
| LoopStepIcon / drawLoopStep | `shared/kotlin/app/absentmotion/ui/editor/panels/EasingIcons.kt:37, editor/panels/EasingIcons.kt:41` | Loop check/edit glyph; SVG path constants at lines 33-34. |
| ReverseIcon / drawReverse | `shared/kotlin/app/absentmotion/ui/editor/panels/EasingIcons.kt:49, editor/panels/EasingIcons.kt:53` | Reverse arrows; path at line 30. |
| ChevronIcon / drawChevron | `shared/kotlin/app/absentmotion/ui/editor/panels/EasingIcons.kt:61, editor/panels/EasingIcons.kt:65` | Chevron left/right; paths at lines 31-32. |
| CurveThumb / drawCurveThumb | `shared/kotlin/app/absentmotion/ui/editor/panels/EasingIcons.kt:73, editor/panels/EasingIcons.kt:78` | Procedural easing curve thumbnail; uses source NativeEngine only for bounce samples. |
| PixelIcon / drawPixelMode | `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt:134, editor/PreviewMode.kt:136` | Preview mode toggle. |
| GridIcon / drawGridMode | `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt:146, editor/PreviewMode.kt:148` | Preview grid toggle; glyph at line 124. |
| SoloIcon / drawSoloMode | `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt:151, editor/PreviewMode.kt:153` | Three-state solo glyph. |
| CameraIcon / drawCameraMode | `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt:163, editor/PreviewMode.kt:165` | Camera view toggle; glyphs at lines 125-127. |
| CanvasZoomIcon / drawCanvasZoom | `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt:175, editor/PreviewMode.kt:177` | Canvas zoom glyph; path at line 129. |
| LayerParentIcon / drawLayerParent | `shared/kotlin/app/absentmotion/ui/editor/ChromeIcons.kt:177, editor/ChromeIcons.kt:181` | Dashed parent layer icon with accent dot. |
| deskFolderIcon / rememberDeskFolderIcon | `shared/kotlin/app/absentmotion/ui/editor/desk/DeskFolderIcon.kt:20, editor/desk/DeskFolderIcon.kt:34` | 64 dp folder vector with optional pin badge. |
| CheckMark | `shared/kotlin/app/absentmotion/ui/home/UserTools.kt:120` | Private 24 dp check vector. |

### C.3 Brand marks that must not be copied

| Mark | Path and line | Decision |
|---|---|---|
| `LogoMark` / `AppLogo` | `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:84`, `:95` | AbsentMotion brand mark with orange tile. Do not copy. Replace with TARGET app mark after approval. |
| `TitleTrick` / `HomeTitle` / `drawLogo` | `shared/kotlin/app/absentmotion/ui/home/HomeTitle.kt:31`, `:56`, `:96` | Animated AbsentMotion wordmark and arc logo. Do not copy. |
| Social brand glyphs | `shared/kotlin/app/absentmotion/ui/home/HomeIcons.kt:18-20` (`Discord`, `TikTok`, `YouTube`) | Third-party brand marks. Do not transplant unless legal review and a TARGET link surface require them. |
| Launcher and notification assets | `android/src/main/res/drawable/ic_launcher_background.xml`, `android/src/main/res/drawable/ic_launcher_foreground.xml`, `android/src/main/res/drawable/ic_notification.xml`, `android/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` | AbsentMotion launcher identity. Do not copy. |

## Appendix D — Design tokens

### D.1 `Palette` data class (65 fields)

Source: `shared/kotlin/app/absentmotion/ui/theme/Am.kt:10-76`. `toMap()` starts at `:77`; serialised field names are listed at `:146-212`; `Palette.from()` starts at `:214`.

| # | Field | Line | Optional | Group |
|---:|---|---:|---|---|
| 1 | `TopBar` | 11 | no | Editor surface |
| 2 | `PreviewBg` | 12 | no | Editor surface |
| 3 | `TimelineBg` | 13 | no | Editor surface |
| 4 | `Panel` | 14 | no | Editor surface |
| 5 | `PanelInset` | 15 | no | Editor surface |
| 6 | `Button` | 16 | no | Editor surface |
| 7 | `Field` | 17 | no | Editor surface |
| 8 | `FieldHi` | 18 | no | Editor surface |
| 9 | `Chosen` | 19 | no | Editor surface |
| 10 | `Well` | 20 | no | Editor surface |
| 11 | `Deepest` | 21 | no | Editor surface |
| 12 | `Line` | 22 | no | Editor surface |
| 13 | `MenuLine` | 23 | no | Editor surface |
| 14 | `KeyDigit` | 24 | no | Editor surface |
| 15 | `KeySymbol` | 25 | no | Editor surface |
| 16 | `Scrim` | 26 | no | Editor surface |
| 17 | `PressEditor` | 27 | no | Editor surface |
| 18 | `OnDark` | 28 | no | Text on dark |
| 19 | `OnDarkDim` | 29 | no | Text on dark |
| 20 | `Caption` | 30 | no | Text on dark |
| 21 | `Faint` | 31 | no | Text on dark |
| 22 | `Inactive` | 32 | no | Text on dark |
| 23 | `OnScrim` | 33 | no | Text on dark |
| 24 | `Accent` | 34 | no | Accent |
| 25 | `AccentLit` | 35 | no | Accent |
| 26 | `AccentGlow` | 36 | no | Accent |
| 27 | `AccentDeep` | 37 | no | Accent |
| 28 | `OnAccent` | 38 | no | Accent |
| 29 | `Cool` | 39 | no | Semantic |
| 30 | `CoolDeep` | 40 | no | Semantic |
| 31 | `Gold` | 41 | no | Semantic |
| 32 | `Favorite` | 42 | no | Semantic |
| 33 | `Warning` | 43 | no | Semantic |
| 34 | `Bookmark` | 44 | no | Semantic |
| 35 | `LayerBar` | 45 | no | Layer and track bars |
| 36 | `LayerBarStripe` | 46 | no | Layer and track bars |
| 37 | `TextBar` | 47 | no | Layer and track bars |
| 38 | `TextBarStripe` | 48 | no | Layer and track bars |
| 39 | `AudioBar` | 49 | no | Layer and track bars |
| 40 | `AudioWave` | 50 | no | Layer and track bars |
| 41 | `OnBar` | 51 | no | Layer and track bars |
| 42 | `OnAudioBar` | 52 | no | Layer and track bars |
| 43 | `HomeBg` | 53 | no | Home surface |
| 44 | `Card` | 54 | no | Home surface |
| 45 | `SheetBg` | 55 | no | Home surface |
| 46 | `Navy` | 56 | no | Home surface |
| 47 | `HomeAccent` | 57 | no | Home surface |
| 48 | `OnNavy` | 58 | no | Home surface |
| 49 | `OnNavyAccent` | 59 | no | Home surface |
| 50 | `NavyHi` | 60 | no | Home surface |
| 51 | `NavyLine` | 61 | no | Home surface |
| 52 | `HomeInk` | 62 | no | Home surface |
| 53 | `HomeMid` | 63 | no | Home surface |
| 54 | `HomeDim` | 64 | no | Home surface |
| 55 | `HomeFaint` | 65 | no | Home surface |
| 56 | `HomeLine` | 66 | no | Home surface |
| 57 | `HomePanel` | 67 | no | Home surface |
| 58 | `HomeDrawer` | 68 | no | Home surface |
| 59 | `SwitchOff` | 69 | no | Home surface |
| 60 | `Thumb` | 70 | no | Home surface |
| 61 | `MenuScrim` | 71 | no | Home surface |
| 62 | `PressHome` | 72 | no | Home surface |
| 63 | `SelectionBorder` | 73 | yes | Optional selection override |
| 64 | `SelectionHandle` | 74 | yes | Optional selection override |
| 65 | `KeyDiamond` | 75 | yes | Optional selection override |

Field count check: **65** total = 62 required plus 3 optional (`SelectionBorder`, `SelectionHandle`, `KeyDiamond`, all default `null`). `AbsentMotion` and `Daylight` initialise all 62 required fields; `Dark` overrides 20 fields with `copy`; `LightGreen` overrides 50 fields with `copy`.

Built-in palette anchors:

| Palette | Lines | Overrides | Anchor |
|---|---:|---:|---|
| `AbsentMotion` (default, warm light home + dark editor) | 282-345 | 62 values | `theme/Am.kt:282` |
| `Dark` | 347-368 | 20 `copy` overrides | `theme/Am.kt:347` |
| `Daylight` | 370-433 | 62 values | `theme/Am.kt:370` |
| `LightGreen` | 435-486 | 50 `copy` overrides | `theme/Am.kt:435` |
| `BuiltIn` ordered list | 488 | 4 palettes in order: AbsentMotion, Dark, Daylight, LightGreen | `theme/Am.kt:488` |
| `BuiltInDevices` | 490-492 | LightGreen tablet overrides for `Panel` and `PanelInset` | `theme/Am.kt:490` |

### D.2 `Am` accessors

Source: `shared/kotlin/app/absentmotion/ui/theme/Am.kt:496-578`. `palette` is mutable global state at `:497`; derived surface flags start at `:499`; direct getters start at `:508`.

| Accessor | Line | Accessor | Line | Accessor | Line |
|---|---:|---|---:|---|---:|
| `editorIsLight` | 499 | `homeIsLight` | 500 | `OnScrimAccent` | 501 |
| `navyIsLight` | 502 | `DoneBg` | 503 | `OnDone` | 504 |
| `OnDoneAccent` | 505 | `DoneButton` | 506 | `TopBar` | 508 |
| `PreviewBg` | 509 | `TimelineBg` | 510 | `Panel` | 511 |
| `PanelInset` | 512 | `Button` | 513 | `Field` | 514 |
| `FieldHi` | 515 | `CardHeader` | 516 | `Chosen` | 517 |
| `Well` | 518 | `Deepest` | 519 | `Line` | 520 |
| `MenuLine` | 521 | `KeyDigit` | 522 | `KeySymbol` | 523 |
| `Scrim` | 524 | `PressEditor` | 525 | `OnDark` | 527 |
| `OnDarkDim` | 528 | `Caption` | 529 | `Faint` | 530 |
| `Inactive` | 531 | `OnScrim` | 532 | `Accent` | 534 |
| `AccentLit` | 535 | `AccentGlow` | 536 | `AccentDeep` | 537 |
| `OnAccent` | 538 | `Cool` | 540 | `CoolDeep` | 541 |
| `Gold` | 542 | `Favorite` | 543 | `Warning` | 544 |
| `Bookmark` | 545 | `LayerBar` | 546 | `LayerBarStripe` | 547 |
| `TextBar` | 548 | `TextBarStripe` | 549 | `AudioBar` | 550 |
| `AudioWave` | 551 | `OnBar` | 552 | `OnAudioBar` | 553 |
| `HomeBg` | 555 | `Card` | 556 | `SheetBg` | 557 |
| `Navy` | 558 | `HomeAccent` | 559 | `OnNavy` | 560 |
| `OnNavyAccent` | 561 | `NavyHi` | 562 | `NavyLine` | 563 |
| `HomeInk` | 564 | `HomeMid` | 565 | `HomeDim` | 566 |
| `HomeFaint` | 567 | `HomeLine` | 568 | `HomePanel` | 569 |
| `HomeDrawer` | 570 | `SwitchOff` | 571 | `Thumb` | 572 |
| `MenuScrim` | 573 | `PressHome` | 574 | `SelectionBorder` | 575 |
| `SelectionHandle` | 576 | `KeyDiamond` | 577 |  |  |

Accessor count: **74** getter declarations = 66 direct palette getters from `:508-577` plus 8 derived helpers from `:499-506`. One of the derived helpers, `navyIsLight` at `:502`, is private. `CardHeader` aliases `FieldHi`; the last three getters apply the nullable fallbacks for selection and key-diamond tokens.

### D.3 Themes, theme files and accents

Source: `shared/kotlin/app/absentmotion/ui/theme/Themes.kt`.

| Token or API | Line | Purpose |
|---|---:|---|
| `Theme` | 12 | Name, palette and optional per-device colour overrides. |
| `ThemeError` | 16 | Typed theme error carrying `UiText`. |
| `ThemeFile` | 18 | JSON theme parsing and import/export text format. |
| `ThemeFile.parseColour` | 19 | Accepts `#RRGGBB` or `#AARRGGBB` only. |
| `ThemeFile.parse` | 27 | Parses root colours and optional `phone`, `tablet`, `computer` device objects. |
| `ThemeFile.MAX_NAME` | 45 | 40-character name cap. |
| `Themes` | 48 | Registry and file-backed custom theme helpers. |
| `Themes.CUSTOM` | 49 | `"custom"` theme id. |
| `Themes.SYSTEM` | 50 | `"system"` theme id. |
| `Themes.DEFAULT` | 51 | First built-in palette name. |
| `Themes.MAX_BYTES` | 52 | 64 KiB theme file cap. |
| `Themes.DEVICES` | 53 | `phone`, `tablet`, `computer`. |
| `Themes.device` | 55 | Current selected device bucket. |
| `Themes.deviceFor` | 57 | Chooses device bucket from desktop and smallest width. |
| `Accents` | 100 | Accent override helpers. |
| `Accents.Presets` | 101 | Four accent ints: blue `#3B82F6`, green `#22A861`, violet `#9B6BFF`, pink `#E8508F`. |
| `Accents.on` | 110 | Chooses dark or white foreground by contrast. |
| `Accents.shade` | 129 | Re-shades accent to match a target token lightness. |
| `Accents.apply` | 134 | Applies accent and related semantic tokens to a `Palette`. |

### D.4 Motion tokens and animation primitives

Source: `shared/kotlin/app/absentmotion/ui/theme/Motion.kt`.

| Token or primitive | Line | Value or role |
|---|---:|---|
| `Motion` object | 82 | Central motion constants and tween factories. |
| `Motion.FastMs` | 83 | 150 ms; used for tint, press and highlight. |
| `Motion.EnterMs` | 84 | 210 ms; enter transitions. |
| `Motion.ExitMs` | 85 | 150 ms; exit transitions. |
| `Motion.EaseOut` | 87 | `CubicBezierEasing(0f, 0f, 0.2f, 1f)` |
| `Motion.EaseIn` | 88 | `CubicBezierEasing(0.4f, 0f, 1f, 1f)` |
| `Motion.enter()` | 90 | `tween(EnterMs, EaseOut)` |
| `Motion.exit()` | 91 | `tween(ExitMs, EaseIn)` |
| `Motion.fast()` | 92 | `tween(FastMs, EaseOut)` |
| `animatedColor` | 96 | Animated tint using `Motion.fast()`. |
| `Modifier.animatedBackground` | 99 | Animated background colour using `Motion.enter()`. |
| `Modifier.fadeBackground` | 105 | Alpha highlight using `Motion.fast()`. |
| `Modifier.enterFade` | 111 | Fade plus optional rise and delay using `Motion.EnterMs`. |
| `Modifier.enterOnce` | 123 | 10 dp rise and index-staggered 30 ms delay, capped at six steps. |
| `Scrims` / `Modifier.scrimClose` | 128 / 133 | Scrim tap-to-close gate. |
| `WindowFadeMs` | 138 | 140 ms window fade. |
| `StillOpenMs` | 140 | 250 ms hold before fade-back. |
| `WindowFade` | 142 | Window close fade, close callback, hold, reopen fade. |
| `rememberWindowFade` | 160 | Creates and fades in a `WindowFade`. |
| `Modifier.windowFade` / `windowFadeIn` | 168 / 171 | Applies an existing fade or one-shot fade-in. |
| `Reveal` | 178 | Expand and shrink plus fade for collapsible content. |
| `PresenceState` / `LocalPresence` | 0.98 | Transition progress exposed to descendants. |
| `Presence` | 203 | Keeps leaving content composed until exit completes. |
| `Modifier.presence` | 218 | Scale, rise, slide and alpha driven by presence progress; consumes input while leaving. |
| `Modifier.presenceScrim` | 243 | Scrim alpha driven by presence progress. |
| `Swap` | 268 | Keyed content swap with recorded exit ghost and enter animation. |
| `OldPicture` / `FadeOver` | 328 / 331 | Cross-fade between old and new preview pictures. |
| `PictureWaitMs` | 379 | 2000 ms wait for old picture arrival. |
| `PictureFadeMs` | 380 | 90 ms picture cross-fade. |
| `ScreenFadeMs` | 381 | 260 ms screen cover fade with `FastOutSlowInEasing`. |
| `HoverTargets` | 389 | Global hover-target counter. |
| `PressIndication` | 393 | Custom press/hover indication node; press ramp 60 ms, hover in 80 ms, hover out 120 ms, hover alpha 0.7, soft corner radius min 12 dp or half min dimension. |
| `TilePress` | 452 | 0.96 scale constant. |
| `Modifier.pressShape` | 455 | Clips and applies current local indication. |
| `Modifier.pressScale` | 458 | Pressed scale, default 0.93, animated with `Motion.fast()`. |
| `ThemeFade` | 467 | Cross-fades palette maps; `busy` waits for export or preview rendering. |
| `ThemeFade.Hold` | 481 | Holds theme fade while a task is running. |
| `FollowSystemTheme` | 491 | Follows system dark mode when theme id is `system`. |
| `ThemeFadeHost` | 501 | Animated palette transition: 400 ms `Motion.EaseOut`. |
| `Modifier.enterZoom` | 528 | 320 ms fade plus scale from 0.94 to 1.0 with `Motion.EaseOut`. |

Press and hover timing constants inside `PressIndication` are implementation literals, not named tokens: 80 ms hover-in (`:415`), 120 ms hover-out (`:422`), 60 ms press ramp (`:428`), 0.7 hover alpha (`:443`), 12 dp soft-corner cap (`:446`).

### D.5 UI typography and text fitting

Sources: `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt`, `shared/kotlin/app/absentmotion/ui/theme/WholeWords.kt`, plus target-owned type files in the TARGET mapping.

| Token or API | Source path and line | Notes |
|---|---|---|
| `UiFonts` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:23` | Bundled font discovery, file resolution, `FontFamily` construction and Material `Typography` override. |
| `UiFonts.bundled` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:24` | Regular non-italic bundled families from `FontCatalog`. |
| `UiFonts.files` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:26` | Maps one `FontName` to regular 400 plus optional bold 700 file; imported fonts use regular only. |
| `UiFonts.family` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:33` | Builds a Compose `FontFamily` from resolved files. |
| `UiFonts.typography` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:36` | Overrides all 15 Material typography slots with the selected family. |
| `LocalUiFont` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:48` | Static composition local holding the current `FontFamily?`. |
| `TextStyle.withUiFont` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:51` | Applies `LocalUiFont` only when a style has no explicit family. |
| `UiFontHost` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:54` | Resolves `settings.uiFont` through `FontLibrary` and hosts the theme. |
| `UiFontTheme` | `shared/kotlin/app/absentmotion/ui/theme/UiFont.kt:64` | Applies typography and local text style while preserving indication, selection colours and base text style. |
| `WholeWords` | `shared/kotlin/app/absentmotion/ui/theme/WholeWords.kt:11` | `TextAutoSize` that avoids breaking words across lines; `STEP = 0.25f` at `:34`. |
| `OneLineFirst` | `shared/kotlin/app/absentmotion/ui/theme/WholeWords.kt:22` | `TextAutoSize` that prefers one line, then two, stepping by 0.25 sp. |
| `keepsWords` / `tornAt` | `shared/kotlin/app/absentmotion/ui/theme/WholeWords.kt:27 / 32` | Word-tear check used by both autosize strategies. |
| `Marks` | `shared/kotlin/app/absentmotion/ui/theme/WholeWords.kt:35` | Combining-mark, spacing-mark and format categories treated as in-word characters. |

Inline font-size literal distribution across the shared UI tree: 43 distinct `.sp` values, 1,727 occurrences. `14.sp` is most frequent (317), then `13.sp` (283), `12.sp` (239), `15.sp` (237), `16.sp` (132), `17.sp` (79), `18.sp` (76), `20.sp` (58), `19.sp` (42), and `11.sp` (35). `TextStyle(` appears 74 times. Full literal-frequency list: `0.25:1, 0.5:38, 1:1, 6:3, 6.5:1, 7:3, 8:29, 9:30, 10:25, 10.5:5, 11:35, 11.5:2, 12:239, 12.5:3, 13:283, 13.5:2, 14:317, 14.5:2, 15:237, 15.5:2, 16:132, 17:79, 17.5:1, 18:76, 19:42, 19.5:1, 20:58, 20.5:1, 21:20, 21.5:1, 22:20, 23:3, 24:13, 25:1, 26:5, 27:1, 28:4, 30:3, 31:2, 32.5:2, 33:2, 40:1, 96:1`.

### D.6 Hardcoded colours outside the theme package

Besides the 65-field `Palette`, the shared UI declares **18 named private single-colour values** outside `theme/` and paints many inline hex literals. The named values below are the audit set that must be preserved or deliberately mapped against the approved palette in a later phase; none is silently folded into a palette or replaced by a different hue.

| Path and line | Name | Value | Transplant note |
|---|---|---|---|
| `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:82` | `LogoOrange` | `#FF5A36` | Brand mark colour. Exclude with the AbsentMotion mark; map to TARGET brand after approval. |
| `shared/kotlin/app/absentmotion/ui/editor/LevelMeter.kt:22` | `MeterGreen` | `#34C759` | Audio level meter green. |
| `shared/kotlin/app/absentmotion/ui/editor/LevelMeter.kt:23` | `MeterYellow` | `#FFCC00` | Audio level meter yellow. |
| `shared/kotlin/app/absentmotion/ui/editor/LevelMeter.kt:24` | `MeterRed` | `#FF3B30` | Audio level meter red. |
| `shared/kotlin/app/absentmotion/ui/editor/Meters.kt:52` | `MixRed` | `#FF3B30` | Mix meter red. |
| `shared/kotlin/app/absentmotion/ui/editor/Meters.kt:53` | `MixYellow` | `#FFCC00` | Mix meter yellow. |
| `shared/kotlin/app/absentmotion/ui/editor/Meters.kt:54` | `MixGreen` | `#34C759` | Mix meter green. |
| `shared/kotlin/app/absentmotion/ui/editor/PreviewMode.kt:53` | `DisabledTint` | `#818390` | Preview mode disabled tint. |
| `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt:123` | `RecordRed` | `#E53935` | Recording button red. |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:326` | `CacheBarColor` | `#45C46A` | Timeline cache bar green. |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:337` | `CameraBar` | `#C32F5B` | Timeline camera track bar. |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:338` | `CameraStripe` | `#C83D66` | Timeline camera track stripe. |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:3121` | `MissingShade` | `#F0595959` | Missing-media shade. |
| `shared/kotlin/app/absentmotion/ui/editor/panels/EffectsPanel.kt:529` | `DeleteRed` | `#D93A3A` | Delete affordance red. |
| `shared/kotlin/app/absentmotion/ui/home/AboutScreen.kt:156` | `DiscordBlue` | `#5865F2` | Third-party brand colour. Do not transplant without a TARGET link surface and legal review. |
| `shared/kotlin/app/absentmotion/ui/home/AboutScreen.kt:157` | `YouTubeRed` | `#E60000` | Third-party brand colour. Do not transplant without a TARGET link surface and legal review. |
| `shared/kotlin/app/absentmotion/ui/home/UserTools.kt:125` | `Danger` | `#D63A3A` | Custom-tool destructive action red. |
| `shared/kotlin/app/absentmotion/ui/tutorial/TutorialHost.kt:517` | `RED` | `#FF3B30` | Tutorial highlight and warning red. |

There are 108 source lines outside `theme/` that contain a `Color(0x` literal. Beyond the 18 named values above, these include inline overlays and borders inside composables, colour-list tokens such as `editor/Preview.kt:1049` (`GizmoColors`), `home/CommunityTab.kt:453` (`NewNeon` brush), `editor/effects/EffectBrowser.kt:344` (`NewBadgeNeon` brush), `editor/panels/SpriteControllerPanel.kt:436` (`ink`), and `onboarding/LookSketch.kt:181-217` illustration colours. All are part of the token audit scope; the named layout table below does not include colour declarations.

### D.7 Named layout and shape tokens

File-scope `val` declarations whose initializer contains `.dp` or `.sp`, excluding `ImageVector`, `Modifier` and `CompositionLocal` declarations, yield 155 names across 47 files. These are the stable geometry constants that belong to the transplant contract; inline literals remain part of each composable.

| Path and line | Declaration |
|---|---|
| `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:44` | `val WideFrom = 720.dp` |
| `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:45` | `private val ColumnMin = 340.dp` |
| `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:46` | `private val Gap = 24.dp` |
| `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:47` | `private val CardMaxWidth = 1100.dp` |
| `shared/kotlin/app/absentmotion/ui/adaptive/Adaptive.kt:48` | `private val CardMaxHeight = 800.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/AddPopup.kt:101` | `internal val AddPopupHeight = 244.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/AddPopup.kt:183` | `internal val SideRailWidth = 64.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/AddPopup.kt:216` | `private val tabHeight: androidx.compose.ui.unit.Dp @Composable get() = 58.dp + 21.dp * (textScale - 1f)` |
| `shared/kotlin/app/absentmotion/ui/editor/AudioEffectsPanel.kt:91` | `private val RowShape = RoundedCornerShape(5.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/AudioEffectsPanel.kt:92` | `private val RowHeight = 37.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/AudioEffectsPanel.kt:93` | `private val SliderHeight = 40.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/CameraUi.kt:56` | `private val TipShape = RoundedCornerShape(8.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/CaptionsSheet.kt:116` | `private val ChoiceShape = RoundedCornerShape(6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/CaptionsSheet.kt:619` | `internal val SourcePickBarHeight = 108.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/DrawingEditor.kt:192` | `internal val FreehandPanelHeight = 252.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorMenus.kt:167` | `private val MenuShape = RoundedCornerShape(8.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorMenus.kt:168` | `private val FieldShape = RoundedCornerShape(10.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:454` | `private val EditorBars = 88.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:455` | `private val MinPreview = 120.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:456` | `private val MinLower = 140.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:457` | `private val TypingPreview = 200.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:458` | `private val TypingLower = 110.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt:459` | `internal val GridTimeline = 80.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/FontBrowser.kt:366` | `private val DrawerShape = RoundedCornerShape(8.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt:272` | `private val ToolPageEdge = 28.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt:322` | `private val SideToolsTop = 57.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt:323` | `private val SideToolsRow = 63.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt:347` | `private val ToolShape = RoundedCornerShape(4.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt:348` | `private val Square = androidx.compose.foundation.shape.CornerSize(0.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/LayerTools.kt:864` | `private val KeyShape = RoundedCornerShape(4.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/Meters.kt:56` | `private val BarWidth = 5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Meters.kt:57` | `private val BarGap = 2.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Meters.kt:58` | `private val StripWidth = 18.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/MotionSheets.kt:133` | `private val TileShape = RoundedCornerShape(12.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/MotionSheets.kt:134` | `private val ChipShape = RoundedCornerShape(15.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/MotionSheets.kt:135` | `private val DefaultGridHeight = 292.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/MotionSheets.kt:136` | `private val CompactGridHeight = 236.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/MotionSheets.kt:137` | `private val PreviewPanelWidth = 55.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/PasteStylePanel.kt:51` | `private val TileShape = RoundedCornerShape(6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/PresetScreen.kt:96` | `private val RowShape = RoundedCornerShape(12.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/Preview.kt:996` | `private val SnapReach = 16.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Preview.kt:1047` | `private val GizmoLength = 84.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Preview.kt:1048` | `private val GizmoReach = 20.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt:124` | `private val SideButtonSize = 56.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt:125` | `private val ControlSpacing = 28.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt:126` | `private val BarHeight = 6.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt:127` | `private val BarTouchHeight = 28.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/RecordSheet.kt:128` | `private val ThumbRadius = 6.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/StretchSheet.kt:56` | `private val FieldShape = RoundedCornerShape(6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/StructureUi.kt:138` | `private val ItemShape = RoundedCornerShape(4.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:238` | `internal val RulerHeight = 42.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:242` | `private val PlayheadWidth = 1.5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:243` | `private val TickWidth = 1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:244` | `private val TickShort = 5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:245` | `private val TickHalfSecond = 12.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:246` | `private val TickSecond = 18.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:249` | `private val PillWidth = 70.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:250` | `private val PillTop = 17.8.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:251` | `private val PillHeight = 16.7.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:252` | `private val PillNotch = 5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:254` | `private val ReadoutHalfWidth = PillWidth / 2 + 12.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:255` | `private val NoteGap = 3.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:256` | `private val NotePad = 5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:257` | `private val PillInset = 2.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:259` | `private val ReadoutTop = PillTop + PillHeight / 2 - 24.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:263` | `private val BookmarkLineWidth = 0.7.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:264` | `private val BookmarkFlagTop = 2.1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:265` | `private val BookmarkFlagBottom = 5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:266` | `private val BookmarkFlagSide = 2.1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:267` | `private val BookmarkPeakHalf = 2.5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:268` | `private val PillOutline = 1.1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:271` | `internal val HeaderWidth: Dp get() = 62.dp + LockZone * lockReveal` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:272` | `private val HeaderInset = 1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:273` | `private val TagStripWidth = 2.1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:274` | `internal val EyeZone = 36.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:275` | `private val EyeCentre = 17.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:276` | `internal val LockZone = 22.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:277` | `private val LockCentre = 45.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:279` | `internal val ThumbSize = 16.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:280` | `private val ClipTrim = 8.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:281` | `private val DeskClipTrim = 12.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:283` | `private val ClipGap = 1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:284` | `internal val ThinClip = 4.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:286` | `private val PictureClip = 24.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:288` | `private val BarInset = 2.5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:290` | `private val BarShadowHeight = 2.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:291` | `private val LabelInset = 14.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:294` | `private val ProxyLineHeight = 2.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:295` | `private val ProxyLineInset = 1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:297` | `internal val GripZone = 30.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:298` | `private val GripGap = 1.8.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:300` | `private val HandleInset = 9.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:301` | `private val HandleZone = 22.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:303` | `private val MultiBarHeight = 48.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:305` | `private val SnapZone = 8.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:306` | `private val SnapLine = 1.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:307` | `private val ScrubSnapEscape = 500.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:312` | `private val LiftShadowStep = 1.5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:327` | `private val CacheBarHeight = 3.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:2375` | `private val KeyFaint = DpSize(6.4.dp, 9.6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:2376` | `private val KeyOther = DpSize(9.25.dp, 14.6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:2377` | `private val KeyHere = DpSize(12.1.dp, 18.5.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:2378` | `private val KeyGrab = 14.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt:2379` | `private val GripStub = 2.5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/VoiceSheet.kt:168` | `private val RoundedCorner = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/VolumePanel.kt:73` | `private val ThumbRadius = 5.9.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/VolumePanel.kt:74` | `private val BarShape = RoundedCornerShape(4.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:109` | `val PhoneWidth = 384.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:110` | `val PhoneHeight = 832.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:112` | `val PanelHeight = 200.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:114` | `private val SideWidth = 340.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:164` | `private val RailEditorWidth = 840.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt:165` | `internal val LeftRailWidth = 55.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/desk/DeskScrollbar.kt:33` | `private val Reach = 14.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/desk/DeskScrollbar.kt:34` | `private val Thickness = 6.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/desk/DeskScrollbar.kt:35` | `private val Inset = 3.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/desk/DeskScrollbar.kt:36` | `private val MinThumb = 32.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/desk/DeskWorkspace.kt:73` | `private val MinPreview = 320.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/effects/AiMarkRow.kt:43` | `internal val AiMarkRowHeight = 37.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/effects/AiMarkRow.kt:44` | `internal val AiMarkRowGap = 6.5.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/CameraPanel.kt:98` | `private val RowHeight = 40.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/CameraPanel.kt:99` | `private val BoxWidth = 76.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/CropPanel.kt:94` | `private val CropPageEdge = 28.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/EasingPanel.kt:107` | `private val TileShape = RoundedCornerShape(6.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/EffectSettings.kt:263` | `private val MaxRowCut = 8.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/EffectsPanel.kt:241` | `private val RowShape = RoundedCornerShape(5.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/FrameGrid.kt:72` | `private val BarHeight = 40.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/MoveTransformPanel.kt:874` | `private val FlipSlop = 20.dp` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/PanelParts.kt:106` | `internal val PanelShape = RoundedCornerShape(4.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/SpriteControllerPanel.kt:135` | `private val CardShape = RoundedCornerShape(10.dp)` |
| `shared/kotlin/app/absentmotion/ui/editor/panels/SpriteControllerPanel.kt:138` | `private val ChipShape = RoundedCornerShape(8.dp)` |
| `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt:249` | `private val GroupGap = 18.dp` |
| `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt:250` | `private val FieldsGap = if (DESK) 16.dp else GroupGap` |
| `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt:251` | `private val FieldGap = 6.dp` |
| `shared/kotlin/app/absentmotion/ui/export/ExportScreen.kt:686` | `private val SheetMaxWidth = 720.dp` |
| `shared/kotlin/app/absentmotion/ui/home/AboutScreen.kt:154` | `private val RowShape = RoundedCornerShape(7.dp)` |
| `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt:127` | `private val ContentMax = 1920.dp` |
| `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt:128` | `private val CardMin = 240.dp` |
| `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt:129` | `private val CardMax = 400.dp` |
| `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt:130` | `private val TileGap = 16.dp` |
| `shared/kotlin/app/absentmotion/ui/home/DeskHome.kt:131` | `private val GridPad = 24.dp` |
| `shared/kotlin/app/absentmotion/ui/home/HomeScreen.kt:187` | `private val BarHeight = 72.dp` |
| `shared/kotlin/app/absentmotion/ui/home/HomeScreen.kt:188` | `private val PlusOverhang = 16.dp` |
| `shared/kotlin/app/absentmotion/ui/home/NewProjectSheet.kt:136` | `private val FieldShape = RoundedCornerShape(10.dp)` |
| `shared/kotlin/app/absentmotion/ui/home/NewProjectSheet.kt:137` | `private val SheetWidth = 384.dp` |
| `shared/kotlin/app/absentmotion/ui/home/SettingsDrawer.kt:102` | `private val PanelShape = RoundedCornerShape(7.dp)` |
| `shared/kotlin/app/absentmotion/ui/home/SettingsDrawer.kt:106` | `internal val CardGap = 10.dp` |
| `shared/kotlin/app/absentmotion/ui/home/SettingsDrawer.kt:139` | `internal val DrawerWidth = 280.dp` |
| `shared/kotlin/app/absentmotion/ui/home/TemplateEditor.kt:108` | `private val Rounded = RoundedCornerShape(12.dp)` |
| `shared/kotlin/app/absentmotion/ui/home/ToolsCustomize.kt:276` | `private val BlockHeight = 96.dp` |
| `shared/kotlin/app/absentmotion/ui/home/ToolsCustomize.kt:543` | `private val QuickSlot = 44.dp` |
| `shared/kotlin/app/absentmotion/ui/home/ToolsTab.kt:499` | `private val WideToolSheet = 840.dp` |
| `shared/kotlin/app/absentmotion/ui/home/ToolsTab.kt:500` | `private val FramedTwoColumns = 720.dp` |
| `shared/kotlin/app/absentmotion/ui/onboarding/Onboarding.kt:275` | `private val PictureShape = RoundedCornerShape(12.dp)` |
| `shared/kotlin/app/absentmotion/ui/tutorial/TutorialHost.kt:519` | `private val TAP_LIMIT = 140.dp` |

Named token count in table: 155. Excluded from this table as non-layout declarations: `adaptive/Adaptive.kt:84` (`LogoMark`, brand vector), `editor/panels/EffectSettings.kt:261` (`LocalRowCut`, composition local), `home/UserTools.kt:120` (`CheckMark`, vector), and `home/WideHome.kt:35` (`WideCard`, modifier).

Inline `.dp` literals are broader: 230 distinct values and 6,679 occurrences across the shared UI tree. The highest-frequency layout values are `8.dp` (648), `12.dp` (493), `6.dp` (447), `10.dp` (443), `4.dp` (436), `16.dp` (430), `24.dp` (269), `14.dp` (217), `2.dp` (206), `1.dp` (201), `20.dp` (198), `3.dp` (138), `40.dp` (137), `5.dp` (129), and `48.dp` (128). Rounded-corner literal frequencies are led by `12.dp` (97), `10.dp` (71), `6.dp` (70), `4.dp` (62), `8.dp` (57), `14.dp` (37), `5.dp` (34), and `16.dp` (22).

## Appendix E — UI resources and asset surface

### E.1 String resources

| Item | Count | Source |
|---|---:|---|
| Default strings | 3,720 unique keys / 3,938 lines | `shared/res/values/strings.xml` |
| Locale folders | 31 | `shared/res/values-*/strings.xml` |
| Full translations | 30 locales x 3,707 strings | `values-ar` through `values-zh-rTW`, including `values-bn` |
| Partial translation | 1 locale x 73 strings | `values-en-rGB/strings.xml` |
| Distinct `R.string.*` keys referenced by shared UI | 2,467 | all resolved by `shared/res/values/strings.xml` |
| Total `R.string.*` references in shared UI | 4,210 | source audit, before deduplication |
| Brand-sensitive resources | audit required | `strings.xml` entries containing AbsentMotion identity; do not copy brand text |

TARGET currently has one default string resource and no shared locale catalogue; the i18n adapter and resource migration are mapped in `STACK_MAP.md`.

### E.2 Fonts, effects and other shared assets

| Asset group | Count | Size or detail | Path |
|---|---:|---|---|
| Bundled font families | 50 directories | 125 files, 9,096,642 bytes; each family carries its own OFL licence text where present | `shared/assets/fonts/` |
| Effect assets | 933 files | 63,210,307 bytes: 614 under `thumb/`, 289 at effect root, 30 under `i18n/` | `shared/assets/effects/` |
| Effect file types | 5 | `.webp` 359, `.json` 302, `.mp4` 147, `.avif` 109, `.png` 16 | `shared/assets/effects/` |
| Shared asset groups | 14 top-level directories | `beats`, `community`, `downloader`, `effect-packs`, `effects`, `emoji`, `faces`, `fonts`, `help`, `motions`, `presets`, `tracking`, `tutorial`, `whats-new` | `shared/assets/` |
| Android UI resource files | 7 | launcher background/foreground, notification icon, launcher mipmap, data extraction, file paths, locales config | `android/src/main/res/` |

The 50 font families are: AbrilFatface, AlfaSlabOne, AmaticSC, Anton, Bangers, BebasNeue, Bitter, BlackOpsOne, Bungee, Cairo, Caveat, Cinzel, Comfortaa, DMSans, DMSerifDisplay, DancingScript, Fredoka, GreatVibes, Hind, Inter, JetBrainsMono, Kanit, KaushanScript, Lobster, Lora, Manrope, Montserrat, Mulish, NotoSerif, Nunito, OpenSans, Orbitron, Oswald, Pacifico, PermanentMarker, PlayfairDisplay, Poppins, PressStart2P, Prompt, Quicksand, Raleway, Righteous, Roboto, RobotoMono, RobotoSlab, Rubik, Satisfy, SpaceMono, Tajawal, WorkSans.

Effect assets, font files and effect thumbnails are **not** cleared for copying by this inventory. They are source-owned or third-party art covered by `NOTICE` and README credits; the effects audit and NOTICE work are later phases.

## Appendix F — UI-adjacent code that must not be copied

The inventory covers UI shape and interaction only. The following SOURCE dependencies appear inside UI files but are outside the transplant boundary; they must be replaced by TARGET-owned services through adapters.

| SOURCE dependency seen in UI | Files importing it (count) | TARGET replacement direction |
|---|---:|---|
| `app.absentmotion.editor.EditorState` | 91 | TARGET `AppViewModel`, `ProjectRepository`, and `ProjectRenderer`, exposed through a UI adapter. |
| `app.absentmotion.model.*` (`Scene`, `Layer`, effects, keyframes) | 510 imports | TARGET `model/ProjectModels.kt` and `effects/EffectCatalogModels.kt`; map only UI-facing view data. |
| `app.absentmotion.platform.*` | 307 | Android/TARGET platform adapters; source KMP platform abstraction is not copied. |
| `app.absentmotion.library.*` | 208 | TARGET `data/ProjectRepository`, `SettingsRepository`, `KeyVault`; feature-gated library surfaces. |
| `app.absentmotion.export.*` | 175 | TARGET `engine/Mp4Exporter` and export settings/result models. |
| `app.absentmotion.R` and string resources | 157 imports / 2,467 keys | TARGET `com.example.R` with migrated, brand-filtered strings and i18n adapter. |
| `app.absentmotion.ai.*` | 151 | TARGET `ai/ProviderClients`, `ai/AiAgentOrchestrator`; no SOURCE AI models or prompts. |
| `app.absentmotion.tools.*` | 141 | TARGET-owned tool features or feature-gated UI; no FFmpeg/tool binaries. |
| `app.absentmotion.audio.*` | 90 | TARGET preview/export audio path; no source audio DSP or model. |
| `app.absentmotion.media.*` | 64 | TARGET media repository/Coil/Android pickers. |
| `app.absentmotion.effects.*` | 60 | TARGET `effects/EffectCatalog` and `engine/EffectKernels*`; no source effects, LUTs or shaders. |
| `app.absentmotion.engine.*` | 23 | TARGET `ProjectRenderer`; source C++ engine is excluded. |
| `app.absentmotion.i18n.*` | 56 | TARGET resource adapter with `UiText`-like formatting only if needed. |
| `app.absentmotion.fonts.*` | 14 | TARGET font layer and licence-cleared assets. |
| `app.absentmotion.desk.*` | 15 | TARGET adaptive/wide policy and pointer/keyboard adapter; no desktop launcher. |

Also excluded without exception: SOURCE C++/CMake/NDK sources, native `.so` libraries, exporters and codecs, AI model weights and inference code, project archive format (`absproj`/XML model code), audio DSP, 3D/physics code, effect/LUT/shader assets, package name/applicationId, launcher branding, AbsentMotion name/logo/links and third-party art without a cleared licence.

