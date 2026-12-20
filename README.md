# MediDesk BD

A fast, clean, responsive **Android pharmacy counter medicine lookup & generic alternative finder** inspired by **DIMS**, tailored for the Bangladeshi pharmaceutical market.

> **Disclaimer:** For pharmacy reference only. Always verify generic name, strength, dosage form, MRP, and prescription details before dispensing.

---

## Features

### 1. Vast Built-In Offline BD Medicine Database (DIMS-Style)
- Works **immediately on first launch** with zero internet connection or API key required.
- Bundles an indexed, read-only SQLite catalog (`app/src/main/assets/medidesk_catalog.db`, ~3.5 MB compressed inside the APK) merging three major public Bangladeshi pharmaceutical datasets:
  - **51,145 deduplicated Bangladeshi human allopathic brands**
  - **2,688 generic ingredient groups**
  - **526 pharmaceutical manufacturers**
  - **38,800 brands** linked with clinical indications, adult/pediatric dosing, pregnancy category, side effects, and contraindications
  - **40,689 brands** with retail unit prices (`৳`)
  - **31,512 brands** with official **DGDA DAR** registration numbers
- Instant offline lookup matches **brand names** (`Brand Name Search`) and **generic names** (`Generic Name Search`) right from a clear big-button starting dashboard.

### 2. Clear Dashboard & Two-Step Lookup Workflow
- **Focused Starting Dashboard:** Big, counter-friendly action buttons for **Brand Name Search** and **Generic Name Search**, plus quick access to pinned **Bookmarks** and **Recent Lookups**.
- **Step 1 — Smart Medicine & Strength Finder:** Debounced offline search returning available strengths and dosage forms in Bangladesh (e.g., *Monas 10 mg Tablet*, *5 mg Chewable*, *4 mg Chewable*, *4 mg Pediatric Granules*).
- **Step 2 — Detailed Medicine Dashboard** in fixed counter-friendly order:
  1. **Generic / Main Group Hero Header** (active generic, strength, dosage form, therapeutic class, DGDA DAR pill when available, source badge, bookmark pin, *Refresh from AI*).
  2. **Alternative Brands in Bangladesh** (equivalent brands with exact generic + strength, pharma company, **Approx. MRP** in ৳, DAR number, and inline brand/company filter).
  3. **What It Is Needed For** (concise plain-language medical indications).
  4. **Brief Dosage Guide** (side-by-side **Adult Dose** & **Child / Pediatric Dose** cards with explicit amber caution warning when pediatric dosing is unavailable or not recommended).
  5. **Safety Notes** (pregnancy category, contraindications, and side effects when available in the offline monograph).

### 3. Gated OpenRouter AI Integration (Client-Side BYOK)
- No hardcoded API keys. Enter your own **OpenRouter API key** inside **Settings** (stored locally on-device via Android DataStore).
- **AI options unlock only after configuring your API key:** **Search via AI** and **AI Chatbot** dashboard buttons, the **Search via AI** mode chip, AI model settings, and **AI Refresh** actions stay hidden until an OpenRouter key is added.
- **Guided Structured AI Responses (`response_format: { type: "json_object" }`):**
  - *Specific Disease Queries:* Automatically returns **1. Medicine List** followed by **2. Dosage Guide**.
  - *Brand / Generic Queries:* Automatically returns **1. Medicine List**, **2. Medicine Reasons Brief**, and **3. Dosage Guide**.
- **Live OpenRouter Model Sync:** Sync available model presets directly from OpenRouter (`Update AI Models` + optional 24h auto-refresh) or enter a custom OpenRouter model ID, with optional **Web Search Grounding** (`plugins: [{ id: "web" }]`).
- Supports generating AI responses in **English** or **Bengali (`বাংলা`)** based on the selected app language, with typed error banners for `401/403`, `402`, `429`, network, and parse errors.

### 4. Auto Updates, Local Cache & Counter Preferences
- **Auto App Update Check:** Checks GitHub Releases for newer `.apk` builds and surfaces a one-tap download banner.
- **Auto Database Sync:** Safely validates (`SQLite format 3` + `PRAGMA quick_check`) and swaps updated SQLite medicine catalogs when published.
- **Counter Preferences:** Customize **Counter Text Size** (`Compact`, `Standard`, `Large`), toggle **Approx. MRP**, toggle **Clinical Safety Notes**, enable/disable **Recent Lookup History**, and **Export / Import `.json` Backups** via Android's Storage Access Framework.

