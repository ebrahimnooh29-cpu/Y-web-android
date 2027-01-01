import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties()
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}

fun signingProp(propKey: String, envKey: String): String? {
    val fromFile = keystoreProps.getProperty(propKey)?.trim()
    if (!fromFile.isNullOrEmpty()) return fromFile
    val fromEnv = System.getenv(envKey)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    return null
}

val ksPath = signingProp("storeFile", "KEYSTORE_FILE")
val ksStorePass = signingProp("storePassword", "KEYSTORE_PASSWORD")
val ksAlias = signingProp("keyAlias", "KEY_ALIAS")
val ksKeyPass = signingProp("keyPassword", "KEY_PASSWORD")
val hasReleaseSigning = !ksPath.isNullOrEmpty() &&
    !ksStorePass.isNullOrEmpty() &&
    !ksAlias.isNullOrEmpty() &&
    !ksKeyPass.isNullOrEmpty() &&
    rootProject.file(ksPath).exists()

android {
    namespace = "com.yweb.ide"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.yweb.ide"
        minSdk = 24
        targetSdk = 34
        versionCode = 420
        versionName = "4.2.0"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(ksPath!!)
                storePassword = ksStorePass
                keyAlias = ksAlias
                keyPassword = ksKeyPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.0.4")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("io.github.Rosemoe.sora-editor:editor:0.23.4")
}
