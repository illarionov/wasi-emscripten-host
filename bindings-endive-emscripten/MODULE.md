# Module bindings-endive-emscripten

Implementation of Emscripten host functions for the [Endive] JVM WebAssembly runtime integration.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-endive-emscripten?style=flat-square">][maven-central]

* Targets: *JVM*

## Usage

See the [Endive guide][integration-guide] for installation and Java examples.

The example enables unrestricted access to the host file system.
Use this setting only with trusted modules.

```kotlin
import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller
import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller.EndiveEmscriptenSetupFinalizer
import at.released.weh.host.EmbedderHost
import run.endive.runtime.HostFunction
import run.endive.runtime.ImportValues
import run.endive.runtime.Instance
import run.endive.wasm.Parser

fun main() {
    // Create Host and run code
    EmbedderHost {
        fileSystem {
            unrestricted = true
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare WASI and Emscripten host imports
    val installer = EndiveEmscriptenHostInstaller {
        host = embedderHost
    }

    val wasiFunctions: List<HostFunction> = installer.setupWasiPreview1HostFunctions()
    val emscriptenFinalizer: EndiveEmscriptenSetupFinalizer = installer.setupEmscriptenFunctions()

    val hostImports = ImportValues.builder()
        .withFunctions(emscriptenFinalizer.emscriptenFunctions + wasiFunctions)
        .build()

    // Load WebAssembly binary
    val wasmModule = Thread.currentThread().contextClassLoader.getResourceAsStream("helloworld.wasm")
        .use(Parser::parse)

    // Instantiate the WebAssembly module
    val instance = Instance
        .builder(wasmModule)
        .withImportValues(hostImports)
        .withInitialize(true)
        .withStart(false)
        .build()

    // Finalize initialization after module instantiation
    val emscriptenRuntime = emscriptenFinalizer.finalize(instance)

    // Initialize Emscripten runtime environment
    emscriptenRuntime.initMainThread()

    // Execute code
    instance.export("main").apply(
        /* argc */ 0,
        /* argv */ 0,
    )[0]
}
```

## Emscripten memory

The installer uses the same memory provider for WASI and Emscripten.
If the program imports `env.memory`, supply that memory alongside the functions
in `ImportValues`. The default provider finds it through `instance.memory()`.
For a custom provider, set `memoryProvider` on `EndiveEmscriptenHostInstaller.Builder`.

[Endive]: https://github.com/bytecodealliance/endive
[maven-central]: https://central.sonatype.com/artifact/at.released.weh/bindings-endive-emscripten/overview
[integration-guide]: https://weh.released.at/Integration/Endive#emscripten
