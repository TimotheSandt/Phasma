package com.phasma.launcher.screenstates

import com.phasma.launcher.screenstates.ui.DefaultStateNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DefaultStateNamesTest {

    @Test
    fun `a new Default State name must be set, short and new`() {
        assertEquals("Donnez un nom", DefaultStateNames.error("  ", emptyList()))
        assertEquals("Nom trop long (30 caractères au plus)", DefaultStateNames.error("x".repeat(31), emptyList()))
        assertEquals("Ce nom existe déjà", DefaultStateNames.error(" principal ", listOf("Principal")))
        assertNull(DefaultStateNames.error("Week-end", listOf("Principal")))
    }
}
