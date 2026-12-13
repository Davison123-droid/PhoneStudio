# Phone Studio

An island at the top centre of the screen and a taskbar down the left edge.

- **Island:** shows the time and date by default. Choose what it shows (time, date, your own text, battery), its width, height and distance from the top. Tap it to expand, long-press it to open settings.
- **Taskbar (left side):** clock and date, the apps you pin, and a power button. Tap **-** to minimize it to a **+** button; tap **+** to restore it. It slides away when you open an app and slides back when you return to your home screen.
- **Power button:** opens your phone's own power menu. If your phone is rooted and you switch "Use root" on, Restart and Shut down act directly.

It uses an accessibility service only to see which app is in front. It does not read screen content.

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
