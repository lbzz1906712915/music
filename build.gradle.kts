plugins {
    // 组件库已升到 AGP 9.5.3 / compileSdk 37.1（Haze 门槛），聆跟着对齐同一档；
    // AGP 9 起内置 Kotlin 支持，不再单独声明 org.jetbrains.kotlin.android。
    id("com.android.application") version "9.5.3" apply false
    id("com.android.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
