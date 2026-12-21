plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version ("1.0.0")
}

dependencyResolutionManagement {
    @Suppress("UnstableApiUsage")
    repositories {
        mavenCentral()
    }
}

rootProject.name = "wasm-gradle"
include("app-graalvm-emscripten")
include("app-graalvm-wasip1")
include("app-chicory-emscripten")
include("app-chicory-wasip1")
include("app-endive-emscripten")
include("app-endive-wasip1")
include("app-chasm-emscripten")
include("app-chasm-wasip1")
include("app-kwasm-wasip1")
include("app-kwasm-emscripten")

includeBuild("../../build-logic/kwasm") {
    dependencySubstitution {
        substitute(module("io.heapy.kwasm:kwasm-core")).using(project(":core"))
    }
}

// Run the examples below against the bindings in this checkout.
includeBuild("../..") {
    dependencySubstitution {
        substitute(module("at.released.weh:bindings-kwasm-wasip1")).using(project(":bindings-kwasm-wasip1"))
        substitute(module("at.released.weh:bindings-kwasm-emscripten")).using(project(":bindings-kwasm-emscripten"))
        substitute(module("at.released.weh:bindings-endive-wasip1")).using(project(":bindings-endive-wasip1"))
        substitute(module("at.released.weh:bindings-endive-emscripten")).using(project(":bindings-endive-emscripten"))
        substitute(module("at.released.weh:bindings-graalvm255-wasip1"))
            .using(project(":bindings-graalvm255-wasip1"))
        substitute(module("at.released.weh:bindings-graalvm255-emscripten"))
            .using(project(":bindings-graalvm255-emscripten"))
        substitute(module("at.released.weh:bindings-chasm-wasip1")).using(project(":bindings-chasm-wasip1"))
        substitute(module("at.released.weh:bindings-chasm-emscripten")).using(project(":bindings-chasm-emscripten"))
    }
}
