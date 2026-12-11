// Copyright 2026, compose-coui-ui contributors
// SPDX-License-Identifier: Apache-2.0
package io.github.suqi8.coui.kmp.blur

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.InspectorInfo
import io.github.suqi8.coui.kmp.blur.internal.recordLayer

/**
 * Captures the content of this composable into the given [LayerBackdrop]'s graphics layer.
 * Place this modifier on the container whose content should appear as the blurred background.
 *
 * @param backdrop The [LayerBackdrop] whose graphics layer records this composable's content.
 * @param drawRecordedContent Draw the recorded layer directly when it is also the visible content.
 */
fun Modifier.layerBackdrop(backdrop: LayerBackdrop, drawRecordedContent: Boolean = false): Modifier =
    this then LayerBackdropElement(backdrop, drawRecordedContent)

private class LayerBackdropElement(
    val backdrop: LayerBackdrop,
    val drawRecordedContent: Boolean,
) : ModifierNodeElement<LayerBackdropNode>() {

    override fun create(): LayerBackdropNode = LayerBackdropNode(backdrop, drawRecordedContent)

    override fun update(node: LayerBackdropNode) {
        if (node.backdrop !== backdrop) {
            node.backdrop.layerCoordinates = null
            node.backdrop = backdrop
        }
        node.drawRecordedContent = drawRecordedContent
        node.invalidateDraw()
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "layerBackdrop"
        properties["backdrop"] = backdrop
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LayerBackdropElement) return false
        return backdrop == other.backdrop && drawRecordedContent == other.drawRecordedContent
    }

    override fun hashCode(): Int = 31 * backdrop.hashCode() + drawRecordedContent.hashCode()
}

private class LayerBackdropNode(
    var backdrop: LayerBackdrop,
    var drawRecordedContent: Boolean,
) : Modifier.Node(),
    DrawModifierNode,
    GlobalPositionAwareModifierNode {

    override fun ContentDrawScope.draw() {
        if (!drawRecordedContent) drawContent()
        recordLayer(backdrop.graphicsLayer) { backdrop.onDraw(this@draw) }
        if (drawRecordedContent) drawLayer(backdrop.graphicsLayer)
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        if (coordinates.isAttached) {
            backdrop.layerCoordinates = coordinates
        }
    }

    override fun onDetach() {
        backdrop.layerCoordinates = null
    }
}
