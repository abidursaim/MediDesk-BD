package com.example

import com.example.data.model.AiGuidedResponse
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
import com.example.data.remote.OpenRouterClient
import com.example.data.remote.PackageArchiveSummary
import com.example.ui.i18n.BengaliStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.MedicineBnLocalizer
import com.example.ui.util.MedicinePriceFormatter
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
}
