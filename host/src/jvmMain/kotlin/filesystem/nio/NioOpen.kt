/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import arrow.core.Either
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.ext.fileModeAsFileAttributesIfSupported
import at.released.weh.filesystem.ext.filetype
import at.released.weh.filesystem.fdresource.NioDirectoryFdResource
import at.released.weh.filesystem.fdresource.NioFileFdResource
import at.released.weh.filesystem.fdresource.nio.nioOpenFile
import at.released.weh.filesystem.fdresource.nio.readBasicAttributes
import at.released.weh.filesystem.fdrights.FdRightsBlock.Companion.DIRECTORY_BASE_RIGHTS_BLOCK
import at.released.weh.filesystem.fdrights.getChildDirectoryRights
import at.released.weh.filesystem.fdrights.getChildFileRights
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.internal.op.checkOpenFlags
import at.released.weh.filesystem.internal.op.openFileFlagsWithFollowSymlinks
import at.released.weh.filesystem.model.BaseDirectory.DirectoryFd
import at.released.weh.filesystem.model.FdFlag
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FdflagsType
import at.released.weh.filesystem.model.FileDescriptor
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.opencreate.Open
import at.released.weh.filesystem.op.opencreate.OpenFileFlag
import at.released.weh.filesystem.op.opencreate.OpenFileFlags
import at.released.weh.filesystem.op.opencreate.OpenFileFlagsType
import at.released.weh.filesystem.path.real.nio.NioRealPath
import at.released.weh.filesystem.path.toOpenError
import java.nio.file.LinkOption
import java.nio.file.OpenOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.FileAttribute

internal class NioOpen(
    private val fsState: NioFileSystemState,
    private val maxZeroFillBytesPerOperation: Long,
) : FileSystemOperationHandler<Open, OpenError, FileDescriptor> {
    override fun invoke(input: Open): Either<OpenError, FileDescriptor> = either {
        val followSymlinks = input.openFlags and OpenFileFlag.O_NOFOLLOW != OpenFileFlag.O_NOFOLLOW
        val path: NioRealPath = fsState.pathResolver.resolve(
            input.path,
            input.baseDirectory,
            followSymlinks = followSymlinks,
        ).mapLeft { it.toOpenError() }.bind()

        val nativeFollowSymlinks = fsState.isRootAccessAllowed && followSymlinks
        val nativeFlags = openFileFlagsWithFollowSymlinks(input.openFlags, nativeFollowSymlinks)
        val openOptionsResult = getOpenOptions(nativeFlags, input.fdFlags)
        if (openOptionsResult.notImplementedFlags != 0U) {
            val unsupported = openOptionsResult.notImplementedFlags.toString(16)
            raise(InvalidArgument("Flags 0x$unsupported not implemented"))
        }
        val fileModeAttributes: Array<FileAttribute<*>> = input.mode?.let {
            path.nio.fileSystem.fileModeAsFileAttributesIfSupported(it)
        } ?: emptyArray()

        val isDirectoryRequested = input.path.isNioDirectoryRequest()
        checkOpenFlags(input.openFlags, input.rights, isDirectoryRequested).bind()

        val base = fsState.pathResolver.getBaseDirectory(input.baseDirectory).mapLeft { it.toOpenError() }.bind()
        val baseDirectoryRights = if (input.baseDirectory is DirectoryFd) base.rights else DIRECTORY_BASE_RIGHTS_BLOCK

        val attributes = path.nio.readBasicAttributes(nativeFollowSymlinks).getOrNull()
        if (fsState.pathResolver.isRestrictedRedirect(attributes)) {
            raise(TooManySymbolicLinks("Cannot open a reparse point"))
        }
        if (attributes?.isDirectory == true) {
            checkDirectoryOpenFlags(input.openFlags)
            return fsState.addResource {
                NioDirectoryFdResource(
                    realPath = fsState.descriptorPath(path),
                    virtualPath = input.path,
                    isPreopened = false,
                    isMappingRoot = base.isMappingRoot && path == base.path,
                    rights = baseDirectoryRights.getChildDirectoryRights(input.rights),
                    fileKey = attributes.fileKey(),
                    directoryCursor = fsState.directoryCursors.Slot(),
                ).right()
            }
        }

        if (isDirectoryRequested || input.openFlags and OpenFileFlag.O_DIRECTORY == OpenFileFlag.O_DIRECTORY) {
            if (attributes == null) raise(NoEntry("Path does not exist"))
            raise(NotDirectory("Path is not a directory"))
        }

        return fsState.addResource {
            nioOpenFile(path.nio, openOptionsResult.options, fileModeAttributes).map { channel ->
                val realPath = fsState.descriptorPath(path)
                // A new file has no attributes until the channel has been opened.
                val opened = attributes ?: realPath.nio.readBasicAttributes(followSymlinks = false).getOrNull()
                NioFileFdResource(
                    path = realPath,
                    channel = channel,
                    fdflags = input.fdFlags,
                    rights = baseDirectoryRights.getChildFileRights(input.rights),
                    fileType = opened?.filetype ?: Filetype.REGULAR_FILE,
                    fileKey = opened?.fileKey(),
                    maxZeroFillBytesPerOperation = maxZeroFillBytesPerOperation,
                )
            }
        }
    }
}

