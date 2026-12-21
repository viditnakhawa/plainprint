# PlainPrint

A fast, **no-nonsense Android print & scan app** with zero logins, zero ads, and no proprietary vendor SDKs. Built on open, driverless network standards (**mDNS + IPP Everywhere + eSCL/AirScan**) — targeted at the **HP Smart Tank 750** and compatible with most modern Wi-Fi printers and MFPs.

> **Status:** Phase 1 MVP complete — pure-Kotlin protocol engine unit-tested (`9/9` passing) and debug APK built. Ready for hardware smoke testing and Phase 2 (in-app print-prep & scan-cleanup editor).

---

## What It Can Do Right Now (Phase 1)

### Printer Discovery & Live Status
- **Auto-discovery over Wi-Fi (mDNS):** Uses Android `NsdManager` + `MulticastLock` to discover `_ipp._tcp`, `_ipps._tcp`, `_uscan._tcp`, and `_uscans._tcp` services, automatically merging print and scan endpoints that share the same IP.
- **Manual IP Probe:** Enter any printer IP (e.g. `192.168.1.45` or Wi-Fi Direct `192.168.223.1`) and PlainPrint automatically probes common IPP (`:631`, `:80`, HTTP/HTTPS) and eSCL (`:8080`, `:443`, `:80`) endpoints.
- **Live Status & Ink Tank Levels:** Queries IPP `Get-Printer-Attributes` to show Ready/Processing/Stopped/Offline states in plain English (out of paper, jam, cover open, etc.) along with **C/M/Y/K ink level bars** and low-ink highlights.
- **Capability Detection:** Automatically detects color support, duplex modes, paper sizes, print qualities, and supported formats.
- **Saved Printers & Instant Startup:** Persists saved printers, the active printer, and recent activity locally with Jetpack DataStore.
- **LAN-Scoped Self-Signed TLS:** Trusts self-signed HTTPS certificates **only** for local LAN, link-local, loopback, and `.local` hosts.

### Printing
- **File Picker & Camera Shortcut:** Pick one or more PDFs/images (`PDF`, `JPG`, `PNG`, `WebP`) or snap a photo straight from the camera.
- **Android Share Sheet Integration:** Registered for `ACTION_SEND` and `ACTION_SEND_MULTIPLE` so you can print directly from WhatsApp, Chrome, Gmail, Gallery, or any other app.
- **Multi-Image Combining:** Selecting or sharing multiple images automatically combines them into a single print-ready PDF.
- **Print Preview:** Crisp first-page PDF/image preview with live grayscale filter toggle.
- **Clean Print Options:**
  - Copies (`1–99` stepper)
  - Color vs. Grayscale / B&W
  - Two-sided / Duplex (`Single-sided`, `Long edge`, `Short edge`)
  - Paper size (`A4`, `Letter`, `Legal`, `A5`, `A6`, `4 × 6 in`, plus any PWG sizes reported by the printer)
  - Quality (`Draft`, `Normal`, `Best`)
  - Orientation (`Auto`, `Portrait`, `Landscape`)
  - Page range filtering with validation (e.g., `1-3, 5`)
- **Live Job Tracking & Cancel:** Submits via IPP `Print-Job`, polls `Get-Job-Attributes` for progress/errors, and lets you **Cancel** active jobs via IPP `Cancel-Job`.
- **Fast-Path PDF Printing:** Sends full original PDFs untouched when no page subset or grayscale conversion is needed.

### Scanning (Flatbed & ADF)
- **Driverless eSCL / AirScan Client:** Parses `ScannerCapabilities` XML (namespace-agnostic) to detect **Flatbed Glass (Platen)** and **35-sheet ADF Feeder** options, supported DPIs, and color modes.
- **Multi-Page ADF Scanning:** Streams pages via `GET /eSCL/NextDocument` until `404`, handling `503` busy retries cleanly while displaying live previews as pages arrive.
- **Cancel Scan Anytime:** Stops polling and sends `DELETE` to the active eSCL scan job URI.
- **Per-Page Quick Actions:** Rotate (`90°`) or remove individual pages, or append additional scans to the current stack.
- **Export & One-Tap Copy:**
  - **Save PDF** (combined multi-page PDF saved to `Downloads/PlainPrint`)
  - **Save JPG** (individual pages saved to `Downloads/PlainPrint`)
  - **Share PDF** via Android's share sheet
  - **Print Copy** (loads scanned pages directly into the Print screen)

