# CangYe (藏页)

> A "bookmarks-only" Android browser. No address bar, no search box — just the pages you saved.

[简体中文](README.md) | English

<p align="center">
  <img src="docs/icon-preview.png" width="120" alt="CangYe icon" onerror="this.style.display='none'">
</p>

## The idea

A normal browser starts with "what do I want to search?". CangYe starts with "I want to go back to that page".

Daily reports, docs, tutorials, dashboards, admin panels — you open them every day, but they are not worth retyping a URL for. CangYe pins their entry points to the home screen, so it feels like an app drawer that belongs only to you.

## Features

- **Save pages** — paste a URL; the page title and favicon are fetched automatically
- **Folder-style groups** — each group is a collapsible folder showing its item count; children are indented. Drop a link on a folder header to move it into that group
- **Group management** — create / rename (pencil on the header) / delete (links fall back to "Ungrouped", nothing is lost); the `⋮` menu can expand or collapse everything
- **Filtering** — live search across title, URL and group; matching groups auto-expand
- **Drag to reorder** — long-press a card and drag; the target slot highlights, with haptic feedback on drop and edge auto-scroll. `⋮` menu also has move up / move down
- **Drag groups** — long-press a folder header to drag the whole group (with its children) to a new position. Dropping on "Ungrouped" sends it to the end. Move up / move down are in the `⋮` menu too
- **Visible drop target** — while dragging, a blue line lights up on the top or bottom edge of the target row: top edge means insert before, bottom edge means insert after. The before/after decision carries a 10% hysteresis band, so small finger jitter near the midline no longer flips the target back and forth
- **Immersive browsing** — tap a card to open the page with no address bar; the back key walks the history, and one more press returns to the list
- **Local only** — data lives in the app's private directory; no account, no upload, no telemetry
- **Import / export** — one-tap JSON backup for migrating to a new phone
- **Three appearance modes** — follow system / force light / force dark, switchable from the `⋮` menu with instant effect
- **In-app updates** — `⋮` → Check for updates: the app reads the latest GitHub Release itself, downloads the APK and hands it to the system installer. Installing over the old version keeps every saved page and group order

## Appearance

`⋮` → **Appearance**, three modes:

| Mode | Behaviour |
| --- | --- |
| Follow system | Default. Matches the system setting and rebuilds instantly when it changes |
| Light | Always light, regardless of system (status/navigation bar icons turn dark automatically) |
| Dark | Always dark, regardless of system |

No AndroidX here either, and not a single `if (isDark)` in the UI code: colours and styles live in `res/values/` (light) and `res/values-night/` (dark), and forced modes override `uiMode` through `createConfigurationContext()`, letting Android's resource matcher pick the right palette.

## Tech stack

**No UI framework — deliberately.**

| Layer | Used | Not used |
| --- | --- | --- |
| Language | Java 8 (`-source 8 -target 8`) | Kotlin |
| UI | Framework widgets (`ListView` / `BaseAdapter` / `PopupMenu` / `AlertDialog` / `WebView`) | AndroidX, Jetpack, Material Components, Compose |
| Build | `build.py` driving `aapt2` → `javac` → `d8` → `zipalign` → `apksigner` | Gradle, AGP |
| Dependencies | none (0 third-party libraries, no dependency download) | Retrofit / Glide / Room / Gson … |

The payoff: a **74 KB** APK, no AAR resolution, no Gradle daemon, and ~10 s from edit to signed APK. The cost is hand-rolling what a framework would normally give you — async icon loading with memory/disk caches, atomic JSON persistence, drag-to-reorder without `ItemTouchHelper` (including telling a link drag from a group drag and drawing the drop indicator yourself), three-mode theming, and in-app updates (parse the Release yourself and wire up `DownloadManager`, since there isn't even AndroidX's `FileProvider` here).

## Install

Download the latest `CangYe-vX.Y.Z.apk` from [Releases](https://github.com/Lusensec/CangYe/releases) and allow "install from unknown sources" on your phone.

- Android 8.0 (API 26) or newer
- ~74 KB, zero third-party dependencies, no ads, no analytics

## Build from source

No Gradle. The build calls `aapt2` / `javac` / `d8` / `apksigner` directly.

```bash
python build.py          # build into dist/
python build.py install  # build and install over adb to a connected device
```

Requirements:

| Dependency | Notes |
| --- | --- |
| Python 3.8+ | Runs the build script |
| JDK 11+ | Uses `JAVA_HOME`, otherwise auto-detects Android Studio's bundled `jbr` |
| Android SDK | Needs `build-tools` and `platforms`; reads `ANDROID_HOME` or `sdk.dir` in `local.properties` |

Pipeline: `aapt2 compile` → `aapt2 link` → `javac` → `d8` → inject `classes.dex` → `zipalign` → `apksigner`. About 10 seconds, fully offline after the SDK is in place.

## Project layout

```
AndroidManifest.xml
res/
  layout/          home, group header, list item, web view, edit dialog
  drawable/        backgrounds, icons, adaptive launcher icon
  values/          light palette, strings, light theme
  values-night/    dark palette and dark theme (same names, resolved via uiMode)
java/com/webnest/app/
  MainActivity.java   home: folder groups / expand-collapse / search / link and group drag reorder / group ops / import-export
  WebActivity.java    web view: no address bar, progress bar, back-key handling
  LinkStore.java      local JSON store: links + ordered groups (atomic write via tmp + rename)
  LinkAdapter.java    two-type row adapter: group header (folder icon / count / rename) and link row
  IconLoader.java     favicon loader, in-memory LRU + disk cache
  Util.java           URL normalization, title fetching, clipboard, external intents
  ThemeHelper.java    appearance modes: preference, uiMode override, status-bar icon polarity
  Updater.java        update check: read the GitHub Release, compare versions, DownloadManager, installer hand-off
  DropHint.java       drop-target math: row ratio + hysteresis band (pure logic, unit-testable off-device)
build.py              dependency-free build script
tools/make_icon.py    renders the 512px icon preview PNG used in this README
```

## Data & privacy

All saved pages live in `webnest_links.json` inside the app's private storage. No account, nothing uploaded. There are only two network calls: fetching the title and favicon of the site you just added, and querying GitHub for the latest Release when you tap "Check for updates" — nothing happens in the background.

Updates use GitHub's public API (`api.github.com/repos/Lusensec/CangYe/releases/latest`, read-only, no token). The download goes through the system `DownloadManager` into the public Downloads folder, then the system installer performs the in-place upgrade. The APK must be signed with the same certificate, otherwise the installer refuses the upgrade.

## Versioning

The app version shown next to the title on the home screen matches the Release tag. See [Releases](https://github.com/Lusensec/CangYe/releases) for the latest build.

## Signing

This repository does **not** ship a signing keystore (`keystore/` is git-ignored). Building locally generates `keystore/webnest.jks` automatically. To install your build over the official APK, you need the same certificate.

## License

[MIT](LICENSE)
