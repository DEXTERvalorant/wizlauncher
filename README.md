# WIZ Launcher for Android TV boxes

A simple home screen for the Airtel Xstream SmartBox (Android 10): a tile grid of your installed apps, a clock, five wallpapers, hide and reorder, and remote-key shortcuts.

## Get the APK

**Option A, GitHub (no tools needed):** make a new GitHub repo, upload the contents of this folder (keep the `.github` folder), open the **Actions** tab, run **Build launcher APK**, then download the `wiz-launcher-apk` artifact. Inside is `app-debug.apk`.

**Option B, Android Studio:** open this folder, let it sync, then Build > Build APK(s). The file is `app/build/outputs/apk/debug/app-debug.apk`.

## Install on the box (ADB)

1. On the box: Settings > Device Preferences > About, press **Build** 7 times. Then Settings > Developer options > turn on **USB debugging** (or network debugging).
2. On your PC (with Android platform-tools): `adb connect <box-ip>:5555` then `adb install -r app-debug.apk`.
3. Before changing anything, note the current home app: `adb shell cmd package resolve-activity -a android.intent.action.MAIN -c android.intent.category.HOME`
4. Press **Home** on the remote. If Android asks which home app to use, pick **WIZ Launcher** and choose Always. If it does not ask, try: `adb shell cmd package set-home-activity com.wiz.launcher/.MainActivity`

Airtel may lock the home button to its own launcher on this firmware. If so, WIZ Launcher still shows in the box's app list and works when opened from there.

To go back: `adb uninstall com.wiz.launcher`, or `adb shell cmd package set-home-activity <the original component from step 3>`.

## Using it

| Action | Result |
| --- | --- |
| Arrows + OK | Move and open an app |
| Hold OK | App options: move, hide, assign remote key, app info |
| Menu key | Hidden apps, wallpaper, reset order, clear keys, system settings |
| Red/Green/Yellow/Blue or 0-9 | Open the app assigned to that key |
| Home (while open) | Back to first tile |

If your remote has no Menu key, hold OK on any app and use its options, or assign keys from there.
