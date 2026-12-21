# Notch Island for Windows

An Apple-style Dynamic Island / MacBook notch for Windows 10 and 11.
A black island sits at the top centre of the screen and springs open, just like on an iPhone.

## Download

**https://github.com/XyronVoid/DSA/releases/tag/notch-latest** → download `NotchIsland.exe` and double-click it.

If Windows shows "Windows protected your PC", click **More info → Run anyway** (the app isn't code-signed).

## What it does

| State | What you see |
| --- | --- |
| Idle | A small black pill at the top of the screen |
| Music playing | Album cover on the left, bars on the right that take the cover's colour (Spotify, YouTube, Apple Music, VLC…) |
| Hover / click | Springs open into a music player: cover, title, artist, seek bar, previous / play-pause / next |
| Nothing playing + hover | Clock, date, battery, and quick timers (1, 5, 10, 25 min) |
| Scroll on the island | Changes the volume, with an iPhone-style volume bar |
| Charger plugged in | "Charging" with the battery % in green |
| Timer running | Orange countdown in the island; "Timer Done" with a sound when it ends |
| Full-screen video or game | The island hides itself |

## Tray menu (icon next to the clock)

- **Island style (iPhone)** – floating pill
- **Notch style (MacBook)** – attached to the top edge with curved corners
- **Start with Windows**
- **Hide / Show island** (or left-click the tray icon)
- **Exit**

Settings and an error log are kept in `%AppData%\NotchIsland`.

## Build

Every push to the `windows-notch` branch builds a single `NotchIsland.exe` with GitHub Actions
(.NET 8, WPF) and updates the `notch-latest` release.
