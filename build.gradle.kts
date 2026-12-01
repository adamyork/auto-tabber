import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.ksp)
}

kotlin {
    jvm("desktop")
    sourceSets {
        getByName("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(compose.material3)
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.tarsos.core)
                implementation(libs.tarsos.jvm)
                implementation(libs.kotlin.inject.runtime)
                implementation(libs.kotlin.logging)
                runtimeOnly(libs.slf4j.simple)
            }
        }
    }
}

dependencies {
    add("kspDesktop", libs.kotlin.inject.compiler)
}

compose.desktop {
    application {
        mainClass = "com.github.adamyork.autotabber.Main"

        nativeDistributions {
            targetFormats(TargetFormat.Exe)
            packageName = "Auto-Tabber"
            packageVersion = "0.0.1"
        }
    }
}
