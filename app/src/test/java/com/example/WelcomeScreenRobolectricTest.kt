package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.OfflineCatalogDatabase
import com.example.data.local.SettingsStore
import com.example.ui.viewmodel.MediDeskViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
class WelcomeScreenRobolectricTest {

    private val composeRule = createAndroidComposeRule<MainActivity>()

    private val testEnvironmentRule = object : TestWatcher() {
        override fun starting(description: Description) {
            MediDeskViewModel.disableBackgroundNetworkSyncForTests = true
        }

        override fun finished(description: Description) {
            MediDeskViewModel.disableBackgroundNetworkSyncForTests = false
        }
    }

    @get:Rule
    val ruleChain: RuleChain = RuleChain.outerRule(testEnvironmentRule).around(composeRule)

    @Test
    fun `internal bundled catalog is removed and starts empty safely`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalogDb = OfflineCatalogDatabase(context)
        assertFalse("Expected no bundled internal database asset", catalogDb.hasInstalledCatalog())
        assertNull(catalogDb.ensureReady())
        assertEquals(0, catalogDb.getStats().brandCount)
        assertTrue(catalogDb.searchByBrand("Monas").isEmpty())
        assertTrue(catalogDb.searchByGeneric("Paracetamol").isEmpty())
        assertTrue(catalogDb.searchCompanies("").isEmpty())
    }

    @Test
    fun `welcome screen supports letter selection language toggle and enters empty dashboard on skip`() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("welcome_screen").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("welcome_title").assertIsDisplayed()
        composeRule.onNodeWithTag("builder_scope_all").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("builder_scope_selected").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_download_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("welcome_skip_button").performScrollTo().assertIsDisplayed()

        // Switch builder scope to Selected Letters and toggle letter M
        composeRule.onNodeWithTag("builder_scope_selected").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("builder_letter_m").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("builder_letter_m").performScrollTo().performClick()
        composeRule.onNodeWithTag("welcome_download_button").performScrollTo().assertIsEnabled()

        // Toggle language right on Welcome Screen
        composeRule.onNodeWithTag("welcome_language_toggle").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("স্বাগতম", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        // Toggle back to English
        composeRule.onNodeWithTag("welcome_language_toggle").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Welcome to MediDesk", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        // Skip into dashboard and verify welcome_completed persisted + zero-DB onboarding card appears
        composeRule.onNodeWithTag("welcome_skip_button").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("empty_db_onboarding_card").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("empty_db_build_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("empty_db_live_search_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("dashboard_update_db_button").performScrollTo().assertIsDisplayed()

        val freshStore = SettingsStore(composeRule.activity.applicationContext)
        val persisted = runBlocking(Dispatchers.IO) {
            withTimeoutOrNull(5_000) {
                freshStore.welcomeCompletedFlow.first { it }
            } == true
        }
        assertTrue("Expected welcome_completed to persist as true", persisted)
    }
}
