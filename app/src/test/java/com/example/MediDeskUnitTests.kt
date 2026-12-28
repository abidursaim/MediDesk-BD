package com.example

import com.example.data.model.AiGuidedResponse
import com.example.data.model.AiProvider
import com.example.data.model.AlternativeBrand
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.AppUpdateDownloadState
import com.example.data.model.FontScaleMode
import com.example.data.model.OpenRouterPresets
import com.example.data.model.ReleaseApkAsset
import com.example.data.model.UpdateConflictReason
import com.example.data.model.VariantSuggestion
import com.example.data.remote.ApkUpdateManager
import com.example.data.remote.AppUpdaterClient
import com.example.data.remote.LiveMedicineCatalogClient
import com.example.data.remote.MedExHtmlParser
import com.example.data.remote.OpenRouterClient
import com.example.data.remote.PackageArchiveSummary
import com.example.ui.i18n.BengaliStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.util.MedicinePriceFormatter
import com.example.ui.util.PriceFreshnessFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MediDeskUnitTests {

    @Test
    fun `stripCodeFences handles fenced JSON with trailing commentary`() {
        val client = OpenRouterClient()
        val raw = """
            ```json
            {"query": "Monas", "variants": []}
            ```
            Note: prices verified for Bangladesh.
        """.trimIndent()
        val cleaned = client.stripCodeFences(raw)
        assertEquals("""{"query": "Monas", "variants": []}""", cleaned)
    }

    @Test
    fun `stripCodeFences extracts JSON object without fences`() {
        val client = OpenRouterClient()
        val raw = "Here is the data:\n{\"query\":\"Napa\",\"variants\":[]}\nHope this helps!"
        val cleaned = client.stripCodeFences(raw)
        assertEquals("""{"query":"Napa","variants":[]}""", cleaned)
    }

    @Test
    fun `variant cacheKey normalizes casing and extra whitespace`() {
        val v1 = VariantSuggestion(
            brandName = "Monas",
            genericName = "Montelukast  Sodium",
            strength = "10 mg",
            dosageForm = "Tablet",
        )
        val v2 = VariantSuggestion(
            brandName = " monas ",
            genericName = "montelukast sodium",
            strength = "10 mg",
            dosageForm = "TABLET",
        )
        assertEquals(v1.cacheKey, v2.cacheKey)
    }

    @Test
    fun `appSettings effectiveModelId and AI gating work as expected`() {
        val defaultSettings = AppSettings(
            selectedModelPreset = "deepseek/deepseek-chat",
            useCustomModel = false,
            customModelId = "anthropic/claude-3.5-haiku",
        )
        assertEquals("deepseek/deepseek-chat", defaultSettings.effectiveModelId)
        assertFalse(defaultSettings.hasApiKey)
        assertTrue(defaultSettings.autoCheckAppUpdates)
        assertTrue(defaultSettings.autoUpdateDatabase)
        assertTrue(defaultSettings.showPrices)
        assertTrue(defaultSettings.showSafetyNotes)
        assertTrue(defaultSettings.saveHistory)
        assertEquals(FontScaleMode.STANDARD, defaultSettings.fontScale)

        val custom = defaultSettings.copy(
            apiKey = " sk-or-test ",
            useCustomModel = true,
        )
        assertEquals("anthropic/claude-3.5-haiku", custom.effectiveModelId)
        assertTrue(custom.hasApiKey)
    }

    @Test
    fun `isNewerSemanticVersion compares release tags accurately`() {
        assertTrue(AppUpdaterClient.isNewerSemanticVersion("1.1.0", "v1.2.0"))
        assertTrue(AppUpdaterClient.isNewerSemanticVersion("1.0", "v1.0.1"))
        assertFalse(AppUpdaterClient.isNewerSemanticVersion("1.2.0", "v1.1.9"))
        assertFalse(AppUpdaterClient.isNewerSemanticVersion("1.1.0", "v1.1.0"))
        assertFalse(AppUpdaterClient.isNewerSemanticVersion("1.1.0", "latest"))
    }

    @Test
    fun `guided AI response adapter parses 3-step disease and medicine structures`() {
        val client = OpenRouterClient()
        val adapter = client.moshi.adapter(AiGuidedResponse::class.java)

        val diseaseJson = """
            {
              "queryType": "disease",
              "title": "Acute Bronchitis",
              "summary": "Symptomatic first-line relief and escalation options.",
              "normalMedicines": [
                {
                  "brandName": "Napa",
                  "genericName": "Paracetamol",
                  "strength": "500 mg",
                  "dosageForm": "Tablet",
                  "company": "Beximco",
                  "approxMrpBdt": "৳1.20/pc",
                  "roleNote": "First-line fever and ache relief"
                }
              ],
              "intenseMedicines": [
                {
                  "brandName": "Zimax",
                  "genericName": "Azithromycin",
                  "strength": "500 mg",
                  "dosageForm": "Tablet",
                  "company": "Square",
                  "approxMrpBdt": "৳35.00/pc",
                  "roleNote": "Reserved for bacterial secondary infection"
                }
              ],
              "reasonsBrief": [],
              "adultDose": {"isAvailable": true, "summary": "Paracetamol 500 mg every 6 hours", "timing": "After meal"},
              "childDose": {"isAvailable": true, "summary": "10-15 mg/kg/dose"},
              "cautionNote": "Prescription antibiotic requires physician review."
            }
        """.trimIndent()

        val parsedDisease = adapter.fromJson(diseaseJson)
        assertNotNull(parsedDisease)
        assertEquals("disease", parsedDisease!!.queryType)
        assertEquals(1, parsedDisease.resolvedNormalMedicines.size)
        assertEquals("Napa", parsedDisease.resolvedNormalMedicines.first().brandName)
        assertEquals(1, parsedDisease.resolvedIntenseMedicines.size)
        assertEquals("Zimax", parsedDisease.resolvedIntenseMedicines.first().brandName)
        assertTrue(parsedDisease.reasonsBrief.isEmpty())
        assertEquals("Paracetamol 500 mg every 6 hours", parsedDisease.adultDose.summary)

        val medicineJson = """
            {
              "queryType": "medicine",
              "title": "Monas 10 mg",
              "summary": "Leukotriene receptor antagonist.",
              "medicines": [
                {"brandName": "Monas", "genericName": "Montelukast", "strength": "10 mg", "dosageForm": "Tablet", "company": "ACME"}
              ],
              "reasonsBrief": ["Prevents asthma attacks", "Relieves allergic rhinitis"],
              "adultDose": {"isAvailable": true, "summary": "10 mg once daily in evening"},
              "childDose": {"isAvailable": false, "summary": "Use 4 mg or 5 mg chewable for children"}
            }
        """.trimIndent()

        val parsedMed = adapter.fromJson(medicineJson)
        assertNotNull(parsedMed)
        assertEquals("medicine", parsedMed!!.queryType)
        assertEquals("Monas", parsedMed.resolvedNormalMedicines.first().brandName)
        assertTrue(parsedMed.resolvedIntenseMedicines.isEmpty())
        assertEquals(2, parsedMed.reasonsBrief.size)
        assertFalse(parsedMed.childDose.isAvailable)
    }

    @Test
    fun `bengali localizer translates dosage forms and price units`() {
        assertEquals("ট্যাবলেট", MedicineBnLocalizer.localizeDosageForm("Tablet", AppLanguage.BN))
        assertEquals("৳16.00/পিস", MedicineBnLocalizer.localizePrice("৳16.00/pc", AppLanguage.BN))
        assertEquals("Tablet", MedicineBnLocalizer.localizeDosageForm("Tablet", AppLanguage.EN))
    }

    @Test
    fun `curated OpenRouter presets include diverse recommended and free models`() {
        val ids = OpenRouterPresets.presets.map { it.id }
        assertTrue(OpenRouterPresets.presets.size >= 10)
        assertTrue(ids.contains("openrouter/auto"))
        assertTrue(ids.contains("google/gemini-2.5-flash"))
        assertTrue(ids.contains("deepseek/deepseek-chat"))
        assertTrue(ids.any { it.contains(":free") })
    }

    @Test
    fun `bilingual strings expose v1_5 pagination and model search copy`() {
        val en = EnglishStrings
        val bn = BengaliStrings
        assertTrue(en.showMoreAlternatives(10).contains("10"))
        assertTrue(bn.showMoreAlternatives(10).contains("১০") || bn.showMoreAlternatives(10).contains("10"))
        assertTrue(en.settingsModelsFree.isNotBlank() && bn.settingsModelsFree.isNotBlank())
        assertTrue(en.aiLockedNote.isNotBlank() && bn.aiLockedNote.isNotBlank())
        assertTrue(en.actionCompanySearchTitle.isNotBlank() && bn.actionCompanySearchTitle.isNotBlank())
        assertTrue(en.companyDirectoryTitle.isNotBlank() && bn.companyDirectoryTitle.isNotBlank())
        assertTrue(en.companyShowingCountFormat(10, 50).contains("10"))
    }

    @Test
    fun `price formatter computes standard 10-piece sheet price for tablets in EN and BN`() {
        val monasEn = MedicinePriceFormatter.parse(
            rawPrice = "৳16.00/pc",
            rawPackInfo = "(30's pack: ৳ 480.00)",
            dosageForm = "Tablet",
            language = AppLanguage.EN,
        )
        assertNotNull(monasEn)
        assertEquals(160.0, monasEn!!.sheetPriceBdt!!, 0.01)
        assertEquals(10, monasEn.sheetUnitCount)
        assertEquals("৳160/sheet", monasEn.formatCompactSheetLabel(AppLanguage.EN))
        assertEquals("৳160 / sheet (10 pcs)", monasEn.formatDetailedSheetLabel(AppLanguage.EN))
        assertEquals("30's pack: ৳480", monasEn.formatPackSummary(AppLanguage.EN))

        val napaBn = MedicinePriceFormatter.parse(
            rawPrice = "৳1.20/pc",
            rawPackInfo = "(510's pack: ৳ 612.00)",
            dosageForm = "Tablet",
            language = AppLanguage.BN,
        )
        assertNotNull(napaBn)
        assertEquals("৳12/পাতা", napaBn!!.formatCompactSheetLabel(AppLanguage.BN))
        assertEquals("৳12 / পাতা (১০টি)", napaBn.formatDetailedSheetLabel(AppLanguage.BN))
    }

    @Test
    fun `price formatter handles small packs DGDA anomalies corrupt values and non-solid forms`() {
        val smallPack = MedicinePriceFormatter.parse(
            rawPrice = "৳48.00/pc",
            rawPackInfo = "(4's pack: ৳ 192.00)",
            dosageForm = "Capsule",
            language = AppLanguage.EN,
        )
        assertNotNull(smallPack)
        assertEquals(4, smallPack!!.sheetUnitCount)
        assertEquals("৳192/4's pack", smallPack.formatCompactSheetLabel(AppLanguage.EN))

        val packTotalAnomaly = MedicinePriceFormatter.parse(
            rawPrice = "৳300.00",
            rawPackInfo = "(100's pack)",
            dosageForm = "Tablet",
            language = AppLanguage.EN,
        )
        assertNotNull(packTotalAnomaly)
        assertTrue(packTotalAnomaly!!.isEstimatedPackPrice)
        assertNull(packTotalAnomaly.sheetPriceBdt)
        assertEquals("৳300 (100's pack)", packTotalAnomaly.primaryDisplay)

        val corrupt = MedicinePriceFormatter.parse(
            rawPrice = "৳102574.00",
            rawPackInfo = null,
            dosageForm = "Suspension",
            language = AppLanguage.EN,
        )
        assertNull(corrupt)

        val syrup = MedicinePriceFormatter.parse(
            rawPrice = "৳45.00/bottle",
            rawPackInfo = "(100 ml)",
            dosageForm = "Syrup",
            language = AppLanguage.EN,
        )
        assertNotNull(syrup)
        assertNull(syrup!!.sheetPriceBdt)
        assertNull(syrup.formatCompactSheetLabel(AppLanguage.EN))
    }

    @Test
    fun `updater selects build-variant matching APK asset and parses SHA256SUMS`() {
        val debugAsset = ReleaseApkAsset(
            name = "MediDesk-v1.7.0.apk",
            downloadUrl = "https://example.com/debug.apk",
            sizeBytes = 25_000_000L,
            isReleaseBuild = false,
        )
        val releaseAsset = ReleaseApkAsset(
            name = "MediDesk-v1.7.0-release.apk",
            downloadUrl = "https://example.com/release.apk",
            sizeBytes = 18_000_000L,
            isReleaseBuild = true,
        )
        val assets = listOf(releaseAsset, debugAsset)

        assertEquals(debugAsset, AppUpdaterClient.selectBestApkAsset(assets, isInstalledDebuggable = true))
        assertEquals(releaseAsset, AppUpdaterClient.selectBestApkAsset(assets, isInstalledDebuggable = false))
        assertEquals("23.8 MB", AppUpdaterClient.formatBytes(25_000_000L))
        assertEquals("512 KB", AppUpdaterClient.formatBytes(512 * 1024L))

        val hashA = "a".repeat(64)
        val hashB = "B".repeat(64)
        val parsed = AppUpdaterClient.parseSha256Sums(
            """
            $hashA  MediDesk-v1.7.0.apk
            $hashB *release-apks/MediDesk-v1.7.0-release.apk
            """.trimIndent(),
        )
        assertEquals(hashA, parsed["MediDesk-v1.7.0.apk"])
        assertEquals(hashB.lowercase(), parsed["MediDesk-v1.7.0-release.apk"])
    }

    @Test
    fun `verifyCompatibility catches signature package downgrade and checksum conflicts`() {
        val certA = "1111222233334444555566667777888899990000aaaabbbbccccddddeeeeffff"
        val certB = "ffffeeeeddddccccbbbbaaaa0000999988887777666655554444333322221111"
        val installed = PackageArchiveSummary(
            packageName = "com.abidursaim.medideskbd",
            versionName = "1.6.0",
            versionCode = 6L,
            signingCertSha256s = setOf(certA),
            isDebuggable = true,
        )
        val alt = ReleaseApkAsset("MediDesk-v1.7.0-release.apk", "https://example.com/r.apk", 100L, true)

        val ok = ApkUpdateManager.verifyCompatibility(
            installed = installed,
            incoming = installed.copy(versionName = "1.7.0", versionCode = 7L),
            apkFilePath = "/tmp/ok.apk",
            assetName = "MediDesk-v1.7.0.apk",
            expectedSha256 = "abc",
            actualSha256 = "ABC",
            alternateAsset = alt,
            releaseUrl = "https://github.com/abidursaim/MediDesk-BD/releases",
        )
        assertTrue(ok is AppUpdateDownloadState.ReadyToInstall)
        assertEquals(true, (ok as AppUpdateDownloadState.ReadyToInstall).sha256Verified)

        val sigMismatch = ApkUpdateManager.verifyCompatibility(
            installed = installed,
            incoming = installed.copy(versionName = "1.7.0", versionCode = 7L, signingCertSha256s = setOf(certB)),
            apkFilePath = "/tmp/sig.apk",
            assetName = "MediDesk-v1.7.0-release.apk",
            expectedSha256 = null,
            actualSha256 = null,
            alternateAsset = alt,
            releaseUrl = "https://github.com/abidursaim/MediDesk-BD/releases",
        ) as AppUpdateDownloadState.ConflictDetected
        assertEquals(UpdateConflictReason.SIGNATURE_MISMATCH, sigMismatch.reason)
        assertEquals(ApkUpdateManager.shortFingerprint(certA), sigMismatch.installedSigShort)
        assertEquals(ApkUpdateManager.shortFingerprint(certB), sigMismatch.incomingSigShort)

        val pkgMismatch = ApkUpdateManager.verifyCompatibility(
            installed = installed,
            incoming = installed.copy(packageName = "com.other.app", versionName = "1.7.0", versionCode = 7L),
            apkFilePath = "/tmp/pkg.apk",
            assetName = "other.apk",
            expectedSha256 = null,
            actualSha256 = null,
            alternateAsset = null,
            releaseUrl = "",
        ) as AppUpdateDownloadState.ConflictDetected
        assertEquals(UpdateConflictReason.PACKAGE_NAME_MISMATCH, pkgMismatch.reason)

        val downgrade = ApkUpdateManager.verifyCompatibility(
            installed = installed,
            incoming = installed.copy(versionName = "1.5.0", versionCode = 5L),
            apkFilePath = "/tmp/old.apk",
            assetName = "old.apk",
            expectedSha256 = null,
            actualSha256 = null,
            alternateAsset = null,
            releaseUrl = "",
        ) as AppUpdateDownloadState.ConflictDetected
        assertEquals(UpdateConflictReason.VERSION_DOWNGRADE, downgrade.reason)

        val checksumFail = ApkUpdateManager.verifyCompatibility(
            installed = installed,
            incoming = installed.copy(versionName = "1.7.0", versionCode = 7L),
            apkFilePath = "/tmp/bad.apk",
            assetName = "bad.apk",
            expectedSha256 = certA,
            actualSha256 = certB,
            alternateAsset = null,
            releaseUrl = "",
        ) as AppUpdateDownloadState.ConflictDetected
        assertEquals(UpdateConflictReason.CHECKSUM_MISMATCH, checksumFail.reason)
    }

    @Test
    fun `bengali localizer translates sheet strip and pack price units`() {
        assertEquals("৳160/পাতা", MedicineBnLocalizer.localizePrice("৳160/sheet", AppLanguage.BN))
        assertEquals("৳160/পাতা", MedicineBnLocalizer.localizePrice("৳160/strip", AppLanguage.BN))
        assertEquals("৳480/প্যাক", MedicineBnLocalizer.localizePrice("৳480/pack", AppLanguage.BN))
    }

    @Test
    fun `price formatter parses NxM multi-pack notation`() {
        val parsed = MedicinePriceFormatter.parse(
            rawPrice = "৳19.20/pc",
            rawPackInfo = "(3 x 10: ৳ 576.00)",
            dosageForm = "Tablet",
            language = AppLanguage.EN,
        )
        assertNotNull(parsed)
        assertEquals(19.20, parsed!!.unitPriceBdt!!, 0.01)
        assertEquals(192.0, parsed.sheetPriceBdt!!, 0.01)
        assertEquals("৳192/sheet", parsed.formatCompactSheetLabel(AppLanguage.EN))
        assertEquals("30's pack: ৳576", parsed.formatPackSummary(AppLanguage.EN))
    }

    @Test
    fun `medex html parser extracts live price manufacturer and full monograph for Xyflo 10`() {
        val html = """
            <h1 class="page-heading-1-l brand"> Xyflo <small class="h1-subtitle subtle-text">Tablet</small></h1>
            <div title="Generic Name"><a href="https://medex.com.bd/generics/768/montelukast-sodium">Montelukast Sodium</a></div>
            <div title="Strength">10 mg</div>
            <div title="Manufactured by"><a href="https://medex.com.bd/companies/63/radiant">Radiant Pharmaceuticals Ltd.</a></div>
            <div class="col-xs-12 packages-wrapper mt-6">
              <div class="package-container mt-5 mb-5">
                <span>Unit Price:</span><span>৳ 19.20</span>
                <span class="pack-size-info">(3 x 10: ৳ 576.00)</span>
                <div><span>Strip Price:</span><span>৳ 192.00</span></div>
              </div>
            </div>
            <div class="margin-tb-10">DAR: 052-0112-044</div>
            <a href="https://medex.com.bd/generics/768/montelukast-sodium/brand-names">Alternate Brands</a>
            <div id="indications"><h3 class="ac-header">Indications</h3></div>
            <div class="ac-body"><ul><li>Prophylaxis and chronic treatment of asthma</li><li>Relief of allergic rhinitis</li></ul></div></div>
            <div id="mode_of_action"><h3 class="ac-header">Pharmacology</h3></div>
            <div class="ac-body"><p>Selective leukotriene receptor antagonist.</p></div></div>
            <div id="dosage"><h3 class="ac-header">Dosage</h3></div>
            <div class="ac-body"><p>Adults: 10 mg once daily in the evening.<br/>Children (6-14 years): 5 mg chewable tablet daily.</p></div></div>
            <div id="interaction"><h3 class="ac-header">Interaction</h3></div>
            <div class="ac-body"><p>Monitor with phenobarbital or rifampin.</p></div></div>
            <div id="contraindications"><h3 class="ac-header">Contraindications</h3></div>
            <div class="ac-body"><p>Hypersensitivity to montelukast.</p></div></div>
            <div id="precautions"><h3 class="ac-header">Precautions</h3></div>
            <div class="ac-body"><p>Not for acute asthma attacks.</p></div></div>
            <div id="side_effects"><h3 class="ac-header">Side Effects</h3></div>
            <div class="ac-body"><p>Headache, abdominal pain.</p></div></div>
            <div id="pregnancy_cat"><h3 class="ac-header">Pregnancy</h3></div>
            <div class="ac-body"><p>Pregnancy Category B.</p></div></div>
            <div id="overdose_effects"><h3 class="ac-header">Overdose</h3></div>
            <div class="ac-body"><p>Supportive care and clinical monitoring.</p></div></div>
            <div id="drug_classes"><h3 class="ac-header">Therapeutic Class</h3></div>
            <div class="ac-body"><p>Leukotriene receptor antagonists</p></div></div>
            <div id="storage_conditions"><h3 class="ac-header">Storage</h3></div>
            <div class="ac-body"><p>Store below 30°C away from moisture.</p></div></div>
        """.trimIndent()

        val parsed = MedExHtmlParser.parseBrandDetailPage(html, "https://medex.com.bd/brands/22639/xyflo-10-mg-tablet")
        assertNotNull(parsed)
        assertEquals("Xyflo", parsed!!.brandName)
        assertEquals("Tablet", parsed.dosageForm)
        assertEquals("10 mg", parsed.strength)
        assertEquals("Montelukast Sodium", parsed.genericName)
        assertEquals("Radiant Pharmaceuticals Ltd.", parsed.manufacturer)
        assertEquals("৳19.20/pc", parsed.unitPriceDisplay)
        assertEquals("(30's pack: ৳ 576.00)", parsed.packInfo)
        assertEquals("052-0112-044", parsed.dar)
        assertEquals("Leukotriene receptor antagonists", parsed.therapeuticClass)
        assertEquals(2, parsed.indications.size)
        assertTrue(parsed.adultDose.summary.contains("10 mg"))
        assertTrue(parsed.childDose.isAvailable)
        assertTrue(parsed.childDose.summary.contains("5 mg"))
        assertEquals("Selective leukotriene receptor antagonist.", parsed.modeOfAction)
        assertEquals("Monitor with phenobarbital or rifampin.", parsed.interaction)
        assertEquals("Hypersensitivity to montelukast.", parsed.contraindications)
        assertEquals("Not for acute asthma attacks.", parsed.precautions)
        assertEquals("Headache, abdominal pain.", parsed.sideEffects)
        assertEquals("Pregnancy Category B.", parsed.pregnancyCategory)
        assertEquals("Supportive care and clinical monitoring.", parsed.overdoseEffects)
        assertEquals("Store below 30°C away from moisture.", parsed.storageConditions)
    }

    @Test
    fun `medex html parser extracts alternate brands table rows`() {
        val altHtml = """
            <table>
              <tr class="brand-row" data-name="Xyflo" data-href="https://medex.com.bd/brands/22639/xyflo-10-mg-tablet" data-strength="10 mg">
                <td>Xyflo</td><td>Tablet</td><td>10 mg</td><td>Radiant Pharmaceuticals Ltd.</td>
                <td><div class="package-container"><span>Unit Price:</span><span>৳ 19.20</span><span class="pack-size-info">(3 x 10: ৳ 576.00)</span></div></td>
              </tr>
              <tr class="brand-row" data-name="Monas" data-href="https://medex.com.bd/brands/1234/monas-10-mg-tablet" data-strength="10 mg">
                <td>Monas</td><td>Tablet</td><td>10 mg</td><td>ACME Laboratories Ltd.</td>
                <td><div class="package-container"><span>Unit Price:</span><span>৳ 16.00</span><span class="pack-size-info">(30's pack: ৳ 480.00)</span></div></td>
              </tr>
            </table>
        """.trimIndent()
        val rows = MedExHtmlParser.parseAlternateBrandsPage(altHtml)
        assertEquals(2, rows.size)
        assertEquals("Xyflo", rows[0].brandName)
        assertEquals("৳19.20/pc", rows[0].unitPriceDisplay)
        assertEquals("(30's pack: ৳ 576.00)", rows[0].packInfo)
        assertEquals("Monas", rows[1].brandName)
        assertEquals("ACME Laboratories Ltd.", rows[1].company)
    }

    @Test
    fun `appSettings resolves per-provider keys models and custom overrides`() {
        val settings = AppSettings(
            aiProvider = AiProvider.GEMINI,
            providerApiKeys = mapOf(
                AiProvider.OPENROUTER to "sk-or-123",
                AiProvider.GEMINI to "AIza-456",
            ),
            providerModelPresets = mapOf(
                AiProvider.GEMINI to "gemini-2.5-pro",
                AiProvider.CLAUDE to "claude-3-7-sonnet-latest",
            ),
            providerUseCustomModel = mapOf(
                AiProvider.OPENAI to true,
            ),
            providerCustomModels = mapOf(
                AiProvider.OPENAI to "o4-mini",
            ),
        )
        assertTrue(settings.hasApiKey)
        assertEquals("AIza-456", settings.activeApiKey)
        assertEquals("gemini-2.5-pro", settings.effectiveModelId)
        assertEquals("sk-or-123", settings.apiKeyFor(AiProvider.OPENROUTER))
        assertEquals("", settings.apiKeyFor(AiProvider.OPENAI))
        assertEquals("claude-3-7-sonnet-latest", settings.modelPresetFor(AiProvider.CLAUDE))
        assertEquals("o4-mini", settings.copy(aiProvider = AiProvider.OPENAI).effectiveModelId)
        assertTrue(AiProvider.GEMINI.supportsWebGrounding)
        assertFalse(AiProvider.CLAUDE.supportsWebGrounding)
    }

    @Test
    fun `price freshness formatter renders verified outdated offline and live captions`() {
        val dbVerify = EnglishStrings.dbVerify
        val now = 1_766_707_200_000L
        val twoHoursAgo = now - (2L * 60L * 60L * 1000L)
        val fiveMinutesAgo = now - (5L * 60L * 1000L)
        val twentyDaysAgo = now - (20L * 24L * 60L * 60L * 1000L)

        val verifiedToday = PriceFreshnessFormatter.formatUnitPriceWithFreshness(
            unitPriceBdt = 19.2,
            lastUpdatedMillis = twoHoursAgo,
            priceSource = "Remote Sync",
            isOfflineFallback = false,
            dbVerify = dbVerify,
            language = AppLanguage.EN,
            nowMillis = now,
        )
        assertTrue(verifiedToday.contains("19.2"))
        assertTrue(verifiedToday.contains(dbVerify.verifiedToday))

        val liveJustNow = PriceFreshnessFormatter.formatBadge(
            lastUpdatedMillis = fiveMinutesAgo,
            priceSource = "Live Web",
            isOfflineFallback = false,
            dbVerify = dbVerify,
            nowMillis = now,
        )
        assertEquals("Live Market Price • Updated Just Now", liveJustNow)

        val outdated = PriceFreshnessFormatter.formatBadge(
            lastUpdatedMillis = twentyDaysAgo,
            priceSource = "Local Cache",
            isOfflineFallback = false,
            dbVerify = dbVerify,
            nowMillis = now,
        )
        assertEquals(dbVerify.outdatedTapToRefresh, outdated)

        val offline = PriceFreshnessFormatter.formatBadge(
            lastUpdatedMillis = fiveMinutesAgo,
            priceSource = "Live Web",
            isOfflineFallback = true,
            dbVerify = dbVerify,
            nowMillis = now,
        )
        assertEquals(dbVerify.offlineCachedPrice, offline)
    }

    @Test
    fun `resolveOpenRouterOnlineModel routes auto to sonar and appends online suffix once`() {
        val client = OpenRouterClient()
        assertEquals("perplexity/sonar", client.resolveOpenRouterOnlineModel("openrouter/auto"))
        assertEquals("perplexity/sonar", client.resolveOpenRouterOnlineModel(""))
        assertEquals("perplexity/sonar", client.resolveOpenRouterOnlineModel("perplexity/sonar"))
        assertEquals("openai/gpt-4o-mini:online", client.resolveOpenRouterOnlineModel("openai/gpt-4o-mini"))
        assertEquals("google/gemini-2.5-flash:online", client.resolveOpenRouterOnlineModel("google/gemini-2.5-flash:online"))
    }

    @Test
    fun `medex search parser extracts all rows even with nested divs`() {
        val html = """
            <div class="search-result-row">
              <div class="row-inner">
                <a href="https://medex.com.bd/brands/100/napa-extend-665-mg-xr-tablet">Napa Extend 665 mg XR Tablet</a>
                <div class="meta"><span>Paracetamol</span></div>
              </div>
              <div class="company">Beximco Pharmaceuticals PLC</div>
            </div>
            <div class="search-result-row">
              <div class="row-inner">
                <a href="https://medex.com.bd/brands/101/napa-500-mg-tablet">Napa 500 mg Tablet</a>
                <div class="meta"><span>Paracetamol</span></div>
              </div>
              <div class="company">Beximco Pharmaceuticals PLC</div>
            </div>
            <div class="search-result-row">
              <div class="row-inner">
                <a href="https://medex.com.bd/brands/22639/xyflo-10-mg-tablet">Xyflo 10 mg (Tablet)</a>
                <div class="meta"><span>Montelukast Sodium</span></div>
              </div>
              <div class="company">Radiant Pharmaceuticals Ltd.</div>
            </div>
        """.trimIndent()

        val parsed = MedExHtmlParser.parseSearchResults(html)
        assertEquals(3, parsed.brands.size)
        assertEquals("Napa Extend", parsed.brands[0].brandName)
        assertEquals("Napa", parsed.brands[1].brandName)
        assertEquals("Xyflo", parsed.brands[2].brandName)
        assertEquals("10 mg", parsed.brands[2].strength)
        assertEquals("Tablet", parsed.brands[2].dosageForm)
    }

    @Test
    fun `strict medicine matcher prevents shifting to prefix or different strength brands`() {
        val napa500 = VariantSuggestion(
            brandName = "Napa",
            genericName = "Paracetamol",
            strength = "500 mg",
            dosageForm = "Tablet",
            manufacturer = "Beximco Pharmaceuticals PLC",
        )
        assertFalse(LiveMedicineCatalogClient.isSameMedicineMatch(napa500, "Napa Extend", "500 mg", "Tablet"))
        assertFalse(LiveMedicineCatalogClient.isSameMedicineMatch(napa500, "Napa", "665 mg", "Tablet"))
        assertFalse(LiveMedicineCatalogClient.isSameMedicineMatch(napa500, "Napa", "500 mg", "Syrup"))
        assertTrue(LiveMedicineCatalogClient.isSameMedicineMatch(napa500, "Napa", "500 mg", "Tablet"))

        val xyflo10 = VariantSuggestion(
            brandName = "Xyflo",
            genericName = "Montelukast Sodium",
            strength = "10 mg",
            dosageForm = "Tablet",
            manufacturer = "Radiant Pharmaceuticals Ltd.",
        )
        assertFalse(LiveMedicineCatalogClient.isSameMedicineMatch(xyflo10, "Monas", "10 mg", "Tablet"))
        assertFalse(LiveMedicineCatalogClient.isSameMedicineMatch(xyflo10, "Xyflo Plus", "10 mg", "Tablet"))
        assertFalse(LiveMedicineCatalogClient.isSameMedicineMatch(xyflo10, "Xyflo", "5 mg", "Tablet"))
        assertTrue(LiveMedicineCatalogClient.isSameMedicineMatch(xyflo10, "Xyflo", "10 mg", "Tablet"))

        val html = """
            <div class="search-result-row">
              <a href="https://medex.com.bd/brands/1/ziflo-plus-10-mg-tablet">Ziflo Plus 10 mg Tablet</a>
            </div>
            <div class="search-result-row">
              <a href="https://medex.com.bd/brands/2/monas-10-mg-tablet">Monas 10 mg Tablet</a>
            </div>
        """.trimIndent()
        val hits = MedExHtmlParser.parseSearchResults(html).brands
        val ziflo = VariantSuggestion(
            brandName = "Ziflo",
            genericName = "Montelukast Sodium",
            strength = "10 mg",
            dosageForm = "Tablet",
        )
        assertNull(LiveMedicineCatalogClient().selectBestSearchHit(hits, ziflo))
    }

    @Test
    fun `medex search parser handles trailing inline and suffix dosage forms`() {
        val html = """
            <a href="https://medex.com.bd/brands/10/xyflo-10-mg-tablet">Xyflo 10 mg (Tablet)</a>
            <a href="https://medex.com.bd/brands/11/xyflo-10-mg-tablet">Xyflo (Tablet) 10 mg</a>
            <a href="https://medex.com.bd/brands/12/xyflo-10-mg-tablet">Xyflo 10 mg Tablet</a>
        """.trimIndent()
        val parsed = MedExHtmlParser.parseSearchResults(html)
        assertEquals(3, parsed.brands.size)
        parsed.brands.forEach { hit ->
            assertEquals("Xyflo", hit.brandName)
            assertEquals("10 mg", hit.strength)
            assertEquals("Tablet", hit.dosageForm)
        }
    }

    @Test
    fun `price freshness formatter renders Manual Verified source label`() {
        val now = 1_798_243_200_000L
        val badge = PriceFreshnessFormatter.formatBadge(
            lastUpdatedMillis = now - 60_000L,
            priceSource = "Manual Verified",
            isOfflineFallback = false,
            dbVerify = EnglishStrings.dbVerify,
            nowMillis = now,
        )
        assertTrue(badge.contains("Manual Verified"))
        assertTrue(badge.contains(EnglishStrings.dbVerify.verifiedToday))
    }

    @Test
    fun `medex mobile alternate brands HTML parser extracts company form strength and pack price`() {
        val mobileHtml = """
            <table>
              <tr class="brand-row" data-name="Corangi" data-company="77" data-strength="10 mg" data-price="6" data-href="https://medex.com.bd/brands/3124/corangi-10-mg-tablet">
                <td>
                  <div class="row data-row">
                    <div class="col-xs-12 data-row-top">
                      <span class="md-icon-container"><img src="https://medex.com.bd/img/dosage-forms/tablet.png" alt="Tablet" class="dosage-icon"></span>
                      Corangi
                      <span class="inline-dosage-form">Tablet</span>
                    </div>
                    <div class="col-xs-12 data-row-strength"><span class="grey-ligten">10 mg</span></div>
                    <div class="col-xs-12"><span class="data-row-company">UniMed UniHealth Pharmaceuticals Ltd.</span></div>
                    <div class="col-xs-12 packages-wrapper mt-5">
                      <div class="package-container">
                        <span>Unit Price:</span><span>৳ 6.00</span>
                        <span class="pack-size-info">(3 x 10: ৳ 180.00)</span>
                      </div>
                    </div>
                  </div>
                </td>
              </tr>
            </table>
        """.trimIndent()

        val rows = MedExHtmlParser.parseAlternateBrandsPage(mobileHtml)
        assertEquals(1, rows.size)
        val row = rows.first()
        assertEquals("Corangi", row.brandName)
        assertEquals("Tablet", row.dosageForm)
        assertEquals("10 mg", row.strength)
        assertEquals("UniMed UniHealth Pharmaceuticals Ltd.", row.company)
        assertEquals("৳6.00/pc", row.unitPriceDisplay)
        assertEquals("(30's pack: ৳ 180.00)", row.packInfo)
    }

    @Test
    fun `mergeAlternativesPreservingCompanies retains company names and existing alternatives on refresh`() {
        val existingOffline = listOf(
            AlternativeBrand(
                brandName = "Napa",
                strengthAndForm = "500 mg Tablet",
                company = "Beximco Pharmaceuticals Ltd.",
                approxMrpBdt = "৳0.80/pc",
                packInfo = "10's strip: ৳ 8.00",
                dar = "001-0123-001",
            ),
            AlternativeBrand(
                brandName = "Ace",
                strengthAndForm = "500 mg Tablet",
                company = "Square Pharmaceuticals PLC",
                approxMrpBdt = "৳0.80/pc",
            ),
        )
        // Simulates a live Arogga/AI refresh that updates Napa's price but omits Napa's company or other company brands
        val refreshedPrimary = listOf(
            AlternativeBrand(
                brandName = "Napa",
                strengthAndForm = "500 mg Tablet",
                company = "",
                approxMrpBdt = "৳1.20/pc",
                packInfo = "(10's strip: ৳ 12.00)",
                priceUncertain = false,
            ),
        )

        val merged = com.example.data.repository.MediDeskRepository.mergeAlternativesPreservingCompanies(
            searchedBrand = "Napa",
            searchedManufacturer = "Beximco Pharmaceuticals Ltd.",
            primary = refreshedPrimary,
            fallbacks = existingOffline,
        )

        assertEquals(2, merged.size)
        assertEquals("Napa", merged[0].brandName)
        assertEquals("Beximco Pharmaceuticals Ltd.", merged[0].company)
        assertEquals("৳1.20/pc", merged[0].approxMrpBdt)
        assertEquals("001-0123-001", merged[0].dar)
        assertEquals("Ace", merged[1].brandName)
        assertEquals("Square Pharmaceuticals PLC", merged[1].company)
    }
}

