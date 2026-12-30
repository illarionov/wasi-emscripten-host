/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions

import kotlinx.io.files.Path

/**
 * Creates a directory junction at [junction] pointing to [target] on Windows (JVM and MinGW).
 * Closing the returned handle removes the junction and leaves [target] intact.
 */
public expect fun createJunction(target: Path, junction: Path): AutoCloseable
