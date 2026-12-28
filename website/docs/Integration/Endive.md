---
sidebar_label: 'Endive'
sidebar_position: 2
description: 'Run WASI Preview 1 and Emscripten programs on the JVM with Endive.'
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# Endive Integration

[Endive] is a WebAssembly runtime for the JVM.
It started as a fork of Chicory. The bindings work independently, so an Endive application
only needs Endive and the WEH binding for its program.

Use the [WASI Preview 1](#wasi-preview-1) binding for a command that exports `_start`.
If the program needs Emscripten to initialize the stack and run constructors before
`main`, use the [Emscripten](#emscripten) binding. It includes WASI Preview 1.

## WASI Preview 1

### Installation

<Tabs>
<TabItem value="gradle" label="Gradle">

```kotlin
dependencies {
    implementation("at.released.weh:bindings-endive-wasip1:0.7.0")
    implementation("run.endive:runtime:1.3.1")
}
```

</TabItem>
<TabItem value="maven" label="Maven">

```xml
<dependencies>
    <dependency>
        <groupId>at.released.weh</groupId>
        <artifactId>bindings-endive-wasip1-jvm</artifactId>
        <version>0.7.0</version>
    </dependency>
    <dependency>
        <groupId>run.endive</groupId>
        <artifactId>runtime</artifactId>
        <version>1.3.1</version>
    </dependency>
</dependencies>
```

</TabItem>
</Tabs>

### Usage

Place [helloworld_wasi.wasm][wasi-binary]
in `src/main/resources`. You can also run the complete [Kotlin project][wasi-kotlin]
or [Java project][wasi-java].

The command prints a greeting. `EndiveWasiPreview1Builder` creates the functions
the guest can call to write to the host's standard output. We disable automatic
startup so we can handle the exit status when we call `_start` ourselves.
A program that calls `proc_exit(0)` has finished successfully.

The example also makes the host's working directory (`.`) available to the guest as `/data`.
You can omit `addPreopenedDirectory` if the program only prints a greeting.

<Tabs>
<TabItem value="kotlin" label="Kotlin">

```kotlin
import at.released.weh.bindings.endive.exception.ProcExitException
import at.released.weh.bindings.endive.wasip1.EndiveWasiPreview1Builder
import at.released.weh.host.EmbedderHost
import run.endive.runtime.HostFunction
import run.endive.runtime.ImportValues
import run.endive.runtime.Instance
import run.endive.wasm.Parser
import run.endive.wasm.WasmModule
import kotlin.system.exitProcess

fun main() {
    // Load WebAssembly binary
    val wasmModule = Thread.currentThread().contextClassLoader
        .getResourceAsStream("helloworld_wasi.wasm")
        .use(Parser::parse)

    // Create Host and run code
    EmbedderHost {
        fileSystem {
            addPreopenedDirectory(".", "/data")
        }
    }.use { executeCode(it, wasmModule) }
}

private fun executeCode(embedderHost: EmbedderHost, wasmModule: WasmModule) {
    // Prepare WASI host imports
    val wasiImports: List<HostFunction> = EndiveWasiPreview1Builder {
        host = embedderHost
    }.build()

    val hostImports = ImportValues.builder().withFunctions(wasiImports).build()

    // Instantiate the WebAssembly module
    val instance = Instance
        .builder(wasmModule)
        .withImportValues(hostImports)
        .withInitialize(true)
        .withStart(false)
        .build()

    // Execute code
    try {
        instance.export("_start").apply()
    } catch (pre: ProcExitException) {
        if (pre.exitCode != 0) {
            exitProcess(pre.exitCode)
        }
    }
}
```

</TabItem>
<TabItem value="java" label="Java">

```java
import at.released.weh.bindings.endive.exception.ProcExitException;
import at.released.weh.bindings.endive.wasip1.EndiveWasiPreview1Builder;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import run.endive.runtime.HostFunction;
import run.endive.runtime.ImportValues;
import run.endive.runtime.Instance;
import run.endive.wasm.Parser;
import run.endive.wasm.WasmModule;
import java.util.Collection;
import java.util.List;

public class App {
    public static void main(String[] args) throws Exception {
        // Load WebAssembly binary
        final WasmModule wasmModule;
        var loader = Thread.currentThread().getContextClassLoader();
        try (var str = loader.getResourceAsStream("helloworld_wasi.wasm")) {
            wasmModule = Parser.parse(str);
        }

        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().addPreopenedDirectory(".", "/data");

        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost, wasmModule);
        }
    }

    private static void executeWasmCode(
            EmbedderHost embedderHost,
            WasmModule wasmModule
    ) {
        // Prepare WASI host imports
        Collection<HostFunction> wasiImports = new EndiveWasiPreview1Builder()
                .setHost(embedderHost)
                .build();

        var hostImports = ImportValues.builder()
                .withFunctions(List.copyOf(wasiImports))
                .build();

        // Instantiate the WebAssembly module
        var instance = Instance.builder(wasmModule)
                .withImportValues(hostImports)
                .withInitialize(true)
                .withStart(false)
                .build();

        // Execute code
        try {
            instance.export("_start").apply();
        } catch (ProcExitException pre) {
            if (pre.getExitCode() != 0) {
                System.exit(pre.getExitCode());
            }
        }
    }
}
```

</TabItem>
</Tabs>

### Memory selection

WASI uses the memory exported as `memory`. Without that export it uses memory 0.
The guest can keep its memory private. If it imports memory, add it to `ImportValues`
as shown in [WebAssembly memory](../Memory.md#wasi-binding-setup).

To change how host functions access memory, set `memoryProvider` on
`EndiveWasiPreview1Builder`. The provider receives the calling instance and
returns a WEH `Memory` for that guest.

## Emscripten

### Installation

<Tabs>
<TabItem value="gradle" label="Gradle">

```kotlin
dependencies {
    implementation("at.released.weh:bindings-endive-emscripten:0.7.0")
    implementation("run.endive:runtime:1.3.1")
}
```

</TabItem>
<TabItem value="maven" label="Maven">

```xml
<dependencies>
    <dependency>
        <groupId>at.released.weh</groupId>
        <artifactId>bindings-endive-emscripten-jvm</artifactId>
        <version>0.7.0</version>
    </dependency>
    <dependency>
        <groupId>run.endive</groupId>
        <artifactId>runtime</artifactId>
        <version>1.3.1</version>
    </dependency>
</dependencies>
```

</TabItem>
</Tabs>

### Usage

Place [helloworld.wasm][emscripten-binary]
in `src/main/resources`. You can also run the complete [Kotlin project][emscripten-kotlin]
or [Java project][emscripten-java].

Emscripten needs two steps because some initialization code calls back into
the guest. First, give Endive the functions imported from `env` and
`wasi_snapshot_preview1`. Once the instance exists, `finalize(instance)`
connects the runtime to the guest's exports. Call `initMainThread()` once
before entering `main`.

The example enables unrestricted access to the host file system.
Use this setting only with trusted modules.

<Tabs>
<TabItem value="kotlin" label="Kotlin">

```kotlin
import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller
import at.released.weh.host.EmbedderHost
import run.endive.runtime.ImportValues
import run.endive.runtime.Instance
import run.endive.wasm.Parser

fun main() {
    // Create Host and run code
    EmbedderHost {
        fileSystem {
            unrestricted = true
        }
    }.use(::executeCode)
}

private fun executeCode(embedderHost: EmbedderHost) {
    // Prepare WASI and Emscripten host imports
    val installer = EndiveEmscriptenHostInstaller {
        host = embedderHost
    }

    val wasiFunctions = installer.setupWasiPreview1HostFunctions()
    val emscriptenFinalizer = installer.setupEmscriptenFunctions()

    val hostImports = ImportValues.builder()
        .withFunctions(emscriptenFinalizer.emscriptenFunctions + wasiFunctions)
        .build()

    // Load WebAssembly binary
    val wasmModule = Thread.currentThread().contextClassLoader
        .getResourceAsStream("helloworld.wasm")
        .use(Parser::parse)

    // Instantiate the WebAssembly module
    val instance = Instance
        .builder(wasmModule)
        .withImportValues(hostImports)
        .withInitialize(true)
        .withStart(false)
        .build()

    // Finalize initialization after module instantiation
    val emscriptenRuntime = emscriptenFinalizer.finalize(instance)

    // Initialize Emscripten runtime environment
    emscriptenRuntime.initMainThread()

    // Execute code
    instance.export("main").apply(
        /* argc */ 0,
        /* argv */ 0,
    )[0]
}
```

</TabItem>
<TabItem value="java" label="Java">

```java
import at.released.weh.bindings.endive.EndiveEmscriptenHostInstaller;
import at.released.weh.host.EmbedderHost;
import at.released.weh.host.EmbedderHostBuilder;
import run.endive.runtime.ImportFunction;
import run.endive.runtime.ImportValues;
import run.endive.runtime.Instance;
import run.endive.wasm.Parser;
import run.endive.wasm.WasmModule;
import java.util.ArrayList;

public class App {
    public static void main(String[] args) throws Exception {
        // Prepare Host
        var hostBuilder = new EmbedderHostBuilder();
        hostBuilder.fileSystem().setUnrestricted(true);
        try (var embedderHost = hostBuilder.build()) {
            executeWasmCode(embedderHost);
        }
    }

    private static void executeWasmCode(EmbedderHost embedderHost)
            throws Exception {
        // Prepare WASI and Emscripten host imports
        var installer = new EndiveEmscriptenHostInstaller.Builder()
                .setHost(embedderHost)
                .build();

        ArrayList<ImportFunction> hostFunctions =
                new ArrayList<>(installer.setupWasiPreview1HostFunctions());
        var emscriptenFinalizer = installer.setupEmscriptenFunctions();
        hostFunctions.addAll(emscriptenFinalizer.getEmscriptenFunctions());

        var hostImports = ImportValues.builder()
                .withFunctions(hostFunctions)
                .build();

        // Load WebAssembly binary
        final WasmModule wasmModule;
        var loader = Thread.currentThread().getContextClassLoader();
        try (var str = loader.getResourceAsStream("helloworld.wasm")) {
            wasmModule = Parser.parse(str);
        }

        // Instantiate the WebAssembly module
        var instance = Instance.builder(wasmModule)
                .withImportValues(hostImports)
                .withInitialize(true)
                .withStart(false)
                .build();

        // Finalize initialization after module instantiation
        var emscriptenRuntime = emscriptenFinalizer.finalize(instance);

        // Initialize Emscripten runtime environment
        emscriptenRuntime.initMainThread();

        // Execute code
        long exitCode = instance.export("main").apply(
                /* argc */ 0,
                /* argv */ 0
        )[0];
    }
}
```

</TabItem>
</Tabs>

### Emscripten memory

The installer uses the same memory provider for WASI and Emscripten.
If the program imports `env.memory`, supply that memory alongside the functions
in `ImportValues`. The default provider selects the memory exported as `memory`
or, if the export is absent, memory 0.
For a custom provider, set `memoryProvider` on `EndiveEmscriptenHostInstaller.Builder`.
Return an `EndiveMemoryAdapter` to support heap growth. With other `Memory`
implementations, `emscripten_resize_heap` returns 0 because the generic interface
only supports reading and writing.

[Endive]: https://github.com/bytecodealliance/endive
[wasi-binary]: https://github.com/illarionov/wasi-emscripten-host/blob/main/samples/wasm-gradle/app-endive-wasip1/src/main/resources/helloworld_wasi.wasm
[wasi-kotlin]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle/app-endive-wasip1
[wasi-java]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-maven/endive-wasip1-maven
[emscripten-binary]: https://github.com/illarionov/wasi-emscripten-host/blob/main/samples/wasm-gradle/app-endive-emscripten/src/main/resources/helloworld.wasm
[emscripten-kotlin]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle/app-endive-emscripten
[emscripten-java]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-maven/endive-emscripten-maven
