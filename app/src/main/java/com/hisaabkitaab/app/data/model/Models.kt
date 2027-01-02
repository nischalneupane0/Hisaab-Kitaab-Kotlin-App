package com.hisaabkitaab.app.data.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class ApiEnvelope<T>(
    val data: T? = null,
    val error: ApiErrorBody? = null,
)

@Serializable
data class ApiErrorBody(
    val code: String = "REQUEST_FAILED",
    val message: String = "Request failed",
)

@Serializable
data class AuthConfigResponse(
    val provider: String = "google",
    val googleClientId: String? = null,
)

@Immutable
@Serializable
data class UserDto(
    val id: String,
    val email: String,
    val name: String,
    val avatarUrl: String? = null,
    val phoneNumber: String? = null,
    val createdAt: String = "",
)

@Serializable
data class UpdateProfileResponse(
    val user: UserDto,
)

@Serializable
data class AvatarUploadResponse(
    val avatarUrl: String,
    val sizeBytes: Int = 0,
)

@Serializable
data class GoogleLoginResponse(
    val user: UserDto,
    val accessToken: String,
    val isNewUser: Boolean = false,
    val claimedGroupsCount: Int = 0,
)

@Serializable
data class MeResponse(
    val user: UserDto,
    val unreadNotificationsCount: Int = 0,
)

@Serializable
data class WsTicketResponse(
    val ticket: String,
    val expiresInSeconds: Int = 60,
)

@Immutable
@Serializable
data class GroupSummaryDto(
    val id: String,
    val name: String,
    val description: String = "",
    val coverUrl: String? = null,
    val currencyCode: String = "NPR",
    val autoConfirmSettlements: Boolean = false,
    val memberCount: Int = 1,
    val myMemberId: String = "",
    val myNetBalance: Long = 0L,
    val pendingSettlementsCount: Int = 0,
    val isPinned: Boolean = false,
    val pinnedAt: String? = null,
    val createdAt: String = "",
)

@Serializable
data class PinGroupResponse(
    val groupId: String,
    val isPinned: Boolean = false,
    val pinnedAt: String? = null,
)

@Serializable
data class GroupListResponse(
    val groups: List<GroupSummaryDto> = emptyList(),
)

@Serializable
data class CreateGroupResponse(
    val group: GroupSummaryDto,
    val inviteCode: String = "",
)

@Immutable
@Serializable
data class GroupMetaDto(
    val id: String,
    val name: String,
    val description: String = "",
    val coverUrl: String? = null,
    val currencyCode: String = "NPR",
    val autoConfirmSettlements: Boolean = false,
    val createdBy: String = "",
    val createdAt: String = "",
)

@Immutable
@Serializable
data class GroupMemberDto(
    val id: String,
    val groupId: String,
    val userId: String? = null,
    val displayName: String,
    val avatarUrl: String? = null,
    val inviteEmail: String? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val role: String = "MEMBER",
    val status: String = "ACTIVE",
    val netBalance: Long = 0L,
    val joinedAt: String = "",
)

@Immutable
@Serializable
data class DebtTransferDto(
    val fromMemberId: String,
    val toMemberId: String,
    val amount: Long,
)

@Immutable
@Serializable
data class GroupInviteDto(
    val code: String,
    val expiresAt: String? = null,
    val maxUses: Int? = null,
    val usesCount: Int = 0,
    val createdAt: String = "",
)

@Immutable
@Serializable
data class ActivityLogDto(
    val id: String,
    val groupId: String,
    val actorMemberId: String? = null,
    val actionType: String,
    val entityId: String? = null,
    val summary: String,
    val createdAt: String,
)

@Immutable
@Serializable
data class GroupDetailResponse(
    val group: GroupMetaDto,
    val myMemberId: String,
    val myRole: String,
    val members: List<GroupMemberDto> = emptyList(),
    val simplifiedDebts: List<DebtTransferDto> = emptyList(),
    val invites: List<GroupInviteDto> = emptyList(),
    val activityLogs: List<ActivityLogDto> = emptyList(),
)

@Immutable
@Serializable
data class ExpensePayerDto(
    val memberId: String,
    val amountPaid: Long,
)

@Immutable
@Serializable
data class ExpenseSplitDto(
    val memberId: String,
    val amountOwed: Long,
    val shareValue: Double? = null,
)

@Immutable
@Serializable
data class ExpenseDto(
    val id: String,
    val groupId: String,
    val title: String,
    val notes: String = "",
    val category: String = "general",
    val totalAmount: Long,
    val splitType: String = "EQUAL",
    val expenseDate: String,
    val createdByMemberId: String,
    val createdAt: String,
    val payers: List<ExpensePayerDto> = emptyList(),
    val splits: List<ExpenseSplitDto> = emptyList(),
)

