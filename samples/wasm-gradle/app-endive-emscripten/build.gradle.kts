plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    implementation(libs.endive)
    implementation(libs.weh.endive.emscripten)
}

application {
    mainClass = "at.released.weh.sample.endive.gradle.app.AppKt"
}
