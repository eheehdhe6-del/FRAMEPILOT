package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w840dp-h390dp-land")
class LandscapeLayoutRobolectricTests {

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
    fun `landscape docks timeline and pose editor beside spacious canvas and renders two-pane export`() {
        composeTestRule.waitForIdle()

        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            composeTestRule.onAllNodesWithTag("library_projects_grid").fetchSemanticsNodes().isNotEmpty() &&
                composeTestRule.onAllNodesWithText("0 project(s)").fetchSemanticsNodes().isEmpty()
        }

        // Open seeded Animation Reel in landscape
        composeTestRule.onNodeWithTag("library_projects_grid")
            .performScrollToNode(hasTestTag("project_card_sample-park-butterfly"))
        composeTestRule.onNodeWithTag("project_card_sample-park-butterfly").performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            Thread.sleep(50)
            composeTestRule.onAllNodesWithTag("studio_drawing_canvas").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        // 1. Canvas keeps strong vertical height while TimelinePanel docks to the right side (side-by-side Row)
        val canvasBounds = composeTestRule.onNodeWithTag("studio_drawing_canvas").fetchSemanticsNode().boundsInRoot
        val timelinePlayBounds = composeTestRule.onNodeWithTag("timeline_play_pause").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Landscape canvas should keep spacious height (height=${canvasBounds.height})",
            canvasBounds.height > 200f
        )
        assertTrue(
            "Landscape timeline should dock beside canvas on the right (canvasRight=${canvasBounds.right}, playLeft=${timelinePlayBounds.left})",
            timelinePlayBounds.left >= canvasBounds.right - 4f
        )
        composeTestRule.onNodeWithTag("studio_import_image_button").assertExists()
        composeTestRule.onNodeWithTag("studio_import_video_button").assertExists()

        // 2. Open Pose Editor -> also docks side-by-side on the right in landscape
        composeTestRule.onNodeWithTag("timeline_layers_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("layer_row_layer-char-stickman").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("edit_2d_pose_button").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.onAllNodesWithTag("pose_editor_panel").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        val poseCanvasBounds = composeTestRule.onNodeWithTag("studio_drawing_canvas").fetchSemanticsNode().boundsInRoot
        val posePanelBounds = composeTestRule.onNodeWithTag("pose_editor_panel").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Landscape PoseEditorPanel should dock to the right of canvas (canvasRight=${poseCanvasBounds.right}, panelLeft=${posePanelBounds.left})",
            posePanelBounds.left >= poseCanvasBounds.right - 4f && poseCanvasBounds.height > 200f
        )
        composeTestRule.onNodeWithTag("pose_editor_done_button").performClick()
        composeTestRule.waitForIdle()

        // 3. Export screen switches to two-pane split layout (controls left, preview right)
        composeTestRule.onNodeWithTag("studio_export_button").performClick()
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            Thread.sleep(50)
            composeTestRule.onAllNodesWithTag("export_file_content_text").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        val dirCardBounds = composeTestRule.onNodeWithTag("export_direction_only_card").fetchSemanticsNode().boundsInRoot
        val previewBounds = composeTestRule.onNodeWithTag("export_file_content_text").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Landscape export preview should sit beside left options pane (cardRight=${dirCardBounds.right}, previewLeft=${previewBounds.left})",
            previewBounds.left >= dirCardBounds.right - 4f
        )
    }

    @Test
    fun `landscape docks slide deck panel beside canvas in static graphic mode`() {
        composeTestRule.waitForIdle()

        composeTestRule.waitUntil(timeoutMillis = 8_000) {
            composeTestRule.onAllNodesWithTag("new_project_button").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.onNodeWithTag("new_project_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("project_type_static_graphic").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("new_project_name_input").performScrollTo().performTextReplacement("Landscape Deck")
        composeTestRule.onNodeWithTag("start_creating_button").performScrollTo().performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            Thread.sleep(50)
            composeTestRule.onAllNodesWithTag("studio_drawing_canvas").fetchSemanticsNodes().isNotEmpty()
        }
        composeTestRule.waitForIdle()

        val canvasBounds = composeTestRule.onNodeWithTag("studio_drawing_canvas").fetchSemanticsNode().boundsInRoot
        val deckBounds = composeTestRule.onNodeWithTag("slide_deck_panel").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "Landscape SlideDeckPanel should dock beside canvas (canvasRight=${canvasBounds.right}, deckLeft=${deckBounds.left}, canvasHeight=${canvasBounds.height})",
            deckBounds.left >= canvasBounds.right - 4f && canvasBounds.height > 200f
        )
        composeTestRule.onNodeWithTag("slide_add_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("slide_indicator_pill").assertExists()
        composeTestRule.onAllNodesWithText("2/2", substring = true).fetchSemanticsNodes().let {
            assertTrue("Expected slide indicator to advance to 2/2", it.isNotEmpty())
        }
    }
}
