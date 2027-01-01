package com.hisaabkitaab.app

import com.hisaabkitaab.app.core.banks.NepalBanks
import com.hisaabkitaab.app.core.media.CoverImageCompressor
import com.hisaabkitaab.app.core.update.AppUpdateChecker
import com.hisaabkitaab.app.data.local.LocalCacheStore
import com.hisaabkitaab.app.data.model.AvatarUploadResponse
import com.hisaabkitaab.app.data.model.GroupSummaryDto
import com.hisaabkitaab.app.data.model.PaymentQrDto
import com.hisaabkitaab.app.data.model.PinGroupResponse
import com.hisaabkitaab.app.data.model.UpdateProfileResponse
import com.hisaabkitaab.app.data.model.UserDto
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class FeaturesUnitTest {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    @Test
    fun `sortGroupsWithPins places pinned groups first ordered by pinnedAt desc then createdAt desc`() {
        val oldest = GroupSummaryDto(id = "g1", name = "Old Trip", createdAt = "2026-01-01T00:00:00Z")
        val newest = GroupSummaryDto(id = "g2", name = "New Dinner", createdAt = "2026-12-01T00:00:00Z")
        val pinnedOlder = GroupSummaryDto(
            id = "g3",
            name = "Flatmates",
            isPinned = true,
            pinnedAt = "2026-12-20T10:00:00Z",
            createdAt = "2025-06-01T00:00:00Z",
        )
        val pinnedNewer = GroupSummaryDto(
            id = "g4",
            name = "Office Lunch",
            isPinned = true,
            pinnedAt = "2026-12-30T10:00:00Z",
            createdAt = "2025-01-01T00:00:00Z",
        )

        val sorted = LocalCacheStore.sortGroupsWithPins(listOf(oldest, newest, pinnedOlder, pinnedNewer))
        assertEquals(listOf("g4", "g3", "g2", "g1"), sorted.map { it.id })

        // Unpinning g4 returns it to chronological order at the bottom
        val afterUnpin = LocalCacheStore.sortGroupsWithPins(
            sorted.map { if (it.id == "g4") it.copy(isPinned = false, pinnedAt = null) else it }
        )
        assertEquals(listOf("g3", "g2", "g1", "g4"), afterUnpin.map { it.id })
    }

    @Test
    fun `NepalBanks contains all 55 unique NRB banks with valid logo drawables`() {
        assertEquals(4, NepalBanks.groups.size)
        assertEquals(55, NepalBanks.allBanks.size)
        assertEquals(55, NepalBanks.allBanks.toSet().size)

        for (bank in NepalBanks.allBanks) {
            val resId = NepalBanks.logoResForBank(bank)
            assertNotNull("Expected drawable for $bank", resId)
            assertTrue("Expected non-zero resource id for $bank", resId != 0)
            assertEquals(resId, NepalBanks.logoResForBank("  ${bank.lowercase()}  "))
        }

        assertNull(NepalBanks.logoResForBank(null))
        assertNull(NepalBanks.logoResForBank(""))
        assertNull(NepalBanks.logoResForBank("   "))
        assertNull(NepalBanks.logoResForBank("Unknown Bank"))
    }

    @Test
    fun `DTOs deserialize backward-compatibly from legacy v1_2_19 cached JSON`() {
        val legacyUser = json.decodeFromString(
            UserDto.serializer(),
            """{"id":"u1","email":"a@b.com","name":"Nischal","avatarUrl":null,"createdAt":"2026-01-01T00:00:00Z"}""",
        )
        assertNull(legacyUser.phoneNumber)

        val legacyGroup = json.decodeFromString(
            GroupSummaryDto.serializer(),
            """{"id":"g1","name":"Trip","currencyCode":"NPR","createdAt":"2026-01-01T00:00:00Z"}""",
        )
        assertFalse(legacyGroup.isPinned)
        assertNull(legacyGroup.pinnedAt)

        val legacyQr = json.decodeFromString(
            PaymentQrDto.serializer(),
            """{"method":"BANK","qrUrl":"/api/v1/payment-qrs/image/u1/BANK","sizeBytes":12000}""",
        )
        assertNull(legacyQr.bankName)

        // New fields deserialize cleanly too
        val pinRes = json.decodeFromString(
            PinGroupResponse.serializer(),
            """{"groupId":"g1","isPinned":true,"pinnedAt":"2027-01-01T05:00:00Z"}""",
        )
        assertTrue(pinRes.isPinned)
        assertEquals("2027-01-01T05:00:00Z", pinRes.pinnedAt)

        val profileRes = json.decodeFromString(
            UpdateProfileResponse.serializer(),
            """{"user":{"id":"u1","email":"a@b.com","name":"Nischal","avatarUrl":"/api/v1/auth/avatar/u1?v=abc","phoneNumber":"+977 9841000000","createdAt":"2026-01-01T00:00:00Z"}}""",
        )
        assertEquals("+977 9841000000", profileRes.user.phoneNumber)

        val avatarRes = json.decodeFromString(
            AvatarUploadResponse.serializer(),
            """{"avatarUrl":"/api/v1/auth/avatar/u1?v=abc","sizeBytes":34120}""",
        )
        assertEquals(34120, avatarRes.sizeBytes)
    }

    @Test
    fun `avatar compression budget stays strictly below 140 KB API ceiling`() {
        assertEquals(512, CoverImageCompressor.AVATAR_PRIMARY_SIZE)
        assertTrue(CoverImageCompressor.AVATAR_SOFT_TARGET_BYTES <= CoverImageCompressor.AVATAR_HARD_MAX_BYTES)
        assertTrue(CoverImageCompressor.AVATAR_HARD_MAX_BYTES < 140 * 1024)

        val bounds = CoverImageCompressor.computeCropPixelBounds(
            bitmapWidth = 1000,
            bitmapHeight = 1500,
            totalScale = 0.5f,
            cropWidthPx = 400f,
            cropHeightPx = 400f,
            offsetX = 0f,
            offsetY = 0f,
        )
        assertNotNull(bounds)
        assertEquals(800, bounds!![2] - bounds[0])
        assertEquals(800, bounds[3] - bounds[1])
    }

    @Test
    fun `v1_2_20 is recognized as newer than v1_2_19 by AppUpdateChecker`() {
        assertTrue(AppUpdateChecker.isNewerVersion("v1.2.20", "1.2.19"))
        assertFalse(AppUpdateChecker.isNewerVersion("v1.2.20", "1.2.20"))
    }
}
