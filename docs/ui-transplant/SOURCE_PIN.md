# SOURCE_PIN — AbsentMotion UI transplant source pin

Phase: **Phase 1 only — source pin and documentation. No UI code is transplanted by this phase.**

Pin date: 2026-12-31 (device local date).

## 1. Resolved source and target roots

| Role | Path | Notes |
|---|---|---|
| SOURCE directory requested in the master prompt | `/storage/emulated/0/AI Motion/AbsentMotion-main/` | Contains one child directory, `AbsentMotion-main/`. |
| **Resolved SOURCE root (read-only)** | `/storage/emulated/0/AI Motion/AbsentMotion-main/AbsentMotion-main/` | Every `path:line` citation in `INVENTORY.md` is relative to this directory, or explicitly prefixed with `shared/kotlin/app/absentmotion/ui/` or `android/…`. |
| TARGET root | `/storage/emulated/0/AI Motion/AI Motion/` | `origin` = `https://github.com/Ronimkhh/VYNTORA.git`, branch `main`. |
| TARGET baseline commit before Phase 1 | `fef3939` — `Fix all Kotlin compile errors from CI build` | Working tree clean before creating `docs/ui-transplant/`; the only uncommitted addition is this documentation directory. |

The SOURCE path is **read-only by policy**. Do not edit, format, build, initialise Git, or install dependencies in it. No TARGET product source, resource, Gradle, or workflow file was changed while producing Phase 1.

## 2. Why this pin does not use a Git commit

SOURCE has **no `.git` directory**; it was delivered as a source archive/checkout pair (`NO_GIT` confirmed under the resolved root). A commit id therefore cannot identify the source. Provenance is pinned instead by:

1. The version file shipped by SOURCE.
2. SHA-256 hashes of the files that define the build, the host route table, the main editor screens and the theme/motion token systems.
3. Full-tree and per-area manifest digests over every file's raw bytes and relative path.

All paths below are relative to the resolved SOURCE root unless written in full. Hashes are lowercase hexadecimal SHA-256.

## 3. Source version

Source: `version.properties:1-2`.

```properties
versionName=6.1.1
versionCode=83
```

| Field | Value |
|---|---|
| `versionName` | `6.1.1` |
| `versionCode` | `83` |
| Application namespace in SOURCE | `app.absentmotion` |
| UI package root in SOURCE | `app.absentmotion.ui` |
| Root layout | `shared/`, `android/`, `pc/`, plus `ios/`, `linux/`, `macos/`, `windows/`, `site/`, `third_party/`, `tools/`, `testdata/`, `fastlane/`, `docs/` |

## 4. Pinned file hashes

These files are the primary provenance anchors for the Phase 1 inventory and the planned transplant. They were re-hashed against the resolved root on the pin date.

