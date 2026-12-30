plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.lbzz.music"
    // 组件库（:gallery:components）按 37.1 编，消费方低于它会直接编译失败。
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.lbzz.music"
        minSdk = 26
        targetSdk = 34
        versionCode = 55
        versionName = "0.4.45.202612301719"
    }

    buildTypes {
        debug {
            // 装机装的就是这一档，但它不是「给人调试的包」（2026-11-15，与方寸同一条规范）。
            // debuggable=true 会让 ART 走调试解释器、安装时不做 AOT，Compose 首帧要现 JIT，
            // 冷启动头几秒必然发涩。需要断点时临时 -Pdebuggable=true，不改这里的默认值。
            isDebuggable = (providers.gradleProperty("debuggable").orNull ?: "false").toBoolean()
            isMinifyEnabled = false
        }
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    // 设计系统与共享组件（颜色 / 字号 / 圆角 / 间距 / 基础控件）只有组件库一份，
    // 目录在 ../fangcun/android/gallery/components，这里只接线。
    implementation(project(":components"))

    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-datasource:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media:media:1.7.0")
    implementation("com.google.zxing:core:3.5.3")
    // 音源脚本运行时（QuickJS）：替代 WebView，冷启动几十毫秒。
    // 选 quickjs-kt 而不是 app.cash 那版：LX 脚本全靠 Promise 链，只有它会在 evaluate 后
    // 排空微任务（app.cash 版不跑作业队列，脚本的 inited 永远回不来）。
    implementation("io.github.dokar3:quickjs-kt:1.0.14")

    // ui-tooling 只服务 IDE 预览/布局检查器，运行期不参与界面；不进装机包（2026-11-15）。
}
