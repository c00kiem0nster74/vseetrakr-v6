package com.example

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.hasTestTag
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.GoogleSignInResult
import com.example.ember.EmberFilters
import com.example.ember.EmberUiState
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSharedTopBar
import com.example.ui.theme.VSeeTrakrTheme
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.ExperimentalTestApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalComposeUiApi::class, ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class Pass1CleanupSearchFocusAndSingleSignInRobolectricTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `Search bar OK enters edit mode and Back or IME Search returns focus to search bar without jumping to Shows toggle`() {
        var query by mutableStateOf("")
        var submitted by mutableStateOf("")

        composeRule.setContent {
            VSeeTrakrTheme {
                val inputModeManager = LocalInputModeManager.current
                LaunchedEffect(Unit) {
                    inputModeManager.requestInputMode(InputMode.Keyboard)
                }
                Column(modifier = Modifier.fillMaxSize()) {
                    EmberSharedTopBar(
                        selectedMediaType = "show",
                        onSelectMediaType = {},
                        filters = EmberFilters(),
                        onOpenTraktFilters = {},
                        isInlineAdvancedFiltersExpanded = false,
                        onToggleInlineAdvancedFilters = {},
                        onToggleSort = {},
                        onClearSort = {},
                        searchQuery = query,
                        onSearchQueryChange = { query = it },
                        onVoiceMessage = {},
                        onSubmitSearch = { submitted = it },
                        searchPlaceholder = "Search",
                        searchVoicePrompt = "Say a title",
                        onClearSearchWhenEmpty = {},
                        onRefresh = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()

        // 1. Focus search bar (idle state) -> press OK/Enter -> enters editing mode
        composeRule.onNodeWithTag("ember_search_input").requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input")
            .assertIsFocused()
            .assert(!hasSetTextAction())

        composeRule.onNodeWithTag("ember_search_input").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input")
            .assert(hasSetTextAction())
            .assertIsFocused()

        // 2. Type query + submit IME Search -> exits editing and returns focus to search bar (NOT Shows pill!)
        composeRule.onNodeWithTag("ember_search_input").performTextInput("andor")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").performImeAction()
        composeRule.waitForIdle()

        assertEquals("andor", submitted)
        composeRule.onNodeWithTag("ember_search_input")
            .assert(!hasSetTextAction())
            .assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()

        // 3. Re-enter editing via OK and press Back -> focus returns to search bar (NOT Shows pill!)
        composeRule.onNodeWithTag("ember_search_input").performKeyInput {
            pressKey(Key.DirectionCenter)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ember_search_input").assert(hasSetTextAction())

        composeRule.onNodeWithTag("ember_search_input").performKeyInput {
            pressKey(Key.Back)
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("ember_search_input")
            .assert(!hasSetTextAction())
            .assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()

        // 4. D-pad Left from idle search bar moves predictably to neighboring Sort button
        composeRule.onNodeWithTag("ember_search_input").performKeyInput {
            pressKey(Key.DirectionLeft)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("home_sort_picker_button").assertIsFocused()
        composeRule.onNodeWithTag("filter_pill_shows").assertIsNotFocused()
    }

    @Test
    fun `Voice mic button invokes launchWithFallback and surfaces clear unavailable feedback when no recognizer exists`() {
        var lastVoiceMessage by mutableStateOf("")

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSharedTopBar(
                    selectedMediaType = "show",
                    onSelectMediaType = {},
                    filters = EmberFilters(),
                    onOpenTraktFilters = {},
                    isInlineAdvancedFiltersExpanded = false,
                    onToggleInlineAdvancedFilters = {},
                    onToggleSort = {},
                    onClearSort = {},
                    searchQuery = "",
                    onSearchQueryChange = {},
                    onVoiceMessage = { lastVoiceMessage = it },
                    searchPlaceholder = "Search",
                    searchVoicePrompt = "Say a title",
                    onClearSearchWhenEmpty = {},
                    onRefresh = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Under Robolectric no speech recognizer activity is registered -> launchWithFallback returns false
        composeRule.onNodeWithTag("ember_voice_search_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals("Voice search is not available on this device.", lastVoiceMessage)
    }

    @Test
    fun `Settings removes duplicate Google Sign-In from Account Sessions and routes to single Modules and Sync Google entry point`() {
        var googleSignInClicks = 0

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSettingsScreen(
                    state = EmberUiState(),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {},
                    onSignInGoogle = { googleSignInClicks++ }
                )
            }
        }
        composeRule.waitForIdle()

        // Navigate into Account & Profiles -> scroll to Account Sessions
        composeRule.onNodeWithTag("settings_cat_account_profiles").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_subpage_account_profiles")
            .performScrollToNode(hasTestTag("settings_account_sessions_card"))
        composeRule.waitForIdle()

        // Duplicate Google Sign-In / Sign-Out buttons MUST NOT exist in Account Sessions
        composeRule.onNodeWithTag("settings_account_google_signin").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_account_google_signout").assertDoesNotExist()

        // Clicking the Account Sessions link opens Modules & Sync -> Google / Cloud Sync (the ONE sign-in surface)
        composeRule.onNodeWithTag("settings_account_open_google_sync")
            .assertIsDisplayed()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("settings_account_sync_panel_google").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_google_signin_button")
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, googleSignInClicks)
    }

    @Test
    fun `GoogleAuthManager always attempts GetSignInWithGoogleOption first and only falls back on explicit unsupported or missing credential exceptions`() = runBlocking {
        val activity = composeRule.activity
        var attemptedGetSignInOption = false

        // 1. NoCredentialException -> falls back to alternative/QR auth AFTER attempting GetSignInWithGoogleOption
        val noCredManager = GoogleAuthManager(
            auth = null,
            tvClientIdProvider = { "" },
            webClientIdProvider = { "test-web-client-id.apps.googleusercontent.com" },
            credentialFetcher = { _, req ->
                attemptedGetSignInOption = req.credentialOptions.any { it is GetSignInWithGoogleOption }
                throw NoCredentialException("No saved credentials")
            }
        )
        val noCredResult = noCredManager.signInWithCredentialManager(activity)
        assertTrue(attemptedGetSignInOption)
        assertTrue(noCredResult is GoogleSignInResult.FallbackToAlternativeAuth)

        // 2. GetCredentialUnsupportedException -> falls back
        val unsupportedManager = GoogleAuthManager(
            auth = null,
            tvClientIdProvider = { "" },
            webClientIdProvider = { "test-web-client-id.apps.googleusercontent.com" },
            credentialFetcher = { _, _ -> throw GetCredentialUnsupportedException("Unsupported") }
        )
        assertTrue(unsupportedManager.signInWithCredentialManager(activity) is GoogleSignInResult.FallbackToAlternativeAuth)

        // 3. GetCredentialProviderConfigurationException -> falls back
        val providerMissingManager = GoogleAuthManager(
            auth = null,
            tvClientIdProvider = { "" },
            webClientIdProvider = { "test-web-client-id.apps.googleusercontent.com" },
            credentialFetcher = { _, _ -> throw GetCredentialProviderConfigurationException("Provider missing") }
        )
        assertTrue(providerMissingManager.signInWithCredentialManager(activity) is GoogleSignInResult.FallbackToAlternativeAuth)

        // 4. Generic GetCredentialUnknownException -> returns Error instead of auto-hijacking to QR/browser fallback
        val transientErrorManager = GoogleAuthManager(
            auth = null,
            tvClientIdProvider = { "" },
            webClientIdProvider = { "test-web-client-id.apps.googleusercontent.com" },
            credentialFetcher = { _, _ -> throw GetCredentialUnknownException("Transient network error") }
        )
        val transientResult = transientErrorManager.signInWithCredentialManager(activity)
        assertTrue(transientResult is GoogleSignInResult.Error)
    }
}
