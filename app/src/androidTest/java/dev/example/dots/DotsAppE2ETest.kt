package dev.example.dots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DotsAppE2ETest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun navigationAndAddProvider_masksApiKeyAndShowsActiveProfile() {
        composeRule.onNodeWithText("Chat").assertIsDisplayed()
        composeRule.onNodeWithText("Settings").performClick()

        composeRule.onNodeWithText("Provider Profiles").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Add provider").performClick()

        composeRule.onNodeWithText("Name").performScrollTo().performTextInput("Test OpenAI")
        composeRule.onNodeWithText("API Key").performScrollTo().performTextInput("sk-testkey9999")
        composeRule.onNodeWithText("Model Name").performScrollTo().performTextInput("gpt-4o-mini")
        composeRule.onNodeWithText("Save").performClick()

        // AndroidKeystore key generation + DataStore write completes asynchronously.
        composeRule.waitUntil(timeoutMillis = 10_000) {
            composeRule.onAllNodesWithText("API key: sk-t••••9999")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Test OpenAI").assertIsDisplayed()
        composeRule.onNodeWithText("API key: sk-t••••9999").assertIsDisplayed()

        composeRule.onNodeWithText("Chat").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("Test OpenAI · gpt-4o-mini")
                .fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Test OpenAI · gpt-4o-mini").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Conversations").performClick()
        composeRule.onNodeWithText("Conversations").assertIsDisplayed()
    }
}
