import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val decodeCairoFont = tasks.register("decodeCairoFont") {
    val encodedFont = rootProject.file(".build-assets/Cairo-Variable.ttf.base64")
    val decodedFont = layout.projectDirectory.file("src/main/res/font/cairo_variable.ttf").asFile
    inputs.file(encodedFont)
    outputs.file(decodedFont)
    doLast {
        require(encodedFont.isFile) { "Missing Cairo font source: ${encodedFont.absolutePath}" }
        val encoded = encodedFont.readText().filterNot { it.isWhitespace() }
        decodedFont.parentFile.mkdirs()
        decodedFont.writeBytes(Base64.getDecoder().decode(encoded))
    }
}

tasks.matching { it.name == "preBuild" }.configureEach {
    dependsOn(decodeCairoFont)
}

android {
    namespace = "com.albarqnet.hotspotsimulator"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.albarqnet.hotspotsimulator"
        minSdk = 24
        targetSdk = 35
        versionCode = 4
        versionName = "1.3.0"
    }

    signingConfigs {
        create("release") {
            val storePath = System.getenv("ANDROID_KEYSTORE_PATH")
            val storePasswordValue = System.getenv("ANDROID_STORE_PASSWORD")
            val keyAliasValue = System.getenv("ANDROID_KEY_ALIAS")
            val keyPasswordValue = System.getenv("ANDROID_KEY_PASSWORD")
            if (!storePath.isNullOrBlank() &&
                !storePasswordValue.isNullOrBlank() &&
                !keyAliasValue.isNullOrBlank() &&
                !keyPasswordValue.isNullOrBlank()
            ) {
                storeFile = file(storePath)
                storePassword = storePasswordValue
                keyAlias = keyAliasValue
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (!System.getenv("ANDROID_KEYSTORE_PATH").isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
}
