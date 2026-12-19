# Module bindings-chicory-wasip1

Implementation of WASI Preview 1 host functions for the [Chicory] JVM WebAssembly runtime.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-chicory-wasip1?style=flat-square">](https://central.sonatype.com/artifact/at.released.weh/bindings-chicory-wasip1/overview)

* Targets: *JVM*, *Android API 31+*

## Usage

Use [ChicoryWasiPreview1Builder](https://weh.released.at/api/bindings-chicory-wasip1/at.released.weh.bindings.chicory.wasip1/-chicory-wasi-preview1-builder/index.html)
to set up host functions.

```kotlin
import at.released.weh.bindings.chicory.exception.ProcExitException
import at.released.weh.bindings.chicory.wasip1.ChicoryWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import com.dylibso.chicory.runtime.HostFunction
import com.dylibso.chicory.runtime.ImportValues
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasm.Parser
import java.io.File

// Create Host and run code
EmbedderHost {
    fileSystem {
        addPreopenedDirectory(".", "/data")
    }
}.use { executeCode(it) }

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare WASI Preview 1 host imports
    val wasiImports: List<HostFunction> = ChicoryWasiPreview1Builder {
        host = embedderHost
    }.build()
    val hostImports = ImportValues.builder().withFunctions(wasiImports).build()

    // Instantiate the WebAssembly module
    val instance = Instance
        .builder(Parser.parse(File("helloworld_wasi.wasm")))
        .withImportValues(hostImports)
        .withInitialize(true)
        .withStart(false)
        .build()

    // Execute code
    try {
        instance.export("_start").apply()
    } catch (pre: ProcExitException) {
        // Handle exception depending on pre.exitCode
    }
}
```

## Memory selection

By default, WEH accesses [WASI buffers](https://weh.released.at/Memory#how-wasi-preview-1-accesses-memory)
through `instance.memory()` on the calling Chicory instance. The binding doesn't look up
an export by name. If the guest imports memory, supply it when building the instance.

To customize how WEH accesses the bytes, set `memoryProvider` on `ChicoryWasiPreview1Builder`.
A `ChicoryMemoryProvider` receives the calling `Instance` and returns a WEH `Memory`
that reads and writes the guest's buffers.

[Chicory]: https://github.com/dylibso/chicory
