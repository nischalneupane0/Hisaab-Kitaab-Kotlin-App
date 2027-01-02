package com.hisaabkitaab.app.core.math

import org.junit.Assert.*
import org.junit.Test

class ExchangeRateServiceTest {
    @Test
    fun `parses NRB app-rate payload with exact INR peg and mid-rates for floating currencies`() {
        val sampleNrbJson = """
            [
              {"iso3":"INR","name":"Indian Rupee","unit":100,"buy":"160.00","sell":"160.15","date":"2027-01-02"},
              {"iso3":"USD","name":"U.S. Dollar","unit":1,"buy":"149.40","sell":"150.00","date":"2027-01-02"},
              {"iso3":"EUR","name":"European Euro","unit":1,"buy":"157.48","sell":"158.12","date":"2027-01-02"},
              {"iso3":"JPY","name":"Japanese Yen","unit":10,"buy":"9.17","sell":"9.20","date":"2027-01-02"},
              {"iso3":"KRW","name":"South Korean Won","unit":100,"buy":"11.23","sell":"11.27","date":"2027-01-02"}
            ]
        """.trimIndent()

        val parsed = ExchangeRateService.parseNrbAppRates(sampleNrbJson, "2027-01-02")
        assertNotNull(parsed)
        parsed!!
        assertEquals("2027-01-02", parsed.date)
        assertEquals("NRB", parsed.source)
        assertTrue(parsed.isLive)

        assertEquals(1.0, parsed.rateToNpr("NPR")!!, 0.000001)
        assertEquals(1.60, parsed.rateToNpr("INR")!!, 0.000001)
        assertEquals(149.70, parsed.rateToNpr("USD")!!, 0.000001)
        assertEquals(157.80, parsed.rateToNpr("EUR")!!, 0.000001)
        assertEquals(0.9185, parsed.rateToNpr("JPY")!!, 0.000001)
        assertEquals(0.1125, parsed.rateToNpr("KRW")!!, 0.000001)
    }

    @Test
    fun `parses Open ER API NPR-based payload by inverting rates to NPR`() {
        val sampleErJson = """
            {
              "result": "success",
              "rates": {
                "NPR": 1,
                "INR": 0.625,
                "USD": 0.006672,
                "EUR": 0.006318,
                "GBP": 0.005261
              }
            }
        """.trimIndent()

        val parsed = ExchangeRateService.parseOpenErRates(sampleErJson, "2027-01-02")
        assertNotNull(parsed)
        parsed!!
        assertEquals(1.60, parsed.rateToNpr("INR")!!, 0.000001)
        assertEquals(149.880096, parsed.rateToNpr("USD")!!, 0.001)
        assertEquals(158.277936, parsed.rateToNpr("EUR")!!, 0.001)
    }

    @Test
    fun `converts INR, USD, JPY, and NPR amounts cleanly into exact NPR paisa`() {
        val rates = NprExchangeRates(
            date = "2027-01-02",
            source = "NRB",
            ratesToNpr = mapOf(
                "NPR" to 1.0,
                "INR" to 1.60,
                "USD" to 149.70,
                "JPY" to 0.9185,
            ),
        )

        // Rs 250.50 NPR stays exact
        assertEquals(25050L, ExchangeRateService.convertToTargetMinorUnits("250.50", "NPR", "NPR", rates))

        // ₹100 INR -> Rs 160.00 NPR (16000 paisa)
        assertEquals(16000L, ExchangeRateService.convertToTargetMinorUnits("100", "INR", "NPR", rates))

        // ₹250.50 INR -> Rs 400.80 NPR (40080 paisa)
        assertEquals(40080L, ExchangeRateService.convertToTargetMinorUnits("250.50", "INR", "NPR", rates))

        // $10 USD -> Rs 1,497.00 NPR (149700 paisa)
        assertEquals(149700L, ExchangeRateService.convertToTargetMinorUnits("10", "USD", "NPR", rates))

        // ¥1000 JPY -> Rs 918.50 NPR (91850 paisa)
        assertEquals(91850L, ExchangeRateService.convertToTargetMinorUnits("1000", "JPY", "NPR", rates))
    }

    @Test
    fun `supportedCurrencies places NPR first and INR second with distinct symbols`() {
        val list = CurrencyFormatter.supportedCurrencies
        assertEquals("NPR", list[0].code)
        assertEquals("Rs", list[0].symbol.trim())
        assertEquals("INR", list[1].code)
        assertEquals("₹", list[1].symbol.trim())
        assertNotEquals(list[0].symbol.trim(), list[1].symbol.trim())
    }

    @Test
    fun `parses NRB historical date rates payload and formats intraday timestamp`() {
        val sampleHistoricalJson = """
            {
              "data": {
                "payload": [
                  {
                    "date": "2027-01-01",
                    "published_on": "2027-01-01 00:00:09",
                    "modified_on": "2026-12-31 15:52:52",
                    "rates": [
                      {"currency":{"iso3":"INR","unit":100},"buy":"160.00","sell":"160.15"},
                      {"currency":{"iso3":"USD","unit":1},"buy":"149.24","sell":"149.84"},
                      {"currency":{"iso3":"EUR","unit":1},"buy":"158.24","sell":"158.88"},
                      {"currency":{"iso3":"GBP","unit":1},"buy":"189.85","sell":"190.61"}
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = ExchangeRateService.parseNrbHistoricalRates(sampleHistoricalJson, "2027-01-01")
        assertNotNull(parsed)
        parsed!!
        assertEquals("2027-01-01", parsed.date)
        assertEquals(1.60, parsed.rateToNpr("INR")!!, 0.000001)
        assertEquals(149.54, parsed.rateToNpr("USD")!!, 0.000001)
        assertEquals("2027-01-01 00:00 NPT", parsed.displayStamp())

        val intradayModified = parsed.copy(modifiedOn = "2027-01-01 14:30:00")
        assertEquals("2027-01-01 14:30 NPT", intradayModified.displayStamp())
    }
}
