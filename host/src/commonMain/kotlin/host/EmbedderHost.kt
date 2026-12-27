/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.host

import at.released.weh.common.api.Logger
import at.released.weh.filesystem.FileSystem
import at.released.weh.host.clock.Clock
import at.released.weh.host.clock.CputimeSource
import at.released.weh.host.clock.MonotonicClock
import kotlin.jvm.JvmSynthetic

/**
 * Creates a new [EmbedderHost] by applying [block] to an [EmbedderHostBuilder].
 * Uses platform defaults for any services that [block] leaves unchanged.
 *
 * This example maps the current directory to `/data` in the guest.
 * The `use` function closes the host when `runGuest` returns or throws.
 *
 * ```kotlin
 * EmbedderHost {
 *     fileSystem { addPreopenedDirectory(".", "/data") }
 * }.use { host -> runGuest(host) }
 * ```
 */
@JvmSynthetic // Hide from Java
public fun EmbedderHost(
    block: EmbedderHostBuilder.() -> Unit = {},
): EmbedderHost {
    return EmbedderHostBuilder().apply(block).build()
}

/**
 * The host environment provided to a WebAssembly guest through WASI and Emscripten bindings.
 *
 * An instance is passed to the bindings to specify which files, directories and
 * standard streams are available to the guest through [fileSystem]. Command-line
 * arguments, environment variables, clocks, time zone information and random bytes
 * are also provided through this interface.
 *
 * The host must be kept open for as long as it is used by the bindings and
 * [closed][close] when it is no longer needed.
 */
public interface EmbedderHost : AutoCloseable {
    public val rootLogger: Logger
    public val systemEnvProvider: SystemEnvProvider
    public val commandArgsProvider: CommandArgsProvider
    public val fileSystem: FileSystem
    public val monotonicClock: MonotonicClock
    public val clock: Clock
    public val cputimeSource: CputimeSource
    public val localTimeFormatter: LocalTimeFormatter
    public val timeZoneInfoProvider: TimeZoneInfo.Provider
    public val entropySource: EntropySource

    /**
     * All open resources owned by the host are released, including the default
     * [fileSystem]. A caller-supplied [FileSystem] must be closed separately by
     * its owner once it is no longer in use.
     *
     * This method must be called after all guest and host operations have finished.
     * If the host is closed too early, a pending write may fail or be redirected
     * to the wrong file.
     *
     * The host must not be used during or after [close].
     */
    override fun close()
}
