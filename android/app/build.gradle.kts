plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "com.thiagotn.ondas"
    // As bibliotecas AndroidX atuais pedem 37.1+; o targetSdk fica em 36, que é a imagem do emulador.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.thiagotn.ondas"
        minSdk = 26
        targetSdk = 36
        versionName = providers.gradleProperty("ondas.versionName").get()
        versionCode = providers.gradleProperty("ondas.versionCode").get().toInt()
        // Os três idiomas do core; sem isto as bibliotecas trazem dezenas de outros.
        androidResources.localeFilters += listOf("pt-rBR", "en", "es")
    }

    // A chave de assinatura fica fora do repo. Sem as quatro variáveis, o release sai sem assinatura
    // (serve para conferir que compila; não instala).
    val chave = listOf("ONDAS_KEYSTORE", "ONDAS_KEYSTORE_PASSWORD", "ONDAS_KEY_ALIAS", "ONDAS_KEY_PASSWORD").map { providers.environmentVariable(it).orNull }
    val assinatura = if (chave.all { !it.isNullOrEmpty() }) {
        signingConfigs.create("release") {
            storeFile = file(chave[0]!!)
            storePassword = chave[1]
            keyAlias = chave[2]
            keyPassword = chave[3]
        }
    } else {
        null
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // 10.0.2.2 é a máquina que hospeda o emulador: a API local (`go run ./cmd/api`).
            buildConfigField("String", "API_BASE", "\"http://10.0.2.2:8080\"")
        }
        release {
            signingConfig = assinatura
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("String", "API_BASE", "\"https://music.thiagotn.com\"")
        }
    }

    // As notas de versão vão dentro do APK direto da fonte: o mesmo arquivo que `pnpm release` lê.
    sourceSets.getByName("main").assets.srcDir("../release")

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // Os testes de screenshot (Robolectric) desenham com a fonte e os textos do app.
            isIncludeAndroidResources = true
        }
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

kotlin {
    jvmToolchain(21)
}

// As imagens de referência dos componentes ficam no repositório:
// `./gradlew recordRoborazziDebug` regrava, `verifyRoborazziDebug` compara.
roborazzi {
    outputDir.set(file("src/test/snapshots"))
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.text)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.kotlin.metadata.jvm)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
