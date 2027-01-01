package com.tx24.spicyplayer.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA asks for 4.5:1 for text this size. */
class ContrastTest {
    private fun contrast(text: Color, background: Color): Float {
        val a = text.compositeOver(background).luminance() + 0.05f
        val b = background.luminance() + 0.05f
        return maxOf(a, b) / minOf(a, b)
    }

    @Test fun settingsTextIsReadable() {
        val palette = SpicyPalette.Purple
        val brand = SpicyBrand.Purple
        for (page in listOf(brand.field, brand.fieldDeep)) {
            for ((where, background) in listOf("page" to page, "card" to palette.TintBg.compositeOver(page))) {
                for ((name, text) in listOf("primary" to palette.TextPrimary, "secondary" to palette.TextSecondary, "description" to palette.TextDescription)) {
                    val ratio = contrast(text, background)
                    assertTrue("$name text on the $where: $ratio", ratio >= 4.5f)
                }
            }
        }
    }
}
