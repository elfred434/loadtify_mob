import java.io.File
import java.security.SecureRandom
import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

// Sensitive / deployment-specific identifiers come strictly from GitHub Actions Secrets (`env:`)
val resolvedAppId = providers.gradleProperty("appId")
    .orElse(providers.environmentVariable("LOADTIFY_APP_ID"))
    .map { it.trim() }
    .orElse("")
    .get()
    .ifBlank { "com.loadtify.local" }

val resolvedGithubRepo = providers.gradleProperty("githubRepo")
    .orElse(providers.environmentVariable("LOADTIFY_GITHUB_REPO"))
    .map { it.trim() }
    .orElse("")
    .get()

val rawGeniusSecretToken = (
    System.getenv("LOADTIFY_GENIUS_ACCESS_TOKEN")?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv("GENIUS_ACCESS_TOKEN")?.trim().orEmpty()
)

val geniusTokenMaskKeyBytes: ByteArray? = if (rawGeniusSecretToken.isNotEmpty()) {
    val size = rawGeniusSecretToken.toByteArray(Charsets.UTF_8).size
    ByteArray(size).also { SecureRandom().nextBytes(it) }
} else {
    null
}

val maskedGeniusTokenB64: String = if (geniusTokenMaskKeyBytes != null) {
    val plainBytes = rawGeniusSecretToken.toByteArray(Charsets.UTF_8)
    val xored = ByteArray(plainBytes.size) { i ->
        (plainBytes[i].toInt() xor geniusTokenMaskKeyBytes[i].toInt()).toByte()
    }
    Base64.getEncoder().encodeToString(xored)
} else {
    ""
}

val geniusMaskKeyB64: String = if (geniusTokenMaskKeyBytes != null) {
    Base64.getEncoder().encodeToString(geniusTokenMaskKeyBytes)
} else {
    ""
}

val resolvedVersionCode = providers.gradleProperty("versionCode")
    .map { it.toIntOrNull() ?: 10000 }
    .orElse(10000)
    .get()

val resolvedVersionName = providers.gradleProperty("versionName")
    .orElse("1.0.0")
    .get()

val keystorePath = System.getenv("LOADTIFY_KEYSTORE_PATH")
val keystoreFile = keystorePath?.takeIf { it.isNotBlank() }?.let { File(it) }
val hasReleaseKeystore = keystoreFile != null && keystoreFile.exists()

android {
    namespace = "com.elfred434.loadtify"
    compileSdk = 35

    defaultConfig {
        applicationId = resolvedAppId
        minSdk = 26
        targetSdk = 35
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        buildConfigField("String", "GITHUB_REPO", "\"$resolvedGithubRepo\"")
        buildConfigField("String", "GENIUS_TOKEN_MASKED", "\"$maskedGeniusTokenB64\"")
        buildConfigField("String", "GENIUS_TOKEN_KEY", "\"$geniusMaskKeyB64\"")
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = keystoreFile
                storePassword = System.getenv("LOADTIFY_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("LOADTIFY_KEY_ALIAS")
                keyPassword = System.getenv("LOADTIFY_KEY_PASSWORD")
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    splits {
        abi {
            isEnable = project.hasProperty("enableAbiSplits")
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            // Mandatory for youtubedl-android so libpython.so, libffmpeg.so & libqjs.so
            // are extracted into applicationInfo.nativeLibraryDir.
            useLegacyPackaging = true
        }
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/LICENSE",
                "META-INF/LICENSE.txt",
                "META-INF/license.txt",
                "META-INF/NOTICE",
                "META-INF/NOTICE.txt",
                "META-INF/notice.txt",
                "META-INF/*.kotlin_module"
            )
        }
    }
}

// Prevent any transitive Kotlin stdlib or AndroidX duplicate-class package conflicts
configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:${libs.versions.kotlin.get()}")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:${libs.versions.kotlin.get()}")
    }
    exclude(group = "org.jetbrains", module = "annotations-java5")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.common)

    implementation(libs.coil.compose)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)

    implementation(libs.youtubedl.library)
    implementation(libs.youtubedl.ffmpeg)

    testImplementation(libs.junit)
}
