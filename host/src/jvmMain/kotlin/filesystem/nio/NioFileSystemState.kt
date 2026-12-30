/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.fdresource.NioDirectoryFdResource
import at.released.weh.filesystem.fdresource.NioDirectoryOpener
import at.released.weh.filesystem.fdresource.NioFdResource
import at.released.weh.filesystem.internal.FileDescriptorTable
import at.released.weh.filesystem.internal.FileDescriptorTable.Companion.WASI_FIRST_PREOPEN_FD
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.internal.fdresource.StdioFileFdResource.Companion.toFileDescriptorMap
import at.released.weh.filesystem.internal.getDefaultPath
import at.released.weh.filesystem.model.BaseDirectory
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.op.Messages.fileDescriptorNotOpenMessage
import at.released.weh.filesystem.path.ResolvePathError
import at.released.weh.filesystem.path.real.nio.NioRealPath
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.preopened.PreopenedDirectory
import at.released.weh.filesystem.stdio.StandardInputOutput
import java.io.IOException
import java.nio.file.FileSystems
import java.util.concurrent.locks.Lock
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import java.nio.file.FileSystem as NioFileSystem

internal class NioFileSystemState private constructor(
    val isRootAccessAllowed: Boolean,
    preopenedDescriptors: Map<FileDescriptor, FdResource>,
    currentDirectoryFd: FileDescriptor,
    val javaFs: NioFileSystem = FileSystems.getDefault(),
) : AutoCloseable {
    val fdsLock: Lock = ReentrantLock()
    private val fileDescriptors: FileDescriptorTable<FdResource> = FileDescriptorTable(preopenedDescriptors)
    val pathResolver: JvmPathResolver = JvmPathResolver(javaFs, currentDirectoryFd, this)

    // Restricted mode already resolves symbolic links while walking the path.
    fun descriptorPath(path: NioRealPath): NioRealPath = if (isRootAccessAllowed) path.canonicalPath() else path

    fun addResource(
        factory: () -> Either<OpenError, NioFdResource>,
    ): Either<OpenError, FileDescriptor> = fdsLock.withLock {
        fileDescriptors.allocate { factory() }.map { it.first }
    }

    fun remove(
        @IntFileDescriptor fd: FileDescriptor,
    ): Either<BadFileDescriptor, FdResource> = fdsLock.withLock {
        return fileDescriptors.release(fd)
    }

    fun get(
        @IntFileDescriptor fd: FileDescriptor,
    ): FdResource? = fdsLock.withLock {
        fileDescriptors[fd]
    }

    // Rename and unlink scan only open descriptors. For small tables this is cheap and avoids maintaining
    // a separate path index on every open and close. Revisit this if workloads frequently rename or
    // delete files while keeping hundreds of descriptors open.
    /**
     * Updates open descriptors for the moved entry and its descendants. Descriptors for a replaced
     * target lose their path so metadata operations cannot use the file now at that name.
     */
    fun onRename(source: NioRealPath, target: NioRealPath) {
        for (resource in fileDescriptors) {
            val path = (resource as? NioFdResource)?.path ?: continue
            when {
                path.nio.startsWith(source.nio) -> resource.path = path.moveTo(source, target)
                path == target -> resource.path = null
            }
        }
    }

    fun onUnlink(path: NioRealPath) {
        for (resource in fileDescriptors) {
            if (resource is NioFdResource && resource.path == path) {
                resource.path = null
            }
        }
    }

    @Suppress("ReturnCount")
    fun renumber(
        @IntFileDescriptor fromFd: FileDescriptor,
        @IntFileDescriptor toFd: FileDescriptor,
    ): Either<BadFileDescriptor, Unit> {
        val toResource: FdResource?
        fdsLock.withLock {
            val fromResource = fileDescriptors[fromFd] ?: return BadFileDescriptor("Incorrect fromFd").left()
            if (fromFd == toFd) {
                return Unit.right()
            }
            toResource = fileDescriptors[toFd] ?: return BadFileDescriptor("Incorrect toFd").left()

            fileDescriptors.release(fromFd).onLeft { error("Unexpected error `$it`") }
            fileDescriptors.release(toFd).onLeft { error("Unexpected error `$it`") }
            fileDescriptors[toFd] = fromResource
        }
        toResource?.close()?.onLeft { /* ignore */ }
        return Unit.right()
    }

    inline fun <E : FileSystemOperationError, R : Any> executeWithResource(
        fd: FileDescriptor,
        crossinline block: (fdResource: FdResource) -> Either<E, R>,
    ): Either<E, R> {
        @Suppress("UNCHECKED_CAST")
        val resource: FdResource = get(fd) ?: return (BadFileDescriptor(fileDescriptorNotOpenMessage(fd)) as E).left()
        return block(resource)
    }

    inline fun <E : FileSystemOperationError, R : Any> executeWithPath(
        baseDirectory: BaseDirectory,
        path: VirtualPath,
        followSymlinks: Boolean,
        crossinline block: (path: Either<ResolvePathError, NioRealPath>, nativeFollowSymlinks: Boolean) -> Either<E, R>,
    ): Either<E, R> {
        // In restricted mode the resolver has already expanded all requested links.
        val resolved = pathResolver.resolve(path, baseDirectory, followSymlinks)
        return block(resolved, isRootAccessAllowed && followSymlinks)
    }

    override fun close() {
        val resources = fdsLock.withLock {
            fileDescriptors.drain()
        }
        for (resource in resources) {
            try {
                resource.close()
            } catch (@Suppress("TooGenericExceptionCaught", "SwallowedException") ex: Exception) {
                // close(${chan.path}) failed. Ignore.
            }
        }
    }

    companion object {
        @Throws(IOException::class)
        fun create(
            stdio: StandardInputOutput,
            isRootAccessAllowed: Boolean,
            currentWorkingDirectory: CurrentWorkingDirectoryConfig,
            preopenedDirectories: List<PreopenedDirectory>,
            javaFs: NioFileSystem = FileSystems.getDefault(),
        ): NioFileSystemState {
            val cwdPath = currentWorkingDirectory.getDefaultPath(isRootAccessAllowed)

            val preopened = NioDirectoryOpener(javaFs).preopen(cwdPath, preopenedDirectories)
                .getOrElse { openError ->
                    throw IOException("Can not preopen `${openError.directory}`: ${openError.error}")
                }

            val preopenedMap: MutableMap<FileDescriptor, FdResource> = stdio.toFileDescriptorMap().toMutableMap()
            preopened.preopenedDirectories.forEachIndexed { index, resource: FdResource ->
                preopenedMap[index + WASI_FIRST_PREOPEN_FD] = resource
            }

            val currentWorkingDirectoryFd = preopened.currentWorkingDirectory.fold(
                ifLeft = { -1 },
            ) { resource: NioDirectoryFdResource ->
                val fd = WASI_FIRST_PREOPEN_FD + preopened.preopenedDirectories.size
                preopenedMap[fd] = resource
                fd
            }

            return NioFileSystemState(isRootAccessAllowed, preopenedMap, currentWorkingDirectoryFd, javaFs)
        }
    }
}
