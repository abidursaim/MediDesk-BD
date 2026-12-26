package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MedicineEntity
import com.example.data.local.SettingsStore
import com.example.data.model.AlternativeBrand
import com.example.data.model.VariantSuggestion
import com.example.data.remote.MultiSourceMedicineFetcher
import com.example.data.remote.OnDeviceCatalogBuilder
import com.example.data.repository.MediDeskRepository
import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatalogSyncRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `onDeviceCatalogBuilder parses MedEx index HTML preserves manual verified prices and clinical guides`(): Unit =
        runBlocking {
            val dao = db.medicineDao()
            val builder = OnDeviceCatalogBuilder()

            // Seed Xyflo (older non-manual row with cached AI clinical guide) and Monas (Manual Verified)
            dao.upsertCatalogMedicines(
                listOf(
                    MedicineEntity(
                        id = "medex_22639",
                        brandName = "Xyflo",
                        strength = "10 mg",
                        dosageForm = "Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "Radiant Pharmaceuticals Ltd.",
                        unitPriceBdt = 16.0,
                        stripPriceBdt = 160.0,
                        packInfo = "10's strip",
                        indication = "Cached asthma prophylaxis",
                        adultDose = "10 mg once daily",
                        childDose = "Use 4 mg/5 mg chewable",
                        counselingNote = "Take in the evening",
                        lastUpdated = 1_700_000_000_000L,
                        source = "MedEx BD",
                    ),
                    MedicineEntity(
                        id = "medex_1234",
                        brandName = "Monas",
                        strength = "10 mg",
                        dosageForm = "Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "The ACME Laboratories Ltd.",
                        unitPriceBdt = 20.0,
                        stripPriceBdt = 200.0,
                        packInfo = "10's strip",
                        lastUpdated = 1_750_000_000_000L,
                        source = "Manual Verified",
                    ),
                ),
            )

            val html = """
                <html><body>
                  <a class="hoverable-block" href="https://medex.com.bd/brands/22639/xyflo-10-mg-tablet">
                    <div class="col-xs-12 data-row-top">Xyflo <span class="inline-dosage-form">Tablet</span></div>
                    <div class="col-xs-12 data-row-strength"><span class="grey-ligten">10 mg</span></div>
                    <div class="col-xs-12">Montelukast Sodium</div>
                    <div class="col-xs-12 data-row-company">Radiant Pharmaceuticals Ltd.</div>
                    <div class="col-xs-12">Unit Price: ৳ 19.20 • 10's strip</div>
                  </a>
                  <a class="hoverable-block" href="https://medex.com.bd/brands/1234/monas-10-mg-tablet">
                    <div class="col-xs-12 data-row-top">Monas <span class="inline-dosage-form">Tablet</span></div>
                    <div class="col-xs-12 data-row-strength"><span class="grey-ligten">10 mg</span></div>
                    <div class="col-xs-12">Montelukast Sodium</div>
                    <div class="col-xs-12 data-row-company">The ACME Laboratories Ltd.</div>
                    <div class="col-xs-12">Unit Price: ৳ 16.00 • 10's strip</div>
                  </a>
                  <ul class="pagination">
                    <li><a href="https://medex.com.bd/brands?alpha=x&amp;page=2">2</a></li>
                  </ul>
                </body></html>
            """.trimIndent()

            val doc = Jsoup.parse(html, "https://medex.com.bd/brands?alpha=x&page=1")
            val parsed = OnDeviceCatalogBuilder.parseMedExBrandIndexDocument(doc)
            assertEquals(2, parsed.size)
            assertTrue(OnDeviceCatalogBuilder.hasNextPageLink(doc, 1))
            assertFalse(OnDeviceCatalogBuilder.hasNextPageLink(doc, 2))

            val (upserted, skipped) = builder.flushBatchPreservingManual(dao, parsed)
            assertEquals(1, upserted)
            assertEquals(1, skipped)

            val xyflo = dao.getCatalogMedicineById("medex_22639")
            assertNotNull(xyflo)
            assertEquals(19.2, xyflo!!.unitPriceBdt, 0.001)
            assertEquals(192.0, xyflo.stripPriceBdt ?: 0.0, 0.001)
            assertEquals("Cached asthma prophylaxis", xyflo.indication)
            assertEquals("Take in the evening", xyflo.counselingNote)

            // Manual Verified Monas price (20.0) must remain untouched
            val monas = dao.getCatalogMedicineById("medex_1234")
            assertNotNull(monas)
            assertEquals("Manual Verified", monas!!.source)
            assertEquals(20.0, monas.unitPriceBdt, 0.001)
        }

    @Test
    fun `multiSourceMedicineFetcher expands phonetic aliases and sorts alternatives by lowest price`() {
        val aliases = MultiSourceMedicineFetcher.expandPhoneticAliases("Ziflo 10 mg")
        assertTrue(aliases.any { it.equals("Xyflo 10 mg", ignoreCase = true) })

        assertTrue(MultiSourceMedicineFetcher.isPhoneticEquivalentBrand("Ziflo", "Xyflo"))
        assertFalse(MultiSourceMedicineFetcher.isPhoneticEquivalentBrand("Ziflo", "Monas"))

        val unsorted = listOf(
            AlternativeBrand("Xyflo", "10 mg Tablet", "Radiant", "৳19.20/pc", null, priceUncertain = false),
            AlternativeBrand("UnknownBrand", "10 mg Tablet", "Other", "Price unavailable", null, priceUncertain = true),
            AlternativeBrand("Montair", "10 mg Tablet", "Incepta", "৳12.50/pc", null, priceUncertain = false),
            AlternativeBrand("Monas", "10 mg Tablet", "ACME", "৳16.00/pc", null, priceUncertain = false),
        )
        val sorted = MultiSourceMedicineFetcher.sortAlternativesByLowestPrice(unsorted)
        assertEquals(listOf("Montair", "Monas", "Xyflo", "UnknownBrand"), sorted.map { it.brandName })
    }

    @Test
    fun `room catalog starts empty and repository sorts same-generic alternatives by lowest price`(): Unit =
        runBlocking {
            val dao = db.medicineDao()
            val repo = MediDeskRepository(
                dao = dao,
                settingsStore = SettingsStore(context),
            )

            assertEquals(0, repo.getCatalogMedicineCount())

            dao.upsertCatalogMedicines(
                listOf(
                    MedicineEntity(
                        id = "medex_xyflo_10",
                        brandName = "Xyflo",
                        strength = "10 mg",
                        dosageForm = "Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "Radiant Pharmaceuticals Ltd.",
                        unitPriceBdt = 19.2,
                    ),
                    MedicineEntity(
                        id = "medex_monas_10",
                        brandName = "Monas",
                        strength = "10 mg",
                        dosageForm = "Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "The ACME Laboratories Ltd.",
                        unitPriceBdt = 16.0,
                    ),
                    MedicineEntity(
                        id = "medex_montair_10",
                        brandName = "Montair",
                        strength = "10 mg",
                        dosageForm = "Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "Incepta Pharmaceuticals Ltd.",
                        unitPriceBdt = 12.5,
                    ),
                    MedicineEntity(
                        id = "medex_unpriced_10",
                        brandName = "AroAir",
                        strength = "10 mg",
                        dosageForm = "Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "Sample Pharma",
                        unitPriceBdt = 0.0,
                    ),
                    MedicineEntity(
                        id = "medex_montair_5",
                        brandName = "Montair",
                        strength = "5 mg",
                        dosageForm = "Chewable Tablet",
                        genericName = "Montelukast Sodium",
                        manufacturer = "Incepta Pharmaceuticals Ltd.",
                        unitPriceBdt = 8.0,
                    ),
                ),
            )

            val record = repo.getRoomCatalogDetail(
                VariantSuggestion(
                    brandName = "Xyflo",
                    genericName = "Montelukast Sodium",
                    strength = "10 mg",
                    dosageForm = "Tablet",
                ),
            )
            assertNotNull(record)
            assertEquals(
                listOf("Montair", "Monas", "Xyflo", "AroAir"),
                record!!.detail.alternatives.map { it.brandName },
            )
        }
}
