package com.example.ember.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.UserProfileEntity
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.tvSelectionOutline

/**
 * Safely parses a hex color string like `#6366F1` into a Compose [Color].
 */
fun parseProfileColor(hex: String?): Color {
    val cleaned = hex?.trim().orEmpty()
    if (cleaned.isBlank()) return Color(0xFF6366F1)
    return runCatching {
        Color(android.graphics.Color.parseColor(if (cleaned.startsWith("#")) cleaned else "#$cleaned"))
    }.getOrDefault(Color(0xFF6366F1))
}

@Composable
fun ProfileAvatarBadge(
    initials: String,
    colorHex: String,
    size: Dp = 36.dp,
    isKidsProfile: Boolean = false,
    isPinProtected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val bg = parseProfileColor(colorHex)
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(bg, bg.copy(alpha = 0.78f))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials.uppercase().take(2).ifBlank { "P" },
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = (size.value * 0.40f).sp,
                maxLines = 1
            )
        }
        if (isPinProtected) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF111827),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.5f)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.34f).dp.coerceAtLeast(14.dp))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "PIN protected",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size((size.value * 0.20f).dp.coerceAtLeast(9.dp))
                    )
                }
            }
        } else if (isKidsProfile) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF065F46),
                border = BorderStroke(1.dp, Color(0xFF34D399)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.34f).dp.coerceAtLeast(14.dp))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.ChildCare,
                        contentDescription = "Kids profile",
                        tint = Color.White,
                        modifier = Modifier.size((size.value * 0.22f).dp.coerceAtLeast(10.dp))
                    )
                }
            }
        }
    }
}

/**
 * Full-screen Android TV "Who's Watching?" overlay featuring horizontal profile cards,
 * "+ Add Profile", "Manage Profiles", and inline editing / PIN prompt integration.
 */
@Composable
fun WhosWatchingOverlay(
    profiles: List<UserProfileEntity>,
    activeProfileId: String,
    profileTraktConnectedMap: Map<String, Boolean>,
    pendingPinProfile: UserProfileEntity?,
    pinErrorMessage: String?,
    onSelectProfile: (UserProfileEntity) -> Unit,
    onSubmitPin: (String) -> Unit,
    onDismissPin: () -> Unit,
    onSaveProfile: (
        existingId: String?,
        name: String,
        avatarColorHex: String,
        avatarInitials: String,
        pinCode: String?,
        isKidsProfile: Boolean,
        askOnStartup: Boolean
    ) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onOpenProfileSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    var isManageMode by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<UserProfileEntity?>(null) }
    var showCreateEditor by remember { mutableStateOf(false) }

    BackHandler(enabled = pendingPinProfile == null && !showCreateEditor && editingProfile == null) {
        if (isManageMode) isManageMode = false else onDismiss()
    }

    Surface(
        color = Color(0xF5090C14),
        modifier = Modifier
            .fillMaxSize()
            .testTag("whos_watching_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 40.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = if (isManageMode) "Manage Profiles" else "Who's Watching?",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                modifier = Modifier.testTag("whos_watching_title")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = if (isManageMode) {
                    "Select any profile to edit name, avatar color, 4-digit PIN, or Kids PG/TV-PG ceiling"
                } else {
                    "Each household profile keeps isolated watchlists, watch history, Home rails, filters, and Trakt account"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(34.dp))

            // Horizontal Row of Profile Cards + "+ Add Profile" card
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .focusGroup()
                    .testTag("whos_watching_profiles_row")
            ) {
                items(profiles, key = { it.id }) { profile ->
                    WhosWatchingProfileCard(
                        profile = profile,
                        isActive = profile.id == activeProfileId,
                        isManageMode = isManageMode,
                        isTraktConnected = profileTraktConnectedMap[profile.id] == true,
                        onClick = {
                            if (isManageMode) {
                                editingProfile = profile
                            } else {
                                onSelectProfile(profile)
                            }
                        }
                    )
                }
                item(key = "add_profile_card") {
                    AddProfileCard(onClick = { showCreateEditor = true })
                }
            }

            Spacer(modifier = Modifier.height(34.dp))

            // Bottom Action Controls: Manage Profiles, Profile Settings, Close
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.focusGroup()
            ) {
                OutlinedButton(
                    onClick = { isManageMode = !isManageMode },
                    border = BorderStroke(
                        1.5.dp,
                        if (isManageMode) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        .testTag("profile_manage_button")
                ) {
                    Icon(
                        imageVector = if (isManageMode) Icons.Default.Check else Icons.Default.Edit,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isManageMode) "Done Managing" else "Manage Profiles",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenProfileSettings()
                    },
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        .testTag("profile_open_settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Profile Settings", color = Color.White, fontWeight = FontWeight.SemiBold)
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 46.dp)
                        .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                        .testTag("profile_picker_close_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFCBD5E1), modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Close", color = Color(0xFFCBD5E1))
                }
            }
        }
    }

    // D-pad compatible 4-digit PIN Prompt Overlay
    if (pendingPinProfile != null) {
        ProfilePinPromptDialog(
            profile = pendingPinProfile,
            errorMessage = pinErrorMessage,
            onSubmitPin = onSubmitPin,
            onDismiss = onDismissPin
        )
    }

    // Create / Edit Profile Dialog
    if (showCreateEditor || editingProfile != null) {
        val target = editingProfile
        ProfileEditorDialog(
            existingProfile = target,
            onSave = { name, colorHex, initials, pin, isKids, askOnStartup ->
                onSaveProfile(target?.id, name, colorHex, initials, pin, isKids, askOnStartup)
                showCreateEditor = false
                editingProfile = null
            },
            onDelete = if (target != null && !target.isPrimary) {
                {
                    onDeleteProfile(target.id)
                    editingProfile = null
                }
            } else null,
            onDismiss = {
                showCreateEditor = false
                editingProfile = null
            }
        )
    }
}

