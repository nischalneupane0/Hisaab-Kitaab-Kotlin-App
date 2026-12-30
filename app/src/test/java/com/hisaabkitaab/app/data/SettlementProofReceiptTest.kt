package com.hisaabkitaab.app.data

import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.core.security.SecurityValidators
import com.hisaabkitaab.app.data.model.ProofUploadResponse
import com.hisaabkitaab.app.data.model.SettlementListResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettlementProofReceiptTest {

    private val json = HisaabKitaabApp.sharedJson

    @Test
    fun `receiver deserializes settlement proofUrl and preserves it when confirming receipt`() {
        val rawApiJson = """
            {
              "settlements": [
                {
                  "id": "60896efe-4422-433f-8ab6-d28041da90ab",
                  "groupId": "grp-001",
                  "fromMemberId": "mem-payer",
                  "toMemberId": "mem-receiver",
                  "amount": 50000,
                  "paymentMethod": "ESEWA",
                  "note": "eSewa Ref #998877",
                  "status": "PENDING",
                  "createdByMemberId": "mem-payer",
                  "confirmedByMemberId": null,
                  "confirmedAt": null,
                  "createdAt": "2026-12-30T15:19:41.000Z",
                  "proofUrl": "/api/v1/settlement-proofs/60896efe-4422-433f-8ab6-d28041da90ab?v=151941426Z&exp=1798730381&sig=b2dd7ae14acb1af6efa48c48d5eaa6a41ffc6fbe08fce02f9714db221114f74e"
                },
                {
                  "id": "cash-no-proof",
                  "groupId": "grp-001",
                  "fromMemberId": "mem-payer",
                  "toMemberId": "mem-receiver",
                  "amount": 25000,
                  "paymentMethod": "CASH",
                  "note": "",
                  "status": "CONFIRMED",
                  "createdByMemberId": "mem-receiver",
                  "confirmedByMemberId": "mem-receiver",
                  "confirmedAt": "2026-12-30T15:20:00.000Z",
                  "createdAt": "2026-12-30T15:20:00.000Z",
                  "proofUrl": null
                }
              ]
            }
        """.trimIndent()

        val parsed = json.decodeFromString(SettlementListResponse.serializer(), rawApiJson)
        assertEquals(2, parsed.settlements.size)

        val pendingWithProof = parsed.settlements[0]
        assertNotNull(pendingWithProof.proofUrl)
        assertTrue(pendingWithProof.proofUrl!!.startsWith("/api/v1/settlement-proofs/"))

        // Simulate receiver tapping "Confirm Received" in GroupDetailScreen
        val confirmedForReceipt = pendingWithProof.copy(
            status = "CONFIRMED",
            confirmedAt = "2026-12-30T15:21:00.000Z",
            confirmedByMemberId = "mem-receiver",
        )
        assertEquals("CONFIRMED", confirmedForReceipt.status)
        assertEquals(pendingWithProof.proofUrl, confirmedForReceipt.proofUrl)

        // Verify resolved HTTPS image URL used by PaymentReceiptDialog -> AsyncImage
        val resolvedUrl = "${BuildConfig.API_BASE_URL.trimEnd('/')}${confirmedForReceipt.proofUrl}"
        assertTrue(SecurityValidators.isHttpsUrl(resolvedUrl))
        assertTrue(resolvedUrl.contains("/api/v1/settlement-proofs/60896efe-4422-433f-8ab6-d28041da90ab"))

        // Cash settlement without proof deserializes cleanly with null proofUrl
        assertNull(parsed.settlements[1].proofUrl)
    }

    @Test
    fun `proof upload response and screenshot compression bounds match API contract`() {
        val uploadRes = json.decodeFromString(
            ProofUploadResponse.serializer(),
            """{"proofUrl":"/api/v1/settlement-proofs/abc?v=123&exp=9999999999&sig=deadbeef"}""",
        )
        assertTrue(uploadRes.proofUrl.startsWith("/api/v1/settlement-proofs/"))

        // Tall phone payment screenshot (1080x2400) scales cleanly to 576x1280 without cropping
        assertEquals(576 to 1280, CoverImageCompressor.computeScaledDimensions(1080, 2400, CoverImageCompressor.PROOF_PRIMARY_MAX_EDGE))
        // Compressor caps stay strictly below 280 KB API limit
        assertTrue(CoverImageCompressor.PROOF_SOFT_TARGET_BYTES < CoverImageCompressor.PROOF_HARD_MAX_BYTES)
        assertTrue(CoverImageCompressor.PROOF_HARD_MAX_BYTES < 280 * 1024)
    }
}
