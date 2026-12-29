# KPM app – one codebase, every platform

`www/` is your website (index.html, unchanged except PWA tags). Your Google Apps Script backend keeps working as-is – nothing to redeploy.

## 1. Fastest: install as an app (PWA) – Android, iOS, Windows, Mac, Chrome, Ubuntu
Host the `www/` folder on any HTTPS host (Netlify Drop, GitHub Pages, Cloudflare Pages, Firebase Hosting).
- Android/Chrome/Edge/Windows/Mac/Ubuntu (Chrome): open the site → install icon in the address bar / menu → *Install*.
- iPhone/iPad: Safari → Share → *Add to Home Screen*.

## 2. Android app (APK / Play Store) – works on Windows, Mac or Linux
Needs Node 20+, Android Studio.
```
npm install
npm run assets            # makes launcher icons from resources/icon.png
npx cap add android
npm run cap:sync
npm run android:open      # Build > Generate Signed Bundle/APK
```
Voice calls use the microphone: add to `android/app/src/main/AndroidManifest.xml`
```
<uses-permission android:name="android.permission.RECORD_AUDIO"/>
<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS"/>
```

## 3. iPhone app (App Store) – requires a Mac with Xcode + Apple Developer account ($99/yr)
```
npm install
npm run assets
npx cap add ios
npm run cap:sync
npm run ios:open
```
In Xcode → `App/Info.plist` add `NSMicrophoneUsageDescription` = "Used for voice calls with KPM", set your Team, then Product → Archive.
Apple may reject apps that are only a website wrapper (guideline 4.2); your login, orders and calls help, but expect a review round.

## 4. Desktop installers
```
npm install
npm run dist:win     # .exe installer + portable  (run on Windows)
npm run dist:mac     # .dmg                        (run on a Mac)
npm run dist:linux   # .AppImage + .deb            (run on Ubuntu)
```
No Windows/Mac/Ubuntu machine handy? Push this folder to GitHub → Actions → *Build desktop apps* → download the artifacts.
Mac/Windows installers are unsigned, so users see a "unknown publisher" warning until you buy code-signing certificates.

## 5. Chrome Web Store
Chrome users can simply install the PWA (step 1). A Web Store listing is only needed if you want it there; it requires a $5 developer account and a small wrapper extension.

Notes
- Logo in the site is 160 px, so app icons are slightly soft. Put a 1024×1024 logo at `resources/icon.png`, `desktop/icon.png`, `www/icons/*` for crisp icons.
- Google fonts load online; the app needs internet anyway (orders/products come from your Google Sheet).

## Android update candidate (not published)
The Android-only signed-release update flow is staged in this source. See [Android update acceptance and manual release gates](docs/ANDROID-UPDATE.md) and [pinned Marketplace sync audit](docs/PORTAL-SYNC.md). This does not change the current live app or website.
