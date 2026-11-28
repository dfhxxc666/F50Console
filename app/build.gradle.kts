plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.2.20"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.20"
}

android {
    namespace = "dev.f50.console"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.f50.console"
        minSdk = 29
        targetSdk = 37
        versionCode = 17
        versionName = "1.0.2"
        manifestPlaceholders["consoleLabel"] = "F50 控制台"
    }
    flavorDimensions += "edition"
    productFlavors {
        create("stable") {
            dimension = "edition"
        }
        create("experimental") {
            dimension = "edition"
            applicationIdSuffix = ".experimental"
            versionCode = 15
            versionName = "1.0.0-experimental.3"
            manifestPlaceholders["consoleLabel"] = "F50 控制台实验版"
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".diagnostic"
            manifestPlaceholders["consoleLabel"] = "F50 控制台诊断"
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.tracing:tracing:1.2.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    constraints {
        implementation("org.jetbrains.kotlinx:kotlinx-serialization-core:1.9.0")
    }
    testImplementation("junit:junit:4.13.2")
}
