package com.hisaabkitaab.app.ui.join

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.hisaabkitaab.app.data.model.InvitePreviewResponse
import com.hisaabkitaab.app.data.remote.ApiClient
import com.hisaabkitaab.app.ui.components.OfflineModeBanner
import com.hisaabkitaab.app.ui.theme.HisaabSizes
import com.hisaabkitaab.app.ui.theme.LocalHisaabColors
import com.hisaabkitaab.app.ui.theme.LocalIsOnline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun JoinGroupScreen(
    api: ApiClient,
    code: String,
    isSignedIn: Boolean,
    onBack: () -> Unit,
    onNeedSignIn: () -> Unit,
    onOpenGroup: (groupId: String) -> Unit,
    onJoined: (groupId: String) -> Unit,
) {
    val hk = LocalHisaabColors.current
    val isOnline = LocalIsOnline.current
    val scope = rememberCoroutineScope()

    var preview by remember { mutableStateOf<InvitePreviewResponse?>(null) }
    var selectedShadowId by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var joining by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(code, isOnline) {
        if (!isOnline) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        try {
            preview = api.previewInvite(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Invalid invite code"
        } finally {
            loading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(hk.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.size(HisaabSizes.touchTarget)) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = hk.inkPrimary, modifier = Modifier.size(HisaabSizes.iconNav))
            }
            Text("Join Group", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = hk.inkPrimary)
        }

        Spacer(Modifier.height(12.dp))

        OfflineModeBanner(isOnline)
        if (!isOnline && preview == null) {
            Text("Reconnect to load this invitation.", color = hk.inkSecondary)
        } else if (loading) {
            Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = hk.crimson)
            }
        } else if (preview == null) {
            Surface(
                color = hk.card,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.fillMaxWidth().border(1.dp, hk.border, RoundedCornerShape(22.dp)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp),
                ) {
                    Text("Invalid Invite", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = hk.crimsonText)
                    Spacer(Modifier.height(6.dp))
                    Text(error ?: "Invite link could not be loaded", color = hk.inkSecondary, fontSize = 13.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onBack, colors = ButtonDefaults.buttonColors(containerColor = hk.crimson)) {
                        Text("Back to Dashboard", color = Color.White)
                    }
                }
            }
        } else {
            val inv = preview!!
            val cover = api.resolveAssetUrl(inv.coverUrl)

            Surface(
                color = hk.card,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, hk.border, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp)),
            ) {
                Column {
                    if (!cover.isNullOrBlank()) {
                        key(cover) {
                            var attempt by remember { mutableIntStateOf(0) }
                            key(attempt) {
                                var ready by remember { mutableStateOf(false) }
                                var failed by remember { mutableStateOf(false) }
                                Box(
                                    Modifier.fillMaxWidth().height(140.dp).background(hk.cardAlt),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AsyncImage(
                                        model = cover,
                                        contentDescription = "${inv.groupName} cover",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                        onSuccess = { ready = true },
                                        onError = { failed = true },
                                    )
                                    if (failed) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text("Couldn’t load cover photo", color = hk.inkSecondary, fontSize = 13.sp)
                                            TextButton(onClick = { attempt++ }) {
                                                Text("Retry", color = hk.settledText, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    } else if (!ready) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(30.dp),
                                            strokeWidth = 3.dp,
                                            color = hk.settledText,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(Brush.horizontalGradient(listOf(hk.crimsonDark, hk.brass, hk.settled)))
                        )
                    }

                    Column(
                        modifier = Modifier.padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            if (inv.alreadyMember) "ALREADY A MEMBER" else "YOU'RE INVITED",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (inv.alreadyMember) hk.settledText else hk.crimsonText,
                        )
                        Text(inv.groupName, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = hk.inkPrimary)
                        if (inv.description.isNotBlank()) {
                            Text(inv.description, fontSize = 13.sp, color = hk.inkSecondary)
                        }
                        Surface(
                            color = hk.cardAlt,
                            shape = RoundedCornerShape(999.dp),
                            modifier = Modifier.border(1.dp, hk.border, RoundedCornerShape(999.dp)),
                        ) {
                            Text(
                                "${inv.memberCount} members • ${inv.currencyCode}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = hk.inkPrimary,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                            )
                        }

                        if (error != null) {
                            Text(error!!, color = hk.crimsonText, fontSize = 12.sp)
                        }

                        if (inv.alreadyMember) {
                            Surface(
                                color = hk.settledSoft,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, hk.settled.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(14.dp),
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = hk.settled, modifier = Modifier.size(HisaabSizes.iconNav))
                                    Column {
                                        Text(
                                            "You are already present in this group",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            color = hk.inkPrimary,
                                        )
                                        Text(
                                            "No need to join again. Open the group to view expenses and balances.",
                                            fontSize = 11.sp,
                                            color = hk.inkSecondary,
                                        )
                                    }
                                }
                            }
                            Button(
                                onClick = { onOpenGroup(inv.groupId) },
                                colors = ButtonDefaults.buttonColors(containerColor = hk.settled, contentColor = Color.White),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                Text("Open Group", fontWeight = FontWeight.Bold)
                            }
                            TextButton(onClick = onBack) {
                                Text("Back to Dashboard", color = hk.inkSecondary, fontSize = 12.sp)
                            }
                        } else {
                            if (inv.shadowMembers.isNotEmpty()) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        "Were you already added as a guest? Claim your profile:",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = hk.inkSecondary,
                                    )
                                    inv.shadowMembers.forEach { s ->
                                        val picked = selectedShadowId == s.id
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(if (picked) hk.settledSoft else hk.cardAlt)
                                                .border(
                                                    1.5.dp,
                                                    if (picked) hk.settled else hk.border,
                                                    RoundedCornerShape(12.dp),
                                                )
                                                .clickable { selectedShadowId = s.id }
                                                .padding(12.dp),
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Icon(Icons.Rounded.Person, null, tint = hk.settledText, modifier = Modifier.size(HisaabSizes.iconButton))
                                                Text("I am \"${s.displayName}\"", fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = hk.inkPrimary)
                                            }
                                            if (picked) {
                                                Icon(Icons.Rounded.CheckCircle, null, tint = hk.settled, modifier = Modifier.size(HisaabSizes.iconButton))
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selectedShadowId == null) hk.crimsonDark else hk.cardAlt)
                                            .border(1.dp, hk.border, RoundedCornerShape(12.dp))
                                            .clickable { selectedShadowId = null }
                                            .padding(10.dp),
                                    ) {
                                        Text(
                                            "Join as a new member instead",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selectedShadowId == null) Color.White else hk.inkSecondary,
                                        )
                                    }
                                }
                            }

                            Button(
                                enabled = isOnline && !joining,
                                colors = ButtonDefaults.buttonColors(containerColor = hk.crimson, contentColor = Color.White),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                                onClick = {
                                    if (!isSignedIn) {
                                        onNeedSignIn()
                                        return@Button
                                    }
                                    joining = true
                                    error = null
                                    scope.launch {
                                        try {
                                            val res = api.joinInvite(code, selectedShadowId)
                                            if (res.alreadyMember) {
                                                preview = inv.copy(alreadyMember = true)
                                            } else {
                                                onJoined(res.groupId)
                                            }
                                        } catch (e: Exception) {
                                            error = e.message ?: "Failed to join group"
                                        } finally {
                                            joining = false
                                        }
                                    }
                                },
                            ) {
                                Text(
                                    text = when {
                                        joining -> "Joining..."
                                        !isSignedIn -> "Continue with Google to Join"
                                        selectedShadowId != null -> "Claim Profile & Join Group"
                                        else -> "Join Group"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
