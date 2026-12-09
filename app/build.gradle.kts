plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

import java.util.Properties

// Release signing key lives outside the repo so it is never pushed. Keep a backup of it:
// updates only install over the old app if they are signed with the same key.
val signingProps = Properties().apply {
    val f = file(System.getenv("FRENCHPREP_SIGNING") ?: "C:/Users/hp/android-build-tools/frenchprep-signing.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.frenchprep.app"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.frenchprep.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 9
        versionName = "1.8"
        buildConfigField("String", "GITHUB_REPO", "\"arpanjot24/tef-tcf-prep\"")
    }
    signingConfigs {
        create("release") {
            if (signingProps.isNotEmpty()) {
                storeFile = file(signingProps.getProperty("storeFile"))
                storePassword = signingProps.getProperty("storePassword")
                keyAlias = signingProps.getProperty("keyAlias")
                keyPassword = signingProps.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (signingProps.isNotEmpty()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time (LocalDate) needs this on Android 7.x (API 24–25)
        isCoreLibraryDesugaringEnabled = true
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// Screenshots of the screens (Robolectric + Roborazzi): ./gradlew testDebugUnitTest -Pshots --tests '*ScreenshotTest*'
tasks.withType<Test>().configureEach {
    if (project.hasProperty("shots")) {
        systemProperty("shots", "1")
        systemProperty("roborazzi.test.record", "true")
    }
    maxHeapSize = "2g"
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.13.1")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.3")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.32.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.32.2")
    testImplementation(platform("androidx.compose:compose-bom:2024.10.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