private fun Raise<OpenError>.checkDirectoryOpenFlags(@OpenFileFlagsType flags: OpenFileFlags) {
    val exclusiveCreate = OpenFileFlag.O_CREAT or OpenFileFlag.O_EXCL
    val writeFlags = OpenFileFlag.O_ACCMODE or OpenFileFlag.O_CREAT or OpenFileFlag.O_TRUNC
    if (flags and exclusiveCreate == exclusiveCreate) {
        raise(Exists("Directory already exists"))
    }
    if (flags and writeFlags != 0) {
        raise(PathIsDirectory("Cannot open a directory for writing or creation"))
    }
}

@Suppress("CyclomaticComplexMethod", "LOCAL_VARIABLE_EARLY_DECLARATION", "LongMethod")
private fun getOpenOptions(
    @OpenFileFlagsType flags: OpenFileFlags,
    @FdflagsType fdFlags: Fdflags,
): GetOpenOptionsResult {
    val options: MutableSet<OpenOption> = mutableSetOf()
    var ignoredFlags = 0U
    var notImplementedFlags = 0U

    when (val mode = flags and OpenFileFlag.O_ACCMODE) {
        OpenFileFlag.O_RDONLY -> options += StandardOpenOption.READ
        OpenFileFlag.O_WRONLY -> options += StandardOpenOption.WRITE
        OpenFileFlag.O_RDWR -> {
            options += StandardOpenOption.READ
            options += StandardOpenOption.WRITE
        }

        else -> error("Unexpected open mode: 0x${mode.toString(16)}")
    }

    if (fdFlags and FdFlag.FD_APPEND != 0) {
        // This flag is ignored. We do not use NIO's APPEND mode because it restricts writing to arbitrary
        // positions within the file, which is necessary for implementing the fd_write function in WASI.
        ignoredFlags += FdFlag.FD_APPEND.toUInt()
    }

    if (flags and OpenFileFlag.O_CREAT != 0) {
        options += if (flags and OpenFileFlag.O_EXCL != 0) {
            StandardOpenOption.CREATE_NEW
        } else {
            StandardOpenOption.CREATE
        }
        options += StandardOpenOption.WRITE
    }

    if (flags and OpenFileFlag.O_TRUNC != 0) {
        options += StandardOpenOption.TRUNCATE_EXISTING
    }

    if (fdFlags and FdFlag.FD_NONBLOCK != 0) {
        // Opening regular files and directories accepts NONBLOCK without changing how NIO performs I/O.
        ignoredFlags = ignoredFlags or FdFlag.FD_NONBLOCK.toUInt()
    }

    if (flags and OpenFileFlag.O_ASYNC != 0) {
        notImplementedFlags = notImplementedFlags or OpenFileFlag.O_ASYNC.toUInt()
    }

    if (fdFlags and (FdFlag.FD_DSYNC or FdFlag.FD_SYNC) != 0) {
        options += StandardOpenOption.SYNC
    }

    if (flags and OpenFileFlag.O_DIRECT != 0) {
        val directOption = nioDirectOpenOption
        if (directOption == null) {
            notImplementedFlags = notImplementedFlags or OpenFileFlag.O_DIRECT.toUInt()
        } else {
            options += directOption
        }
    }

    if (flags and OpenFileFlag.O_NOFOLLOW != 0) {
        options += LinkOption.NOFOLLOW_LINKS
    }
    if (flags and OpenFileFlag.O_NOATIME != 0) {
        ignoredFlags = ignoredFlags and OpenFileFlag.O_NOATIME.toUInt()
    }
    if (flags and OpenFileFlag.O_CLOEXEC != 0) {
        ignoredFlags = ignoredFlags and OpenFileFlag.O_CLOEXEC.toUInt()
    }

    if (flags and OpenFileFlag.O_PATH != 0) {
        notImplementedFlags = notImplementedFlags or OpenFileFlag.O_PATH.toUInt()
    }

    if (flags and OpenFileFlag.O_TMPFILE != 0) {
        ignoredFlags = ignoredFlags and OpenFileFlag.O_TMPFILE.toUInt()
        options += StandardOpenOption.DELETE_ON_CLOSE
    }

    return GetOpenOptionsResult(options, ignoredFlags, notImplementedFlags)
}

private class GetOpenOptionsResult(
    val options: Set<OpenOption>,
    val ignoredFlags: UInt,
    val notImplementedFlags: UInt,
)

// ExtendedOpenOption is available on desktop JVMs. Android has no equivalent NIO option.
private val nioDirectOpenOption: OpenOption? by lazy {
    try {
        Class.forName("com.sun.nio.file.ExtendedOpenOption").enumConstants
            ?.firstOrNull { (it as Enum<*>).name == "DIRECT" } as? OpenOption
    } catch (_: ClassNotFoundException) {
        null
    }
}
