# Changelog

All notable changes to **MediDesk** are documented in this file.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [1.9.1] - 2026-12-27

### Added
- **Compressed Offline Catalog Asset (`CATALOG_VERSION = 5`, `medidesk_catalog.dbz`)**: Packaged the verified 77,307-brand (`70,989` priced, `65,197` live-linked) catalog in an `8.10 MB` gzip stream unpacked on first open, preserving the full dataset across GitHub sync and CI builds.
- **CI Unit Test Gate & Auto-Incrementing `versionCode`**: Added `:app:testDebugUnitTest` to `.github/workflows/build-apk.yml`, Google Maven Central mirror configuration for offline/reliable Robolectric dependency resolution, and `GITHUB_RUN_NUMBER`-based `versionCode` progression (`10 + run_number`).

### Fixed
- **Alternative Brand Company Names Vanishing After Refresh**: Fixed `MedExHtmlParser.parseAlternateBrandsPage` to parse MedEx's mobile 1-`<td>` `.data-row` layout (`data-row-company`, `inline-dosage-form`, `data-row-strength`, `packages-wrapper`) in addition to the 5-column desktop table, and added `MediDeskRepository.mergeAlternativesPreservingCompanies` so refreshing via MedEx, Arogga v3, MedEasy, OpenRouter Web Search, or AI Refresh preserves all alternative brands and manufacturer names without overwriting them with blank/`"Unknown"` values.
- **UI & Updater Polish**: Enabled 2-line wrapping on alternative brand subtitles for long company names, expanded `file_paths.xml` (`external-files-path` + `cache-path`), updated `.gitignore` for `keystore_base64.txt`, and cleared remaining Kotlin deprecation warnings.

### Changed
- **Version Bump**: Incremented version to `1.9.1` (base `versionCode = 10`).

## [1.9.0] - 2026-12-27

### Added
- **77,307-Brand Multi-Source Offline Catalog (`CATALOG_VERSION = 4`)**: Enriched `app/src/main/assets/medidesk_catalog.db` (33.97 MB, verified `PRAGMA quick_check = ok`) using smart offline DGDA fuzzy linking and the **Arogga BD v3 JSON API**:
  - **77,307 total brands** (+16,660 new Arogga entries), **3,761 generics**, **831 companies**, and **1,003 herbal brands**
  - **65,197 live-linked brands (84.3%)**: **38,545** MedEx BD, **23,168** Arogga BD v3 API, and **3,484** MedEasy BD (up from 29,192 / 48.1%)
  - **70,989 priced brands (91.8%)** and **67,738 pack-info entries** (up from 50,605 priced)
- **Arogga BD v3 Live API Integration**: Added `AroggaV3ApiParser`, direct `_product_id` JSON fast path (~120ms), Bengali medicine name metadata, and selectable **Arogga BD API** source inside `MultiSourceCatalogUpdater`.
- **Dedicated Responsive Search Pages**: Split **Brand Search**, **Generic Search**, **Company Search**, and **AI Search** into separate, focused pages (`DedicatedSearchPages.kt`) with tailored top bars, clean back navigation, and responsive 1-column/2-column grids on phones, foldables, and tablets.

### Changed
- **Stronger Per-Medicine Live Refresh**: Upgraded `LiveMedicineCatalogClient` with smart DGDA brand/strength normalization (unit conversions like `1 g == 1000 mg`, `0.9% == 9 mg/ml`, sorted combo strengths, generic safety guard), multi-source cascade (**Arogga v3 API → MedEx BD → MedEasy BD → Arogga JSON-LD**), and automatic cross-source price enrichment when a MedEx/MedEasy monograph has no price.
- **Version Bump**: Incremented version to `1.9.0` (`versionCode = 9`).

## [1.8.0] - 2026-12-27

### Added
- **Expanded Multi-Source Offline Catalog (60,647 Brands)**: Enriched `app/src/main/assets/medidesk_catalog.db` (`CATALOG_VERSION = 2`, 25.78 MB uncompressed, verified `PRAGMA quick_check = ok`) across **DGDA**, **MedEx BD Allopathic**, **MedEx BD Herbal**, **WSAyan**, and **MedEasy BD OTC/Rx**:
  - **60,647 brands** (+9,502 new), including **1,003 herbal brands**
  - **3,317 generics** (**2,716** with indications, **2,697** with dosage) and **558 companies**
  - **50,605 priced brands** (10,234 prices updated/filled), **41,231 pack info**, and **31,512 DGDA DAR**
  - **29,192 brands** pre-linked with direct live HTTPS `source_url` entries
