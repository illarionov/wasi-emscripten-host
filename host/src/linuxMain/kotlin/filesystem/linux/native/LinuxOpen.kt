/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.linux.native

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import arrow.core.right
import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.Again
import at.released.weh.filesystem.error.Exists
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.Mfile
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.Nfile
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotCapable
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.NotSupported
import at.released.weh.filesystem.error.OpenError
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.linux.ext.linuxFd
import at.released.weh.filesystem.model.FdFlag.FD_APPEND
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.FdflagsType
import at.released.weh.filesystem.model.FileMode
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_ACCMODE
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_CLOEXEC
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_CREAT
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_DIRECTORY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_NOATIME
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_NOFOLLOW
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_RDONLY
import at.released.weh.filesystem.op.opencreate.OpenFileFlag.O_TRUNC
import at.released.weh.filesystem.op.opencreate.OpenFileFlags
import at.released.weh.filesystem.op.opencreate.OpenFileFlagsType
import at.released.weh.filesystem.path.real.posix.PosixRealPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.NativeFileFd
import at.released.weh.filesystem.posix.op.open.fdFdFlagsToPosixMask
import at.released.weh.filesystem.posix.op.open.getFileOpenModeConsideringOpenFlags
import at.released.weh.filesystem.posix.op.open.openFileFlagsToPosixMask
import at.released.weh.host.platform.linux.O_PATH
import at.released.weh.host.platform.linux.RESOLVE_BENEATH
import at.released.weh.host.platform.linux.RESOLVE_CACHED
import at.released.weh.host.platform.linux.RESOLVE_IN_ROOT
import at.released.weh.host.platform.linux.RESOLVE_NO_MAGICLINKS
import at.released.weh.host.platform.linux.RESOLVE_NO_SYMLINKS
import at.released.weh.host.platform.linux.RESOLVE_NO_XDEV
import at.released.weh.host.platform.linux.SYS_openat2
import at.released.weh.host.platform.linux.open_how
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cstr
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.sizeOf
import platform.posix.E2BIG
import platform.posix.EACCES
import platform.posix.EAGAIN
import platform.posix.EEXIST
import platform.posix.EINVAL
import platform.posix.EISDIR
import platform.posix.ELOOP
import platform.posix.EMFILE
import platform.posix.ENAMETOOLONG
import platform.posix.ENFILE
import platform.posix.ENOENT
import platform.posix.ENOSYS
import platform.posix.ENOTDIR
import platform.posix.EXDEV
import platform.posix.close
import platform.posix.errno
import platform.posix.memset
import platform.posix.syscall

internal val restrictedResolveFlags = setOf(ResolveModeFlag.RESOLVE_BENEATH, ResolveModeFlag.RESOLVE_NO_MAGICLINKS)

/**
 * Opens [path] once under [resolveFlags] and returns a typed file or directory descriptor.
 */
internal fun linuxOpenFileOrDirectory(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    @OpenFileFlagsType flags: OpenFileFlags,
    @FdflagsType fdFlags: Fdflags,
    @FileMode mode: Int?,
    resolveFlags: Set<ResolveModeFlag>,
): Either<OpenError, FileDirectoryFd> = either {
    val directoryRequested = flags and O_DIRECTORY != 0
    val openFlags = if (directoryRequested) {
        flags and (O_DIRECTORY or O_NOFOLLOW or O_NOATIME or O_CLOEXEC)
    } else {
        flags
    }
    val fd = linuxOpenRaw(
        baseDirectoryFd = baseDirectoryFd,
        path = path,
        flags = openFlags,
        fdFlags = fdFlags and FD_APPEND.inv(),
        mode = getFileOpenModeConsideringOpenFlags(openFlags, mode),
        resolveFlags = resolveFlags,
    ).bind()

    val type = when {
        directoryRequested || path.kString.endsWith('/') -> Filetype.DIRECTORY
        // Linux rules out directories here, but the exact type can wait until it is requested.
        flags and O_ACCMODE != O_RDONLY || flags and (O_CREAT or O_TRUNC) != 0 -> null
        else -> linuxFstatType(fd) { error ->
            close(fd)
            raise(IoError("Failed to determine the type of fd $fd: ${error.message}"))
        }
    }
    if (type == Filetype.DIRECTORY) {
        FileDirectoryFd.Directory(NativeDirectoryFd(fd))
    } else {
        FileDirectoryFd.File(NativeFileFd(fd), type, isInAppendMode = fdFlags and FD_APPEND != 0)
    }
}

internal fun linuxOpenRaw(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    @OpenFileFlagsType flags: OpenFileFlags,
    @FdflagsType fdFlags: Fdflags,
    @FileMode mode: Int?,
    resolveFlags: Set<ResolveModeFlag> = setOf(ResolveModeFlag.RESOLVE_NO_MAGICLINKS),
): Either<OpenError, Int> {
    return openAt2(
        baseDirectoryFd = baseDirectoryFd,
        path = path,
        flags = getLinuxOpenFileFlags(flags, fdFlags),
        mode = mode,
        resolveFlags = resolveFlags,
    )
}

