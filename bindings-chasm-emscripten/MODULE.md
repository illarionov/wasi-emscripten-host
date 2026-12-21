# Module bindings-chasm-emscripten

Implementation of Emscripten host functions for the [Chasm] Kotlin Multiplatform WebAssembly runtime.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-chasm-emscripten?style=flat-square">](https://central.sonatype.com/artifact/at.released.weh/bindings-chasm-emscripten/overview)

## Usage

Use [ChasmEmscriptenHostBuilder](https://weh.released.at/api/bindings-chasm-emscripten/at.released.weh.bindings.chasm/-chasm-emscripten-host-builder/index.html)
to set up host functions.

Run the sample with `./gradlew :app-chasm-emscripten:jvmRun` from `samples/wasm-gradle`.

```kotlin
import at.released.weh.bindings.chasm.ChasmEmscriptenHostBuilder
import at.released.weh.host.EmbedderHost
import io.github.charlietap.chasm.embedding.dropStore
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.moduleInfo
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.runtime.value.NumberValue.I32

fun main() {
    // Create the host and run the code.
    EmbedderHost {
        fileSystem {
            // This example gives the guest unrestricted access to the host file system.
            unrestricted = true
        }
    }.use { embedderHost ->
        val store = store()
        try {
            executeCode(embedderHost, store)
        } finally {
            // Release the store and its WebAssembly memory, even if execution fails.
            dropStore(store)
        }
    }
}

private fun executeCode(embedderHost: EmbedderHost, store: Store) {
    // Load and decode the WebAssembly binary from the application resources.
    val wasmBinary = checkNotNull(Thread.currentThread().contextClassLoader.getResource("helloworld.wasm"))
        .readBytes()
    val module = module(wasmBinary).expect("Cannot decode WebAssembly binary")
    val info = moduleInfo(module)

    // Prepare only the WASI and Emscripten imports requested by this module.
    val builder = ChasmEmscriptenHostBuilder(store) {
        host = embedderHost
    }
    val wasiImports = builder.setupWasiPreview1HostFunctions(info)
    val installer = builder.setupEmscriptenFunctions(info)
    val hostImports = installer.emscriptenFunctions + wasiImports

    // Instantiate the WebAssembly module with both sets of imports.
    val instance = instance(store, module, hostImports).expect("Cannot instantiate WebAssembly module")

    // Finalize the Emscripten setup once the module's exports are available.
    val emscriptenRuntime = installer.finalize(instance)

    // Initialize the Emscripten runtime on the main thread.
    emscriptenRuntime.initMainThread()

    // Execute the program's main(argc, argv) function without command-line arguments.
    invoke(
        store = store,
        instance = instance,
        name = "main",
        args = listOf(
            I32(0), // argc is the number of arguments.
            I32(0), // argv is a null pointer because there is no argument array.
        ),
    ).expect("main failed")
}
```

## Memory selection

Pass the same `ModuleInfo` to both setup methods. WEH uses the memory exported
as `memory`, or memory 0 if that export is absent. Without `ModuleInfo`, host
calls use index 0, so use those overloads only for single-memory guests.
[Initializing Emscripten](https://weh.released.at/Memory#emscripten) may require stack cookies.
To access the selected memory outside a host call, Chasm needs an export of that
memory or a `memoryProvider`. With `ModuleInfo`, an alias for memory 0 also works.

If the guest imports `env.memory` without re-exporting it, set `memoryProvider` to return
the same Chasm `Memory` you supplied to the guest. You can also use this provider to select
a specific memory when there are several. It applies to both initialization and host calls.

```kotlin
val builder = ChasmEmscriptenHostBuilder(store) {
    host = embedderHost
    memoryProvider = { guestMemory }
}
```

[Chasm]: https://github.com/CharlieTap/chasm
