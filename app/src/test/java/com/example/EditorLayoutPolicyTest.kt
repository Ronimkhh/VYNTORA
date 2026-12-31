package com.example

import com.example.ui.screens.editor.EditorLayoutPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLayoutPolicyTest {

    @Test
    fun landscapePhoneUsesWideBranch() {
        assertTrue(EditorLayoutPolicy.isWide(widthDp = 800f, heightDp = 360f))
        assertTrue(EditorLayoutPolicy.isWide(widthDp = 600f, heightDp = 360f))
        assertTrue(EditorLayoutPolicy.isWide(widthDp = 1200f, heightDp = 800f))
    }

    @Test
    fun portraitAndNarrowLandscapeUsePhoneBranch() {
        assertFalse(EditorLayoutPolicy.isWide(widthDp = 411f, heightDp = 891f))
        assertFalse(EditorLayoutPolicy.isWide(widthDp = 900f, heightDp = 1200f))
        assertFalse(EditorLayoutPolicy.isWide(widthDp = 599f, heightDp = 360f))
    }

    @Test
    fun phonePreviewHeightIsBoundedAndShrinksForToolsAndSelection() {
        assertEquals(210f, EditorLayoutPolicy.phonePreviewHeightDp(700f, toolOpen = true, hasSelection = false), 0.01f)
        assertEquals(238f, EditorLayoutPolicy.phonePreviewHeightDp(700f, toolOpen = false, hasSelection = true), 0.01f)
        assertEquals(292f, EditorLayoutPolicy.phonePreviewHeightDp(700f, toolOpen = false, hasSelection = false), 0.01f)
        assertEquals(156f, EditorLayoutPolicy.phonePreviewHeightDp(300f, toolOpen = false, hasSelection = false), 0.01f)
        assertEquals(292f, EditorLayoutPolicy.phonePreviewHeightDp(1400f, toolOpen = false, hasSelection = false), 0.01f)
    }
}
