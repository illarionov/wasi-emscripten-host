# Wasi-emscripten-host

Kotlin Multiplatform implementation of WebAssembly host functions from WASI Preview 1 system interface and from
[Emscripten] environment.

It is designed to execute WebAssembly binaries compiled using the Emscripten toolchain on JVM/Multiplatform WebAssembly
runtimes such as [GraalVM][GraalWasm], [Endive], [Chicory], [Chasm], and [kwasm].

## Documentation

To install the bindings and run a WASI program, follow the guide for
[Chasm](https://weh.released.at/Integration/Chasm), [Endive][endive-guide],
[Chicory](https://weh.released.at/Integration/Chicory), [GraalWasm](https://weh.released.at/Integration/GraalVM)
or [kwasm][kwasm-guide].

* [WASI Preview 1](https://weh.released.at/WASIP1) covers supported functions and how the host handles file access.
* [WebAssembly memory](https://weh.released.at/Memory) explains how to inspect a module and supply memory to it.
* [Emscripten environment](https://weh.released.at/Emscripten) shows how to compile a C++ program and lists the available host functions.

See the full documentation at [weh.released.at](https://weh.released.at/).

[Emscripten]: https://emscripten.org/
[Chasm]: https://github.com/CharlieTap/chasm
[Chicory]: https://chicory.dev/
[GraalWasm]: https://www.graalvm.org/webassembly/docs/

## Releases

The latest release is available on Maven Central.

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
See the [kwasm integration guide][kwasm-guide].


## License

These services are licensed under Apache 2.0 License. Authors and contributors are listed in the
[Authors](AUTHORS) file.

```
Copyright 2024-2026 wasi-emscripten-host project authors and contributors.

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

   http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```

[Endive]: https://github.com/bytecodealliance/endive
[endive-guide]: https://weh.released.at/Integration/Endive
[kwasm]: https://github.com/Heapy/kwasm
[kwasm-guide]: https://weh.released.at/Integration/Kwasm
