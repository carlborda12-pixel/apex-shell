import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Firma propia para Play Store: si existe keystore.properties (o variables de entorno en CI) se usa;
// si no, el release se firma con la clave debug para poder instalarlo directo.
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
// trim: al pegar un secreto desde el celular suele colarse un espacio o un salto de línea
fun keyValue(name: String, env: String): String? = (keyProps.getProperty(name) ?: System.getenv(env))?.trim()?.ifEmpty { null }
val storePath = keyValue("storeFile", "APEX_KEYSTORE")

android {
    namespace = "com.apextech.shell"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.apextech.shell"
        minSdk = 29
        targetSdk = 35
        versionCode = 52
        versionName = "3.22"
    }

    signingConfigs {
        if (storePath != null && file(storePath).exists()) {
            create("release") {
                storeFile = file(storePath)
                storePassword = keyValue("storePassword", "APEX_KEYSTORE_PASSWORD")
                keyAlias = keyValue("keyAlias", "APEX_KEY_ALIAS")
                keyPassword = keyValue("keyPassword", "APEX_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // R8 + recorte de recursos: APK chico y arranque rápido
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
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
}

// Academia: los mismos archivos de Apex Deck (desktop/src) se copian a los assets al compilar,
// así la academia del celular es la misma que la de la PC y no hay que mantener dos copias.
val academyDir = layout.buildDirectory.dir("generated/academy-assets")
val copyAcademy = tasks.register<Sync>("copyAcademy") {
    from(rootProject.file("desktop/src")) {
        include("mobile/**", "css/app.css", "fonts/**", "js/core.js", "js/lab.js", "js/term.js", "js/academy*.js", "js/concurso*.js")
    }
    into(academyDir.map { it.dir("academy") })
}
android.sourceSets.getByName("main").assets.srcDir(academyDir.get().asFile)
tasks.named("preBuild") { dependsOn(copyAcademy) }
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach { dependsOn(copyAcademy) }

// Una sola dependencia: el lector de QR de Google Play Services (usa la cámara del
// sistema, no necesita permiso de cámara y el modelo lo descarga Play Services).
dependencies {
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
}
