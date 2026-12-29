/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.nativefunc

import at.released.weh.filesystem.error.AccessDenied
import at.released.weh.filesystem.error.BadFileDescriptor
import at.released.weh.filesystem.error.Busy
import at.released.weh.filesystem.error.DirectoryNotEmpty
import at.released.weh.filesystem.error.InvalidArgument
import at.released.weh.filesystem.error.IoError
import at.released.weh.filesystem.error.NameTooLong
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.NotDirectory
import at.released.weh.filesystem.error.PathIsDirectory
import at.released.weh.filesystem.error.PermissionDenied
import at.released.weh.filesystem.error.ReadOnlyFileSystem
import at.released.weh.filesystem.error.TooManySymbolicLinks
import at.released.weh.filesystem.error.UnlinkError
import platform.posix.EACCES
import platform.posix.EBADF
import platform.posix.EBUSY
import platform.posix.EINVAL
import platform.posix.EIO
import platform.posix.EISDIR
import platform.posix.ELOOP
import platform.posix.ENAMETOOLONG
import platform.posix.ENOENT
import platform.posix.ENOMEM
import platform.posix.ENOTDIR
import platform.posix.ENOTEMPTY
import platform.posix.EPERM
import platform.posix.EROFS

@Suppress("CyclomaticComplexMethod")
internal fun Int.errnoToUnlinkError(): UnlinkError = when (this) {
    EACCES -> AccessDenied("Cannot unlink entry, access denied")
    EBADF -> BadFileDescriptor("Bad file descriptor")
    EBUSY -> Busy("The entry is in use")
    EINVAL -> InvalidArgument("Invalid flag value specified in unlinkat()")
    EIO -> IoError("I/O error while removing the entry")
    EISDIR -> PathIsDirectory("Request refers to directory")
    ELOOP -> TooManySymbolicLinks("Too many symlinks while resolving request")
    ENAMETOOLONG -> NameTooLong("Name too long while resolving request")
    ENOENT -> NoEntry("Component of request path does not exist or empty")
    ENOMEM -> IoError("No memory")
    ENOTDIR -> NotDirectory("Path is not a directory")
    ENOTEMPTY -> DirectoryNotEmpty("Directory not empty")
    EPERM -> PermissionDenied("Cannot remove entry, permission denied")
    EROFS -> ReadOnlyFileSystem("Cannot remove an entry on a read-only file system")
    else -> InvalidArgument("Other error. Errno: $this")
}