| SHA-256 | Source file | Why pinned |
|---|---|---|
| `8680cedce0475e48684428d7fce54557701ecb800008d5c55770d10b0bcf2244` | `version.properties` | Source version `6.1.1` / `83`. |
| `5ac16cff5c8f36ff533046866903c22c03bc9ab9705bcd137c078144c07be65c` | `settings.gradle.kts` | Module graph and repository setup. |
| `6c3237ca1d17661d1b32207e53b24734a6d2c2c29def49871015fbe23f50079a` | `build.gradle.kts` | Top-level plugin and version declarations. |
| `42df97dc07049ae23d2ad5a1674662e2a5dba2e766eb7ac37ca4518d81fff1e1` | `gradle/wrapper/gradle-wrapper.properties` | Gradle 9.8.2 wrapper pin. |
| `057e3083c361e1742f170b48d43369e0b931bb18e850e093b51595db07c1b026` | `android/build.gradle.kts` | Android/Compose stack, flavors, native build and dependencies. |
| `f255972e1ce38e7e1bf37caa0dc0faef07fbc852354ed378a75fb8487104ef6b` | `android/src/main/kotlin/app/absentmotion/MainActivity.kt` | Host routing table at lines 310-436. |
| `6b9183176b7898911e8d00f2fb87faa79938e25fc6d6b7461f43ef23afd4aaf8` | `shared/kotlin/app/absentmotion/ui/theme/Am.kt` | 65-field `Palette`, built-in palettes and `Am` accessors. |
| `e4c2e32d04f8fe103aa5a7aef35b210666fe464574e6e053f820f6f04cc6aed6` | `shared/kotlin/app/absentmotion/ui/theme/Motion.kt` | Motion constants, easing, presence, press and theme fade. |
| `fbf3975545a1f95d921a6e4b4f0fd7893047fb8c3e63dac0e129388e9364a6cc` | `shared/kotlin/app/absentmotion/ui/editor/EditorScreen.kt` | Editor route entry, phone body and wide/phone choice. |
| `db287cd866be53710858da8db9a02bd9a9caafb0163484f65270e6991131c38e` | `shared/kotlin/app/absentmotion/ui/editor/WideEditor.kt` | Wide editor layout, `LocalWide`, `LocalTablet`, tablet policy. |
| `12edb951fb807715f41aa96cc4a2d21a6e0160ff6894112785d2af31a3c68ec8` | `shared/kotlin/app/absentmotion/ui/editor/EditorTopBar.kt` | Editor top bar structure. |
| `3e9aad9b4dc7311ab55efb97cc18855c389fec55893dd0d695529020a93eff8b` | `shared/kotlin/app/absentmotion/ui/editor/Timeline.kt` | Timeline surface, track rows and gesture geometry. |
| `deebb3b18528f0f67522679c4428611e9bb5f6114fd146033ada7a4e2d5492fa` | `shared/kotlin/app/absentmotion/ui/editor/Preview.kt` | Preview canvas, overlays and gizmos. |
| `f4867242a2e9d75f6d834680e15fa15ccf60c0b5abe95e8ee1808fce2febc4b5` | `shared/kotlin/app/absentmotion/ui/editor/EditorMenus.kt` | Editor popup menus and dialog chrome. |
| `7ae3478223a620080172afa19e92a5e46a685b38e965cae7344fd42e625ba082` | `shared/kotlin/app/absentmotion/ui/editor/AddPopup.kt` | Add-item popup geometry. |
| `8fe612da967494e21a24aa0705ae40183f46c2b4bce1168d4863f10837238878` | `shared/kotlin/app/absentmotion/ui/home/HomeScreen.kt` | Phone home screen structure. |
| `522b9e27e2455700be13e7910d9ff9f2303bac6d4976d92e7d5708ff9316e39c` | `shared/kotlin/app/absentmotion/ui/editor/effects/EffectBrowser.kt` | Effect browser and category UI. |
| `d259f31f57db942e92a1fc12f7de106608d1d19ca1303e5b5cad39eddb618546` | `shared/res/values/strings.xml` | Default English string catalogue (3,720 keys). |
| `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30` | `LICENSE` | Apache License 2.0 text. |
| `dfdf57ad8eded9ff57e90c5956c1228f7207d4c1c3f30564f386e75fc992d982` | `NOTICE` | Required AbsentMotion credit. |
| `a16d1e0544067f7122ad339a4ecf85e564d8d58b1dc33fd5b1a1ae653aa0fcfe` | `THIRD_PARTY_NOTICES.md` | Third-party components, fonts/icons/effect thumbnails section, and licence texts. |
| `701810aa7a49eab618f993568e206569b5dcfc921d9d7317a7b36de50104de71` | `README.md` | Feature and licence overview, credits and compatibility notes. |

## 5. Tree manifest digests

### 5.1 Manifest algorithm

Each manifest digest is computed reproducibly as follows:

1. Enumerate every regular file below the stated root, including dotfiles and files in nested directories.
2. Sort by POSIX relative path, ascending, case-sensitive byte order.
3. For each file, read raw bytes and compute lowercase SHA-256.
4. Build one UTF-8 line per file in the form `<sha256><two spaces><relative-path><LF>` (the `sha256sum` text format).
5. The manifest digest is the SHA-256 of the concatenated line blob (trailing LF included).

This digest changes if any byte of any file changes, if a file is added, or if a file is removed.

### 5.2 Full-tree pin

| Tree | Files | Bytes | Manifest SHA-256 |
|---|---:|---:|---|
| Entire resolved SOURCE root, including hidden files and all platform folders | 13,793 | 220,333,985 | `e6e7127f413f3ad32154d16933f341bd2fd3f8898d48bf768ef87629eeeaa933` |

### 5.3 Area digests

| Area (relative to resolved SOURCE root) | Files | Bytes | Manifest SHA-256 |
|---|---:|---:|---|
| `shared/kotlin/app/absentmotion/ui/` | 221 | 3,852,636 | `ee076a46b5bd0baf4829df6f35d1cde4b90f64dae078acf2e45d2b7bc9de514d` |
| `shared/kotlin/` | 473 | 7,061,730 | `5ad5c7fda364c78dd37d52b59c5bb0aadbf56217c33dcf57025146df62bcdad3` |
| `android/src/main/kotlin/app/absentmotion/ui/` | 14 | 141,047 | `6fbfc6519bddd0e986045fc1d993ddaec52e50b827a676fa9e48db981b59d3ba` |
| `shared/res/` | 32 | 10,729,122 | `929ed7796da09abd6699376acddb992643c960376b40939fe5054f2aed8e4e1d` |
| `shared/assets/` | 10,823 | 142,641,753 | `d2fbca9dae08f05f52003cecaafd0cf5494c9a318117b59a7916b6609de40a0f` |
| `shared/assets/fonts/` | 125 | 9,096,642 | `83e04c5cd7487be33f6671a0bd4f6df3e51c009116b9de51f294d253c93ee03b` |
| `shared/assets/effects/` | 933 | 63,210,307 | `09c834784c18bd699a5a3f6716d8c37462d2d12be9f7ae1f197254aef9e9bcfb` |
| `shared/cpp/` | 91 | 1,937,517 | `3245fc5a4789ba32cff0a70c64ace282091b49c4607931b0e195869a2333e7a0` |

### 5.4 Source text scale

