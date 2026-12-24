import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

val keystoreFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) }
}

// Store-specific billing values come from gradle.properties or CI secrets; sensible defaults
// keep debug builds compiling when the Bazaar panel has not been configured yet.
fun buildStringProp(prop: String, env: String, fallback: String = ""): String =
    (project.findProperty(prop) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(env)?.takeIf { it.isNotBlank() }
        ?: fallback

fun quoted(value: String): String =
    "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val bazaarRsaKey = buildStringProp("rakhsh.bazaarRsaKey", "RAKHSH_BAZAAR_RSA_KEY")
val subSkuMonthly = buildStringProp("rakhsh.subMonthly", "RAKHSH_SUB_MONTHLY", "rakhsh_plus_monthly")
val subSkuYearly = buildStringProp("rakhsh.subYearly", "RAKHSH_SUB_YEARLY", "rakhsh_plus_yearly")
val cloudBaseUrl = buildStringProp("rakhsh.cloudBaseUrl", "RAKHSH_CLOUD_BASE_URL")
val driveClientId = buildStringProp("rakhsh.driveClientId", "RAKHSH_DRIVE_CLIENT_ID")
// Google's installed-app redirect scheme is the reversed OAuth client id. It must be known at
// manifest merge time, so the build bakes it in from the same client id the app uses.
val driveRedirectScheme = if (driveClientId.endsWith(".apps.googleusercontent.com")) {
    "com.googleusercontent.apps." + driveClientId.removeSuffix(".apps.googleusercontent.com")
} else {
    "ir.rakhsh.dl"
}

// Server-backed features are off unless a build explicitly asks for them. See Features.kt.
fun buildBoolProp(prop: String, env: String, fallback: Boolean = false): Boolean =
    ((project.findProperty(prop) as String?)?.takeIf { it.isNotBlank() }
        ?: System.getenv(env)?.takeIf { it.isNotBlank() })?.equals("true", ignoreCase = true)
        ?: fallback

val enableSubscription = buildBoolProp("rakhsh.enableSubscription", "RAKHSH_ENABLE_SUBSCRIPTION")
val enableCloudHost = buildBoolProp("rakhsh.enableCloudHost", "RAKHSH_ENABLE_CLOUD_HOST")
val enableDriveBackup = buildBoolProp("rakhsh.enableDriveBackup", "RAKHSH_ENABLE_DRIVE_BACKUP")
val enableAutoUpdate = buildBoolProp("rakhsh.enableAutoUpdate", "RAKHSH_ENABLE_AUTO_UPDATE")

android {
    namespace = "ir.rakhsh.dl"
    compileSdk = 35

    defaultConfig {
        applicationId = "ir.rakhsh.dl"
        minSdk = 24
        targetSdk = 35
        versionCode = 42
        versionName = "1.11.0"

        resourceConfigurations += listOf("fa", "en")
        vectorDrawables.useSupportLibrary = true

        buildConfigField("String", "BAZAAR_RSA_KEY", quoted(bazaarRsaKey))
        buildConfigField("String", "SUB_SKU_MONTHLY", quoted(subSkuMonthly))
        buildConfigField("String", "SUB_SKU_YEARLY", quoted(subSkuYearly))
        buildConfigField("String", "CLOUD_BASE_URL", quoted(cloudBaseUrl))
        buildConfigField("String", "DRIVE_CLIENT_ID", quoted(driveClientId))
        buildConfigField("boolean", "ENABLE_SUBSCRIPTION", enableSubscription.toString())
        buildConfigField("boolean", "ENABLE_CLOUD_HOST", enableCloudHost.toString())
        buildConfigField("boolean", "ENABLE_DRIVE_BACKUP", enableDriveBackup.toString())
        buildConfigField("boolean", "ENABLE_AUTO_UPDATE", enableAutoUpdate.toString())
        manifestPlaceholders["driveRedirectScheme"] = driveRedirectScheme
        // The Drive redirect entry is only registered when Drive backup is switched on.
        manifestPlaceholders["driveOAuthEnabled"] = enableDriveBackup.toString()
    }

    signingConfigs {
        val storeFilePath = keystoreProps.getProperty("storeFile") ?: "signing/rakhsh-release.p12"
        val releaseKeystore = rootProject.file(storeFilePath)

        // Empty env vars (secrets not configured) must not override the committed values.
        fun envOr(name: String, fallback: String?): String? =
            System.getenv(name)?.takeIf { it.isNotBlank() } ?: fallback

        if (releaseKeystore.exists()) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = envOr("RAKHSH_STORE_PASSWORD", keystoreProps.getProperty("storePassword"))
                keyAlias = envOr("RAKHSH_KEY_ALIAS", keystoreProps.getProperty("keyAlias"))
                keyPassword = envOr("RAKHSH_KEY_PASSWORD", keystoreProps.getProperty("keyPassword"))
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf("-opt-in=kotlin.RequiresOptIn")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/versions/9/previous-compilation-data.bin",
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.navigation.compose)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.biometric)

    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.poolakey)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    // Real org.json for JVM tests; Android's copy is a stub outside a device.
    testImplementation(libs.orgjson)
}
