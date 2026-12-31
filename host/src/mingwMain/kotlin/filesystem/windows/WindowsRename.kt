/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.windows

import arrow.core.Either
import arrow.core.getOrElse
import arrow.core.raise.Raise
import arrow.core.raise.either
import arrow.core.raise.ensure
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.CrossDeviceLink
import at.released.weh.filesystem.error.DirectoryNotEmpty
import at.released.weh.filesystem.error.DiskQuota
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.Interrupted
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.Mfile
import at.released.weh.filesystem.error.Mlink
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.Nfile
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NoSpace
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.Nxio
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.ReadOnlyFileSystem
import at.released.weh.filesystem.error.RenameError
import at.released.weh.filesystem.error.StatError
import at.released.weh.filesystem.error.TextFileBusy
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.internal.delegatefs.FileSystemOperationHandler
import at.released.weh.filesystem.op.rename.Rename
import at.released.weh.filesystem.windows.nativefunc.open.AttributeDesiredAccess.READ_WRITE_DELETE
import at.released.weh.filesystem.windows.win32api.close
import at.released.weh.filesystem.windows.win32api.createfile.NtCreateFileResult
import at.released.weh.filesystem.windows.win32api.createfile.NtPath
import at.released.weh.filesystem.windows.win32api.createfile.toOpenError
import at.released.weh.filesystem.windows.win32api.createfile.windowsNtCreateFile
import at.released.weh.filesystem.windows.win32api.errorcode.Win32ErrorCode
import at.released.weh.filesystem.windows.win32api.fileinfo.FileAttributeTagInfo
import at.released.weh.filesystem.windows.win32api.fileinfo.getFileAttributeTagInfo
import at.released.weh.filesystem.windows.win32api.fileinfo.getFileIdInfo
import at.released.weh.filesystem.windows.win32api.fileinfo.isDirectoryEmpty
import at.released.weh.filesystem.windows.win32api.fileinfo.setFileRenameInfo
import platform.windows.ERROR_ACCESS_DENIED
import platform.windows.ERROR_ALREADY_EXISTS
import platform.windows.ERROR_FILE_NOT_FOUND
import platform.windows.ERROR_INVALID_HANDLE
import platform.windows.ERROR_INVALID_PARAMETER
import platform.windows.ERROR_NOT_SAME_DEVICE
import platform.windows.ERROR_NOT_SUPPORTED
import platform.windows.FILE_LIST_DIRECTORY
import platform.windows.FILE_OPEN_REPARSE_POINT
import platform.windows.FILE_READ_ATTRIBUTES
import platform.windows.HANDLE

