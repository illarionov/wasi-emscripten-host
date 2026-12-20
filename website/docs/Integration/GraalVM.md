---
sidebar_label: 'GraalWasm'
sidebar_position: 3
description: 'Run WASI Preview 1 and Emscripten programs on the JVM with GraalWasm.'
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# GraalWasm Integration

The GraalWasm bindings run [WASI Preview 1](../WASIP1.md) and
[Emscripten](../Emscripten.md) programs on the JVM. Both examples follow the
[GraalWasm] instantiation model. First, `context.eval(source)` compiles the program.
The binding then calls `module.newInstance(imports)` with the host functions and any
memory the program imports. You can call the program's functions through the
instance's `exports` member.

## Requirements

The `255` in `bindings-graalvm255` identifies the supported GraalWasm major and
minor version, **25.5**. The bindings use the public Polyglot API to supply host
functions, but they also call internal GraalWasm APIs to access linear memory.
These internal APIs can change between releases, so upgrading to a different major or minor version may require
new bindings.

Within the 25.5 series, use the same exact version for all GraalVM libraries,
including Polyglot, GraalWasm and Truffle. Mixing releases can cause a
`NoSuchMethodError` at runtime if one library calls a method that changed in
another. The examples use JDK 25 and GraalVM libraries version `25.5.5.0.3`.

## WASI Preview 1 Bindings Integration

Check [WASI Preview 1](../WASIP1) to see the limitations of the WASI P1 implementation.

### Installation

Add these dependencies to your project.

<Tabs>
    <TabItem value="gradle" label="Gradle" default>

```kotlin
dependencies {
    implementation("at.released.weh:bindings-graalvm255-wasip1:0.7.0")
    implementation("org.graalvm.polyglot:polyglot:25.5.5.0.3")
    implementation("org.graalvm.polyglot:wasm:25.5.5.0.3")
}
```
    </TabItem>

    <TabItem value="maven" label="Maven">
```xml
<dependencies>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>polyglot</artifactId>
        <version>25.5.5.0.3</version>
        <type>jar</type>
    </dependency>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>wasm</artifactId>
        <version>25.5.5.0.3</version>
        <type>pom</type>
    </dependency>
    <dependency>
        <groupId>at.released.weh</groupId>
        <artifactId>bindings-graalvm255-wasip1-jvm</artifactId>
        <version>0.7.0</version>
    </dependency>
</dependencies>
```
    </TabItem>
</Tabs>

### Usage

The WASI example runs **helloworld_wasi.wasm**. The program exports `_start`, the entry point for a WASI command.

<Tabs>
    <TabItem value="kotlin" label="Kotlin" default>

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
    val wasi = GraalvmWasiPreview1Builder {
        host = embedderHost
    }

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

    </TabItem>

    <TabItem value="java" label="Java">

```java
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.PolyglotException;
import org.graalvm.polyglot.Source;

public class App {
    private static final String HELLO_WORLD_MODULE_NAME = "helloworld";

    public static void main(String[] args) throws Exception {
        new App().start();
    }

    public void start() throws Exception {
        // Prepare source
        var source = Source.newBuilder("wasm", App.class.getResource("helloworld_wasi.wasm"))
                .name(HELLO_WORLD_MODULE_NAME)
                .build();

        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().addPreopenedDirectory(".", "/data");
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, source);
        }
    }

    private void executeWasmCode(EmbedderHost embedderHost, Source wasmSource) {
        // Setup Polyglot Context
        try (var context = Context.newBuilder("wasm").build()) {
            // Compile the source, then create an instance with the WASI imports.
            var module = context.eval(wasmSource);
            var wasi = new GraalvmWasiPreview1Builder().setHost(embedderHost);
            var instance = wasi.instantiate(context, module);

            // Start the command through its exported entry point.
            instance.getMember("exports").invokeMember("_start");
        } catch (PolyglotException exit) {
            // A WASI command can finish by calling proc_exit instead of returning.
            if (!exit.isExit() || exit.getExitStatus() != 0) {
                throw exit;
            }
        }
    }
}
```

    </TabItem>
</Tabs>

### Memory selection

The binding uses the guest's first [linear memory](../Memory.md#how-wasi-preview-1-accesses-memory).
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
val wasi = GraalvmWasiPreview1Builder {
    host = embedderHost
    memorySource = MemorySource.NewMemory(spec)
}
val instance = wasi.instantiate(context, context.eval(source))
```

If another instance in the same context already exports a suitable memory,
pass it as [MemorySource.ExistingMemory](../Memory.md#wasi-binding-setup).

### GraalVM's Built-in WASI Preview 1 Functions

GraalWasm also ships a WASI Preview 1 implementation. To run the same example
with the built-in functions, enable `wasm.Builtins` and instantiate the module
directly. GraalWasm then handles WASI calls using the context's own settings.

```kotlin
val context = Context.newBuilder("wasm")
    .option("wasm.Builtins", "wasi_snapshot_preview1")
    .build()
