# Storage Compressor – Play Store launch kit

Everything you need to copy-paste into Play Console.

---

## 1. Upload file
- **File:** `StorageCompressor-2.0.0-signed.aab` (signed with your upload key)
- When Play Console asks about app signing, choose **"Use Google-generated key" (Play App Signing)**. Your `spacebachao-upload.jks` stays as the *upload* key.
- **Package name:** `com.spacebachao.app` (can never change, users never see it)
- **Version:** 2.5.0 (versionCode 20). Every new upload needs a higher versionCode.

---

## 2. Store listing

**App name (max 30):**
Storage Compressor: Free Space

**Short description (max 80):**
Free up phone space. Shrink photos & videos on your phone, quality looks the same.

**Full description:**
Phone full again? Storage Compressor shrinks your photos, videos and scanned PDFs right on your phone, so you get gigabytes back without deleting a single memory.

★ 100% SECURE & PRIVATE
Storage Compressor has no internet permission at all, so your photos and videos never leave your phone. No uploads, no cloud, no ads, no tracking.

★ SAME QUALITY, LESS SPACE
• Photos: saved as HEIC at the same resolution, usually around half the size
• Videos: modern H.265 compression with your phone's hardware encoder
• Scanned PDFs: rebuilt as clean, much smaller pages

★ YOUR GALLERY STAYS IN ORDER
Dates, locations and camera details are kept, so your photos stay in the same place in your gallery.

★ SAFE BY DESIGN
• Originals are kept in the Bin, restore any file with one tap
• Files that wouldn't save much are left untouched
• Motion photos and portrait photos are skipped so their effects never break
• Nothing is compressed twice

★ BIGGEST FILES FIRST
See exactly which photos and videos eat your space, select them and tap Compress. Track how many are done and how many are left.

★ SEE WHAT FILLS YOUR PHONE
See used and free space at a glance, then swipe for a circle of photos, videos, system and other space. Tap any part to see what it holds and what can be freed.

★ CHOOSE THE QUALITY, SEE THE SIZE FIRST
Move the quality slider (or give one photo or video its own level) and the app shows the size now and after, in MB or KB, before anything changes.

★ BIN WITH PREVIEW
Originals wait in the Bin: preview photos, play videos, restore in one tap, or Free up the space.

★ PLANS
Every feature is in both plans; they differ only in space.
FREE: compress up to 10 GB of files.
PRO (₹249 a year): no limit. Cancel any time in Google Play.

★ SMART PICKS & DUPLICATES
One tap selects big videos, screenshots, WhatsApp media or old photos. The duplicate finder spots exact copies of photos and videos so you can remove them.

**Category:** Tools
**Tags:** Storage, File management, Photo compressor
**Contact email:** your email
**Privacy policy URL:**
https://github.com/XyronVoid/DSA/blob/space-bachao/PRIVACY.md

**Graphics:**
- App icon 512×512: `play-icon-512.png`
- Feature graphic 1024×500: `play-feature-1024x500.png`
- Phone screenshots: at least 2 (take them from your phone: Home, Plans, Compressing, Result)

---

## 3. Pro (one yearly subscription)
There is one paid plan. Plans differ only in space: Free compresses up to 10 GB in total; Pro has no limit.

