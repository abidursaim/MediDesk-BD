<div align="center">
  <img src="app/src/main/res/drawable/app_logo.png" alt="MediDesk Logo" width="96" />

  # MediDesk

  **Fast, bilingual Android pharmacy counter medicine lookup, live online pricing & generic alternative finder** inspired by **DIMS**, powered by an indexed **77,307-brand multi-source offline catalog** (**65,197** live-linked across **MedEx BD / Arogga BD / MedEasy BD**), and optional **multi-provider AI**.

  ![Version](https://img.shields.io/badge/version-1.9.1%20(build%2010)-12604D?style=flat-square)
  ![Android](https://img.shields.io/badge/Android-7.0%2B%20(API%2024--37)-0E5A47?style=flat-square)
  ![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose%20%2B%20M3-1E6B56?style=flat-square)
  ![License](https://img.shields.io/badge/license-MIT-486059?style=flat-square)
</div>

> **Disclaimer:** For pharmacy reference only. Always verify generic name, strength, dosage form, MRP, and prescription details before dispensing.

---

## Screenshots

| Counter Dashboard | Live Medicine Detail (`MedEx Live`) |
| :---: | :---: |
| <img src="docs/screenshots/dashboard.jpg" alt="MediDesk Dashboard UI Preview" width="260" /> | <img src="docs/screenshots/medicine_detail.jpg" alt="MediDesk Medicine Detail UI Preview" width="260" /> |
| **Company Search & Catalog Browser** | **Multi-Provider AI Settings** |
| <img src="docs/screenshots/company_browse.jpg" alt="MediDesk Company Search UI Preview" width="260" /> | <img src="docs/screenshots/ai_settings.jpg" alt="MediDesk Multi-Provider AI Settings UI Preview" width="260" /> |

<sub>*UI preview renders generated from the app's Material 3 theme and layouts.*</sub>

---

## Features

### 1. Built-In Multi-Source Offline Medicine Database (77,307 Brands)
- Works **immediately on first launch** with zero internet connection or API key required.
- Bundles a gzip-compressed indexed SQLite catalog (`app/src/main/assets/medidesk_catalog.dbz`, 8.10 MB compressed / 33.97 MB uncompressed) combining **DGDA**, **MedEx BD (Allopathic + Herbal)**, **Arogga BD v3**, **WSAyan Clinical Monographs**, and **MedEasy BD (OTC & Prescription)**:
  - **77,307 deduplicated brands** (**76,304 allopathic** + **1,003 herbal**)
  - **3,761 generic ingredient groups**
  - **831 pharmaceutical manufacturers**
  - **70,989 brands** with retail unit prices (`৳`, shown by default and toggleable in Settings)
  - **67,738 brands** with pack size information
  - **31,512 brands** with official **DGDA DAR** registration numbers
  - **65,197 brands** pre-linked with direct live `source_url` links for fast single-request refreshes
- Includes a one-tap **Update DB** action plus a **Full Multi-Source Database Update** selector in Settings.

### 2. Multi-Source Live Online Updates (`MedEx BD`, `MedEasy BD`, `Arogga BD` & `Remote JSON`)
- **Up-to-Date Anytime — No AI Key Required:** Refresh any medicine directly from its detail screen using pre-linked URLs first (with automatic MedEx search, **MedEasy BD** `__NEXT_DATA__` monograph & price lookup, and **Arogga BD** retail price fallback).
- **Full-Database Updater:** In **Settings**, choose any combination of **Arogga BD API**, **MedEx Allopathic**, **MedEx Herbal**, **MedEasy OTC/Rx**, and **Remote JSON** to update the full offline catalog with live progress, **Pause / Resume**, and **Cancel** controls. Manually verified pharmacist prices are always preserved.
- **Complete Live Monographs:** Pulls unit retail price, multi-pack pricing (including `NxM` notation such as `Xyflo 10 mg Tablet` at `৳ 19.20/pc` and `3 x 10: ৳ 576.00`), manufacturer, DGDA DAR, generic, indications, adult/pediatric dosing, mode of action, drug interactions, precautions, contraindications, side effects, pregnancy & lactation, overdose effects, storage conditions, and equivalent alternate brands across manufacturers (preserving company names across all live and AI refreshes).
- **Persistent Local Sync:** Stores live updates directly in the writable local SQLite catalog (`last_online_updated_at`, `source_url`, `overdose_effects`, `storage_conditions`), displays the live source badge (`MedEx BD` / `MedEasy BD` / `Arogga BD`) with timestamp and source link, tracks live-updated and linked brand counts, and preserves saved bookmarks.

### 3. Clear Dashboard & Dedicated Brand / Generic / Company / AI Pages
- **Big-Button Dashboard + General Search:** Clean counter action buttons for **Brand Name Search**, **Generic Name Search**, and **Company Search**, alongside a quick **General Search** bar and visible **Search via AI** / **AI Chatbot** controls that unlock once an API key is saved.
- **Brand Search Display:** Shows **Brand Name** large first, **Generic Name** and manufacturer beneath, pricing (`৳`), clinical monograph sections, and a sticky filterable **Alternative Brands** list displaying company names and **"Show more"** pagination where clicking any alternative opens that brand's detail page.
- **Generic Search Display:** Shows **Generic Name** large with **only the Medicine List** underneath for rapid generic-to-brand counter dispensing.
- **Company Search & Catalog Browser:** Search across **831 pharmaceutical manufacturers**, view total medicine & generic counts, and browse a selected company's full catalog with live text filtering, dosage-form filter chips, **A–Z Brand / By Generic** sorting, and pagination.

### 4. Multi-Provider AI Integration (Client-Side BYOK)
- Supports **OpenRouter**, **Google Gemini**, **OpenAI**, and **Anthropic Claude** — no hardcoded keys. API keys are stored locally on-device via Android DataStore, saved separately per provider so switching providers never loses your keys.
- **Visible Until Configured, Ready When Needed:** **Search via AI**, **AI Chatbot**, the **Search via AI** mode chip, AI model controls, and **AI Refresh** remain clearly visible in a locked/disabled state until a key is added for the active provider.
- **Searchable Per-Provider Model Selector:** Search models live by name, provider, or ID, filter presets (including **All**, **Recommended**, and **Free** tabs on OpenRouter), sync live model lists (`Update AI Models`), or enter custom model IDs.
- **Provider-Aware API Handling:**
  - Supports **Web Search Grounding** on **OpenRouter** (`plugins: [{ id: "web" }]`) and **Google Gemini** (`google_search`).
  - Handles **OpenAI** reasoning models (`o1`/`o3`/`o4`) and **Anthropic Claude** message turn rules automatically.
  - Displays the active provider name alongside the model ID in **AI Chatbot**.
- **Guided Structured AI Responses:**
  - *Disease & General Queries:* Returns **1. Normal Medicine Usage with Common Brands**, **2. Intense / Strong Medicines**, and **3. Brief Dosage Guide**.
  - *Brand / Generic Queries:* Returns **Medicine List**, **Medicine Reasons Brief**, and **Brief Dosage**.
  - Supports **English** and **Bengali (`বাংলা`)** output with typed error banners (`401/403`, `402`, `429`, network, and parse errors).

### 5. Auto Updates, Local Cache & Counter Preferences
- **Auto App Update Check:** Checks versioned GitHub Releases (`v*`) for newer `.apk` builds and verifies package name, version progression, signing certificate, and `SHA-256` checksum before installing.
- **Auto Database Sync:** Safely validates (`SQLite format 3` + `PRAGMA quick_check`) and swaps updated SQLite medicine catalogs when published, plus syncs live MedEx BD records.
- **Counter Preferences & Info:** Customize **Counter Text Size** (`Compact`, `Standard`, `Large`), toggle **Approx. MRP (`৳`)**, toggle **Clinical Safety Notes**, enable/disable **Recent Lookup History**, **Export / Import `.json` Backups** via Android's Storage Access Framework, view **About & Developer**, and permanently dismiss the one-time bottom disclaimer banner.

### 6. Bilingual & Calm Counter UI
- Full **English & Bengali (`বাংলা`)** interface with a one-tap top-bar toggle and Settings picker.
- Built with **Kotlin**, **Jetpack Compose**, and **Material Design 3**.
- Botanical apothecary logo (`#12362F` backdrop) and matching **Deep Pine, Mint, Coral, Saffron & Warm Ivory** light palette with **Pure Black (`#000000`)** dark mode (`System / Light / Dark` picker in Settings).
- Bundled local Google Fonts: **Plus Jakarta Sans**, **Inter**, **JetBrains Mono**, and **Noto Sans Bengali**.
- Edge-to-edge adaptive layout for Android phones, foldables, and tablets.

---

## Building Versioned APKs via GitHub Actions

This repository includes an automated workflow at [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) for versioned APK artifacts and GitHub Releases.

### Automatic Versioned Releases & Artifacts
1. Update `versionCode` and `versionName` in `app/build.gradle.kts` (currently `versionCode = 10` locally / `10 + GITHUB_RUN_NUMBER` in CI, `versionName = "1.9.1"`).
2. Push to `main` / `master` or trigger **Actions → Build & Release MediDesk APK → Run workflow**.
3. The workflow verifies the compressed 77,307-brand catalog (`medidesk_catalog.dbz`), runs unit & Robolectric tests, builds the APK, verifies the APK signature, outputs **`MediDesk-v<version>.apk`** (and **`MediDesk-v<version>-release.apk`** when release signing secrets are set) alongside `SHA256SUMS.txt`, uploads the workflow artifact, and publishes the versioned **`v<version>` GitHub Release**.
4. Pull Requests build, test, and upload artifacts without modifying Releases.

> **Note:** The repository includes `debug.keystore.base64` so CI signs debug APKs with the same persistent certificate across builds (preventing package-conflict errors during updates).

### Signed Release APK & Tag Releases (Optional)
Add these repository secrets under **Settings → Secrets and variables → Actions** to also publish a signed release APK:

| Secret Name | Description |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for the `upload` alias |

Push a matching version tag to publish a versioned GitHub Release directly:
```bash
git tag v1.9.1
git push origin v1.9.1
```

---

## Building Locally

### Prerequisites
- Android Studio (latest stable supporting AGP 9.1.1)
- JDK 21
- Android SDK Platform 37 (or matching configured `compileSdk`)

### Steps
1. Clone the repository and open it in Android Studio.
2. Create a local `debug.keystore` in the project root if needed:
   ```bash
   keytool -genkeypair -v -keystore debug.keystore \
     -storepass android -alias androiddebugkey -keypass android \
     -keyalg RSA -keysize 2048 -validity 10000 \
     -dname "CN=Android Debug,O=Android,C=US"
   ```
3. Build and test:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ./gradlew :app:assembleDebug
   ```
4. Locate the output APK at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Project Structure

```text
app/src/main/
├── assets/
│   └── medidesk_catalog.dbz       # Compressed, merged & indexed 77k+ medicine SQLite catalog
├── java/com/example/
│   ├── MainActivity.kt
│   ├── data/
│   │   ├── local/                 # OfflineCatalogDatabase (with live-sync columns), Room DB, DAO, DataStore
│   │   ├── model/                 # Domain, Multi-Provider AI & Backup JSON models
│   │   ├── remote/                # LiveMedicineCatalogClient (MedEx BD), OpenRouterClient (multi-provider AI), AppUpdaterClient, ApkUpdateManager
│   │   └── repository/            # Offline-first + live-sync repository
│   └── ui/
│       ├── MediDeskApp.kt         # Adaptive root shell, sidebar, SAF backup launchers
│       ├── components/            # CommonComponents, SearchSection, CompanyBrowseSection, DetailView, AiChatbotScreen, AboutDeveloperSection, SettingsDialog
│       ├── i18n/                  # English & Bengali strings + medicine localizer
│       ├── theme/                 # Deep Pine, Mint, Coral, Saffron & Pure-Black Dark Material 3 palette & fonts
│       ├── util/                  # MedicinePriceFormatter (unit & NxM multi-pack pricing)
│       └── viewmodel/             # MediDeskViewModel (StateFlow MVVM)
└── res/                           # Adaptive icon, fonts, EN/BN strings & themes
docs/
└── screenshots/                   # README UI preview screenshots
.github/
├── workflows/build-apk.yml        # Versioned GitHub Actions APK build & release workflow
└── ISSUE_TEMPLATE/                # Bug report & medicine correction templates
```

---

## Changelog

See [CHANGELOG.md](CHANGELOG.md) for the complete version history.

## Data Sources & Attribution

The bundled offline catalog merges and deduplicates the following public pharmaceutical datasets, supplemented by optional on-demand live lookups:

1. **[MedEx Bangladesh](https://medex.com.bd/)** — Live online pricing, multi-pack info, monographs, and equivalent brand refreshes.
2. **[Mahadih534/all-Bangladeshi-medicines](https://huggingface.co/datasets/Mahadih534/all-Bangladeshi-medicines)** — MedEx brand, dosage, strength, manufacturer, and unit price dataset.
3. **[sabsar42/Bangladesh-Medicine-Data-Analysis](https://github.com/sabsar42/Bangladesh-Medicine-Data-Analysis)** — DGDA allopathic human medicine registry including DAR numbers and retail prices.
4. **[WSAyan/medicinedb](https://github.com/WSAyan/medicinedb)** (MIT License) — Structured medicine database with generic monographs (indications, dosing, precautions, contraindications, side effects, pregnancy category, therapeutic classes).

---

## Contributing

Contributions—especially verified medicine corrections or UI/translation improvements—are welcome! See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Released under the [MIT License](LICENSE).
