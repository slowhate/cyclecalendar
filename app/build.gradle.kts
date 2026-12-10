plugins {
    alias(libs.plugins.myapps.android.application)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.cyclecalendar"
    defaultConfig {
        applicationId = "com.slowhate.cyclecalendar"
    }
}

dependencies {
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(project(":core"))
    implementation(project(":sync"))
    implementation(project(":icons"))
}

