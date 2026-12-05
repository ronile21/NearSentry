package com.nearsentry.sentry

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The published matrix must list every entry of the code, with the same requirement. */
class AuthorizationMatrixDocTest {
    private fun doc(): File? = listOf(
        "../../docs/02-specifications/AUTHORIZATION_MATRIX.md",
        "../docs/02-specifications/AUTHORIZATION_MATRIX.md",
        "docs/02-specifications/AUTHORIZATION_MATRIX.md",
    ).map(::File).firstOrNull { it.exists() }

    @Test
    fun documentListsEveryCodeEntryWithTheSameRequirement() {
        val file = doc()
        assumeTrue("matrix document not reachable from this working directory", file != null)
        val text = file!!.readText()
        for ((action, requirement) in AuthorizationMatrix.requirements) {
            assertTrue("missing in doc: $action", text.contains("| `$action` | ${requirement.name} |"))
        }
        val documented = Regex("^\\| `([^`]+)` \\|", RegexOption.MULTILINE).findAll(text).map { it.groupValues[1] }.toSet()
        assertTrue("doc lists actions the code does not have: ${documented - AuthorizationMatrix.requirements.keys}",
            AuthorizationMatrix.requirements.keys.containsAll(documented))
    }
}
