plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "fr.carreras.tempusfugit"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.carreras.tempusfugit"
        minSdk = 26
        targetSdk = 35
        // À augmenter à chaque version publiée, puis créer le tag git vX.Y.Z correspondant.
        // F-Droid lit ces deux lignes telles quelles : garder des valeurs littérales.
        versionCode = 5
        versionName = "1.1.0"
    }

    signingConfigs {
        // Clé fixe versionnée, pour la variante GitHub : chaque nouvel APK s'installe par-dessus l'ancien.
        // F-Droid compile la variante fdroid sans signature et la signe avec sa propre clé.
        create("release") {
            storeFile = file("tempusfugit.keystore")
            storePassword = "snotch"
            keyAlias = "snotch"
            keyPassword = "snotch"
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        // APK de la release GitHub, avec mise à jour automatique intégrée.
        create("github") {
            dimension = "distribution"
            signingConfig = signingConfigs.getByName("release")
        }
        // Version F-Droid : pas de téléchargement d'APK, pas de permission d'installation.
        create("fdroid") {
            dimension = "distribution"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("release")
        }
        getByName("release") {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
    dependenciesInfo {
        // Bloc de dépendances chiffré par Google, illisible pour F-Droid.
        includeInApk = false
        includeInBundle = false
    }
}