### UI & Experience
- Zero splash delay, zero account login, Material 3 with Light & Dark themes.
- Home screen with live printer status card, C/M/Y/K ink bars, capability pills, big **Print** / **Scan** tiles, and a **Recent Activity** list that re-opens saved items for quick reprinting.

---

## Architecture

Designed to stay **stackable** — the printer protocol engine has zero Android UI dependencies so it can be reused later for Windows/Desktop (Compose Multiplatform / JVM) or a local household web hub:

```
plainprint/
├── core-printer/                 # Pure Kotlin/JVM module (no Android UI deps)
│   └── src/main/kotlin/com/plainprint/core/
│       ├── model/                # DiscoveredPrinter, PrinterStatus, ScannerModels
│       ├── ipp/                  # IppCodec (RFC 8010/8011), IppClient
│       ├── escl/                 # EsclXmlParser, EsclClient
│       ├── net/                  # LanHttpClientFactory, EndpointProbe
│       └── util/                 # ErrorTranslator, PageRangeParser
└── app-android/                  # Kotlin + Jetpack Compose + Material 3
    └── src/main/java/com/plainprint/app/
        ├── discovery/            # NsdPrinterDiscovery (mDNS + MulticastLock)
        ├── data/                 # PrinterStore (DataStore persistence)
        ├── documents/            # DocumentProcessor (PDF/image prep, export, share)
        ├── ui/screens/           # Home, PrinterSetup, Print, Scan
        ├── ui/theme/             # Material 3 Light/Dark theme
        ├── MainViewModel.kt      # State & protocol orchestration
        └── MainActivity.kt       # Navigation & Share Sheet handling
```

---

## Build & Test

Open the root folder in **Android Studio**, or build from the command line (JDK 17+ / 21, Android SDK 35):

```bash
# Run pure-Kotlin IPP & eSCL unit tests
gradle :core-printer:test

# Build the debug APK
gradle :app-android:assembleDebug
```

Debug APK output: `app-android/build/outputs/apk/debug/app-android-debug.apk`

---

## First-Run Tips (HP Smart Tank 750)

1. Connect your Android phone and printer to the **same Wi-Fi network**.
2. *(Recommended)* Assign a **DHCP reservation / static IP** to your printer in your router settings so it never drifts "offline."
3. Open **PlainPrint → Add Printer**. If mDNS doesn't list it automatically, press the printer's **(i) Information** button to print its IP address and use **Add by IP Address**.
4. **No router nearby?** Connect your phone to the printer's Wi-Fi Direct network (`DIRECT-xx-HP Smart Tank 750`) and enter `192.168.223.1`.

---

## Roadmap

- [x] **Phase 1 — Core Android Print & Scan App** (mDNS, IPP print/status/ink/cancel, eSCL flatbed & ADF scan, Share Sheet)
- [ ] **Phase 1.5 — Hardware Smoke Test** (verify on physical HP Smart Tank 750)
- [ ] **Phase 2 — Print-Prep & Scan-Cleanup Editor** (crop/deskew, B&W threshold/enhance, drag-and-drop reorder & merge, 2-up/4-up, ID card front+back on A4, signature/text/redaction)
- [ ] **Phase 3 — Android System Integration & Power Features** (native `PrintService` plugin, on-device ML Kit OCR, one-tap scan recipes, diagnostics/un-borker)
- [ ] **Phase 4 — Multi-Platform & Wireless Hub** (Windows/Desktop app reusing `:core-printer`, optional Raspberry Pi/PC household web hub + Tailscale remote printing)
