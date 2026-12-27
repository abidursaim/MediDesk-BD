package com.example

import com.example.data.model.VariantSuggestion
import com.example.data.remote.AroggaJsonLdParser
import com.example.data.remote.MedEasyJsonParser
import com.example.data.remote.MedExHtmlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MultiSourceCatalogTests {

    @Test
    fun medExAlternateBrandsParsesDataPriceAndNormalizesHttps() {
        val html = """
            <table>
              <tr class="brand-row" data-href="http://medex.com.bd/brands/1234/napa-500-mg-tablet" data-name="Napa" data-strength="500 mg" data-price="1.20">
                <td>Napa</td><td>Tablet</td><td>500 mg</td><td>Beximco Pharmaceuticals Ltd.</td><td></td>
              </tr>
            </table>
        """.trimIndent()

        val rows = MedExHtmlParser.parseAlternateBrandsPage(html)
        assertEquals(1, rows.size)
        assertEquals("https://medex.com.bd/brands/1234/napa-500-mg-tablet", rows[0].url)
        assertEquals("Napa", rows[0].brandName)
        assertEquals("৳1.20/pc", rows[0].unitPriceDisplay)
    }

    @Test
    fun medExParsesGenericIndexAndBrandCards() {
        val genHtml = """
            <a href="http://medex.com.bd/generics/1/paracetamol"><div class="data-row-top">Paracetamol</div></a>
            <a href="https://medex.com.bd/generics/2/azithromycin"><div class="data-row-top">Azithromycin</div></a>
        """.trimIndent()
        val generics = MedExHtmlParser.parseGenericIndexHtml(genHtml)
        assertEquals(2, generics.size)
        assertEquals("https://medex.com.bd/generics/1/paracetamol", generics[0].first)
        assertEquals("Paracetamol", generics[0].second)

        val cardHtml = """
            <a href="http://medex.com.bd/brands/99/ashwagandha" class="hoverable-block brand-card">
              <div class="data-row-top">Ashwagandha <span class="inline-dosage-form">Capsule</span></div>
              <div class="data-row-strength">500 mg</div>
              <div class="data-row-generic">Withania somnifera</div>
              <div class="data-row-company">Hamdard</div>
            </a>
        """.trimIndent()
        val cards = MedExHtmlParser.parseBrandCardsHtml(cardHtml)
        assertEquals(1, cards.size)
        assertEquals("https://medex.com.bd/brands/99/ashwagandha", cards[0].url)
        assertEquals("Ashwagandha", cards[0].brandName)
        assertEquals("Capsule", cards[0].dosageForm)
        assertEquals("Hamdard", cards[0].manufacturer)
    }

    @Test
    fun medEasyParsesDetailAndListingNextDataJson() {
        val detailHtml = """
            <html><head></head><body>
            <script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "productInfo": {
                    "medicine_name": "Seclo",
                    "strength": "20 mg",
                    "category_name": "Capsule",
                    "generic_name": "Omeprazole",
                    "manufacturer_name": "Square Pharmaceuticals PLC",
                    "unit_prices": [
                      {"unit": "10's Strip", "unit_size": 10, "price": 60.0}
                    ]
                  },
                  "productDetails": {
                    "medicine_details": {
                      "indication": "Peptic ulcer disease\nGERD",
                      "adult_dose": "20 mg once daily",
                      "side_effects": "Headache, nausea"
                    }
                  }
                }
              }
            }
            </script>
            </body></html>
        """.trimIndent()

        val bundle = MedEasyJsonParser.parseMedicineDetailPage(
            html = detailHtml,
            sourceUrl = "https://medeasy.health/medicines/seclo-20-mg-capsule",
            requested = VariantSuggestion("Seclo", "Omeprazole", "20 mg", "Capsule"),
        )
        assertNotNull(bundle)
        assertEquals("৳6.00/pc", bundle!!.detail.approxMrpBdt)
        assertEquals("10's Strip: ৳ 60.00", bundle.detail.packInfo)
        assertEquals("20 mg once daily", bundle.detail.adultDose.summary)
        assertTrue(bundle.detail.uses.contains("GERD"))

        val listHtml = """
            <script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "medicines": [
                    {
                      "slug": "napa-extra-500-mg-tablet",
                      "medicine_name": "Napa Extra",
                      "generic_name": "Paracetamol + Caffeine",
                      "strength": "500 mg+65 mg",
                      "category_name": "Tablet",
                      "manufacturer_name": "Beximco",
                      "unit_prices": [{"unit": "12's Strip", "unit_size": 12, "price": 30.0}]
                    }
                  ]
                }
              }
            }
            </script>
        """.trimIndent()
        val items = MedEasyJsonParser.parseListingPage(listHtml)
        assertEquals(1, items.size)
        assertEquals("৳2.50/pc", items[0].unitPriceDisplay)
        assertEquals("https://medeasy.health/medicines/napa-extra-500-mg-tablet", items[0].url)
    }

    @Test
    fun aroggaParsesProductJsonLdAndRejectsWrongStrength() {
        val html = """
            <script type="application/ld+json">
            {
              "@context": "https://schema.org",
              "@type": "Product",
              "name": "Napa 500 mg Tablet",
              "brand": {"@type": "Brand", "name": "Beximco"},
              "offers": {"@type": "Offer", "price": "1.20", "priceCurrency": "BDT"}
            }
            </script>
        """.trimIndent()

        val match = AroggaJsonLdParser.parseProductPage(
            html = html,
            sourceUrl = "https://www.arogga.com/product/123/napa-500-mg",
            requested = VariantSuggestion("Napa", "Paracetamol", "500 mg", "Tablet"),
        )
        assertNotNull(match)
        assertEquals("৳1.20", match!!.detail.approxMrpBdt)

        val mismatch = AroggaJsonLdParser.parseProductPage(
            html = html,
            sourceUrl = "https://www.arogga.com/product/123/napa-500-mg",
            requested = VariantSuggestion("Napa", "Paracetamol", "250 mg", "Syrup"),
        )
        assertNull(mismatch)
    }

    @Test
    fun aroggaV3ApiParserExtractsUnitAndStripPricingAndRejectsWrongGeneric() {
        val json = """
            {
              "status": "success",
              "total": 1,
              "data": [
                {
                  "p_id": 12474,
                  "p_name": "Napa 500",
                  "p_name_bn": "নাপা ৫০০",
                  "p_strength": "500mg",
                  "p_form": "Tablet",
                  "p_generic_name": "Paracetamol",
                  "p_brand": "Beximco Pharmaceuticals Ltd.",
                  "p_short_description": "Used to reduce fever and relieve mild to moderate pain.",
                  "p_rx_req": 0,
                  "p_cold": 0,
                  "pv": [
                    {
                      "pv_mrp": 1.2,
                      "pv_b2c_mrp": 12,
                      "pu_base_unit_label": "Tablet",
                      "pu_b2c_sales_unit_label": "Strip",
                      "pu_b2c_base_unit_multiplier": 10,
                      "pv_stock_status": 1
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val bundle = com.example.data.remote.AroggaV3ApiParser.parseSingleProduct(
            rawJson = json,
            sourceUrl = "https://api.arogga.com/general/v3/search/?_product_id=12474",
            requested = VariantSuggestion("Napa", "Paracetamol", "500 mg", "Tablet"),
        )
        assertNotNull(bundle)
        assertEquals("Unit Price: ৳ 1.20", bundle!!.detail.approxMrpBdt)
        assertEquals("(10's Strip: ৳ 12.00)", bundle.detail.packInfo)
        assertTrue(bundle.detail.dataNote?.contains("Arogga BD") == true)
        assertTrue(bundle.detail.dataNote?.contains("নাপা ৫০০") == true)

        val wrongGeneric = com.example.data.remote.AroggaV3ApiParser.parseSingleProduct(
            rawJson = json,
            sourceUrl = "https://api.arogga.com/general/v3/search/?_product_id=12474",
            requested = VariantSuggestion("Napa", "Ibuprofen", "500 mg", "Tablet"),
        )
        assertNull(wrongGeneric)
    }

    @Test
    fun smartDgdaFuzzyMatcherLinksCommonNamingVariantsSafely() {
        assertTrue(
            com.example.data.remote.LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = VariantSuggestion("3 F 500", "Cefuroxime", "500 mg", "Tablet"),
                candidateBrand = "3-F",
                candidateStrength = "500 mg",
                candidateForm = "Film Coated Tablet",
                candidateGeneric = "Cefuroxime Axetil",
            ),
        )
        assertTrue(
            com.example.data.remote.LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = VariantSuggestion("3D CAPSULE", "Cholecalciferol", "20000 IU", "Capsule"),
                candidateBrand = "3D",
                candidateStrength = "20000 IU",
                candidateForm = "Capsule",
                candidateGeneric = "Cholecalciferol",
            ),
        )
        assertTrue(
            com.example.data.remote.LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = VariantSuggestion("3 Bion", "Vitamin B1 + B6 + B12", "100 mg + 200 mg + 200 mcg", "Tablet"),
                candidateBrand = "3Bion",
                candidateStrength = "200 mcg+200 mg+100 mg",
                candidateForm = "Tablet",
                candidateGeneric = "Vitamin B1, B6 & B12",
            ),
        )
        assertTrue(
            com.example.data.remote.LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = VariantSuggestion("0.9% Sodium Chloride", "Sodium Chloride", ".9 gm/100 ml", "Injection"),
                candidateBrand = "0.9% Sodium Chloride",
                candidateStrength = "9 mg/ml",
                candidateForm = "IV Infusion",
                candidateGeneric = "Sodium Chloride",
            ),
        )
        assertNull(
            com.example.data.remote.LiveMedicineCatalogClient.isSameMedicineMatch(
                requested = VariantSuggestion("Napa", "Paracetamol", "500 mg", "Tablet"),
                candidateBrand = "Napa",
                candidateStrength = "500 mg",
                candidateForm = "Tablet",
                candidateGeneric = "Metformin",
            ).takeIf { it },
        )
    }
}
