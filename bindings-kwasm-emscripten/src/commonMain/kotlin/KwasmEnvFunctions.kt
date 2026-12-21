/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.kwasm

import at.released.weh.bindings.kwasm.function.AbortJs
import at.released.weh.bindings.kwasm.function.AssertFail
import at.released.weh.bindings.kwasm.function.EmscriptenAsmConstAsyncOnMainThread
import at.released.weh.bindings.kwasm.function.EmscriptenAsmConstInt
import at.released.weh.bindings.kwasm.function.EmscriptenConsoleError
import at.released.weh.bindings.kwasm.function.EmscriptenDateNow
import at.released.weh.bindings.kwasm.function.EmscriptenGetNow
import at.released.weh.bindings.kwasm.function.EmscriptenGetNowIsMonotonic
import at.released.weh.bindings.kwasm.function.EmscriptenResizeHeap
import at.released.weh.bindings.kwasm.function.EmscriptenRuntimeKeepaliveClear
import at.released.weh.bindings.kwasm.function.Getentropy
import at.released.weh.bindings.kwasm.function.LocaltimeJs
import at.released.weh.bindings.kwasm.function.MmapJs
import at.released.weh.bindings.kwasm.function.MunmapJs
import at.released.weh.bindings.kwasm.function.SetitimerJs
import at.released.weh.bindings.kwasm.function.SyscallChmod
import at.released.weh.bindings.kwasm.function.SyscallFaccessat
import at.released.weh.bindings.kwasm.function.SyscallFchmod
import at.released.weh.bindings.kwasm.function.SyscallFchown32
import at.released.weh.bindings.kwasm.function.SyscallFcntl64
import at.released.weh.bindings.kwasm.function.SyscallFdatasync
import at.released.weh.bindings.kwasm.function.SyscallFstat64
import at.released.weh.bindings.kwasm.function.SyscallFtruncate64
import at.released.weh.bindings.kwasm.function.SyscallGetcwd
import at.released.weh.bindings.kwasm.function.SyscallLstat64
import at.released.weh.bindings.kwasm.function.SyscallMkdirat
import at.released.weh.bindings.kwasm.function.SyscallOpenat
import at.released.weh.bindings.kwasm.function.SyscallReadlinkat
import at.released.weh.bindings.kwasm.function.SyscallRmdir
import at.released.weh.bindings.kwasm.function.SyscallStat64
import at.released.weh.bindings.kwasm.function.SyscallUnlinkat
import at.released.weh.bindings.kwasm.function.SyscallUtimensat
import at.released.weh.bindings.kwasm.function.TzsetJs
import at.released.weh.bindings.kwasm.memory.KwasmMemoryProvider
import at.released.weh.emcripten.runtime.EmscriptenHostFunction
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.ABORT_JS
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.ASSERT_FAIL
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_ASM_CONST_ASYNC_ON_MAIN_THREAD
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_ASM_CONST_INT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_CONSOLE_ERROR
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_DATE_NOW
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_GET_NOW
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_GET_NOW_IS_MONOTONIC
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_RESIZE_HEAP
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.EMSCRIPTEN_RUNTIME_KEEPALIVE_CLEAR
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.GETENTROPY
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.LOCALTIME_JS
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.MMAP_JS
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.MUNMAP_JS
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SETITIMER_JS
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_CHMOD
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FACCESSAT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FCHMOD
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FCHOWN32
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FCNTL64
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FDATASYNC
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FSTAT64
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_FTRUNCATE64
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_GETCWD
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_LSTAT64
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_MKDIRAT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_OPENAT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_READLINKAT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_RMDIR
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_STAT64
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_UNLINKAT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.SYSCALL_UTIMENSAT
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.TZSET_JS
import at.released.weh.host.EmbedderHost
import io.heapy.kwasm.CallerAwareHostFunction

internal class KwasmEnvFunctions(
    private val host: EmbedderHost,
    private val memoryProvider: KwasmMemoryProvider,
) {
    @Suppress("CyclomaticComplexMethod")
    fun create(function: EmscriptenHostFunction): CallerAwareHostFunction? = when (function) {
        ABORT_JS -> AbortJs(host)
        ASSERT_FAIL -> AssertFail(host, memoryProvider)
        EMSCRIPTEN_ASM_CONST_ASYNC_ON_MAIN_THREAD -> EmscriptenAsmConstAsyncOnMainThread(host)
        EMSCRIPTEN_ASM_CONST_INT -> EmscriptenAsmConstInt(host)
        EMSCRIPTEN_CONSOLE_ERROR -> EmscriptenConsoleError(host, memoryProvider)
        EMSCRIPTEN_DATE_NOW -> EmscriptenDateNow(host)
        EMSCRIPTEN_GET_NOW -> EmscriptenGetNow(host)
        EMSCRIPTEN_GET_NOW_IS_MONOTONIC -> EmscriptenGetNowIsMonotonic(host)
        EMSCRIPTEN_RESIZE_HEAP -> EmscriptenResizeHeap(memoryProvider)
        EMSCRIPTEN_RUNTIME_KEEPALIVE_CLEAR -> EmscriptenRuntimeKeepaliveClear(host)
        GETENTROPY -> Getentropy(host, memoryProvider)
        LOCALTIME_JS -> LocaltimeJs(host, memoryProvider)
        MMAP_JS -> MmapJs(host)
        MUNMAP_JS -> MunmapJs(host)
        SETITIMER_JS -> SetitimerJs(host)
        SYSCALL_CHMOD -> SyscallChmod(host, memoryProvider)
        SYSCALL_FACCESSAT -> SyscallFaccessat(host, memoryProvider)
        SYSCALL_FCHMOD -> SyscallFchmod(host)
        SYSCALL_FCHOWN32 -> SyscallFchown32(host)
        SYSCALL_FCNTL64 -> SyscallFcntl64(host, memoryProvider)
        SYSCALL_FDATASYNC -> SyscallFdatasync(host)
        SYSCALL_FSTAT64 -> SyscallFstat64(host, memoryProvider)
        SYSCALL_FTRUNCATE64 -> SyscallFtruncate64(host)
        SYSCALL_GETCWD -> SyscallGetcwd(host, memoryProvider)
        SYSCALL_LSTAT64 -> SyscallLstat64(host, memoryProvider)
        SYSCALL_MKDIRAT -> SyscallMkdirat(host, memoryProvider)
        SYSCALL_OPENAT -> SyscallOpenat(host, memoryProvider)
        SYSCALL_READLINKAT -> SyscallReadlinkat(host, memoryProvider)
        SYSCALL_RMDIR -> SyscallRmdir(host, memoryProvider)
        SYSCALL_STAT64 -> SyscallStat64(host, memoryProvider)
        SYSCALL_UNLINKAT -> SyscallUnlinkat(host, memoryProvider)
        SYSCALL_UTIMENSAT -> SyscallUtimensat(host, memoryProvider)
        TZSET_JS -> TzsetJs(host, memoryProvider)
        // In particular, __handle_stack_overflow would re-enter the active Store.
        else -> null
    }
}
