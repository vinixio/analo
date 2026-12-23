# Physical device test plan (Xiaomi TV Box)

Nothing in ANALO has been verified on the Xiaomi TV Box yet. Everything so far ran on an API 36 Android TV emulator.
This plan lists what to check on the real device and how to record results. Do not report a case as passed unless it was run on the device.

## 1. Install

1. On the box: Settings > Device Preferences > About > tap "Build" seven times, then enable Developer options > USB/Network debugging.
2. From a computer on the same network: `adb connect <box-ip>:5555`.
3. Build: `./gradlew :apps:android:assembleDebug`, then `adb install -r apps/android/build/outputs/apk/debug/android-debug.apk`.
   The release build is unsigned and cannot be installed; production signing is an owner decision.
4. Launch: `adb shell am start -n app.analo.dev/app.analo.android.MainActivity`.
5. Language: `adb shell cmd locale set-app-locales app.analo.dev --locales es` (or `en`).

## 2. Content

Use only a source you are authorized to use. Do not put real credentials or private URLs in screenshots, notes or issues.
In Settings add either an Xtream Codes API source or an M3U playlist. For a source-free smoke test use an M3U that points at public test streams.

## 3. Cases

Record Pass / Fail / Not run and a short note for each. Use the real remote.

| # | Area | Steps | Expected |
|---|------|-------|----------|
| 1 | First run | Open the app with no source | Settings reachable, clear empty state, no crash |
| 2 | Source | Add a source, save | Channels load; errors are readable, no secrets shown |
| 3 | Live | UP/DOWN change channel, LEFT/RIGHT change category | Zapping is immediate and predictable |
| 4 | Overlay | Change channel | Number, name, category and now/next (Xtream only) appear, then hide |
| 5 | Menu | BACK opens the quick menu | D-pad moves through every item; BACK closes it (see case 6) |
| 6 | Menu focus | Open the menu right after a cold start, and while a channel shows the playback error | Arrows move focus. **Known emulator issue:** once the menu stopped answering to arrows (no focused node). Report whether it happens on hardware |
| 7 | Favorites | Add a channel from the menu | Banner shows, "Favorites" category appears first, remove works |
| 8 | Guide | Menu > Program Guide | Lists now/next; handles a channel with no guide |
| 9 | Movies | Open, play, pause, seek with LEFT/RIGHT | Controls hidden until needed; seek steps of 10 s |
| 10 | Resume | Watch 1+ min, force-stop (`adb shell am force-stop app.analo.dev`), reopen | "Continue watching" card, resume within a few seconds of the last position |
| 11 | Audio/subtitles | Pick a track, restart playback | The saved preference is applied; a temporary change is not saved |
| 12 | Series | Open a series, play an episode, reopen | One Continue card per series |
| 13 | Profiles | Create a Child profile | It sees nothing until allowed |
| 14 | Parental | As Admin enter the PIN, allow one movie | Child sees only that movie; Child menu has no Parental or Settings |
| 15 | Live recheck | While Child plays an allowed item, hide it as Admin | Playback stops at the next refresh |
| 16 | PIN | Wrong PIN repeatedly | Lockout message; no digits leaked in logs |
| 17 | Standby | Put the box to standby and wake it | App restores without a crash |
| 18 | Boot | Reboot the box | Auto-start is **not** guaranteed on Android; record what actually happens |
| 19 | Font size | System font scale 1.3 and 2.0 | Dialogs and lists readable, nothing clipped |
| 20 | Performance | Zap 20 channels; open Movies with a large catalog | No visible stutter; note decoder issues per codec |

## 4. Report

For each failure give: case number, device model and Android version, app commit (`git rev-parse --short HEAD`),
steps, expected vs actual, and a screenshot (`adb exec-out screencap -p > shot.png`) with no private data.
Save logs with `adb logcat -d > log.txt` and read them before sharing; the app must not log tokens or passwords.
