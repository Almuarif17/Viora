package com.snapvault.app.bubble

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.snapvault.app.MainActivity

/** Explicitly enabled by the user. This shortcut does not read screen content. */
class SnapVaultAccessibilityService : AccessibilityService() {
    private var bubble: BubbleOverlay? = null
    override fun onServiceConnected() {
        super.onServiceConnected()
        bubble = BubbleOverlay(this, onTap = { openApp() }, onLongPress = { openApp() }).also { it.show() }
    }
    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit
    override fun onDestroy() { bubble?.hide(); bubble = null; super.onDestroy() }
}
