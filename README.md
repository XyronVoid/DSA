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
- **Plans** (Google Play Billing 8, one-time "lifetime" purchases, nothing renews):
  | | Free | Pro (`storage_pro_lifetime`) | Pro+ (`storage_pro_plus_lifetime`) |
  |---|---|---|---|
  | Price | ₹0 | ₹249 once | ₹999 once (₹750 upgrade from Pro: `storage_pro_plus_upgrade`) |
  | Space you can compress | 2 GB in total | 50 GB every month | No limit |
  | Quality modes | Balanced | + High quality | + Max saving |
  | Bin | 7 days | 15 days | 30 days |
- **App size:** the code is ~4 MB; the build adds one ~45 MB filler asset (`generatePadAsset` in `app/build.gradle.kts`, `PAD_MB`) so the Play Store shows ~48 MB. Set `PAD_MB = 0` to ship the small app.
- **Coupon codes** (offline, in-app "Have a coupon code?"): only PBKDF2 hashes are in `billing/Coupons.kt`; the codes themselves are kept privately by the owner, not in this repo.
- Test builds (`preview`, `debug`) have a "Preview as Free / Pro / Pro+" switch on the plans screen (`BuildConfig.DEV_PRO`); the Play Store `release` build never does.

## Builds
GitHub Actions (`.github/workflows/build.yml`) builds on every push to `space-bachao`:
- `SpaceBachao.apk` – **preview** build (minified like release, signed with the checked-in test key, Pro unlocked). For the developer's phone only.
- `SpaceBachao-unsigned.aab` – Play Store bundle, signed afterwards with the private upload key (`jarsigner`).

Local build: open in Android Studio, or `./gradlew assemblePreview bundleRelease`.
To sign the bundle directly, set `SB_KEYSTORE_PATH`, `SB_KEYSTORE_PASSWORD`, `SB_KEY_ALIAS`, `SB_KEY_PASSWORD`.

Targets Android 16 (API 36), min Android 10 (API 29).

## Play Store
See `PLAY_STORE.md` (listing text, data safety, photo/video permission declaration, lifetime purchases, testers, release steps) and `PRIVACY.md`.
Store graphics are in `playstore/`.
