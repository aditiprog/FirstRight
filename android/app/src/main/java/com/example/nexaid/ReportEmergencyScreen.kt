package com.example.nexaid

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SelectedBlushBg = Color(0xFFF7EFEF)

private val EmergencyIssueOptions = listOf(
    "Severe Bleeding",
    "Major Trauma",
    "Chest Pain",
    "Unresponsive",
    "Breathing Issue",
    "Burn Injury",
    "Choking",
    "Other"
)

@Composable
fun ReportEmergencyScreen(
    reporterName: String = "Rahul S.",
    reporterPhone: String = "+91 98765 43210",
    locationMode: String = "Live GPS",
    onBackClick: () -> Unit = {},
    onInfoClick: () -> Unit = {},
    onLocationClick: () -> Unit = {},
    onSubmitReport: (EmergencyReport) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var selectedIssues by remember { mutableStateOf(emptySet<String>()) }
    var adultCount by remember { mutableIntStateOf(1) }
    var childCount by remember { mutableIntStateOf(0) }
    var elderlyCount by remember { mutableIntStateOf(0) }
    var talking by remember { mutableStateOf("Yes") }
    var details by remember { mutableStateOf("") }
    var showZeroPatientError by remember { mutableStateOf(false) }

    val totalPatients = adultCount + childCount + elderlyCount
    val context = LocalContext.current
    var selectedLocationMode by remember {
        mutableStateOf(if (locationMode == "Home") "Home" else "Current")
    }
    var homeAddress by remember { mutableStateOf("") }
    var showHomeAddressDialog by remember { mutableStateOf(false) }
    var showNotesDialog by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(CreamyBackground)
            .statusBarsPadding()
    ) {
        // Slim Prototype Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(SegmentTrackGrey.copy(alpha = 0.7f))
                .padding(horizontal = 12.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "Prototype — Not an operational emergency service",
                fontSize = 10.sp,
                color = TextMuted,
                textAlign = TextAlign.Center
            )
        }

        // Compact Top Header Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = TextPrimary
                )
            }
            Text(
                text = "Report Emergency",
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onInfoClick,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = "Info",
                    tint = TextPrimary
                )
            }
        }

        // Compact Form Body (fits in 1 viewport on standard phones; scroll is only a fallback for tiny screens)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            // 1. Slim Reporter Strip
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "REPORTER",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextMuted
                    )
                    Text(
                        text = "$reporterName · $reporterPhone",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 2. Compact Location (Inline Current/Home Toggle + 1-line Map Card)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SectionLabel("LOCATION")
                    BinarySegmentedToggle(
                        options = listOf("Current", "Home"),
                        selectedOption = selectedLocationMode,
                        onOptionSelected = { selectedLocationMode = it },
                        verticalPadding = 5.dp,
                        modifier = Modifier.width(170.dp)
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = CardWhite,
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onLocationClick()
                            if (selectedLocationMode == "Home") {
                                if (homeAddress.isNotBlank()) {
                                    openMap(context, query = homeAddress.trim(), isCurrentLocation = false)
                                } else {
                                    showHomeAddressDialog = true
                                }
                            } else {
                                openMap(context, query = "", isCurrentLocation = true)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (selectedLocationMode == "Home") {
                                Icons.Rounded.Home
                            } else {
                                Icons.Rounded.LocationOn
                            },
                            contentDescription = "Location",
                            tint = if (selectedLocationMode == "Home") CrimsonRed else GpsPillText,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (selectedLocationMode == "Home") {
                                homeAddress.ifBlank { "Tap to add home address" }
                            } else {
                                "Current Address · Tap to open Map"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedLocationMode == "Home") {
                            Text(
                                text = if (homeAddress.isBlank()) "Add" else "Edit",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = CrimsonRed,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clickable { showHomeAddressDialog = true }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(GpsPillText)
                            )
                        }
                    }
                }
            }

            // 3. Main Issue (Compact 2x4 Grid)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("MAIN ISSUE")
                IssueSelectionGrid(
                    options = EmergencyIssueOptions,
                    selectedOptions = selectedIssues,
                    onToggleOption = { issue ->
                        selectedIssues = if (issue in selectedIssues) {
                            selectedIssues - issue
                        } else {
                            selectedIssues + issue
                        }
                    }
                )
            }

            // 4. Patients & Age Group (Compact 3 Separate Dropdowns)
            PatientBreakdownDropdownRow(
                adultCount = adultCount,
                childCount = childCount,
                elderlyCount = elderlyCount,
                showError = showZeroPatientError && totalPatients == 0,
                onAdultChange = {
                    adultCount = it
                    if (it + childCount + elderlyCount > 0) showZeroPatientError = false
                },
                onChildChange = {
                    childCount = it
                    if (adultCount + it + elderlyCount > 0) showZeroPatientError = false
                },
                onElderlyChange = {
                    elderlyCount = it
                    if (adultCount + childCount + it > 0) showZeroPatientError = false
                }
            )

            // 5. Conscious (Inline Row — saves vertical space)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "ARE THE PATIENT(S) CONSCIOUS?",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    BinarySegmentedToggle(
                        options = listOf("Yes", "No"),
                        selectedOption = talking,
                        onOptionSelected = { talking = it },
                        verticalPadding = 6.dp,
                        modifier = Modifier.width(120.dp)
                    )
                }
            }

            // 6. Optional Notes (Compact 1-line trigger -> opens Dialog on tap)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardWhite,
                border = BorderStroke(1.dp, HairlineBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showNotesDialog = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = details.ifBlank { "+ Add optional notes (landmark, floor, etc.)" },
                        fontSize = 12.sp,
                        color = if (details.isBlank()) TextMuted else TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit notes",
                        tint = if (details.isBlank()) TextMuted else CrimsonRed,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .size(15.dp)
                    )
                }
            }
        }

        // Bottom Submit CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(CreamyBackground)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            Button(
                onClick = {
                    if (totalPatients == 0) {
                        showZeroPatientError = true
                        return@Button
                    }
                    val ageGroupValue = formatAgeBreakdown(
                        adultCount = adultCount,
                        childCount = childCount,
                        elderlyCount = elderlyCount
                    )
                    val resolvedLocationMode = when {
                        selectedLocationMode == "Home" && homeAddress.isNotBlank() ->
                            "Home · ${homeAddress.trim()}"
                        selectedLocationMode == "Home" -> "Home"
                        else -> "Current Address"
                    }
                    onSubmitReport(
                        EmergencyReport(
                            reporterName = reporterName,
                            reporterPhone = reporterPhone,
                            locationMode = resolvedLocationMode,
                            selectedIssues = selectedIssues,
                            ageGroup = ageGroupValue,
                            patientCount = totalPatients.toString(),
                            talking = talking,
                            details = details.trim()
                        )
                    )
                },
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonRed,
                    contentColor = Color.White
                ),
                contentPadding = PaddingValues(vertical = 13.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Submit Emergency Report",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (showHomeAddressDialog) {
        EditHomeAddressDialog(
            initialAddress = homeAddress,
            onDismiss = { showHomeAddressDialog = false },
            onSave = { newAddress ->
                homeAddress = newAddress.trim()
                showHomeAddressDialog = false
            }
        )
    }

    if (showNotesDialog) {
        EditNotesDialog(
            initialNotes = details,
            onDismiss = { showNotesDialog = false },
            onSave = { newNotes ->
                details = newNotes.trim()
                showNotesDialog = false
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.5.sp,
        color = TextMuted
    )
}

@Composable
private fun IssueSelectionGrid(
    options: List<String>,
    selectedOptions: Set<String>,
    onToggleOption: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                rowItems.forEach { issue ->
                    val isSelected = issue in selectedOptions
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) CrimsonRed else CardWhite,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) CrimsonRed else HairlineBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onToggleOption(issue) }
                    ) {
                        Text(
                            text = issue,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isSelected) Color.White else TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                        )
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun PatientBreakdownDropdownRow(
    adultCount: Int,
    childCount: Int,
    elderlyCount: Int,
    showError: Boolean,
    onAdultChange: (Int) -> Unit,
    onChildChange: (Int) -> Unit,
    onElderlyChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val total = adultCount + childCount + elderlyCount

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("PATIENTS & AGE GROUP")
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (total == 0) Color(0xFF9E9A94) else CrimsonRed)
                    .padding(horizontal = 9.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "Total: $total",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AgeCountDropdown(
                label = "Adult",
                subLabel = "18–59",
                count = adultCount,
                onCountSelected = onAdultChange,
                modifier = Modifier.weight(1f)
            )
            AgeCountDropdown(
                label = "Child",
                subLabel = "0–17",
                count = childCount,
                onCountSelected = onChildChange,
                modifier = Modifier.weight(1f)
            )
            AgeCountDropdown(
                label = "Elderly",
                subLabel = "60+",
                count = elderlyCount,
                onCountSelected = onElderlyChange,
                modifier = Modifier.weight(1f)
            )
        }

        if (showError) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "At least 1 patient required",
                fontSize = 11.sp,
                color = CrimsonRed
            )
        }
    }
}

