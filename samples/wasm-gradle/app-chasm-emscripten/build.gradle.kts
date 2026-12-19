plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm {
        mainRun {
            mainClass.set("at.released.weh.sample.chasm.gradle.app.AppKt")
        }
    }
    iosSimulatorArm64()
    iosArm64()
    linuxArm64()
    linuxX64()
    macosArm64()

    sourceSets {
        commonMain.dependencies {
            implementation(libs.chasm)
            implementation(libs.weh.chasm.emscripten)
        }
    }
}
