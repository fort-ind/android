package com.fortind.zenith.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.fortind.zenith.ui.theme.ZenithTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WebhookSecretSectionTest {
    @get:Rule
    val rule = createComposeRule()

    private var secret by mutableStateOf("saved-secret")

    private fun show(initial: String, saved: String?) {
        secret = initial
        rule.setContent {
            ZenithTheme { WebhookSecretSection(secret = secret, savedSecret = saved, onSecretChange = { secret = it }) }
        }
    }

    @Test
    fun theSecretCanBeShownButNotTyped() {
        show("saved-secret", "saved-secret")

        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        rule.onNodeWithContentDescription("Secret hidden").assertExists()
        rule.onNodeWithContentDescription("Show secret").performClick()
        rule.onNodeWithTag("webhooks:secret").assertTextEquals("saved-secret")
    }

    @Test
    fun replacingASavedSecretAsksFirst() {
        show("saved-secret", "saved-secret")

        rule.onNodeWithText("Regenerate").performClick()
        rule.runOnIdle { assertEquals("saved-secret", secret) }
        rule.onNodeWithTag("webhooks:regenerate_confirm").performClick()
        rule.runOnIdle { assertNotEquals("saved-secret", secret) }
    }

    @Test
    fun aMissingSecretIsGeneratedOnlyOnTap() {
        show("", "")

        rule.onNodeWithText("No secret").assertExists()
        rule.onNodeWithText("Generate a secret").performClick()
        rule.runOnIdle { assertTrue(secret.isNotEmpty()) }
    }
}