- **MedEasy BD & Arogga BD Live Parsers**: Added `MedEasyJsonParser` (`__NEXT_DATA__` structured pricing & full monographs) and `AroggaJsonLdParser` (`schema.org/Product` JSON-LD retail prices) alongside enhanced `MedExHtmlParser` (`data-price` attribute fallback, `brand-card` and generic-index parsers, HTTPS URL normalization).
- **Selectable Full-Database Updater**: Added `MultiSourceCatalogUpdater` and a Settings UI card allowing users to choose **MedEx Allopathic**, **MedEx Herbal**, **MedEasy OTC/Rx**, and **Remote JSON**, with live progress, **Pause / Resume**, **Cancel**, and protection for manually verified prices.
- **Database Verification Coverage Metrics**: Added **Live Links** (`sourceUrlLinkedCount`) and **Herbal** (`herbalBrandsCount`) pills to the Verified Database card in Settings.

### Changed
- **Direct Single-Request Live Refresh**: `MediDeskRepository.refreshLiveMedicineOnline` now resolves pre-linked `source_url` values from `OfflineCatalogDatabase` before falling back to search queries, MedEasy slug lookup, and Arogga retail price lookup—eliminating search failures across tens of thousands of brands.
- **Thread-Safe Asset Extraction**: Switched `OfflineCatalogDatabase` locking to a shared companion `Mutex`, bumped `CATALOG_VERSION = 2`, used `NO_LOCALIZED_COLLATORS` on read-only opens, and added safe copy fallback when replacing the catalog file.
- **Version Bump**: Incremented version to `1.8.0` (`versionCode = 8`).

## [1.7.0] - 2026-12-26

### Added
- **Live Online Medicine Data Updates (MedEx BD)**: Added a dedicated `LiveMedicineCatalogClient` and `MedExHtmlParser` to pull up-to-date retail unit prices, multi-pack pricing (including `NxM` notation such as `(3 x 10: ৳ 576.00)` for `Xyflo 10 mg Tablet` at `৳ 19.20/pc`), manufacturer details, DGDA DAR, generic monographs, mode of action, drug interactions, precautions, overdose effects, storage conditions, and equivalent alternate brands directly from `medex.com.bd` without requiring an AI key.
- **On-Demand & Batch Live Sync**: Added a live refresh button on every medicine detail page (`MedEx Live` badge, last-updated online timestamp, and clickable `https://` source link), live online search fallback when a brand is not found in the local catalog, and integrated live catalog syncing into **Update DB** while preserving saved bookmarks.
- **Multi-Provider AI Support**: Expanded AI configuration beyond OpenRouter to support **OpenRouter**, **Google Gemini**, **OpenAI**, and **Anthropic Claude**, with a segmented provider selector, per-provider saved API keys, per-provider model presets and live model syncing, custom model IDs, and web grounding support for OpenRouter and Gemini.
- **Live-Synced Catalog Badge & Provider Header**: Added a live-updated brand count status pill next to the offline catalog count and displayed the active AI provider name alongside the model ID in **AI Chatbot**.

### Changed
- **Expanded Detail & Pricing Formatting**: Updated `OfflineCatalogDatabase` to open with writable fallback and automatically add live-sync monograph columns (`last_online_updated_at`, `source_url`, `overdose_effects`, `storage_conditions`), updated `MedicinePriceFormatter` to parse `NxM` multi-pack strings, and refined `DetailView` to display manufacturer, mode of action, drug interactions, precautions, overdose effects, storage conditions, and source attribution.
- **Version Bump & Documentation**: Incremented version to `1.7.0` (`versionCode = 7`), added UI screenshots under `docs/screenshots/`, and updated `README.md` with current features and release info.
- **Provider-Specific API Handling**: Updated `OpenRouterClient` request builders and text extractors for Gemini (`google_search` grounding compatibility), OpenAI (omitting `temperature` for `o1`/`o3`/`o4` reasoning models), and Claude (merging adjacent same-role turns and setting `system` / `max_tokens`), with bilingual EN/BN strings for all new controls and status messages.

### Fixed
- **Room Cache Shadowing Fresh Live Data**: Updated detail selection so newly live-synced catalog records take precedence over older cached Room entries while preserving `isBookmarked`.

## [1.6.0] - 2026-12-24

### Added
- **Company Search & Catalog Browser**: Added a dedicated **Company Search** option on the Dashboard and search mode bar to search across pharmaceutical companies in the offline catalog, view each company's medicine & generic counts, and browse its full inventory with brand/generic/strength search, dosage-form filter chips, **A–Z Brand / By Generic** sorting, and pagination.

