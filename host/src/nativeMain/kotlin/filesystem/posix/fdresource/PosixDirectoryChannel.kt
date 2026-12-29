/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.posix.fdresource

import at.released.weh.filesystem.fdrights.FdRightsBlock
import at.released.weh.filesystem.internal.op.readdir.DirectoryMapping
import at.released.weh.filesystem.path.virtual.VirtualPath
import at.released.weh.filesystem.posix.NativeDirectoryFd
import at.released.weh.filesystem.posix.PosixDirectoryId

internal data class PosixDirectoryChannel(
    val nativeFd: NativeDirectoryFd,
    val isPreopened: Boolean = false,
    val virtualPath: VirtualPath,
    val rights: FdRightsBlock,
    val workingDirectoryPath: VirtualPath = virtualPath,
    /** The mapping inherited by directories opened relative to this descriptor. */
    val mapping: DirectoryMapping<PosixDirectoryId>,
)
