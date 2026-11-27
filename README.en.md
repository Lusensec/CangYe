# CangYe (藏页)

> A "bookmarks-only" Android browser. No address bar, no search box — just the pages you saved.

简体中文 | [English](README.en.md)

<p align="center">
  <img src="docs/icon-preview.png" width="120" alt="CangYe icon" onerror="this.style.display='none'">
</p>

## The idea

A normal browser starts with "what do I want to search?". CangYe starts with "I want to go back to that page".

Daily reports, docs, tutorials, dashboards, admin panels — you open them every day, but they are not worth retyping a URL for. CangYe pins their entry points to the home screen, so it feels like an app drawer that belongs only to you.

## Features

- **Save pages** — paste a URL; the page title and favicon are fetched automatically
- **Groups & filtering** — custom groups (Reading / Tools / Work …), live filtering by title, URL or group
- **Drag to reorder** — long-press a card and drag; the target slot highlights, with haptic feedback on drop and edge auto-scroll. `⋮` menu also has move up / move down
- **Immersive browsing** — tap a card to open the page with no address bar; the back key walks the history, and one more press returns to the list
- **Local only** — data lives in the app's private directory; no account, no upload, no telemetry
- **Import / export** — one-tap JSON backup for migrating to a new phone
- **Dark UI** — dark by default

## Install

Download the latest `CangYe-vX.Y.Z.apk` from [Releases](https://github.com/Lusensec/CangYe/releases) and allow "install from unknown sources" on your phone.

- Android 8.0 (API 26) or newer
- ~55 KB, zero third-party dependencies, no ads, no analytics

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
  layout/          home, list item, web view, edit dialog
  drawable/        backgrounds, icons, adaptive launcher icon
  values/          colors, strings, theme
java/com/webnest/app/
  MainActivity.java   home: card list / group chips / search / drag reorder / import & export
  WebActivity.java    web view: no address bar, progress bar, back-key handling
  LinkStore.java      local JSON store (atomic write via tmp + rename)
  LinkAdapter.java    list adapter with async icon loading
  IconLoader.java     favicon loader, in-memory LRU + disk cache
  Util.java           URL normalization, title fetching, clipboard, external intents
build.py              dependency-free build script
tools/make_icon.py    renders the 512px icon preview PNG used in this README
```

## Data & privacy

All saved pages live in `webnest_links.json` inside the app's private storage. No account, nothing uploaded. The only network requests are fetching the title and favicon of the site you just added.

## Versioning

The app version shown next to the title on the home screen matches the Release tag. See [Releases](https://github.com/Lusensec/CangYe/releases) for the latest build.

## Signing

This repository does **not** ship a signing keystore (`keystore/` is git-ignored). Building locally generates `keystore/webnest.jks` automatically. To install your build over the official APK, you need the same certificate.

## License

[MIT](LICENSE)
