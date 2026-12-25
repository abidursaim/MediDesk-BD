# MediDesk

A fast, clean, responsive **Android pharmacy counter medicine lookup & generic alternative finder** inspired by **DIMS**, powered by an indexed 51,145-brand offline catalog and optional gated OpenRouter AI.

> **Disclaimer:** For pharmacy reference only. Always verify generic name, strength, dosage form, MRP, and prescription details before dispensing.

---

## Features

### 1. Built-In Offline Medicine Database (51,145+ Brands)
- Works **immediately on first launch** with zero internet connection or API key required.
- Bundles an indexed, read-only SQLite catalog (`app/src/main/assets/medidesk_catalog.db`, ~3.5 MB compressed inside the APK):
  - **51,145 deduplicated human allopathic brands**
  - **2,688 generic ingredient groups**
  - **526 pharmaceutical manufacturers**
  - **38,800 brands** linked with clinical indications, adult/pediatric dosing, pregnancy category, side effects, and contraindications
  - **40,689 brands** with retail unit prices (`৳`, shown by default and toggleable in Settings)
  - **31,512 brands** with official **DGDA DAR** registration numbers
- Includes a one-tap **Update DB** action directly on the starting **Dashboard** header as well as auto-sync settings.

### 2. Clear Dashboard & Tailored Brand / Generic / Company Lookup
- **Big-Button Starting Dashboard:** Clean counter action buttons for **Brand Name Search**, **Generic Name Search**, and **Company Search**, plus visible **Search via AI** and **AI Chatbot** options that unlock as soon as an OpenRouter API key is added.
- **Brand Search Display:** Shows **Brand Name** large first, followed by **Generic Name** directly beneath, then brief indications, adult/pediatric dosage, safety notes, and a sticky filterable **Alternative Brands** list with **"Show more"** pagination where clicking any alternative opens that brand's detail page.
- **Generic Search Display:** Shows **Generic Name** large with **only the Medicine List** underneath for rapid generic-to-brand counter dispensing.
- **Company Search & Catalog Browser:** Search across 512 active pharmaceutical manufacturers (from 526 registered companies), view total medicine & generic counts, and browse a selected company's full catalog with live text filtering, dosage-form filter chips, **A–Z Brand / By Generic** sorting, and pagination.

### 3. Gated OpenRouter AI Integration (Client-Side BYOK)
- No hardcoded API keys. Enter your own **OpenRouter API key** inside **Settings** (stored locally on-device via Android DataStore).
- **Visible Until Configured, Ready When Needed:** **Search via AI**, **AI Chatbot**, the **Search via AI** mode chip, AI model controls, and **AI Refresh** remain clearly visible in the UI in a locked/disabled state until an OpenRouter API key is provided.
- **Refined Searchable Model Selector:** Search models live by name, provider, or ID, filter across **All**, **Recommended**, and **Free** tabs, sync live presets from OpenRouter (`Update AI Models`), or pick a custom OpenRouter model ID.
- **Guided Structured AI Responses (`response_format: { type: "json_object" }`):**
  - *Disease & General Queries (Search via AI & AI Chatbot):* Automatically responds in exact order with clean multi-line wrapping:
    1. **Normal Medicine Usage with Common Brands**
    2. **Intense / Strong Medicines**
    3. **Brief Dosage Guide**
  - *Brand / Generic Queries:* Returns **Medicine List**, **Medicine Reasons Brief**, and **Brief Dosage**.
- Supports optional **Web Search Grounding** (`plugins: [{ id: "web" }]`), generating AI responses in **English** or **Bengali (`বাংলা`)**, and typed error banners for `401/403`, `402`, `429`, network, and parse errors.

### 4. Auto Updates, Local Cache & Counter Preferences
- **Auto App Update Check:** Checks versioned GitHub Releases (`v*`) for newer `.apk` builds and surfaces a one-tap download banner.
- **Auto Database Sync:** Safely validates (`SQLite format 3` + `PRAGMA quick_check`) and swaps updated SQLite medicine catalogs when published.
- **Counter Preferences & Info:** Customize **Counter Text Size** (`Compact`, `Standard`, `Large`), toggle **Approx. MRP (`৳`)** (on by default), toggle **Clinical Safety Notes**, enable/disable **Recent Lookup History**, **Export / Import `.json` Backups** via Android's Storage Access Framework, view the **About & Developer** section (in Dashboard & Settings), and permanently dismiss the one-time bottom pharmacy reference disclaimer via its top-right `✕` button.

