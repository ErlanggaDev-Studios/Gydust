# Native Kotlin build — Libratamentum

The user asked for a native Kotlin app after the web prototype. This document records that
second build; the web report (`parity.md`, `build-log.md`) still describes the browser
prototype and must not be read as native evidence.

## Decision

- Android native, Kotlin 2.0.21, Jetpack Compose (Material 3), single activity.
- No WebView, no remote API, no INTERNET permission.
- Local JSON store (`filesDir/libratamentum.json`) with atomic writes and a `StateFlow`; no Room in
  v1 to keep the build small and backup inspectable.
- Navigation Compose, generated covers, system serif/sans/mono (no bundled fonts).

## Must-have coverage

| original core | native v1 | note |
| --- | --- | --- |
| Books / volumes / chapters | yes | create, rename, move chapter, duplicate, soft delete |
| Always-on autosave | yes | 550 ms debounce plus flush on stop/dispose |
| Version history + restore | yes | auto, 2-minute, manual, pre-restore, 40 per chapter |
| Cross-chapter search | yes | all books, book filter, case, regex |
| Replace all | yes | confirm, snapshots before replace |
| Markdown | partial | safe subset + preview + format bar |
| Export / backup | yes (batch 1) | PDF, PNG, HTML, DOCX, EPUB, Markdown, TXT per chapter, per book, and whole library; share text; JSON backup |
| Themes / typography | yes | four palettes, 3 fonts, size/line height |
| Statistics | yes | goal, streak, 12-week heatmap, recent |
| Trash | yes | restore, permanent delete confirm |
| Premium removal | yes | no account, paywall, ads, trial, or locked feature |
| Cloud sync / TTS | no | documented, not faked |
| App lock | no | would be misleading on local JSON |

## Checks actually run

- `./gradlew :app:assembleDebug` → **BUILD SUCCESSFUL**.
- `./gradlew :app:lintDebug` → **BUILD SUCCESSFUL**, 0 lint errors (warnings only:
  dependency updates, adaptive-icon monochrome, unused color).
- `aapt dump badging` → package `id.libratamentum.app`, versionName `1.0.0`, minSdk 26, target 35,
  label Libratamentum.
- `apksigner verify --print-certs` → debug certificate `CN=Android Debug`.
- APK contains `classes.dex`, `AndroidManifest.xml`, `resources.arsc`.
- `./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug` → **BUILD
  SUCCESSFUL**, 0 lint errors (batch 1 export work). Unit tests check the Markdown parser, TXT output, and the DOCX/EPUB zip
  parts; the PDF and PNG renderers are not unit-tested.
- Exports use no new dependency: `PdfDocument`, `Bitmap`/`StaticLayout`, and
  `java.util.zip` for DOCX/EPUB. Files are written through SAF, so no storage permission.
- `./gradlew :app:assembleRelease` → **BUILD SUCCESSFUL**; APK release unsigned di mesin
  ini karena keystore hanya ada di secret CI. Workflow `android.yml` menandatangani APK
  pada push ke `main`.
- Batch 2 menambah setelan tampilan, editor frasa, urut ulang bab/bagian, ganti nama
  bagian, pindah bab antar buku, kosongkan sampah, judul di riwayat, batas dan sorotan
  cari, grafik 7 hari, serta kartu hari aktif.
- Not run: emulator/device install, launch, UI flow, rotation, process death, SAF dialogs,
  opening exported files in other apps, import, or accessibility. `/dev/kvm` exists but the
  build user has no access, so no emulator was started. This is the main risk.

## Clean-room / brand

No original code, assets, fonts, screenshots, name, domain, or palette were used. The native
app keeps the Libratamentum name, warm-paper/deep-teal palette, generated covers and original
Indonesian sample prose from the web build. Brand and trademark screening still need the
checks listed in `brand.md` before any store release.

## Risks before calling it launchable

1. No runtime smoke test; Compose layouts can still overflow on small screens or with large
   font settings.
2. `LibratamentumStore` writes on a background coroutine, but abrupt process death can lose the last
   <400 ms; the UI labels unsaved state and `onStop` flushes.
3. JSON size and no encryption: fine for a personal notebook, not for sensitive/legal data.
4. No release keystore; the artifact is debug-signed.
5. No undo/redo toolbar; only platform text undo and version history.
6. No volume/chapter drag reorder.

## Recommended next

1. Physical-device smoke matrix (API 26, 33, 35; portrait/landscape; 200% font).
2. Instrumented Compose tests for create → write → reload → history restore → search replace.
3. Room + migration, then JSON import compatibility fixtures.
4. Undo/redo, cover illustration in PDF/PNG export, and batch 2 (display settings,
   reorder, trash cleanup, search and stats polish).
5. Release signing, privacy statement, and store listing assets (only after brand checks).
