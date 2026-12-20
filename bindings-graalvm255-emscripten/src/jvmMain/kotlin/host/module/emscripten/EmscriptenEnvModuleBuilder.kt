/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255.host.module.emscripten

import at.released.weh.bindings.graalvm255.host.module.emscripten.function.AbortJs
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.AssertFail
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenAsmConstAsyncOnMainThread
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenAsmConstInt
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenConsoleError
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenDateNow
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenGetNow
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenGetNowIsMonotonic
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenInitMainThreadJs
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenResizeHeap
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenRuntimeKeepaliveClear
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.EmscriptenThreadMailboxAwait
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.FdDatasync
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.Getentropy
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.HandleStackOverflow
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.LocaltimeJs
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.MmapJs
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.MunapJs
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SetittimerJs
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallChmod
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallFaccessat
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallFchmod
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallFchown32
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallFcntl64
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallFstat64
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallFtruncate64
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallGetcwd
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallMkdirat
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallOpenat
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallReadlinkat
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallRmdir
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallStat64
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallUnlinkat
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.SyscallUtimensat
import at.released.weh.bindings.graalvm255.host.module.emscripten.function.TzsetJs
import at.released.weh.bindings.graalvm255.host.pthread.GraalvmPthreadManager
import at.released.weh.bindings.graalvm255.host.pthread.PthreadCreateJs
import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.emcripten.runtime.EmscriptenHostFunction
import at.released.weh.emcripten.runtime.export.stack.EmscriptenStack
import at.released.weh.emcripten.runtime.function.SyscallStatLstat64FunctionHandle
import at.released.weh.host.EmbedderHost
import org.graalvm.polyglot.proxy.ProxyExecutable

