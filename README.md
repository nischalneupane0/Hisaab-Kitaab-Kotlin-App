<div align="center">

<img src="docs/assets/app-icon.svg" alt="Hisaab Kitaab App Icon" width="124" height="124" />

# Hisaab Kitaab

**Shared expenses with friends, settled cleanly in real time.**

Native **Kotlin + Jetpack Compose** Android app for **Hisaab Kitaab**, built for friend circles, trips, flatmates, and daily chai/food runs across Nepal and beyond.

<p>
  <a href="https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest">
    <img src="https://img.shields.io/github/v/release/nischalneupane0/Hisaab-Kitaab-Kotlin-App?style=for-the-badge&color=B3202E&label=Release" alt="Latest Release" />
  </a>
  <a href="https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest">
    <img src="https://img.shields.io/github/downloads/nischalneupane0/Hisaab-Kitaab-Kotlin-App/total?style=for-the-badge&color=0E7A55&label=Downloads" alt="Downloads" />
  </a>
  <img src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android 7.0+" />
  <img src="https://img.shields.io/badge/Kotlin-2.1-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin 2.1" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white" alt="Jetpack Compose" />
</p>

<br />

<p>
  <a href="https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest/download/Hisaab-Kitaab-v1.2.13.apk">
    <img src="https://img.shields.io/badge/Download%20Signed%20APK-v1.2.13%20(12.2%20MB)-0E7A55?style=for-the-badge&logo=android&logoColor=white" alt="Download Signed APK" height="44" />
  </a>
  &nbsp;
  <a href="https://mero-hisaabkitaab.vercel.app">
    <img src="https://img.shields.io/badge/Open%20Web%20App-mero--hisaabkitaab.vercel.app-B3202E?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Open Web App" height="44" />
  </a>
  &nbsp;
  <a href="https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases">
    <img src="https://img.shields.io/badge/All%20Releases-Changelog%20%26%20SHA--256-3B2F2F?style=for-the-badge&logo=github&logoColor=white" alt="All Releases" height="44" />
  </a>
</p>

</div>

---

## Quick Download & Install

> [!TIP]
> **Direct APK Download:** Tap **[Hisaab-Kitaab-v1.2.13.apk](https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest/download/Hisaab-Kitaab-v1.2.13.apk)** directly from your Android phone (Android 7.0 / API 24 or newer).

1. Download **`Hisaab-Kitaab-v1.2.13.apk`** using the green button above (or from [GitHub Releases](https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest)).
2. Open the APK file and allow **Install unknown apps** for your browser or file manager if prompted.
3. Sign in with Google and allow **Notifications** so group expenses, settlements, and reminders wake your phone even when the app is closed.

---

## Key Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>Smart Split &amp; One-Go (1 Pay)</h3>
      <p>Automatically minimizes group transfers across friends, or switch to <strong>One-Go</strong> mode and choose a single collector so every debtor settles their entire balance in a single payment.</p>
    </td>
    <td width="50%" valign="top">
      <h3>Real-Time Background Push (FCM)</h3>
      <p>High-priority Firebase Cloud Messaging wakes your phone even when the app is closed or the screen is off, showing the user's circular photo, bolded name, and deep-linking straight to the group.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Official Bikram Sambat (BS) &amp; AD Dates</h3>
      <p>Switch seamlessly between Gregorian (<strong>AD</strong>) and Nepali Bikram Sambat (<strong>BS</strong>) dates across 1975 BS to 2100 BS, accurately aligned to Nepal Standard Time (<code>UTC+05:45</code>).</p>
    </td>
    <td width="50%" valign="top">
      <h3>Expense Date Picker &amp; Clear Cards</h3>
      <p>Pick the exact date an expense occurred (defaults to Today with quick Today/Yesterday picks and BS/AD preview). Backdated items show a crisp <code>Logged</code> badge, plus separate <strong>Paid By</strong> and <strong>Shared Among</strong> panels.</p>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>Nepal Payment Methods &amp; Receipts</h3>
      <p>Record and confirm settlements via <strong>Bank</strong>, <strong>eSewa</strong>, <strong>Khalti by IME</strong>, and <strong>Cash</strong> with role-aware controls and verified shareable payment receipts.</p>
    </td>
    <td width="50%" valign="top">
      <h3>QR Join, Deep Links &amp; Instant Boot</h3>
      <p>Scan group QR codes using CameraX + ML Kit or tap <code>mero-hisaabkitaab.vercel.app/join/&lt;CODE&gt;</code> links. Two-tier memory/disk caching and smooth animated Light &amp; Dark themes keep every screen responsive.</p>
    </td>
  </tr>
</table>

<div align="center">

