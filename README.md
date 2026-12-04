# Fruit Launcher

An Android 13–16 home screen (launcher) styled after the iOS 26/27 SpringBoard with Liquid Glass.

## Build & install

```bash
./build.sh            # builds app/build/outputs/apk/release/app-release.apk
./build.sh --install  # builds and installs on a connected device (adb)
```

Requires JDK 17+ (`JAVA_HOME`, defaults to `~/.local/jdk/jdk-21`) and the Android SDK (`local.properties` → `sdk.dir`).
After installing, press Home and choose **Fruit Launcher**, or open **Launcher Settings → Set as Default Home App**.

## Features

- **Home Screen**: 4×6 grid of icons and widgets, iOS-style flow layout, multiple pages, floating glass dock (4 apps),
  glass **Search** button that turns into page dots while swiping.
- **Liquid Glass**: dock, search button, folders, menus, sheets, App Library tiles and Clear-style icons use an AGSL
  shader with edge refraction, darkened rim and specular highlights that follow device tilt (iOS 27 tweaks).
  A **Clear ↔ Tinted** slider controls the glass, like iOS 27.
- **Icons**: every app icon is masked to the iOS superellipse. Styles: **Default, Dark, Clear, Tinted**
  (uses Android 13 themed/monochrome icons when apps provide them), Small/Large icons.
- **Edit mode (jiggle)**: long-press empty space or choose *Edit Home Screen*. Drag to rearrange, drop onto another
  app to make a folder, move between pages (hold at the screen edge), into or out of the dock, out of folders.
  **Edit** menu → Add Widget, Customize, Edit Wallpaper, Edit Pages, Launcher Settings.
- **Context menus**: long-press an app for app shortcuts, Edit Home Screen, App Info, Remove App.
  Keep holding and move to start dragging.
- **Folders**: frosted glass tiles, open with a zoom animation, paged 3×3 grid, rename.
- **App Library** (swipe past the last page): Suggestions, Recently Added and automatic categories,
  plus an A–Z list with index scrubber when you tap the search field. Drag apps from it onto the Home Screen.
- **Spotlight** (swipe down or tap Search): app results, an inline calculator, web and Play Store search.
- **Today view** (swipe right on the first page): editable widget page (touch and hold to add, remove, reorder).
- **Swipe-home animation**: with gesture navigation, the closing app shrinks into its icon on the current page or in
  the dock (Launcher3's GestureNavContract, served by the system recents provider such as Trebuchet; no root).
- **Widgets**: built-in Weather (Open-Meteo, no account), Calendar, Up Next, Clock, Batteries, Suggestions; any
  Android widget can be added as well. *Add Widget* works like iOS: a gallery, every app with widgets, and per-app
  pages with an **Add Widget** button. Long-press an app or widget to switch between the app icon and widget sizes.
- **Wallpaper**: the launcher shows the system wallpaper, so it is the same image (and zoom) as the lock screen and
  app transitions, and changing it anywhere in the system is picked up. *Edit Wallpaper* is the iOS 26 editor
  (Pair · Color · Gradient · Photo | Blur); a wallpaper picked there becomes the system home and lock wallpaper.
  Glass needs the wallpaper pixels, which Android only gives with **All files access**
  (Launcher Settings → Allow Wallpaper Access); without it the glass uses the wallpaper's colours.
- **Languages**: English and Hungarian (Magyar), switchable in Launcher Settings → Language (or follow the system).
- **Notification badges** (needs notification access; counts stay on the device), Edit Pages (hide pages).

## Performance notes

The system draws the wallpaper; the launcher keeps one small pre-blurred copy of it. Glass surfaces sample that copy in a
single compiled AGSL shader (one texture read per pixel), so there is no per-frame blur on the home screen.
A real blur (RenderEffect) only runs on the home layer while an overlay such as a folder or Spotlight is open.
Icons are rendered once per style/size and cached. Motion highlights use the low-power game-rotation sensor
only while the launcher is visible; turn them off in Launcher Settings if you prefer.