### 5. Bilingual & Calm Counter UI
- Full **English & Bengali (`বাংলা`)** interface with a one-tap top-bar toggle and Settings picker.
- Built with **Kotlin**, **Jetpack Compose**, and **Material Design 3**.
- Custom **Warm Porcelain & Deep Forest Emerald** light palette and calm charcoal dark mode with quick top-bar toggle and `System / Light / Dark` picker in Settings.
- Custom bundled Google Fonts: **Plus Jakarta Sans**, **Inter**, **JetBrains Mono**, and **Noto Sans Bengali**.
- Edge-to-edge adaptive layout for Android phones, foldables, and tablets.

---

## Building the APK via GitHub Actions

This repository includes an automated workflow at [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).

### Automatic GitHub Releases & Artifacts (No Secrets Required)
1. Push to `main` / `master` or trigger **Actions → Build MediDesk BD APK → Run workflow**.
2. The workflow builds the APK, runs unit tests, uploads the **`MediDesk-BD-APKs`** workflow artifact, and automatically creates/updates the **`latest` GitHub Release** with **`MediDesk-BD-latest-debug.apk`** attached (and **`MediDesk-BD-latest-release.apk`** when release signing secrets are configured).
3. Pull Requests build, test, and upload artifacts without modifying Releases.

> **Note:** The CI workflow automatically generates a temporary `debug.keystore` if one is not present in the repo, because `debug.keystore` is gitignored.

### Signed Release APK & Versioned GitHub Release (Optional)
To generate a signed release APK on `v*` tag pushes, branch pushes, or manual runs, add these repository secrets under **Settings → Secrets and variables → Actions**:

| Secret Name | Description |
| :--- | :--- |
| `RELEASE_KEYSTORE_BASE64` | Base64-encoded `.jks` upload keystore (`base64 -w 0 my-upload-key.jks`) |
| `STORE_PASSWORD` | Keystore password |
| `KEY_PASSWORD` | Key password for the `upload` alias |

Push a version tag to publish a versioned GitHub Release with attached APKs:
```bash
git tag v1.1.0
git push origin v1.1.0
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
   gradle :app:assembleDebug
   # or ./gradlew :app:assembleDebug if wrapper scripts are present
   ```
4. Locate the output APK at `app/build/outputs/apk/debug/app-debug.apk`.

---

## Project Structure

```text
app/src/main/
├── assets/
│   └── medidesk_catalog.db        # Merged & indexed 51k BD medicine SQLite catalog
├── java/com/example/
│   ├── MainActivity.kt
│   ├── data/
│   │   ├── local/                 # OfflineCatalogDatabase, Room DB, DAO, DataStore
│   │   ├── model/                 # Domain, OpenRouter & Backup JSON models
│   │   ├── remote/                # OpenRouter OkHttp/Moshi BYOK client
│   │   └── repository/            # Offline-first repository
│   └── ui/
│       ├── MediDeskApp.kt         # Adaptive root shell, sidebar, SAF backup launchers
│       ├── components/            # TopBar, SearchSection, DetailView, SettingsDialog
│       ├── i18n/                  # English & Bengali strings + medicine localizer
│       ├── theme/                 # Warm Porcelain & Emerald Material 3 palette & fonts
│       └── viewmodel/             # MediDeskViewModel (StateFlow MVVM)
└── res/                           # Adaptive icon, fonts, EN/BN strings & themes
.github/
├── workflows/build-apk.yml        # GitHub Actions APK build & release workflow
└── ISSUE_TEMPLATE/                # Bug report & medicine correction templates
```

---

## Data Sources & Attribution

The bundled offline catalog merges and deduplicates the following public Bangladeshi pharmaceutical datasets:

1. **[Mahadih534/all-Bangladeshi-medicines](https://huggingface.co/datasets/Mahadih534/all-Bangladeshi-medicines)** — MedEx brand, dosage, strength, manufacturer, and unit price dataset.
2. **[sabsar42/Bangladesh-Medicine-Data-Analysis](https://github.com/sabsar42/Bangladesh-Medicine-Data-Analysis)** — DGDA allopathic human medicine registry including DAR numbers and retail prices.
3. **[WSAyan/medicinedb](https://github.com/WSAyan/medicinedb)** (MIT License) — Structured Bangladeshi medicine database with generic monographs (indications, dosing, precautions, contraindications, side effects, pregnancy category, therapeutic classes).

---

## Contributing

Contributions—especially verified Bangladeshi medicine corrections or UI/translation improvements—are welcome! See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Released under the [MIT License](LICENSE).
