plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.marck.estoque"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.marck.estoque"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "2.2.1"
        // Só celulares (ARM): deixa o APK menor
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Assinatura fixa: as próximas versões instalam por cima sem perder os dados
    signingConfigs {
        create("fixa") {
            storeFile = file("estoque.keystore")
            storePassword = "estoque123"
            keyAlias = "estoque"
            keyPassword = "estoque123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("fixa")
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // Câmera + leitura do QR code (funciona sem internet)
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // Ler o texto da etiqueta do produto (sem internet)
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Gerar o QR code da etiqueta
    implementation("com.google.zxing:core:3.5.3")
    // Bot: ouvir o nome "Bot" sem internet
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    // Imprimir etiqueta
    implementation("androidx.print:print:1.0.0")
}
