pluginManagement {
    repositories {
        google()
        maven { url = uri("https://repo1.maven.org/maven2") }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven { url = uri("https://repo1.maven.org/maven2") }
        mavenCentral()
    }
}

rootProject.name = "music"
include(":app")

// 公共组件只有一处归属：设计系统与共享组件在组件库工程（方寸的 gallery/components），
// 聆只引用这一个模块、不复制副本。挂成顶层 :components 而不是 :gallery:components，
// 是因为后者要求 music 工程里也存在父目录 gallery，凭空建一个空目录只为满足 Gradle 布局限制。
include(":components")
project(":components").projectDir = file("../fangcun/android/gallery/components")
