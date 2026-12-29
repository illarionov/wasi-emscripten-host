/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.error

import at.released.weh.common.api.WasiEmscriptenHostDataModel
import at.released.weh.filesystem.model.FileSystemErrno

/** The source and destination of a rename or hard link are on different file systems. */
@WasiEmscriptenHostDataModel
public class CrossDeviceLink(
    override val message: String,
) : FileSystemOperationError,
    HardlinkError,
    RenameError {
    override val errno: FileSystemErrno = FileSystemErrno.XDEV
}
