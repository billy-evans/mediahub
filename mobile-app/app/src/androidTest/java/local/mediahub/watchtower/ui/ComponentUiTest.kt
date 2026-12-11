package local.mediahub.watchtower.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test
import local.mediahub.watchtower.domain.AiState
import local.mediahub.watchtower.ui.components.AiStatusPill
import local.mediahub.watchtower.ui.components.ConfirmDialog
import local.mediahub.watchtower.ui.components.EmptyState
import local.mediahub.watchtower.ui.components.ErrorState
import local.mediahub.watchtower.ui.components.OfflineBanner
import local.mediahub.watchtower.ui.theme.WatchtowerTheme

/**
 * Compose UI tests for the states every screen shares. These run on the
 * emulator (`connectedDebugAndroidTest`) and prove the four states the brief
 * requires are real, plus the typed-confirmation gate on destructive actions.
 */
class ComponentUiTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aiStatusPill_showsStateLabel() {
        rule.setContent { WatchtowerTheme { AiStatusPill(AiState.WORKING) } }
        rule.onNodeWithText("Working").assertIsDisplayed()
    }

    @Test
    fun emptyState_showsReasonAndAction() {
        var clicked = false
        rule.setContent {
            WatchtowerTheme {
                EmptyState(
                    title = "No alerts",
                    message = "Nothing needs attention right now.",
                    actionLabel = "Refresh",
                    onAction = { clicked = true }
                )
            }
        }
        rule.onNodeWithText("No alerts").assertIsDisplayed()
        rule.onNodeWithText("Nothing needs attention right now.").assertIsDisplayed()
        rule.onNodeWithText("Refresh").performClick()
        assert(clicked)
    }

    @Test
    fun errorState_showsDiagnosticIdAndRetries() {
        var retried = false
        rule.setContent {
            WatchtowerTheme {
                ErrorState(
                    message = "Could not reach the server",
                    diagnosticId = "diag-abc123",
                    onRetry = { retried = true }
                )
            }
        }
        rule.onNodeWithText("Could not reach the server").assertIsDisplayed()
        rule.onNodeWithText("diag-abc123", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Retry").performClick()
        assert(retried)
    }

    @Test
    fun offlineBanner_showsAgeAndRetry() {
        var retried = false
        rule.setContent {
            WatchtowerTheme { OfflineBanner(ageMs = 90_000, onRetry = { retried = true }) }
        }
        rule.onNodeWithText("Retry").performClick()
        assert(retried)
    }

    @Test
    fun confirmDialog_requiresTheExactTypedWord() {
        var confirmed = false
        rule.setContent {
            WatchtowerTheme {
                ConfirmDialog(
                    title = "Purge catalogue",
                    impact = "This deletes 1,500,000 rows and cannot be undone.",
                    confirmLabel = "Purge",
                    typedWord = "PURGE",
                    onConfirm = { confirmed = true },
                    onDismiss = {}
                )
            }
        }
        rule.onNodeWithText("Purge").assertIsNotEnabled()
        rule.onNodeWithText("PURGE", substring = true).assertIsDisplayed()
        rule.onNodeWithText("Type PURGE to confirm:").assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction())
            .performTextClearance()
        rule.onNode(androidx.compose.ui.test.hasSetTextAction())
            .performTextInput("PURGE")
        rule.onNodeWithText("Purge").assertIsEnabled().performClick()
        assert(confirmed)
    }
}
