# Storage Compressor – Play Store launch kit

Everything you need to copy-paste into Play Console.

---

## 1. Upload file
- **File:** `StorageCompressor-1.9.0-signed.aab` (signed with your upload key)
- When Play Console asks about app signing, choose **"Use Google-generated key" (Play App Signing)**. Your `spacebachao-upload.jks` stays as the *upload* key.
- **Package name:** `com.spacebachao.app` (can never change, users never see it)
- **Version:** 1.9.0 (versionCode 11). Every new upload needs a higher versionCode.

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

★ PLANS
FREE: compress up to 1 GB of files.
TRIAL (₹1, once): 5 GB more, with every quality mode.
PRO (₹249, pay once): 50 GB every month, High quality mode, 15-day Bin.
PRO+ (₹499, pay once): no limit, Max saving mode, 30-day Bin.
No subscription. Pay once, use it forever.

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

## 3. Lifetime Pro and Pro+ (one-time purchases)
Play Console → **Monetize with Play → Products → One-time products** → Create one-time product. Create **four**:

| Product ID (exact) | Name | Price | What it gives |
|---|---|---|---|
| `storage_trial_5gb` | Trial (5 GB) | ₹1 | 5 GB more on top of the free 1 GB, every quality mode, once per Google account |
| `storage_pro_lifetime` | Pro (lifetime) | ₹249 | 50 GB every month, High quality, 15-day Bin |
| `storage_pro_plus_lifetime` | Pro+ (lifetime) | ₹499 | No limit, Max saving, 30-day Bin |
| `storage_pro_plus_upgrade` | Upgrade to Pro+ | ₹250 | Pro+ for people who already bought Pro (the app only shows it to them) |

- **₹1 trial:** Google Play sets the lowest price allowed in each country (in India it has been ₹10). If Play Console doesn't accept ₹1, set the lowest price it allows; the app always shows the price from Play.
- Pay once, nothing renews: people use a compressor now and then, so they don't want a subscription.
- Activate all three. The app reads prices from Google Play automatically; the ₹ prices above are only shown when Play isn't available.
- Don't create any subscriptions or GB packs. If you created `storage_pro`, `storage_pro_plus`, `space_bachao_pro` or any `gb_…` product earlier, deactivate them.
- UPI payments that are still pending unlock the plan only after they complete. Purchases are acknowledged by the app (otherwise Google refunds them after 3 days).
- Refunded purchases are removed automatically the next time the app checks with Google Play.

> You need a **payments profile** (Merchant account) set up in Play Console to sell. Products can only be created after you upload the first AAB to any testing track.

---

## 3b. Free access for testers
Two ways, use both:

1. **Coupon codes (in the app):** Plans → "Have a coupon code?" (also in Settings). Each tester code gives **Pro+ for 90 days**; the owner code gives Pro+ with no end date. The codes are in `storage-compressor-coupons.txt` (kept by you, **not** in the GitHub repo). Give each tester their own code and never post codes publicly: a code works on any phone that types it. To add or block codes, generate a new list and ship an update.
2. **License testing (tests the real Google Play payment):** Play Console → **Settings → License testing** → add the testers' Gmail addresses. They pay with Google's test card and are never charged.

> Google Play promo codes also work for one-time products (Monetize → Promotions), but they are limited per quarter. The in-app coupons above are simpler for testers.

---

## 4. App content (Policy) answers

**Privacy policy:** the URL above.

**Ads:** No, the app does not contain ads.

**App access:** All functionality is available without login. (Reviewers can test Pro+ with a coupon code: give Google one tester code in the "App access" instructions, or use a license tester account.)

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
4. Install from the internal test link on your phone. Test compressing, buying Pro and the upgrade to Pro+ (add yourself under *License testing* so purchases are free).
5. New personal developer accounts must run a **Closed test with at least 12 testers for 14 days** before production. Use friends/family, give each one a coupon code, and ask them to open the app a few times.
6. Then **Production → Create release** → same AAB (or a newer one) → submit for review.

---

## 6. Every future update
1. Increase `versionCode` (and `versionName`) in `app/build.gradle.kts`.
2. Build the release bundle and sign it with **the same** `spacebachao-upload.jks`.
3. Upload to Play Console.
