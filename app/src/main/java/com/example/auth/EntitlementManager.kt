package com.example.auth

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.Keep
import com.example.BuildConfig
import com.example.VSeeTrakrApp
import com.example.data.local.UserPreferencesDataStore
import com.example.data.repository.FirestoreSyncRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Remote global app configuration stored in Firestore at `app_config/global` and cached locally
 * in [UserPreferencesDataStore]. Defaults are non-blocking and keep all features unlocked.
 */
@Keep
data class GlobalAppConfig(
    val inviteOnly: Boolean = false,
    val minVersionCode: Int = 1,
    val bannerMessage: String? = null,
    val enforceTiers: Boolean = false
)

/**
 * Pure, deterministic entitlement evaluator.
 *
 * Zero paywalls are enforced today: whenever `enforceTiers == false` OR `tier` is in
 * `("founder", "pro", "vip")`, every app capability unlocks automatically.
 */
object EntitlementEvaluator {
    const val DEFAULT_TIER = "founder"
    const val DEFAULT_STATUS = "active"
    val UNLOCKED_TIERS: Set<String> = setOf("founder", "pro", "vip")
    private val BLOCKED_STATUSES: Set<String> = setOf("suspended", "revoked", "banned")

    fun areAllFeaturesUnlocked(
        tier: String = DEFAULT_TIER,
        status: String = DEFAULT_STATUS,
        enforceTiers: Boolean = false
    ): Boolean {
        if (!enforceTiers) return true
        val normalizedStatus = status.trim().lowercase(Locale.US)
        if (normalizedStatus in BLOCKED_STATUSES) return false
        return tier.trim().lowercase(Locale.US) in UNLOCKED_TIERS
    }

    fun isFeatureUnlocked(
        featureKey: String,
        tier: String = DEFAULT_TIER,
        status: String = DEFAULT_STATUS,
        betaAccess: Boolean = true,
        enforceTiers: Boolean = false
    ): Boolean {
        if (!enforceTiers) return true
        if (areAllFeaturesUnlocked(tier = tier, status = status, enforceTiers = enforceTiers)) return true
        return betaAccess && featureKey.trim().lowercase(Locale.US).startsWith("beta_")
    }
}

/**
 * Reactive snapshot of the signed-in user's silent entitlement state and cached global config.
 */
@Keep
data class UserEntitlements(
    val uid: String? = null,
    val email: String = "",
    val tier: String = EntitlementEvaluator.DEFAULT_TIER,
    val status: String = EntitlementEvaluator.DEFAULT_STATUS,
    val betaAccess: Boolean = true,
    val globalConfig: GlobalAppConfig = GlobalAppConfig(),
    val isSynced: Boolean = false
) {
    val inviteOnly: Boolean get() = globalConfig.inviteOnly
    val minVersionCode: Int get() = globalConfig.minVersionCode
    val bannerMessage: String? get() = globalConfig.bannerMessage
    val enforceTiers: Boolean get() = globalConfig.enforceTiers

    val allFeaturesUnlocked: Boolean
        get() = EntitlementEvaluator.areAllFeaturesUnlocked(
            tier = tier,
            status = status,
            enforceTiers = globalConfig.enforceTiers
        )

    fun isFeatureUnlocked(featureKey: String): Boolean =
        EntitlementEvaluator.isFeatureUnlocked(
            featureKey = featureKey,
            tier = tier,
            status = status,
            betaAccess = betaAccess,
            enforceTiers = globalConfig.enforceTiers
        )
}

/**
 * Silent multi-user telemetry & future entitlement foundation.
 *
 * - On startup: immediately hydrates cached `app_config/global` from [UserPreferencesDataStore]
 *   with zero UI blocking and registers a silent FirebaseAuth listener.
 * - On Firebase Auth sign-in: merges `users/{uid}` telemetry (`email`, `displayName`, `createdAt`
 *   only when missing, `lastSeenAt`, `appVersion`, `deviceModel`, default `tier = "founder"`,
 *   `status = "active"`, `betaAccess = true`) and refreshes `app_config/global` in the background.
 * - Exposes [entitlements] (`StateFlow<UserEntitlements>`) with zero paywalls or UI interruptions.
 */