internal class WindowsRename(
    private val pathResolver: WindowsPathResolver,
) : FileSystemOperationHandler<Rename, RenameError, Unit> {
    override fun invoke(input: Rename): Either<RenameError, Unit> {
        return pathResolver.executeWithOpenFileHandle(
            baseDirectory = input.oldBaseDirectory,
            path = input.oldPath,
            followSymlinks = false,
            access = READ_WRITE_DELETE,
            errorMapper = ::openErrorToRenameError,
        ) { source ->
            either {
                pathResolver.withDirectoryEntry(input.newBaseDirectory, input.newPath) { entry, directoryRequested ->
                    renameByFileHandle(source, entry, directoryRequested).bind()
                }.bind()
            }
        }
    }

    private fun renameByFileHandle(
        source: HANDLE,
        destination: NtPath.Relative,
        directoryRequested: Boolean,
    ): Either<RenameError, Unit> = either {
        val sourceInfo = source.getFileAttributeTagInfo().mapLeft(::statErrorToRenameError).bind()
        val sourceIsDirectory = sourceInfo.fileAttributes.isDirectory && !sourceInfo.isSymlink
        if (directoryRequested && !sourceIsDirectory) {
            raise(NotDirectory("A trailing separator requires a directory"))
        }

        val target = openDestination(destination, sourceIsDirectory).bind()
        val replaceReadOnly = if (target != null) {
            try {
                val info = target.getFileAttributeTagInfo().mapLeft(::statErrorToRenameError).bind()
                if (!pathResolver.withRootAccess && info.isUnsupportedRedirect) {
                    raise(NotCapable("Cannot inspect a redirected directory"))
                }
                if (directoryRequested && info.isSymlink) raise(NotDirectory("The destination is a symbolic link"))
                // Renaming one hard link over another link to the same file is a no-op.
                val sourceId = source.getFileIdInfo().getOrNull()
                if (sourceId != null && sourceId == target.getFileIdInfo().getOrNull()) return@either
                checkReplacement(sourceInfo, target, info)
                !info.isSymlink && info.fileAttributes.isReadOnly
            } finally {
                // Windows requires the destination handle to be closed before replacement.
                target.close().onLeft { /* ignore */ }
            }
        } else {
            false
        }

        // The parent stays open from the destination lookup through the rename.
        source.setFileRenameInfo(destination, replaceReadOnly)
            .mapLeft { setFileErrorToRenameError(it, replaceReadOnly) }
            .bind()
    }

    /** Opens the entry itself, including a dangling link. Only directory replacement needs enumeration. */
    private fun openDestination(
        destination: NtPath.Relative,
        sourceIsDirectory: Boolean,
    ): Either<RenameError, HANDLE?> = either {
        val access = if (sourceIsDirectory) FILE_READ_ATTRIBUTES or FILE_LIST_DIRECTORY else FILE_READ_ATTRIBUTES
        windowsNtCreateFile(
            ntPath = destination,
            desiredAccess = access,
            createOptions = FILE_OPEN_REPARSE_POINT,
        ).mapLeft(NtCreateFileResult::toOpenError).getOrElse {
            if (it is NoEntry) null else raise(openErrorToRenameError(it))
        }
    }

    private fun Raise<RenameError>.checkReplacement(
        source: FileAttributeTagInfo,
        target: HANDLE,
        destination: FileAttributeTagInfo,
    ) {
        val sourceIsDirectory = source.fileAttributes.isDirectory
        when {
            destination.isSymlink -> ensure(
                source.isSymlink && sourceIsDirectory == destination.fileAttributes.isDirectory,
            ) {
                if (destination.fileAttributes.isDirectory) {
                    NotDirectory("Expected a directory symlink")
                } else {
                    PathIsDirectory("Expected a file symlink")
                }
            }

            destination.fileAttributes.isDirectory -> {
                ensure(sourceIsDirectory && !source.isSymlink) {
                    PathIsDirectory("Can not rename non-directory to directory")
                }
                ensure(target.isDirectoryEmpty().mapLeft(::statErrorToRenameError).bind()) {
                    DirectoryNotEmpty("Can not overwrite non-empty directory")
                }
                raise(NotSupported("Atomic replacement of an existing directory is not supported"))
            }

            else -> ensure(!sourceIsDirectory && !source.isSymlink) {
                NotDirectory("Can not rename directory to non-directory")
            }
        }
    }

    private companion object {
        private fun statErrorToRenameError(error: StatError): RenameError = if (error is RenameError) {
            error
        } else {
            IoError(error.message)
        }

        @Suppress("CyclomaticComplexMethod")
        private fun openErrorToRenameError(error: OpenError): RenameError = when (error) {
            is AccessDenied -> error
            is Again -> IoError(error.message)
            is BadFileDescriptor -> error
            is DiskQuota -> error
            is Exists -> error
            is Interrupted -> IoError(error.message)
            is InvalidArgument -> error
            is IoError -> error
            is Mfile -> IoError(error.message)
            is Mlink -> error
            is NameTooLong -> error
            is Nfile -> IoError(error.message)
            is NoEntry -> error
            is NoSpace -> error
            is NotCapable -> error
            is NotDirectory -> error
            is NotSupported -> IoError(error.message)
            is Nxio -> IoError(error.message)
            is PathIsDirectory -> error
            is PermissionDenied -> error
            is ReadOnlyFileSystem -> error
            is TextFileBusy -> IoError(error.message)
            is TooManySymbolicLinks -> error
        }

        private fun setFileErrorToRenameError(
            code: Win32ErrorCode,
            replaceReadOnly: Boolean,
        ): RenameError = when (code.code.toInt()) {
            ERROR_NOT_SAME_DEVICE -> CrossDeviceLink("Cannot rename across volumes")
            ERROR_ACCESS_DENIED -> AccessDenied("Cannot rename file or directory, access denied")
            ERROR_FILE_NOT_FOUND -> NoEntry("File not found")
            ERROR_ALREADY_EXISTS -> Exists("File or directory already exists")
            ERROR_INVALID_PARAMETER, ERROR_NOT_SUPPORTED -> if (replaceReadOnly) {
                NotSupported("Replacing a read-only file is not supported")
            } else {
                InvalidArgument("Incorrect path")
            }

            ERROR_INVALID_HANDLE -> BadFileDescriptor("Bad file handle")
            else -> IoError("Cannot rename entry: $code")
        }
    }
}
