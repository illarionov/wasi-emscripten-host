/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions

import kotlinx.io.files.Path

public actual fun createJunction(target: Path, junction: Path): AutoCloseable =
    throw UnsupportedOperationException("Directory junctions are only available on Windows")