@Composable
private fun AgeCountDropdown(
    label: String,
    subLabel: String,
    count: Int,
    onCountSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }
    val presetOptions = listOf(0, 1, 2, 3)

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = subLabel,
                fontSize = 10.sp,
                color = TextMuted
            )
        }

        Spacer(modifier = Modifier.height(4.dp))

        Box(modifier = Modifier.fillMaxWidth()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = CardWhite,
                border = BorderStroke(
                    width = if (expanded) 1.5.dp else 1.dp,
                    color = if (expanded) CrimsonRed else HairlineBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = count.toString(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                    Icon(
                        imageVector = if (expanded) {
                            Icons.Rounded.KeyboardArrowUp
                        } else {
                            Icons.Rounded.KeyboardArrowDown
                        },
                        contentDescription = "$label count",
                        tint = TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier
                    .width(120.dp)
                    .background(CardWhite)
            ) {
                presetOptions.forEach { option ->
                    val isSelected = count == option
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = option.toString(),
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) CrimsonRed else TextPrimary
                            )
                        },
                        trailingIcon = if (isSelected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = CrimsonRed,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else null,
                        modifier = Modifier.background(if (isSelected) SelectedBlushBg else Color.Transparent),
                        onClick = {
                            onCountSelected(option)
                            expanded = false
                        }
                    )
                }

                HorizontalDivider(color = HairlineBorder)

                val isCustomSelected = count > 3
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "More...",
                            fontWeight = if (isCustomSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (isCustomSelected) CrimsonRed else TextPrimary
                        )
                    },
                    trailingIcon = if (isCustomSelected) {
                        {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = CrimsonRed,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else null,
                    modifier = Modifier.background(if (isCustomSelected) SelectedBlushBg else Color.Transparent),
                    onClick = {
                        expanded = false
                        showCustomDialog = true
                    }
                )
            }
        }
    }

    if (showCustomDialog) {
        CustomPatientCountDialog(
            label = label,
            initialCount = if (count > 3) count.toString() else "",
            onDismiss = { showCustomDialog = false },
            onConfirm = { newCount ->
                onCountSelected(newCount)
                showCustomDialog = false
            }
        )
    }
}

