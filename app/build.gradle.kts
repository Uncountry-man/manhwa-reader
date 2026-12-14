import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    // Firebase (notificações): lê app/google-services.json
    id("com.google.gms.google-services")
}

android {
    namespace = "com.rungo.manhwa"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.rungo.manhwa"
        minSdk = 26
        targetSdk = 36
        // Só mude versionName ("1.2.3"); o versionCode sai dele (1.2.3 -> 10203).
        versionName = "1.5.2"
        versionCode = versionName!!.split(".").map { it.toInt() }.let { (a, b, c) -> a * 10000 + b * 100 + c }
        // Repositório GitHub ("dono/repo") de onde o app busca atualizações (Releases).
        buildConfigField("String", "UPDATE_REPO", "\"Uncountry-man/manhwa-reader\"")
        buildConfigField("String", "UPDATE_URL", "\"${project.findProperty("updateUrl") ?: ""}\"")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        // Senhas fora do git: ficam em keystore.properties (na raiz, ignorado pelo .gitignore)
        create("release") {
            val props = Properties().apply {
                rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
            }
            storeFile = file(props.getProperty("storeFile", "release.jks"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            // Sem minify: as extensões carregadas em tempo de execução usam
            // OkHttp, Jsoup, kotlinx.serialization etc. do app.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources.excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/9/previous-compilation-data.bin")
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi",
            "-opt-in=androidx.compose.animation.graphics.ExperimentalAnimationGraphicsApi",
        )
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Bibliotecas que as extensões do Keiyoushi (extensions-lib 1.6) esperam do app
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json-okio:1.13.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-protobuf:1.13.0")
    implementation("uy.kohesive.injekt:injekt-core:1.16.1")
    implementation("org.jsoup:jsoup:1.24.1")
    implementation("com.squareup.okhttp3:okhttp:5.5.1")
    implementation("com.squareup.okhttp3:okhttp-brotli:5.5.1")
    implementation("com.squareup.okhttp3:okhttp-zstd:5.5.1")
    implementation("com.github.zhanghai.quickjs-java:quickjs-android:547f5b1597")
    implementation("io.reactivex:rxjava:1.3.8")
    implementation("androidx.preference:preference-ktx:1.2.1")
    implementation("androidx.webkit:webkit:1.18.0")
    implementation("com.squareup.logcat:logcat:0.4")
    implementation("org.jspecify:jspecify:1.0.1")
    // Decodificador AVIF/JXL/HEIF (o mesmo do Mihon); algumas extensões usam
    implementation("ca.mpreg:imagedecoder:18")

    // Notificações para todos (Firebase Cloud Messaging, tópico "todos")
    implementation(platform("com.google.firebase:firebase-bom:35.3.0"))
    implementation("com.google.firebase:firebase-messaging")

    // QR Code do Pix (Komi VIP)
    implementation("com.google.zxing:core:3.5.3")

    // UI
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.compose.runtime:runtime")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.19.1")
    // lembretes de leitura locais (acorda de hora em hora; ver data/Reminders.kt)
    implementation("androidx.work:work-runtime-ktx:2.12.0")
}
