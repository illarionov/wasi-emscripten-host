# Module bindings-graalvm255-emscripten

Implementation of Emscripten host functions for the [GraalWasm] JVM WebAssembly runtime integration.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-graalvm255-emscripten?style=flat-square">](https://central.sonatype.com/artifact/at.released.weh/bindings-graalvm255-emscripten/overview)

* Targets: *JVM*

Use [GraalvmHostFunctionInstaller](https://weh.released.at/api/bindings-graalvm255-emscripten/at.released.weh.bindings.graalvm255/-graalvm-host-function-installer/index.html) to instantiate a module with host functions on GraalWasm 25.5.x.

The caller supplies an `EmbedderHost` and closes it after all instances and workers have finished.
The binding creates only the functions the guest imports. You can also register
[custom host modules](https://weh.released.at/Integration/GraalVM#custom-imports) with `imports`.

## Usage

```kotlin
import at.released.weh.bindings.graalvm255.GraalvmHostFunctionInstaller
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value

internal object App

const val HELLO_WORLD_MODULE_NAME: String = "helloworld"

fun main() {
    // Create Host and run code
    EmbedderHost {
        fileSystem {
            unrestricted = true
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare Source
    val source = Source.newBuilder("wasm", App::class.java.getResource("helloworld.wasm"))
        .name(HELLO_WORLD_MODULE_NAME)
        .build()

    // Set up the Polyglot context and the host functions for env and WASI.
    Context.create("wasm").use { context ->
        val installer = GraalvmHostFunctionInstaller(context, embedderHost)

        // Compile the module and link its imports to the host functions.
        val module = context.eval(source)
        installer.instantiate(module).use { environment ->
            // Initialize the Emscripten runtime and run the guest's constructors before main.
            environment.emscriptenRuntime.initMainThread()
            run(environment.instance)
        }
    }
}

private fun run(instance: Value) {
    // This example passes no command-line arguments, so argv is a null pointer.
    val mainFunction = instance.getMember("exports").getMember("main")
    val argc = 0
    val argv = 0
    mainFunction.execute(argc, argv).asInt()
}
```

## Memory selection

Emscripten and WASI use the memory exported as `memory`. Without that export
they use the first [linear memory](https://weh.released.at/Memory#emscripten). This also works when the guest
imports `env.memory` and never exports it. By default, the installer allocates
the memory with the limits specified by that import. If the guest defines its
own memory, GraalWasm allocates it during instantiation.

For a guest that imports memory, you can use [MemorySource.NewMemory(spec)](https://weh.released.at/Integration/GraalVM#memory-selection)
or an existing memory from the same context. For example, suppose another
instance exports a memory named `buffer`.

```kotlin
import at.released.weh.bindings.graalvm255.memory.MemorySource

val buffer = provider.getMember("exports").getMember("buffer")
installer.instantiate(module, memorySource = MemorySource.ExistingMemory(buffer)).use { environment ->
    environment.emscriptenRuntime.initMainThread()
    run(environment.instance)
}
```

[GraalWasm]: https://www.graalvm.org/webassembly/docs/
