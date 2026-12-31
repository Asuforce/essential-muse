plugins {
    id("com.android.application")
}

val releaseVersionCode = providers.gradleProperty("versionCode")
    .orNull
    ?.takeIf { it.isNotBlank() }
    ?.toInt()
    ?: 1
require(releaseVersionCode > 0) { "versionCode must be a positive integer, got $releaseVersionCode" }

val releaseVersionName = providers.gradleProperty("versionName")
    .orNull
    ?.takeIf { it.isNotBlank() }
    ?: "0.1.0"

val releaseStoreFile = providers.environmentVariable("RELEASE_STORE_FILE").orNull?.takeIf { it.isNotBlank() }
val releaseStorePassword = providers.environmentVariable("RELEASE_STORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val releaseKeyAlias = providers.environmentVariable("RELEASE_KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val releaseKeyPassword = providers.environmentVariable("RELEASE_KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val releaseSigningVars = listOf(
    "RELEASE_STORE_FILE" to releaseStoreFile,
    "RELEASE_STORE_PASSWORD" to releaseStorePassword,
    "RELEASE_KEY_ALIAS" to releaseKeyAlias,
    "RELEASE_KEY_PASSWORD" to releaseKeyPassword,
)
val hasAnyReleaseSigning = releaseSigningVars.any { it.second != null }
val hasAllReleaseSigning = releaseSigningVars.all { it.second != null }
if (hasAnyReleaseSigning && !hasAllReleaseSigning) {
    val missing = releaseSigningVars.filter { it.second == null }.map { it.first }
    throw GradleException("Incomplete release signing configuration; missing: ${missing.joinToString(", ")}")
}

android {
    namespace = "app.asuforce.essentialmuse"
    compileSdk {
        version = release(37)
    }
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "app.asuforce.essentialmuse"
        minSdk = 34
        targetSdk = 37
        versionCode = releaseVersionCode
        versionName = releaseVersionName
    }

    signingConfigs {
        if (hasAllReleaseSigning) {
            create("release") {
                storeFile = file(releaseStoreFile!!)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasAllReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
