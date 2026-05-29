package com.edge.assistant.executor

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.edge.assistant.service.EdgeAccessibilityService

object ActionExecutor {
    private const val TAG = "ActionExecutor"

    /**
     * Simulation of low-level tap at screen coordinates (x, y)
     */
    fun tapCoordinates(x: Float, y: Float): Boolean {
        val service = EdgeAccessibilityService.instance ?: return false
        Log.i(TAG, "Simulating physical tap gesture at: ($x, $y)")

        val path = Path().apply {
            moveTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()

        return service.dispatchGesture(gesture, null, null)
    }

    /**
     * Simulations of physical drag/swipe gesture (scrolling, swiping)
     */
    fun swipeCoordinates(startX: Float, startY: Float, endX: Float, endY: Float, duration: Long = 300): Boolean {
        val service = EdgeAccessibilityService.instance ?: return false
        Log.i(TAG, "Simulating slide gesture: ($startX,$startY) -> ($endX, $endY)")

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, duration))
            .build()

        return service.dispatchGesture(gesture, null, null)
    }

    /**
     * Simulates global buttons: Back, Home, Recents
     */
    fun performGlobalAction(actionId: Int): Boolean {
        val service = EdgeAccessibilityService.instance ?: return false
        Log.i(TAG, "Executing Global Action ID: $actionId")
        return service.performGlobalAction(actionId)
    }

    /**
     * Find and click node matching a word or UI identifier description
     */
    fun clicksNodeLabel(query: String): Boolean {
        val service = EdgeAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        
        val foundNodes = findNodesByQuery(root, query)
        if (foundNodes.isNotEmpty()) {
            val node = foundNodes[0]
            Log.d(TAG, "Matched accessibility node: label=$query class=${node.className}")
            
            // Try performing native action first
            if (node.isClickable) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else {
                // Determine physical screen coordinates and simulate physical coordinates tap
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                return tapCoordinates(bounds.centerX().toFloat(), bounds.centerY().toFloat())
            }
        }
        return false
    }

    /**
     * Enter string value into active Focused edit fields
     */
    fun enterText(text: String): Boolean {
        val service = EdgeAccessibilityService.instance ?: return false
        val root = service.rootInActiveWindow ?: return false
        
        val focusedNode = findFocusedNode(root)
        if (focusedNode != null) {
            Log.d(TAG, "Sending text injection to focused element: ${focusedNode.className}")
            val arguments = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
            }
            return focusedNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
        }
        Log.e(TAG, "No editable field currently is capturing system focus.")
        return false
    }

    private fun findFocusedNode(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val result = findFocusedNode(child)
            if (result != null) return result
        }
        return null
    }

    private fun findNodesByQuery(node: AccessibilityNodeInfo, query: String): List<AccessibilityNodeInfo> {
        val resultList = mutableListOf<AccessibilityNodeInfo>()
        
        // Scan text labels, descriptions or ID elements
        val text = node.text?.toString() ?: ""
        val contentDesc = node.contentDescription?.toString() ?: ""
        val viewId = node.viewIdResourceName ?: ""

        if (text.contains(query, ignoreCase = true) || 
            contentDesc.contains(query, ignoreCase = true) ||
            viewId.contains(query, ignoreCase = true)) {
            resultList.add(node)
        }

        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            resultList.addAll(findNodesByQuery(child, query))
        }

        return resultList
    }
}
