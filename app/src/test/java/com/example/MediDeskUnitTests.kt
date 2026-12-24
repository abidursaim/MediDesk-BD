package com.example

import com.example.data.model.AiGuidedResponse
import com.example.data.model.AppLanguage
import com.example.data.model.AppSettings
import com.example.data.model.FontScaleMode
import com.example.data.model.OpenRouterPresets
import com.example.data.model.VariantSuggestion
import com.example.data.remote.AppUpdaterClient
import com.example.data.remote.OpenRouterClient
import com.example.ui.i18n.BengaliStrings
import com.example.ui.i18n.EnglishStrings
import com.example.ui.i18n.MedicineBnLocalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
}
