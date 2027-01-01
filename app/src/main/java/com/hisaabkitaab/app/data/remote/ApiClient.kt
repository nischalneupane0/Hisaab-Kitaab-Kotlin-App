package com.hisaabkitaab.app.data.remote

import android.content.Context
import com.hisaabkitaab.app.BuildConfig
import com.hisaabkitaab.app.HisaabKitaabApp
import com.hisaabkitaab.app.core.security.SecurityValidators
import com.hisaabkitaab.app.data.local.SessionStore
import com.hisaabkitaab.app.data.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.CacheControl
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class ApiException(
    val statusCode: Int,
    val code: String,
    override val message: String,
) : Exception(message)

class ApiClient(
    context: Context,
    private val sessionStore: SessionStore,
) {
    private val appContext = context.applicationContext

    /**
     * Authenticated JSON API client:
     * - No cleartext HTTP disk cache (offline data is stored strictly via encrypted [LocalCacheStore])
     * - Modern TLS 1.2/1.3 cipher suites only
     * - Blocks HTTPS -> HTTP downgrade redirects
     */
    val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cache(null)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(false)
            .followSslRedirects(true)
            .connectionPool(ConnectionPool(6, 5, TimeUnit.MINUTES))
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Isolated unauthenticated HTTP client for Coil avatars and group cover photos
     * so Bearer tokens can never touch third-party image hosts or share cache pools.
     */
    val imageHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .cache(null)
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(true)
            .followSslRedirects(true)
            .connectionPool(ConnectionPool(4, 3, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    val json: Json get() = HisaabKitaabApp.sharedJson

    private val baseUrl: String = BuildConfig.API_BASE_URL.trimEnd('/')
    private val apiHost: String? = baseUrl.toHttpUrlOrNull()?.host
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    fun resolveAssetUrl(pathOrUrl: String?): String? {
        if (pathOrUrl.isNullOrBlank()) return null
        val trimmed = pathOrUrl.trim()
        if (trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed.takeIf { SecurityValidators.isHttpsUrl(it) }
        }
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            // Upgrade legacy HTTP asset URLs to HTTPS rather than allowing cleartext
            val upgraded = "https://" + trimmed.substring(7)
            return upgraded.takeIf { SecurityValidators.isHttpsUrl(it) }
        }
        val clean = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return "$baseUrl$clean"
    }

    fun buildWebSocketUrl(groupId: String, ticket: String): String {
        val wsBase = baseUrl.replaceFirst("https://", "wss://")
        return "$wsBase/api/v1/groups/$groupId/ws?ticket=$ticket"
    }

    private suspend fun <T> execute(
        method: String,
        path: String,
        serializer: KSerializer<T>,
        body: RequestBody? = null,
        idempotencyKey: String? = null,
        requireToken: Boolean = true,
    ): T = withContext(Dispatchers.IO) {
        val targetUrl = "$baseUrl/api/v1$path"
        val parsedHost = targetUrl.toHttpUrlOrNull()?.host
        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .cacheControl(CacheControl.Builder().noStore().noCache().build())
            .method(method, body)

        if (requireToken && parsedHost != null && parsedHost == apiHost) {
            sessionStore.getAccessToken()?.let { token ->
                reqBuilder.header("Authorization", "Bearer $token")
            }
        }
        if (idempotencyKey != null) {
            reqBuilder.header("Idempotency-Key", idempotencyKey)
        }

        val response = try {
            httpClient.newCall(reqBuilder.build()).execute()
        } catch (_: IOException) {
            throw ApiException(
                statusCode = 0,
                code = "OFFLINE",
                message = "No internet connection. Please check your network and try again.",
            )
        }
        val raw = try {
            response.body?.string().orEmpty()
        } catch (_: IOException) {
            throw ApiException(
                statusCode = 0,
                code = "OFFLINE",
                message = "Connection interrupted. Please check your internet and try again.",
            )
        }
        val envelope = runCatching {
            json.decodeFromString(ApiEnvelope.serializer(serializer), raw)
        }.getOrNull()

        if (!response.isSuccessful) {
            val err = envelope?.error
            throw ApiException(
                statusCode = response.code,
                code = err?.code ?: "REQUEST_FAILED",
                message = err?.message ?: "Request failed (${response.code})",
            )
        }

        envelope?.data ?: throw ApiException(
            statusCode = response.code,
            code = "EMPTY_RESPONSE",
            message = "Unexpected empty response from server",
        )
    }

    private inline fun <reified B> jsonBody(payload: B): RequestBody =
        json.encodeToString(payload).toRequestBody(jsonMediaType)

    // --- Auth ---

    suspend fun getAuthConfig(): AuthConfigResponse =
        execute("GET", "/auth/config", AuthConfigResponse.serializer(), requireToken = false)

    @Serializable
    private data class GoogleLoginReq(val idToken: String? = null, val accessToken: String? = null)

    suspend fun loginWithGoogle(idToken: String? = null, accessToken: String? = null): GoogleLoginResponse =
        execute(
            method = "POST",
            path = "/auth/google",
            serializer = GoogleLoginResponse.serializer(),
            body = jsonBody(GoogleLoginReq(idToken = idToken, accessToken = accessToken)),
            requireToken = false,
        )

    suspend fun logout() {
        runCatching {
            execute(
                method = "POST",
                path = "/auth/logout",
                serializer = MapSerializer(String.serializer(), JsonElement.serializer()),
                body = "{}".toRequestBody(jsonMediaType),
            )
        }
    }

    suspend fun me(): MeResponse =
        execute("GET", "/auth/me", MeResponse.serializer())

    @Serializable
    private data class UpdateProfileReq(val phoneNumber: String? = null)

    suspend fun updateProfile(phoneNumber: String?): UpdateProfileResponse =
        execute(
            "PATCH",
            "/auth/me",
            UpdateProfileResponse.serializer(),
            jsonBody(UpdateProfileReq(phoneNumber = phoneNumber)),
        )

    suspend fun uploadMyAvatar(
        bytes: ByteArray,
        contentType: String = "image/webp",
    ): AvatarUploadResponse =
        execute(
            "PUT",
            "/auth/me/avatar",
            AvatarUploadResponse.serializer(),
            bytes.toRequestBody(contentType.toMediaType()),
        )

    suspend fun deleteMyAvatar() {
        execute(
            "DELETE",
            "/auth/me/avatar",
            MapSerializer(String.serializer(), JsonElement.serializer()),
        )
    }

    @Serializable
    private data class WsTicketReq(val groupId: String)

    suspend fun getWsTicket(groupId: String): WsTicketResponse =
        execute("POST", "/auth/ws-ticket", WsTicketResponse.serializer(), jsonBody(WsTicketReq(groupId)))

    // --- Groups ---

    suspend fun listGroups(): GroupListResponse =
        execute("GET", "/groups", GroupListResponse.serializer())

    suspend fun balanceBreakdown(groupId: String): BalanceBreakdown =
        execute("GET", "/groups/$groupId/balance-breakdown", BalanceBreakdown.serializer())

    @Serializable
    private data class CreateGroupReq(
        val name: String,
        val description: String,
        val currencyCode: String,
        val autoConfirmSettlements: Boolean,
    )

    suspend fun createGroup(
        name: String,
        description: String,
        currencyCode: String,
        autoConfirmSettlements: Boolean,
    ): CreateGroupResponse = execute(
        "POST",
        "/groups",
        CreateGroupResponse.serializer(),
        jsonBody(CreateGroupReq(name, description, currencyCode, autoConfirmSettlements)),
    )

    suspend fun getGroupDetail(groupId: String): GroupDetailResponse =
        execute("GET", "/groups/$groupId", GroupDetailResponse.serializer())

    @Serializable
    private data class UpdateGroupReq(
        val name: String? = null,
        val description: String? = null,
        val autoConfirmSettlements: Boolean? = null,
    )

    suspend fun updateGroup(
        groupId: String,
        name: String? = null,
        description: String? = null,
        autoConfirmSettlements: Boolean? = null,
    ) {
        execute(
            "PATCH",
            "/groups/$groupId",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            jsonBody(UpdateGroupReq(name, description, autoConfirmSettlements)),
        )
    }

    @Serializable
    private data class PinGroupReq(val pinned: Boolean)

    suspend fun pinGroup(groupId: String, pinned: Boolean): PinGroupResponse =
        execute(
            "PATCH",
            "/groups/$groupId/pin",
            PinGroupResponse.serializer(),
            jsonBody(PinGroupReq(pinned = pinned)),
        )

    suspend fun uploadGroupCover(groupId: String, bytes: ByteArray, contentType: String = "image/jpeg"): CoverUploadResponse =
        execute(
            "PUT",
            "/groups/$groupId/cover",
            CoverUploadResponse.serializer(),
            bytes.toRequestBody(contentType.toMediaType()),
        )

    suspend fun deleteGroupCover(groupId: String) {
        execute(
            "DELETE",
            "/groups/$groupId/cover",
            MapSerializer(String.serializer(), JsonElement.serializer()),
        )
    }

    // --- Personal Payment QRs (eSewa, Khalti by IME, Bank) ---

    suspend fun listMyPaymentQrs(): MyPaymentQrsResponse =
        execute("GET", "/payment-qrs/me", MyPaymentQrsResponse.serializer())

    suspend fun uploadMyPaymentQr(
        method: String,
        bytes: ByteArray,
        contentType: String = "image/webp",
        bankName: String? = null,
        includeBankName: Boolean = false,
    ): UploadPaymentQrResponse {
        val cleanMethod = method.trim().uppercase()
        val query = if (cleanMethod == "BANK" && includeBankName) {
            val encoded = URLEncoder.encode(bankName.orEmpty(), "UTF-8")
            "?bankName=$encoded"
        } else {
            ""
        }
        return execute(
            "PUT",
            "/payment-qrs/me/$cleanMethod$query",
            UploadPaymentQrResponse.serializer(),
            bytes.toRequestBody(contentType.toMediaType()),
        )
    }

    @Serializable
    private data class UpdateBankQrMetaReq(val bankName: String? = null)

    suspend fun updateMyBankQrMeta(bankName: String?): UploadPaymentQrResponse =
        execute(
            "PATCH",
            "/payment-qrs/me/BANK",
            UploadPaymentQrResponse.serializer(),
            jsonBody(UpdateBankQrMetaReq(bankName = bankName)),
        )

    suspend fun deleteMyPaymentQr(method: String) {
        execute(
            "DELETE",
            "/payment-qrs/me/${method.trim().uppercase()}",
            MapSerializer(String.serializer(), JsonElement.serializer()),
        )
    }

    suspend fun getMemberPaymentQrs(groupId: String, memberId: String): MemberPaymentQrsResponse =
        execute(
            "GET",
            "/payment-qrs/groups/$groupId/members/$memberId",
            MemberPaymentQrsResponse.serializer(),
        )

    suspend fun uploadSettlementProof(
        groupId: String,
        settlementId: String,
        bytes: ByteArray,
        contentType: String = "image/webp",
    ): ProofUploadResponse =
        execute(
            "PUT",
            "/settlement-proofs/groups/$groupId/$settlementId",
            ProofUploadResponse.serializer(),
            bytes.toRequestBody(contentType.toMediaType()),
        )

    suspend fun leaveGroup(groupId: String): LeaveGroupResponse =
        execute(
            "POST",
            "/groups/$groupId/leave",
            LeaveGroupResponse.serializer(),
            "{}".toRequestBody(jsonMediaType),
        )

    suspend fun deleteGroup(groupId: String) {
        execute(
            "DELETE",
            "/groups/$groupId",
            MapSerializer(String.serializer(), JsonElement.serializer()),
        )
    }

    @Serializable
    private data class AddMemberReq(val displayName: String, val email: String? = null)

    suspend fun addMember(groupId: String, displayName: String, email: String?) {
        execute(
            "POST",
            "/groups/$groupId/members",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            jsonBody(AddMemberReq(displayName, email?.takeIf { it.isNotBlank() })),
        )
    }

    suspend fun removeMember(groupId: String, memberId: String) {
        execute(
            "DELETE",
            "/groups/$groupId/members/$memberId",
            MapSerializer(String.serializer(), JsonElement.serializer()),
        )
    }

    // --- Invites ---

    @Serializable
    private data class CreateInviteReq(val revokePrevious: Boolean = true)

    suspend fun resetInvite(groupId: String): InviteCreateResponse =
        execute(
            "POST",
            "/groups/$groupId/invites",
            InviteCreateResponse.serializer(),
            jsonBody(CreateInviteReq(true)),
        )

    suspend fun previewInvite(code: String): InvitePreviewResponse =
        execute("GET", "/invites/${code.trim().uppercase()}", InvitePreviewResponse.serializer(), requireToken = true)

    @Serializable
    private data class JoinInviteReq(val claimShadowMemberId: String? = null)

    suspend fun joinInvite(code: String, claimShadowMemberId: String? = null): JoinInviteResponse =
        execute(
            "POST",
            "/invites/${code.trim().uppercase()}/join",
            JoinInviteResponse.serializer(),
            jsonBody(JoinInviteReq(claimShadowMemberId)),
        )

    // --- Expenses ---

    suspend fun listExpenses(groupId: String): ExpenseListResponse =
        execute("GET", "/groups/$groupId/expenses?limit=50", ExpenseListResponse.serializer())

    @Serializable
    data class ExpenseWriteReq(
        val title: String,
        val notes: String = "",
        val category: String = "general",
        val totalAmount: Long,
        val splitType: String,
        val expenseDate: String? = null,
        val payers: List<ExpensePayerDto>,
        val participants: List<ParticipantWriteDto>,
    )

    @Serializable
    data class ParticipantWriteDto(
        val memberId: String,
        val value: Double? = null,
    )

    suspend fun createExpense(groupId: String, req: ExpenseWriteReq): ExpenseWriteResponse =
        execute(
            "POST",
            "/groups/$groupId/expenses",
            ExpenseWriteResponse.serializer(),
            jsonBody(req),
            idempotencyKey = UUID.randomUUID().toString(),
        )

    suspend fun updateExpense(groupId: String, expenseId: String, req: ExpenseWriteReq): ExpenseWriteResponse =
        execute(
            "PUT",
            "/groups/$groupId/expenses/$expenseId",
            ExpenseWriteResponse.serializer(),
            jsonBody(req),
        )

    suspend fun deleteExpense(groupId: String, expenseId: String): ExpenseDeleteResponse =
        execute(
            "DELETE",
            "/groups/$groupId/expenses/$expenseId",
            ExpenseDeleteResponse.serializer(),
        )

    // --- Settlements ---

    suspend fun listSettlements(groupId: String): SettlementListResponse =
        execute("GET", "/groups/$groupId/settlements", SettlementListResponse.serializer())

    @Serializable
    data class SettlementWriteReq(
        val fromMemberId: String,
        val toMemberId: String,
        val amount: Long,
        val paymentMethod: String,
        val note: String = "",
    )

    suspend fun createSettlement(groupId: String, req: SettlementWriteReq): SettlementWriteResponse =
        execute(
            "POST",
            "/groups/$groupId/settlements",
            SettlementWriteResponse.serializer(),
            jsonBody(req),
            idempotencyKey = UUID.randomUUID().toString(),
        )

    suspend fun confirmSettlement(groupId: String, settlementId: String): ConfirmSettlementResponse =
        execute(
            "POST",
            "/groups/$groupId/settlements/$settlementId/confirm",
            ConfirmSettlementResponse.serializer(),
            "{}".toRequestBody(jsonMediaType),
        )

    suspend fun disputeSettlement(groupId: String, settlementId: String) {
        execute(
            "POST",
            "/groups/$groupId/settlements/$settlementId/dispute",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            "{}".toRequestBody(jsonMediaType),
        )
    }

    @Serializable
    private data class NudgeReq(val toMemberId: String, val amount: Long)

    suspend fun nudgeMember(groupId: String, toMemberId: String, amount: Long) {
        execute(
            "POST",
            "/groups/$groupId/nudge",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            jsonBody(NudgeReq(toMemberId, amount)),
        )
    }

    // --- Notifications ---

    suspend fun listNotifications(): NotificationListResponse =
        execute("GET", "/notifications", NotificationListResponse.serializer())

    suspend fun markNotificationRead(id: String) {
        execute(
            "POST",
            "/notifications/$id/read",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            "{}".toRequestBody(jsonMediaType),
        )
    }

    suspend fun markAllNotificationsRead() {
        execute(
            "POST",
            "/notifications/read-all",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            "{}".toRequestBody(jsonMediaType),
        )
    }

    @Serializable
    private data class RegisterDeviceTokenReq(
        val platform: String,
        val endpointOrToken: String,
    )

    @Serializable
    private data class UnregisterDeviceTokenReq(
        val endpointOrToken: String,
    )

    suspend fun registerDeviceToken(platform: String, endpointOrToken: String) {
        execute(
            "POST",
            "/notifications/device-tokens",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            jsonBody(RegisterDeviceTokenReq(platform, endpointOrToken)),
        )
    }

    suspend fun unregisterDeviceToken(endpointOrToken: String) {
        execute(
            "DELETE",
            "/notifications/device-tokens",
            MapSerializer(String.serializer(), JsonElement.serializer()),
            jsonBody(UnregisterDeviceTokenReq(endpointOrToken)),
        )
    }
}
