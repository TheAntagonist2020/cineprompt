# Cineprompt TV — NVIDIA Shield Pro + LG OLED Setup Guide

`android-tv/` is a native **Android TV** app (`com.lunarafilm.cineprompt.tv`) built with Kotlin + Jetpack Compose for TV specifically for your **LG OLED + NVIDIA Shield Pro** setup.

## What it does on your Shield Pro

- **Zero-scroll "Tonight's Pick" on launch** — pure `#000000` OLED black UI, warm amber D-pad focus rings, and your primary Shield remote `OK` click lands straight on **Play in Stremio** (or **Play on Plex** when matched in your library).
- **Direct native Android TV intents**:
  - **Stremio** (`com.stremio.one`): opens `stremio:///detail/movie/{imdbId}` directly to the film page.
  - **Plex** (`com.plexapp.android`): links via standard 4-character `plex.tv/link` code, discovers your Plex Media Server **on your home LAN first** (sub-50ms lookups!), displays `✓ ON YOUR PLEX SERVER` badges, and opens the film straight in your native Plex TV app (`plex://libraries/{serverId}/unmatched/%2Flibrary%2Fmetadata%2F{ratingKey}` with legacy preplay fallback configurable in Setup).
- **Four persistent prompting systems** so film-watching never slips to the wayside:
  1. **Shield Home Screen Channel (`Cineprompt — Tonight`) + Watch Next row** — Tonight's pick, Shortlist, and Focus slate sit permanently on your NVIDIA Shield home screen and auto-refresh every 6 hours.
  2. **OLED-Safe Ambient Screensaver (`Cineprompt Ambient`)** — Pure `#000000` black Android TV Daydream that drifts gently across screen quadrants every 40 seconds (preventing LG OLED burn-in) showing tonight's pick & your quiet-day counter. Press **OK** to wake straight into the film.
  3. **Accountability Streak & Days-Quiet Escalation** — Uses the exact same Letterboxd diary math as `datagen/nudge.py` (never fooled by Stremio library checks).
  4. **Scheduled Evening TV Check-In** — Runs daily at 7:30 PM (configurable) to refresh your Shield Home Screen channel and post a TV prompt notification with a one-click **Play in Stremio** button if nothing has been logged today.
- **Zero D-pad token typing (Phone QR Setup)** — Open **Setup & Shield → Pair from Phone (QR Code)**, scan with your phone on the same Wi-Fi/LAN, and paste your Cloudflare Access Service Token in 5 seconds. Tokens are encrypted at rest in Android Keystore (`AES-256-GCM`).

---

## Step 1: Create your Cloudflare Access Service Token (3 minutes, one time)

Your `cineprompt.pages.dev` site stays completely private behind Cloudflare Access — no email PIN codes on your TV ever again.

1. Open **Cloudflare Zero Trust → Access → Service Auth → Service Tokens → Create Service Token**.
2. Name it `cineprompt-shield-tv`, pick your preferred expiry (e.g. **Non-expiring** or **1 year**), and click **Generate token**.
3. Copy **Client ID** (`xxxxxxxx.access`) and **Client Secret** (`cfast_...`) somewhere temporary (your password manager / phone clipboard).
4. Attach it to your Cineprompt Access application:
   - Go to **Zero Trust → Access → Applications → `cineprompt` → Policies → Add a policy**.
   - **Policy name:** `Shield TV Service Token`
   - **Action:** `Service Auth` *(important: Service Auth, not Allow!)*
   - **Include → Service Token:** select `cineprompt-shield-tv`.
   - Save.
5. *(Recommended defense-in-depth)* Pin the Client ID in Cloudflare Pages:
   - **Workers & Pages → `cineprompt` → Settings → Variables and secrets → Add**
   - Variable name: `CF_ACCESS_SERVICE_TOKEN_IDS`
   - Value: your `CF-Access-Client-Id` (`xxxxxxxx.access`).

`functions/api/_middleware.ts` already accepts this Service Token alongside your normal email login.

---

## Step 2: Install on your NVIDIA Shield Pro

You have **two ways** to install — use **Option A** to start using it tonight in 2 minutes, and **Option B** whenever you want it inside your Shield's **Google Play Store** with automatic updates.