### Changed
- **Botanical Apothecary Logo & Theme**: Integrated the botanical apothecary emblem (`#12362F`) across the top bar, Settings, About section, and adaptive launcher icon, and updated the Material 3 theme to a matching **Deep Pine, Mint, Coral, Saffron & Warm Ivory** light palette with **Pure Black (`#000000`)** dark mode (`System` remains default).
- **Package ID & APK Release Naming**: Configured `applicationId = "com.abidursaim.medideskbd"`, removed unused template build plugins/comments, and updated CI release packaging to output `MediDesk-v<version>.apk` alongside `MediDesk-v<version>-release.apk` when signing secrets are present.

## [1.5.0] - 2026-12-20

### Added
- **Clickable Alternative Medicines Navigation**: Tapping any alternative brand inside a Brand Search detail sheet now redirects directly to that alternative medicine's detail page, with Back returning to the previously viewed brand.
- **Sticky Alternative Filter & "Show More" Pagination**: Converted the medicine detail view to a sticky-header `LazyColumn` so the brand/company filter bar stays pinned while scrolling, displaying 10 alternatives initially with incremental **Show more**, **Show all**, and **Show less** controls.
- **Searchable AI Model Selector**: Upgraded the OpenRouter model picker in Settings with live search by model name/provider/ID, **All / Recommended / Free** filter tabs, a curated 12-model preset list, extended live model sync, and custom model ID fallback.

### Changed
- **Visible-But-Disabled AI Options Before Key Setup**: **Search via AI**, **AI Chatbot**, the AI search chip, AI refresh actions, and Settings AI model/grounding controls now remain visible in a locked/disabled state until an OpenRouter API key is added.

### Fixed
- **AI Search Medicine List Wrapping**: Refactored guided medicine result cards into a vertical multi-line layout with `FlowRow` badges so medicine names, strengths, manufacturers, prices (`৳`), and role notes wrap cleanly without cramped horizontal squeezing.
- **Keyboard White Layer Overlay**: Configured `adjustResize` and unified `WindowInsets` (`navigationBars.union(ime)`) while hiding the bottom disclaimer bar during active IME typing to prevent a white bar from covering the area above the soft keyboard.

## [1.4.0] - 2026-12-20

### Added
- **One-Time Dismissible Footer Disclaimer**: Added a top-right circular close (`✕`) button on the bottom `"For pharmacy reference only..."` footer banner, persisted via DataStore (`disclaimer_dismissed`) so once dismissed it stays hidden across all screens and future launches.
- **About & Developer Section**: Added an **About** quick button on the Dashboard and an **About & Developer** card inside Settings showing version/build details, dataset attribution, and clickable contact/GitHub links.

### Fixed
- **Remote Catalog Swap Resilience & Navigation**: Added a cross-directory file-copy fallback when installing validated remote SQLite catalogs and aligned Dashboard sub-search Back navigation handling.

## [1.3.0] - 2026-12-20

### Changed
- **Renamed App to `MediDesk`** (removed `"BD"` from the app launcher name, UI labels, backup export filename, and release workflow).
- **Versioned APK Naming & Release Pipeline**: Configured Gradle `archivesName = "MediDesk"` and updated `.github/workflows/build-apk.yml` to output `MediDesk-v<version>-debug.apk` / `MediDesk-v<version>-release.apk` with `SHA256SUMS.txt` and publish versioned `v<version>` GitHub Releases.
- **3-Step Guided AI Ordering (Search via AI & AI Chatbot)**: Updated OpenRouter prompts and result cards to strictly return **1. Normal Medicine Usage (Common Brands) -> 2. Intense Medicines -> 3. Brief Dosage** for disease and general queries.
- **Distinct Brand vs. Generic Display**:
  - **Brand Search**: Displays large **Brand Name** first with **Generic Name** directly beneath across search rows and detail hero headers.
  - **Generic Search**: Displays large **Generic Name** with **only the Medicine List** cleanly grouped underneath.
- **Dashboard Quick DB Update & Default Price Tags**: Added a one-tap **Update DB** pill on the Dashboard header alongside the offline catalog pill and kept `৳` price tags enabled by default with a Settings toggle.

## [1.2.0] - 2026-12-19

### Added
- **Clear Big-Button Starting Dashboard**: Removed the bulky home medicine index list in favor of big counter action buttons for **Brand Name Search** and **Generic Name Search**, plus **Search via AI** and **AI Chatbot** unlocked only after adding an OpenRouter API key.
- **Guided AI Search & Multi-Turn AI Chatbot**: Structured OpenRouter JSON output automatically formats *Disease* queries as **1. Medicine List -> 2. Dosage Guide**, and *Brand/Generic* queries as **1. Medicine List -> 2. Medicine Reasons Brief -> 3. Dosage Guide**, with clickable medicine cards to open full counter sheets.
- **Auto App, Database & AI Updates + Counter Preferences**: Added GitHub Releases APK update checks (`AppUpdaterClient`), validated SQLite catalog manifest sync (`PRAGMA quick_check` + atomic swap), live OpenRouter `/api/v1/models` sync, **Counter Text Size** (`Compact` / `Standard` / `Large`), and toggles for prices, safety notes, and search history.

