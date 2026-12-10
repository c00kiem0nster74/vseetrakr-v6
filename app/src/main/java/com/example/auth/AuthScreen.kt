package com.example.auth

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MovieFilter
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.ui.components.tvSelectionOutline
import androidx.credentials.CredentialManager
import com.example.R

@Composable
fun AuthScreen(
    onAuthSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val primaryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = onAuthSuccess,
            onUnauthenticated = {
                try {
                    primaryFocusRequester.requestFocus()
                } catch (_: Exception) {
                }
            },
            scope = scope
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hero_cinema),
            contentDescription = "Cinematic streaming backdrop",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            alpha = 0.42f
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.background.copy(alpha = 0.45f),
                            MaterialTheme.colorScheme.background.copy(alpha = 0.92f),
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            val isWideTv = maxWidth >= 720.dp

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                ),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .widthIn(max = if (isWideTv) 920.dp else 520.dp)
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.large
                    )
            ) {
                if (isWideTv) {
                    Row(
                        modifier = Modifier.padding(28.dp),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.Start
                        ) {
                            BrandAndFeaturesHeader(centered = false)
                        }
                        Column(
                            modifier = Modifier.weight(0.95f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            SignInActionPanel(
                                errorMessage = errorMessage,
                                primaryFocusRequester = primaryFocusRequester,
                                onAuthSuccess = {
                                    errorMessage = null
                                    onAuthSuccess()
                                },
                                onAuthError = { msg -> errorMessage = msg }
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        BrandAndFeaturesHeader(centered = true)
                        Spacer(modifier = Modifier.height(20.dp))
                        SignInActionPanel(
                            errorMessage = errorMessage,
                            primaryFocusRequester = primaryFocusRequester,
                            onAuthSuccess = {
                                errorMessage = null
                                onAuthSuccess()
                            },
                            onAuthError = { msg -> errorMessage = msg }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandAndFeaturesHeader(centered: Boolean) {
    Column(horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Image(
            painter = painterResource(id = R.drawable.img_app_icon_fg),
            contentDescription = stringResource(R.string.app_name),
            modifier = Modifier
                .size(68.dp)
                .clip(RoundedCornerShape(18.dp))
        )
        Spacer(modifier = Modifier.height(14.dp))

        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Unified VOD Command Center for vSeeBox V6 Plus, Android TV & Mobile",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(18.dp))

        FeatureBullet(
            icon = Icons.Default.Tv,
            title = "Centralized VOD Search & Launch",
            subtitle = "Aggregate Heat, Ultra & TMDB artwork with one-tap deep launch"
        )
        Spacer(modifier = Modifier.height(10.dp))
        FeatureBullet(
            icon = Icons.Default.MovieFilter,
            title = "Episode Progress & 90% Auto-Scrobble",
            subtitle = "Track seasons, Trakt VIP Up Next, and personalized recommendations"
        )
        Spacer(modifier = Modifier.height(10.dp))
        FeatureBullet(
            icon = Icons.Default.CloudSync,
            title = "Multi-Profile Cloud Sync & Offline Cache",
            subtitle = "Sync watchlists across household screens and browse offline while traveling"
        )
    }
}

@Composable
private fun SignInActionPanel(
    errorMessage: String?,
    primaryFocusRequester: FocusRequester,
    onAuthSuccess: () -> Unit,
    onAuthError: (String) -> Unit
) {
    val context = LocalContext.current
    val playServicesLimited = remember(context) {
        com.example.data.remote.GoogleAuthManager.isPlayServicesLimited(context)
    }
    var manualGoogleEmail by remember { mutableStateOf("") }
    var showManualFallback by remember { mutableStateOf(playServicesLimited || !errorMessage.isNullOrBlank()) }

    LaunchedEffect(errorMessage) {
        if (!errorMessage.isNullOrBlank()) showManualFallback = true
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!errorMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 14.dp)
            ) {
                Text(
                    text = errorMessage,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        GoogleSignInButton(
            onAuthSuccess = onAuthSuccess,
            onAuthError = onAuthError,
            focusRequester = primaryFocusRequester,
            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(26.dp))
        )

        Spacer(modifier = Modifier.height(10.dp))

        TvBrowserGoogleSignInButton(
            onAuthSuccess = onAuthSuccess,
            onAuthError = onAuthError,
            emailHint = manualGoogleEmail.trim().takeIf { it.isNotEmpty() },
            modifier = Modifier.tvSelectionOutline(shape = RoundedCornerShape(26.dp))
        )

        Spacer(modifier = Modifier.height(8.dp))
        TextButton(
            onClick = { showManualFallback = !showManualFallback },
            modifier = Modifier
                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                .testTag("auth_manual_fallback_toggle")
        ) {
            Text(
                text = if (showManualFallback) "Hide Manual TV Sign-In Options" else "No Google Account on Box? Manual Sign-In",
                style = MaterialTheme.typography.labelMedium
            )
        }

        if (showManualFallback) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .testTag("auth_manual_fallback_panel")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (playServicesLimited) {
                            "Google Play Services is limited on this box. Enter your Google email below and select 'Sign in via TV Browser (Google)' to connect your Firebase account."
                        } else {
                            "Enter your Google email (optional) to pre-fill browser sign-in, or add a Google account in Android TV Settings."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = manualGoogleEmail,
                        onValueChange = { manualGoogleEmail = it },
                        label = { Text("Google Email (e.g. name@gmail.com)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_manual_google_email_input")
                    )
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            if (!com.example.data.remote.GoogleAuthManager.openAddGoogleAccountSettings(context)) {
                                onAuthError("Could not open Android TV Account Settings on this device.")
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .tvSelectionOutline(shape = RoundedCornerShape(24.dp))
                            .testTag("auth_add_google_account_button")
                    ) {
                        Text("Add Google Account in TV Settings")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "On Android TV / vSeeBox, use 'Sign in via TV Browser (Google)' if no Google account is signed into the box.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.OfflinePin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Encrypted Google sync across TV, tablet & phone",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        SigningDiagnosticsPanel(autoExpand = !errorMessage.isNullOrBlank())
    }
}

@Composable
@Suppress("DEPRECATION")
private fun SigningDiagnosticsPanel(autoExpand: Boolean) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val diagnostics = remember(context) { readAppSigningDiagnostics(context) }
    var expanded by remember { mutableStateOf(autoExpand) }
    var copiedLabel by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(autoExpand) {
        if (autoExpand) expanded = true
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier
                .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                .testTag("signing_diagnostics_toggle")
        ) {
            Icon(
                imageVector = Icons.Default.Key,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Signing Certificate Info (${diagnostics.buildType} APK)",
                style = MaterialTheme.typography.labelMedium
            )
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse certificate info" else "Expand certificate info",
                modifier = Modifier.size(16.dp)
            )
        }

        if (expanded) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("signing_diagnostics_card")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = if (diagnostics.buildType == "Release") {
                            "Sideloaded Release APK: add these SHA-1 & SHA-256 fingerprints in Firebase Console → Project Settings → Android app (${diagnostics.packageName}), then retry sign-in."
                        } else {
                            "Verify these fingerprints are registered in Firebase Console for ${diagnostics.packageName}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    if (diagnostics.firebaseProjectId.isNotBlank()) {
                        Text(
                            text = "Firebase Project: ${diagnostics.firebaseProjectId}",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.SansSerif,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Package: ${diagnostics.packageName}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.SansSerif,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "SHA-1: ${diagnostics.sha1 ?: "Unavailable"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.SansSerif,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "SHA-256: ${diagnostics.sha256 ?: "Unavailable"}",
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.SansSerif,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!diagnostics.sha1.isNullOrBlank() || !diagnostics.sha256.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!diagnostics.sha1.isNullOrBlank()) {
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(diagnostics.sha1))
                                        copiedLabel = "SHA-1 copied"
                                    },
                                    modifier = Modifier
                                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                        .testTag("copy_sha1_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy SHA-1",
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy SHA-1", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (!diagnostics.sha256.isNullOrBlank()) {
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(diagnostics.sha256))
                                        copiedLabel = "SHA-256 copied"
                                    },
                                    modifier = Modifier
                                        .tvSelectionOutline(shape = RoundedCornerShape(20.dp))
                                        .testTag("copy_sha256_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCopy,
                                        contentDescription = "Copy SHA-256",
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Copy SHA-256", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                        if (copiedLabel != null) {
                            Text(
                                text = copiedLabel!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureBullet(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
