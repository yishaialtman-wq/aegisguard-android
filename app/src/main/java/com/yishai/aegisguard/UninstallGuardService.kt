package com.yishai.aegisguard

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * Guards every Settings path that can turn protection off, not just the
 * Accessibility page. Fixes the two bypasses seen in testing:
 *  1. Security & privacy -> Privacy controls -> "Remove access"
 *     (one tap turned the accessibility service off)
 *  2. Device admin -> Deactivate -> OK
 *     (the wait warning was shown but nothing enforced it)
 *
 * While protection is on and the wait has not finished, any of these
 * screens sends the user Home immediately.
 */
class UninstallGuardService : AccessibilityService() {

    // Screens that can remove protection. Matched against visible text.
    private val dangerousPhrases = listOf(
        "Remove access",                 // Privacy controls card (hole 1)
        "Review app with full device access",
        "Privacy controls",
        "Deactivate this device admin",  // device admin (hole 2)
        "Deactivate",
        "Device admin apps",
        "Uninstall",
        "Force stop"
    )

    // Only act inside Settings / permission screens, never in other apps.
    private val guardedPackages = setOf(
        "com.android.settings",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    private var lastBlockMs = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg !in guardedPackages) return

        val prefs = getSharedPreferences("aegis_prefs", MODE_PRIVATE)
        // Respect an explicit protection-off state if the app stores one.
        val protectionOn = prefs.getBoolean("protection_on",
            prefs.getBoolean("guard_enabled", true))
        if (!protectionOn) return

        // Wait finished? An explicit unlock time wins; otherwise fall back
        // to the original uninstall-request timestamp + wait length.
        val now = System.currentTimeMillis()
        val waitUntil = prefs.getLong("wait_until_ms", 0L)
        if (waitUntil > 0L && now >= waitUntil) return
        val requestStart = prefs.getLong("uninstall_request_ms", 0L)
        val waitMs = prefs.getLong("wait_ms", 16L * 60L * 60L * 1000L) // 16 hours
        if (requestStart > 0L && now - requestStart >= waitMs) return

        val root = rootInActiveWindow ?: return
        val mentionsApp = containsText(root, "AegisGuard") ||
            containsText(root, "Hinge")
        if (!mentionsApp) return

        val dangerous = dangerousPhrases.any { containsText(root, it) } ||
            // Accessibility toggle page for this app
            (containsText(root, "Accessibility") && containsText(root, "Use AegisGuard")) ||
            (containsText(root, "Accessibility") && containsText(root, "Use Hinge"))
        if (!dangerous) return

        // Start the wait clock on first attempt, then block every time.
        if (requestStart == 0L) {
            prefs.edit().putLong("uninstall_request_ms", now).apply()
        }
        if (now - lastBlockMs > 1500L) {
            lastBlockMs = now
            Toast.makeText(this,
                "Protection is on. This stays locked until the wait finishes.",
                Toast.LENGTH_LONG).show()
        }
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun containsText(node: AccessibilityNodeInfo?, target: String): Boolean {
        if (node == null) return false
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        if (text.contains(target, ignoreCase = true) ||
            desc.contains(target, ignoreCase = true)) return true
        for (i in 0 until node.childCount) {
            if (containsText(node.getChild(i), target)) return true
        }
        return false
    }

    override fun onInterrupt() = Unit
}
