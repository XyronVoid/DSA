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
- **Tabs**: Music · Web · Reminders · Shelf · Clipboard · Widgets · Controls · Apps · Phone · Sound
  - **Web** – your sites one click away; add any page, right-click one to remove it
  - **Apps** – Screenshot, Snip and Record buttons, and six slots for your own apps
  - **Phone** – Phone Link, send a file by Bluetooth, hotspot, nearby sharing
  - **Sound** – switch between speakers and headphones
  - **Music** – cover with app badge, title, artist, wavy progress line (click to seek), volume slider, previous / play-pause / next
  - **Widgets** – clock, to-do list, battery, quick timers
  - **Shelf** – drag files onto the island to park them; drag them out into any app later
  - **Clipboard** – your last 25 copies (text, files, pictures); click one to copy it again
  - **Reminders** – "Remind me to…" in 10 min / 30 min / 1 hour / tomorrow 9 AM; pops up with **Snooze** and **Done**
  - **Controls** – volume, laptop brightness, mic mute, sound mute, dock, taskbar, hover
- **Clear glass** is the default look: see-through with a thin bright outline. The palette button switches surfaces.
- **Ctrl + Alt + I** hides the island and brings it back (so does opening NotchIsland.exe again)
- **Live activities**: music bars in the cover's colour, timer countdown, volume, charging, mic muted
- **Ctrl + Alt + M** mutes / unmutes your microphone in every app
- Scroll on the closed island to change the volume. Hides itself in full-screen videos and games.

## The taskbar (bottom of the screen)

- A floating glass bar in place of Windows' taskbar (or a notch on the bottom edge: Settings > Taskbar > Shape)
- `^` opens Windows' hidden icons, and ENG / IN shows and switches the keyboard language
- Start, your pinned and open apps (a white line under the one you're using), the song playing,
  Wi-Fi / sound / battery (opens quick settings), the clock (opens calendar) and notifications
- Auto-hide (on by default): apps get the full screen, and the taskbar slides up when you push the pointer to the bottom edge.
  Turn auto-hide off and it reserves its space like a real taskbar instead. It stays away during full-screen games and videos
- Right-click an app: switch windows, New window, Pin / Unpin, Close. Right-click the bar for settings and Exit
- Turn it off (Controls tab, tray or right-click) and Windows' taskbar comes straight back

## Settings

- A frosted-glass settings window (gear in the open island, tray menu, or right-click the taskbar):
  General, Appearance, Island, Taskbar, Wallpaper, Widgets, About
- Appearance: surfaces **Clear glass**, Black, Pure black, Graphite, **Glass**, **Acrylic**, Rosé, Lavender, Peach, Sakura, **Candy glass**
  (with a live preview), Pixels or Bars visualizer, and a Corners slider. The island and the taskbar both follow the surface

## Day clock (desktop)

- A big "THURSDAY" with the date and time on your wallpaper. Drag it anywhere, scroll on it to resize, right-click for options
- Settings > Widgets: style (Futuristic, Clean, Bold, Elegant, Mono, Handwritten), size, colour wheel, letter spacing, opacity,
  alignment, date / time on or off, 24-hour time, capital letters, shadow, reset position

## Live wallpaper

- Settings > Wallpaper (or right-click the taskbar): turn it on, pick Aurora or Silk, or add your own with **+** or by dropping files
- Plays videos (MP4 H.264 is safest; MOV, WMV, MKV, WEBM if Windows can), GIFs and pictures behind the desktop icons
- Fill / Fit / Stretch, sound on or off, pauses behind maximised apps and (optional) on battery

## Screenshots

Blurred glass is left out of screenshots and recordings by Windows. To show the island in them, turn on
Settings > Appearance > Show in screenshots and recordings; the glass is then clear, without blur.

## Tray menu (icon next to the clock)

Theme · Island / Notch style · Open on hover · Hide over open apps · Show Dock · Hide Windows taskbar ·
Start with Windows · Hide island · Exit

Settings and an error log are in `%AppData%\NotchIsland`.

## Build

Every push to the `windows-notch` branch builds `NotchIsland.exe` with GitHub Actions (.NET 8, WPF)
and updates the `notch-latest` release. Pushes to `windows-notch-test` only build and test it, on both the new and the older Windows desktop.
