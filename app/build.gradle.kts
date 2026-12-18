import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    kotlin("plugin.serialization")
}

// Operator values for the demo are read from local.properties, which is not checked in.
val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun localValue(name: String, default: String = ""): String =
    (localProperties.getProperty(name) ?: "").trim().ifEmpty { default }

android {
    namespace = "com.pavilionpay.vipconnect"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pavilionpay.vipconnect"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "VIP_JWT_ISSUER", "\"${localValue("vip.jwtIssuer")}\"")
        buildConfigField("String", "VIP_JWT_SECRET", "\"${localValue("vip.jwtSecret")}\"")
        // Defaults to the cert test environment, where operators test.
        buildConfigField("String", "VIP_ENVIRONMENT", "\"${localValue("vip.environment", "cert")}\"")

        // The bank-return App Link: https://<vip.bankReturnHost><vip.bankReturnPath>. Used in the VIP Connect url
        // and in the App Link intent filter in AndroidManifest.xml. See "Returning from the patron's bank app" in README.md.
        val bankReturnHost = localValue("vip.bankReturnHost", "www.example.com")
        val bankReturnPath = localValue("vip.bankReturnPath", "/vip-connect/bank-return")
        buildConfigField("String", "VIP_BANK_RETURN_HOST", "\"$bankReturnHost\"")
        buildConfigField("String", "VIP_BANK_RETURN_PATH", "\"$bankReturnPath\"")
        manifestPlaceholders["bankReturnHost"] = bankReturnHost
        manifestPlaceholders["bankReturnPath"] = bankReturnPath

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    buildTypes {
        debug {
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")
    implementation(platform("androidx.compose:compose-bom:2024.08.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.4")
    implementation("androidx.browser:browser:1.9.0")

    val ktorVersion = "2.3.6"
    implementation("io.ktor:ktor-client-core:$ktorVersion")
    implementation("io.ktor:ktor-client-cio:$ktorVersion")
    implementation("io.ktor:ktor-client-content-negotiation:$ktorVersion")
    implementation("io.ktor:ktor-serialization-kotlinx-json:$ktorVersion")
    implementation("io.ktor:ktor-client-logging:$ktorVersion")
    implementation("io.ktor:ktor-client-auth:$ktorVersion")

    implementation("com.auth0:java-jwt:3.18.2")
    implementation("ch.qos.logback:logback-classic:1.2.5")

    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}