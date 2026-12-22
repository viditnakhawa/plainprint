# PlainPrint

A fast, **no-nonsense Android print & scan app** with zero logins, zero ads, and no proprietary vendor SDKs. Built on open, driverless network standards (**mDNS + IPP Everywhere + eSCL/AirScan**) — targeted at the **HP Smart Tank 750** and compatible with most modern Wi-Fi printers and MFPs.

> **Status:** Phase 2 + Material 3 Expressive UI complete — pure-Kotlin protocol & layout engine unit-tested (`13/13` passing) and minimal sideload APK (`~1.7 MB`) built via R8 shrinking.

---

## What It Can Do Right Now (Phase 1 + Phase 2)

### Printer Discovery & Live Status
- **Auto-discovery over Wi-Fi (mDNS):** Uses Android `NsdManager` + `MulticastLock` to discover `_ipp._tcp`, `_ipps._tcp`, `_uscan._tcp`, and `_uscans._tcp` services, automatically merging print and scan endpoints that share the same IP.
- **Manual IP Probe:** Enter any printer IP (e.g. `192.168.1.45` or Wi-Fi Direct `192.168.223.1`) and PlainPrint automatically probes common IPP (`:631`, `:80`, HTTP/HTTPS) and eSCL (`:8080`, `:443`, `:80`) endpoints.
- **Live Status & Ink Tank Levels:** Queries IPP `Get-Printer-Attributes` to show Ready/Processing/Stopped/Offline states in plain English (out of paper, jam, cover open, etc.) along with **C/M/Y/K ink level bars** and low-ink highlights.
- **Capability Detection:** Automatically detects color support, duplex modes, paper sizes, print qualities, and supported formats.
- **Saved Printers & Instant Startup:** Persists saved printers, the active printer, recent activity, and your reusable signature locally with Jetpack DataStore.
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
  - **Edit, Cleanup & Layout** (sends scanned pages straight into the in-app Editor)

### In-App Print-Prep & Scan-Cleanup Editor (Phase 2)
- **Page Manager:** Thumbnail strip with move left/right reordering, duplicate, delete, rotate `90°`, and **Merge PDF/Images** or **Add Photo** directly into the current job.
- **Crop & Auto-Trim:** Interactive 4-corner drag crop overlay on the page preview plus one-tap **Auto-Trim** border detection and **Reset**.
- **Scan & Document Cleanup Filters:**
  - **Clean Doc (`AUTO_ENHANCE`)** — whitens paper backgrounds and deepens dark text while keeping color ink (great for saving ink on phone photos & scans)
  - **Crisp B&W (`BW_THRESHOLD`)** — adaptive local thresholding for faint receipts and high-contrast text
  - **Grayscale**, plus **Brightness** & **Contrast** sliders and **Apply to All Pages** for multi-page ADF batches
- **Smart Print Layouts (with Live Sheet Preview):**
  - **1-up**, **2-up**, **4-up**
  - **ID Card (Front + Back)** centered vertically on one A4 sheet with subtle cut/align guides
  - **4× Photo Grid** repeating each page in a 2×2 grid
  - **Fit / Fill / Margins** scaling modes
- **Lightweight Annotations:**
  - **Draw Signature** pad with **Save for reuse** (`Saved Sig` 1-tap stamping on future documents)
  - **Text / Date Stamp** with quick presets (today's date, `APPROVED`, `COPY`, `PAID`, `CONFIDENTIAL`)
  - **Redact Box** (drag directly across sensitive regions to black them out)
  - Move & delete controls for placed annotations
- **Output Anywhere:** Send edited sheets directly to **Print**, **Save PDF** to `Downloads/PlainPrint`, or **Share PDF**.

### UI & Experience
- Zero splash delay, zero account login, Material 3 with Light & Dark themes.
- Home screen with live printer status card, C/M/Y/K ink bars, capability pills, **Print** / **Scan** tiles, **Prepare & Edit Files** quick card, and **Recent Activity** list.

---

## Architecture

Designed to stay **stackable** — the printer protocol and layout geometry engine have zero Android UI dependencies so they can be reused later for Windows/Desktop (Compose Multiplatform / JVM) or a local household web hub:

```
plainprint/
├── core-printer/                 # Pure Kotlin/JVM module (no Android UI deps)
│   └── src/main/kotlin/com/plainprint/core/
│       ├── model/                # DiscoveredPrinter, PrinterStatus, ScannerModels, EditorModels
│       ├── ipp/                  # IppCodec (RFC 8010/8011), IppClient
│       ├── escl/                 # EsclXmlParser, EsclClient
│       ├── net/                  # LanHttpClientFactory, EndpointProbe
│       └── util/                 # ErrorTranslator, PageRangeParser, LayoutPlanner
└── app-android/                  # Kotlin + Jetpack Compose + Material 3
    └── src/main/java/com/plainprint/app/
        ├── discovery/            # NsdPrinterDiscovery (mDNS + MulticastLock)
        ├── data/                 # PrinterStore (DataStore persistence + saved signature)
        ├── documents/            # DocumentProcessor (PDF/image prep, export, share)
        ├── editor/               # EditorEngine (crop, auto-trim, cleanup filters, annotations, sheet composition)
        ├── ui/
        │   ├── components/       # Floating pills, bouncy spring buttons, DocumentPaperFrame
        │   ├── icons/            # Lightweight inline Material vectors (AppIcons)
        │   ├── screens/          # Home, PrinterSetup, Print, Scan, Editor
        │   └── theme/            # Material 3 Expressive Light/Dark theme
        ├── MainViewModel.kt      # State & protocol/editor orchestration
        └── MainActivity.kt       # Fluid NavHost transitions & Share Sheet handling
```

---

## Build & Test

Open the root folder in **Android Studio**, or build from the command line (JDK 17+ / 21, Android SDK 35):

```bash
# Run pure-Kotlin IPP, eSCL & Layout unit tests
./gradlew :core-printer:test

# Build the minimal (~1.7 MB) R8-shrunk sideload APK
./gradlew :app-android:assemblePreview
```

Minimal APK output: `app-android/build/outputs/apk/preview/app-android-preview.apk`

---

## First-Run Tips (HP Smart Tank 750)

1. Connect your Android phone and printer to the **same Wi-Fi network**.
2. *(Recommended)* Assign a **DHCP reservation / static IP** to your printer in your router settings so it never drifts "offline."
3. Open **PlainPrint → Add Printer**. If mDNS doesn't list it automatically, press the printer's **(i) Information** button to print its IP address and use **Add by IP Address**.
4. **No router nearby?** Connect your phone to the printer's Wi-Fi Direct network (`DIRECT-xx-HP Smart Tank 750`) and enter `192.168.223.1`.

---

## Roadmap

- [x] **Phase 1 — Core Android Print & Scan App** (mDNS, IPP print/status/ink/cancel, eSCL flatbed & ADF scan, Share Sheet)
- [x] **Phase 2 — Print-Prep & Scan-Cleanup Editor** (page reorder/merge/duplicate, interactive crop + auto-trim, Clean Doc & adaptive B&W filters, 2-up/4-up/ID Card/Photo Grid layouts, reusable signature, text/date stamps, redaction)
- [ ] **Hardware Smoke Test** (verify on physical HP Smart Tank 750)
- [ ] **Phase 3 — Android System Integration & Power Features** (native `PrintService` plugin, on-device ML Kit OCR, one-tap scan recipes, diagnostics/un-borker)
- [ ] **Phase 4 — Multi-Platform & Wireless Hub** (Windows/Desktop app reusing `:core-printer`, optional Raspberry Pi/PC household web hub + Tailscale remote printing)
