---
sidebar_label: 'GraalWasm'
sidebar_position: 4
description: 'Run WASI Preview 1 and Emscripten programs on the JVM with GraalWasm.'
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# GraalWasm Integration

[GraalWasm] runs WebAssembly code on the JVM. The binding supplies the functions
that a Wasm program calls to do things like print a message or open a file.

Choose the example that matches how you built your program.

- **[WASI Preview 1](#wasi-preview-1)** for a WASI command that exports `_start`.
- **[Emscripten](#emscripten)** for a program that needs the Emscripten runtime
  before you can call `main`. This binding also supplies WASI functions.

## Requirements

The examples use JDK 25 and GraalVM libraries **25.6.5.1**.
Keep Polyglot, GraalWasm and Truffle on the same exact version. Mixing versions
can cause a call to fail at runtime because a method has changed or moved.

The `255` in the binding name means **GraalWasm 25.5**. The bindings use
internal GraalWasm APIs to access memory. These APIs can change, so if you
switch to another major or minor release, check for a matching binding.

## WASI Preview 1

### Installation

<Tabs>
    <TabItem value="gradle" label="Gradle" default>

```kotlin
dependencies {
    implementation("at.released.weh:bindings-graalvm255-wasip1:0.7.0")
    implementation("org.graalvm.polyglot:polyglot:25.6.5.1")
    implementation("org.graalvm.polyglot:wasm:25.6.5.1")
}
```
    </TabItem>

    <TabItem value="maven" label="Maven">
```xml
<dependencies>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>polyglot</artifactId>
        <version>25.6.5.1</version>
        <type>jar</type>
    </dependency>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>wasm</artifactId>
        <version>25.6.5.1</version>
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

This example prints `hello, world!`. Place [helloworld_wasi.wasm][wasi-binary]
in your resources under the same package as `App`, so `getResource` can find it.

Your JVM application is the **host**. The Wasm program is the **guest**.
You pass an `EmbedderHost` to the binding to control which resources the guest
can use. Here the guest sees the host's current directory as `/data`.
You can omit the directory mapping if the program only prints a greeting.

There are three steps to running a command.

1. `context.eval(source)` loads the Wasm file and returns a **module**.
2. `wasi.instantiate(context, module)` creates an **instance** with its own
   state and connects the WASI functions the program asks for.
3. The instance's `exports` are the functions and data the guest makes available
   to you. Call `_start` there to run the command.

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
    // Keep the host open until the guest has finished.
    EmbedderHost {
        fileSystem {
            addPreopenedDirectory(".", "/data")
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Load the Wasm file from the application resources.
    val resource = App::class.java.getResource("helloworld_wasi.wasm")
    val source = Source.newBuilder("wasm", resource)
        .name(HELLO_WORLD_MODULE_NAME)
        .build()

    // Set up WASI Preview 1 with this application's host resources.
    val wasi = GraalvmWasiPreview1Builder(embedderHost)

    try {
        // Compile the source and instantiate it with WASI imports.
        Context.create("wasm").use { context ->
            val module = context.eval(source)
            val instance = wasi.instantiate(context, module)

            // Run the WASI command.
            instance.getMember("exports").invokeMember("_start")
        }
    } catch (exit: PolyglotException) {
        // Treat proc_exit(0) as success and propagate all other failures.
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
        // Load the Wasm file from the application resources.
        var resource = App.class.getResource("helloworld_wasi.wasm");
        var source = Source.newBuilder("wasm", resource)
                .name(HELLO_WORLD_MODULE_NAME)
                .build();

        // Make the current directory available to the guest as /data.
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().addPreopenedDirectory(".", "/data");
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, source);
        }
    }

    private void executeWasmCode(EmbedderHost embedderHost, Source wasmSource) {
        // Close the context before closing the host.
        try (var context = Context.newBuilder("wasm").build()) {
            // Compile the source and instantiate it with WASI imports.
            var module = context.eval(wasmSource);
            var wasi = new GraalvmWasiPreview1Builder(embedderHost);
            var instance = wasi.instantiate(context, module);

            // Run the WASI command.
            instance.getMember("exports").invokeMember("_start");
        } catch (PolyglotException exit) {
            // Treat proc_exit(0) as success and propagate all other failures.
            if (!exit.isExit() || exit.getExitStatus() != 0) {
                throw exit;
            }
        }
    }
}
```

    </TabItem>
</Tabs>

A command can return from `_start` or call `proc_exit`. GraalWasm reports
`proc_exit` as a `PolyglotException`, even when the exit code is zero.
That is why the example checks both `isExit` and the exit code.

See [WASI Preview 1](../WASIP1.md) for supported operations and limitations.

### Memory selection

**Most programs need no memory settings.** When a guest prints a message,
it passes WASI the address of the text in its [linear memory](../Memory.md).
The binding selects the memory exported as `memory`, falling back to memory 0.
The `memorySource` setting supplies an import. A guest can export a different
memory for WASI and Emscripten to use.

- If the guest **defines** memory, GraalWasm allocates it when you create the instance.
- If the guest **imports** memory, it asks the host to supply it. The binding reads
  the required size and limits from the module and allocates matching memory.

Set `memorySource` only for a guest that imports memory. For example, suppose
the guest asks for at least two pages and allows up to eight. To start with
four pages and leave room to grow to eight, use the following settings.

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

To reuse memory that another instance already exports, see the
[example with two modules](../Memory.md#wasi-binding-setup).

<details>
<summary>Using GraalWasm's built-in WASI implementation</summary>

GraalWasm also provides its own WASI functions. To try them with the same
`source`, enable `wasm.Builtins` and call `newInstance()` directly.
In this case GraalWasm takes its filesystem settings from the Polyglot context.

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

See [GraalWasm options][graalvm-running-webassembly-embedded-in-java] for details.

</details>

## Emscripten

### Installation

The Emscripten binding includes the WASI binding. You only need to add the
following dependencies.

<Tabs>
    <TabItem value="gradle" label="Gradle" default>

```kotlin
dependencies {
    implementation("at.released.weh:bindings-graalvm255-emscripten:0.7.0")
    implementation("org.graalvm.polyglot:polyglot:25.6.5.1")
    implementation("org.graalvm.polyglot:wasm:25.6.5.1")
}
```
    </TabItem>

    <TabItem value="maven" label="Maven">
```xml
<dependencies>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>polyglot</artifactId>
        <version>25.6.5.1</version>
        <type>jar</type>
    </dependency>
    <dependency>
        <groupId>org.graalvm.polyglot</groupId>
        <artifactId>wasm</artifactId>
        <version>25.6.5.1</version>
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

Place [helloworld.wasm][emscripten-binary] in your resources under the same
package as `App`. See the [Emscripten example](../Emscripten.md#example)
for the compiler settings.

`GraalvmHostFunctionInstaller` supplies functions from both `env` and
`wasi_snapshot_preview1`. Its `instantiate` method returns an **environment**
that gives you the Wasm instance and the Emscripten runtime.

The example allows unrestricted file access. Only use this setting with trusted programs.

Call `initMainThread()` once before `main`. It sets up the stack and runs
the program's constructors. Keep the environment open while the program runs,
then close it before the context and the host.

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
    // This example allows access to files outside preopened directories.
    EmbedderHost {
        fileSystem {
            unrestricted = true
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Load the Wasm file from the application resources.
    val resource = App::class.java.getResource("helloworld.wasm")
    val source = Source.newBuilder("wasm", resource)
        .name(HELLO_WORLD_MODULE_NAME)
        .build()

    // Set up the Polyglot context and the host functions for env and WASI.
    Context.create("wasm").use { context ->
        val installer = GraalvmHostFunctionInstaller(context, embedderHost)

        // Compile the module and link its imports to the host functions.
        val module = context.eval(source)
        installer.instantiate(module).use { environment ->
            // Initialize Emscripten and run the guest's constructors.
            environment.emscriptenRuntime.initMainThread()
            run(environment.instance)
        }
    }
}

private fun run(instance: Value) {
    // With no arguments, argc is zero and argv is null.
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
        // Load the Wasm file from the application resources.
        var resource = App.class.getResource("helloworld.wasm");
        var source = Source.newBuilder("wasm", resource)
                .name(HELLO_WORLD_MODULE_NAME)
                .build();

        // This example allows access to files outside preopened directories.
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().setUnrestricted(true);
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, source);
        }
    }

    private void executeWasmCode(EmbedderHost embedderHost, Source wasmSource) {
        // Close the context before closing the host.
        try (var context = Context.newBuilder("wasm").build()) {
            // Set up the host functions for env and WASI.
            var installer = new GraalvmHostFunctionInstaller.Builder(
                    context, embedderHost
            ).build();

            // Compile the module and link its imports to the host functions.
            var module = context.eval(wasmSource);
            try (var environment = installer.instantiate(module)) {
                // Initialize Emscripten and run the guest's constructors.
                environment.getEmscriptenRuntime().initMainThread();

                // With no arguments, argc is zero and argv is null.
                var main = environment.getInstance()
                        .getMember("exports")
                        .getMember("main");
                main.execute(/* argc */ 0, /* argv */ 0).asInt();
            }
        }
    }
}
```
    </TabItem>
</Tabs>

### Emscripten memory

Emscripten and WASI read and write the same bytes. If your program imports
`env.memory`, the installer supplies it automatically. The program can use
that memory without exporting it again.

To change the size of imported memory, pass
[`MemorySource.NewMemory(spec)`](#memory-selection) to `installer.instantiate`.
You can also reuse memory from another instance in the same context. Suppose
`provider` exports its memory as `buffer`. The two names can differ because
you pass the memory itself to the installer.

```kotlin
import at.released.weh.bindings.graalvm255.memory.MemorySource

val buffer = provider.getMember("exports").getMember("buffer")
val memorySource = MemorySource.ExistingMemory(buffer)
installer.instantiate(module, memorySource = memorySource).use { environment ->
    environment.emscriptenRuntime.initMainThread()
    run(environment.instance)
}
```

## Custom imports

An **import** is something the guest asks the host to provide by name.
For example, the following module asks for a function called `increment`
in a module called `app`. Your JVM application will supply that function.

```wat
(module
  (import "app" "increment" (func $increment (param i32) (result i32)))
  (memory 1)
  (func (export "next") (result i32)
    (call $increment (i32.const 8))))
```

Every call to `next` passes the same number, `8`. The two sides agree that
this number is the **address** of a 32-bit counter in the guest's memory.
The memory starts out filled with zeros. The host reads the counter, adds
one, writes it back and returns the new value. The first call returns `1`
and the second returns `2`.

Save the module as `counter.wat` and compile it with
`wat2wasm counter.wat -o counter.wasm`. Use the [WASI dependencies](#installation)
and run the example from the directory containing `counter.wasm`.

<Tabs>
    <TabItem value="kotlin" label="Kotlin" default>

```kotlin
import at.released.weh.bindings.graalvm255.GraalvmHostModule
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.proxy.ProxyExecutable
import java.io.File

fun main() {
    val app = GraalvmHostModule.create {
        function("increment") { memory ->
            // Create a callback for this instance's memory.
            ProxyExecutable { args ->
                // Read and update the counter each time the guest calls us.
                val address = args.single().asInt()
                val next = memory.readI32(address) + 1
                memory.writeI32(address, next)
                next
            }
        }
    }

    val source = Source.newBuilder("wasm", File("counter.wasm")).build()
    EmbedderHost {}.use { embedderHost ->
        val wasi = GraalvmWasiPreview1Builder(embedderHost) {
            imports("app", app)
        }
        Context.create("wasm").use { context ->
            val instance = wasi.instantiate(context, context.eval(source))
            val exports = instance.getMember("exports")
            println(exports.invokeMember("next").asInt()) // 1
            println(exports.invokeMember("next").asInt()) // 2
        }
    }
}
```

    </TabItem>
    <TabItem value="java" label="Java">

```java
import at.released.weh.bindings.graalvm255.GraalvmHostModule;
import at.released.weh.bindings.graalvm255.wasip1.GraalvmWasiPreview1Builder;
import at.released.weh.host.EmbedderHostBuilder;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import java.io.File;

public class Counter {
    public static void main(String[] args) throws Exception {
        var app = GraalvmHostModule.create(functions -> {
            functions.function("increment", memory -> arguments -> {
                // Read and update the counter each time the guest calls us.
                int address = arguments[0].asInt();
                int next = memory.readI32(address) + 1;
                memory.writeI32(address, next);
                return next;
            });
        });

        var source = Source.newBuilder("wasm", new File("counter.wasm"))
                .build();
        try (var embedderHost = new EmbedderHostBuilder().build();
             var context = Context.create("wasm")) {
            var wasi = new GraalvmWasiPreview1Builder(embedderHost)
                    .imports("app", app);
            var instance = wasi.instantiate(context, context.eval(source));
            var exports = instance.getMember("exports");
            System.out.println(exports.invokeMember("next").asInt()); // 1
            System.out.println(exports.invokeMember("next").asInt()); // 2
        }
    }
}
```

    </TabItem>
</Tabs>

The binding creates the callback once per instance that imports `app.increment`.
At that point GraalWasm may still be setting up the guest's memory.
Read and write memory inside the callback, when the guest calls the function.

If an Emscripten program imports `app.increment`, register `app` on the installer.

```kotlin
val installer = GraalvmHostFunctionInstaller(context, embedderHost) {
    imports("app", app)
}
```

<details>
<summary>Adding more functions or reusing an existing module</summary>

- Register each module name once and group its functions together. You can
  extend `env` and `wasi_snapshot_preview1`. If names overlap, the binding
  keeps its built-in functions and the guest's memory import.
- To supply a Polyglot `ProxyObject`, wrap it in `GraalvmHostModule(proxy)`.
- To use another instance's exports in the same context, pass
  `GraalvmHostModule(provider.getMember("exports"))`.
- Emscripten workers run in separate contexts. Use `GraalvmHostModule.create`
  as above so each worker can create its own callbacks.

</details>

## Sample projects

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
[wasi-binary]: https://github.com/illarionov/wasi-emscripten-host/blob/main/samples/wasm-gradle/app-graalvm-wasip1/src/main/resources/at/released/weh/sample/graalvm/gradle/app/helloworld_wasi.wasm
[emscripten-binary]: https://github.com/illarionov/wasi-emscripten-host/blob/main/samples/wasm-gradle/app-graalvm-emscripten/src/main/resources/at/released/weh/sample/graalvm/gradle/app/helloworld.wasm
[samples/wasm-gradle/app-graalvm]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle
[samples/wasm-maven/graalvm-maven]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-maven
[graalvm-running-webassembly-embedded-in-java]: https://www.graalvm.org/webassembly/docs/#options
[graalvm-runtime-optimization-support]: https://www.graalvm.org/latest/reference-manual/embed-languages/#runtime-optimization-support
[graalvm-managing-the-code-cache]: https://www.graalvm.org/latest/reference-manual/embed-languages/#managing-the-code-cache
