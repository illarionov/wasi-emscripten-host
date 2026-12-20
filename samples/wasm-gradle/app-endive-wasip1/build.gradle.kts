plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

dependencies {
    implementation(libs.endive)
    implementation(libs.weh.endive.wasip1)
}

application {
    mainClass = "at.released.weh.sample.endive.gradle.app.AppKt"
}
