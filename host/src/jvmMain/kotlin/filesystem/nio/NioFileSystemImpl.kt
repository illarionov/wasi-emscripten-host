/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import at.released.weh.common.api.Logger
import at.released.weh.filesystem.FileSystem
import at.released.weh.filesystem.FileSystemInterceptor
import at.released.weh.filesystem.dsl.CurrentWorkingDirectoryConfig
import at.released.weh.filesystem.error.FileSystemOperationError
import at.released.weh.filesystem.internal.delegatefs.DelegateOperationsFileSystem
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.nio.op.RunWithChannelFd
import at.released.weh.filesystem.op.FileSystemOperation
import at.released.weh.filesystem.op.checkaccess.CheckAccess
import at.released.weh.filesystem.op.chmod.Chmod
import at.released.weh.filesystem.op.chmod.ChmodFd
import at.released.weh.filesystem.op.chown.Chown
import at.released.weh.filesystem.op.chown.ChownFd
import at.released.weh.filesystem.op.close.CloseFd
import at.released.weh.filesystem.op.cwd.GetCurrentWorkingDirectory
import at.released.weh.filesystem.op.fadvise.FadviseFd
import at.released.weh.filesystem.op.fallocate.FallocateFd
import at.released.weh.filesystem.op.fdattributes.FdAttributes
import at.released.weh.filesystem.op.fdrenumber.Fdrenumber
import at.released.weh.filesystem.op.hardlink.Hardlink
import at.released.weh.filesystem.op.lock.AddAdvisoryLockFd
import at.released.weh.filesystem.op.lock.RemoveAdvisoryLockFd
import at.released.weh.filesystem.op.mkdir.Mkdir
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.poll.Poll
import at.released.weh.filesystem.op.prestat.PrestatFd
import at.released.weh.filesystem.op.readdir.ReadDirFd
import at.released.weh.filesystem.op.readlink.ReadLink
import at.released.weh.filesystem.op.readwrite.ReadFd
import at.released.weh.filesystem.op.readwrite.WriteFd
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.op.seek.SeekFd
import at.released.weh.filesystem.op.setfdflags.SetFdFlags
import at.released.weh.filesystem.op.settimestamp.SetTimestamp
import at.released.weh.filesystem.op.settimestamp.SetTimestampFd
import at.released.weh.filesystem.op.stat.Stat
import at.released.weh.filesystem.op.stat.StatFd
import at.released.weh.filesystem.op.symlink.Symlink
import at.released.weh.filesystem.op.sync.SyncFd
import at.released.weh.filesystem.op.truncate.TruncateFd
import at.released.weh.filesystem.op.unlink.UnlinkDirectory
import at.released.weh.filesystem.op.unlink.UnlinkFile
import at.released.weh.filesystem.path.real.nio.NioPathConverter
import at.released.weh.filesystem.preopened.PreopenedDirectory
import at.released.weh.filesystem.stdio.StandardInputOutput
import kotlin.concurrent.withLock

internal class NioFileSystemImpl(
    config: NioFileSystemConfig,
    interceptors: List<FileSystemInterceptor>,
    logger: Logger,
    stdio: StandardInputOutput,
    isRootAccessAllowed: Boolean,
    currentWorkingDirectory: CurrentWorkingDirectoryConfig,
    preopenedDirectories: List<PreopenedDirectory>,
) : FileSystem {
    private val fsState = NioFileSystemState.create(
        stdio,
        isRootAccessAllowed,
        currentWorkingDirectory,
        preopenedDirectories,
        config.nioFileSystem,
    )
    private val operations: Map<FileSystemOperation<*, *, *>, FileSystemOperationHandler<*, *, *>> = mapOf(
        Open to NioOpen(fsState, config.maxZeroFillBytesPerOperation).withPathLock(),
        CloseFd to NioCloseFd(fsState),
        AddAdvisoryLockFd to NioAddAdvisoryLockFd(fsState),
        RemoveAdvisoryLockFd to NioRemoveAdvisoryLockFd(fsState),
        CheckAccess to NioCheckAccess(fsState.pathResolver),
        Chmod to NioChmod(fsState),
        ChmodFd to NioChmodFd(fsState).withPathLock(),
        Chown to NioChown(fsState),
        ChownFd to NioChownFd(fsState).withPathLock(),
        FadviseFd to NioFadviseFd(fsState),
        FallocateFd to NioFallocate(fsState),
        FdAttributes to NioFdAttributes(fsState),
        Fdrenumber to fsState.createFdrenumberHandler(logger),
        GetCurrentWorkingDirectory to NioGetCurrentWorkingDirectory(
            fsState.pathResolver,
            NioPathConverter(config.nioFileSystem),
        ),
        Hardlink to NioHardlink(fsState),
        Mkdir to NioMkdir(fsState),
        Poll to NioPoll(fsState, config.realtimeClock, config.monotonicClock),
        PrestatFd to NioPrestatFd(fsState),
        ReadFd to NioReadFd(fsState),
        ReadDirFd to NioReadDirFd(fsState).withPathLock(),
        ReadLink to NioReadLink(fsState),
        Rename to NioRename(fsState).withPathLock(),
        SeekFd to NioSeekFd(fsState),
        SetFdFlags to NioSetFdFlags(fsState),
        SetTimestamp to NioSetTimestamp(fsState),
        SetTimestampFd to NioSetTimestampFd(fsState).withPathLock(),
        Stat to NioStat(fsState),
        StatFd to NioStatFd(fsState).withPathLock(),
        Symlink to NioSymlink(fsState),
        SyncFd to NioSync(fsState),
        TruncateFd to NioTruncateFd(fsState),
        UnlinkFile to NioUnlinkFile(fsState).withPathLock(),
        UnlinkDirectory to NioUnlinkDirectory(fsState).withPathLock(),
        WriteFd to NioWriteFd(fsState),
        RunWithChannelFd to NioRunWithRawChannelFd<Any>(fsState),
    )
    private val fsAdapter = DelegateOperationsFileSystem(operations, interceptors)

    // Keep descriptor paths stable from lookup through use, including the updates after a move or deletion.
    private fun <I : Any, E : FileSystemOperationError, R : Any> FileSystemOperationHandler<I, E, R>.withPathLock():
            FileSystemOperationHandler<I, E, R> = FileSystemOperationHandler { input ->
        fsState.fdsLock.withLock { invoke(input) }
    }

    override fun close() {
        fsState.close()
    }

    override fun isOperationSupported(
        operation: FileSystemOperation<*, *, *>,
    ): Boolean = fsAdapter.isOperationSupported(operation)

    override fun <I : Any, E : FileSystemOperationError, R : Any> execute(
        operation: FileSystemOperation<I, E, R>,
        input: I,
    ): Either<E, R> = fsAdapter.execute(operation, input)
}
