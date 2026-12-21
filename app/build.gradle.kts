plugins {
    id("com.android.application")
}

android {
    namespace = "fr.carreras.snotch"
    compileSdk = 36

    defaultConfig {
        applicationId = "fr.carreras.snotch"
        minSdk = 26
        targetSdk = 36
        // Le Play Store refuse un versionCode déjà envoyé. La CI le fournit (VERSION_CODE =
        // 100 + numéro d'exécution, donc toujours croissant) ; en local on garde 13.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 13
        // Numéro affiché = base à la main (majeur.mineur) + numéro d'exécution CI : il monte
        // tout seul à chaque build (1.5.190, 1.5.191...). Pour une nouvelle série, changer
        // seulement la base ; en local, "1.5.dev".
        val base = "1.5"
        val run = System.getenv("VERSION_CODE")?.toIntOrNull()?.minus(100)
        versionName = if (run != null) "$base.$run" else "$base.dev"
    }

    signingConfigs {
        // Variante GitHub. Sans secrets, on garde la clé versionnée (publique, donc peu sûre).
        // Les secrets APK_KEYSTORE_BASE64 et APK_KEYSTORE_PASSWORD la remplacent (voir README).
        create("release") {
            val own = System.getenv("APK_KEYSTORE_FILE")
            storeFile = file(own ?: "snotch.keystore")
            storePassword = if (own != null) System.getenv("APK_KEYSTORE_PASSWORD") else "snotch"
            keyAlias = "snotch"
            keyPassword = storePassword
        }
        // Clé d'upload du Play Store : jamais dans le dépôt. GitHub Actions la fournit
        // à partir des secrets UPLOAD_KEYSTORE_BASE64 et UPLOAD_KEYSTORE_PASSWORD.
        val uploadFile = System.getenv("UPLOAD_KEYSTORE_FILE")
        if (uploadFile != null) {
            create("upload") {
                storeFile = file(uploadFile)
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
            }
        }
    }

    flavorDimensions += "distribution"
    productFlavors {
        // APK de la release GitHub, avec mise à jour automatique intégrée.
        create("github") {
            dimension = "distribution"
            signingConfig = signingConfigs.getByName("release")
        }
        // Version Play Store : pas de téléchargement d'APK ni de permission d'installation.
        create("play") {
            dimension = "distribution"
            signingConfigs.findByName("upload")?.let { signingConfig = it }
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
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    // Variante Play : savoir si une version plus récente est publiée (le Play Store reste maître de l'installation).
    "playImplementation"("com.google.android.play:app-update:2.1.0")
}
