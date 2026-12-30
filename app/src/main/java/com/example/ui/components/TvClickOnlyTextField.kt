package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.editableText
import androidx.compose.ui.semantics.insertTextAtCursor
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Android TV click-only drop-in replacement for Material 3 [OutlinedTextField].
 *
 * Non-negotiable TV keyboard contract:
 * - D-pad focus and screen/dialog entry NEVER open the soft/IME keyboard.
 * - Resting state renders a D-pad-focusable [Surface] styled like an outlined field with exact
 *   bright-green focus outline parity (`tvFocusBorderOverlay`).
 * - Only an explicit click/tap or D-pad OK/Enter activation transitions into the live
 *   [OutlinedTextField] and opens the soft keyboard.
 * - Pressing Back/Escape, submitting via IME action, or leaving focus closes the IME and
 *   returns to the resting display box cleanly.
 */
@Composable
fun TvClickOnlyOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    shape: Shape = RoundedCornerShape(10.dp),
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors()
) {
    var isEditing by remember { mutableStateOf(false) }
    var restoreRestingFocus by remember { mutableStateOf(false) }
    val restingFocusRequester = remember { FocusRequester() }
    val editFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(isEditing) {
        if (isEditing) {
            editFocusRequester.safeRequestFocusAfterFrame()
            keyboardController?.show()
        } else if (restoreRestingFocus) {
            restoreRestingFocus = false
            keyboardController?.hide()
            restingFocusRequester.safeRequestFocusAfterFrame()
        }
    }

    if (!isEditing) {
        val interaction = remember { MutableInteractionSource() }
        val focused by interaction.collectIsFocusedAsState()
        val displayAnnotated = remember(value, visualTransformation) {
            runCatching { visualTransformation.filter(AnnotatedString(value)).text }
                .getOrElse { AnnotatedString(value) }
        }
        val minHeightDp = if (minLines > 1) (24 * minLines + 24).dp else 52.dp
        val borderColor = when {
            focused -> Color.Transparent
            isError -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        }
        val restingSurface: @Composable (Modifier) -> Unit = { surfaceMod ->
            Surface(
                onClick = {
                    if (enabled && !readOnly) {
                        isEditing = true
                    }
                },
                enabled = enabled,
                interactionSource = interaction,
                shape = shape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (enabled) 0.92f else 0.55f),
                border = BorderStroke(1.dp, borderColor),
                modifier = surfaceMod
                    .defaultMinSize(minHeight = minHeightDp)
                    .focusRequester(restingFocusRequester)
                    .tvFocusBorderOverlay(focused = focused, shape = shape, focusScale = 1.0f)
                    .semantics {
                        editableText = AnnotatedString(value)
                        if (enabled && !readOnly) {
                            setText { newText ->
                                onValueChange(newText.text)
                                true
                            }
                            insertTextAtCursor { newText ->
                                onValueChange(value + newText.text)
                                true
                            }
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = if (minLines > 1) Alignment.Top else Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (leadingIcon != null) {
                        Box(contentAlignment = Alignment.Center) {
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                leadingIcon()
                            }
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (label != null) {
                            CompositionLocalProvider(
                                LocalContentColor provides if (isError) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                LocalTextStyle provides MaterialTheme.typography.labelSmall
                            ) {
                                label()
                            }
                        }
                        if (displayAnnotated.text.isNotEmpty()) {
                            Text(
                                text = displayAnnotated,
                                style = textStyle.copy(
                                    color = if (textStyle.color != Color.Unspecified) {
                                        textStyle.color
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    }
                                ),
                                maxLines = if (singleLine) 1 else maxLines.coerceAtMost(6),
                                overflow = TextOverflow.Ellipsis
                            )
                        } else if (placeholder != null) {
                            CompositionLocalProvider(
                                LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                                LocalTextStyle provides MaterialTheme.typography.bodyMedium
                            ) {
                                placeholder()
                            }
                        } else if (label == null) {
                            Text(
                                text = "Press OK to type…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (trailingIcon != null) {
                        Box(contentAlignment = Alignment.Center) {
                            trailingIcon()
                        }
                    }
                }
            }
        }
        if (supportingText == null) {
            restingSurface(modifier)
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                restingSurface(modifier)
                Box(modifier = Modifier.padding(start = 12.dp, top = 4.dp)) {
                    CompositionLocalProvider(
                        LocalContentColor provides if (isError) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        LocalTextStyle provides MaterialTheme.typography.labelSmall
                    ) {
                        supportingText()
                    }
                }
            }
        }
    } else {
        var hadEditFocus by remember { mutableStateOf(false) }
        val exitEditing: () -> Unit = {
            keyboardController?.hide()
            restoreRestingFocus = true
            isEditing = false
        }
        val wrappedKeyboardActions = remember(keyboardActions) {
            KeyboardActions(
                onDone = {
                    keyboardActions.onDone?.invoke(this)
                    exitEditing()
                },
                onGo = {
                    keyboardActions.onGo?.invoke(this)
                    exitEditing()
                },
                onNext = {
                    keyboardActions.onNext?.invoke(this)
                    exitEditing()
                },
                onPrevious = {
                    keyboardActions.onPrevious?.invoke(this)
                    exitEditing()
                },
                onSearch = {
                    keyboardActions.onSearch?.invoke(this)
                    exitEditing()
                },
                onSend = {
                    keyboardActions.onSend?.invoke(this)
                    exitEditing()
                }
            )
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier
                .focusRequester(editFocusRequester)
                .onFocusChanged { focusState ->
                    if (focusState.isFocused) {
                        hadEditFocus = true
                    } else if (hadEditFocus) {
                        keyboardController?.hide()
                        isEditing = false
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    if (keyEvent.type == KeyEventType.KeyDown &&
                        (keyEvent.key == Key.Back || keyEvent.key == Key.Escape)
                    ) {
                        exitEditing()
                        true
                    } else {
                        false
                    }
                }
                .tvSelectionOutline(shape = shape, focusScale = 1.0f),
            enabled = enabled,
            readOnly = readOnly,
            textStyle = textStyle,
            label = label,
            placeholder = placeholder,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            supportingText = supportingText,
            isError = isError,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = wrappedKeyboardActions,
            singleLine = singleLine,
            maxLines = maxLines,
            minLines = minLines,
            shape = shape,
            colors = colors
        )
    }
}
