import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.ktlint)
}

android {
    namespace = "no.highres.audiobook"
    compileSdk = 36

    defaultConfig {
        applicationId = "no.highres.audiobook"
        minSdk = 29
        targetSdk = 36
        // CI sets these on pushes to main and experimental, so every build there is a newer version.
        val ciVersion = System.getenv("APP_VERSION_CODE")?.toIntOrNull()
        versionCode = ciVersion ?: 1
        versionName = "0.1.${ciVersion ?: 0}"
        // Empty means this build never updates itself (local and pull request builds).
        buildConfigField("String", "UPDATE_CHANNEL", "\"${System.getenv("APP_UPDATE_CHANNEL").orEmpty()}\"")
        buildConfigField("String", "UPDATE_REPO", "\"highresno/audiobook-app\"")
    }

    // The release key is what Google Cloud knows the app by (SHA-1 in the Android OAuth client).
    // CI writes it from GitHub secrets; without them, builds fall back to the per-machine debug key.
    val keystore = System.getenv("SIGNING_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (keystore != null) {
            create("release") {
                storeFile = keystore
                storePassword = System.getenv("SIGNING_PASSWORD")?.trim()
                keyAlias = "audiobook"
                keyPassword = System.getenv("SIGNING_PASSWORD")?.trim()
            }
        }
    }

    buildTypes {
        val signing = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        debug {
            signingConfig = signing
            // Builds CI publishes to the phone are not debuggable: they run faster, and nothing on a cable can
            // read the app's private data. Local builds stay debuggable.
            isDebuggable = System.getenv("APP_VERSION_CODE") == null
        }
        release {
            // Shrunk with R8 only in CI's release check for now (R8_CHECK), which proves the keep rules before a
            // shrunk build is ever shipped. Releases to the phone still come from the debug build type.
            val r8 = System.getenv("R8_CHECK") == "true"
            isMinifyEnabled = r8
            isShrinkResources = r8
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signing
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        // Robolectric runs Room for real in MigrationTest.
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        // "A newer version is available" for every library: upgrades are a deliberate step of their own (they can
        // change behaviour and need testing on the phone), not a code problem. The app ships as an APK, never as a
        // Play bundle, so bundle language splits don't apply. The rest of lint's warnings stay on and are listed in CI.
        disable +=
            setOf(
                "GradleDependency",
                "NewerVersionAvailable",
                "AndroidGradlePluginVersion",
                "AppBundleLocaleChanges"
            )
        warningsAsErrors = false
        abortOnError = true
        textReport = true
        textOutput = file("build/reports/lint-results-debug.txt")
    }
}

tasks.withType<Test>().configureEach {
    // A hanging test stops here, and on CI the log then ends with its name.
    timeout.set(Duration.ofMinutes(10))
    if (System.getenv("CI") != null) testLogging { events("started", "failed") }
}

kotlin {
    jvmToolchain(17)
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.service)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.extractor)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    implementation(libs.datastore.preferences)
    implementation(libs.androidx.exifinterface)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.guava)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.play.services.auth)
    implementation(libs.androidx.work.runtime)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.media3.test.utils)
    testImplementation(libs.media3.test.utils.robolectric)
}

ktlint {
    version.set("1.8.0")
    android.set(true)
}