try {
    context.use {
        val instance = context.eval(source).newInstance()
        instance.getMember("exports").invokeMember("_start")
    }
} catch (exit: PolyglotException) {
    if (!exit.isExit || exit.exitStatus != 0) {
        throw exit
    }
}
```

See the [GraalWasm options][graalvm-running-webassembly-embedded-in-java] for filesystem and other settings.

## Emscripten bindings integration

### Installation

Add these dependencies to your project.

<Tabs>
    <TabItem value="gradle" label="Gradle" default>

```kotlin
dependencies {
    implementation("at.released.weh:bindings-graalvm255-emscripten:0.7.0")
    implementation("org.graalvm.polyglot:polyglot:25.5.5.0.3")
    implementation("org.graalvm.polyglot:wasm:25.5.5.0.3")
}
```
    </TabItem>

    <TabItem value="maven" label="Maven">
```xml
<dependencies>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>polyglot</artifactId>
        <version>25.5.5.0.3</version>
        <type>jar</type>
    </dependency>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>wasm</artifactId>
        <version>25.5.5.0.3</version>
        <type>pom</type>
    </dependency>
    <dependency>
        <groupId>at.released.weh</groupId>
        <artifactId>bindings-graalvm255-emscripten-jvm</artifactId>
        <version>0.7.0</version>
    </dependency>
</dependencies>
```
    </TabItem>
</Tabs>

### Usage

This example runs [helloworld.wasm](../Emscripten#example). The installer supplies both
`env` and `wasi_snapshot_preview1` imports. Call `initMainThread()` before the first call to `main`.

<Tabs>
    <TabItem value="kotlin" label="Kotlin" default>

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
        val installer = GraalvmHostFunctionInstaller(context) {
            host = embedderHost
        }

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
    </TabItem>

    <TabItem value="java" label="Java">

```java
import at.released.weh.bindings.graalvm255.GraalvmHostFunctionInstaller;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;

public class App {
    private static final String HELLO_WORLD_MODULE_NAME = "helloworld";

    public static void main(String[] args) throws Exception {
        new App().start();
    }

    public void start() throws Exception {
        // Prepare source
        var source = Source.newBuilder("wasm", App.class.getResource("helloworld.wasm"))
                .name(HELLO_WORLD_MODULE_NAME)
                .build();

        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().setUnrestricted(true);
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, source);
        }
    }

    private void executeWasmCode(EmbedderHost embedderHost, Source wasmSource) {
        // Setup Polyglot Context
        try (var context = Context.newBuilder("wasm").build()) {
            // Set up the host functions for env and WASI.
            var installer = new GraalvmHostFunctionInstaller.Builder(context).setHost(embedderHost).build();

            // Compile the module and link its imports to the host functions.
            var module = context.eval(wasmSource);
            try (var environment = installer.instantiate(module)) {
                // Initialize the Emscripten runtime and run the guest's constructors before main.
                environment.getEmscriptenRuntime().initMainThread();

                // This example passes no command-line arguments, so argv is a null pointer.
                var main = environment.getInstance().getMember("exports").getMember("main");
                main.execute(/* argc */ 0, /* argv */ 0).asInt();
            }
        }
    }
}
```
    </TabItem>
</Tabs>

### Emscripten memory

The Emscripten runtime, `env` functions and WASI functions all use the guest's
first [linear memory](../Memory.md#emscripten). This also works when the guest
imports `env.memory` and never exports it. By default, the installer allocates
the memory with the limits specified by that import. If the guest defines its
own memory, GraalWasm allocates it during instantiation.

For a guest that imports memory, you can use [MemorySource.NewMemory(spec)](#memory-selection)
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

## Other samples

* [Kotlin examples with Gradle][samples/wasm-gradle/app-graalvm]
* [Java examples with Maven][samples/wasm-maven/graalvm-maven]

## Runtime optimizations

The examples also run in interpreter mode. For runtime compilation, you can
select a GraalVM JDK using a Gradle toolchain.

```kotlin
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
        vendor = JvmVendorSpec.GRAAL_VM
    }
}
```

For other JDKs, see [GraalVM runtime optimization support][graalvm-runtime-optimization-support].
If you run a program repeatedly, you can also [share an Engine across contexts][graalvm-managing-the-code-cache]
to reuse compiled code.

[GraalWasm]: https://www.graalvm.org/webassembly/docs/
[samples/wasm-gradle/app-graalvm]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle
[samples/wasm-maven/graalvm-maven]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-maven
[graalvm-running-webassembly-embedded-in-java]: https://www.graalvm.org/webassembly/docs/#options
[graalvm-runtime-optimization-support]: https://www.graalvm.org/latest/reference-manual/embed-languages/#runtime-optimization-support
[graalvm-managing-the-code-cache]: https://www.graalvm.org/latest/reference-manual/embed-languages/#managing-the-code-cache
