/*
 * Copyright 2024-2026, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.test.ignore.annotations.dynamic

public actual fun checkIfShouldBeIgnored(ignores: Set<DynamicIgnoreTarget>): Boolean =
    ignores.any(DynamicIgnoreTarget::isCurrentSystem)
