import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Public Supabase Edge Function API & publishable anon key (never embed service_role or ADMIN_TOKEN!).
val defaultSupabaseUrl = "https://egjdhjznkvoecvqvfmef.supabase.co/functions/v1/railtrace-api"
val defaultSupabaseAnonKey = ""

val supabaseUrl: String =
    (project.findProperty("railtrace.supabaseUrl") as String?)
        ?: (project.findProperty("railtrace.backendUrl") as String?)
        ?: defaultSupabaseUrl

val supabaseAnonKey: String =
    (project.findProperty("railtrace.supabaseAnonKey") as String?)
        ?: defaultSupabaseAnonKey

val communityUrl = providers.gradleProperty("railtrace.communityUrl").orElse("").get()
val communityKey = providers.gradleProperty("railtrace.communityKey").orElse("").get()
val communityPilot = providers.gradleProperty("railtrace.communityPilot").orNull == "true"
require(communityKey.all { it.isLetterOrDigit() || it in "._-" })
require(communityUrl.none { it == '"' || it == '\\' || it.isISOControl() })
require(!communityPilot || (
    communityUrl.startsWith("https://") && communityUrl.trimEnd('/').endsWith("/rest/v1/rpc") &&
        communityKey.startsWith("sb_publishable_")
)) {
    "A Community GPS pilot build requires the HTTPS /rest/v1/rpc endpoint and its publishable key."
}

// Optional release signing: drop a keystore.properties in the repo root with
// storeFile, storePassword, keyAlias, keyPassword. Without it,
// assembleRelease produces an unsigned APK. Never silently sign a release with a debug key.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.railtrace.app"
    compileSdk = 36

    defaultConfig {
        applicationId = if (communityPilot) "com.railtrace.app.pilot" else "com.railtrace.app"
        manifestPlaceholders["railtraceAppLabel"] = if (communityPilot) "RailTrace Pilot" else "@string/app_name"
        minSdk = 26
        targetSdk = 36
        versionCode = 6
        versionName = "2.4.0"
        buildConfigField("String", "DEFAULT_BACKEND_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "DEFAULT_SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
        buildConfigField("String", "COMMUNITY_URL", "\"$communityUrl\"")
        buildConfigField("String", "COMMUNITY_KEY", "\"$communityKey\"")
    }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.01.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("com.airbnb.android:lottie-compose:6.7.1")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")

    implementation("com.google.android.filament:filament-utils-android:1.74.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
