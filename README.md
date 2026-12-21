# Notch Island for Windows

An Apple-style Dynamic Island / MacBook notch **and a glossy macOS-style dock** for Windows 10 and 11.

## Download

**https://github.com/XyronVoid/DSA/releases/tag/notch-latest** → download `NotchIsland.exe` and double-click it.

If Windows shows "Windows protected your PC", click **More info → Run anyway** (the app isn't code-signed).

## The island (top of the screen)

- **Right-click** the island for settings and **Exit Notch Island**.
- **Click** the island to open it (turn on *Open on hover* in Controls or the tray if you prefer hover).
- **Gets out of the way:** when a browser or any app is open under it, the island shrinks to a thin line and
  clicks go straight through to your app. Touch the very top edge of the screen above it to bring it back.
- **Tabs** (like NotchPixel): Music · Widgets · Shelf · Clipboard · Reminders · Controls
  - **Music** – cover with app badge, title, artist, wavy progress line (click to seek), volume slider, previous / play-pause / next
  - **Widgets** – clock, to-do list, battery, quick timers
  - **Shelf** – drag files onto the island to park them; drag them out into any app later
  - **Clipboard** – your last 25 copies (text, files, pictures); click one to copy it again
  - **Reminders** – "Remind me to…" in 10 min / 30 min / 1 hour / tomorrow 9 AM; pops up with **Snooze** and **Done**
  - **Controls** – volume, laptop brightness, mic mute, sound mute, dock, taskbar, hover
- **Themes** (palette button): Pure Black, Liquid Glass (blurs what's behind it, live), Graphite, Rosé, Lavender, Sakura
- **Live activities**: music bars in the cover's colour, timer countdown, volume, charging, mic muted
- **Ctrl + Alt + M** mutes / unmutes your microphone in every app
- Scroll on the closed island to change the volume. Hides itself in full-screen videos and games.

## The dock (bottom of the screen)

- Frosted glossy glass, icons magnify under the mouse, running apps get a dot, apps bounce when they open
- Starts with your Windows taskbar pins; open apps appear automatically
- Right-click an icon: switch windows, New window, Keep in Dock / Remove from Dock, Close
- Start button (left), now playing, clock (click for calendar), Recycle Bin (right)
- Slides away when a maximised app is in front; push the mouse to the bottom edge to bring it back
- The **Windows taskbar is hidden** while the dock is on (turn it back with *Hide Windows taskbar* in the right-click menu or Controls tab).
  Quick settings button (Wi-Fi, sound, battery) sits next to the clock. Old note:
  so only the dock shows. It's put back when you exit Notch Island.

## Tray menu (icon next to the clock)

Theme · Island / Notch style · Open on hover · Hide over open apps · Show Dock · Hide Windows taskbar ·
Start with Windows · Hide island · Exit

Settings and an error log are in `%AppData%\NotchIsland`.

## Build

Every push to the `windows-notch` branch builds `NotchIsland.exe` with GitHub Actions (.NET 8, WPF)
and updates the `notch-latest` release.
