---
sidebar_label: 'Overview'
sidebar_position: 1
---

# WASI-Emscripten-Host

This Kotlin Multiplatform library provides an implementation of the host functions specified in [WASI Preview 1],
as well as an experimental implementation of the [Emscripten JS][Emscripten] environment host functions.
It is designed to work with JVM/Multiplatform WebAssembly runtimes such as [GraalWASM][GraalWasm], [Endive], [Chicory], [Chasm], and [kwasm].

The primary goal is to run WebAssembly binaries compiled for WASM WASI or for Emscripten in a JVM environment, 
without the need for a browser or JavaScript.

The library currently implements all non-deprecated functions of the WASI Preview 1 specification
and mostly passes the [WASI Testsuite].

The library also implements enough of the Emscripten environment to run a single-threaded
version of SQLite compiled with Emscripten.

Supported Kotlin targets: _JVM_, _macosArm64_, _macosX64_, _iosArm64_, _iosX64_, _iosSimulatorArm64_, _linuxX64_, _linuxArm64_, _mingwX64_.

## Usage

To install the bindings and run a WASI program, follow the guide for
[Chasm](Integration/Chasm.md), [Endive](Integration/Endive.md), [Chicory](Integration/Chicory.md), [GraalWasm](Integration/GraalVM.md)
or [kwasm](Integration/Kwasm.md).

* [WASI Preview 1](WASIP1.md) covers supported functions and how the host handles file access.
* [WebAssembly memory](Memory.md) explains how WASI accesses guest buffers and how to check whether you need to supply memory.
* [Emscripten environment](Emscripten.md) shows how to compile a C++ program and lists the available host functions.

## Releases

The latest release is available on [Maven Central].

Development builds are also published to the project’s public Maven repository.
Since kwasm has yet to be released, the WEH bindings for kwasm are published
there as well. To use this repository, add it to `settings.gradle.kts` as shown below.

```kotlin
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://maven.pixnews.ru") {
            content { includeGroup("at.released.weh") }
        }
    }
}
```

For kwasm, you also need to include the interpreter from source using `includeBuild`.
See the [kwasm installation guide](Integration/Kwasm.md#installation).

[Emscripten]: https://emscripten.org/
[Chasm]: https://github.com/CharlieTap/chasm
[Chicory]: https://github.com/dylibso/chicory
[Endive]: https://github.com/bytecodealliance/endive
[GraalWasm]: https://www.graalvm.org/webassembly/docs/
[Maven Central]: https://central.sonatype.com/artifact/at.released.weh/bindings-chasm-wasip1
[WASI Preview 1]: https://wasi.dev/
[WASI Testsuite]: https://github.com/WebAssembly/wasi-testsuite
[kwasm]: https://github.com/Heapy/kwasm