@Composable
private fun WhosWatchingProfileCard(
    profile: UserProfileEntity,
    isActive: Boolean,
    isManageMode: Boolean,
    isTraktConnected: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val accent = parseProfileColor(profile.avatarColorHex)

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isFocused) Color(0xFF1C2336) else Color(0xFF121725),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else if (isActive) 1.5.dp else 1.dp,
            color = when {
                isFocused -> Color.White
                isActive -> accent
                else -> Color.White.copy(alpha = 0.16f)
            }
        ),
        modifier = Modifier
            .width(172.dp)
            .heightIn(min = 212.dp)
            .tvFocusBorderOverlay(focused = isFocused, selected = isActive, shape = RoundedCornerShape(20.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("profile_card_${profile.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                ProfileAvatarBadge(
                    initials = profile.avatarInitials,
                    colorHex = profile.avatarColorHex,
                    size = 86.dp,
                    isKidsProfile = profile.isKidsProfile,
                    isPinProtected = profile.isPinProtected
                )
                if (isManageMode) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xCC0F172A),
                        border = BorderStroke(1.5.dp, Color.White),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit ${profile.name}",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = profile.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (profile.isKidsProfile) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF065F46),
                        border = BorderStroke(1.dp, Color(0xFF34D399))
                    ) {
                        Text(
                            text = "KIDS • PG",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                } else if (isActive) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = accent.copy(alpha = 0.28f),
                        border = BorderStroke(1.dp, accent)
                    ) {
                        Text(
                            text = "ACTIVE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                } else if (isTraktConnected) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xFF7F1D1D).copy(alpha = 0.45f)
                    ) {
                        Text(
                            text = "Trakt",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFFCA5A5),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    Text(
                        text = if (profile.isPinProtected) "PIN Locked" else "Local & Cloud",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }
        }
    }
}

@Composable
private fun AddProfileCard(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (isFocused) Color(0xFF1C2336) else Color(0xFF101420),
        border = BorderStroke(
            width = if (isFocused) 2.5.dp else 1.dp,
            color = if (isFocused) Color.White else Color.White.copy(alpha = 0.20f)
        ),
        modifier = Modifier
            .width(172.dp)
            .heightIn(min = 212.dp)
            .tvFocusBorderOverlay(focused = isFocused, shape = RoundedCornerShape(20.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("profile_add_button")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Surface(
                shape = CircleShape,
                color = Color.White.copy(alpha = 0.08f),
                border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.35f)),
                modifier = Modifier.size(86.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Profile",
                        tint = Color.White,
                        modifier = Modifier.size(38.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "+ Add Profile",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Adult or Kids",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8)
            )
        }
    }
}

/**
 * D-pad compatible 4-digit PIN entry dialog for PIN-protected household profiles.
 */
