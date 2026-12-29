/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.error

import at.released.weh.common.api.WasiEmscriptenHostDataModel
import at.released.weh.filesystem.model.FileSystemErrno

@WasiEmscriptenHostDataModel
public class NotSupported(
    override val message: String,
) : FileSystemOperationError,
    AdvisoryLockError,
    FallocateError,
    ChmodError,
    ChownError,
    HardlinkError,
    OpenError,
    PollError,
    ReadError,
    RenameError,
    SetFdFlagsError,
    SetTimestampError,
    WriteError {
    override val errno: FileSystemErrno = FileSystemErrno.NOTSUP
}
