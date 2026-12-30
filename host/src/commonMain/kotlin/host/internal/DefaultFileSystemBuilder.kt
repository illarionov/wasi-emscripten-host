/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.host.internal

import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.FileSystemEngine
import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import at.released.weh.filesystem.lock.GlobalLockFileSystemInterceptor
import at.released.weh.filesystem.logging.LoggingFileSystemInterceptor
import at.released.weh.host.EmbedderHostBuilder
import at.released.weh.host.FileSystemSimpleConfigBlock

internal fun <E : FileSystemEngineConfig> EmbedderHostBuilder.thisOrCreateDefaultFileSystem(
    engine: FileSystemEngine<E>,
    fsLoggerTag: String,
    configureEngine: E.() -> Unit = {},
): FileSystem {
    val overridenFileSystem = this.fileSystem().fileSystem
    return if (overridenFileSystem != null) {
        // If the file system is overridden, we should not close it.
        NoCloseFileSystemDecorator(overridenFileSystem)
    } else {
        createDefaultFileSystem(engine, fsLoggerTag, configureEngine)
    }
}

private fun <E : FileSystemEngineConfig> EmbedderHostBuilder.createDefaultFileSystem(
    engine: FileSystemEngine<E>,
    fsLoggerTag: String,
    configureEngine: E.() -> Unit,
): FileSystem {
    val builder: EmbedderHostBuilder = this
    val fileSystemConfig: FileSystemSimpleConfigBlock = builder.fileSystem()
    val logger = builder.logger.withTag(fsLoggerTag)
    return FileSystem(engine, logger) {
        engine(configureEngine)
        addInterceptor(GlobalLockFileSystemInterceptor())
        addInterceptor(LoggingFileSystemInterceptor(logger))
        stdio {
            stdinProvider = builder.stdin
            stdoutProvider = builder.stdout
            stderrProvider = builder.stderr
        }
        unrestricted = fileSystemConfig.unrestricted
        currentWorkingDirectory = fileSystemConfig.currentWorkingDirectoryConfig
        preopened {
            addAll(fileSystemConfig.preopenedDirectories)
        }
    }
}

private class NoCloseFileSystemDecorator(
    val delegate: FileSystem,
) : FileSystem by delegate {
    // Do not close delegate
    override fun close(): Unit = Unit
}
