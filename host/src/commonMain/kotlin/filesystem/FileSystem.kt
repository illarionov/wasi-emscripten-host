/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem

import arrow.core.Either
import at.released.weh.common.api.Logger
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.dsl.FileSystemCommonConfig
import at.released.weh.filesystem.dsl.FileSystemConfigBlock
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.dsl.StandardInputOutputConfigBlock
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.op.FileSystemOperation
import at.released.weh.filesystem.preopened.PreopenedDirectory

public fun <E : FileSystemEngineConfig> FileSystem(
    engine: FileSystemEngine<E>,
    block: FileSystemConfigBlock<E>.() -> Unit = {},
): FileSystem = FileSystem(engine, Logger, block)

internal fun <E : FileSystemEngineConfig> FileSystem(
    engine: FileSystemEngine<E>,
    logger: Logger,
    block: FileSystemConfigBlock<E>.() -> Unit,
): FileSystem {
    val config = FileSystemConfigBlock<E>().apply(block)
    val stdioConfig = StandardInputOutputConfigBlock().apply(config.stdioConfig)
    val commonConfig = object : FileSystemCommonConfig {
        override val logger: Logger = logger
        override val interceptors: List<FileSystemInterceptor> = config.interceptors
        override val stdioConfig: StandardInputOutputConfigBlock = stdioConfig
        override val unrestricted: Boolean = config.unrestricted
        override val currentWorkingDirectory: CurrentWorkingDirectoryConfig = config.currentWorkingDirectory
        override val preopenedDirectories: List<PreopenedDirectory> = config.preopenedDirectories
    }
    return engine.create(
        commonConfig = commonConfig,
        engineConfig = config.engineConfig,
    )
}

/**
 * A common interface for WebAssembly guests to access files, directories and standard streams.
 *
 * File system calls from WASI and Emscripten are translated into [operations][FileSystemOperation]
 * and dispatched through [execute]. Support for an operation can be checked with [isOperationSupported].
 *
 * Guest file descriptor numbers are local to a [FileSystem] instance. Each number
 * is mapped to an open file, directory or standard stream in that instance.
 *
 * While an operation is in progress, none of the descriptors it uses may be
 * closed or reassigned by another operation. This includes directory descriptors
 * used to resolve relative paths.
 *
 * If a descriptor number is reused too early, data may be written to the wrong
 * file or a path may be resolved outside the permitted directory.
 */
public interface FileSystem : AutoCloseable {
    public fun <I : Any, E : FileSystemOperationError, R : Any> execute(
        operation: FileSystemOperation<I, E, R>,
        input: I,
    ): Either<E, R>

    public fun isOperationSupported(operation: FileSystemOperation<*, *, *>): Boolean

    /**
     * All remaining descriptors managed by this file system are closed.
     * If [close] is called too early, resources may be released while still in use.
     *
     * Before [close] is called, all operations on this instance, including polls,
     * must be complete and all directory entry sequences must be closed.
     *
     * The file system must not be used during or after [close].
     */
    override fun close()
}
