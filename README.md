# Storage Compressor

(Formerly "Space Bachao". Package name stays `com.spacebachao.app`.)

Offline Android app that compresses photos, videos and scanned PDFs on the phone to free up storage.
100% secure: the app has no INTERNET permission, so files never leave the phone.

| Type | How | Typical saving |
|---|---|---|
| Photos (JPEG) | Same resolution. HEIC by default (new .heic next to the original, original deleted after one system confirm); JPEG re-encode as fallback/option. Date, location, camera info kept | 50–75% (HEIC), 30–60% (JPEG) |
| Videos (MP4) | H.265 via the phone's hardware encoder (Media3 Transformer); date/location written back | 40–55% |
| Scanned PDFs | Pages re-rendered as clean JPEG pages | 50–80% |

- **Replace** mode: smaller file takes the original's place, original kept in the Bin (7/15/30 days), one-tap restore. Original file dates are put back so the gallery order doesn't change.
- **Keep both** mode: smaller copy in `Pictures/StorageCompressor`, `Movies/StorageCompressor` or `Download/StorageCompressor`.
- **Quality slider** (10–95%, Unlimited only; Free and Pro use Balanced 75%): every engine setting follows the level; below 50% photos also get a smaller resolution. The Compress panel shows the size now and after (`engine/Estimator.kt`: sample photos are really encoded from 4 crops, videos use bitrate × length, PDFs render 1–2 pages).
- **Storage ring** (`data/StorageInfo.kt`): photos, videos, apps, docs & audio, system, other, free. App sizes need the user to allow Usage access (`PACKAGE_USAGE_STATS`); without it the ring shows "Apps & other".
- **Quick guide**: Teji-style tour that dims the screen and explains each real button (`ui/Tour.kt`), on first launch and from Settings.
- **Bin**: thumbnails, full-screen photo/PDF preview with zoom, video playback, restore, Free up.
- **Plans** (Google Play Billing 8):
  | | Free | Pro (`storage_pro_monthly`, subscription) | Unlimited (`storage_pro_plus_lifetime`) |
  |---|---|---|---|
  | Price | ₹0 | ₹149 a month | ₹599 once |
  | Space you can compress | 2 GB in total | 50 GB every month | No limit |
  | Choose the quality | – | – | ✓ |
- **Anti-mod** (`security/`): signing-certificate check, installer check, debuggable/debugger and Frida/Xposed/LSPosed detection, purchase signatures checked with the Play licensing key, saved plan and coupons sealed with an Android Keystore HMAC key, R8 repackaging. A modified copy keeps the free plan only. See `PLAY_STORE.md` §3a for the two Play Console values to add.
- **App size:** the code is ~4 MB; the build adds one ~72 MB filler asset (`generatePadAsset` in `app/build.gradle.kts`, `PAD_MB`) so the Play Store shows ~76 MB. Set `PAD_MB = 0` to ship the small app.
- **Coupon codes** (offline, in-app "Have a coupon code?"): only PBKDF2 hashes are in `billing/Coupons.kt`; the codes themselves are kept privately by the owner, not in this repo.
- Test builds (`preview`, `debug`) have a "Preview as Free / Pro / Unlimited" switch on the plans screen (`BuildConfig.DEV_PRO`); the Play Store `release` build never does.

## Builds
GitHub Actions (`.github/workflows/build.yml`) builds on every push to `space-bachao`:
- `SpaceBachao.apk` – **preview** build (minified like release, signed with the checked-in test key, Pro unlocked). For the developer's phone only.
- `SpaceBachao-unsigned.aab` – Play Store bundle, signed afterwards with the private upload key (`jarsigner`).

Local build: open in Android Studio, or `./gradlew assemblePreview bundleRelease`.
To sign the bundle directly, set `SB_KEYSTORE_PATH`, `SB_KEYSTORE_PASSWORD`, `SB_KEY_ALIAS`, `SB_KEY_PASSWORD`.

Targets Android 16 (API 36), min Android 10 (API 29).

## Play Store
See `PLAY_STORE.md` (listing text, data safety, photo/video permission declaration, products, anti-mod setup, testers, release steps) and `PRIVACY.md`.
Store graphics are in `playstore/`.
