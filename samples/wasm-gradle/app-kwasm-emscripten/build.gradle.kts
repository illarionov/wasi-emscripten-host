plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm {
        mainRun {
            mainClass.set("at.released.weh.sample.kwasm.gradle.app.AppKt")
        }
    }
    iosSimulatorArm64()
    iosArm64()
    linuxArm64()
    linuxX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.weh.kwasm.emscripten)
        }
    }
}
