---
sidebar_label: 'WebAssembly memory'
sidebar_position: 4
description: 'Find out who creates memory for a WASI program and how to supply it in Chasm, Chicory and GraalWasm.'
---

import Tabs from '@theme/Tabs';
import TabItem from '@theme/TabItem';

# WebAssembly memory

Imagine running a tiny WASI program that prints `Hello`. The program has the text.
Your Kotlin application has access to the terminal. How does the text get from one to the other?

The program (the **guest**) puts the text in its memory and tells the environment
(the **host**) where to look. The binding connects the two. Its job is to make sure
that when WASI looks for the text, it sees the very bytes the program wrote.

For most WASI programs, **you can use the binding defaults**. The program defines
one memory and exports it as `memory`. If you have a `.wasm` file and want to check
whether yours does the same, [inspect the binary](#inspecting-a-wasm-binary).

## How WASI Preview 1 accesses memory

Picture a long row of bytes, numbered from zero. WebAssembly calls this **linear memory**.
A pointer is simply a position in that row. If the program puts `Hello` and a newline
at position 100, the greeting occupies six consecutive bytes.

| Byte offset | 100 | 101 | 102 | 103 | 104 | 105 |
| --- | --- | --- | --- | --- | --- | --- |
| Character | H | e | l | l | o | `\n` |

To print the greeting, the guest calls `fd_write`. It gives WASI the address of a
small record in memory. The record says “Start at byte 100 and read 6 bytes.”
WASI reads the text, writes it to standard output and leaves the number of bytes
written in a spot the guest reserved for the answer.

This is **unmanaged memory**. WebAssembly gives the guest room for its bytes.
The guest or its language runtime decides where a string begins, how long it lives
and when its space can be reused. A binding can read a buffer during a call.
Once the call returns, the guest may reuse those bytes for something else.

This guide assumes **one linear memory per guest**. WEH doesn't yet fully support
[multiple memories](https://github.com/WebAssembly/multi-memory/blob/main/proposals/multi-memory/Overview.md)
across its bindings. Whenever you see `memory[0]`, it means the guest's first and,
in our examples, only memory.

<details>
<summary>What if my language uses garbage collection?</summary>

A language runtime can manage objects inside linear memory and run its own garbage
collector there. From the binding's point of view, the memory is still a row of bytes.
The guest runtime takes care of keeping the buffer valid while WASI uses it.

[WasmGC](https://v8.dev/blog/wasm-gc-porting) also lets the WebAssembly engine manage
objects such as arrays and structures. The program accesses these objects through
references. A reference has no byte offset that `fd_write` can follow.

A guest can use both kinds of memory. For example, it can keep a greeting in a managed
string, encode it as UTF-8 in a temporary linear memory buffer, call `fd_write` and
then reuse the buffer. The binding still needs just the linear memory. The engine
can reclaim managed objects once they become unreachable.

</details>

<details>
<summary>See the complete Hello program in WebAssembly text format (WAT)</summary>

Save this as `hello.wat` and run `wat2wasm hello.wat -o hello.wasm` with
[WABT](https://github.com/WebAssembly/wabt). We'll change just the memory declaration
to try the other setup later.

```wat
(module
  (import "wasi_snapshot_preview1" "fd_write"
    (func $fd_write (param i32 i32 i32 i32) (result i32)))
  (memory (export "memory") 2 8)
  (data (i32.const 100) "Hello\0a")

  (func (export "_start")
    ;; Describe one buffer using two consecutive 32-bit integers.
    (i32.store (i32.const 16) (i32.const 100))  ;; Address of the text
    (i32.store (i32.const 20) (i32.const 6))    ;; Length in bytes

    (call $fd_write
      (i32.const 1)    ;; File descriptor for standard output
      (i32.const 16)   ;; Address of the first buffer descriptor
      (i32.const 1)    ;; Number of descriptors
      (i32.const 24))  ;; Where WASI writes the byte count
    drop))             ;; Ignore the error code for this example
```

The host starts at offset 16, reads the address and length, and follows the address to
the text at offset 100. If it writes all six bytes, it stores `6` at offset 24.
A program should check the error code returned by `fd_write` before reading that count.

</details>

## Who creates the memory?

Start with the guest. It can **define** a memory of its own or **import** a memory
that you supply. Either way, it can **export** that memory so another module can
find it by name. An export gives access to the same bytes without copying them.

### The guest defines its own memory

The greeting program asks the engine for its own **internal memory**. In the text
format of WebAssembly (WAT), a single line describes both the size and the export.

```wat
(memory (export "memory") 2 8)
```

When you create an instance of the program, the WebAssembly engine allocates its
memory. Each new instance gets a fresh one. The numbers are sizes in pages.
A standard page is 64 KiB, so the program starts with 2 pages (128 KiB) and can grow
to 8 pages (512 KiB).

The `(export "memory")` part lets other modules look up those bytes by the name
`memory`. Leave it out and the engine still allocates the memory. Whether WASI can
reach it then depends on [how the binding gets access](#wasi-binding-setup).

### The guest imports memory

Suppose you want to create the memory yourself. To use **external memory**, replace
the declaration in `hello.wat` with this line and compile it again.

```wat
(import "env" "memory" (memory 2 8))
```

This time, the engine expects you to supply the memory when creating the instance.
The guest looks in the module or namespace called `env` for an item called `memory`.
We'll write that as `env.memory`. These names come from the guest, so use the exact
names you find in your binary. You can create the memory in Kotlin or use one
exported by another module.

The numbers now describe what the guest will accept. The simplest choice is to
create a memory with the same limits. A memory that already has 4 pages and can
grow to 6 also fits. The guest needs at least 2 pages to start with and requires
a declared maximum of 8 pages or less. The engine checks these limits when linking
the guest to its imports.

The guest can also **re-export** the memory you gave it. Add this line after the
import to make it available through the guest as `memory`.

```wat
(export "memory" (memory 0))
```

Now a host function can reach the same six bytes through either the guest's export
or `env.memory`. This is why an export alone can't tell you who created the memory.

## Inspecting a Wasm binary

When someone hands you a compiled program, you can find out which setup it needs
with `wasm-objdump` from [WABT](https://github.com/WebAssembly/wabt).

```shell
wasm-objdump -x hello.wasm
```

**Start with `Import`.** In the version where we supply the memory, you will see
two imports. One is a function, the other is the memory you need to provide.
You can read its name and limits straight from the second line.

```text
Import[2]:
 - func[0] sig=0 <wasi_snapshot_preview1.fd_write> <- wasi_snapshot_preview1.fd_write
 - memory[0] pages: initial=2 max=8 <- env.memory
```

**If only the function is imported, look for `Memory`.** Here are the relevant
lines from the original version of the greeting program.

```text
Memory[1]:
 - memory[0] pages: initial=2 max=8
Export[2]:
 - memory[0] -> "memory"
```

The entry under `Memory` tells you the engine will allocate the memory for the guest.
**Check `Export` in either case** to see whether other modules can reach it by name.
Here the name is `memory`, just as in the [WASI Hello World sample][sample] in this repository.

## WASI binding setup

There are two sides to a WASI call. The guest imports the **function** `fd_write`.
The [WASI Preview 1 interface definition][witx] describes the WASI module as
importing **memory** so the function can read the guest's buffers. In the original greeting
program, WASI supplies the function and the guest supplies the memory.

Chasm and Chicory let a host function ask the calling instance for its memory.
GraalWasm links the WASI module to a named memory export. This difference matters
when the guest keeps its memory private or imports it from somewhere else.

Choose your runtime below. The snippets show what to change in the Kotlin integration
guides for the version of `hello.wasm` that imports `env.memory`. Keep the host setup
and the call to `_start` from the guide. Only the code that connects the modules changes.

<Tabs>
<TabItem value="chasm" label="Chasm" default>

For a guest that defines its own memory, use the [Chasm example](Integration/Chasm.md#usage)
as written. Chasm gives WASI access to memory 0 during each call, even without an export.

For our imported version, create the memory in the same `Store` as the guest. Add
it to the `wasiImports` from the guide when creating the instance. Here `wasmBinary`
holds the bytes of `hello.wasm`.

```kotlin
import io.github.charlietap.chasm.embedding.dsl.MemoryTypeBuilder
import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.shapes.Import

// Match the limits in the guest's memory import.
val memoryType = MemoryTypeBuilder().apply {
    limits {
        min = 2u
        max = 8u
    }
}.build()
val guestMemory = memory(store, memoryType)
val memoryImport = Import("env", "memory", guestMemory)

val module = module(wasmBinary).expect("Cannot decode hello.wasm")
val instance = instance(store, module, wasiImports + memoryImport)
    .expect("Cannot instantiate hello.wasm")
```

WASI now sees `guestMemory` as the caller's memory 0. You can leave
[`memoryProvider`](Integration/Chasm.md#memory-selection) unset. Setting that property
changes how host calls find memory. You still need `memoryImport` to give it to the guest.

</TabItem>
<TabItem value="chicory" label="Chicory">

For a guest that defines its own memory, follow the [Chicory example](Integration/Chicory.md#usage).
WASI reads the memory from `instance.memory()`, even if the guest doesn't export it.

For our imported version, create a Chicory memory and add it to `ImportValues`.
Keep `wasiImports` from the guide and load `hello.wasm` into `wasmBinary`.

```kotlin
import com.dylibso.chicory.runtime.ByteBufferMemory
import com.dylibso.chicory.runtime.ImportMemory
import com.dylibso.chicory.wasm.types.MemoryLimits

val guestMemory = ByteBufferMemory(MemoryLimits(2, 8))
val hostImports = ImportValues.builder()
    .withFunctions(wasiImports)
    .addMemory(ImportMemory("env", "memory", guestMemory))
    .build()

val instance = Instance.builder(Parser.parse(wasmBinary))
    .withImportValues(hostImports)
    .withStart(false)
    .build()
```

Chicory returns that same `guestMemory` from `instance.memory()`. The default
[WASI memory provider](Integration/Chicory.md#memory-selection) already knows how to use it.

</TabItem>
<TabItem value="graal" label="GraalWasm">

The [GraalWasm example](Integration/GraalVM.md#usage) expects the main module to
export `memory`. If you build the guest yourself, exporting its memory under this
name is the simplest setup. If it uses a different name, set
[`memorySource`](Integration/GraalVM.md#memory-selection) to match.

For our imported version, another module must supply `env.memory`. A tiny module
is enough. Save it as `env.wat` and run `wat2wasm env.wat -o env.wasm`.

```wat
(module
  (memory (export "memory") 2 8))
```

In the initialized context, load the provider under the name `env`. Tell WASI to
import its memory from there too. In this example `source` is the guest program.

```kotlin
import at.released.weh.bindings.graalvm241.memory.MemorySource
import java.io.File

val provider = Source.newBuilder("wasm", File("env.wasm")).name("env").build()
context.eval(provider)

GraalvmWasiPreview1Builder {
    host = embedderHost
    memorySource = MemorySource.ImportedMemory(moduleName = "env", memoryName = "memory")
}.build(context)

context.eval(source)
```

The engine allocates memory for `env`. Both the guest and WASI import it. If the
guest re-exports the memory as `memory`, WASI can also use the guest's export.

</TabItem>
</Tabs>

## Emscripten

An [Emscripten](Emscripten.md) program may call functions from both `env` and
`wasi_snapshot_preview1`. It can still define its own memory. Check the `Import`
section for an actual memory entry, especially if you built the program with
[`IMPORTED_MEMORY`](https://emscripten.org/docs/tools_reference/settings_reference.html#imported-memory).

There is one more moment when the host needs access to the guest's bytes. Before
`main` runs, the Emscripten environment may need to set up the stack. At that
point there is no calling guest from which to obtain the memory.

- [Chasm](Integration/Chasm.md#emscripten-memory) looks for an exported memory during
  initialization. If the guest imports memory and keeps it private, give the installer
  the same memory through `memoryProvider`.
- [Chicory](Integration/Chicory.md#emscripten-memory) gets the instance when you call
  `finalize(instance)` and can read its memory directly.
- [GraalWasm](Integration/GraalVM.md#emscripten-memory) can create and export memory
  in the Emscripten `env` module. If the guest imports it, point WASI at that same
  export. If the guest supplies the memory, both host modules can import it from the guest.

## Further reading

- [WebAssembly memory on MDN](https://developer.mozilla.org/en-US/docs/WebAssembly/Guides/Understanding_the_text_format#webassembly_memory) walks through sharing memory between WebAssembly and a host.
- [WebAssembly import matching](https://www.w3.org/TR/wasm-core-1/#import-matching) specifies how the runtime checks memory limits.

[witx]: https://github.com/WebAssembly/WASI/blob/fae981bae14809d91f9bc2d63852d461f331d161/preview1/witx/wasi_snapshot_preview1.witx#L11-L13
[sample]: https://github.com/illarionov/wasi-emscripten-host/tree/main/samples/wasm-gradle/app-chasm-wasip1/src/jvmMain/resources
