/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.bindings.test.ext

import assertk.all
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.lines
import assertk.assertions.prop
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test

class TestFixturesTest {
    @JvmField
    @Rule
    val folder = TemporaryFolder()

    @Test
    fun copyFixturesLeavesPreviousRunArtifactsInTheSourceOnly() {
        val fixtures = folder.newFolder("fs-tests.dir")
        val guestRoot = folder.newFolder("guest")
        folder.newFolder("fs-tests.dir", "nested")
        folder.newFile("fs-tests.dir/nested/input.txt").writeText("fixture")
        folder.newFile("fs-tests.dir/nested/file.cleanup")
        folder.newFolder("fs-tests.dir", "dir.cleanup")

        SystemFileSystem.copyTestFixtures(Path(fixtures.path), Path(guestRoot.path))

        assertThat(guestRoot).all {
            prop("entries") { it.walkTopDown().drop(1).map { file -> file.name }.toList() }
                .containsExactlyInAnyOrder("nested", "input.txt")
            prop("input") { it.toPath().resolve("nested/input.txt") }.lines().containsExactlyInAnyOrder("fixture")
        }
        assertThat(fixtures.walkTopDown().drop(1).map { it.name }.toList())
            .containsExactlyInAnyOrder("nested", "input.txt", "file.cleanup", "dir.cleanup")
    }
}
