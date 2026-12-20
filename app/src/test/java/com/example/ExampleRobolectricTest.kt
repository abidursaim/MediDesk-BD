package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OfflineCatalogDatabase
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
    fun `read string from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertTrue("Expected non-blank app_name", appName.isNotBlank())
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
    fun `brand search opens variant list and detail view`() {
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
        composeRule.onNodeWithTag("medicine_detail_dashboard").assertIsDisplayed()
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
