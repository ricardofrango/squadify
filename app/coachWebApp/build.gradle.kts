import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

// The coach app in the browser (TECHNICAL_DECISIONS, the coach web app): the same bundle as the clubs web app
// (app/webApp), for the coach app's screens and its coach server. Its Free-plan ads are AdSense banners, placed
// over the canvas by the page (src/webMain/resources/index.html, CoachAds.web.kt).
//
// No build-variant system for Kotlin/JS or Wasm, so the environment is a Gradle property, as the clubs web app:
// `-PsquadcallEnv=staging|production` for deployments; defaults to "dev" (localhost) for local runs.
val squadcallEnv = (findProperty("squadcallEnv") as String?) ?: "dev"
val squadcallBaseUrl = when (squadcallEnv) {
    "staging" -> "https://stg-coach-api.squadcallapp.com/v1"
    "production" -> "https://coach-api.squadcallapp.com/v1"
    else -> "http://localhost:8090/v1"
}

val generatedSquadcallConfigDir = layout.buildDirectory.dir("generated/squadcallConfig/kotlin")
val generateSquadcallConfig = tasks.register("generateSquadcallConfig") {
    val outputDir = generatedSquadcallConfigDir
    val baseUrl = squadcallBaseUrl
    val isDev = squadcallEnv == "dev"
    outputs.dir(outputDir)
    doLast {
        val file = outputDir.get().file("SquadcallBuildConfig.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(
            """
            package com.sportssoftw.squadcall.coach.web

            internal object SquadcallBuildConfig {
                const val BASE_URL = "$baseUrl"
                const val IS_DEBUG = $isDev
            }
            """.trimIndent()
        )
    }
}

kotlin {
    js {
        browser()
        binaries.executable()
    }

    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":app:coach"))

            implementation(libs.compose.ui)
        }
        commonMain {
            kotlin.srcDir(generateSquadcallConfig)
        }
        // webpack.config.d/production.js uses the terser plugin; see app/webApp/build.gradle.kts for why it's
        // installed with the app (TECHNICAL_DECISIONS.md §13).
        jsMain.dependencies { implementation(devNpm("terser-webpack-plugin", "5.3.17")) }
        wasmJsMain.dependencies { implementation(devNpm("terser-webpack-plugin", "5.3.17")) }
    }
}

// The same wasm loader fix as app/webApp: composeCompatibilityBrowserDistribution publishes the wasm binary
// under a content-hashed name the loader doesn't request, so the binary is duplicated under the name it does.
val wasmMainModuleName = "${rootProject.name}-${project.path.removePrefix(":").replace(":", "-")}"
val fixWasmLoaderAsset = tasks.register<Copy>("fixWasmLoaderAsset") {
    from(layout.buildDirectory.file("compileSync/wasmJs/main/productionExecutable/optimized/$wasmMainModuleName.wasm"))
    into(layout.buildDirectory.dir("dist/composeWebCompatibility/productionExecutable"))
}

tasks.named("composeCompatibilityBrowserDistribution") {
    finalizedBy(fixWasmLoaderAsset)
}
