package com.example.nexaid

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.roundToInt


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IncidentChecklistScreen(
    checklistData: ChecklistScreenData,
    onBack: () -> Unit,
    onConfirmDispatch: ((List<ChecklistItemState>) -> Unit)? = null
) {
    var items by remember(checklistData) { mutableStateOf(checklistData.items) }
    var overrideTargetItem by remember(checklistData) { mutableStateOf<ChecklistItemState?>(null) }
    var showDispatchDialog by remember(checklistData) { mutableStateOf(false) }

    val verifiedCount = items.count { it.decision != ItemDecision.PENDING }
    val allVerified = items.isNotEmpty() && verifiedCount == items.size

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(CreamyBackground)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Prototype Disclaimer
        Text(
            text = checklistData.disclaimer,
            fontSize = 12.sp,
            color = TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        // Header + Verified Pill Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = "Back",
                    tint = TextPrimary,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable { onBack() }
                )
                Text(
                    text = "Incident Checklist",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    letterSpacing = (-0.5).sp
                )
            }

            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (allVerified) EmeraldGreen else CrimsonRed)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "$verifiedCount / ${items.size} Verified",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CardWhite
                )
            }
        }

        // AI Summary Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, HairlineBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "AI SUMMARY",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = CrimsonRed,
                    letterSpacing = 0.8.sp
                )

                Text(
                    text = checklistData.aiSummary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    lineHeight = 22.sp
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(RedFlagBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = checklistData.redFlagTag,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = RedFlagText
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(VerifyBg)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = checklistData.verifyTag,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VerifyText
                        )
                    }
                }
            }
        }

        // Sub-caption
        Text(
            text = "Equipment readiness suggestion · Confirm against protocol",
            fontSize = 12.sp,
            color = TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        // Uber-style Flat Swipe Equipment Cards
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            items.forEach { item ->
                UberSwipeEquipmentCard(
                    item = item,
                    isOverrideSheetOpen = overrideTargetItem?.id == item.id,
                    onAccept = {
                        items = items.map {
                            if (it.id == item.id) {
                                it.copy(decision = ItemDecision.ACCEPTED, overrideReason = null)
                            } else it
                        }
                    },
                    onTriggerOverride = {
                        overrideTargetItem = item
                    },
                    onReset = {
                        items = items.map {
                            if (it.id == item.id) {
                                it.copy(decision = ItemDecision.PENDING, overrideReason = null)
                            } else it
                        }
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Final Confirmation CTA Button
        Button(
            onClick = {
                onConfirmDispatch?.invoke(items)
                showDispatchDialog = true
            },
            enabled = allVerified,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = CrimsonRed,
                contentColor = CardWhite,
                disabledContainerColor = Color(0xFFD8D3CA),
                disabledContentColor = TextMuted
            )
        ) {
            Text(
                text = if (allVerified) {
                    "Confirm Checklist & Dispatch"
                } else {
                    "Verify All Items ($verifiedCount / ${items.size})"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }

    // Override Reason Bottom Sheet
    overrideTargetItem?.let { target ->
        OverrideReasonBottomSheet(
            itemTitle = target.title,
            onDismiss = { overrideTargetItem = null },
            onConfirmOverride = { reason ->
                items = items.map {
                    if (it.id == target.id) {
                        it.copy(decision = ItemDecision.OVERRIDDEN, overrideReason = reason)
                    } else it
                }
                overrideTargetItem = null
            }
        )
    }

    // Final Dispatch Confirmation Dialog
    if (showDispatchDialog) {
        AlertDialog(
            onDismissRequest = { showDispatchDialog = false },
            containerColor = CreamyBackground,
            shape = RoundedCornerShape(20.dp),
            icon = {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = EmeraldGreen,
                    modifier = Modifier.size(40.dp)
                )
            },
            title = {
                Text(
                    text = "Protocol Verified",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    textAlign = TextAlign.Center
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (onConfirmDispatch != null) {
                            "Equipment readiness logged locally & queued for sync:"
                        } else {
                            "Equipment readiness logged for dispatch:"
                        },
                        fontSize = 13.5.sp,
                        color = TextMuted
                    )
                    items.forEach { item ->
                        val statusLabel = when (item.decision) {
                            ItemDecision.ACCEPTED -> "Accepted"
                            ItemDecision.OVERRIDDEN -> "Overridden (${item.overrideReason})"
                            ItemDecision.PENDING -> "Pending"
                        }
                        val statusColor = when (item.decision) {
                            ItemDecision.ACCEPTED -> EmeraldGreen
                            ItemDecision.OVERRIDDEN -> CrimsonRed
                            ItemDecision.PENDING -> TextMuted
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = CardWhite,
                            border = BorderStroke(1.dp, HairlineBorder)
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = item.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                )
                                Text(
                                    text = statusLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = statusColor
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDispatchDialog = false
                        onBack()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CrimsonRed,
                        contentColor = CardWhite
                    )
                ) {
                    Text(
                        text = "Done · New Report",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }
}

@Composable
private fun UberSwipeEquipmentCard(
    item: ChecklistItemState,
    isOverrideSheetOpen: Boolean,
    onAccept: () -> Unit,
    onTriggerOverride: () -> Unit,
    onReset: () -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val revealWidthPx = with(density) { 96.dp.toPx() }
    val thresholdPx = with(density) { 64.dp.toPx() }

    val targetOffset = when (item.decision) {
        ItemDecision.ACCEPTED -> revealWidthPx
        ItemDecision.OVERRIDDEN -> -revealWidthPx
        ItemDecision.PENDING -> 0f
    }

    val offsetX = remember(item.id) { Animatable(targetOffset) }

    LaunchedEffect(targetOffset, isOverrideSheetOpen) {
        if (!isOverrideSheetOpen) {
            offsetX.animateTo(targetOffset, animationSpec = tween(220))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(94.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                when {
                    offsetX.value > 0f -> EmeraldGreen
                    offsetX.value < 0f -> CrimsonRed
                    else -> CardWhite
                }
            )
    ) {
        // Left Reveal: Accept (Emerald Green)
        if (offsetX.value > 0f) {
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .fillMaxHeight()
                    .clickable { onReset() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "Accept",
                    tint = CardWhite,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Accept",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CardWhite
                )
            }
        }

        // Right Reveal: Override (Crimson Red)
        if (offsetX.value < 0f) {
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .fillMaxHeight()
                    .align(Alignment.CenterEnd)
                    .clickable { onReset() },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Override",
                    tint = CardWhite,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Override",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CardWhite
                )
            }
        }

        // Foreground Flat White Card
        Surface(
            modifier = Modifier
                .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                .fillMaxSize()
                .pointerInput(item.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                when {
                                    offsetX.value >= thresholdPx -> {
                                        onAccept()
                                        offsetX.animateTo(revealWidthPx, tween(200))
                                    }
                                    offsetX.value <= -thresholdPx -> {
                                        offsetX.animateTo(-revealWidthPx, tween(200))
                                        onTriggerOverride()
                                    }
                                    else -> {
                                        onReset()
                                        offsetX.animateTo(0f, tween(200))
                                    }
                                }
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                val next = (offsetX.value + dragAmount)
                                    .coerceIn(-revealWidthPx * 1.25f, revealWidthPx * 1.25f)
                                offsetX.snapTo(next)
                            }
                        }
                    )
                },
            shape = RoundedCornerShape(14.dp),
            color = CardWhite,
            border = BorderStroke(1.dp, HairlineBorder)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Left Grip Dots + Chevron
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = Color(0xFFC5C0B8),
                        modifier = Modifier.size(18.dp)
                    )
                    if (item.decision == ItemDecision.PENDING) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = "Swipe Left",
                            tint = Color(0xFFB5B0A8),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Center Title & Rule Subtitle
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp),
                    horizontalAlignment = if (item.decision == ItemDecision.PENDING) {
                        Alignment.CenterHorizontally
                    } else {
                        Alignment.Start
                    }
                ) {
                    Text(
                        text = item.title,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (item.overrideReason != null) {
                            "Overridden: ${item.overrideReason}"
                        } else {
                            item.subtitle
                        },
                        fontSize = 12.5.sp,
                        color = if (item.overrideReason != null) CrimsonRed else TextMuted
                    )
                }

                // Right Chevron + Grip Dots
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.decision == ItemDecision.PENDING) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Swipe Right",
                            tint = Color(0xFFB5B0A8),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = Color(0xFFC5C0B8),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OverrideReasonBottomSheet(
    itemTitle: String,
    onDismiss: () -> Unit,
    onConfirmOverride: (String) -> Unit
) {
    val reasons = listOf(
        "Already equipped on unit",
        "Not indicated after visual check",
        "Supply depleted / unavailable",
        "Superseded by senior medic"
    )
    var selectedReason by remember { mutableStateOf(reasons.first()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = CreamyBackground,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Override $itemTitle",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Text(
                text = "Select protocol override reason for audit log:",
                fontSize = 13.5.sp,
                color = TextMuted
            )

            reasons.forEach { reason ->
                val isSelected = reason == selectedReason
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { selectedReason = reason },
                    shape = RoundedCornerShape(12.dp),
                    color = if (isSelected) CrimsonRed else CardWhite,
                    border = BorderStroke(1.dp, if (isSelected) CrimsonRed else HairlineBorder)
                ) {
                    Text(
                        text = reason,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = if (isSelected) CardWhite else TextPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = { onConfirmOverride(selectedReason) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonRed,
                    contentColor = CardWhite
                )
            ) {
                Text(
                    text = "Confirm Override",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}