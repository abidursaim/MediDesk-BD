package com.example

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.MedicineEntity
import com.example.data.remote.RemoteCatalogSyncClient
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatalogSyncRobolectricTest {

    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `streaming catalog sync upserts Ziflo 19_20 preserves AI guide and skips older rows`(): Unit = runBlocking {
        val dao = db.medicineDao()
        val client = RemoteCatalogSyncClient()

        // Seed an existing Ziflo record with cached AI clinical guide and older timestamp
        dao.upsertCatalogMedicines(
            listOf(
                MedicineEntity(
                    id = "medex_ziflo_10",
                    brandName = "Ziflo",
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
                    source = "Auto-Sync DB",
                ),
            ),
        )

        val json = """
            {"schemaVersion":1,"generatedAt":"2026-12-26T00:00:00Z","totalCount":2,"medicines":[
              {"id":"medex_ziflo_10","brandName":"Ziflo","dosageForm":"Tablet","strength":"10 mg","genericName":"Montelukast Sodium","manufacturer":"Radiant Pharmaceuticals Ltd.","unitPriceBdt":19.2,"stripPriceBdt":192.0,"packInfo":"10's strip","sourceUrl":"https://medex.com.bd/search?search=Ziflo+10","lastUpdated":1766707200000,"source":"Auto-Sync DB"},
              {"id":"medex_monas_10","brandName":"Monas","dosageForm":"Tablet","strength":"10 mg","genericName":"Montelukast Sodium","manufacturer":"The ACME Laboratories Ltd.","unitPriceBdt":17.5,"stripPriceBdt":175.0,"packInfo":"10's strip","sourceUrl":"https://medex.com.bd/search?search=Monas+10","lastUpdated":1766707200000,"source":"Auto-Sync DB"}
            ]}
        """.trimIndent()

        val result = client.parseAndUpsertStream(
            inputStream = ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)),
            dao = dao,
            remoteUrl = "https://raw.githubusercontent.com/abidursaim/MediDesk-BD/main/data/medicines.json",
            batchSize = 1,
        )

        assertEquals(2, result.syncedCount)
        assertEquals(0, result.skippedOlderCount)
        assertEquals(2, result.totalInRoom)

        val ziflo = dao.getCatalogMedicinesByIds(listOf("medex_ziflo_10")).firstOrNull()
        assertNotNull(ziflo)
        assertEquals(19.2, ziflo!!.unitPriceBdt, 0.001)
        assertEquals(192.0, ziflo.stripPriceBdt ?: 0.0, 0.001)
        assertEquals("Cached asthma prophylaxis", ziflo.indication)
        assertEquals("Take in the evening", ziflo.counselingNote)

        // Attempt to overwrite with an older payload — must skip
        val staleJson = """
            {"schemaVersion":1,"totalCount":1,"medicines":[
              {"id":"medex_ziflo_10","brandName":"Ziflo","dosageForm":"Tablet","strength":"10 mg","genericName":"Montelukast Sodium","manufacturer":"Radiant Pharmaceuticals Ltd.","unitPriceBdt":15.0,"lastUpdated":1700000000000,"source":"Auto-Sync DB"}
            ]}
        """.trimIndent()
        val staleRes = client.parseAndUpsertStream(
            inputStream = ByteArrayInputStream(staleJson.toByteArray(Charsets.UTF_8)),
            dao = dao,
            remoteUrl = "https://raw.githubusercontent.com/abidursaim/MediDesk-BD/main/data/medicines.json",
        )
        assertEquals(0, staleRes.syncedCount)
        assertEquals(1, staleRes.skippedOlderCount)
        val stillFresh = dao.getCatalogMedicinesByIds(listOf("medex_ziflo_10")).first()
        assertEquals(19.2, stillFresh.unitPriceBdt, 0.001)

        val alternatives = dao.findAlternativesByGeneric("Montelukast Sodium", limit = 10)
        assertTrue(alternatives.size == 2)
    }
}
