---
sidebar_label: 'kwasm'
sidebar_position: 5
description: 'Run WASI Preview 1 and single-threaded Emscripten guests with kwasm and WEH.'
---

# kwasm integration

[kwasm] is a [WebAssembly Core 3.0][compatibility] interpreter implemented in
common Kotlin. The same interpreter runs on the JVM and Kotlin/Native, so a
multiplatform application can keep its embedding code in `commonMain` without
packaging a separate native Wasm engine for each target.

kwasm runs the guest in a Kotlin coroutine and keeps its call stack on the
heap. This lets [host imports][imports] suspend execution while waiting for
data. For CPU-bound guests, the host can use [fuel][limits] to limit the
number of instructions per turn and resume execution with a fresh budget.

Both kwasm and the WEH bindings are experimental. Use trusted modules only.
See [runtime behavior and limitations](#runtime-behavior-and-limitations)
for details on blocking I/O, cancellation and snapshots.

## System requirements

The bindings target Java 17+ and Kotlin/Native (Linux x64 and Arm64, macOS Arm64, and iOS Arm64 devices and simulators).

kwasm supports WasmGC, SIMD, Memory64 and multiple memories. Both WEH bindings
use one wasm32 [linear memory](#memory-selection). The tested kwasm
revision lacks threads, shared memory, atomics and the Component Model.

## Installation

The WEH bindings are available from the project's [public Maven repository][project-maven].
Until kwasm publishes its first release, Gradle needs a local checkout of the
interpreter. The tested revision uses Kotlin 2.5.0 and requires a JDK 17
toolchain and the target platform SDK.

### Check out kwasm

From the directory containing your application's `settings.gradle.kts`, clone
kwasm and check out the [revision tested with WEH][revision]. The interpreter
API can change between commits.

```shell
git clone https://github.com/Heapy/kwasm.git kwasm
git -C kwasm checkout 9d5a622f102e49545f25cce081dcd0b5d6b820e0
```

### Configure Gradle

In `settings.gradle.kts`, add the WEH repository alongside Maven Central.
The `includeBuild` block tells Gradle to use the local `:core` project whenever
a binding requests `io.heapy.kwasm:kwasm-core`.

```kotlin
dependencyResolutionManagement {
    repositories {
        mavenCentral()
        maven("https://maven.pixnews.ru") {
            content { includeGroup("at.released.weh") }
        }
    }
}

includeBuild("kwasm") {
    dependencySubstitution {
        substitute(module("io.heapy.kwasm:kwasm-core")).using(project(":core"))
    }
}
```

You can also use the Maven archive attached to a [GitHub release][releases].
Unpack it and replace the WEH repository URL with the path to the directory
containing `at/released/weh`. For a local WEH publication, use `mavenLocal()`.
Keep `includeBuild` in either case.

If you publish Kotlin Multiplatform metadata, the common metadata compiler
may fail to resolve `OutOfMemoryError` in this kwasm revision. The
[WEH build][metadata] supplies the missing declaration for that task only.

## Usage

Use the [WASI Preview 1 binding](#wasi-preview-1) to run a WASI command with
your `EmbedderHost` configuration. It requires only kwasm's `:core` module.
The [Emscripten binding](#emscripten) includes the WASI binding and adds a
subset of `env` imports. Check the [integration status](#integration-status)
for unsupported functions.

Add the dependency for your chosen binding to `commonMain` in `build.gradle.kts`
as shown below. Both examples load a binary from JVM resources. Put the Kotlin
file in `src/jvmMain/kotlin` and the corresponding `.wasm` file in
`src/jvmMain/resources`. On Kotlin/Native, load the binary as a `ByteArray`
using your platform's file or resource API and pass it to `executeCode`.

### WASI Preview 1

```kotlin
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("at.released.weh:bindings-kwasm-wasip1:0.7.0")
    }
}
```

The [WASI example][wasi-sample] runs `helloworld_wasi.wasm`. The guest can
access the host's working directory as `/data`. You can omit that mapping if
your program only prints a greeting.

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
    val resource = Thread.currentThread().contextClassLoader
        .getResource("helloworld_wasi.wasm")
    val wasmBinary = checkNotNull(resource).readBytes()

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

`KwasmWasiPreview1Builder.install` scans the decoded module for function imports
under `wasi_snapshot_preview1`. It skips names already defined on the linker,
so you can override individual calls by registering them before `install`.
For a different import namespace, pass `moduleName` to `install`.

If you switch from kwasm's WASI module to WEH, replace its import registration
with `KwasmWasiPreview1Builder.install` and omit `wasi.attach(instance)`.
WEH accesses the calling instance's memory directly.

kwasm leaves the start section pending after `instantiate`. Call `runStart()`
before `invoke("_start")`. WEH translates `proc_exit` into `ProcExitException`,
so the example handles it around both calls.

### Emscripten

```kotlin
kotlin {
    sourceSets.commonMain.dependencies {
        implementation("at.released.weh:bindings-kwasm-emscripten:0.7.0")
    }
}
```

The [Emscripten example][emscripten-sample] runs `helloworld.wasm`. It grants
unrestricted file access. Only use this configuration for trusted guests.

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
    val resource = Thread.currentThread().contextClassLoader
        .getResource("helloworld.wasm")
    val wasmBinary = checkNotNull(resource).readBytes()

    // Create the host and run the code.
    EmbedderHost {
        fileSystem {
            // Only trusted modules should have unrestricted file access.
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
        Value.I32(0), // argv is null when there are no arguments.
    )
    val exitCode = instance.invoke("main", arguments).single().asI32()
    check(exitCode == 0) { "main returned $exitCode" }
}
```

The installer needs the instance to look up its exports. After `finalize`,
call the suspending `initMainThread()` once. It initializes the stack when
the relevant exports exist, runs `__wasm_call_ctors` and checks the stack
cookies. Make these calls while the store is idle.

## Runtime behavior and limitations

### Memory selection

For a module that defines its own memory, kwasm creates that memory during
instantiation. WEH uses the memory exported as `memory`. If the module omits
that export, WEH accesses memory 0 directly on the calling instance.

If the guest imports `env.memory`, create it before instantiation and add it
to the same linker. For example, a declaration with a minimum of two pages
and a maximum of eight can use the following setup.

```kotlin
import io.heapy.kwasm.MemoryInstance
import io.heapy.kwasm.binary.Limits
import io.heapy.kwasm.binary.MemoryType

val memory = MemoryInstance(MemoryType(Limits(2u, 8u)))
linker.defineMemory("env", "memory", memory)
```

Use the names and limits declared by your guest. [WebAssembly memory](../Memory.md)
explains how to find them. The selected memory must use wasm32 addresses.

#### Scatter-gather I/O

WEH can read directly into the guest's buffers and write directly from them,
avoiding intermediate copies. Both bindings use this optimization automatically.

In the [tested kwasm revision][revision], the optimization is available for
linear memories up to 256 MiB. This limit applies to the **current size of
linear memory**, regardless of the declared maximum or the size of an
individual transfer. Once memory exceeds 256 MiB, reads and writes continue
to work, but WEH copies the data through intermediate buffers.

### Suspension and cancellation

**A suspending call to `Instance.invoke` can still block the calling thread.**
Run guests that perform blocking I/O on a suitable dispatcher, such as
`Dispatchers.IO` on the JVM. Both WEH bindings use the same synchronous
WASI operations. With kwasm's own `:wasi` module, blocking behavior depends
on the operation and platform.

- **Disk I/O.** WEH opens, reads, writes and flushes files on the thread
  running the guest. On the JVM, kwasm's `JvmFileSystem` dispatches these
  operations to `Dispatchers.IO`. On Kotlin/Native, both implementations
  can block the guest's thread.
- **Timers.** When `poll_oneoff` waits only for timers, WEH blocks the thread
  until the wait ends. kwasm uses a cancellable coroutine delay.
- **Descriptor readiness.** WEH can block in `poll_oneoff` until a descriptor
  is ready or a timeout expires. This also applies to guest calls to `select`
  or `poll` that use `poll_oneoff`. kwasm's own WASI module has limited
  support for this use case.

For example, suppose a guest calls `poll_oneoff` to wait up to five seconds
for input on several descriptors, including stdin. kwasm returns a readiness
event or an error for each descriptor without waiting for input. It reports
the timer only if it expires while kwasm checks the descriptors. Because
kwasm can report stdin as readable even when no data is available, a
subsequent `fd_read` can block beyond the five-second timeout.

Cancelling the invoking coroutine or calling `store.cancel()` wakes cancellable
suspensions and stops guest code at an interpreter checkpoint. Neither WASI
implementation guarantees that cancellation will interrupt a disk operation
in progress. A coroutine timeout can expire while a WEH read is still waiting
for input, and a write can complete after cancellation.

Keep the `Store` and `EmbedderHost` alive until the invocation finishes.
Cancelling an active invocation invalidates the store. Start the next one
with a fresh store and instance.

### Snapshots

kwasm's [snapshot module][snapshots] can capture a suspended guest's memory,
stacks, tables and globals.

**WEH does not currently support saving and restoring a running WASI or
Emscripten application.** The bindings do not save open files, stream positions
or pending I/O.

kwasm's own [WASI snapshot support][wasi-snapshots] preserves descriptor state,
including file offsets and rights. The application must implement
`SnapshotHooks` and `WasiSnapshotResourceHooks` to reconnect files and streams
on restore. A pending operation may run again, so the host must handle retries
without duplicating side effects such as appending the same data twice.

### File systems and descriptor rights {#wasi-preview-1-in-kwasm-and-weh}

Both [kwasm's WASI module][kwasm-wasi] and WEH let you expose directories
from the host file system on the JVM and Kotlin/Native. In either case,
changes the guest makes to files in those directories are visible to the host.

- **In-memory files.** kwasm also offers `InMemoryFileSystem`. You can use
  it for a temporary workspace without creating files on disk.
- **Symbolic links.** On the JVM, both implementations can follow links
  within a preopened directory. On Kotlin/Native, WEH can follow those links
  [with some platform limitations](../WASIP1.md#implementation-specifics).
  kwasm's `NativeFileSystem` lets the guest create and inspect links, but
  opening a file through a link fails even if the target is in the same directory.
- **Descriptor rights.** kwasm allows `fd_fdstat_set_rights` to reduce rights
  and returns `NOTCAPABLE` for attempts to add them. WEH returns `NOTSUP`.

### Integration status

The WEH binding passes the full [WASI Preview 1 testsuite][official] on the
JVM and Linux x64 with [kwasm 9d5a622][revision]. The usual
[WEH limitations](../WASIP1.md) apply, including limited socket support.

[Emscripten support](../Emscripten.md) is partial and single-threaded.
Memory mapping and interval timers return errors. Inline JavaScript is
never executed. The binding leaves the following imports unresolved.

- `__handle_stack_overflow` requires a callback into the guest to read stack
  limits, which kwasm disallows while the same store is executing.
- Thread and mailbox functions, JavaScript event loop functions, `exit`,
  `__syscall_ioctl` and `__syscall_newfstatat` are also unavailable.

#### WASI testsuite coverage

[kwasm's CI][tck] runs the suite on the JVM, Linux x64 and Arm64, macOS Arm64
and the iOS Arm64 simulator. **The suite uses only the in-memory file system**
on every platform. It does not cover `JvmFileSystem` or `NativeFileSystem`.
If your application exposes host directories, behavior in production can
differ substantially, especially when the guest follows symbolic links.

WEH runs the suite on every target available to the build host. Its CI uses
Linux, macOS and Windows. Each test uses a temporary directory on the host
file system. Results can vary considerably across operating systems and even
between file systems on the same OS, particularly for symbolic and hard links.

[kwasm][kwasm-suite] and [WEH][weh-suite] also use different revisions of the
suite. The test names match, but most of the compiled binaries differ.

[kwasm]: https://github.com/Heapy/kwasm
[compatibility]: https://github.com/Heapy/kwasm/tree/9d5a622f102e49545f25cce081dcd0b5d6b820e0#compatibility
[imports]: https://github.com/Heapy/kwasm/tree/9d5a622f102e49545f25cce081dcd0b5d6b820e0#suspendable-host-imports
[snapshots]: https://github.com/Heapy/kwasm/tree/9d5a622f102e49545f25cce081dcd0b5d6b820e0#snapshots
[limits]: https://github.com/Heapy/kwasm/tree/9d5a622f102e49545f25cce081dcd0b5d6b820e0#store-limits-and-lifecycle
[revision]: https://github.com/Heapy/kwasm/tree/9d5a622f102e49545f25cce081dcd0b5d6b820e0
[project-maven]: https://maven.pixnews.ru/
[releases]: https://github.com/illarionov/wasi-emscripten-host/releases
[wasi-sample]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle/app-kwasm-wasip1
[emscripten-sample]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle/app-kwasm-emscripten
[metadata]: https://github.com/illarionov/wasi-emscripten-host/tree/main/build-logic/kwasm
[official]: https://github.com/WebAssembly/wasi-testsuite/tree/de056c60895ff589996da758c91200cda41feebe
[wasi-snapshots]: https://github.com/Heapy/kwasm/blob/9d5a622f102e49545f25cce081dcd0b5d6b820e0/wasm-wasi/README.md
[kwasm-wasi]: https://github.com/Heapy/kwasm/tree/9d5a622f102e49545f25cce081dcd0b5d6b820e0#wasi-preview-1
[tck]: https://github.com/Heapy/kwasm/blob/9d5a622f102e49545f25cce081dcd0b5d6b820e0/wasm-tck/README.md#official-wasi-preview-1-testsuite
[kwasm-suite]: https://github.com/WebAssembly/wasi-testsuite/tree/caf3b66fa3457cc17156864d971387a7e9f5933b
[weh-suite]: https://github.com/WebAssembly/wasi-testsuite/tree/de056c60895ff589996da758c91200cda41feebe/tests
