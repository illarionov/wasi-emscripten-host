# Module bindings-kwasm-emscripten

Experimental Kotlin Multiplatform bindings for single-threaded Emscripten programs and WASI Preview 1 on [kwasm].

Follow the [integration guide] to add the kwasm source checkout to your Gradle build.
Call the suspending initializer while the store is idle. Imports that need to re-enter the store are unsupported.

## Usage

Place `helloworld.wasm` in the JVM resources directory.

```kotlin
@file:OptIn(io.heapy.kwasm.ExperimentalKwasmApi::class)

import at.released.weh.bindings.kwasm.KwasmEmscriptenHostInstaller
import at.released.weh.host.EmbedderHost
import io.heapy.kwasm.Linker
import io.heapy.kwasm.Store
import io.heapy.kwasm.Value
import io.heapy.kwasm.asI32
import io.heapy.kwasm.binary.Module

suspend fun main() {
    // Load the WebAssembly binary from the application resources.
    val wasmBinary = checkNotNull(Thread.currentThread().contextClassLoader.getResource("helloworld.wasm"))
        .readBytes()

    // Create the host and run the code.
    EmbedderHost {
        fileSystem {
            // Only give trusted modules unrestricted access to the host file system.
            unrestricted = true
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

    // Register the WASI and Emscripten functions requested by this module.
    val installer = KwasmEmscriptenHostInstaller(embedderHost)
    installer.install(linker, module)
    val instance = linker.instantiate(module, store)
    instance.runStart()

    // Bind the guest exports and run the constructors before entering main.
    val runtime = installer.finalize(instance)
    runtime.initMainThread()

    // Run main without command-line arguments.
    val arguments = listOf(
        Value.I32(0), // argc is the number of arguments.
        Value.I32(0), // argv is a null pointer because there is no argument array.
    )
    val exitCode = instance.invoke("main", arguments).single().asI32()
    check(exitCode == 0) { "main returned $exitCode" }
}
```

Both WASI and Emscripten use the wasm32 memory exported as `memory`.
If the guest omits this export, WEH uses memory 0.

[kwasm]: https://github.com/Heapy/kwasm
[integration guide]: https://weh.released.at/Integration/Kwasm
