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
import com.example.ui.components.TvClickOnlyOutlinedTextField as OutlinedTextField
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.local.UserProfileEntity
import com.example.data.remote.LocalImportServerState
import com.example.data.remote.QrCodeGenerator
import com.example.ui.components.tvFocusBorderOverlay
import com.example.ui.components.safeRequestFocusAfterFrame
import com.example.ui.components.tvSelectionOutline
import java.io.File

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
    isFocused: Boolean = false,
    ringWidth: Dp = (size.value * 0.055f).dp.coerceIn(2.2.dp, 4.5.dp),
    avatarUrl: String? = null,
    modifier: Modifier = Modifier
) {
    val ringColor = parseProfileColor(colorHex)
    val context = LocalContext.current
    val normalizedAvatar = avatarUrl?.trim()?.takeIf { it.isNotBlank() }
    var imageLoadFailed by remember(normalizedAvatar) { mutableStateOf(false) }
    val imageModel = remember(normalizedAvatar) {
        when {
            normalizedAvatar == null -> null
            normalizedAvatar.startsWith("/") -> File(normalizedAvatar)
            else -> normalizedAvatar
        }
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // Nabo-style dark circular core with subtle accent sheen & vibrant colored outer ring
        Surface(
            shape = CircleShape,
            color = Color(0xFF101522),
            border = BorderStroke(
                width = if (isFocused) ringWidth + 1.dp else ringWidth,
                color = ringColor
            ),
            shadowElevation = if (isFocused) 12.dp else 0.dp,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                ringColor.copy(alpha = if (isFocused) 0.34f else 0.22f),
                                Color(0xFF0E1320)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials.uppercase().take(2).ifBlank { "P" },
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = (size.value * 0.36f).sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1
                )
                if (imageModel != null && !imageLoadFailed) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(imageModel)
                            .crossfade(true)
                            .build(),
                        contentDescription = "Profile avatar",
                        contentScale = ContentScale.Crop,
                        onError = { imageLoadFailed = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .testTag("profile_avatar_custom_image")
                    )
                }
            }
        }
        if (isPinProtected) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF111827),
                border = BorderStroke(1.2.dp, Color(0xFFFBBF24)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.30f).dp.coerceIn(14.dp, 28.dp))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "PIN protected",
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size((size.value * 0.17f).dp.coerceIn(9.dp, 16.dp))
                    )
                }
            }
        } else if (isKidsProfile) {
            Surface(
                shape = CircleShape,
                color = Color(0xFF065F46),
                border = BorderStroke(1.2.dp, Color(0xFF34D399)),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size((size.value * 0.30f).dp.coerceIn(14.dp, 28.dp))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.ChildCare,
                        contentDescription = "Kids profile",
                        tint = Color.White,
                        modifier = Modifier.size((size.value * 0.19f).dp.coerceIn(10.dp, 17.dp))
                    )
                }
            }
        }
    }
}

