package com.osactionagent.parser

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * C2 — View Tree Analyzer & Markdown Compiler (context file 02).
 *
 * Compiles an AccessibilityNodeInfo tree into a token-efficient flat
 * Markdown layout for the model layer:
 * - input fields  -> [Input: id]
 * - buttons       -> [Button: text/id]
 * - scrollables   -> [Scrollable: id]
 * - checkables    -> [Toggle: text/id state]
 * - other text    -> plain "- text" lines
 * Silent layouts, spacers and non-interactive structural ViewGroups are
 * not emitted (their children are still traversed). Interactive nodes
 * carry their screen bounds as @[left,top,right,bottom] so the router
 * and executor share one coordinate frame.
 *
 * Lifecycle: child nodes obtained during traversal are recycled in
 * finally blocks. The root passed in is NEVER recycled — its caller
 * owns it.
 */
class UICompiler(
    private val maxDepth: Int = 30,
    private val maxNodes: Int = 400
) {
    private var visited = 0

    fun compile(root: AccessibilityNodeInfo?): String {
        if (root == null) return ""
        visited = 0
        val sb = StringBuilder()
        traverse(root, depth = 0, sb)
        return sb.toString().trimEnd()
    }

    private fun traverse(node: AccessibilityNodeInfo, depth: Int, sb: StringBuilder) {
        if (visited >= maxNodes || depth > maxDepth) return
        visited++

        if (node.isVisibleToUser) {
            renderNode(node, depth)?.let { line -> sb.append(line).append('\n') }
        }

        val childCount = node.childCount
        for (i in 0 until childCount) {
            val child: AccessibilityNodeInfo? = try {
                node.getChild(i)
            } catch (e: Exception) {
                null // node changed mid-traversal; skip this child safely
            }
            if (child == null) continue
            try {
                traverse(child, depth + 1, sb)
            } finally {
                child.recycle()
            }
        }
    }

    /** Returns the Markdown line for this node, or null to stay silent. */
    private fun renderNode(node: AccessibilityNodeInfo, depth: Int): String? {
        val indent = "  ".repeat(depth)
        val id = node.viewIdResourceName?.takeIf { it.isNotBlank() }
        val text = node.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val desc = node.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }
        val label = text ?: desc
        val bounds = Rect().also { node.getBoundsInScreen(it) }
        val boundsSuffix = " @[${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}]"

        return when {
            node.isEditable -> "$indent[Input: ${id ?: label ?: "unnamed"}]$boundsSuffix"
            node.isScrollable -> "$indent[Scrollable: ${id ?: label ?: "unnamed"}]$boundsSuffix"
            node.isCheckable -> "$indent[Toggle: ${label ?: id ?: "unnamed"} ${if (node.isChecked) "on" else "off"}]$boundsSuffix"
            node.isClickable && (label != null || id != null) ->
                "$indent[Button: ${label ?: ""}${if (label != null && id != null) "/" else ""}${id ?: ""}]$boundsSuffix"
            label != null -> "$indent- $label"
            else -> null // silent structural node — children still traversed
        }
    }
}
