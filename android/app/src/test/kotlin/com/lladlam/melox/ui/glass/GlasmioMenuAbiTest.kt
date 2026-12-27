package com.lladlam.melox.ui.glass

import org.junit.Assert.assertEquals
import org.junit.Test

/** The menu AAR references these static getters even when app source never calls them. */
class GlasmioMenuAbiTest {
    @Test fun menuCompositionLocalsExistInBundledIconLibrary() {
        val owner = Class.forName("io.github.neoruaa.glasmio.icons.SfSymbolKt", false, javaClass.classLoader)
        for (getter in listOf("getLocalSfIconVariableWeight", "getLocalOptionTrailingIconInset")) {
            val method = owner.getMethod(getter)
            assertEquals(true, java.lang.reflect.Modifier.isStatic(method.modifiers))
            assertEquals("androidx.compose.runtime.ProvidableCompositionLocal", method.returnType.name)
        }
    }
}
