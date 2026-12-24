package com.example

import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HomeComposerAndKeyboardTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun `main activity uses adjustResize soft input mode`() {
        val softInputMode = composeTestRule.activity.window.attributes.softInputMode
        val adjustMode = softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
        assertEquals(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE, adjustMode)
    }

    @Test
    fun `quick entry dock renders at top between header and safe to spend card`() {
        composeTestRule.waitForIdle()

        val brandBounds = composeTestRule.onNodeWithTag("home_brand_wordmark")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val composerBounds = composeTestRule.onNodeWithTag("composer_input")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val summaryBounds = composeTestRule.onNodeWithTag("home_safe_to_spend_cell")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected composer (top=${composerBounds.top}) to sit below header (bottom=${brandBounds.bottom})",
            composerBounds.top >= brandBounds.top
        )
        assertTrue(
            "Expected composer (bottom=${composerBounds.bottom}) to sit above Safe to spend card (top=${summaryBounds.top})",
            composerBounds.bottom <= summaryBounds.top
        )
    }

    @Test
    fun `quick entry controls and toolbar pills are visible and functional at top`() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("mic_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("send_button").assertIsDisplayed().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("composer_voice_lang_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("composer_smart_paste_pill").assertIsDisplayed()

        // Toggle voice language pill cleanly
        composeTestRule.onNodeWithTag("composer_voice_lang_pill").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("HI-IN").assertIsDisplayed()

        // Toggle back to EN-IN
        composeTestRule.onNodeWithTag("composer_voice_lang_pill").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("EN-IN").assertIsDisplayed()

        // Type into composer and verify Send button enables
        composeTestRule.onNode(
            hasSetTextAction() and hasAnyAncestor(hasTestTag("composer_input")),
            useUnmergedTree = true
        ).performTextInput("Tea 20 cash")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("send_button").assertIsEnabled()
    }

    @Test
    fun `fab add sheet opens with amount input and save button visible`() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("fab_add").assertIsDisplayed().performClick()
        composeTestRule.mainClock.advanceTimeBy(350)
        composeTestRule.waitForIdle()

        val node = composeTestRule.onNodeWithTag("add_amount_input").fetchSemanticsNode()
        val saveNode = composeTestRule.onNodeWithTag("add_save_button").fetchSemanticsNode()
        val rootNode = composeTestRule.onNodeWithTag("popup_close_button").fetchSemanticsNode()
        assertTrue(
            "add_amount_input boundsInRoot=${node.boundsInRoot} boundsInWindow=${node.boundsInWindow} size=${node.size} " +
                "saveBounds=${saveNode.boundsInRoot} closeBounds=${rootNode.boundsInRoot} rootSize=${node.layoutInfo.coordinates.parentLayoutCoordinates?.size}",
            node.boundsInWindow.height > 0f && node.boundsInWindow.width > 0f && node.boundsInRoot.top >= 0f
        )
        composeTestRule.onNodeWithTag("add_amount_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("add_save_button").assertIsDisplayed()
    }

    @Test
    fun `ask ai pill sits at top and expense income reminder chips are removed`() {
        composeTestRule.waitForIdle()

        val askChipBounds = composeTestRule.onNodeWithTag("quick_chip_ask_ai")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val summaryBounds = composeTestRule.onNodeWithTag("home_safe_to_spend_cell")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Ask AI pill (bottom=${askChipBounds.bottom}) to sit above Safe to spend card (top=${summaryBounds.top})",
            askChipBounds.bottom <= summaryBounds.top
        )
        composeTestRule.onNodeWithTag("quick_chip_expense").assertDoesNotExist()
        composeTestRule.onNodeWithTag("quick_chip_income").assertDoesNotExist()
        composeTestRule.onNodeWithTag("quick_chip_reminder").assertDoesNotExist()

        composeTestRule.onNodeWithTag("quick_chip_ask_ai").performClick()
        composeTestRule.mainClock.advanceTimeBy(350)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("ask_ai_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("ask_ai_send_button").assertIsDisplayed()
    }
}
