import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Release signing: environment variables on CI, docs/local/signing.properties (ignored by git) on a
// developer machine. With neither, assembleRelease is unsigned and says so. See docs/release.md.
val signing =
    Properties().apply {
        val f = rootProject.file("docs/local/signing.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }

fun signingValue(
    env: String,
    key: String,
): String? = System.getenv(env) ?: signing.getProperty(key)

val releaseStore =
    signingValue("FENGINE_KEYSTORE", "storeFile")?.let { path ->
        if (File(path).isAbsolute) File(path) else rootProject.file(path)
    }

// release-please rewrites this line from the release PR; versionCode follows it
// (major*10000 + minor*100 + patch), so 0.2.2 is 202 and every release is higher.
val appVersion = "0.11.0" // x-release-please-version
val appVersionCode =
    appVersion.split('.').map(String::toInt).let { (major, minor, patch) ->
        major * 10000 + minor * 100 + patch
    }

android {
    namespace = "dev.fengine.wallpaper"
    compileSdk = 37

    defaultConfig {
        applicationId = "dev.fengine.wallpaper"
        minSdk = 28
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersion
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseStore != null) {
            create("release") {
                storeFile = releaseStore
                storePassword = signingValue("FENGINE_KEYSTORE_PASSWORD", "storePassword")
                keyAlias = signingValue("FENGINE_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("FENGINE_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Opt-in: -PsideBySide installs beside the Play build (different signing key) without
            // wiping its data. Off by default: scripts/ and the device loop address
            // dev.fengine.wallpaper.
            if (providers.gradleProperty("sideBySide").isPresent) {
                applicationIdSuffix = ".debug"
                versionNameSuffix = "-debug"
            }
            // JaCoCo for the JVM suite: ./gradlew :app:createDebugUnitTestCoverageReport
            enableUnitTestCoverage = true
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseStore != null) {
                signingConfig = signingConfigs.getByName("release")
            } else if (providers.gradleProperty("ciDebugSigning").isPresent) {
                // CI's release check (scripts/release-probe.sh): the minified build, installable on
                // an emulator, signed with the debug key. Never used for a published build.
                signingConfig = signingConfigs.getByName("debug")
            } else {
                logger.warn(
                    "No release signing configured; assembleRelease will be unsigned (docs/release.md)."
                )
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Property seeds are printed on failure so a counterexample can be replayed.
    testLogging {
        events("failed")
        showStandardStreams = false
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    // Material 3 1.4+ no longer pulls the icon set in; Close is the only icon the UI uses.
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.datastore.preferences)
    // Compiles and installs app/src/main/baseline-prof.txt for faster cold start and smoother
    // Compose + live-wallpaper first frames (improves Play Android Vitals).
    implementation(libs.androidx.profileinstaller)
    // On-device only: ML Kit base image labeling (bundled model), Gemini Nano Prompt API, and
    // subject segmentation for placing the dynamic clock behind foreground subjects.
    implementation(libs.mlkit.image.labeling)
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.mlkit.subject.segmentation)
    // genai-prompt beta3/beta4 throw NoSuchMethodError when a download completes or is cancelled
    // with coroutines 1.10.x or older (developers.google.com/ml-kit/known-issues); 1.9.0 resolved
    // transitively before this pin.
    implementation(libs.kotlinx.coroutines.android)
    testImplementation(libs.junit)
    // Invariant / fuzz suite: jqwik properties on the JUnit platform; JUnit 4 tests keep running
    // via vintage.
    testImplementation(libs.jqwik)
    // Virtual time for the outside-call fuzz suite (deadlines, stalled downloads).
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    // Real org.json for JVM tests; android.jar ships stubs that throw.
    testImplementation(libs.org.json)
    // On-device tests for the two stores the JVM cannot host: SQLite and DataStore.
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
