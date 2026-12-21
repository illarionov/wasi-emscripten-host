/*
 * Copyright 2024, the wasi-emscripten-host project authors and contributors. Please see the AUTHORS file
 * for details. Use of this source code is governed by the Apache 2.0 license that can be found in the LICENSE file.
 * SPDX-License-Identifier: Apache-2.0
 */

package at.released.weh.bindings.chasm.ext

import at.released.weh.common.api.InternalWasiEmscriptenHostApi
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.embedding.shapes.ModuleInfo

@InternalWasiEmscriptenHostApi
public fun ModuleInfo.selectRequiredImports(
    moduleName: String,
    providedImports: Collection<Import>,
): List<ImportDefinition> {
    val providedNames = providedImports.asSequence()
        .filter { import -> import.moduleName == moduleName }
        .mapTo(mutableSetOf(), Import::entityName)
    val requiredByName = linkedMapOf<String, ImportDefinition>()

    imports.forEach { definition ->
        if (definition.moduleName != moduleName) {
            return@forEach
        }

        val existing = requiredByName[definition.entityName]
        check(existing == null || existing.type == definition.type) {
            "Conflicting imports for `${definition.moduleName}.${definition.entityName}`: " +
                "${existing?.type} and ${definition.type}"
        }
        if (existing == null) {
            requiredByName[definition.entityName] = definition
        }
    }

    return requiredByName.values.filterNot { definition -> definition.entityName in providedNames }
}
