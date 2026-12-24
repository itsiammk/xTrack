package com.example

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.example.ui.components.LocalHostImeBottomPx
import com.example.ui.components.XButton
import com.example.ui.components.XDialog
import com.example.ui.components.XInput
import com.example.ui.components.XSheet
import com.example.ui.theme.XTrackTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w412dp-h800dp-xhdpi")
class ModalKeyboardTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `xsheet lifts above host ime inset even when dialog window reports zero ime`() {
        val imeHeightDp = 320.dp
        var bottomNoIme = 0f
        var bottomWithIme = 0f

        var imeOpen by mutableStateOf(false)

        composeTestRule.setContent {
            XTrackTheme {
                val imePx = if (imeOpen) with(LocalDensity.current) { imeHeightDp.roundToPx() } else 0
                CompositionLocalProvider(LocalHostImeBottomPx provides imePx) {
                    XSheet(
                        onDismiss = {},
                        title = "Gemini API key",
                        subtitle = "Optional. Encrypted with Android Keystore.",
                        scrollable = true
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            XInput(
                                value = "",
                                onValueChange = {},
                                label = "Your Gemini API key",
                                placeholder = "Paste key from Google AI Studio (AIza…)",
                                modifier = Modifier.testTag("settings_gemini_api_key_input")
                            )
                            XButton(
                                onClick = {},
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_gemini_api_key_save")
                            ) {
                                Text("Encrypt & save API key")
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(350)
        composeTestRule.waitForIdle()
        bottomNoIme = composeTestRule.onNodeWithTag("settings_gemini_api_key_save")
            .fetchSemanticsNode()
            .boundsInRoot
            .bottom

        // Simulate soft keyboard opening on the host Activity while Dialog reports ime = 0
        composeTestRule.runOnIdle { imeOpen = true }
        composeTestRule.mainClock.advanceTimeBy(100)
        composeTestRule.waitForIdle()
        bottomWithIme = composeTestRule.onNodeWithTag("settings_gemini_api_key_save")
            .fetchSemanticsNode()
            .boundsInRoot
            .bottom

        val expectedLiftPx = with(composeTestRule.density) { (imeHeightDp - 40.dp).toPx() }
        val actualLiftPx = bottomNoIme - bottomWithIme
        assertTrue(
            "Expected modal Save button to lift above keyboard by at least $expectedLiftPx px, " +
                "but bottomNoIme=$bottomNoIme bottomWithIme=$bottomWithIme (lift=$actualLiftPx)",
            actualLiftPx >= expectedLiftPx
        )
    }

    @Test
    fun `gemini api key sheet stays scrollable and editable with large keyboard open`() {
        val imeHeightDp = 440.dp
        var keyText by mutableStateOf("")

        composeTestRule.setContent {
            XTrackTheme {
                val imePx = with(LocalDensity.current) { imeHeightDp.roundToPx() }
                CompositionLocalProvider(LocalHostImeBottomPx provides imePx) {
                    XSheet(
                        onDismiss = {},
                        title = "Gemini API key",
                        subtitle = "Optional. Encrypted with Android Keystore AES-256-GCM and excluded from all backups.",
                        scrollable = true
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            XInput(
                                value = keyText,
                                onValueChange = { keyText = it },
                                label = "Your Gemini API key",
                                placeholder = "Paste key from Google AI Studio (AIza…)",
                                modifier = Modifier.testTag("settings_gemini_api_key_input")
                            )
                            XButton(
                                onClick = {},
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_gemini_api_key_test")
                            ) {
                                Text("Test pasted key")
                            }
                            XButton(
                                onClick = {},
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_gemini_api_key_save")
                            ) {
                                Text("Encrypt & save API key")
                            }
                            XButton(
                                onClick = {},
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("settings_gemini_api_key_clear")
                            ) {
                                Text("Remove key & use built-in AI")
                            }
                        }
                    }
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(350)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_gemini_api_key_input")
            .performScrollTo()
            .assertIsDisplayed()

        composeTestRule.onNode(
            hasSetTextAction() and hasAnyAncestor(hasTestTag("settings_gemini_api_key_input")),
            useUnmergedTree = true
        ).performTextInput("AIzaTest123456")
        composeTestRule.waitForIdle()

        assertTrue("Expected keyText to update", keyText == "AIzaTest123456")

        composeTestRule.onNodeWithTag("settings_gemini_api_key_save")
            .performScrollTo()
            .assertIsDisplayed()

        val saveNode = composeTestRule.onNodeWithTag("settings_gemini_api_key_save").fetchSemanticsNode()
        val windowHeightPx = with(composeTestRule.density) { 800.dp.toPx() }
        val imeTopPx = windowHeightPx - with(composeTestRule.density) { imeHeightDp.toPx() }
        assertTrue(
            "Expected Save button (bottom=${saveNode.boundsInRoot.bottom}) to sit above keyboard top ($imeTopPx)",
            saveNode.boundsInRoot.bottom <= imeTopPx + 1f
        )
    }

    @Test
    fun `xdialog lifts above host ime inset`() {
        val imeHeightDp = 320.dp
        var imeOpen by mutableStateOf(false)

        composeTestRule.setContent {
            XTrackTheme {
                val imePx = if (imeOpen) with(LocalDensity.current) { imeHeightDp.roundToPx() } else 0
                CompositionLocalProvider(LocalHostImeBottomPx provides imePx) {
                    XDialog(
                        title = "Confirm action",
                        description = "Are you sure you want to continue?",
                        confirmLabel = "Confirm",
                        onConfirm = {},
                        onDismiss = {}
                    )
                }
            }
        }

        composeTestRule.mainClock.advanceTimeBy(300)
        composeTestRule.waitForIdle()
        val bottomNoIme = composeTestRule.onNodeWithText("Confirm")
            .fetchSemanticsNode()
            .boundsInRoot
            .bottom

        composeTestRule.runOnIdle { imeOpen = true }
        composeTestRule.mainClock.advanceTimeBy(100)
        composeTestRule.waitForIdle()
        val bottomWithIme = composeTestRule.onNodeWithText("Confirm")
            .fetchSemanticsNode()
            .boundsInRoot
            .bottom

        assertTrue(
            "Expected XDialog to lift upward when keyboard opens (noIme=$bottomNoIme, withIme=$bottomWithIme)",
            bottomWithIme < bottomNoIme
        )
    }
}
