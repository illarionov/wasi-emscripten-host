# Module bindings-graalvm255-wasip1

Implementation of WASI Preview 1 host functions for [GraalWasm] WebAssembly runtime.

[<img alt="Maven Central Version" src="https://img.shields.io/maven-central/v/at.released.weh/bindings-graalvm255-wasip1?style=flat-square">](https://central.sonatype.com/artifact/at.released.weh/bindings-graalvm255-wasip1/overview)

* Targets: *JVM*

Use [GraalvmWasiPreview1Builder](https://weh.released.at/api/bindings-graalvm255-wasip1/at.released.weh.bindings.graalvm255.wasip1/-graalvm-wasi-preview1-builder/index.html) to instantiate a module with host functions on GraalWasm 25.5.x.

The caller supplies an `EmbedderHost` and closes it after all instances and workers have finished.
The binding creates only the functions the guest imports. You can also register
[custom host modules](https://weh.released.at/Integration/GraalVM#custom-imports) with `imports`.

## Usage

```kotlin
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.PolyglotException
import org.graalvm.polyglot.Source

internal object App

const val HELLO_WORLD_MODULE_NAME: String = "helloworld"

fun main() {
    // Create Host and run code
    EmbedderHost {
        fileSystem {
            addPreopenedDirectory(".", "/data")
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare Source
    val source = Source.newBuilder("wasm", App::class.java.getResource("helloworld_wasi.wasm"))
        .name(HELLO_WORLD_MODULE_NAME)
        .build()

    // Set up WASI Preview 1 with this application's host resources.
    val wasi = GraalvmWasiPreview1Builder(embedderHost)

    try {
        // Compile the source, then create an instance with the WASI imports.
        Context.create("wasm").use { context ->
            val module = context.eval(source)
            val instance = wasi.instantiate(context, module)

            // Start the command through its exported entry point.
            instance.getMember("exports").invokeMember("_start")
        }
    } catch (exit: PolyglotException) {
        // A WASI command can finish by calling proc_exit instead of returning.
        if (!exit.isExit || exit.exitStatus != 0) {
            throw exit
        }
    }
}
```

## Memory selection

The binding selects the export named `memory` or, if absent, the first [linear memory](https://weh.released.at/Memory#how-wasi-preview-1-accesses-memory).
If the guest declares memory, GraalWasm allocates it. The guest can keep it private
or export it under any name. If the guest imports memory, the binding reads the
module name, field name and limits from the import and allocates a matching memory.
Neither case needs configuration.

You can choose a different initial size or a tighter limit for **imported** memory.
For example, a guest that requests at least two pages and allows up to eight
can start with four pages.

```kotlin
import at.released.weh.bindings.graalvm255.memory.MemorySource
import at.released.weh.bindings.graalvm255.memory.MemorySpec
import at.released.weh.wasm.core.memory.Pages

val spec = MemorySpec {
    minSize = Pages(4)
    maxSize = Pages(8)
}
val wasi = GraalvmWasiPreview1Builder(embedderHost) {
    memorySource = MemorySource.NewMemory(spec)
}
val instance = wasi.instantiate(context, context.eval(source))
```

If another instance in the same context already exports a suitable memory,
pass it as [MemorySource.ExistingMemory](https://weh.released.at/Memory#wasi-binding-setup).

[GraalWasm]: https://www.graalvm.org/webassembly/docs/
