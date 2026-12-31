# Third-party notices

## AbsentMotion UI

Portions of the application UI — including screen structure, interaction patterns, and the
hand-drawn `ImageVector` icon geometry under `app/src/main/java/com/example/ui/icons/` — are
adapted from the AbsentMotion project (`shared/kotlin/app/absentmotion/ui/**` and
`shared/kotlin/app/absentmotion/ui/**/*Icons.kt`).

- Copyright: AbsentMotion contributors
- License: Apache License, Version 2.0 — https://www.apache.org/licenses/LICENSE-2.0
- The original project ships its licence and bundled third-party notices in
  `shared/assets/licenses.txt`. Only UI structure, UI behaviour, and icon path geometry were
  adapted; no AbsentMotion effect definitions, effect assets, shaders, render pipelines, or
  native engine code are included.
- Files carrying adapted geometry are `AudioIcons.kt`, `CameraIcons.kt`, `ChromeIcons.kt`,
  `DrawingIcons.kt`, `EffectIcons.kt`, `ExportIcons.kt`, `HomeIcons.kt`, `MediaIcons.kt`,
  `PanelIcons.kt`, `SelectionIcons.kt`, `TextIcons.kt` and `TimelineIcons.kt` under
  `app/src/main/java/com/example/ui/icons/`. `AppNavIcons.kt` in the same folder contains new
  line icons authored for this app in the same 24 dp / rounded-stroke family (bottom navigation,
  Settings categories, send). Text invites and theme/component structure were re-authored in
  Compose against TARGET's own models and engine.
- Palette token values and motion timing/easing constants adapted from AbsentMotion
  `ui/theme/Am.kt` and `ui/theme/Motion.kt` live in
  `app/src/main/java/com/example/ui/transplant/tokens/SourceTokens.kt` and
  `app/src/main/java/com/example/ui/transplant/motion/MotionTokens.kt`. They are scaffolding
  for the token resolver; the live AI Motion palette remains TARGET's `StudioPalette`.
- Effect library thumbnails in `ui/screens/editor/EffectsPanels.kt` are drawn procedurally with
  Compose primitives from TARGET `EffectCatalog` metadata. No AbsentMotion effect art,
  thumbnails, effect packs, shaders or assets are bundled.
- The stable update signing identity in `keystore/ai-motion-debug.p12` is generated for AI
  Motion and contains no third-party material.

## Fonts

- **Inter** — Copyright The Inter Project Authors, licensed under the SIL Open Font License 1.1.
  Bundled at `app/src/main/res/font/inter.ttf`.
- **Roboto Mono / platform monospace** — provided by the Android system monospace family; no font
  file is bundled by this app for the monospace role.

Any additional bundled font families copied from AbsentMotion (`shared/assets/fonts/`) must keep
their accompanying OFL licence files and be listed here when added.