/**
 * Full-screen Nabo-style Android TV "Who's Watching?" overlay featuring a clean dark backdrop,
 * centered title, centered horizontal row of large circular profile avatars with vibrant colored
 * outer rings & bold centered initials, a "+" Add Profile circle, and a D-pad focusable
 * "Edit Profiles" toggle button below the avatar row.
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
    onDismiss: () -> Unit,
    profileAvatarUrls: Map<String, String> = emptyMap(),
    googleAccountPhotoUrl: String? = null,
    importServerState: LocalImportServerState = LocalImportServerState(),
    googleDriveStatusMessage: String? = null,
    isGoogleDriveBusy: Boolean = false,
    onSetProfileAvatar: (profileId: String, avatarUrlOrPath: String?) -> Unit = { _, _ -> },
    onStartAvatarQrServer: (profileId: String) -> Unit = {},
    onImportAvatarFromGoogleDrive: (profileId: String) -> Unit = {}
) {
    var isEditMode by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<UserProfileEntity?>(null) }
    var showCreateEditor by remember { mutableStateOf(false) }
    val initialProfileFocusRequester = remember { FocusRequester() }
    val focusTargetProfileId = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.id == activeProfileId }?.id ?: profiles.firstOrNull()?.id
    }

    BackHandler(enabled = pendingPinProfile == null && !showCreateEditor && editingProfile == null) {
        if (isEditMode) isEditMode = false else onDismiss()
    }

    Surface(
        color = Color(0xF7070A12),
        modifier = Modifier
            .fillMaxSize()
            .testTag("whos_watching_overlay")
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF141D33).copy(alpha = 0.55f),
                            Color(0xFF070A12)
                        ),
                        radius = 1100f
                    )
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 48.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Who's Watching?",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("whos_watching_title")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = if (isEditMode) {
                        "Edit Mode ON — Select any profile to rename, change ring color, set/clear PIN, Kids mode, or delete"
                    } else {
                        "Choose a profile to load its watchlists, watch history, Home rails, and Trakt account"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isEditMode) MaterialTheme.colorScheme.primary else Color(0xFF94A3B8),
                    fontWeight = if (isEditMode) FontWeight.SemiBold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.testTag("whos_watching_subtitle")
                )

                Spacer(modifier = Modifier.height(42.dp))

                // Centered Horizontal Row of Large Circular Profile Avatars + "+" Add Profile Circle
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusGroup()
                        .testTag("whos_watching_profiles_row"),
                    horizontalArrangement = Arrangement.spacedBy(32.dp, Alignment.CenterHorizontally),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    items(profiles, key = { it.id }) { profile ->
                        val isInitialFocusTarget = profile.id == focusTargetProfileId
                        if (isInitialFocusTarget) {
                            LaunchedEffect(profile.id) {
                                initialProfileFocusRequester.safeRequestFocusAfterFrame()
                            }
                        }
                        WhosWatchingProfileAvatarItem(
                            profile = profile,
                            avatarUrl = profileAvatarUrls[profile.id],
                            isActive = profile.id == activeProfileId,
                            isEditMode = isEditMode,
                            isTraktConnected = profileTraktConnectedMap[profile.id] == true,
                            focusRequester = if (isInitialFocusTarget) initialProfileFocusRequester else null,
                            onClick = {
                                if (isEditMode) {
                                    editingProfile = profile
                                } else {
                                    onSelectProfile(profile)
                                }
                            }
                        )
                    }
                    item(key = "add_profile_card") {
                        AddProfileCircleItem(onClick = { showCreateEditor = true })
                    }
                }

                Spacer(modifier = Modifier.height(42.dp))

                // Bottom Controls: Prominent "Edit Profiles" Toggle Button + Settings & Close
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.focusGroup()
                ) {
                    val editBtnInteraction = remember { MutableInteractionSource() }
                    val editBtnFocused by editBtnInteraction.collectIsFocusedAsState()
                    val editBtnShape = RoundedCornerShape(24.dp)
                    Surface(
                        onClick = { isEditMode = !isEditMode },
                        interactionSource = editBtnInteraction,
                        shape = editBtnShape,
                        color = when {
                            isEditMode -> MaterialTheme.colorScheme.primary
                            editBtnFocused -> Color.White.copy(alpha = 0.18f)
                            else -> Color(0xFF141B2D)
                        },
                        border = BorderStroke(
                            width = if (isEditMode) 2.dp else 1.2.dp,
                            color = when {
                                editBtnFocused -> Color.Transparent
                                isEditMode -> MaterialTheme.colorScheme.primary
                                else -> Color.White.copy(alpha = 0.32f)
                            }
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvFocusBorderOverlay(
                                focused = editBtnFocused,
                                selected = isEditMode,
                                shape = editBtnShape,
                                focusScale = 1.0f
                            )
                            .testTag("profile_manage_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Default.Check else Icons.Default.Edit,
                                contentDescription = null,
                                tint = if (isEditMode) MaterialTheme.colorScheme.onPrimary else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (isEditMode) "Done Editing" else "Edit Profiles",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (isEditMode) MaterialTheme.colorScheme.onPrimary else Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenProfileSettings()
                        },
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.24f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp), focusScale = 1.0f)
                            .testTag("profile_open_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            tint = Color(0xFFCBD5E1),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Profile Settings", color = Color(0xFFCBD5E1), fontWeight = FontWeight.Medium)
                    }

                    TextButton(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp), focusScale = 1.0f)
                            .testTag("profile_picker_close_button")
                    ) {
                        Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Close", color = Color(0xFF94A3B8))
                    }
                }
            }
        }
    }

    // D-pad compatible 4-digit PIN Prompt Overlay
    if (pendingPinProfile != null) {
        ProfilePinPromptDialog(
            profile = pendingPinProfile,
            avatarUrl = profileAvatarUrls[pendingPinProfile.id],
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
            currentAvatarUrl = target?.let { profileAvatarUrls[it.id] },
            googleAccountPhotoUrl = googleAccountPhotoUrl,
            importServerState = importServerState,
            googleDriveStatusMessage = googleDriveStatusMessage,
            isGoogleDriveBusy = isGoogleDriveBusy,
            onSetProfileAvatar = { urlOrPath ->
                val targetId = target?.id ?: activeProfileId
                onSetProfileAvatar(targetId, urlOrPath)
            },
            onStartAvatarQrServer = {
                val targetId = target?.id ?: activeProfileId
                onStartAvatarQrServer(targetId)
            },
            onImportAvatarFromGoogleDrive = {
                val targetId = target?.id ?: activeProfileId
                onImportAvatarFromGoogleDrive(targetId)
            },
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
private fun WhosWatchingProfileAvatarItem(
    profile: UserProfileEntity,
    avatarUrl: String? = null,
    isActive: Boolean,
    isEditMode: Boolean,
    isTraktConnected: Boolean,
    focusRequester: FocusRequester? = null,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val accent = parseProfileColor(profile.avatarColorHex)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .widthIn(min = 128.dp, max = 148.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("profile_card_${profile.id}")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(116.dp)
                .tvFocusBorderOverlay(
                    focused = isFocused,
                    selected = isActive,
                    shape = CircleShape,
                    focusScale = 1.05f
                )
        ) {
            ProfileAvatarBadge(
                initials = profile.avatarInitials,
                colorHex = profile.avatarColorHex,
                size = 116.dp,
                isKidsProfile = profile.isKidsProfile,
                isPinProtected = profile.isPinProtected,
                isFocused = isFocused,
                ringWidth = if (isFocused) 0.dp else 3.dp,
                avatarUrl = avatarUrl
            )
            if (isEditMode) {
                Box(
                    modifier = Modifier
                        .size(116.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xE60F172A),
                        border = BorderStroke(1.5.dp, Color.White),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = "Edit ${profile.name}",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        Text(
            text = profile.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isFocused || isActive) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isFocused || isActive) Color.White else Color(0xFFCBD5E1),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        // Subtle status pill beneath the name
        when {
            isEditMode -> {
                Text(
                    text = "Tap to Edit",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            profile.isKidsProfile -> {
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
            }
            isActive -> {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = accent.copy(alpha = 0.24f),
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
            }
            isTraktConnected -> {
                Text(
                    text = "Trakt Connected",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFCA5A5)
                )
            }
            profile.isPinProtected -> {
                Text(
                    text = "PIN Locked",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFBBF24)
                )
            }
        }
    }
}

@Composable
private fun AddProfileCircleItem(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .widthIn(min = 128.dp, max = 148.dp)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .testTag("profile_add_button")
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(116.dp)
                .tvFocusBorderOverlay(
                    focused = isFocused,
                    shape = CircleShape,
                    focusScale = 1.05f
                )
        ) {
            Surface(
                shape = CircleShape,
                color = if (isFocused) Color(0xFF1E293B) else Color(0xFF101522),
                border = BorderStroke(
                    width = 2.dp,
                    color = if (isFocused) Color.Transparent else Color.White.copy(alpha = 0.30f)
                ),
                modifier = Modifier.size(116.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Profile",
                        tint = Color.White,
                        modifier = Modifier.size(44.dp)
                    )
                }
            }
        }
        Text(
            text = "Add Profile",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isFocused) Color.White else Color(0xFFCBD5E1),
            textAlign = TextAlign.Center
        )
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
    onDismiss: () -> Unit,
    avatarUrl: String? = null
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
                    isPinProtected = true,
                    avatarUrl = avatarUrl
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
                    shape = RoundedCornerShape(10.dp),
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
    onDismiss: () -> Unit,
    currentAvatarUrl: String? = null,
    googleAccountPhotoUrl: String? = null,
    importServerState: LocalImportServerState = LocalImportServerState(),
    googleDriveStatusMessage: String? = null,
    isGoogleDriveBusy: Boolean = false,
    onSetProfileAvatar: (String?) -> Unit = {},
    onStartAvatarQrServer: () -> Unit = {},
    onImportAvatarFromGoogleDrive: () -> Unit = {}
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
    var showLinkedUrlInput by remember(existingProfile?.id) { mutableStateOf(false) }
    var linkedUrlDraft by remember(existingProfile?.id, currentAvatarUrl) {
        mutableStateOf(
            if (currentAvatarUrl?.startsWith("http", ignoreCase = true) == true) currentAvatarUrl else ""
        )
    }
    var showQrUploadPanel by remember(existingProfile?.id) { mutableStateOf(false) }
    val avatarProfileId = existingProfile?.id ?: UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID
    val avatarQrUrl = remember(importServerState, avatarProfileId) {
        importServerState.buildAvatarUploadUrl(avatarProfileId)
    }
    val avatarQrBitmap = remember(avatarQrUrl) {
        if (avatarQrUrl.isNotBlank()) QrCodeGenerator.generateQrBitmap(avatarQrUrl, sizePx = 220) else null
    }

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
                .widthIn(min = 440.dp, max = 600.dp)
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
                        isPinProtected = pinCode.length == 4,
                        avatarUrl = currentAvatarUrl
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

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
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
                    if (pinCode.isNotEmpty()) {
                        OutlinedButton(
                            onClick = { pinCode = "" },
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.30f)),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .tvSelectionOutline(shape = RoundedCornerShape(12.dp))
                                .testTag("profile_editor_clear_pin_button")
                        ) {
                            Text("Clear PIN", color = Color.White)
                        }
                    }
                }

                // Custom Profile Avatar Source Picker
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Profile Avatar",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFCBD5E1)
                    )
                    val optionShape = RoundedCornerShape(12.dp)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                showLinkedUrlInput = false
                                showQrUploadPanel = false
                                onSetProfileAvatar(null)
                            },
                            shape = optionShape,
                            border = BorderStroke(
                                1.dp,
                                if (currentAvatarUrl.isNullOrBlank()) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.28f)
                            ),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = optionShape, focusScale = 1.0f)
                                .testTag("avatar_option_initials")
                        ) {
                            Text("Initials", color = Color.White)
                        }

                        if (!googleAccountPhotoUrl.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = {
                                    showLinkedUrlInput = false
                                    showQrUploadPanel = false
                                    onSetProfileAvatar(googleAccountPhotoUrl)
                                },
                                shape = optionShape,
                                border = BorderStroke(
                                    1.dp,
                                    if (currentAvatarUrl == googleAccountPhotoUrl) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.28f)
                                ),
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .tvSelectionOutline(shape = optionShape, focusScale = 1.0f)
                                    .testTag("avatar_option_google")
                            ) {
                                Text("Google Photo", color = Color.White)
                            }
                        }

                        OutlinedButton(
                            onClick = {
                                showLinkedUrlInput = !showLinkedUrlInput
                                showQrUploadPanel = false
                            },
                            shape = optionShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = optionShape, focusScale = 1.0f)
                                .testTag("avatar_option_linked_url")
                        ) {
                            Text("Linked URL", color = Color.White)
                        }

                        OutlinedButton(
                            onClick = {
                                showLinkedUrlInput = false
                                showQrUploadPanel = true
                                onStartAvatarQrServer()
                            },
                            shape = optionShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = optionShape, focusScale = 1.0f)
                                .testTag("avatar_option_qr")
                        ) {
                            Text("Upload via QR", color = Color.White)
                        }

                        OutlinedButton(
                            onClick = {
                                showLinkedUrlInput = false
                                showQrUploadPanel = true
                                onImportAvatarFromGoogleDrive()
                            },
                            enabled = !isGoogleDriveBusy,
                            shape = optionShape,
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .tvSelectionOutline(shape = optionShape, focusScale = 1.0f)
                                .testTag("avatar_option_drive")
                        ) {
                            Text(if (isGoogleDriveBusy) "Importing…" else "Google Drive", color = Color.White)
                        }
                    }

                    if (!googleDriveStatusMessage.isNullOrBlank()) {
                        Text(
                            text = googleDriveStatusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF93C5FD),
                            modifier = Modifier.testTag("avatar_drive_status_text")
                        )
                    }

                    if (showLinkedUrlInput) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = linkedUrlDraft,
                                onValueChange = { linkedUrlDraft = it.trim() },
                                label = { Text("Image URL (https://…)") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("avatar_linked_url_input")
                            )
                            Button(
                                onClick = {
                                    val clean = linkedUrlDraft.trim()
                                    if (clean.startsWith("http://", ignoreCase = true) ||
                                        clean.startsWith("https://", ignoreCase = true)
                                    ) {
                                        onSetProfileAvatar(clean)
                                        showLinkedUrlInput = false
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .tvSelectionOutline(shape = RoundedCornerShape(12.dp), focusScale = 1.0f)
                                    .testTag("avatar_linked_url_apply_button")
                            ) {
                                Text("Apply")
                            }
                        }
                    }

                    if (showQrUploadPanel && (importServerState.isRunning || avatarQrUrl.isNotBlank())) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0B101D),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("avatar_qr_upload_panel")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (avatarQrBitmap != null) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.White,
                                        modifier = Modifier.size(110.dp)
                                    ) {
                                        Image(
                                            bitmap = avatarQrBitmap.asImageBitmap(),
                                            contentDescription = "Scan QR to upload profile avatar",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(6.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Phone Companion Avatar Upload",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = "Scan the QR code from your phone on the same Wi-Fi to upload a PNG/JPG/WebP avatar.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF94A3B8)
                                    )
                                    if (avatarQrUrl.isNotBlank()) {
                                        Text(
                                            text = "$avatarQrUrl  •  PIN: ${importServerState.pin}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF34D399)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Ring Color Swatches
                Text(
                    text = "Ring Color",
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
                            shape = RoundedCornerShape(12.dp),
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
                            shape = RoundedCornerShape(12.dp),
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
                            shape = RoundedCornerShape(12.dp),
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
