package com.example

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h390dp-land")
class MediaExportUiRobolectricTests {

    val composeTestRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val ruleChain: org.junit.rules.RuleChain = org.junit.rules.RuleChain
        .outerRule(object : org.junit.rules.ExternalResource() {
            override fun before() {
                clearProjectsDir()
            }

            override fun after() {
                clearProjectsDir()
            }

            private fun clearProjectsDir() {
                val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
                kotlinx.coroutines.runBlocking {
                    com.example.data.ProjectStore.clearAllProjects(ctx)
                }
                com.example.data.ThemePreferenceStore.setDarkMode(ctx, true)
            }
        })
        .around(composeTestRule)

    @Test
    fun `export screen image and video tab displays live preview format scale and mp4 actions`() {
        composeTestRule.waitForIdle()

        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            composeTestRule.onAllNodesWithTag("library_projects_grid").fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodesWithText("0 project(s)").fetchSemanticsNodes().isEmpty()
        }

        composeTestRule.onNodeWithTag("library_projects_grid")
            .performScrollToNode(hasTestTag("project_card_sample-park-butterfly"))
        composeTestRule.onNodeWithTag("project_card_sample-park-butterfly").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            Thread.sleep(50)
            composeTestRule.onAllNodesWithTag("studio_export_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("studio_export_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            Thread.sleep(50)
            composeTestRule.onAllNodesWithTag("export_mode_media_tab").fetchSemanticsNodes().isNotEmpty()
        }

        // Switch to Image & Video export tab
        composeTestRule.onNodeWithTag("export_mode_media_tab").performClick()
        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            Thread.sleep(50)
            composeTestRule.onAllNodesWithTag("export_media_preview_image").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        // Verify controls and preview sit side-by-side in landscape
        val saveImgBounds = composeTestRule.onNodeWithTag("export_save_image_button").fetchSemanticsNode().boundsInRoot
        val previewBounds = composeTestRule.onNodeWithTag("export_media_preview_image").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Landscape media preview should sit to the right of export controls (saveRight=${saveImgBounds.right}, previewLeft=${previewBounds.left})",
            previewBounds.left >= saveImgBounds.right - 4f
        )

        // Toggle JPG format & 720p resolution preset and verify button label updates
        composeTestRule.onNodeWithTag("export_format_jpg").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("export_scale_HD_720").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Save JPG", substring = true).assertExists()
        composeTestRule.onNodeWithTag("export_share_image_button").assertExists()
        composeTestRule.onNodeWithTag("export_save_video_button").performScrollTo().assertExists()
        composeTestRule.onNodeWithTag("export_share_video_button").performScrollTo().assertExists()
        composeTestRule.onNodeWithTag("export_media_time_slider").assertExists()

        // Switch back to OpenCode AI Spec tab cleanly
        composeTestRule.onNodeWithTag("export_mode_opencode_tab").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("export_file_content_text").assertExists()
    }
}
