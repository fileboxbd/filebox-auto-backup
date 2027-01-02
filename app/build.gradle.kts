import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Secrets come from local.properties (on a PC) or environment variables
// (GitHub Secrets). They are never written in the code.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(name: String): String? =
    System.getenv(name)?.takeIf { it.isNotBlank() } ?: localProps.getProperty(name)?.takeIf { it.isNotBlank() }

val keystoreFile = secret("FILEBOX_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }

android {
    namespace = "shop.fileboxbd.autobackup"
    compileSdk = 36

    defaultConfig {
        applicationId = "shop.fileboxbd.backup"
        minSdk = 26
        targetSdk = 36
        versionCode = 20
        versionName = "2.0.0"
        buildConfigField("int", "TG_API_ID", secret("TG_API_ID") ?: "0")
        buildConfigField("String", "LICENSE_URL", "\"" + (secret("LICENSE_URL") ?: "") + "\"")
        // Only read by debug builds: a stand-in for Telegram that keeps files on the phone, for automatic tests.
        buildConfigField("boolean", "FAKE_TELEGRAM", if (project.hasProperty("fakeTelegram")) "true" else "false")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "TG_API_HASH", "\"" + (secret("TG_API_HASH") ?: "") + "\"")
    }

    signingConfigs {
        if (keystoreFile != null) {
            create("release") {
                storeFile = keystoreFile
                storePassword = secret("FILEBOX_KEYSTORE_PASSWORD")
                keyAlias = secret("FILEBOX_KEY_ALIAS")
                keyPassword = secret("FILEBOX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a keystore the release APK stays unsigned; it is signed afterwards.
            signingConfig = if (keystoreFile != null) signingConfigs.getByName("release") else null
        }
    }

    splits {
        abi {
            // An AAB does its own split per phone, so the bundle build turns this off (-PnoSplits).
            isEnable = !project.hasProperty("noSplits")
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // TDLib, built by scripts/build-tdlib.sh (Java interface + libtdjni.so).
    sourceSets {
        getByName("main") {
            java.srcDir("tdlib-prebuilt/java")
            jniLibs.srcDir("tdlib-prebuilt/jniLibs")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false // keeps .so files uncompressed and 16 KB aligned
            // TDLib is built for ARM only. Other libraries' x86 files would make an x86 device start without it.
            excludes += setOf("lib/x86/**", "lib/x86_64/**", "**/x86/*.so", "**/x86_64/*.so")
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.annotation)
    implementation(libs.zxing.core)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.fragment)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.junit)
    testImplementation(libs.json)
    androidTestImplementation(libs.test.runner)
    androidTestImplementation(libs.test.ext)
    androidTestImplementation(libs.test.uiautomator)
}
