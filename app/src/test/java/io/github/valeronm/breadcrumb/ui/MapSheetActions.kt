package io.github.valeronm.breadcrumb.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction

internal fun ComposeTestRule.pageHeight(): Float = onRoot().fetchSemanticsNode().boundsInRoot.height

internal fun ComposeTestRule.expandSheet() {
    onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Expand)).performSemanticsAction(SemanticsActions.Expand)
    waitForIdle()
}

internal fun ComposeTestRule.collapseSheet() {
    onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Collapse)).performSemanticsAction(SemanticsActions.Collapse)
    waitForIdle()
}
