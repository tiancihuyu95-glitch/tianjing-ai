import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
}

val signingPropertiesFile = gradle.gradleUserHomeDir.resolve("tianjing-ai-signing.properties")
val releaseCredentials = if (signingPropertiesFile.isFile) {
    Properties().apply { signingPropertiesFile.inputStream().use { load(it) } }
} else null

android {
    namespace = "com.fantui.app"
    compileSdk = 34
    buildFeatures {
        buildConfig = true
    }
    defaultConfig {
        applicationId = "com.tianjing.ai"
        minSdk = 24
        targetSdk = 34
        manifestPlaceholders["appLabel"] = "@string/app_name"
        buildConfigField("String", "API_BASE_OVERRIDE", "\"\"")
        buildConfigField("boolean", "IS_DEMO", "false")
        versionCode = 200
        versionName = "2.0"
        buildConfigField("String", "BUILD_DATE", "\"20261129\"")
    }

    signingConfigs {
        if (releaseCredentials != null) {
            create("release") {
                storeFile = file(releaseCredentials.getProperty("storeFile"))
                storeType = "PKCS12"
                keyAlias = releaseCredentials.getProperty("keyAlias")
                storePassword = releaseCredentials.getProperty("storePassword")
                keyPassword = storePassword
                require(!keyAlias.isNullOrBlank() && !storePassword.isNullOrBlank()) {
                    "Incomplete release signing credentials in $signingPropertiesFile"
                }
            }
        }
    }
    buildTypes {
        getByName("debug") {
            val demo = providers.gradleProperty("appDemo").orNull == "true"
            buildConfigField("boolean", "IS_DEMO", demo.toString())
            if (demo) {
                applicationIdSuffix = ".demo"
                manifestPlaceholders["appLabel"] = "天境 AI 演示"
            }
            val defaultApi = if (demo) "http://10.0.2.2:8765" else ""
            val api = providers.gradleProperty("appApiUrl").orElse(defaultApi).get().trimEnd('/')
            buildConfigField("String", "API_BASE_OVERRIDE", "\"$api\"")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    lint {
        baseline = file("lint-baseline.xml")
    }
}

if (releaseCredentials == null) {
    tasks.matching { it.name == "preReleaseBuild" }.configureEach {
        doFirst { error("Release signing requires the credentials in $signingPropertiesFile") }
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("cn.fly:FlyCore:2026.1119.1434@aar")
    val verifyVersion = "13.9.4"
    implementation("cn.fly.verify:FlyVerify:${verifyVersion}@aar")
    for (carrier in listOf("Cmcc", "Cucc", "Ctcc", "XW")) {
        implementation("cn.fly.verify.plugins:FlyPlugins-${carrier}:${verifyVersion}@aar")
    }
    implementation("com.tencent.mm.opensdk:wechat-sdk-android:6.8.40")
    implementation("com.alipay.sdk:alipaysdk-android:15.8.42")
    implementation("com.google.zxing:core:3.5.3")
    implementation(project(":shared"))
    implementation("com.tencent.kuikly-open:core-render-android:${Version.getKuiklyVersion()}")
    implementation("com.github.QWEA0:liquidglass:v2.0.11")
    implementation("io.github.lucksiege:pictureselector:v3.11.2")

    implementation("androidx.recyclerview:recyclerview:1.2.1")
    implementation("androidx.customview:customview:1.0.0")
    implementation("androidx.appcompat:appcompat:1.3.1")

    implementation("com.squareup.okhttp3:okhttp:4.10.0")
    implementation("com.squareup.picasso:picasso:2.71828")

    implementation("androidx.core:core-ktx:1.6.0")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    implementation("com.github.bumptech.glide:glide:4.12.0")
    implementation("com.caverock:androidsvg-aar:1.4")
    annotationProcessor("com.github.bumptech.glide:compiler:4.12.0")
}