## [1.1.0] - 2026-12-19

### Added
- **Vast Offline Bangladeshi Medicine Database (`assets/medidesk_catalog.db`)**:
  - Merged and deduplicated 3 public datasets into an indexed read-only SQLite database (~12.4 MB uncompressed, ~3.5 MB compressed in APK): **51,145 human allopathic brands**, **2,688 generic groups**, and **526 manufacturers**.
  - **38,800 brands** linked with clinical indications, adult/pediatric dosing, pregnancy category, side effects, and contraindications.
  - **40,689 brands** with retail unit prices (`৳`) and **31,512 brands** with official **DGDA DAR** registration numbers.
  - Live database stats bar and paginated directory browsing (`Load more medicines`).
  - Added **DGDA DAR** pill in the detail hero header and a **Safety Notes** card (pregnancy category, contraindications, side effects).
- **Full Bilingual Support (English & Bengali / `বাংলা`)**:
  - One-tap language toggle in the top bar and Settings selector.
  - Bundled `Noto Sans Bengali` font locally and added Bengali string localization for UI labels, dosage forms, therapeutic classes, prices, and OpenRouter AI prompt responses.

### Changed
- **UI & Palette Redesign**: Switched to a calmer **Warm Porcelain & Deep Forest Emerald** light palette and soft charcoal dark mode with simplified card spacing and hierarchy.
- Replaced the initial 31-entry `dims_bd_seed.json` seed with `OfflineCatalogDatabase.kt` reading `medidesk_catalog.db` directly.

## [1.0.0] - 2026-12-19

### Added
- **Initial Android Application (`MediDesk BD`)** built with Kotlin, Jetpack Compose, and Material Design 3.
- **Built-in Offline BD Medicine Index (`assets/dims_bd_seed.json`)**:
  - 31 pre-bundled Bangladeshi medicine variants across 20+ essential generics (PPI, Fever & Pain, Allergy, Antibiotics, Asthma, Heart & BP, Diabetes, ORS/GI).
  - Auto-seeded into Room on first launch with **no API key or internet required**.
  - Deep offline search covering primary brand names, generic names, therapeutic classes, alternative BD brand names, and manufacturers.
  - DIMS-style offline index directory with **Therapeutic Class filter chips** and **By Brand / By Generic** sort toggle.
  - **Restore Offline Index** action inside Settings.
- **Two-Step Counter Lookup Workflow**:
  - Step 1: Prominent debounced search bar returning available strengths and dosage forms with quick example chips.
  - Step 2: Fixed-order clinical dashboard (Generic Hero Header, Equivalent Alternative Brands in Bangladesh with Approx. MRP in ৳ and inline filter, Short Uses Brief, Adult & Child/Pediatric Dosage cards with caution states).
- **Client-Side BYOK OpenRouter Integration**:
  - User-supplied API key stored locally via Android DataStore (no hardcoded keys).
  - Quick model presets (`openrouter/auto`, `google/gemini-2.5-flash`, `deepseek/deepseek-chat`) plus custom model ID input.
  - Optional **Web Search Grounding** toggle (`plugins: [{ id: "web" }]`).
  - Strict DGDA Bangladesh JSON prompt with defensive code-fence stripping and typed error banners (`401/403`, `402`, `429`, network, parse errors).
- **Local Cache, History & Backup**:
  - Room database caching for both variant queries and full medicine records.
  - Pinned **Bookmarks** and **Recent Lookups** (quick-access strip on phones, persistent sidebar on tablets).
  - Zero-permission `.json` **Export / Import Backup** via Android Storage Access Framework.
- **UI & Polish**:
  - Custom adaptive pill-shield launcher icon.
  - Bundled local Google Fonts (`Plus Jakarta Sans`, `Inter`, `JetBrains Mono`).
  - Light, Dark, and System theme modes with quick top-bar toggle.
  - Persistent pharmacy reference disclaimer footer.
- **GitHub CI/CD & Documentation**:
  - Added `.github/workflows/build-apk.yml` to build Debug APKs automatically, run unit tests, support optional signed Release APKs via repository secrets, and publish GitHub Releases on `v*` tags.
  - Added `README.md`, `CHANGELOG.md`, `CONTRIBUTING.md`, `LICENSE`, and GitHub issue templates.
