# Contributing to MediDesk

Thank you for helping keep **MediDesk** accurate and useful for Bangladeshi pharmacies!

## Contributing Offline Medicine Data

The bundled compressed offline database lives at:
`app/src/main/assets/medidesk_catalog.dbz`

It is built by merging and deduplicating public Bangladeshi datasets:
- `Mahadih534/all-Bangladeshi-medicines` (MedEx)
- `sabsar42/Bangladesh-Medicine-Data-Analysis` (DGDA Human Allopathic)
- `WSAyan/medicinedb` (MIT License, clinical monographs)
- Arogga BD v3 API & MedEasy BD OTC/Rx listings

### Clinical Accuracy Rules
1. **Only real DGDA-registered Bangladeshi brands** and verified generic mappings. Never invent placeholder or fictional brand names.
2. **Double-check manufacturer names** (e.g., *Square Pharmaceuticals PLC*, *Beximco Pharmaceuticals Ltd.*, *Incepta Pharmaceuticals Ltd.*, *Renata Limited*, *ACME Laboratories Ltd.*, *Opsonin Pharma Ltd.*, *Healthcare Pharmaceuticals Ltd.*, *Eskayef (SK+F)*, *Aristopharma Ltd.*).
3. **Verify prices & DAR numbers** against current DGDA / MedEx listings whenever reporting corrections.
4. **Pediatric safety first:** Always flag generics or strengths that are not recommended for routine pediatric use.
5. **Attribution:** Preserve dataset attribution in `README.md` when adding or swapping upstream sources.

## Pull Request Checklist
- [ ] Code follows Kotlin & Jetpack Compose Material 3 conventions.
- [ ] No hardcoded API keys or personal secrets committed.
- [ ] `gradle :app:assembleDebug` (or `./gradlew :app:assembleDebug`) succeeds.
- [ ] Offline medicine entries verified against DGDA / package insert references.
- [ ] Updated `CHANGELOG.md` under `[Unreleased]` if adding a user-facing change.

## Reporting Issues
Use the provided issue templates under `.github/ISSUE_TEMPLATE/` for app bugs or medicine data corrections.
