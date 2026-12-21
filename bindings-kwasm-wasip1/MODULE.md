# Module bindings-kwasm-wasip1

Experimental Kotlin Multiplatform bindings for WASI Preview 1 on [kwasm].

Follow the [integration guide] to add the kwasm source checkout to your Gradle build.

## Usage

Place `helloworld_wasi.wasm` in the JVM resources directory.

```kotlin
@file:OptIn(io.heapy.kwasm.ExperimentalKwasmApi::class)

import at.released.weh.bindings.kwasm.exception.ProcExitException
import at.released.weh.bindings.kwasm.wasip1.KwasmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import io.heapy.kwasm.Linker
import io.heapy.kwasm.Store
import io.heapy.kwasm.binary.Module

suspend fun main() {
    // Load the WebAssembly binary from the application resources.
    val wasmBinary = checkNotNull(Thread.currentThread().contextClassLoader.getResource("helloworld_wasi.wasm"))
        .readBytes()

    // Create the host and run the code.
    EmbedderHost {
        fileSystem {
            // Make the current directory available to the guest as /data.
            addPreopenedDirectory(".", "/data")
        }
    }.use { embedderHost ->
        val store = Store()
        try {
            executeCode(embedderHost, store, wasmBinary)
        } finally {
            // Cancel the store and any pending work, even if execution fails.
            store.cancel()
        }
    }
}

private suspend fun executeCode(
    embedderHost: EmbedderHost,
    store: Store,
    wasmBinary: ByteArray,
) {
    val module = Module.decode(wasmBinary)
    val linker = Linker()

    // Prepare the WASI host imports and instantiate the module.
    KwasmWasiPreview1Builder(embedderHost).install(linker, module)
    val instance = linker.instantiate(module, store)

    try {
        // The optional Wasm start section runs before the WASI entry point.
        instance.runStart()
        instance.invoke("_start")
    } catch (exit: ProcExitException) {
        // A command can finish successfully by calling proc_exit(0).
        if (exit.exitCode != 0) {
            throw exit
        }
    }
}
```

Both WASI and Emscripten use the wasm32 memory exported as `memory`.
If the guest omits this export, WEH uses memory 0.

[kwasm]: https://github.com/Heapy/kwasm
[integration guide]: https://weh.released.at/Integration/Kwasm
