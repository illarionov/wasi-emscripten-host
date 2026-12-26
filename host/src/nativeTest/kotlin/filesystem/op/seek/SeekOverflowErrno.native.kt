/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.op.seek

import at.released.weh.filesystem.model.FileSystemErrno
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.OsFamily
import kotlin.native.Platform

@OptIn(ExperimentalNativeApi::class)
internal actual val expectedSeekOverflowErrno: FileSystemErrno
    get() = if (Platform.osFamily == OsFamily.WINDOWS) FileSystemErrno.INVAL else FileSystemErrno.OVERFLOW
