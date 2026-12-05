# AutoSkillex Android (Kotlin, minSdk 24)

Floating-app Android port of the Windows AutoHotkey **AutoSkillex** skill-rotation tool. Launching the app opens a draggable, collapsible floating control panel over any screen, spawns draggable floating circular targets (`1–9, 0`), and injects `80 ms` touch gestures using `AccessibilityService.dispatchGesture()`.

## How to Build & Install on Your Phone (No Android Studio Needed)

1. Create a **new** repository on **GitHub** (public or private).
2. Extract **`AutoSkillex-Android.zip`**, open the extracted folder, and make sure hidden files are visible so the **`.github`** folder is included (Windows: View → Show → Hidden items; Mac: `Cmd + Shift + .`).
3. Upload **all files and folders** inside that folder into the GitHub repository root (`.github/`, `app/`, `build.gradle.kts`, `gradle.properties`, `settings.gradle.kts`).
4. On GitHub, open the **Actions** tab and wait ~1–2 minutes for **Build AutoSkillex Android APK** to finish with a green check mark.
5. Click the finished workflow run, scroll down to **Artifacts**, download **`AutoSkillex-APK`**, extract **`AutoSkillex.apk`**, and tap it on your Android phone to install.

## Permission Setup Steps

1. **Install & Launch**: Install **`AutoSkillex.apk`** on Android 7.0+ (`minSdk 24`) and open it.
2. **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)**:
   - On first launch, `OnboardingActivity` opens automatically.
   - Tap **Grant** under *1. Display Over Other Apps*, enable **Allow display over other apps** for **AutoSkillex**, and navigate back.
   - *(Android 13/14+ sideloaded APKs: if Android restricts Accessibility settings, open App Info → `⋮` menu → **Allow restricted settings** first.)*
3. **Accessibility Gesture Service (`BIND_ACCESSIBILITY_SERVICE`)**:
   - Tap **Grant** under *2. Accessibility Gesture Service*.
   - Open **Installed apps / Downloaded apps** → **AutoSkillex Skill Rotation** → toggle **Use AutoSkillex Skill Rotation** ON and confirm.
4. **Foreground Notification (`POST_NOTIFICATIONS`, Android 13+)**:
   - Tap **Grant** under *3. Foreground Notification* so the persistent Start/Stop/Close notification appears in the shade.
5. **Launch Floating App & Configure**:
   - Tap **Launch Floating App** — the floating AutoSkillex panel appears over your screen (`MainActivity` closes immediately so nothing blocks your game).
   - Drag the panel by its header bar, tap `^` to collapse it into the transparent floating spellbook icon (`ic_app_book.png`), tap `⚙` for **Settings** (resize floating target circles `28–72 dp`), or tap `✕` to close.
   - Tap **Add Target** to spawn floating circles (`1–9, 0`). All newly added targets start deactivated; tap a target circle (or its chip) to enable/disable it, drag it into place, or long-press to delete it.
   - Use the **AutoHeal** row below the `1–0` chips: tap the left slot chip (`7 ✎`) to designate the AutoHeal slot and tap **AutoHeal** to turn it ON/OFF in rotation.
   - Tap **Start** on the floating panel or notification. Targets become touch-transparent (`FLAG_NOT_TOUCHABLE`) and semi-transparent while running, and glow yellow during each `80 ms` press.

## Timing & Rotation Behavior

- **Constants**: `HOLD_MS = 80L`, `AUTO_HEAL_MIN_HOLD_MS = 4000L`, `MIN_DELAY_MS = 50`, `MAX_DELAY_MS = 5000`, `STEP_DELAY_MS = 10`, `DEFAULT_DELAY_MS = 120`, `DEFAULT_CAST_DELAY_MS = 2900`, `DEFAULT_TARGET_SIZE_DP = 48`.
- **Interval**: Each tick dispatches a single-point `GestureDescription` stroke of `80 ms`, awaits `GestureResultCallback` (`onCompleted` / `onCancelled`), and only *then* schedules `Delay ms` using `SystemClock.uptimeMillis()`. Real cadence is `Delay + 80 ms`.
- **AutoHeal Behavior**: The designated AutoHeal slot is locked out of manual toggling in the `1–0` Skill Rotation grid and is controlled strictly by the **AutoHeal** toggle. When enabled, it runs in canonical `1..9,0` slot order and enforces at least `4000 ms + 80 ms` before the next slot fires (waking immediately if AutoHeal is toggled OFF or Cast Speed changes).
- **Live Speed & Target Size Updates**: Adjusting **Cast Speed** or toggling **Default Cast** (`2900 ms`) re-arms the active `uptimeMillis` timer immediately; adjusting **Target Size** in Settings resizes all placed targets live around their center points.

## Assumptions Made

1. **No Default Active Slots**: All 10 slots (`1–9, 0`) start deactivated (`enabled = false`) when added so the user explicitly activates only the targets they intend to tap.
2. **Floating-First Launch**: `MainActivity` uses a translucent launcher theme (`Theme.AutoSkillex.Launcher`) to check permissions, start `RotationForegroundService`, display the floating panel (`ControlBubbleOverlay`), and immediately finish so no full-screen activity interrupts the underlying game.
3. **AutoHeal on Touchscreen**: On Windows AHK, AutoHeal tapped the designated number key and held `RButton` for `4000 ms`. On Android touchscreen, AutoHeal taps the designated target circle (`HOLD_MS = 80 ms`) and preserves the `AUTO_HEAL_MIN_HOLD_MS = 4000 ms` minimum cooldown before advancing to the next slot; toggling AutoHeal OFF takes effect on the next tick and wakes any pending 4s AutoHeal wait immediately.
4. **System Overlays & API 24–25**: On Android 8.0+ (API 26+), floating windows use `WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY`. For `minSdk 24–25` compatibility, `TargetOverlayManager` and `ControlBubbleOverlay` fall back to `TYPE_PHONE`.
5. **Coordinate Alignment Across Cutouts/Rotation**: Target tap points are resolved via `view.getLocationOnScreen()` + half-view dimensions at dispatch time and clamped to live display bounds on `onConfigurationChanged()` and target resizing.
6. **Android 14 Foreground Service Type**: `RotationForegroundService` declares `foregroundServiceType="specialUse"` with `PROPERTY_SPECIAL_USE_FGS_SUBTYPE` in `AndroidManifest.xml` to comply with API 34+ foreground service enforcement.