@Composable
fun ProfilePinPromptDialog(
    profile: UserProfileEntity,
    errorMessage: String?,
    onSubmitPin: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var entered by remember(profile.id) { mutableStateOf("") }

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank()) {
            entered = ""
        }
    }

    fun appendDigit(digit: Char) {
        if (entered.length >= 4) return
        val next = entered + digit
        entered = next
        if (next.length == 4) {
            onSubmitPin(next)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF111624),
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
                .widthIn(min = 360.dp, max = 440.dp)
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyUp) {
                        val digit = when (ev.key) {
                            Key.Zero, Key.NumPad0 -> '0'
                            Key.One, Key.NumPad1 -> '1'
                            Key.Two, Key.NumPad2 -> '2'
                            Key.Three, Key.NumPad3 -> '3'
                            Key.Four, Key.NumPad4 -> '4'
                            Key.Five, Key.NumPad5 -> '5'
                            Key.Six, Key.NumPad6 -> '6'
                            Key.Seven, Key.NumPad7 -> '7'
                            Key.Eight, Key.NumPad8 -> '8'
                            Key.Nine, Key.NumPad9 -> '9'
                            else -> null
                        }
                        when {
                            digit != null -> {
                                appendDigit(digit)
                                true
                            }
                            ev.key == Key.Backspace -> {
                                entered = entered.dropLast(1)
                                true
                            }
                            else -> false
                        }
                    } else false
                }
                .testTag("profile_pin_dialog")
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ProfileAvatarBadge(
                    initials = profile.avatarInitials,
                    colorHex = profile.avatarColorHex,
                    size = 56.dp,
                    isPinProtected = true
                )
                Text(
                    text = "Enter PIN for ${profile.name}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                // 4 PIN Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { idx ->
                        val filled = idx < entered.length
                        Surface(
                            shape = CircleShape,
                            color = if (filled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.12f),
                            border = BorderStroke(
                                1.5.dp,
                                if (filled) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.35f)
                            ),
                            modifier = Modifier
                                .size(18.dp)
                                .testTag("pin_dot_$idx")
                        ) {}
                    }
                }

                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFF87171),
                        modifier = Modifier.testTag("pin_error_text")
                    )
                }

                // 3x4 D-pad Numeric Keypad
                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                    listOf("CLR", "0", "DEL")
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.focusGroup()
                ) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { key ->
                                val tag = when (key) {
                                    "CLR" -> "pin_key_clear"
                                    "DEL" -> "pin_key_backspace"
                                    else -> "pin_key_$key"
                                }
                                PinKeypadButton(
                                    label = key,
                                    testTag = tag,
                                    onClick = {
                                        when (key) {
                                            "CLR" -> entered = ""
                                            "DEL" -> entered = entered.dropLast(1)
                                            else -> appendDigit(key.first())
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .tvSelectionOutline(shape = RoundedCornerShape(10.dp))
                        .testTag("pin_cancel_button")
                ) {
                    Text("Cancel", color = Color(0xFF94A3B8))
                }
            }
        }
    }
}

