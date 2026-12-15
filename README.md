# FN Scan — document scanner for Android (no ads)

A clean, ad-free document scanner app.

## Features
- **Smart scanning**: automatic edge detection and capture, crop, and perspective (tilt) correction
- **Filters**: colour, grayscale, black & white and auto-enhance, plus shadow, stain and finger removal
- **Import from gallery**: turn existing photos into scans
- **Multi-page documents**: add pages later, reorder, rotate and delete pages
- **PDF export**: share a PDF (WhatsApp, Gmail…) or save it to `Downloads/FN Scan`
- **OCR**: extract text from any document and copy or share it (works offline)
- **Folders, search, sort, grid or list view**; long-press to select, share, move, merge or delete several documents
- **Tools**: ID card (front and back on one page), book mode (splits a two-page photo), QR/barcode scanner, photo to text, import PDF
- **Page editor**: filters (magic color, lighten, grayscale, black & white), crop, pen and highlighter, add text, add your signature
- **PDF options**: page size (fit, A4, Letter), quality, watermark and password protection; save pages as JPG to the gallery
- **Search, rename and delete** documents
- Light and dark mode, double-tap to zoom pages
- **No ads, no account, no internet permission.** Scans stay on the phone.

The scanning screen uses Google's ML Kit Document Scanner. It runs inside Google Play services, so the phone needs Play services (nearly every Android phone has it). Requires Android 8.0+.

---

## Get the APK without a computer: build it on GitHub (free)
1. Create a free account at github.com and make a **new repository** (it can be private).
2. Upload **all files from this folder**, including the hidden `.github` folder. Using GitHub Desktop or `git push` is easiest.
3. Open the **Actions** tab. The **Build APK** job starts on its own. You can also run it from there.
4. When it finishes (about 5–8 minutes), open the run and download **FayazScan-apk**.
5. Unzip it and install `app-release.apk` (smaller) or `app-debug.apk` on your phone. You may need to allow "Install unknown apps".

## Or build it in Android Studio
1. Install Android Studio (free).
2. Choose **File → Open** and select this folder. Wait for Gradle sync to finish.
3. Connect your phone with USB debugging on and press **Run ▶**,
   or use **Build → Build APK(s)**.

---

## Change the brand
| What | Where |
|---|---|
| App name | `app/src/main/res/values/strings.xml` → `app_name` |
| Tagline | same file → `tagline` |
| Brand colours | `app/src/main/java/com/fayaz/scan/ui/Common.kt` (`LightColors`, `DarkColors`) and `res/values/colors.xml` |
| App icon | `res/drawable/ic_launcher_foreground.xml` (or right-click `res` → New → Image Asset in Android Studio) |
| App ID (must be unique on Play Store) | `app/build.gradle.kts` → `applicationId` |

## Publishing on Google Play
- Create your own signing key (**Build → Generate Signed Bundle / APK** in Android Studio). Don't use the debug key that's set up for testing.
- Upload an **.aab** bundle to the Play Console. You'll also need a privacy policy. A short one works: no data is collected, and scans stay on the device.
- Use your own name, icon and screenshots. Don't use CamScanner's name or logo anywhere.
