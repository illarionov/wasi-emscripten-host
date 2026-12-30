/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.filesystem.assertions

import kotlinx.cinterop.wcstr
import kotlinx.io.files.Path
import platform.posix._wsystem
import platform.windows.RemoveDirectoryW

public actual fun createJunction(target: Path, junction: Path): AutoCloseable {
    val command = "mklink /J \"$junction\" \"$target\" >nul"
    check(_wsystem(command.wcstr) == 0) { "Could not create junction at $junction" }
    return AutoCloseable {
        check(RemoveDirectoryW(junction.toString()) != 0) { "Could not remove junction at $junction" }
    }
}
