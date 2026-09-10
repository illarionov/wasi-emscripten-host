---
sidebar_label: 'Chasm'
sidebar_position: 1
description: 'Implementation of WASI Preview 1 and Emscripten host functions for Chasm'
---

# Chasm Integration

[Chasm] is an experimental WebAssembly runtime built on Kotlin Multiplatform.
The WASI Preview 1 binding supports Android API 27 and later, JVM JDK 17 and later,
and a variety of multiplatform targets. Android projects using Chasm 2.5.0 need
compile SDK 37 or later.

Both WEH bindings depend on Chasm's `embedding-runtime`. Add the engine
you use to your application. The examples below use the `chasm` interpreter.

## WASI Preview 1 Bindings Integration

Check [WASI Preview 1](../WASIP1) to see the current limitations of the WASI P1 implementation.

### Installation

Add the following dependencies to your Gradle build.

```kotlin
sourceSets {
    commonMain.dependencies {
        implementation("io.github.charlietap.chasm:chasm:2.5.0")
        implementation("at.released.weh:bindings-chasm-wasip1:0.7.0")
    }
}
```

### Usage

This example runs **helloworld_wasi.wasm**, built with the Emscripten `STANDALONE_WASM` flag.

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

`buildRequired(moduleInfo(module))` creates only the WASI functions the guest imports
from `wasi_snapshot_preview1`, avoiding unused allocations in the Chasm `Store`.
Use `build()` if you need the full set before decoding the module.

If you supply your own imports, pass them as `providedImports` so WEH skips them.
Include them alongside the returned imports when calling `instance`.

### Memory selection

During each WASI call, Chasm gives the host access to the calling module's memory.
With `buildRequired(moduleInfo)`, WEH uses the memory exported as `memory`.
If the guest omits this export, WEH uses memory 0, even when it is private.
The full `build()` overload has no module information and uses index 0 for host calls.

If the guest uses a different memory for [WASI buffers](../Memory.md#how-wasi-preview-1-accesses-memory),
set `memoryProvider`. For example, if you supply a Chasm `Memory` called `guestMemory`
as a guest import, return that same object from the same `Store`.

```kotlin
val wasiImports = ChasmWasiPreview1Builder(store) {
    host = embedderHost
    memoryProvider = { guestMemory }
}.buildRequired(moduleInfo(module))
```

See [Chasm's host functions and linear memory](https://github.com/CharlieTap/chasm/releases/tag/2.0.0#host-functions)
for details on how Chasm exposes memory to host functions.

## Emscripten bindings integration

### Installation

Add the following dependencies to your Gradle build.

```kotlin
sourceSets {
    commonMain.dependencies {
        implementation("io.github.charlietap.chasm:chasm:2.5.0")
        implementation("at.released.weh:bindings-chasm-emscripten:0.7.0")
    }
}
```

### Usage

This example runs **helloworld.wasm** from the [Emscripten example](../Emscripten#example).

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

With `ModuleInfo`, both setup methods create only the functions the guest imports
from `wasi_snapshot_preview1` and `env`, respectively. Without it, each creates its full set.

Pass your own imports, such as `env.memory`, as `providedImports` to both methods
and include them once in the list passed to `instance`.

### Emscripten memory

Pass the same `ModuleInfo` to both setup methods. WEH uses the memory exported
as `memory`, or memory 0 if that export is absent. Without `ModuleInfo`, host
calls use index 0, so use those overloads only for single-memory guests.
[Initializing Emscripten](../Memory.md#emscripten) may require stack cookies.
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

## Other samples

* [Gradle samples][Samples] include runnable versions of both examples.
* https://github.com/illarionov/wehdemo  
  This example showcases how to execute a Kotlin/Wasm-WASI binary in a Kotlin Multiplatform project.

[Chasm]: https://github.com/CharlieTap/chasm
[Samples]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle
