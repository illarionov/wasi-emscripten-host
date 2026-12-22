/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.filesystem.path.real.posix

import arrow.core.flatMap
import arrow.core.getOrElse
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isInstanceOf
import assertk.assertions.isNotNull
import assertk.assertions.isSameInstanceAs
import assertk.tableOf
import at.released.weh.filesystem.path.PathError
import at.released.weh.filesystem.path.virtual.VirtualPath
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.test.Test
import kotlin.test.fail

class PosixPathConverterTest {
    @Test
    fun convert_to_real_path_success_case() {
        tableOf("virtualPath", "realPath")
            .row("/", "/")
            .row("tmp", "tmp")
            .row("Café", "Café")
            .row("cafe\u0301", "cafe\u0301")
            .row("tmp/", "tmp/")
            .row("tmp/a/../.", "tmp/a/../.")
            .forAll { path, expectedRealPath ->
                val realPath = VirtualPath.create(path)
                    .flatMap { PosixPathConverter.toRealPath(it) }
                    .getOrElse { fail("Can not convert to real path `$path`") }
                assertThat(realPath.kString).isEqualTo(expectedRealPath)
            }
    }

    @Test
    fun convert_to_virtual_path_success_case() {
        tableOf("realPath", "virtualPath")
            .row("/", "/")
            .row("tmp", "tmp")
            .row("Café", "Café")
            .row("cafe\u0301", "cafe\u0301")
            .row("tmp/", "tmp/")
            .row("tmp/a/../.", "tmp/a/../.")
            .forAll { realPathString, expectedVirtualPath ->
                val realPath = PosixRealPath.create(realPathString).getOrElse {
                    fail("Can not parse path `$realPathString`")
                }

                val virtualPath: VirtualPath = PosixPathConverter.toVirtualPath(realPath)
                    .getOrElse { fail("Can not create virtual path for `$realPath`") }
                assertThat(virtualPath.toString()).isEqualTo(expectedVirtualPath)
            }
    }

    @Test
    fun conversionReusesTheValidatedPathAndItsBytes() {
        val bytes = "/tmp/файл".encodeToByteString()
        val real = PosixRealPath.create(bytes).getOrElse { error(it) }

        val virtual = PosixPathConverter.toVirtualPath(real).getOrElse { error(it) }
        val converted = PosixPathConverter.toRealPath(virtual).getOrElse { error(it) }

        assertThat(converted.utf8Bytes).isSameInstanceAs(bytes)
        assertThat(converted.kString).isSameInstanceAs(real.kString)
    }

    @Test
    fun malformedPosixBytesAreRejected() {
        val bytes = ByteString(byteArrayOf(97, -1, 98))

        val path = PosixRealPath.create(bytes)

        assertThat(path.leftOrNull()).isNotNull().isInstanceOf<PathError.InvalidPathFormat>()
    }
}
