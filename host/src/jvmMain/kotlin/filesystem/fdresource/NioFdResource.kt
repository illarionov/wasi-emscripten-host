/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.fdresource

import arrow.core.Either
import arrow.core.flatMap
import arrow.core.left
import arrow.core.right
import at.released.weh.filesystem.error.ChmodError
import at.released.weh.filesystem.error.ChownError
import at.released.weh.filesystem.error.FdAttributesError
import at.released.weh.filesystem.error.NoEntry
import at.released.weh.filesystem.error.SetTimestampError
import at.released.weh.filesystem.fdresource.nio.nioSetPosixFilePermissions
import at.released.weh.filesystem.fdresource.nio.nioSetPosixUserGroup
import at.released.weh.filesystem.fdresource.nio.nioSetTimestamp
import at.released.weh.filesystem.fdresource.nio.readBasicAttributes
import at.released.weh.filesystem.fdrights.FdRightsBlock
import at.released.weh.filesystem.internal.fdresource.FdResource
import at.released.weh.filesystem.model.Fdflags
import at.released.weh.filesystem.model.Filetype
import at.released.weh.filesystem.op.fdattributes.FdAttributesResult
import at.released.weh.filesystem.path.real.nio.NioRealPath

internal interface NioFdResource : FdResource {
    /** The name used for path-based operations, or null once the entry has been unlinked. */
    var path: NioRealPath?
    val fileKey: Any?
    val fileType: Filetype
    val fdFlags: Fdflags
    val rights: FdRightsBlock

    override fun fdAttributes(): Either<FdAttributesError, FdAttributesResult> {
        return FdAttributesResult(fileType, fdFlags, rights.rights, rights.rightsInheriting).right()
    }

    /** An alias can bypass a path comparison. Check the provider's file key when one is available. */
    fun linkedPath(): Either<NoEntry, NioRealPath> {
        val current = path ?: return NoEntry("The entry has been unlinked").left()
        val key = fileKey
        if (key != null && current.nio.readBasicAttributes(followSymlinks = false).getOrNull()?.fileKey() != key) {
            return NoEntry("The path no longer refers to the open file").left()
        }
        return current.right()
    }

    override fun chmod(mode: Int): Either<ChmodError, Unit> =
        linkedPath().flatMap { nioSetPosixFilePermissions(it.nio, mode) }

    override fun chown(owner: Int, group: Int): Either<ChownError, Unit> =
        linkedPath().flatMap { nioSetPosixUserGroup(it.nio, owner, group) }

    override fun setTimestamp(atimeNanoseconds: Long?, mtimeNanoseconds: Long?): Either<SetTimestampError, Unit> =
        linkedPath().flatMap { nioSetTimestamp(it.nio, false, atimeNanoseconds, mtimeNanoseconds) }
}
