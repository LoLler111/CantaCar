import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// Chiave di firma vera: fuori dal repo, in ~/cantacar-keys/keystore.properties (oppure nel file
// indicato dalla variabile d'ambiente CANTACAR_SIGNING) con storeFile, storePassword, keyAlias e
// keyPassword; storeFile può essere relativo alla cartella del file. Senza, la release viene
// firmata con la chiave di debug (solo per provarla in locale, mai da distribuire).
val signingFile: File = providers.environmentVariable("CANTACAR_SIGNING").orNull?.let(::File)
    ?: File(System.getProperty("user.home"), "cantacar-keys/keystore.properties")
val signing: Properties? = signingFile.takeIf { it.isFile }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

android {
    namespace = "dev.cantacar"
    compileSdk = 37

    defaultConfig {
        // Definitivo (confermato dall'utente): dopo la pubblicazione non si può più cambiare.
        applicationId = "io.github.loller111.cantacar"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"
        // Il lettore del libretto è codice nativo: solo i processori dei telefoni, così l'APK resta piccolo.
        // Per provare una release sull'emulatore: -Pabi=x86_64 (mai da distribuire).
        ndk.abiFilters += providers.gradleProperty("abi").orNull?.split(",") ?: listOf("arm64-v8a", "armeabi-v7a")
    }

    signingConfigs {
        if (signing != null) {
            create("release") {
                fun value(name: String) = signing.getProperty(name)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: throw GradleException("Manca \"$name\" in $signingFile")
                storeFile = signingFile.parentFile.resolve(value("storeFile"))
                storePassword = value("storePassword")
                keyAlias = value("keyAlias")
                keyPassword = value("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Per l'emulatore di Android Studio.
            ndk.abiFilters += "x86_64"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.findByName("release")
                ?: signingConfigs.getByName("debug").also {
                    logger.warn("CantaCar: chiave di firma non trovata ($signingFile), release firmata con la chiave di debug")
                }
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

    androidResources {
        // Solo la lingua dell'interfaccia: elimina le traduzioni delle librerie.
        localeFilters += listOf("it")
    }

    testOptions {
        // Nei test JVM android.util.Log non fa niente invece di lanciare un'eccezione.
        unitTests.isReturnDefaultValues = true
    }

    // Niente blocco dipendenze cifrato di Google nell'APK.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    packaging {
        // Librerie native compresse: l'APK si scarica da GitHub così com'è, e pesa la metà.
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += listOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/*.kotlin_module",
                "/kotlin/**",
                "/kotlin-tooling-metadata.json",
                "/DebugProbesKt.bin",
            )
        }
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.compose)
    implementation(libs.tesseract)

    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}
