/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.module.emscripten

import at.released.weh.bindings.chasm.ext.toChasmFunctionTypes
import at.released.weh.bindings.chasm.memory.ChasmMemoryProvider
import at.released.weh.bindings.chasm.module.emscripten.function.AbortJs
import at.released.weh.bindings.chasm.module.emscripten.function.AssertFail
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenAsmConstAsyncOnMainThread
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenAsmConstInt
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenConsoleError
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenDateNow
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenGetNow
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenGetNowIsMonotonic
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenResizeHeap
import at.released.weh.bindings.chasm.module.emscripten.function.EmscriptenRuntimeKeepaliveClear
import at.released.weh.bindings.chasm.module.emscripten.function.Getentropy
import at.released.weh.bindings.chasm.module.emscripten.function.HandleStackOverflow
import at.released.weh.bindings.chasm.module.emscripten.function.LocaltimeJs
import at.released.weh.bindings.chasm.module.emscripten.function.MmapJs
import at.released.weh.bindings.chasm.module.emscripten.function.MunmapJs
import at.released.weh.bindings.chasm.module.emscripten.function.NotImplementedEmscriptenFunction
import at.released.weh.bindings.chasm.module.emscripten.function.SetittimerJs
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallChmod
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFaccessat
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFchmod
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFchown32
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFcntl64
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFdatasync
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFstat64
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallFtruncate64
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallGetcwd
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallMkdirat
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallOpenat
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallReadlinkat
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallRmdir
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallUnlinkat
import at.released.weh.bindings.chasm.module.emscripten.function.SyscallUtimensat
import at.released.weh.bindings.chasm.module.emscripten.function.TzsetJs
import at.released.weh.bindings.chasm.module.emscripten.function.syscallLstat64
import at.released.weh.bindings.chasm.module.emscripten.function.syscallStat64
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
import at.released.weh.emcripten.runtime.EmscriptenHostFunction.HANDLE_STACK_OVERFLOW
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
import at.released.weh.emcripten.runtime.export.stack.EmscriptenStack
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.WasmModules.ENV_MODULE_NAME
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.embedding.shapes.Import as ChasmImport

@Suppress("LAMBDA_IS_NOT_LAST_PARAMETER")
internal fun createEmscriptenHostFunctions(
    store: Store,
    memoryProvider: ChasmMemoryProvider,
    host: EmbedderHost,
    emscriptenStackRef: () -> EmscriptenStack,
    moduleName: String = ENV_MODULE_NAME,
    requiredImports: List<ImportDefinition>? = null,
): List<ChasmImport> {
    val functions = requiredImports?.map { definition ->
        requireNotNull(EmscriptenHostFunction.byWasmName[definition.entityName]) {
            "Unsupported Emscripten import `${definition.moduleName}.${definition.entityName}`"
        }
    } ?: EmscriptenHostFunction.entries
    val functionTypes = functions.map(EmscriptenHostFunction::type).distinct().toChasmFunctionTypes()
    if (requiredImports != null) {
        for (index in requiredImports.indices) {
            val definition = requiredImports[index]
            val expected = functionTypes.getValue(functions[index].type)
            definition.requireFunctionType(expected)
        }
    }
    return functions.map { emscriptenFunc ->
        ChasmImport(
            moduleName = moduleName,
            entityName = emscriptenFunc.wasmName,
            value = function(
                store = store,
                type = functionTypes.getValue(emscriptenFunc.type),
                function = emscriptenFunc.createChasmHostFunction(host, memoryProvider, emscriptenStackRef),
            ),
        )
    }
}

private fun ImportDefinition.requireFunctionType(expected: FunctionType) {
    val actual = type as? ExternalType.Function
    require(actual?.functionType == expected) {
        "Emscripten import `$moduleName.$entityName` has type $type. Expected ${ExternalType.Function(expected)}"
    }
}

@Suppress("CyclomaticComplexMethod")
private fun EmscriptenHostFunction.createChasmHostFunction(
    host: EmbedderHost,
    memoryProvider: ChasmMemoryProvider,
    emscriptenStackRef: () -> EmscriptenStack,
): HostFunction = when (this) {
    ABORT_JS -> AbortJs(host)
    ASSERT_FAIL -> AssertFail(host, memoryProvider)
    EMSCRIPTEN_ASM_CONST_ASYNC_ON_MAIN_THREAD -> EmscriptenAsmConstAsyncOnMainThread(host)
    EMSCRIPTEN_ASM_CONST_INT -> EmscriptenAsmConstInt(host)
    EMSCRIPTEN_CONSOLE_ERROR -> EmscriptenConsoleError(host, memoryProvider)
    EMSCRIPTEN_DATE_NOW -> EmscriptenDateNow(host)
    EMSCRIPTEN_GET_NOW -> EmscriptenGetNow(host)
    EMSCRIPTEN_GET_NOW_IS_MONOTONIC -> EmscriptenGetNowIsMonotonic(host)
    EMSCRIPTEN_RESIZE_HEAP -> EmscriptenResizeHeap(host, memoryProvider)
    EMSCRIPTEN_RUNTIME_KEEPALIVE_CLEAR -> EmscriptenRuntimeKeepaliveClear(host)
    GETENTROPY -> Getentropy(host, memoryProvider)
    HANDLE_STACK_OVERFLOW -> HandleStackOverflow(host, emscriptenStackRef)
    LOCALTIME_JS -> LocaltimeJs(host, memoryProvider)
    MMAP_JS -> MmapJs(host)
    MUNMAP_JS -> MunmapJs(host)
    SETITIMER_JS -> SetittimerJs(host)
    SYSCALL_CHMOD -> SyscallChmod(host, memoryProvider)
    SYSCALL_FACCESSAT -> SyscallFaccessat(host, memoryProvider)
    SYSCALL_FCHMOD -> SyscallFchmod(host)
    SYSCALL_FCHOWN32 -> SyscallFchown32(host)
    SYSCALL_FCNTL64 -> SyscallFcntl64(host, memoryProvider)
    SYSCALL_FDATASYNC -> SyscallFdatasync(host)
    SYSCALL_FSTAT64 -> SyscallFstat64(host, memoryProvider)
    SYSCALL_FTRUNCATE64 -> SyscallFtruncate64(host)
    SYSCALL_GETCWD -> SyscallGetcwd(host, memoryProvider)
    SYSCALL_LSTAT64 -> syscallLstat64(host, memoryProvider)
    SYSCALL_MKDIRAT -> SyscallMkdirat(host, memoryProvider)
    SYSCALL_OPENAT -> SyscallOpenat(host, memoryProvider)
    SYSCALL_READLINKAT -> SyscallReadlinkat(host, memoryProvider)
    SYSCALL_RMDIR -> SyscallRmdir(host, memoryProvider)
    SYSCALL_STAT64 -> syscallStat64(host, memoryProvider)
    SYSCALL_UNLINKAT -> SyscallUnlinkat(host, memoryProvider)
    SYSCALL_UTIMENSAT -> SyscallUtimensat(host, memoryProvider)
    TZSET_JS -> TzsetJs(host, memoryProvider)
    else -> NotImplementedEmscriptenFunction(this)
}.function
