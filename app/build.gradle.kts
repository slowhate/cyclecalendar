import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// --- Автоверсия ---
val versionPropsFile = rootProject.file("version.properties")
val versionProps = Properties().apply {
    if (versionPropsFile.exists()) versionPropsFile.inputStream().use { load(it) }
}
var major = (versionProps.getProperty("major") ?: "2").toInt()
var minor = (versionProps.getProperty("minor") ?: "0").toInt()
var patch = (versionProps.getProperty("patch") ?: "0").toInt()

// Увеличиваем версию только при релизной сборке (APK или AAB)
val isReleaseBuild = gradle.startParameter.taskNames.any {
    it.contains("assembleRelease") || it.contains("bundleRelease")
}
if (isReleaseBuild) {
    patch++
    if (patch > 9) { patch = 0; minor++ }
    if (minor > 9) { minor = 0; major++ }
    versionProps.setProperty("major", major.toString())
    versionProps.setProperty("minor", minor.toString())
    versionProps.setProperty("patch", patch.toString())
    versionProps.store(versionPropsFile.outputStream(), null)
}

val appVersionName = "$major.$minor.$patch"

android {
    namespace = "com.slowhate.cyclecalendar"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.slowhate.cyclecalendar"
        minSdk = 29
        targetSdk = 37
        versionCode = major * 1_000_000 + minor * 1_000 + patch
        versionName = appVersionName
    }

    // Имя артефакта
    //noinspection WrongGradleMethod
    base {
        archivesName = "Cycle-$appVersionName"
    }

    signingConfigs {
        create("release") {
            storeFile = file("../keyApp")
            storePassword = project.findProperty("KEYSTORE_PASS") as? String
            keyAlias = project.findProperty("KEY_ALIAS") as? String
            keyPassword = project.findProperty("KEYSTORE_PASS") as? String
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
    }
    buildToolsVersion = "37.0.0"
}

dependencies {
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.work:work-runtime-ktx:2.12.0")
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.ui)
    ksp(libs.androidx.room.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
