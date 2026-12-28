plugins { id("com.android.application") }

// Podpisni ključ NIKOLI ne sodi v repozitorij. Za javno izdajo ga GitHub dobi iz Secrets.
val kljuc = System.getenv("KLJUC_POT")?.takeIf { it.isNotBlank() }

android {
    namespace = "si.nepozabi.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "si.nepozabi.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 2
        versionName = "1.0.1"
    }
    signingConfigs {
        if (kljuc != null) create("izdaja") {
            storeFile = file(kljuc)
            storePassword = System.getenv("KLJUC_GESLO")
            keyAlias = "radioklic"
            keyPassword = System.getenv("KLJUC_GESLO")
            storeType = "pkcs12"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Brez skritega ključa nastane samo poskusna različica
            signingConfig = signingConfigs.getByName(if (kljuc != null) "izdaja" else "debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false }
}