@Composable
private fun PinKeypadButton(
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isFocused) MaterialTheme.colorScheme.primary else Color(0xFF1E263A),
        border = BorderStroke(
            width = if (isFocused) 2.dp else 1.dp,
            color = if (isFocused) Color.White else Color.White.copy(alpha = 0.16f)
        ),
        modifier = Modifier
            .size(width = 88.dp, height = 52.dp)
            .tvFocusBorderOverlay(focused = isFocused, shape = RoundedCornerShape(12.dp))
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .semantics(mergeDescendants = true) {}
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (label == "DEL") {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "Backspace",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            } else {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

/**
 * Create / Edit Household Profile dialog (used from both "Who's Watching?" and Settings -> Profiles).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileEditorDialog(
    existingProfile: UserProfileEntity?,
    onSave: (
        name: String,
        avatarColorHex: String,
        avatarInitials: String,
        pinCode: String?,
        isKidsProfile: Boolean,
        askOnStartup: Boolean
    ) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val isPrimary = existingProfile?.isPrimary == true
    var name by remember(existingProfile?.id) { mutableStateOf(existingProfile?.name.orEmpty()) }
    var initials by remember(existingProfile?.id) { mutableStateOf(existingProfile?.avatarInitials.orEmpty()) }
    var selectedColor by remember(existingProfile?.id) {
        mutableStateOf(existingProfile?.avatarColorHex ?: UserProfileEntity.DEFAULT_PRIMARY_COLOR_HEX)
    }
    var pinCode by remember(existingProfile?.id) { mutableStateOf(existingProfile?.pinCode.orEmpty()) }
    var isKidsProfile by remember(existingProfile?.id) { mutableStateOf(existingProfile?.isKidsProfile == true) }
    var askOnStartup by remember(existingProfile?.id) { mutableStateOf(existingProfile?.askOnStartup == true) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        BackHandler(onBack = onDismiss)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color(0xFF121725),
            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.2f)),
            modifier = Modifier
                .widthIn(min = 440.dp, max = 580.dp)
                .padding(24.dp)
                .testTag("profile_editor_dialog")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    ProfileAvatarBadge(
                        initials = initials.ifBlank { UserProfileEntity.deriveInitials(name) },
                        colorHex = selectedColor,
                        size = 56.dp,
                        isKidsProfile = isKidsProfile,
                        isPinProtected = pinCode.length == 4
                    )
                    Column {
                        Text(
                            text = if (existingProfile == null) "Create Profile" else "Edit ${existingProfile.name}",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = if (isKidsProfile) "Local-only Kids Profile (PG / TV-PG ceiling)" else "Syncs to users/{uid}/profiles/{profileId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(40)
                        if (initials.isBlank() || existingProfile == null) {
                            initials = UserProfileEntity.deriveInitials(name)
                        }
                    },
                    label = { Text("Profile Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_editor_name_input")
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = initials,
                        onValueChange = { initials = it.uppercase().take(2) },
                        label = { Text("Initials") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("profile_editor_initials_input")
                    )
                    OutlinedTextField(
                        value = pinCode,
                        onValueChange = { pinCode = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text("4-Digit PIN (Optional)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier
                            .weight(1.5f)
                            .testTag("profile_editor_pin_input")
                    )
                }

                // Avatar Color Swatches
                Text(
                    text = "Avatar Color",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color(0xFFCBD5E1)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    UserProfileEntity.AVATAR_COLOR_PALETTE.forEach { hex ->
                        val selected = selectedColor.equals(hex, ignoreCase = true)
                        Surface(
                            shape = CircleShape,
                            color = parseProfileColor(hex),
                            border = BorderStroke(if (selected) 3.dp else 1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .size(38.dp)
                                .tvSelectionOutline(shape = CircleShape)
                                .clickable { selectedColor = hex }
                                .testTag("profile_color_$hex")
                        ) {
                            if (selected) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Check, contentDescription = "Selected color", tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                // Kids Profile Toggle (PG / TV-PG ceiling)
                if (!isPrimary) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Kids / Family Profile (PG & TV-PG Ceiling)",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White
                            )
                            Text(
                                text = "Restricts catalog to G, PG, TV-Y, TV-G, and TV-PG titles; kept strictly local",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Switch(
                            checked = isKidsProfile,
                            onCheckedChange = { isKidsProfile = it },
                            modifier = Modifier.testTag("profile_editor_kids_switch")
                        )
                    }
                }

                // Ask on Startup Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ask \"Who's Watching?\" on Startup",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White
                        )
                        Text(
                            text = "Prompt for profile selection when vSeeTrakr opens",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8)
                        )
                    }
                    Switch(
                        checked = askOnStartup,
                        onCheckedChange = { askOnStartup = it },
                        modifier = Modifier.testTag("profile_editor_ask_startup_switch")
                    )
                }

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (onDelete != null) {
                        OutlinedButton(
                            onClick = onDelete,
                            border = BorderStroke(1.dp, Color(0xFFEF4444)),
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                .testTag("profile_editor_delete_button")
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = Color(0xFFF87171), modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Delete", color = Color(0xFFF87171))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                .testTag("profile_editor_cancel_button")
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                onSave(
                                    name.trim(),
                                    selectedColor,
                                    initials.trim().ifBlank { UserProfileEntity.deriveInitials(name) },
                                    UserProfileEntity.normalizePin(pinCode),
                                    isKidsProfile,
                                    askOnStartup
                                )
                            },
                            enabled = name.trim().isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            modifier = Modifier
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                .testTag("profile_editor_save_button")
                        ) {
                            Text(if (existingProfile == null) "Create Profile" else "Save Changes")
                        }
                    }
                }
            }
        }
    }
}
