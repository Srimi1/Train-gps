import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Public Supabase Edge Function API & publishable anon key (never embed service_role or ADMIN_TOKEN!).
val defaultSupabaseUrl = "https://egjdhjznkvoecvqvfmef.supabase.co/functions/v1/railtrace-api"
val defaultSupabaseAnonKey = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImVnamRoanpua3ZvZWN2cXZmbWVmIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTgxOTU1MjMsImV4cCI6MjExMzc3MTUyM30.P6nPbP3Lx8nZupSpYIstMqX4WTUx_21sC4-w8SCW7WE"

val supabaseUrl: String =
    (project.findProperty("railtrace.supabaseUrl") as String?)
        ?: (project.findProperty("railtrace.backendUrl") as String?)
        ?: defaultSupabaseUrl

val supabaseAnonKey: String =
    (project.findProperty("railtrace.supabaseAnonKey") as String?)
        ?: defaultSupabaseAnonKey

// Optional release signing: drop a keystore.properties in the repo root with
// storeFile, storePassword, keyAlias, keyPassword. Without it, the personal
// release build is signed with the local debug key so it can be installed.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.railtrace.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.railtrace.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "2.1.0"
        buildConfigField("String", "DEFAULT_BACKEND_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "DEFAULT_SUPABASE_ANON_KEY", "\"$supabaseAnonKey\"")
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
            signingConfig = if (keystoreProps.isNotEmpty()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
