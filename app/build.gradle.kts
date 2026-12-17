import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.vladislav.carlauncher"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.vladislav.carlauncher"
        minSdk = 26          // Android 8.0 — магнитолы идут с 8+ (реальная на 10)
        targetSdk = 34
        versionCode = 2
        versionName = "2.0"

        // Секреты StarLine — из local.properties (в .gitignore, на GitHub не попадают)
        val lp = Properties().apply {
            val f = rootProject.file("local.properties"); if (f.exists()) f.inputStream().use { load(it) }
        }
        fun sl(k: String) = "\"${lp.getProperty(k, "")}\""
        buildConfigField("String", "STARLINE_APP_ID", sl("starline.appId"))
        buildConfigField("String", "STARLINE_SECRET", sl("starline.secret"))
        buildConfigField("String", "STARLINE_LOGIN", sl("starline.login"))
        buildConfigField("String", "STARLINE_PASS", sl("starline.pass"))
        // Home Assistant (виджет «Дом»): адрес (CloudPub) и долгоживущий токен
        buildConfigField("String", "HA_URL", sl("ha.url"))
        buildConfigField("String", "HA_TOKEN", sl("ha.token"))
    }

    signingConfigs {
        create("release") {
            val props = Properties().apply {
                rootProject.file("keystore/keystore.properties").inputStream().use { load(it) }
            }
            storeFile = rootProject.file(props.getProperty("storeFile"))
            storePassword = props.getProperty("storePassword")
            keyAlias = props.getProperty("keyAlias")
            keyPassword = props.getProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            // Тот же постоянный ключ, что у релиза: debug и release ставятся друг поверх друга
            signingConfig = signingConfigs.getByName("release")
        }
        release {
            // Постоянный ключ проекта (keystore/). Не терять: без него обновления не встанут поверх!
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Рендер экранов в PNG на компьютере (Robolectric + Roborazzi) — только тесты, в APK не попадает
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("roborazzi.test.record", "true")
            }
        }
    }

    // Оптимизация для слабого CPU (Unisoc sc9863a)
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.accompanist.drawablepainter)
    implementation(libs.kotlinx.coroutines.android)
    debugImplementation(libs.androidx.ui.tooling)

    // ── Рендер скриншотов (тесты) ──
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:core:1.5.0")
    testImplementation("org.robolectric:robolectric:4.12.2")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.26.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.26.0")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
