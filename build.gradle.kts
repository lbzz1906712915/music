plugins {
    // AGP 不能用组件库工程那版 8.12.3：本工程的构建脚本固定走 Gradle 9.9.2，
    // 而 AGP 8.12 依赖的 Gradle 内部 API 在 9.6 之后已移除（Applying plugin 直接失败）。
    // 8.10.1 是这套 Gradle 上实测能编的一档，Kotlin 与 compose-bom 仍跟组件库对齐。
    id("com.android.application") version "8.10.1" apply false
    id("com.android.library") version "8.10.1" apply false
    id("org.jetbrains.kotlin.android") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
}