### 5. Bilingual & Calm Counter UI
- Full **English & Bengali (`বাংলা`)** interface with a one-tap top-bar toggle and Settings picker.
- Built with **Kotlin**, **Jetpack Compose**, and **Material Design 3**.
- Custom botanical apothecary logo (`#12362F` backdrop) and matching **Deep Pine, Mint, Coral, Saffron & Warm Ivory** light palette with **Pure Black (`#000000`)** dark mode (`System / Light / Dark` picker in Settings).
- Custom bundled Google Fonts: **Plus Jakarta Sans**, **Inter**, **JetBrains Mono**, and **Noto Sans Bengali**.
- Edge-to-edge adaptive layout for Android phones, foldables, and tablets.

---

## Building Versioned APKs via GitHub Actions

This repository includes an automated workflow at [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml) modeled for versioned APK artifacts and GitHub Releases.

### Automatic Versioned Releases & Artifacts (No Secrets Required)
1. Update `versionCode` and `versionName` in `app/build.gradle.kts` (currently `versionCode = 6`, `versionName = "1.6.0"`).
2. Push to `main` / `master` or trigger **Actions → Build & Release MediDesk APK → Run workflow**.
3. The workflow builds the APK, runs unit & Robolectric tests, renames outputs to **`MediDesk-v<version>.apk`** (and **`MediDesk-v<version>-release.apk`** when release signing secrets are set) alongside `SHA256SUMS.txt`, uploads the workflow artifact, and publishes the versioned **`v<version>` GitHub Release**.
4. Pull Requests build, test, and upload artifacts without modifying Releases.

> **Note:** The repository includes `debug.keystore.base64` so CI signs debug APKs with the same persistent certificate across builds (preventing package-conflict errors during updates). If `debug.keystore.base64` is absent, the workflow falls back to generating a temporary keystore.

### Signed Release APK & Tag Releases (Optional)
To generate a signed release APK on `v*` tag pushes, branch pushes, or manual runs, add these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for the `upload` alias |

Push a matching version tag to publish a versioned GitHub Release directly:
```bash
git tag v1.6.0
git push origin v1.6.0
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
3. Build the debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
4. Locate the output APK at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Project Structure

```text
app/src/main/
├── assets/
│   └── medidesk_catalog.db        # Merged & indexed 51k medicine SQLite catalog
├── java/com/example/
│   ├── MainActivity.kt
│   ├── data/
│   │   ├── local/                 # OfflineCatalogDatabase, Room DB, DAO, DataStore
│   │   ├── model/                 # Domain, OpenRouter & Backup JSON models
│   │   ├── remote/                # OpenRouter & AppUpdater OkHttp/Moshi clients
│   │   └── repository/            # Offline-first repository
│   └── ui/
│       ├── MediDeskApp.kt         # Adaptive root shell, sidebar, SAF backup launchers
│       ├── components/            # CommonComponents, SearchSection, CompanyBrowseSection, DetailView, AiChatbotScreen, AboutDeveloperSection, SettingsDialog
│       ├── i18n/                  # English & Bengali strings + medicine localizer
│       ├── theme/                 # Deep Pine, Mint, Coral, Saffron & Pure-Black Dark Material 3 palette & fonts
│       └── viewmodel/             # MediDeskViewModel (StateFlow MVVM)
└── res/                           # Adaptive icon, fonts, EN/BN strings & themes
.github/
├── workflows/build-apk.yml        # Versioned GitHub Actions APK build & release workflow
└── ISSUE_TEMPLATE/                # Bug report & medicine correction templates
```

---

## Data Sources & Attribution

The bundled offline catalog merges and deduplicates the following public pharmaceutical datasets:

1. **[Mahadih534/all-Bangladeshi-medicines](https://huggingface.co/datasets/Mahadih534/all-Bangladeshi-medicines)** — MedEx brand, dosage, strength, manufacturer, and unit price dataset.
2. **[sabsar42/Bangladesh-Medicine-Data-Analysis](https://github.com/sabsar42/Bangladesh-Medicine-Data-Analysis)** — DGDA allopathic human medicine registry including DAR numbers and retail prices.
3. **[WSAyan/medicinedb](https://github.com/WSAyan/medicinedb)** (MIT License) — Structured medicine database with generic monographs (indications, dosing, precautions, contraindications, side effects, pregnancy category, therapeutic classes).

---

## Contributing

Contributions—especially verified medicine corrections or UI/translation improvements—are welcome! See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Released under the [MIT License](LICENSE).
