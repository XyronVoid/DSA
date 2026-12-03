# Storage Compressor – Play Store launch kit

Everything you need to copy-paste into Play Console.

---

## 1. Upload file
- **File:** `StorageCompressor-1.8.0-signed.aab` (signed with your upload key)
- When Play Console asks about app signing, choose **"Use Google-generated key" (Play App Signing)**. Your `spacebachao-upload.jks` stays as the *upload* key.
- **Package name:** `com.spacebachao.app` (can never change, users never see it)
- **Version:** 1.8.0 (versionCode 10). Every new upload needs a higher versionCode.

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
FREE: compress up to 5 GB of files.
PAY ONLY FOR WHAT YOU USE
Your first 5 GB are free. Need more? Pick exactly how much with a slider, ₹7 per GB. No subscription, and bought space never expires.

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

## 3. Pay per GB (₹7 per GB, one-time products)
Everyone gets **5 GB free**. After that people buy exactly the space they need with a slider, ₹7 per GB. No subscription, no plans: every quality mode and Bin option is free for everyone.

Play Console → **Monetize with Play → Products → One-time products** → Create one-time product. Create these **12** (they are "consumable", so the same size can be bought again):

| Product ID (exact) | Name | Price |
|---|---|---|
| `gb_5` | 5 GB of space | ₹35 |
| `gb_10` | 10 GB of space | ₹70 |
| `gb_15` | 15 GB of space | ₹105 |
| `gb_20` | 20 GB of space | ₹140 |
| `gb_25` | 25 GB of space | ₹175 |
| `gb_30` | 30 GB of space | ₹210 |
| `gb_40` | 40 GB of space | ₹280 |
| `gb_50` | 50 GB of space | ₹350 |
| `gb_75` | 75 GB of space | ₹525 |
| `gb_100` | 100 GB of space | ₹700 |
| `gb_150` | 150 GB of space | ₹1,050 |
| `gb_200` | 200 GB of space | ₹1,400 |

- Slider steps are fixed because every step must be its own Play product, and Google Play's lowest price in India is ₹10 (so 1 GB for ₹7 can't be sold alone). That's why the slider starts at 5 GB.
- Leave **multi-quantity** off (the app handles it anyway if you turn it on).
- The app reads prices from Google Play, so if you change a price in Play Console the app shows the new one. ₹7 × GB is only shown when Play isn't available.
- Delete or deactivate any old products: `storage_pro_lifetime`, `storage_pro_plus_lifetime`, `storage_pro_plus_upgrade`, `storage_pro`, `storage_pro_plus`, `space_bachao_pro`.
- Pending UPI payments add the space only after they complete. A bought pack is added once and then "consumed" (that also confirms it to Google).
- Bought space is stored on the phone. It survives a reinstall only if the user's Android backup is on (the app backs up just this balance, nothing else). Refunds can't take back space that was already added; if someone asks for a refund, Google decides.

> You need a **payments profile** (Merchant account) set up in Play Console to sell. Products can only be created after you upload the first AAB to any testing track.

---

## 3b. Free access for testers
Two ways, use both:

1. **Coupon codes (in the app):** Plans → "Have a coupon code?" (also in Settings). Each tester code removes the size limit for **90 days**; the owner code removes it with no end date. The codes are in `storage-compressor-coupons.txt` (kept by you, **not** in the GitHub repo). Give each tester their own code and never post codes publicly: a code works on any phone that types it. To add or block codes, generate a new list and ship an update.
2. **License testing (tests the real Google Play payment):** Play Console → **Settings → License testing** → add the testers' Gmail addresses. They pay with Google's test card and are never charged.

> Google Play promo codes also work for one-time products (Monetize → Promotions), but they are limited per quarter. The in-app coupons above are simpler for testers.

---

## 4. App content (Policy) answers

**Privacy policy:** the URL above.

**Ads:** No, the app does not contain ads.

**App access:** All functionality is available without login. (Reviewers can test with a coupon code: give Google one tester code in the "App access" instructions, or use a license tester account.)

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
4. Install from the internal test link on your phone. Test compressing and buying a GB pack (add yourself under *License testing* so purchases are free).
5. New personal developer accounts must run a **Closed test with at least 12 testers for 14 days** before production. Use friends/family, give each one a coupon code, and ask them to open the app a few times.
6. Then **Production → Create release** → same AAB (or a newer one) → submit for review.

---

## 6. Every future update
1. Increase `versionCode` (and `versionName`) in `app/build.gradle.kts`.
2. Build the release bundle and sign it with **the same** `spacebachao-upload.jks`.
3. Upload to Play Console.
