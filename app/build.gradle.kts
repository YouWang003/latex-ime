import java.io.File
import java.util.Properties

apply(plugin = "com.android.application")

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

val envSigningProps = System.getenv("SIGNING_PROPERTIES_FILE")?.trim().orEmpty()
val localSigningPropsPath = localProps.getProperty("signing.properties")?.trim().orEmpty()
val localSigningPropsFile = localSigningPropsPath.takeIf { it.isNotEmpty() }?.let { raw ->
    val candidate = File(raw)
    if (candidate.isAbsolute) candidate else File(rootProject.projectDir, raw).canonicalFile
}
val signingPropsFile = listOfNotNull(
    envSigningProps.takeIf { it.isNotEmpty() }?.let(::File),
    rootProject.file("keystore.properties"),
    localSigningPropsFile
).firstOrNull { it.isFile }

val signingProps = Properties().apply {
    if (signingPropsFile != null) {
        signingPropsFile.inputStream().use { load(it) }
    }
}

extensions.configure<com.android.build.api.dsl.ApplicationExtension> {
    namespace = "com.latexime.ime"
    compileSdk = 36
    localProps.getProperty("android.buildToolsVersion")?.trim()?.takeIf { it.isNotEmpty() }?.let {
        buildToolsVersion = it
    }

    defaultConfig {
        applicationId = "com.latexime.ime"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.1"
    }

    signingConfigs {
        val storeFilePath = signingProps.getProperty("storeFile")?.trim().orEmpty()
        val storePass = signingProps.getProperty("storePassword")?.trim().orEmpty()
        val alias = signingProps.getProperty("keyAlias")?.trim().orEmpty()
        val keyPass = signingProps.getProperty("keyPassword")?.trim().orEmpty()
        if (signingPropsFile != null &&
            storeFilePath.isNotEmpty() &&
            storePass.isNotEmpty() &&
            alias.isNotEmpty() &&
            keyPass.isNotEmpty()
        ) {
            val candidate = File(storeFilePath)
            val resolvedStore = if (candidate.isAbsolute) {
                candidate
            } else {
                File(signingPropsFile.parentFile, storeFilePath).canonicalFile
            }
            if (resolvedStore.isFile) {
                create("release") {
                    storeFile = resolvedStore
                    storePassword = storePass
                    keyAlias = alias
                    keyPassword = keyPass
                }
            }
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            // 配置了签名属性文件时使用正式签名，否则回退至 debug 签名。
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = false
        viewBinding = false
    }

    packaging {
        resources {
            excludes += setOf("META-INF/*.kotlin_module", "DebugProbesKt.bin")
        }
    }

    androidResources {
        noCompress += setOf("woff2")
    }
}

dependencies {
    "testImplementation"("junit:junit:4.13.2")
}
