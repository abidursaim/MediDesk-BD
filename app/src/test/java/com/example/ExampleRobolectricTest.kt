package com.example

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MedicineEntity
import com.example.data.local.SettingsStore
import com.example.data.model.AppLanguage
import com.example.data.repository.MediDeskRepository
import com.example.ui.util.MedicinePriceFormatter
import com.example.ui.viewmodel.MediDeskViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class ExampleRobolectricTest {

    private val composeRule = createAndroidComposeRule<MainActivity>()

    private val testEnvironmentRule = object : TestWatcher() {
        override fun starting(description: Description) {
            MediDeskViewModel.disableBackgroundNetworkSyncForTests = true
            val context = ApplicationProvider.getApplicationContext<Context>()
            runBlocking(Dispatchers.IO) {
                val dao = AppDatabase.getInstance(context).medicineDao()
                dao.upsertCatalogMedicines(sampleCatalog())
            }
        }

        override fun finished(description: Description) {
            MediDeskViewModel.disableBackgroundNetworkSyncForTests = false
        }
    }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(testEnvironmentRule).around(composeRule)

    private fun ensureDashboardVisible() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("welcome_screen").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("dashboard_update_db_button").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("welcome_start_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("welcome_start_button").performScrollTo().performClick()
        } else if (composeRule.onAllNodesWithTag("welcome_skip_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("welcome_skip_button").performScrollTo().performClick()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("dashboard_update_db_button").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `read string from context and verify app renamed to MediDesk`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("MediDesk", appName)
    }

    @Test
    fun `dashboard exposes Update DB quick action and About Developer dialog`() {
        ensureDashboardVisible()
        composeRule.onNodeWithTag("dashboard_update_db_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_about_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_developer_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("about_developer_name", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("about_done_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("about_developer_dialog").fetchSemanticsNodes().size)
    }

    @Test
    fun `footer disclaimer is one-time and persists dismissed across screens and settings`() {
        ensureDashboardVisible()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("disclaimer_footer").assertIsDisplayed()
        composeRule.onAllNodesWithText("For pharmacy reference only", substring = true)[0].assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_disclaimer_button").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().isEmpty()
        }
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().size)
        val freshStore = SettingsStore(composeRule.activity.applicationContext)
        val persisted = runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(5_000) {
                freshStore.disclaimerDismissedFlow.first { it }
            } == true
        }
        assertTrue("Expected disclaimer_dismissed to persist as true", persisted)

        // Saving settings must not bring the one-time disclaimer back
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_save_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().size)

        // Opening Brand -> Detail screen also stays clear of the dismissed disclaimer
        composeRule.onNodeWithTag("big_btn_brand_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("medicine_search_input").performScrollTo().performTextInput("Monas")
        composeRule.onNodeWithTag("medicine_search_submit_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("variant_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("variant_card_0").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().size)
    }

    @Test
    fun `room self-built database searches by brand and generic with lowest price alternatives`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = MediDeskRepository(
            dao = AppDatabase.getInstance(context).medicineDao(),
            settingsStore = SettingsStore(context),
        )
        val stats = repo.getRoomCatalogStatsSnapshot()
        assertTrue("Expected seeded brands in Room, got ${stats.brandCount}", stats.brandCount >= 14)

        val brandHits = repo.searchRoomCatalog("Monas", byGeneric = false, limit = 10)
        assertTrue("Expected Monas hits in Room catalog", brandHits.isNotEmpty())
        assertTrue(
            "Expected Montelukast generic, got ${brandHits.first().genericName}",
            brandHits.first().genericName.contains("Montelukast", ignoreCase = true),
        )

        val genericHits = repo.searchRoomCatalog("Montelukast", byGeneric = true, limit = 20)
        assertTrue("Expected Montelukast generic hits", genericHits.size >= 12)

        val detail = repo.getRoomCatalogDetail(brandHits.first())
        assertTrue("Expected detail record for Monas", detail != null)
        assertTrue("Expected alternatives list", detail!!.detail.alternatives.size >= 12)
    }

    @Test
    fun `brand search shows brand large first then generic in detail view`() {
        ensureDashboardVisible()
        composeRule.onNodeWithTag("big_btn_brand_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("medicine_search_input").performScrollTo().performTextInput("Monas")
        composeRule.onNodeWithTag("medicine_search_submit_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("variant_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("variant_card_0").performScrollTo()
        composeRule.onNodeWithTag("variant_card_sheet_price_0", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("variant_card_0").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("detail_hero_brand_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_hero_generic_sub").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_hero_price_card", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("detail_hero_sheet_price", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `room catalog loads pack info for Monas and Napa`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = MediDeskRepository(
            dao = AppDatabase.getInstance(context).medicineDao(),
            settingsStore = SettingsStore(context),
        )
        val monas = repo.searchRoomCatalog("Monas", byGeneric = false, limit = 10)
            .firstOrNull { it.strength.contains("10") }
        assertTrue("Expected Monas 10 mg with packInfo, got $monas", monas != null && !monas.packInfo.isNullOrBlank())
        val monasSheet = MedicinePriceFormatter.parse(
            rawPrice = monas!!.approxMrpBdt,
            rawPackInfo = monas.packInfo,
            dosageForm = monas.dosageForm,
            language = AppLanguage.EN,
        )?.formatCompactSheetLabel(AppLanguage.EN)
        assertTrue("Expected Monas 10 mg sheet price, got $monasSheet", !monasSheet.isNullOrBlank())

        val napa = repo.searchRoomCatalog("Napa", byGeneric = false, limit = 20)
            .firstOrNull { it.strength.contains("500") && it.dosageForm.contains("Tablet", ignoreCase = true) }
        assertTrue("Expected Napa 500 mg Tablet with packInfo, got $napa", napa != null && !napa.packInfo.isNullOrBlank())
        val napaSheet = MedicinePriceFormatter.parse(
            rawPrice = napa!!.approxMrpBdt,
            rawPackInfo = napa.packInfo,
            dosageForm = napa.dosageForm,
            language = AppLanguage.EN,
        )?.formatCompactSheetLabel(AppLanguage.EN)
        assertTrue("Expected Napa 500 mg Tablet sheet price, got $napaSheet", !napaSheet.isNullOrBlank())
    }

    @Test
    fun `generic search shows generic header and medicine list only`() {
        ensureDashboardVisible()
        composeRule.onNodeWithTag("big_btn_generic_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("medicine_search_input").performScrollTo().performTextInput("Montelukast")
        composeRule.onNodeWithTag("medicine_search_submit_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("generic_group_header").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithTag("generic_group_header")[0].performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("variant_card_0").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("detail_hero_generic_heading").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("detail_hero_brand_heading").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Dosage Guide").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Medicine Reasons Brief").fetchSemanticsNodes().size)
    }

    @Test
    fun `brand detail paginates alternatives filters sticky bar and redirects when alternative clicked`() {
        ensureDashboardVisible()
        composeRule.onNodeWithTag("big_btn_brand_search").performScrollTo().performClick()
        composeRule.onNodeWithTag("medicine_search_input").performScrollTo().performTextInput("Monas")
        composeRule.onNodeWithTag("medicine_search_submit_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("variant_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("variant_card_0").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }

        val initialHeading = composeRule.onNodeWithTag("detail_hero_brand_heading")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.Text)
            ?.joinToString("") { it.text }
            .orEmpty()
        assertTrue("Expected Monas in hero heading, got $initialHeading", initialHeading.contains("Monas", ignoreCase = true))

        // Fetch All Online Alternatives button should appear in the sticky header
        composeRule.onNodeWithTag("medicine_detail_dashboard")
            .performScrollToNode(hasTestTag("fetch_all_online_alternatives_button"))
        composeRule.onNodeWithTag("fetch_all_online_alternatives_button").assertIsDisplayed()

        // Show More pagination should appear when > 10 alternatives exist
        composeRule.onNodeWithTag("medicine_detail_dashboard")
            .performScrollToNode(hasTestTag("show_more_alternatives_button"))
        composeRule.onNodeWithTag("show_more_alternatives_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // Scroll back to sticky filter bar & filter alternatives by Square Pharmaceuticals
        composeRule.onNodeWithTag("medicine_detail_dashboard")
            .performScrollToNode(hasTestTag("alternative_filter_input"))
        composeRule.onNodeWithTag("alternative_filter_input").performTextInput("Square")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("alternative_filter_clear_button").performClick()
        composeRule.waitForIdle()

        // Clicking an alternative medicine redirects to that clicked brand's page
        composeRule.onNodeWithTag("medicine_detail_dashboard")
            .performScrollToNode(hasTestTag("detail_hero_brand_heading"))
        composeRule.onNodeWithTag("medicine_detail_dashboard")
            .performScrollToNode(hasTestTag("alternative_item_1"))
        composeRule.onNodeWithTag("alternative_item_1").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            val updated = composeRule.onAllNodesWithTag("detail_hero_brand_heading")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(SemanticsProperties.Text)
                ?.joinToString("") { it.text }
                .orEmpty()
            updated.isNotBlank() && !updated.contains("Monas", ignoreCase = true)
        }

        // Pressing Back pops back to the previously viewed brand (Monas)
        composeRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            val restored = composeRule.onAllNodesWithTag("detail_hero_brand_heading")
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.config
                ?.getOrNull(SemanticsProperties.Text)
                ?.joinToString("") { it.text }
                .orEmpty()
            restored.contains("Monas", ignoreCase = true)
        }
    }

    @Test
    fun `AI options stay visible but disabled until OpenRouter API key is added and support searchable models`() {
        ensureDashboardVisible()
        composeRule.onNodeWithTag("big_btn_brand_search").performScrollTo().assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("big_btn_generic_search").performScrollTo().assertIsDisplayed().assertIsEnabled()

        // AI options stay visible in a locked/disabled state without key
        composeRule.onNodeWithTag("big_btn_ai_search", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("big_btn_ai_chatbot", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("mode_chip_ai", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsNotEnabled()

        // Settings model selector stays visible-disabled without key, unlocks & searches when key added
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_ai_locked_hint").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_model_search_input").performScrollTo().assertIsDisplayed().assertIsNotEnabled()

        composeRule.onNodeWithTag("settings_api_key_input").performScrollTo().performTextInput("sk-or-v1-test-key")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_model_search_input").performScrollTo().assertIsEnabled().performTextInput("deepseek")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_model_list")
            .performScrollTo()
            .performScrollToNode(hasTestTag("model_preset_deepseek_deepseek-chat"))
        composeRule.onNodeWithTag("model_preset_deepseek_deepseek-chat").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("settings_model_search_clear_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_save_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("mode_chip_ai", useUnmergedTree = true).assertIsEnabled()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("big_btn_ai_search", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("big_btn_ai_chatbot", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsEnabled()
        composeRule.onNodeWithTag("mode_chip_ai", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsEnabled()

        // Remove API key -> AI options disable again cleanly while staying visible
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_api_key_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("settings_save_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithTag("mode_chip_ai", useUnmergedTree = true).assertIsNotEnabled()
                true
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("big_btn_ai_search", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("big_btn_ai_chatbot", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
        composeRule.onNodeWithTag("mode_chip_ai", useUnmergedTree = true).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
    }

    @Test
    fun `room catalog searches companies and browses paginated company medicines`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = MediDeskRepository(
            dao = AppDatabase.getInstance(context).medicineDao(),
            settingsStore = SettingsStore(context),
        )

        val companies = repo.searchRoomCompanies("Square", limit = 20)
        assertTrue("Expected Square companies in Room catalog", companies.isNotEmpty())
        val square = companies.first()
        assertTrue("Expected Square Pharmaceuticals name, got ${square.name}", square.name.contains("Square", ignoreCase = true))
        assertTrue("Expected positive brandCount", square.brandCount >= 2)

        val forms = repo.getRoomCompanyDosageForms(square.name)
        assertTrue("Expected dosage forms for Square", forms.isNotEmpty())

        val (total, page1) = repo.browseRoomCompanyMedicines(
            manufacturer = square.name,
            rawFilter = "",
            dosageForm = null,
            sortByGeneric = false,
            limit = 15,
            offset = 0,
        )
        assertTrue("Expected >= 2 total medicines, got $total", total >= 2)
        assertTrue(page1.isNotEmpty())

        val (filteredTotal, filtered) = repo.browseRoomCompanyMedicines(
            manufacturer = square.name,
            rawFilter = "Seclo",
            dosageForm = null,
            sortByGeneric = false,
            limit = 20,
            offset = 0,
        )
        assertTrue("Expected Seclo under Square, got $filteredTotal", filteredTotal > 0)
        assertTrue(filtered.any { it.brandName.contains("Seclo", ignoreCase = true) })
    }

    @Test
    fun `company search button searches companies and browses their medicines into detail view`() {
        ensureDashboardVisible()
        composeRule.onNodeWithTag("big_btn_company_search").performScrollTo().assertIsDisplayed().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("company_card_0").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("medicine_search_input").performScrollTo().performTextInput("Square")
        composeRule.onNodeWithTag("medicine_search_submit_button").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("Square", substring = true, ignoreCase = true)
                .fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("company_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("company_card_0").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("selected_company_heading").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithTag("company_medicine_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("selected_company_heading").performScrollTo().assertIsDisplayed()

        // Filter inside company medicines and open detail view
        composeRule.onNodeWithTag("company_medicine_filter_input").performScrollTo().performTextInput("Seclo")
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("company_medicine_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("company_medicine_card_0").performScrollTo().performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("detail_hero_brand_heading").assertIsDisplayed()

        // Back pops Detail -> Selected Company -> Company Directory -> Dashboard
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("selected_company_heading").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("company_card_0").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("big_btn_company_search").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun `verifyDatabaseIntegrity reports Room counts and Settings exposes manual catalog builder`(): Unit = runBlocking {
        ensureDashboardVisible()

        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_build_catalog_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_verified_db_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("settings_verify_all_dbs_button").performScrollTo().assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("settings_db_integrity_badge").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("settings_db_integrity_badge").assertIsDisplayed()
    }

    companion object {
        private fun sampleCatalog(): List<MedicineEntity> {
            val now = System.currentTimeMillis()
            val montelukastBrands = listOf(
                Triple("Monas", "The ACME Laboratories Ltd.", 16.0),
                Triple("Xyflo", "Radiant Pharmaceuticals Ltd.", 19.20),
                Triple("Mirest", "Square Pharmaceuticals PLC", 15.0),
                Triple("Montair", "Incepta Pharmaceuticals Ltd.", 12.50),
                Triple("Monocast", "Beximco Pharmaceuticals PLC", 14.0),
                Triple("Rovast", "Opsonin Pharma Ltd.", 11.0),
                Triple("Montene", "Renata PLC", 15.50),
                Triple("Lukas", "Healthcare Pharmaceuticals Ltd.", 14.50),
                Triple("Odmon", "Renata PLC", 16.0),
                Triple("Arokast", "Aristopharma Ltd.", 13.0),
                Triple("Trilukast", "Eskayef Pharmaceuticals Ltd.", 15.0),
                Triple("Montex", "Drug International Ltd.", 10.50),
            ).mapIndexed { idx, (brand, company, price) ->
                MedicineEntity(
                    id = "medex_mont_${idx + 1}",
                    brandName = brand,
                    strength = "10 mg",
                    dosageForm = "Tablet",
                    genericName = "Montelukast Sodium",
                    manufacturer = company,
                    unitPriceBdt = price,
                    stripPriceBdt = price * 10.0,
                    packInfo = "(30's pack: ৳ ${String.format(java.util.Locale.US, "%.2f", price * 30.0)})",
                    indication = "Prophylaxis and chronic treatment of asthma and allergic rhinitis.",
                    adultDose = "10 mg once daily in the evening.",
                    childDose = "Use 4 mg or 5 mg chewable tablet.",
                    lastUpdated = now,
                    source = "MedEx BD",
                )
            }
            return montelukastBrands + listOf(
                MedicineEntity(
                    id = "medex_napa_500",
                    brandName = "Napa",
                    strength = "500 mg",
                    dosageForm = "Tablet",
                    genericName = "Paracetamol",
                    manufacturer = "Beximco Pharmaceuticals PLC",
                    unitPriceBdt = 1.20,
                    stripPriceBdt = 12.0,
                    packInfo = "(510's pack: ৳ 612.00)",
                    indication = "Fever, mild to moderate pain.",
                    adultDose = "500-1000 mg every 4-6 hours.",
                    lastUpdated = now,
                    source = "MedEx BD",
                ),
                MedicineEntity(
                    id = "medex_seclo_20",
                    brandName = "Seclo",
                    strength = "20 mg",
                    dosageForm = "Capsule",
                    genericName = "Omeprazole",
                    manufacturer = "Square Pharmaceuticals PLC",
                    unitPriceBdt = 6.0,
                    stripPriceBdt = 60.0,
                    packInfo = "(10's strip)",
                    indication = "GERD, peptic ulcer disease.",
                    adultDose = "20 mg once daily before breakfast.",
                    lastUpdated = now,
                    source = "MedEx BD",
                ),
            )
        }
    }
}
