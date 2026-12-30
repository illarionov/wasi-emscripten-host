/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.internal.fdresource

import arrow.core.Either
import arrow.core.raise.either
import at.released.weh.common.api.Logger
import at.released.weh.filesystem.error.FdrenumberError
import at.released.weh.filesystem.internal.FileDescriptorTable
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.op.fdrenumber.Fdrenumber
import kotlinx.atomicfu.locks.ReentrantLock
import kotlinx.atomicfu.locks.withLock

/**
 * Renumbers a guest descriptor atomically and closes the displaced resource outside the table lock.
 * A close failure is logged because the guest can already use the new descriptor.
 */
internal class FdrenumberHandler(
    private val fileDescriptors: FileDescriptorTable<FdResource>,
    private val fdsLock: ReentrantLock,
    private val logger: Logger,
) : FileSystemOperationHandler<Fdrenumber, FdrenumberError, Unit> {
    override fun invoke(input: Fdrenumber): Either<FdrenumberError, Unit> = either {
        val displaced = fdsLock.withLock {
            fileDescriptors.renumber(input.fromFd, input.toFd)
        }.bind()
        displaced?.close()?.onLeft { error ->
            logger.w {
                "fd_renumber failed to close the previous resource at fd ${input.toFd}: " +
                    "${error.errno}: ${error.message}"
            }
        }
    }
}
