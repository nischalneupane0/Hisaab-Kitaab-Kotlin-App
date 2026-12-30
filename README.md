# Hisaab Kitaab (Android)

Native Kotlin and Jetpack Compose Android client for **Hisaab Kitaab**, a real-time friend-circle expense tracker and debt settler powered by Cloudflare Workers, D1, and Durable Objects.

- **Web App:** [mero-hisaabkitaab.vercel.app](https://mero-hisaabkitaab.vercel.app)
- **Download Latest APK:** [GitHub Releases](https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest)

## Features

- **Smart Split & One-Go (1 Pay) Settlements:** Minimize group transfers automatically, or switch to One-Go mode and pick a single receiver so every debtor clears their full balance in one transfer.
- **Role-Aware Settlement Flow:** Debtors settle outgoing balances, while creditors can send reminders or mark incoming payments received with automatic balance recalculation.
- **Detailed Expense Cards:** Clear breakdown separating **Paid By** from **Shared Among**, with full clickable expense detail popups and support for Equal, Exact, Percentage, and Shares splits.
- **Nepal Payment Methods & Verified Receipts:** Supports **Bank**, **eSewa**, **Khalti**, **IME Pay**, and **Cash** with vector brand logos and shareable verified payment receipts once confirmed.
- **Official Bikram Sambat (BS) & Gregorian (AD) Calendar:** Toggle between AD and BS dates across expenses, settlements, activity logs, and receipts using the 1975 BS to 2100 BS calendar table aligned to Nepal Standard Time (`UTC+05:45`).
- **Live Group Sync & Instant Startup:** Real-time WebSocket updates backed by a two-tier memory and disk cache so groups and balances open immediately while refreshing in the background.
- **Camera QR Join & Deep Links:** Scan group invite QR codes with CameraX + ML Kit or open `https://mero-hisaabkitaab.vercel.app/join/<CODE>` links directly in the app.
- **Google Sign-In & Multi-Device Sessions:** Native Android Credential Manager authentication with persistent sessions across devices.
- **Smooth Light & Dark Mode:** Animated theme transitions, OS-synced launch splash screens, and high-contrast palettes in both modes.

## Download & Install APK

1. Open the [Releases](https://github.com/nischalneupane0/Hisaab-Kitaab-Kotlin-App/releases/latest) page on your Android phone (Android 8.0 / API 26 or newer).
2. Download `Hisaab-Kitaab-v1.0.0.apk`.
3. Tap the downloaded file and allow installation from your browser or file manager if prompted.

## Tech Stack

- **Language:** Pure Kotlin 2.1
- **UI:** Jetpack Compose + Material 3 (bundled Plus Jakarta Sans, Fraunces, and JetBrains Mono fonts)
- **Networking & Realtime:** OkHttp 4 (HTTP/2 + disk cache + WebSockets) & Kotlinx Serialization
- **Images:** Coil Compose (memory + 50 MB disk cache)
- **Auth:** Android Credential Manager (`androidx.credentials` + Google Identity)
- **QR Scanning & Generation:** CameraX, ML Kit Barcode Scanning, and ZXing
- **Build Optimization:** R8 code shrinking, resource shrinking, and ART baseline profiles

## Project Structure

```text
app/src/main/java/com/hisaabkitaab/app/
├── core/
│   ├── date/          # Bikram Sambat (BS) <-> AD converter (1975-2100 BS)
│   └── math/          # Currency formatting, split math, Smart & One-Go debt simplifier
├── data/
│   ├── local/         # SessionStore & two-tier SWR LocalCacheStore
│   ├── model/         # Kotlinx Serialization DTOs
│   └── remote/        # ApiClient & GroupWebSocketClient
└── ui/
    ├── auth/          # Native Google Sign-In screen & Credential Manager helper
    ├── components/    # Brand logos, avatars, category tiles, animated theme switch
    ├── dashboard/     # Home snapshot, drawer menu, notifications, group cards
    ├── group/         # Group detail screen, settlement plan, expense/receipt dialogs
    ├── join/          # Invite preview & guest profile claiming
    ├── qr/            # CameraX + ML Kit QR scanner
    └── theme/         # Animated Light/Dark palettes & typography
```

## Building Locally

### Prerequisites
- Android Studio (or Android SDK Platform 35 + JDK 17/21)

### Run Unit Tests & Debug Build

```bash
./gradlew testDebugUnitTest assembleDebug
```

### Signed Release Build

Release signing credentials are never committed to this repository. To sign your own release APK:

1. Generate a keystore with `keytool` and place it under `keystore/` (gitignored).
2. Copy `keystore.properties.example` to `keystore.properties` and fill in your local keystore path, alias, and passwords.
3. Run:

```bash
./gradlew assembleRelease
```

The signed APK is output to `app/build/outputs/apk/release/app-release.apk`.

## Security

- Signing keystores (`keystore/`, `*.jks`, `*.keystore`), `keystore.properties`, `local.properties`, and all secret files are strictly excluded via `.gitignore`.
- No OAuth client secrets, API secrets, or private keys are stored in the Android client.
