pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
        mavenLocal()
        maven {
            url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/")
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        maven {
            url = uri("https://mvn.mob.com/android")
            content {
                includeGroupByRegex("com[.]mob([.].*)?")
                includeGroupByRegex("cn[.]fly([.].*)?")
            }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
        mavenLocal()
        maven {
            url = uri("https://mirrors.tencent.com/nexus/repository/maven-tencent/")
        }
        maven {
            url = uri("https://jitpack.io")
            content { includeModule("com.github.QWEA0", "liquidglass") }
        }
    }
}

rootProject.name = "fantui"
include(":androidApp")
include(":shared")
