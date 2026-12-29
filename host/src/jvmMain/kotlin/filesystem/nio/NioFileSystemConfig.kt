/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.nio

import at.released.weh.filesystem.dsl.FileSystemEngineConfig
import java.nio.file.FileSystems

public class NioFileSystemConfig internal constructor() : FileSystemEngineConfig {
    public var nioFileSystem: java.nio.file.FileSystem = FileSystems.getDefault()

    /**
     * Limits the number of zero bytes written to extend a file in one allocation or resize operation.
     * Requests above this limit fail with FBIG before the first write. Zero disables zero filling.
     * By default, no limit is imposed.
     */
    public var maxZeroFillBytesPerOperation: Long = Long.MAX_VALUE
        set(value) {
            require(value >= 0) { "maxZeroFillBytesPerOperation must be non-negative" }
            field = value
        }
}
