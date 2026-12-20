package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.local.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h915dp")
class ExampleRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `read string from context and verify app renamed to MediDesk`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("MediDesk", appName)
    }

    @Test
    fun `dashboard exposes Update DB quick action and About Developer dialog`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dashboard_update_db_button").assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_about_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("about_developer_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("about_developer_name", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("about_done_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("about_developer_dialog").fetchSemanticsNodes().size)
    }

    @Test
    fun `footer disclaimer is one-time and persists dismissed across screens and settings`() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("disclaimer_footer").assertIsDisplayed()
        composeRule.onAllNodesWithText("For pharmacy reference only", substring = true)[0].assertIsDisplayed()
        composeRule.onNodeWithTag("dismiss_disclaimer_button").assertIsDisplayed().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().size)
        val persisted = runBlocking {
            SettingsStore(ApplicationProvider.getApplicationContext()).disclaimerDismissedFlow.first()
        }
        assertTrue("Expected disclaimer_dismissed to persist as true", persisted)

        // Saving settings must not bring the one-time disclaimer back
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_save_button").performClick()
        composeRule.waitForIdle()
        assertEquals(0, composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().size)

        // Opening Brand -> Detail screen also stays clear of the dismissed disclaimer
        composeRule.onNodeWithTag("big_btn_brand_search").performClick()
        composeRule.onNodeWithTag("medicine_search_input").performTextInput("Monas")
        composeRule.onNodeWithTag("medicine_search_submit_button").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("variant_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("variant_card_0").performClick()
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("disclaimer_footer").fetchSemanticsNodes().size)
    }

    @Test
    fun `offline 51k database opens and searches by brand and generic`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = OfflineCatalogDatabase(context)
        val stats = db.getStats()
        assertTrue("Expected > 50,000 brands, got ${stats.brandCount}", stats.brandCount > 50_000)

        val brandHits = db.searchByBrand("Monas", limit = 10)
        assertTrue("Expected Monas hits in offline catalog", brandHits.isNotEmpty())
        assertTrue(
            "Expected Montelukast generic, got ${brandHits.first().genericName}",
            brandHits.first().genericName.contains("Montelukast", ignoreCase = true),
        )

        val genericHits = db.searchByGeneric("Montelukast", limit = 10)
        assertTrue("Expected Montelukast generic hits", genericHits.isNotEmpty())

        val detail = db.loadMedicineDetail(brandHits.first())
        assertTrue("Expected detail record for Monas", detail != null)
        assertTrue("Expected alternatives list", detail!!.detail.alternatives.isNotEmpty())
    }

    @Test
    fun `brand search shows brand large first then generic in detail view`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("big_btn_brand_search").performClick()
        composeRule.onNodeWithTag("medicine_search_input").performTextInput("Monas")
        composeRule.onNodeWithTag("medicine_search_submit_button").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("variant_card_0").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("variant_card_0").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("detail_hero_brand_heading").assertIsDisplayed()
        composeRule.onNodeWithTag("detail_hero_generic_sub").assertIsDisplayed()
    }

    @Test
    fun `generic search shows generic header and medicine list only`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("big_btn_generic_search").performClick()
        composeRule.onNodeWithTag("medicine_search_input").performTextInput("Montelukast")
        composeRule.onNodeWithTag("medicine_search_submit_button").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("generic_group_header").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithTag("generic_group_header")[0].assertIsDisplayed()
        composeRule.onNodeWithTag("variant_card_0").performClick()

        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithTag("medicine_detail_dashboard").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("detail_hero_generic_heading").assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodesWithTag("detail_hero_brand_heading").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Dosage Guide").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithText("Medicine Reasons Brief").fetchSemanticsNodes().size)
    }

    @Test
    fun `AI options stay hidden until OpenRouter API key is added and lock again if removed`() {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("big_btn_brand_search").assertIsDisplayed()
        composeRule.onNodeWithTag("big_btn_generic_search").assertIsDisplayed()

        // Ensure clean state without key
        assertEquals(0, composeRule.onAllNodesWithTag("big_btn_ai_search").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("big_btn_ai_chatbot").fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("mode_chip_ai").fetchSemanticsNodes().size)

        // Add API key in Settings -> AI options unlock
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_api_key_input").performScrollTo().performTextInput("sk-or-v1-test-key")
        composeRule.onNodeWithTag("settings_save_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("big_btn_ai_search", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("big_btn_ai_search", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("big_btn_ai_chatbot", useUnmergedTree = true).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("mode_chip_ai", useUnmergedTree = true).assertIsDisplayed()

        // Remove API key -> AI options hide again cleanly
        composeRule.onNodeWithTag("settings_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_api_key_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("settings_save_button").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("big_btn_ai_search", useUnmergedTree = true).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(0, composeRule.onAllNodesWithTag("big_btn_ai_search", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("big_btn_ai_chatbot", useUnmergedTree = true).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodesWithTag("mode_chip_ai", useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