internal class EmscriptenEnvModuleBuilder(
    private val host: EmbedderHost,
    private val memory: GraalvmWasmHostMemoryAdapter,
    private val pthreadRef: () -> GraalvmPthreadManager,
    private val emscriptenStackRef: () -> EmscriptenStack,
) {
    fun build(): Map<String, ProxyExecutable> = EmscriptenHostFunction.entries.associate { function ->
        function.wasmName to createFunction(function)
    }

    @Suppress("CyclomaticComplexMethod")
    private fun createFunction(function: EmscriptenHostFunction): ProxyExecutable = when (function) {
        EmscriptenHostFunction.ABORT_JS -> AbortJs(host)
        EmscriptenHostFunction.ASSERT_FAIL -> AssertFail(host, memory)
        EmscriptenHostFunction.EMSCRIPTEN_ASM_CONST_INT -> EmscriptenAsmConstInt(host)
        EmscriptenHostFunction.EMSCRIPTEN_ASM_CONST_ASYNC_ON_MAIN_THREAD -> EmscriptenAsmConstAsyncOnMainThread(host)
        EmscriptenHostFunction.EMSCRIPTEN_DATE_NOW -> EmscriptenDateNow(host)
        EmscriptenHostFunction.EMSCRIPTEN_CONSOLE_ERROR -> EmscriptenConsoleError(host, memory)
        EmscriptenHostFunction.EMSCRIPTEN_GET_NOW -> EmscriptenGetNow(host)
        EmscriptenHostFunction.EMSCRIPTEN_GET_NOW_IS_MONOTONIC -> EmscriptenGetNowIsMonotonic(host)
        EmscriptenHostFunction.EMSCRIPTEN_RESIZE_HEAP -> EmscriptenResizeHeap(memory)
        EmscriptenHostFunction.EMSCRIPTEN_RUNTIME_KEEPALIVE_CLEAR -> EmscriptenRuntimeKeepaliveClear(host)
        EmscriptenHostFunction.GETENTROPY -> Getentropy(host, memory)
        EmscriptenHostFunction.HANDLE_STACK_OVERFLOW -> HandleStackOverflow(host, emscriptenStackRef)
        EmscriptenHostFunction.LOCALTIME_JS -> LocaltimeJs(host, memory)
        EmscriptenHostFunction.MMAP_JS -> MmapJs(host)
        EmscriptenHostFunction.MUNMAP_JS -> MunapJs(host)
        EmscriptenHostFunction.SETITIMER_JS -> SetittimerJs(host)
        EmscriptenHostFunction.SYSCALL_CHMOD -> SyscallChmod(host, memory)
        EmscriptenHostFunction.SYSCALL_FACCESSAT -> SyscallFaccessat(host, memory)
        EmscriptenHostFunction.SYSCALL_FCHMOD -> SyscallFchmod(host)
        EmscriptenHostFunction.SYSCALL_FCHOWN32 -> SyscallFchown32(host)
        EmscriptenHostFunction.SYSCALL_FCNTL64 -> SyscallFcntl64(host, memory)
        EmscriptenHostFunction.SYSCALL_FDATASYNC -> FdDatasync(host)
        EmscriptenHostFunction.SYSCALL_FSTAT64 -> SyscallFstat64(host, memory)
        EmscriptenHostFunction.SYSCALL_FTRUNCATE64 -> SyscallFtruncate64(host)
        EmscriptenHostFunction.SYSCALL_GETCWD -> SyscallGetcwd(host, memory)
        EmscriptenHostFunction.SYSCALL_MKDIRAT -> SyscallMkdirat(host, memory)
        EmscriptenHostFunction.SYSCALL_OPENAT -> SyscallOpenat(host, memory)
        EmscriptenHostFunction.SYSCALL_READLINKAT -> SyscallReadlinkat(host, memory)
        EmscriptenHostFunction.SYSCALL_RMDIR -> SyscallRmdir(host, memory)
        EmscriptenHostFunction.SYSCALL_STAT64 ->
            SyscallStat64(SyscallStatLstat64FunctionHandle.syscallStat64(host), memory)
        EmscriptenHostFunction.SYSCALL_LSTAT64 ->
            SyscallStat64(SyscallStatLstat64FunctionHandle.syscallLstat64(host), memory)
        EmscriptenHostFunction.SYSCALL_UNLINKAT -> SyscallUnlinkat(host, memory)
        EmscriptenHostFunction.SYSCALL_UTIMENSAT -> SyscallUtimensat(host, memory)
        EmscriptenHostFunction.TZSET_JS -> TzsetJs(host, memory)
        EmscriptenHostFunction.EMSCRIPTEN_INIT_MAIN_THREAD_JS -> EmscriptenInitMainThreadJs(pthreadRef)
        EmscriptenHostFunction.EMSCRIPTEN_THREAD_MAILBOX_AWAIT -> EmscriptenThreadMailboxAwait(host)
        EmscriptenHostFunction.PTHREAD_CREATE_JS -> PthreadCreateJs(pthreadRef)
        EmscriptenHostFunction.SYSCALL_IOCTL,
        EmscriptenHostFunction.SYSCALL_NEWFSTATAT,
        EmscriptenHostFunction.EMSCRIPTEN_THREAD_SET_STRONGREF,
        EmscriptenHostFunction.EMSCRIPTEN_UNWIND_TO_JS_EVENT_LOOP,
        EmscriptenHostFunction.EMSCRIPTEN_EXIT_WITH_LIVE_RUNTIME,
        EmscriptenHostFunction.EMSCRIPTEN_RECEIVE_ON_MAIN_THREAD_JS,
        EmscriptenHostFunction.EMSCRIPTEN_CHECK_BLOCKING_ALLOWED,
        EmscriptenHostFunction.EXIT,
        EmscriptenHostFunction.EMSCRIPTEN_THREAD_CLEANUP,
        EmscriptenHostFunction.EMSCRIPTEN_NOTIFY_MAILBOX_POSTMESSAGE,
        -> ProxyExecutable { error("Host function ${function.wasmName} is not implemented") }
    }
}