internal fun linuxOpenPath(
    base: NativeDirectoryFd,
    path: PosixRealPath,
    followSymlinks: Boolean,
    resolveFlags: Set<ResolveModeFlag>,
): Either<OpenError, LinuxPathFd> {
    val noFollow = if (followSymlinks) 0 else platform.posix.O_NOFOLLOW
    return openAt2(
        base,
        path,
        (O_PATH or platform.posix.O_CLOEXEC or noFollow).toULong(),
        null,
        resolveFlags,
    ).map(::LinuxPathFd)
}

internal fun linuxOpenParent(
    base: NativeDirectoryFd,
    path: PosixRealPath,
): Either<OpenError, NativeDirectoryFd> = openAt2(
    base,
    path,
    (O_PATH or platform.posix.O_DIRECTORY or platform.posix.O_CLOEXEC).toULong(),
    null,
    restrictedResolveFlags,
).map(::NativeDirectoryFd)

private fun openAt2(
    baseDirectoryFd: NativeDirectoryFd,
    path: PosixRealPath,
    flags: ULong,
    mode: Int?,
    resolveFlags: Set<ResolveModeFlag>,
): Either<OpenError, Int> {
    val errorOrFd = memScoped {
        val openHow: open_how = alloc<open_how> {
            memset(ptr, 0, sizeOf<open_how>().toULong())
            this.flags = flags
            this.mode = mode?.toULong() ?: 0UL
            this.resolve = resolveFlags.toResolveMask()
        }
        syscall(
            __sysno = SYS_openat2.toLong(),
            baseDirectoryFd.linuxFd,
            path.kString.cstr,
            openHow.ptr,
            sizeOf<open_how>().toULong(),
        )
    }
    return if (errorOrFd < 0) {
        errno.openat2ErrNoToOpenError().left()
    } else {
        errorOrFd.toInt().right()
    }
}

private fun getLinuxOpenFileFlags(
    @OpenFileFlagsType flags: OpenFileFlags,
    @FdflagsType fdFlags: Fdflags,
): ULong {
    return openFileFlagsToPosixMask(flags) or fdFdFlagsToPosixMask(fdFlags)
}

@Suppress("CyclomaticComplexMethod")
private fun Int.openat2ErrNoToOpenError(): OpenError = when (this) {
    E2BIG -> InvalidArgument("E2BIG: extension is not supported")
    EACCES -> AccessDenied("Access denied")
    EAGAIN -> Again("Operation cannot be performed")
    EEXIST -> Exists("File exists")
    EINVAL -> InvalidArgument("Invalid argument")
    EISDIR -> PathIsDirectory("Path is a directory")
    ELOOP -> TooManySymbolicLinks("Too many symbolic or magic links")
    EMFILE -> Mfile("Process file descriptor limit reached")
    ENFILE -> Nfile("System file descriptor limit reached")
    ENAMETOOLONG -> NameTooLong("Path too long")
    EXDEV -> NotCapable("Escape from the root detected")
    ENOENT -> NoEntry("No such file or directory")
    ENOSYS -> NotSupported("The Linux filesystem backend requires openat2")
    ENOTDIR -> NotDirectory("Path is not a directory")
    else -> InvalidArgument("Unknown errno $this")
}

internal sealed class FileDirectoryFd {
    class File(
        val fd: NativeFileFd,
        val type: Filetype?,
        val isInAppendMode: Boolean,
    ) : FileDirectoryFd()

    class Directory(
        val fd: NativeDirectoryFd,
    ) : FileDirectoryFd()
}

internal enum class ResolveModeFlag {
    RESOLVE_BENEATH,
    RESOLVE_IN_ROOT,
    RESOLVE_NO_MAGICLINKS,
    RESOLVE_NO_SYMLINKS,
    RESOLVE_NO_XDEV,
    RESOLVE_CACHED,
}

private fun Set<ResolveModeFlag>.toResolveMask(): ULong {
    var mask = 0UL
    if (contains(ResolveModeFlag.RESOLVE_BENEATH)) {
        mask = mask or RESOLVE_BENEATH.toULong()
    }
    if (contains(ResolveModeFlag.RESOLVE_IN_ROOT)) {
        mask = mask or RESOLVE_IN_ROOT.toULong()
    }
    if (contains(ResolveModeFlag.RESOLVE_NO_MAGICLINKS)) {
        mask = mask or RESOLVE_NO_MAGICLINKS.toULong()
    }
    if (contains(ResolveModeFlag.RESOLVE_NO_SYMLINKS)) {
        mask = mask or RESOLVE_NO_SYMLINKS.toULong()
    }
    if (contains(ResolveModeFlag.RESOLVE_NO_XDEV)) {
        mask = mask or RESOLVE_NO_XDEV.toULong()
    }
    if (contains(ResolveModeFlag.RESOLVE_CACHED)) {
        mask = mask or RESOLVE_CACHED.toULong()
    }
    return mask
}
