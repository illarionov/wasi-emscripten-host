/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.function

import arrow.core.Either
import arrow.core.flatMap
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.IntFileDescriptor
import at.released.weh.filesystem.op.readdir.DirEntry
import at.released.weh.filesystem.op.readdir.DirEntrySequence
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.op.readdir.ReadDirFd.DirSequenceStartPosition
import at.released.weh.host.EmbedderHost
import at.released.weh.wasi.preview1.WasiPreview1HostFunction.FD_READDIR
import at.released.weh.wasi.preview1.ext.DIRENT_PACKED_SIZE
import at.released.weh.wasi.preview1.ext.wasiErrno
import at.released.weh.wasi.preview1.ext.writeDirent
import at.released.weh.wasi.preview1.type.Dircookie
import at.released.weh.wasi.preview1.type.DircookieType
import at.released.weh.wasi.preview1.type.Errno
import at.released.weh.wasi.preview1.type.Errno.INVAL
import at.released.weh.wasi.preview1.type.Errno.IO
import at.released.weh.wasi.preview1.type.Errno.SUCCESS
import at.released.weh.wasi.preview1.type.Size
import at.released.weh.wasi.preview1.type.SizeType
import at.released.weh.wasm.core.IntWasmPtr
import at.released.weh.wasm.core.WasmPtr
import at.released.weh.wasm.core.memory.Memory
import kotlinx.io.IOException

public class FdReaddirFunctionHandle(
    host: EmbedderHost,
) : WasiPreview1HostFunctionHandle(FD_READDIR, host) {
    public fun execute(
        memory: Memory,
        @IntFileDescriptor fd: FileDescriptor,
        @IntWasmPtr(Byte::class) bufAddr: WasmPtr,
        @SizeType bufLen: Size,
        @DircookieType cookie: Dircookie,
        @IntWasmPtr(Size::class) expectedSizeAddr: WasmPtr,
    ): Errno {
        val startPosition = if (cookie != 0L) {
            DirSequenceStartPosition.Cookie(cookie)
        } else {
            DirSequenceStartPosition.Start
        }

        return host.fileSystem.execute(ReadDirFd, ReadDirFd(fd, startPosition))
            .mapLeft(FileSystemOperationError::wasiErrno)
            .flatMap { closeableSequence: DirEntrySequence ->
                closeableSequence.use { sequence ->
                    packDirEntriesToMemory(sequence, memory, bufAddr, bufLen)
                }.onRight { bytesWritten ->
                    memory.writeI32(expectedSizeAddr, bytesWritten)
                }
            }.fold(
                ifLeft = { it },
                ifRight = { SUCCESS },
            )
    }

    internal companion object {
        internal fun packDirEntriesToMemory(
            sequence: Sequence<DirEntry>,
            memory: Memory,
            address: WasmPtr,
            maxSize: Int,
        ): Either<Errno, Int> = Either.catch {
            require(maxSize >= 0)
            var written = 0
            val entries = sequence.iterator()
            while (written < maxSize && entries.hasNext()) {
                val entry = entries.next()
                val name = try {
                    entry.name.encodeToByteArray(throwOnInvalidSequence = true)
                } catch (_: CharacterCodingException) {
                    // Custom file systems can supply strings with unpaired surrogates.
                    continue
                }
                val remaining = maxSize - written
                memory.writeDirent(address + written, entry, name.size, remaining)
                if (remaining <= DIRENT_PACKED_SIZE) {
                    return@catch maxSize
                }

                written += DIRENT_PACKED_SIZE
                val nameSize = name.size.coerceAtMost(maxSize - written)
                memory.write(address + written, name, size = nameSize)
                written += nameSize
            }
            written
        }.mapLeft { throwable ->
            if (throwable is IOException) IO else INVAL
        }
    }
}
