import java.net.URI

plugins {
  alias(libs.plugins.android.application)
  id("com.google.gms.google-services")
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.firebase.crashlytics)
}

// Read public app configuration from local.properties at build time.
fun readLocalProp(key: String, default: String): String {
    val f = rootProject.file("local.properties")
    if (!f.exists()) return default
    return f.readLines()
        .map { it.trim() }
        .firstOrNull { it.startsWith("$key=") && !it.startsWith("#") }
        ?.substringAfter("=")
        ?.trim()
        ?.ifBlank { default }
        ?: default
}

// Production is unsigned unless explicitly requested. Never fall back to a debug key.
val signProduction = providers.gradleProperty("signProduction").orNull == "true"
val localLlama = providers.gradleProperty("llamaSource").orNull ?: readLocalProp("LLAMA_CPP_SOURCE_DIR", "")
val publicSite = readLocalProp("PUBLIC_SITE_URL", "").trimEnd('/')
val productionGateway = "https://nano-money.yasinhacker135.workers.dev/"

fun checkedHttps(value: String): String {
    val uri = URI(value)
    require(uri.scheme == "https" && !uri.host.isNullOrBlank() &&
        uri.userInfo == null && uri.query == null && uri.fragment == null &&
        uri.port == -1 && uri.normalize() == uri && uri.host !in setOf("localhost", "example.com") &&
        !uri.host.endsWith(".example.com")) { "Konfigurasi URL HTTPS tidak valid." }
    return value
}
fun pageUrl(key: String, slug: String): String =
    if (publicSite.isNotEmpty()) "$publicSite/$slug/" else readLocalProp(key, "")
val privacyPage = pageUrl("PRIVACY_POLICY_URL", "privasi").ifBlank { "https://catbit.yasin-anr.my.id/privasi/" }
val deletionPage = pageUrl("ACCOUNT_DELETION_URL", "hapus-akun").ifBlank { "https://catbit.yasin-anr.my.id/hapus-akun/" }

if (signProduction) {
    require(readLocalProp("PUBLIC_PAGES_VERIFIED", "false") == "true") { "Verifikasi halaman publik sebelum signing." }
    require(checkedHttps(privacyPage) != checkedHttps(deletionPage)) { "URL privasi dan hapus akun harus berbeda." }
    require(listOf("KEYSTORE_PATH", "STORE_PASSWORD", "KEY_PASSWORD", "KEY_ALIAS")
        .all { !System.getenv(it).isNullOrBlank() }) { "Konfigurasi signing eksternal belum lengkap." }
    val keyFile = file(System.getenv("KEYSTORE_PATH")).canonicalFile
    require(keyFile.isFile && !keyFile.toPath().startsWith(rootDir.canonicalFile.toPath()) &&
        !keyFile.name.equals("debug.keystore", true) &&
        !System.getenv("KEY_ALIAS").equals("androiddebugkey", true)) {
        "Gunakan keystore rilis di luar repositori."
    }
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }
  ndkVersion = "27.2.12479018"

  defaultConfig {
    applicationId = "com.aistudio.pencatatkeuangan.nnomny"
    minSdk = 26
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField("String", "PRIVACY_POLICY_URL", groovy.json.JsonOutput.toJson(pageUrl("PRIVACY_POLICY_URL", "privasi")))
    buildConfigField("String", "ACCOUNT_DELETION_URL", groovy.json.JsonOutput.toJson(pageUrl("ACCOUNT_DELETION_URL", "hapus-akun")))

    // Qwen3 lokal (llama.cpp) hanya arm64-v8a: semua HP Android modern 64-bit.
    // Emulator x86 tidak mendapat libnative -> engine lokal graceful-fail.
    ndk {
      abiFilters += "arm64-v8a"
    }
    externalNativeBuild {
      cmake {
        // Native selalu Release (-O3) walau APK debug; -O0 tidak layak untuk inference.
        arguments += "-DCMAKE_BUILD_TYPE=Release"
        arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
        readLocalProp("CMAKE_GIT_EXECUTABLE", "").takeIf(String::isNotEmpty)?.let {
          arguments += "-DGIT_EXECUTABLE=$it"
        }
        if (localLlama.isNotBlank()) {
          require(file("$localLlama/CMakeLists.txt").isFile) { "Periksa LLAMA_CPP_SOURCE_DIR." }
          arguments += "-DFETCHCONTENT_SOURCE_DIR_LLAMA_CPP=${file(localLlama).invariantSeparatorsPath}"
          arguments += "-DFETCHCONTENT_FULLY_DISCONNECTED=ON"
        }
        targets += "nanomoney_llm"
      }
    }
  }

  flavorDimensions += "env"

  signingConfigs {
    if (signProduction) {
      create("productionKey") {
        storeFile = file(System.getenv("KEYSTORE_PATH"))
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS")
        keyPassword = System.getenv("KEY_PASSWORD")
      }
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
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    debug {
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }

  productFlavors {
    create("production") {
      dimension = "env"
      versionCode = 5
      buildConfigField("String", "PRIVACY_POLICY_URL", groovy.json.JsonOutput.toJson(privacyPage))
      buildConfigField("String", "ACCOUNT_DELETION_URL", groovy.json.JsonOutput.toJson(deletionPage))
      buildConfigField("String", "GEMINI_BASE_URL", groovy.json.JsonOutput.toJson(productionGateway))
      buildConfigField("String", "AI_POLICY", groovy.json.JsonOutput.toJson("prod-v3"))
      if (signProduction) signingConfig = signingConfigs.getByName("productionKey")
    }
    create("staging") {
      dimension = "env"
      // APK staging bisa berdampingan dengan Nano Money biasa di HP yang sama.
      applicationIdSuffix = ".staging"
      versionCode = 4
      versionNameSuffix = "-staging.4"
      buildConfigField("String", "AI_POLICY", groovy.json.JsonOutput.toJson("stage-v1"))
      buildConfigField(
        "String",
        "GEMINI_BASE_URL",
        groovy.json.JsonOutput.toJson("https://nano-money-deepseek-staging.yasinhacker135.workers.dev/")
      )
    }
  }

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }

  ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all { test ->
        test.forkEvery = 1L
        if (gradle.startParameter.isOffline) {
          // Robolectric resolves its SDK outside Gradle. Never fetch it in offline mode.
          val sdkDir = providers.gradleProperty("robolectricSdkDir").orNull
          if (sdkDir != null) test.systemProperty("robolectric.dependency.dir", sdkDir)
        }
        test.testLogging {
          showStandardStreams = false
        }
      }
    }
  }
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
   // Import the Firebase BoM
  // When using the BoM, don't specify versions in Firebase dependencies
  implementation(libs.firebase.analytics)
  implementation(libs.firebase.crashlytics)
  // Add the dependencies for any other desired Firebase products
  // https://firebase.google.com/docs/android/setup#available-libraries
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(libs.firebase.auth)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.config)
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
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.sqlcipher.android)
  implementation(libs.tink.android)
  implementation(libs.androidx.biometric)
  implementation(libs.androidx.security.crypto)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.play.services.auth)
  // implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  debugImplementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.androidx.compose.ui.text.google.fonts)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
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
