buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        classpath("com.android.tools.build:gradle:9.4.1")
    }
    configurations.all {
        resolutionStrategy {
            // 本机离线缓存只有 Kotlin 2.4.20，把 AGP 内置 Kotlin 的 2.2.10 依赖统一提升。
            force("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
            force("org.jetbrains.kotlin:kotlin-gradle-plugin-api:2.4.20")
            force("org.jetbrains.kotlin:kotlin-gradle-plugin-annotations:2.4.20")
            force("org.jetbrains.kotlin:kotlin-compiler-embeddable:2.4.20")
            force("org.jetbrains.kotlin:kotlin-build-tools-api:2.4.20")
            force("org.jetbrains.kotlin:kotlin-build-tools-impl:2.4.20")
            force("org.jetbrains.kotlin:kotlin-stdlib:2.4.20")
        }
    }
}

allprojects {
    repositories {
        google()
        mavenCentral()
    }
}
