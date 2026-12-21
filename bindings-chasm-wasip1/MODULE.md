# Module bindings-chasm-wasip1

Implementation of WASI Preview 1 host functions for [Chasm] WebAssembly runtime.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-chasm-wasip1?style=flat-square">](https://central.sonatype.com/artifact/at.released.weh/bindings-chasm-wasip1/overview)

## Usage

Use [ChasmWasiPreview1Builder](https://weh.released.at/api/bindings-chasm-wasip1/at.released.weh.bindings.chasm.wasip1/-chasm-wasi-preview1-builder/index.html)
to set up host functions.

Run the sample with `./gradlew :app-chasm-wasip1:jvmRun` from `samples/wasm-gradle`.

```kotlin
import at.released.weh.bindings.chasm.wasip1.ChasmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.shapes.onError
import io.github.charlietap.chasm.embedding.store

fun main() {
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
        val store = store()
        try {
            executeCode(embedderHost, store, wasmBinary)
        } finally {
            // Release the store and its WebAssembly memory, even if execution fails.
            dropStore(store)
        }
    }
}

private fun executeCode(embedderHost: EmbedderHost, store: Store, wasmBinary: ByteArray) {
    val module = module(wasmBinary).expect("Cannot decode WebAssembly binary")

    // Prepare only the WASI imports requested by this module.
    val wasiImports = ChasmWasiPreview1Builder(store) {
        host = embedderHost
    }.buildRequired(moduleInfo(module))

    // Instantiate the WebAssembly module with the WASI imports.
    val instance = instance(store, module, wasiImports).expect("Cannot instantiate WebAssembly module")

    // Execute the WASI entry point.
    invoke(store, instance, "_start").onError { failure ->
        // Chasm also reports a normal WASI proc_exit(0) as a host function error.
        check(failure.error == "HostFunctionError(error=0)") { "_start failed: $failure" }
    }
}
```

## Memory selection

During each WASI call, Chasm gives the host access to the calling module's memory.
With `buildRequired(moduleInfo)`, WEH uses the memory exported as `memory`.
If the guest omits this export, WEH uses memory 0, even when it is private.
The full `build()` overload has no module information and uses index 0 for host calls.

If the guest uses a different memory for [WASI buffers](https://weh.released.at/Memory#how-wasi-preview-1-accesses-memory),
set `memoryProvider`. For example, if you supply a Chasm `Memory` called `guestMemory`
as a guest import, return that same object from the same `Store`.

```kotlin
val wasiImports = ChasmWasiPreview1Builder(store) {
    host = embedderHost
    memoryProvider = { guestMemory }
}.build()
```

See [Chasm's host functions and linear memory](https://github.com/CharlieTap/chasm/releases/tag/2.0.0#host-functions)
for details on how Chasm exposes memory to host functions.

[Chasm]: https://github.com/CharlieTap/chasm
