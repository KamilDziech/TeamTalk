import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

val localProps = Properties().also { props ->
    rootProject.file("local.properties")
        .takeIf { it.exists() }
        ?.inputStream()
        ?.use { props.load(it) }
}

fun localProp(key: String, fallback: String): String =
    localProps.getProperty(key) ?: System.getenv(key) ?: fallback

/** Numer wersji wydania: `-PappVersionCode=…`, zawsze wyższy niż poprzedni. */
val releaseVersionCode: Int? = providers.gradleProperty("appVersionCode").orNull?.toInt()

android {
    namespace = "com.ekotak.teamtalk"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ekotak.teamtalk"
        minSdk = 26
        targetSdk = 34
        // Numer wydania podaje skrypt (tools\tt.ps1 release); debug zostaje przy 1.
        versionCode = releaseVersionCode ?: 1
        versionName = providers.gradleProperty("appVersionName").getOrElse("1.0.0")

        // board360 (VPS). Domyślnie środowisko testowe (dev); produkcja: https://ekotak.app
        // Nadpisz w local.properties kluczem API_BASE_URL.
        // `String.valueOf` i `parseInt` robią z pól zwykłe wartości, a nie stałe: stałe Kotlin
        // wkleja w miejsce użycia i build przyrostowy zostawia tam stary adres albo numer.
        buildConfigField("String", "API_BASE_URL", "String.valueOf(\"${localProp("API_BASE_URL", "https://dev.185.193.112.175.sslip.io")}\")")
        buildConfigField("int", "APP_VERSION_CODE", "Integer.parseInt(\"$versionCode\")")
        buildConfigField("String", "APP_VERSION_NAME", "String.valueOf(\"$versionName\")")

        // Firebase (push). Puste = aplikacja działa bez pusha.
        listOf("FIREBASE_APP_ID", "FIREBASE_API_KEY", "FIREBASE_PROJECT_ID", "FIREBASE_SENDER_ID").forEach {
            buildConfigField("String", it, "String.valueOf(\"${localProp(it, "")}\")")
        }
    }

    // Klucz firmowy leży poza repozytorium; ścieżkę i hasła podaje local.properties.
    val releaseStore = localProp("RELEASE_STORE_FILE", "")
    signingConfigs {
        if (releaseStore.isNotBlank()) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = localProp("RELEASE_STORE_PASSWORD", "")
                keyAlias = localProp("RELEASE_KEY_ALIAS", "teamtalk")
                keyPassword = localProp("RELEASE_STORE_PASSWORD", "")
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    // Core
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    // Room
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Retrofit + OkHttp
    implementation(libs.retrofit.core)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)

    // Kotlin Serialization
    implementation(libs.kotlinx.serialization.json)

    // Coroutines
    implementation(libs.kotlinx.coroutines.android)

    // Mapa (osmdroid — podkład OSM, klastrowanie i heatmapa rysowane u nas)
    implementation(libs.osmdroid.android)

    // Push
    implementation(libs.firebase.messaging)

    // DataStore
    implementation(libs.datastore.preferences)

    // WorkManager + Hilt integration
    implementation(libs.work.runtime.ktx)
    implementation(libs.hilt.work)
    ksp(libs.hilt.androidx.compiler)
}
