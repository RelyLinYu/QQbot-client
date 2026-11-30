plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "top.aryun.botclient"
    compileSdk = 35

    defaultConfig {
        applicationId = "top.aryun.botclient"
        minSdk = 26
        targetSdk = 35
        versionCode = 43
        versionName = "1.0.8"

        // 快捷登录（构建期注入凭证）已整体移除（v1.0.8）：
        // 那条路会把 AppSecret 明文编进 APK，可被反编译取出，不适合公开发布。
        // 现在一律由用户在登录页手输 AppID / AppSecret。
    }

    /**
     * 只有一个渠道：standard（正式版）。
     *
     * 早期的 personal 渠道（`.personal` 后缀 + 预置服务器地址做 outbox 同步）已整体移除——
     * 那条「服务器托管」路线用户明确否掉了，数据来源只保留「网关推送 + 本地库」。
     * 仍保留 flavor 维度，是为了让构建任务名继续叫 `assembleStandardRelease`。
     */
    flavorDimensions += "channel"
    productFlavors {
        create("standard") {
            dimension = "channel"
            manifestPlaceholders["appLabel"] = "官机客户端"
        }
    }

    buildTypes {
        release {
            // 旁加载自用：沿用 debug 证书签名，省掉自建 keystore（真要上架再换独立密钥）。
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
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

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/*.kotlin_module",
        )
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // 小米 MiuiX 组件库（0.3.0 用 Kotlin 2.0.21 编译，正好匹配本项目工具链；
    // 0.4+ 起改用 Kotlin 2.1，需要先升工具链，所以这里先用 0.3.0 试点）。
    implementation("top.yukonga.miuix.kmp:miuix:0.3.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}



























