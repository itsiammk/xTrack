package com.example

import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertEquals as assertFlag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `app name matches xTrack`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("xTrack", context.getString(R.string.app_name))
    }

    @Test
    fun `main activity launches and renders home without FLAG_SECURE in debug`() {
        composeTestRule.waitForIdle()
        val flags = composeTestRule.activity.window.attributes.flags
        assertFlag(0, flags and WindowManager.LayoutParams.FLAG_SECURE)
        composeTestRule.onNodeWithText("xTrack").assertIsDisplayed()
        composeTestRule.onNodeWithTag("composer_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("fab_add").assertIsDisplayed()
    }
}
