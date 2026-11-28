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
        versionCode = 41
        versionName = "1.0.6"

        /**
         * 快捷登录（只给测试用）：构建时传 `-PquickLoginAppId=xxx -PquickLoginAppSecret=yyy`，
         * 装完直接进主界面，不用再手输。
         *
         * 为什么用构建参数而不是 debug buildType：交付的是旁加载的 release 包，
         * 预置在 debug 里根本不会进到用户手上。这样同一份代码、同一个包名，
         * **正式发版不传参数，编进包的就是空串**，功能自然消失，不用记得删代码。
         *
         * ⚠️ 凭证会明文进入 APK，可被反编译取出：只用于自用测试包，不要外发。
         */
        val quickLoginAppId = (project.findProperty("quickLoginAppId") as String?).orEmpty()
        val quickLoginAppSecret = (project.findProperty("quickLoginAppSecret") as String?).orEmpty()
        buildConfigField("String", "QUICK_APP_ID", "\"$quickLoginAppId\"")
        buildConfigField("String", "QUICK_APP_SECRET", "\"$quickLoginAppSecret\"")
    }

    /**
     * 两个渠道：
     *  - standard：正式线，后续更新都发这个；
     *  - personal：个人独立版，包名多一段 .personal，**与正式版互不覆盖**，可以同时装。
     * 两者数据不互通（不同包名 = 不同 App）。
     */
    flavorDimensions += "channel"
    productFlavors {
        create("standard") {
            dimension = "channel"
            manifestPlaceholders["appLabel"] = "官机客户端"
            buildConfigField("String", "OUTBOX_URL", "\"\"")
            buildConfigField("String", "OUTBOX_TOKEN", "\"\"")
        }
        create("personal") {
            dimension = "channel"
            applicationIdSuffix = ".personal"
            versionNameSuffix = "-personal"
            manifestPlaceholders["appLabel"] = "官机客户端·个人版"
            // 个人版已停做（正式版不再走服务器托管路线），这里保留变体只为不打断既有构建任务名。
            // 服务器地址与 token 已清空——公开仓库里不允许出现任何真实端点或凭证。
            buildConfigField("String", "OUTBOX_URL", "\"\"")
            buildConfigField("String", "OUTBOX_TOKEN", "\"\"")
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



























