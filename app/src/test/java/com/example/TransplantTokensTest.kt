package com.example

import com.example.model.AnimationSpeed
import com.example.ui.transplant.motion.DefaultMotionTokens
import com.example.ui.transplant.tokens.SourcePalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransplantTokensTest {

    @Test
    fun motionTokensScaleWithAnimationSpeed() {
        val normal = DefaultMotionTokens.scaled(200, AnimationSpeed.NORMAL, reduceMotion = false)
        val fast = DefaultMotionTokens.scaled(200, AnimationSpeed.FAST, reduceMotion = false)
        val slow = DefaultMotionTokens.scaled(200, AnimationSpeed.SLOW, reduceMotion = false)
        assertEquals(200, normal)
        assertTrue(fast < normal)
        assertTrue(slow > normal)
    }

    @Test
    fun reduceMotionShortensTransitions() {
        val reduced = DefaultMotionTokens.scaled(200, AnimationSpeed.SLOW, reduceMotion = true)
        assertTrue(reduced in 1..70)
    }

    @Test
    fun sourcePaletteScaffoldingIsAvailable() {
        assertTrue(SourcePalettes.builtIn.isNotEmpty())
        assertTrue(SourcePalettes.builtIn.any { it.first == "AbsentMotion" })
    }
}