#### Supported Payment Channels

| <img src="app/src/main/res/drawable-nodpi/ic_esewa_logo.png" width="28" height="28" alt="eSewa" /><br/>**eSewa** | <img src="app/src/main/res/drawable-nodpi/ic_khalti_ime_logo.png" width="28" height="28" alt="Khalti by IME" /><br/>**Khalti by IME** | **Bank Transfer**<br/>Mobile Banking &amp; ConnectIPS | **Cash**<br/>In-Person Handover |
| :---: | :---: | :---: | :---: |

</div>

---

## Architecture

```mermaid
flowchart LR
    A["Android App<br/>Kotlin + Jetpack Compose"] -->|HTTPS REST / JWT| B["Cloudflare Workers API<br/>Hono + Zod"]
    A <-->|Live Sync WebSocket| C["Cloudflare Durable Objects<br/>GroupRoomDO"]
    B --> D["Cloudflare D1<br/>SQLite Ledger &amp; Balances"]
    B -->|High-Priority Push| E["FCM HTTP v1<br/>Closed-App &amp; Screen-Off Alerts"]
    E --> A
```

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language & UI** | Kotlin 2.1, Jetpack Compose, Material 3, Custom Bundled Typography (`Plus Jakarta Sans`, `Fraunces`, `JetBrains Mono`) |
| **Networking & Live Sync** | OkHttp 4 (HTTP/2, Disk Cache, WebSockets), Kotlinx Serialization, Coroutines |
| **Push Notifications** | Firebase Cloud Messaging (FCM), 4 Android Notification Channels, Deep-Link Routing |
| **Auth & Identity** | Android Credential Manager (`androidx.credentials` + Google Identity) |
| **Images & QR** | Coil Compose (Memory + 50 MB Disk Cache), CameraX, ML Kit Barcode Scanning, ZXing |
| **Release Optimization** | R8 Code & Resource Shrinking, ART Baseline Profiles, Vector Splash Screens |

---

<details>
<summary><strong>Project Structure</strong> (click to expand)</summary>

```text
app/src/main/java/com/hisaabkitaab/app/
├── core/
│   ├── date/          # Official Bikram Sambat (BS) <-> AD converter (1975-2100 BS)
│   └── math/          # Currency formatting, split math, Smart & One-Go debt simplifier
├── data/
│   ├── local/         # SessionStore & two-tier SWR LocalCacheStore
│   ├── model/         # @Immutable Kotlinx Serialization DTOs
│   └── remote/        # ApiClient & GroupWebSocketClient
├── push/              # HisaabMessagingService (FCM), channels, circular avatar notifications
└── ui/
    ├── auth/          # Native Google Sign-In screen & Credential Manager helper
    ├── components/    # Brand logos, avatars, category tiles, animated theme switch, top banners
    ├── dashboard/     # Home snapshot, drawer menu, notifications, group cards
    ├── group/         # Group detail screen, settlement plan, expense/receipt/date dialogs
    ├── join/          # Invite preview & guest profile claiming
    ├── qr/            # CameraX + ML Kit QR scanner
    └── theme/         # Animated high-contrast Light & Dark palettes & typography
```

</details>

<details>
<summary><strong>Build From Source</strong> (for developers)</summary>

### Prerequisites
- Android Studio (or Android SDK Platform 35 + JDK 17/21)

### Run Unit Tests & Debug Build

The repository builds out of the box without private Firebase or signing files:

```bash
./gradlew testDebugUnitTest assembleDebug
```

### Enable Push Notifications & Signed Release Builds Locally

1. **Firebase (optional for local builds):** Download your `google-services.json` for `com.hisaabkitaab.app` and place it at `app/google-services.json` (see `app/google-services.json.example`). Gradle automatically enables Google Services when present.
2. **Release Signing:** Generate a keystore under `keystore/` (gitignored), copy `keystore.properties.example` to `keystore.properties`, and fill in your credentials.
3. Build the R8-optimized signed APK:

```bash
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk`.

</details>

---

## Security & Privacy

- Signing keystores (`keystore/`, `*.jks`, `*.keystore`), `keystore.properties`, `google-services.json`, and `local.properties` are strictly excluded via `.gitignore`.
- No OAuth client secrets, Firebase Admin private keys, or API secrets exist in the Android codebase.
- Signing out automatically unregisters the device's FCM push token from the server so signed-out devices stop receiving alerts immediately.

---

<div align="center">
  <sub>Built with care by <a href="https://github.com/nischalneupane0">Nischal Neupane</a> · <a href="https://mero-hisaabkitaab.vercel.app">Web App</a> · <a href="https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest">Latest APK</a></sub>
</div>
