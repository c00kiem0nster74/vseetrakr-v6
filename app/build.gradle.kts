import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.time.LocalDate
import java.time.format.DateTimeFormatter

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.vseetrakr.kxmpzq"
    minSdk = 24
    targetSdk = 36

    // Versioning policy:
    // - Before 2027-01-01: 07.2600.## (bridge builds following 06.2612.44)
    // - From 2027-01-01 onward: 07.YYMM.## (monthly sequence resets on YYMM change)
    // CI passes -PversionCode and -PversionName; local fallback stays >= 70000 so in-place upgrades succeed.
    val today = LocalDate.now()
    val cutoff2027 = LocalDate.of(2027, 1, 1)
    val versionPeriod = if (today.isBefore(cutoff2027)) {
      "2600"
    } else {
      today.format(DateTimeFormatter.ofPattern("yyMM"))
    }

    val ghRunNumber = providers.gradleProperty("versionCode").orNull?.toIntOrNull()
    val ghVersionName = providers.gradleProperty("versionName").orNull?.takeIf { it.isNotBlank() }
    versionCode = ghRunNumber ?: 70000
    versionName = ghVersionName ?: "07.${versionPeriod}.00"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Configuration-cache-safe secret injection (AGP 9.1.1 compatible).
    // Uses Gradle Providers so any change to .env, env vars, or Gradle properties during
    // AI Studio APK export automatically invalidates the configuration cache and embeds
    // the real keys into BuildConfig.
    fun parseDotEnv(content: String?): Map<String, String> {
      if (content.isNullOrBlank()) return emptyMap()
      val out = linkedMapOf<String, String>()
      content.lineSequence().forEach { rawLine ->
        val trimmed = rawLine.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
        val cleaned = if (trimmed.startsWith("export ")) trimmed.removePrefix("export ").trim() else trimmed
        val eqIdx = cleaned.indexOf('=')
        if (eqIdx <= 0) return@forEach
        val k = cleaned.substring(0, eqIdx).trim()
        var v = cleaned.substring(eqIdx + 1).trim()
        if ((v.startsWith("\"") && v.endsWith("\"") && v.length >= 2) ||
          (v.startsWith("'") && v.endsWith("'") && v.length >= 2)
        ) {
          v = v.substring(1, v.length - 1)
        }
        out[k] = v
      }
      return out
    }

    val rootEnv = parseDotEnv(providers.fileContents(rootProject.layout.projectDirectory.file(".env")).asText.orNull)
    val appEnv = parseDotEnv(providers.fileContents(layout.projectDirectory.file(".env")).asText.orNull)
    val exampleEnv = parseDotEnv(providers.fileContents(rootProject.layout.projectDirectory.file(".env.example")).asText.orNull)

    fun stripQuotes(value: String?): String {
      var v = value?.trim().orEmpty()
      if ((v.startsWith("\"") && v.endsWith("\"") && v.length >= 2) ||
        (v.startsWith("'") && v.endsWith("'") && v.length >= 2)
      ) {
        v = v.substring(1, v.length - 1).trim()
      }
      return v
    }

    fun isUsableSecret(value: String?): Boolean {
      val v = stripQuotes(value)
      return v.isNotEmpty() && !v.startsWith("MY_") && !v.startsWith("YOUR_")
    }

    fun resolveSecret(key: String): String {
      val candidates = listOf(
        rootEnv[key],
        appEnv[key],
        providers.environmentVariable(key).orNull,
        providers.gradleProperty(key).orNull,
        exampleEnv[key]
      ).map { stripQuotes(it) }
      return candidates.firstOrNull { isUsableSecret(it) }
        ?: candidates.firstOrNull { it.isNotEmpty() }
        ?: ""
    }

    fun escapeJavaString(value: String): String =
      value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "").replace("\r", "")

    listOf(
      "TMDB_API_KEY",
      "TRAKT_CLIENT_ID",
      "TRAKT_CLIENT_SECRET",
      "OMDB_API_KEY",
      "GOOGLE_TV_OAUTH_CLIENT_ID",
      "GOOGLE_TV_OAUTH_CLIENT_SECRET"
    ).forEach { key ->
      val resolved = escapeJavaString(resolveSecret(key))
      buildConfigField("String", key, "\"$resolved\"")
    }
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/vseetrakr.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Preserve AI Studio's debugConfig when debug.keystore is present; fall back to Android's
      // built-in debug keystore for local Android Studio / CLI builds where debug.keystore is gitignored.
      signingConfig = if (file("${rootDir}/debug.keystore").exists()) {
        signingConfigs.getByName("debugConfig")
      } else {
        signingConfigs.getByName("debug")
      }
    }
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  packaging {
    jniLibs {
      excludes += "**/desktop.ini"
      excludes += "**/Thumbs.db"
    }
    resources {
      excludes += "**/desktop.ini"
      excludes += "**/Thumbs.db"
    }
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  testOptions { unitTests { isIncludeAndroidResources = true } }

  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
  // Managed by the configuration-cache-safe providers block in defaultConfig above so empty
  // values in .env never trigger secrets-gradle-plugin's unquoted `= ;` BuildConfig bug.
  ignoreList.add("TMDB_API_KEY")
  ignoreList.add("TRAKT_CLIENT_ID")
  ignoreList.add("TRAKT_CLIENT_SECRET")
  ignoreList.add("OMDB_API_KEY")
  ignoreList.add("GOOGLE_TV_OAUTH_CLIENT_ID")
  ignoreList.add("GOOGLE_TV_OAUTH_CLIENT_SECRET")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  implementation(libs.zxing.core)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}