Play Console → **Monetize with Play → Products → Subscriptions** → Create subscription:
- Product ID (exact): `storage_pro_yearly`, name "Pro"
- Add a **base plan**: Auto-renewing, billing period **1 year**, price **₹249**. Activate it. (If you already made it at ₹149, edit the base plan's price to ₹249.)
- When someone cancels, Pro stays until the end of the paid year, then the app goes back to Free by itself.

- The app reads prices from Google Play automatically; the ₹ prices above are only shown when Play isn't available.
- Don't create other products. If you created `storage_pro_monthly`, `storage_pro_lifetime`, `storage_pro_plus_lifetime`, `storage_pro_plus_upgrade` or any other product earlier, deactivate them (anyone who already owns one of them still gets Pro).
- UPI payments that are still pending unlock the plan only after they complete. Purchases are acknowledged by the app (otherwise Google refunds them after 3 days).
- Refunded purchases are removed automatically the next time the app checks with Google Play.

> You need a **payments profile** (Merchant account) set up in Play Console to sell. Products can only be created after you upload the first AAB to any testing track.

### 3a. Anti-mod protection (do this once the app is in Play Console)
The app already switches off paid plans and coupons in a modified copy (re-signed APK, debuggable flag, Frida/Xposed/LSPosed hooks), seals the saved plan with a key in the phone's secure chip, and is obfuscated by R8. Two values from Play Console make it much stronger. Both are public (safe in the repo); put them in `gradle.properties` and build again:
1. `playLicenseKey=` → **Monetize with Play → Monetization setup → Licensing**: copy the "Base64-encoded RSA public key". Fake purchases from patching tools are then rejected.
2. `playCertSha256=` → **Test and release → App integrity → App signing**: copy the **App signing key certificate** SHA-256 fingerprint. Any re-signed copy then loses paid plans, even if it pretends to be installed from Play.
3. If Play Console offers **App integrity → Automatic protection**, turn it on as well (Google adds its own anti-tamper checks to the copy it serves).

---

## 3b. Free access for testers
Two ways, use both:

1. **Coupon code (in the app):** Plans → "Have a coupon code?" (also in Settings). Only **one** code works: it gives Pro until **4 January 2027**, then stops working and its Pro ends on every phone. (After updating to 2.1.0 the code has to be entered once more, because saved coupons are now sealed.) The code is in `storage-compressor-coupons.txt` (kept by you, **not** in the GitHub repo). Older codes were removed, so they no longer work. For a new code or a new end date, generate one and ship an update.
2. **License testing (tests the real Google Play payment):** Play Console → **Settings → License testing** → add the testers' Gmail addresses. They pay with Google's test card and are never charged.

> Google Play promo codes also work (Monetize → Promotions), but they are limited per quarter. The in-app coupon above is simpler for testers.

---

## 4. App content (Policy) answers

**Privacy policy:** the URL above.

**Ads:** No, the app does not contain ads.

**App access:** All functionality is available without login. (Reviewers can test Pro with the coupon code: give Google the tester code in the "App access" instructions, or use a license tester account.)

**Content rating questionnaire:** Category "Utility, Productivity, Communication, or Other". Answer **No** to everything (no violence, no user content, no gambling...). Result should be "Everyone / 3+".

**Target audience:** 18+ (or 13+). Not designed for children.

**Data safety:**
- Does your app collect or share any of the required user data types? → **No**
- Reason: all processing is on-device and the app has no internet permission. (Purchases are processed by Google Play, which Google covers.)

**Photo and Video Permissions declaration** (READ_MEDIA_IMAGES / READ_MEDIA_VIDEO):
- Core use case: **Device storage management / compression of the user's photos and videos**
- Text to paste:

> Storage Compressor is a storage-saving app. Its core and only function is to scan the user's photo and video library, show the largest files, and compress them in place to free storage space, keeping the original in an in-app Bin for restore. This requires persistent, broad access to all photos and videos on the device: the app needs to list and sort the whole library by size, read each file to re-encode it, and write the smaller version back to the same file (with the user's confirmation through MediaStore.createWriteRequest). The Android Photo Picker is not sufficient because it gives temporary, read-only copies of user-selected items: the app could neither find the largest files across the library nor replace the original files to actually free up space. All processing happens on-device; the app has no INTERNET permission and no data leaves the device.

- Attach a short screen recording (30–60 s): open app → Photos list sorted by size → select → Compress → Result → gallery shows same photo.

**Location permission (ACCESS_MEDIA_LOCATION):** used only to preserve the existing location metadata inside photos/videos during compression. No location is collected.

---

## 5. Release steps (in order)
1. Play Console → Create app → name, language English, App, Free → accept.
2. Fill **App content** (section 4) and **Store listing** (section 2).
3. **Testing → Internal testing** → Create release → upload the signed AAB → add your own email as tester → roll out.
4. Install from the internal test link on your phone. Test compressing and buying Pro (add yourself under *License testing* so purchases are free; test subscriptions renew every few minutes).
5. New personal developer accounts must run a **Closed test with at least 12 testers for 14 days** before production. Use friends/family, give each one a coupon code, and ask them to open the app a few times.
6. Then **Production → Create release** → same AAB (or a newer one) → submit for review.

---

## 6. Every future update
1. Increase `versionCode` (and `versionName`) in `app/build.gradle.kts`.
2. Build the release bundle and sign it with **the same** `spacebachao-upload.jks`.
3. Upload to Play Console.
