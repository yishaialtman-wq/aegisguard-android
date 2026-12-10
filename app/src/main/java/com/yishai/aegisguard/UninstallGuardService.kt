package com.yishai.aegisguard

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class UninstallGuardService : AccessibilityService() {

    private val threeDaysMs = 3L * 24L * 60L * 60L * 1000L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val root = rootInActiveWindow ?: return
        val mentionsApp = containsText(root, "AegisGuard")
        val hasDestructiveAction =
            containsText(root, "Uninstall") || containsText(root, "Force stop")

        if (!mentionsApp || !hasDestructiveAction) return

        val prefs = getSharedPreferences("aegis_prefs", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        var requestStart = prefs.getLong("uninstall_request_ms", 0L)

        if (requestStart == 0L) {
            requestStart = now
            prefs.edit().putLong("uninstall_request_ms", requestStart).apply()
            performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }

        val elapsed = now - requestStart
        if (elapsed < threeDaysMs) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }
    }

    private fun containsText(node: AccessibilityNodeInfo?, target: String): Boolean {
        if (node == null) return false
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        if (text.contains(target, ignoreCase = true) || desc.contains(target, ignoreCase = true)) {
            return true
        }
        for (i in 0 until node.childCount) {
            if (containsText(node.getChild(i), target)) {
                return true
            }
        }
        return false
    }

    override fun onInterrupt() = Unit
}
