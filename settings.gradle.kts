rootProject.name = "Squadcall"

pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include(":app:androidApp")
include(":app:clubs")
include(":app:clubsBaselineProfile")
include(":app:coach")
include(":app:coachAndroidApp")
include(":app:coachWebApp")
include(":app:coachBaselineProfile")
include(":app:desktopApp")
include(":app:shared")
include(":app:webApp")
include(":common")
include(":core")
include(":server:clubs")
include(":server:core")
include(":server:data")
include(":server:web")
include(":server:coach")