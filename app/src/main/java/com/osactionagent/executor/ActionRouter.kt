package com.osactionagent.executor

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.osactionagent.router.ActionSchema
import kotlinx.coroutines.delay

/**
 * C3 — Structured Action Router / ActionExecutor (context file 02).
 *
 * Executes an [ActionSchema] against the active window with a Polling &
 * Retry Guard: the target is re-searched every 150 ms for up to
 * 3,000 ms before the action fails, tolerating slow app loads and
 * animations. Supported execution types: CLICK, INPUT_TEXT,
 * SCROLL_FORWARD, SCROLL_BACKWARD.
 *
 * Node lifecycle: every node obtained from find/root calls is recycled
 * before returning; the service's root is re-fetched per poll attempt
 * and recycled after each attempt.
 */
class ActionRouter(
    private val service: AccessibilityService,
    private val pollIntervalMs: Long = POLL_INTERVAL_MS,
    private val timeoutMs: Long = TIMEOUT_MS
) {
    suspend fun execute(action: ActionSchema): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        var attempt = 0
        while (true) {
            attempt++
            val succeeded = tryExecuteOnce(action)
            if (succeeded) {
                Log.d(TAG, "[ACTION] ${action.executionType} target=${action.targetId} succeeded on attempt $attempt")
                return true
            }
            if (System.currentTimeMillis() + pollIntervalMs >= deadline) {
                Log.e(TAG, "[ACTION] ${action.executionType} target=${action.targetId} FAILED after $attempt attempts (${timeoutMs}ms guard)")
                return false
            }
            delay(pollIntervalMs)
        }
    }

    private fun tryExecuteOnce(action: ActionSchema): Boolean {
        val root = service.rootInActiveWindow ?: return false
        try {
            return when (action.executionType) {
                "CLICK" -> executeClick(root, action)
                "INPUT_TEXT" -> executeInput(root, action)
                "SCROLL_FORWARD" -> executeScroll(root, action, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                "SCROLL_BACKWARD" -> executeScroll(root, action, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                else -> {
                    Log.e(TAG, "[ACTION] Unknown executionType: ${action.executionType}")
                    false
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "[ACTION] ${action.executionType} attempt threw; will retry within guard.", e)
            return false
        } finally {
            root.recycle()
        }
    }

    private fun findTarget(root: AccessibilityNodeInfo, targetId: String?): AccessibilityNodeInfo? {
        if (targetId == null) return null
        val matches = root.findAccessibilityNodeInfosByViewId(targetId)
        return matches?.firstOrNull()
    }

    private fun executeClick(root: AccessibilityNodeInfo, action: ActionSchema): Boolean {
        val target = findTarget(root, action.targetId)
        if (target != null) {
            try {
                // Walk up to the nearest clickable ancestor if needed.
                var node: AccessibilityNodeInfo? = target
                var hops = 0
                while (node != null && hops < 5) {
                    if (node.isClickable) {
                        return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                    val parent = node.parent
                    if (node !== target && node !== root) node.recycle()
                    node = parent
                    hops++
                }
                // Not clickable: tap the centre of its bounds via gesture.
                val rect = Rect().also { target.getBoundsInScreen(it) }
                if (!rect.isEmpty) return tapAt(rect.centerX(), rect.centerY())
                return false
            } finally {
                target.recycle()
            }
        }
        // Coordinate fallback only when the schema carries coordinates.
        val x = action.x
        val y = action.y
        if (x != null && y != null) return tapAt(x, y)
        return false
    }

    private fun executeInput(root: AccessibilityNodeInfo, action: ActionSchema): Boolean {
        val text = action.textData ?: return false
        val target = findTarget(root, action.targetId) ?: return false
        try {
            if (!target.isEditable) {
                target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            }
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } finally {
            target.recycle()
        }
    }

    private fun executeScroll(root: AccessibilityNodeInfo, action: ActionSchema, scrollAction: Int): Boolean {
        val target = findTarget(root, action.targetId)
        if (target != null) {
            try {
                if (target.isScrollable) return target.performAction(scrollAction)
            } finally {
                target.recycle()
            }
        }
        // Full-screen scroll: first scrollable node in the tree.
        val scrollable = findFirstScrollable(root) ?: return false
        try {
            return scrollable.performAction(scrollAction)
        } finally {
            if (scrollable !== root) scrollable.recycle()
        }
    }

    private fun findFirstScrollable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isScrollable) return node
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null } ?: continue
            val found = findFirstScrollable(child)
            if (found != null) {
                if (found !== child) child.recycle()
                return found
            }
            child.recycle()
        }
        return null
    }

    private fun tapAt(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, TAP_DURATION_MS))
            .build()
        return service.dispatchGesture(gesture, null, null)
    }

    companion object {
        private const val TAG = "ActionRouter"
        const val POLL_INTERVAL_MS = 150L
        const val TIMEOUT_MS = 3000L
        private const val TAP_DURATION_MS = 60L
    }
}