### Option A — Install directly on your Shield Pro right now (APK)

1. Build locally or download the `cineprompt-tv-apks` artifact from the **Build Cineprompt Android TV** GitHub Actions workflow:
   ```bash
   cd android-tv
   ./gradlew assembleRelease
   # Output: android-tv/app/build/outputs/apk/release/app-release.apk
   ```
2. Install onto your Shield Pro via either:
   - **ADB over network** (Shield Settings → Device Preferences → About → click *Build* 7 times → Developer options → **Network debugging**):
     ```bash
     adb connect <SHIELD_IP>:5555
     adb install -r android-tv/app/build/outputs/apk/release/app-release.apk
     ```
   - **Or** transfer the `.apk` with **Send Files to TV** / a USB thumb drive and open it with a file manager on the Shield.

### Option B — Google Play Store on your Shield Pro (Internal Testing Track — Recommended!)

Google Play **Internal Testing** lets you install and update a personal Android TV app straight through the **official Google Play Store app on your NVIDIA Shield Pro** without going through public multi-user Play Store app review (only requires a one-time \$25 Google Play Developer account).

1. **Generate your upload signing keystore** (once, keep it safe — never commit it):
   ```bash
   keytool -genkey -v -keystore android-tv/cineprompt-upload.jks \
     -keyalg RSA -keysize 2048 -validity 10000 -alias cineprompt
   ```
2. **Sign the Google Play App Bundle (`.aab`)**:
   - Locally: copy `android-tv/keystore.properties.example` to `android-tv/keystore.properties`, fill in your passwords, and run:
     ```bash
     cd android-tv
     ./gradlew bundleRelease
     # Output: android-tv/app/build/outputs/bundle/release/app-release.aab
     ```
   - Or in GitHub Actions: add `ANDROID_KEYSTORE_BASE64` (`base64 -w0 cineprompt-upload.jks`), `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, and `ANDROID_KEY_PASSWORD` to **Repo Settings → Secrets → Actions**, then download `cineprompt-tv-play-bundle` from any run!
3. **Upload to Google Play Console**:
   - Create an app in Play Console (`Cineprompt`, package `com.lunarafilm.cineprompt.tv`).
   - Under **Release → Setup → Advanced settings → Form factors**, add **Android TV**.
   - Go to **Testing → Internal testing → Create new release**, upload `app-release.aab`, and roll out.
   - Under **Testers**, add the Google account signed in on your NVIDIA Shield Pro, copy the opt-in link, and accept it once on your phone/computer.
4. Open the **Google Play Store** on your NVIDIA Shield Pro, search for **Cineprompt** (or open My Apps → Library), and click **Install**!

---

## Step 3: First-time 60-second setup on your LG OLED

1. Launch **Cineprompt** on your Shield Pro and navigate right to **Setup & Shield**.
2. **Sync Cloudflare Access + D1 (5 seconds via phone):**
   - Click **Pair from Phone (QR Code)**.
   - Scan the QR code with your phone, paste your `CF-Access-Client-Id` and `CF-Access-Client-Secret`, and tap **Save to NVIDIA Shield**.
   - Your Shield immediately encrypts the token in Android Keystore, pulls your latest live picks, and syncs your Shortlist / Not Tonight / Watched choices with D1.
3. **Link Plex Media Server (10 seconds via 4-char code):**
   - Click **Link Plex Server (4-Char Code)**.
   - Visit `plex.tv/link` on your phone (or scan the QR code) and type the 4-letter code shown on your OLED.
   - Your Shield discovers your local LAN Plex server automatically and starts showing `✓ ON YOUR PLEX SERVER` badges.
4. **Pin the Shield Home Screen Channel:**
   - Click **Publish Shield Home Channel**.
   - On your Shield Home Screen, scroll down to **Customize Channels** → toggle **Cineprompt — Tonight** ON and move it near the top!
5. **Enable the OLED-Safe Ambient Screensaver:**
   - Click **Shield Screensaver Settings** (or go to Shield *Settings → Device Preferences → Screen saver → Screen saver*) and select **Cineprompt Ambient**.
   - Set **When to start** to 5 or 15 minutes so whenever your Shield sits idle, your LG OLED gently prompts you with tonight's film on pure black.
