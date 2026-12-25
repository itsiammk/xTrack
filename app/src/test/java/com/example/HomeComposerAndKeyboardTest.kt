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
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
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
    fun `home renders header then financial overview then quick capture composer`() {
        composeTestRule.waitForIdle()

        val brandBounds = composeTestRule.onNodeWithTag("home_brand_wordmark")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val summaryBounds = composeTestRule.onNodeWithTag("home_safe_to_spend_cell")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val composerBounds = composeTestRule.onNodeWithTag("composer_input")
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()

        assertTrue(
            "Expected Financial overview (top=${summaryBounds.top}) to sit below header (bottom=${brandBounds.bottom})",
            summaryBounds.top >= brandBounds.top
        )
        assertTrue(
            "Expected composer (top=${composerBounds.top}) to sit below Financial overview (bottom=${summaryBounds.bottom})",
            composerBounds.top >= summaryBounds.bottom
        )
    }

    @Test
    fun `quick entry controls show contextual send and more menu items`() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("mic_button").assertIsDisplayed()
        // Send button stays hidden while input is blank and appears once text is entered.
        composeTestRule.onNodeWithTag("send_button").assertDoesNotExist()
        composeTestRule.onNodeWithTag("composer_more_button").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("composer_voice_lang_pill").assertIsDisplayed()
        composeTestRule.onNodeWithTag("composer_smart_paste_pill").assertIsDisplayed()

        // Toggle voice language cleanly from More menu
        composeTestRule.onNodeWithTag("composer_voice_lang_pill").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("composer_more_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Voice language: HI-IN (Switch to EN-IN)").assertIsDisplayed()

        // Toggle back to EN-IN
        composeTestRule.onNodeWithTag("composer_voice_lang_pill").performClick()
        composeTestRule.waitForIdle()

        // Type into composer and verify contextual Send button appears and is enabled
        composeTestRule.onNode(
            hasSetTextAction() and hasAnyAncestor(hasTestTag("composer_input")),
            useUnmergedTree = true
        ).performTextInput("Tea 20 cash")
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("send_button").assertIsDisplayed().assertIsEnabled()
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
    fun `ask ai pill works in composer and expense income reminder chips are removed`() {
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("quick_chip_ask_ai").assertIsDisplayed()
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