@Composable
private fun CustomPatientCountDialog(
    label: String,
    initialCount: String,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit
) {
    var input by remember { mutableStateOf(initialCount) }
    val parsed = input.toIntOrNull()
    val isValid = parsed != null && parsed in 0..99

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Text(
                text = "Number of $label patients",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { value ->
                    if (value.all { it.isDigit() } && value.length <= 2) {
                        input = value
                    }
                },
                label = { Text("Enter count (0–99)") },
                placeholder = { Text("e.g. 4, 6, 10") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CrimsonRed,
                    unfocusedBorderColor = HairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { parsed?.let(onConfirm) },
                enabled = isValid
            ) {
                Text(
                    text = "Set",
                    color = if (isValid) CrimsonRed else TextMuted
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted)
            }
        }
    )
}

@Composable
private fun BinarySegmentedToggle(
    options: List<String>,
    selectedOption: String,
    onOptionSelected: (String) -> Unit,
    verticalPadding: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(SegmentTrackGrey)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selectedOption
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (isSelected) CardWhite else Color.Transparent)
                    .clickable { onOptionSelected(option) }
                    .padding(vertical = verticalPadding),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = option,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isSelected) TextPrimary else TextMuted,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun EditHomeAddressDialog(
    initialAddress: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var input by remember { mutableStateOf(initialAddress) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Text(
                text = "Home Address",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                label = { Text("Enter address or landmark") },
                placeholder = { Text("e.g. House 12, Main Road, Bhopal") },
                singleLine = false,
                maxLines = 3,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CrimsonRed,
                    unfocusedBorderColor = HairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(input) },
                enabled = input.isNotBlank()
            ) {
                Text(
                    text = "Save",
                    color = if (input.isNotBlank()) CrimsonRed else TextMuted
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted)
            }
        }
    )
}

@Composable
private fun EditNotesDialog(
    initialNotes: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var input by remember { mutableStateOf(initialNotes) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardWhite,
        title = {
            Text(
                text = "Additional Details",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Landmark, floor, allergies, etc.") },
                minLines = 3,
                maxLines = 5,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CrimsonRed,
                    unfocusedBorderColor = HairlineBorder
                ),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(input) }) {
                Text("Save", color = CrimsonRed)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = TextMuted)
            }
        }
    )
}

private fun openMap(context: Context, query: String, isCurrentLocation: Boolean) {
    val mapUri = if (isCurrentLocation) {
        Uri.parse("https://www.google.com/maps/@?api=1&map_action=map")
    } else {
        Uri.parse("geo:0,0?q=${Uri.encode(query)}")
    }
    val mapIntent = Intent(Intent.ACTION_VIEW, mapUri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    try {
        context.startActivity(mapIntent)
    } catch (_: ActivityNotFoundException) {
        val webUrl = if (isCurrentLocation) {
            "https://www.google.com/maps"
        } else {
            "https://www.google.com/maps/search/?api=1&query=${Uri.encode(query)}"
        }
        try {
            val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(browserIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No map app found on device", Toast.LENGTH_SHORT).show()
        }
    }
}