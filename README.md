# Phone Studio

An island anchored to the front-camera cutout and a taskbar down the left edge.

- **Island:** shows the time and date by default. It stays anchored to the camera cutout when the device reports one, or centered at the top otherwise. Choose what it shows (time, date, your own text, battery) and its width and height. Tap it to expand, long-press it to open settings.
- **Taskbar (left side):** clock and date, unlimited pinned apps in a scrollable list, a notifications button, and a power button. It stays visible over other apps. Tap **-** to minimize it to a **+** button; tap **+** to restore it. Allow Phone Studio in Android's notification access settings to view and open notifications from the taskbar.
- **Quick settings:** tap the gear at the top-right to open Wi-Fi, Bluetooth, NFC, Internet, and Android Settings.
- **Display controls:** independently turn the island and taskbar on or off in the app settings. You can also set a custom time for the island; this does not change the phone's clock.
- **Power button:** opens your phone's own power menu. If your phone is rooted and you switch "Use root" on, Restart and Shut down act directly.

It uses an accessibility service to keep the floating controls visible over apps. It does not read app or screen content.

## Build without a PC (GitHub builds it for you)

1. Create a free GitHub account and an empty repository.
2. In Termux: `pkg install unzip git`, then `unzip PhoneStudio.zip` and `cd PhoneStudio`.
3. Create a personal access token on GitHub (Settings > Developer settings > Tokens, "repo" access).
4. Push the project (use the token as the password):
   ```
   git init
   git add .
   git commit -m "Phone Studio"
   git branch -M main
   git remote add origin https://github.com/YOUR_NAME/YOUR_REPO.git
   git push -u origin main
   ```
5. Open the repository > Actions > "Build APK". When it finishes, download the `PhoneStudio-debug-apk` artifact, unzip it, and install `app-debug.apk`.

## Or build in Android Studio

Open this folder, let it sync, and run the `app` configuration.

## First run

1. Install the APK and open Phone Studio.
2. Tap "Open accessibility settings" and turn on Phone Studio. If the switch is greyed out, open the app's info screen, tap the three dots and choose "Allow restricted settings".
3. Choose your taskbar apps and island settings. Changes apply immediately.
4. If the bar disappears after a while, set the app's battery usage to Unrestricted.