class EntitlementManager(
    context: Context,
    private val prefs: UserPreferencesDataStore = UserPreferencesDataStore(context.applicationContext),
    private val repoProvider: () -> FirestoreSyncRepository? = {
        runCatching { FirestoreSyncRepository(context.applicationContext) }.getOrNull()
    },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val appVersionProvider: () -> String = { BuildConfig.VERSION_NAME },
    private val deviceModelProvider: () -> String = {
        "${Build.MANUFACTURER.orEmpty()} ${Build.MODEL.orEmpty()}".trim().ifBlank { "Android TV" }
    }
) {
    private val _entitlements = MutableStateFlow(UserEntitlements())
    val entitlements: StateFlow<UserEntitlements> = _entitlements.asStateFlow()

    private val started = AtomicBoolean(false)
    private var syncJob: Job? = null
    private var authListener: FirebaseAuth.AuthStateListener? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        // 1. Load cached app_config/global immediately from DataStore
        scope.launch {
            val cachedConfig = runCatching { prefs.getGlobalAppConfig() }.getOrDefault(GlobalAppConfig())
            _entitlements.update { it.copy(globalConfig = cachedConfig) }
        }
        // 2. Attach silent FirebaseAuth listener to sync users/{uid} + app_config/global on sign-in
        runCatching {
            val auth = Firebase.auth
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                val user = firebaseAuth.currentUser
                if (user != null) {
                    syncNow(
                        emailOverride = user.email,
                        displayNameOverride = user.displayName
                    )
                } else {
                    _entitlements.update {
                        it.copy(
                            uid = null,
                            email = "",
                            tier = EntitlementEvaluator.DEFAULT_TIER,
                            status = EntitlementEvaluator.DEFAULT_STATUS,
                            betaAccess = true,
                            isSynced = false
                        )
                    }
                }
            }
            authListener = listener
            auth.addAuthStateListener(listener)
        }.onFailure { err ->
            Log.d(TAG, "FirebaseAuth listener unavailable during startup: ${err.message}")
        }
    }

    /**
     * Triggers a silent background refresh if a Firebase user is currently signed in.
     * Safe to invoke repeatedly from Activity startup without blocking UI.
     */
    fun refreshSilently(): Job? {
        start()
        val currentUser = runCatching { Firebase.auth.currentUser }.getOrNull() ?: return null
        return syncNow(
            emailOverride = currentUser.email,
            displayNameOverride = currentUser.displayName
        )
    }

    /**
     * Performs a silent background merge of `users/{uid}` and fetch/cache of `app_config/global`.
     */
    fun syncNow(
        emailOverride: String? = null,
        displayNameOverride: String? = null
    ): Job {
        syncJob?.cancel()
        val job = scope.launch {
            val repo = repoProvider() ?: return@launch
            val firebaseUser = runCatching { Firebase.auth.currentUser }.getOrNull()
            val uid = firebaseUser?.uid
            val email = emailOverride?.trim().takeIf { !it.isNullOrBlank() }
                ?: firebaseUser?.email?.trim().orEmpty()
            val displayName = displayNameOverride?.trim()?.takeIf { it.isNotBlank() }
                ?: firebaseUser?.displayName?.trim()?.takeIf { it.isNotBlank() }
                ?: "vSeeBox Viewer"

            if (!uid.isNullOrBlank()) {
                val telemetryResult = runCatching {
                    repo.syncSignedInUserTelemetry(
                        email = email,
                        displayName = displayName,
                        appVersion = appVersionProvider(),
                        deviceModel = deviceModelProvider()
                    )
                }.getOrNull()
                val syncedAccount = telemetryResult?.getOrNull()
                _entitlements.update { current ->
                    current.copy(
                        uid = uid,
                        email = syncedAccount?.email?.ifBlank { email } ?: email,
                        tier = syncedAccount?.tier?.ifBlank { EntitlementEvaluator.DEFAULT_TIER }
                            ?: EntitlementEvaluator.DEFAULT_TIER,
                        status = syncedAccount?.status?.ifBlank { EntitlementEvaluator.DEFAULT_STATUS }
                            ?: EntitlementEvaluator.DEFAULT_STATUS,
                        betaAccess = syncedAccount?.betaAccess ?: true,
                        isSynced = telemetryResult?.isSuccess == true
                    )
                }

                // Fetch and cache global remote config silently
                val configResult = runCatching { repo.fetchGlobalAppConfig() }.getOrNull()
                val remoteConfig = configResult?.getOrNull()
                if (remoteConfig != null) {
                    runCatching { prefs.saveGlobalAppConfig(remoteConfig) }
                    _entitlements.update { it.copy(globalConfig = remoteConfig) }
                }
            }
        }
        syncJob = job
        return job
    }

    /**
     * Applies a remote/cached [GlobalAppConfig] into memory and persists it to DataStore.
     */
    suspend fun applyGlobalAppConfig(config: GlobalAppConfig) {
        prefs.saveGlobalAppConfig(config)
        _entitlements.update { it.copy(globalConfig = config) }
    }

    /**
     * Updates in-memory entitlement state directly (useful for testing and reactive snapshots).
     */
    internal fun updateEntitlementsForTesting(transform: (UserEntitlements) -> UserEntitlements) {
        _entitlements.update(transform)
    }

    companion object {
        private const val TAG = "EntitlementManager"

        @Volatile
        private var fallbackInstance: EntitlementManager? = null

        fun from(context: Context): EntitlementManager {
            val appCtx = context.applicationContext
            if (appCtx is VSeeTrakrApp) {
                return appCtx.entitlementManager
            }
            return fallbackInstance ?: synchronized(this) {
                fallbackInstance ?: EntitlementManager(appCtx).also { fallbackInstance = it }
            }
        }
    }
}
