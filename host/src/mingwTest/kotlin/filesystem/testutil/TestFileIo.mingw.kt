/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.testutil

import kotlinx.cinterop.refTo
import kotlinx.cinterop.utf16
import kotlinx.io.Buffer
import kotlinx.io.Sink
import kotlinx.io.files.Path
import kotlinx.io.readByteArray
import kotlinx.io.readString
import platform.posix._O_BINARY
import platform.posix._O_CREAT
import platform.posix._O_NOINHERIT
import platform.posix._O_RDONLY
import platform.posix._O_TRUNC
import platform.posix._O_WRONLY
import platform.posix._S_IREAD
import platform.posix._S_IWRITE
import platform.posix._close
import platform.posix._read
import platform.posix._wopen
import platform.posix._write
import platform.posix.errno

private const val READ_BUFFER_SIZE = 8192

internal actual fun Path.writeTestFile(content: Sink.() -> Unit) {
    withTestFile(_O_WRONLY or _O_CREAT or _O_TRUNC) { fd ->
        val bytes = Buffer().apply(content).readByteArray()
        var offset = 0
        while (offset < bytes.size) {
            val written = _write(fd, bytes.refTo(offset), (bytes.size - offset).toUInt())
            check(written > 0) { "Cannot write $this (errno $errno)" }
            offset += written
        }
    }
}

internal actual fun Path.readTestFile(): String = withTestFile(_O_RDONLY) { fd ->
    val content = Buffer()
    val bytes = ByteArray(READ_BUFFER_SIZE)
    while (true) {
        val count = _read(fd, bytes.refTo(0), bytes.size.toUInt())
        check(count >= 0) { "Cannot read $this (errno $errno)" }
        if (count == 0) break
        content.write(bytes, endIndex = count)
    }
    content.readString()
}

// kotlinx-io 0.9.3 uses narrow open() on MinGW. Its UTF-8 path bytes can be interpreted in the local code page.
private inline fun <T> Path.withTestFile(flags: Int, block: (Int) -> T): T {
    val fd = _wopen(toString().utf16, flags or _O_BINARY or _O_NOINHERIT, _S_IREAD or _S_IWRITE)
    check(fd >= 0) { "Cannot open $this (errno $errno)" }
    try {
        return block(fd)
    } finally {
        check(_close(fd) == 0) { "Cannot close $this (errno $errno)" }
    }
}
