/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.graalvm255

import at.released.weh.bindings.graalvm255.exports.GraalvmDynamicMemoryExports
import at.released.weh.bindings.graalvm255.exports.GraalvmEmscriptenMainExports
import at.released.weh.bindings.graalvm255.exports.GraalvmEmscriptenPthreadExports
import at.released.weh.bindings.graalvm255.exports.GraalvmEmscriptenStackExports
import at.released.weh.bindings.graalvm255.exports.GraalvmIndirectFunctionProvider
import at.released.weh.bindings.graalvm255.host.GraalvmEmscriptenRuntime
import at.released.weh.bindings.graalvm255.host.pthread.GraalvmPthreadManager
import at.released.weh.bindings.graalvm255.host.pthread.ManagedThreadInitializer
import at.released.weh.bindings.graalvm255.host.pthread.threadfactory.GraalvmManagedThreadFactory
import at.released.weh.bindings.graalvm255.memory.GraalvmWasmHostMemoryAdapter
import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import at.released.weh.emcripten.runtime.export.IndirectFunctionTableIndex
import at.released.weh.emcripten.runtime.export.memory.DynamicMemory
import at.released.weh.emcripten.runtime.export.pthread.EmscriptenPthread
import at.released.weh.emcripten.runtime.export.pthread.EmscriptenPthreadInternal
import at.released.weh.emcripten.runtime.include.StructPthread
import at.released.weh.host.EmbedderHost
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Value
import java.util.concurrent.ThreadFactory

public class GraalvmEmscriptenEnvironment internal constructor(
    public val instance: Value,
    @InternalWasiEmscriptenHostApi public val memory: GraalvmWasmHostMemoryAdapter,
    private val envModuleName: String,
    private val wasiModuleName: String?,
    private val modules: Map<String, GraalvmHostModule>,
    private val host: EmbedderHost,
    private val parent: GraalvmEmscriptenEnvironment?,
) : AutoCloseable {
    private val logger = host.rootLogger.withTag("GraalvmEmscriptenEnvironment")
    private val exports = instance.getMember("exports")
    private val workerExports = ThreadLocal<Value>()

    init {
        parent?.workerExports?.set(exports)
    }

    // TODO: rewrite
    @InternalWasiEmscriptenHostApi
    @Volatile
    public var managedThreadInitializer: ManagedThreadInitializer = object : ManagedThreadInitializer {
        override fun initThreadLocalGraalvmAgent() {
            error("Not implemented")
        }

        override fun destroyThreadLocalGraalvmAgent() {
            error("Not implemented")
        }

        override fun initWorkerThread(@IntWasmPtr(StructPthread::class) threadPtr: WasmPtr) {
            error("Not implemented")
        }
    }
    private val lazyManagedThreadInitializer: ManagedThreadInitializer = object : ManagedThreadInitializer {
        override fun initThreadLocalGraalvmAgent() {
            managedThreadInitializer.initThreadLocalGraalvmAgent()
        }

        override fun destroyThreadLocalGraalvmAgent() {
            managedThreadInitializer.destroyThreadLocalGraalvmAgent()
        }

        override fun initWorkerThread(@IntWasmPtr(StructPthread::class) threadPtr: WasmPtr) {
            managedThreadInitializer.initWorkerThread(threadPtr)
        }
    }

    @InternalWasiEmscriptenHostApi
    public var externalManagedThreadStartRoutine: IndirectFunctionTableIndex = IndirectFunctionTableIndex(-1)

    private val mainBindings: Value
        get() = workerExports.get() ?: exports

    private val emscriptenMainExports = GraalvmEmscriptenMainExports(::mainBindings)
    private val stackExports = GraalvmEmscriptenStackExports(::mainBindings)
    private val pthreadExports = GraalvmEmscriptenPthreadExports(::mainBindings)
    private val dynamicMemoryExports = GraalvmDynamicMemoryExports(::mainBindings)
    private val indirectFunctionBindingProvider = GraalvmIndirectFunctionProvider(::mainBindings)
    private val dynamicMemory = DynamicMemory(dynamicMemoryExports)

    private val emscriptenPthread = EmscriptenPthread(pthreadExports, dynamicMemory, memory)
    private val emscriptenPthreadInternal = EmscriptenPthreadInternal(pthreadExports)

    @InternalWasiEmscriptenHostApi
    public val pthreadManager: GraalvmPthreadManager = GraalvmPthreadManager(
        emscriptenPthreadInternal = emscriptenPthreadInternal,
        emscriptenPthread = emscriptenPthread,
        dynamicMemory = dynamicMemory,
        memory = memory,
        indirectFunctionBindingProvider = indirectFunctionBindingProvider,
        managedThreadInitializer = lazyManagedThreadInitializer,
        externalManagedThreadStartRoutine = { externalManagedThreadStartRoutine },
        rootLogger = logger,
    )

    @InternalWasiEmscriptenHostApi
    public val managedThreadFactory: ThreadFactory = GraalvmManagedThreadFactory(
        emscriptenPthread = emscriptenPthread,
        emscriptenPthreadInternal = emscriptenPthreadInternal,
        pthreadManager = pthreadManager,
        managedThreadInitializer = lazyManagedThreadInitializer,
        rootLogger = host.rootLogger,
    )
    public val emscriptenRuntime: GraalvmEmscriptenRuntime = GraalvmEmscriptenRuntime(
        mainExports = emscriptenMainExports,
        stackExports = stackExports,
        emscriptenPthread = emscriptenPthread.takeIf { memory.isShared },
        emscriptenPthreadInternal = emscriptenPthreadInternal.takeIf { memory.isShared },
        memory = memory,
        rootLogger = host.rootLogger,
    )

    public fun getWorkerThreadInstaller(
        workerThreadContext: Context,
    ): GraalvmEmscriptenWorkerThreadInstaller = GraalvmEmscriptenWorkerThreadInstaller(
        parent = this,
        context = workerThreadContext,
        host = host,
        envModuleName = envModuleName,
        wasiModuleName = wasiModuleName,
        modules = modules,
    )

    /** Wait for workers before the caller closes the context that owns their shared memory. */
    override fun close() {
        if (parent == null) {
            pthreadManager.joinThreads()
        } else {
            parent.workerExports.remove()
        }
    }
}
