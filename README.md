# Gallery

A clean, Realme-style gallery for Android 11+ with a PIN-locked Private safe.

- **Photos** tab: every photo and video, newest first, grouped by day (Today / Yesterday / date), pinch to change the grid size, fast-scroll handle with date bubble
- **Albums** tab: Camera, Screenshots, WhatsApp, every folder, plus Favourites, Videos, Private safe and Recently deleted
- **Viewer**: swipe between photos, pinch / double-tap zoom, video player, share, favourite, edit, set as wallpaper, details
- **Private safe**: hide photos/videos behind a 4-digit PIN (+ fingerprint). Hidden items move into the app's private storage, so no other app or file manager can see them. Screenshots are blocked inside the safe and it locks when you leave the app
- **Recently deleted**: deleted items stay 30 days and can be restored
- Opens photos from Files / WhatsApp ("Open with Gallery")
- No internet permission at all

Hidden items live only inside the app: uninstalling it or clearing its storage deletes them, so unhide first.

## Build

Every push to the `gallery-app` branch builds the APK on GitHub Actions and saves it to the `gallery-apk` branch as `Gallery.apk`. All builds are signed with the same key (`app/debug.keystore`), so a new APK installs over the old one and hidden photos stay.
