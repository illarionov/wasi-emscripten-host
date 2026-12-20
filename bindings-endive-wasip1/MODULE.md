# Module bindings-endive-wasip1

Implementation of WASI Preview 1 host functions for the [Endive] JVM WebAssembly runtime.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-endive-wasip1?style=flat-square">][maven-central]

* Targets: *JVM*

## Usage

See the [Endive guide][integration-guide] for installation and Java examples.

The example also makes the host's working directory (`.`) available to the guest as `/data`.
You can omit `addPreopenedDirectory` if the program only prints a greeting.

```kotlin
import at.released.weh.bindings.endive.exception.ProcExitException
import at.released.weh.bindings.endive.wasip1.EndiveWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import run.endive.runtime.HostFunction
import run.endive.runtime.ImportValues
import run.endive.runtime.Instance
import run.endive.wasm.Parser
import run.endive.wasm.WasmModule
import kotlin.system.exitProcess

fun main() {
    // Load WebAssembly binary
    val wasmModule = Thread.currentThread().contextClassLoader.getResourceAsStream("helloworld_wasi.wasm")
        .use(Parser::parse)

    // Create Host and run code
    EmbedderHost {
        fileSystem {
            addPreopenedDirectory(".", "/data")
        }
    }.use { executeCode(it, wasmModule) }
}

private fun executeCode(embedderHost: EmbedderHost, wasmModule: WasmModule) {
    // Prepare WASI host imports
    val wasiImports: List<HostFunction> = EndiveWasiPreview1Builder {
        host = embedderHost
    }.build()

    val hostImports = ImportValues.builder().withFunctions(wasiImports).build()

    // Instantiate the WebAssembly module
    val instance = Instance
        .builder(wasmModule)
        .withImportValues(hostImports)
        .withInitialize(true)
        .withStart(false)
        .build()

    // Execute code
    try {
        instance.export("_start").apply()
    } catch (pre: ProcExitException) {
        if (pre.exitCode != 0) {
            exitProcess(pre.exitCode)
        }
    }
}
```

## Memory selection

When a guest calls WASI, the binding reads its buffers using `instance.memory()`.
The guest can keep its memory private. If it imports memory, add it to `ImportValues`
as shown in [WebAssembly memory][memory-guide].

To change how host functions access memory, set `memoryProvider` on
`EndiveWasiPreview1Builder`. The provider receives the calling instance and
returns a WEH `Memory` for that guest.

[Endive]: https://github.com/bytecodealliance/endive
[maven-central]: https://central.sonatype.com/artifact/at.released.weh/bindings-endive-wasip1/overview
[integration-guide]: https://weh.released.at/Integration/Endive#wasi-preview-1
[memory-guide]: https://weh.released.at/Memory#wasi-binding-setup
