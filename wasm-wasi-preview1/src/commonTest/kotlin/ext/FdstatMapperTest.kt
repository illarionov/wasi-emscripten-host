/*
 * Copyright 2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.wasi.preview1.ext

import assertk.assertThat
import assertk.assertions.isEqualTo
import at.released.weh.filesystem.fdrights.FdRightsFlag
import at.released.weh.filesystem.model.FdFlag
import at.released.weh.filesystem.op.fdattributes.FdAttributesResult
import at.released.weh.wasi.preview1.type.FdflagsFlag
import at.released.weh.wasi.preview1.type.Fdstat
import at.released.weh.wasi.preview1.type.Filetype
import at.released.weh.wasi.preview1.type.RightsFlag
import kotlin.test.Test
import at.released.weh.filesystem.model.Filetype as FsFiletype

class FdstatMapperTest {
    @Test
    fun mapsBaseAndInheritingRightsSeparately() {
        val attributes = FdAttributesResult(
            type = FsFiletype.DIRECTORY,
            flags = FdFlag.FD_RSYNC,
            rights = FdRightsFlag.PATH_OPEN or FdRightsFlag.FD_READDIR,
            inheritingRights = FdRightsFlag.FD_READ or FdRightsFlag.FD_WRITE,
        )

        val fdstat = attributes.toFdstat()

        val expected = Fdstat(
            fsFiletype = Filetype.DIRECTORY,
            fsFlags = FdflagsFlag.RSYNC,
            fsRightsBase = RightsFlag.PATH_OPEN or RightsFlag.FD_READDIR,
            fsRightsInheriting = RightsFlag.FD_READ or RightsFlag.FD_WRITE,
        )
        assertThat(fdstat).isEqualTo(expected)
    }

    @Test
    fun ignoresUnmappedRightsInBothDirections() {
        val unknownBit = Long.MIN_VALUE

        val hostRights = WasiRightsMapper.getFsRights(RightsFlag.SOCK_ACCEPT or unknownBit)
        val wasiRights = WasiRightsMapper.getWasiRights(FdRightsFlag.SOCK_ACCEPT or unknownBit)

        assertThat(hostRights).isEqualTo(FdRightsFlag.SOCK_ACCEPT)
        assertThat(wasiRights).isEqualTo(RightsFlag.SOCK_ACCEPT)
    }
}