@Serializable
data class ExpenseListResponse(
    val expenses: List<ExpenseDto> = emptyList(),
)

@Serializable
data class ExpenseWriteResponse(
    val expense: ExpenseDto,
)

@Serializable
data class ExpenseDeleteResponse(
    val deleted: Boolean,
    val deletedSettlementIds: List<String> = emptyList(),
    val deletedPendingSettlementIds: List<String> = emptyList(),
    val adjustedSettlements: List<AdjustedSettlement> = emptyList(),
) {
    @Serializable
    data class AdjustedSettlement(val id: String, val amount: Long)

    fun applyTo(settlements: List<SettlementDto>): List<SettlementDto> {
        val removed = (deletedSettlementIds + deletedPendingSettlementIds).toSet()
        val amounts = adjustedSettlements.associate { it.id to it.amount }
        return settlements.filterNot { it.id in removed }.map { payment ->
            amounts[payment.id]?.let { payment.copy(amount = it) } ?: payment
        }
    }
}

@Immutable
@Serializable
data class SettlementDto(
    val id: String,
    val groupId: String,
    val fromMemberId: String,
    val toMemberId: String,
    val amount: Long,
    val paymentMethod: String = "ESEWA",
    val note: String = "",
    val status: String = "PENDING",
    val createdByMemberId: String,
    val confirmedByMemberId: String? = null,
    val confirmedAt: String? = null,
    val createdAt: String,
    val proofUrl: String? = null,
)

@Serializable
data class SettlementListResponse(
    val settlements: List<SettlementDto> = emptyList(),
)

@Serializable
data class SettlementWriteResponse(
    val settlement: SettlementDto,
)

@Serializable
data class ConfirmSettlementResponse(
    val confirmed: Boolean = true,
    val confirmedAt: String? = null,
    val confirmedByMemberId: String? = null,
    val receiptRef: String? = null,
)

@Serializable
data class CoverUploadResponse(
    val coverUrl: String,
)

@Serializable
data class ProofUploadResponse(
    val proofUrl: String,
)

@Immutable
@Serializable
data class PaymentQrDto(
    val method: String,
    val bankName: String? = null,
    val qrUrl: String,
    val sizeBytes: Int = 0,
    val updatedAt: String = "",
)

@Serializable
data class MyPaymentQrsResponse(
    val qrs: List<PaymentQrDto> = emptyList(),
)

@Serializable
data class UploadPaymentQrResponse(
    val qr: PaymentQrDto,
)

@Serializable
data class MemberPaymentQrsResponse(
    val memberId: String = "",
    val displayName: String = "",
    val avatarUrl: String? = null,
    val email: String? = null,
    val phoneNumber: String? = null,
    val qrs: List<PaymentQrDto> = emptyList(),
)

@Serializable
data class InviteCreateResponse(
    val invite: GroupInviteDto,
)

@Serializable
data class ShadowMemberPreviewDto(
    val id: String,
    val displayName: String,
)

@Serializable
data class InvitePreviewResponse(
    val code: String,
    val groupId: String,
    val groupName: String,
    val description: String = "",
    val coverUrl: String? = null,
    val currencyCode: String = "NPR",
    val memberCount: Int = 0,
    val alreadyMember: Boolean = false,
    val shadowMembers: List<ShadowMemberPreviewDto> = emptyList(),
)

@Serializable
data class JoinInviteResponse(
    val groupId: String,
    val memberId: String,
    val alreadyMember: Boolean = false,
    val claimed: Boolean = false,
)

@Immutable
@Serializable
data class NotificationDto(
    val id: String,
    val userId: String,
    val groupId: String? = null,
    val type: String,
    val title: String,
    val body: String,
    val actorName: String? = null,
    val actorAvatarUrl: String? = null,
    val payload: Map<String, JsonElement> = emptyMap(),
    val isRead: Boolean = false,
    val createdAt: String,
)

@Serializable
data class NotificationListResponse(
    val notifications: List<NotificationDto> = emptyList(),
    val unreadCount: Int = 0,
)

@Serializable
data class LeaveGroupResponse(
    val left: Boolean = true,
    val groupDeleted: Boolean = false,
    val promotedAdminMemberId: String? = null,
    val promotedAdminName: String? = null,
)

@Serializable
data class WsEventDto(
    val type: String,
    val groupId: String = "",
    val actorUserId: String? = null,
    val timestamp: String = "",
    val payload: JsonElement? = null,
)