| Scope | `.kt` files | Lines |
|---|---:|---:|
| Whole SOURCE tree | 1,726 | 298,694 |
| `shared/kotlin/` | 473 | 136,147 |
| `shared/kotlin/app/absentmotion/ui/` (shared UI) | 221 | 70,990 |
| `android/src/main/kotlin/app/absentmotion/ui/` (Android-only host UI) | 14 | 2,912 |

Line counts use the source text as stored, split into lines as a text editor would display them. The UI tree counts are itemised in `INVENTORY.md`.

## 6. Licence, credit and third-party asset obligations

### 6.1 Project licence and required credit

- `LICENSE` is the **Apache License, Version 2.0** text (first line: `Apache License`, version `2.0, January 2004`).
- `NOTICE` (verbatim text, 6 newline-terminated lines):

```text
AbsentMotion
Copyright 2026 The AbsentMotion authors

Based on AbsentMotion by the AbsentMotion authors, https://github.com/Comett1225/AbsentMotion

Anyone who redistributes AbsentMotion or builds on it must keep this NOTICE file and show the credit above where their app lists licences or credits.
```

- `THIRD_PARTY_NOTICES.md` states that AbsentMotion 5.5 and later is Apache-2.0, while releases 5.0–5.4.6 were GPL-3.0 and 4.x and earlier were Apache-2.0. The pinned source is 6.1.1, so Apache-2.0 applies to the source as shipped.
- **Obligation for later phases:** keep the AbsentMotion credit and NOTICE text in the TARGET licences/credits surface, and carry through the licence obligations of any third-party UI structure, geometry, font or asset actually reused. An `AI Motion` / VYNTORA credits screen must not present the transplanted UI as wholly original or remove the AbsentMotion attribution.
- This Phase 1 documentation records the obligation; it does not itself modify TARGET's licence or credits screen. Cleanup and NOTICE work are scheduled for the final phase.

### 6.2 Third-party notices relevant to UI work

`THIRD_PARTY_NOTICES.md` lists the source's engine libraries, machine-learning models, Kotlin/Compose libraries, and (section 4) fonts, icons, effect thumbnails and Community effect packs. Consequences for this transplant:

- **Fonts:** `shared/assets/fonts/` contains 50 family directories and 125 files, with 50 licence/readme files across those directories. Font families are third-party works under their own licences; a font may only be copied into TARGET when its bundled licence is retained and compatibility with redistribution is confirmed.
- **Effect art and thumbnails:** `shared/assets/effects/` contains 933 files (63,210,307 bytes; 614 files under `thumb/`, 289 at the effect root, 30 under `i18n/`) plus effect packs under `shared/assets/effect-packs/`. The README and NOTICE credit third-party effect art and models. None of this art is copied by Phase 1; effect catalogue, thumbnails and asset licensing are audited in a later phase, against TARGET's own `EffectCatalog`.
- **Icons:** the shared UI's 258 `ImageVector` icon properties and its procedural Canvas glyphs are part of the SOURCE UI code. Social/third-party brand glyphs and the AbsentMotion brand marks are listed in `INVENTORY.md` Appendix C.3 and are **not** cleared for copying. The remaining icon geometry is transplanted as UI structure subject to the Apache-2.0 notice and attribution above.
- **Effect packs downloaded from Community:** those are remote third-party assets and are outside the scope of this pin and of any UI copy.

### 6.3 Brand and identity exclusions

The source pin identifies the SOURCE by name only for provenance. TARGET must not inherit `app.absentmotion` as its package/application id, must not copy the AbsentMotion launcher icon or notification icon, and must not present AbsentMotion wordmarks, logos, links or social marks as its own. The specific source marks to replace are itemised in `INVENTORY.md` Appendix C.3 and the exclusions are repeated in `STACK_MAP.md`.

## 7. Pin verification and change policy

Before any later phase edits TARGET:

1. Recompute `sha256sum version.properties android/build.gradle.kts android/src/main/kotlin/app/absentmotion/MainActivity.kt shared/kotlin/app/absentmotion/ui/theme/Am.kt shared/kotlin/app/absentmotion/ui/theme/Motion.kt` inside SOURCE and compare with section 4.
2. Recompute the full-tree manifest digest from section 5.1 and compare with `e6e7127f413f3ad32154d16933f341bd2fd3f8898d48bf768ef87629eeeaa933`.
3. If SOURCE differs, stop and re-pin in `SOURCE_PIN.md` before touching TARGET; do not silently transplant from a drifted UI tree.

Expected drift sources to watch for: an archive extraction that preserves line-ending conversion, sync software that updates modification times only (mtime does not affect the digest), or a partial download that drops files under `shared/assets/`.

## 8. Cross-references

- `docs/ui-transplant/INVENTORY.md` — every shared UI file, composable, route, icon, token and asset count with `path:line` citations.
- `docs/ui-transplant/STACK_MAP.md` — SOURCE-to-TARGET stack comparison, dependency gaps, package/import mapping, adapter boundaries, excluded source code and acceptance criteria for the 5-tab single shell.
