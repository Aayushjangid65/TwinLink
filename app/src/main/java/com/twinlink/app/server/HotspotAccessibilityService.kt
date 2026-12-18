package com.twinlink.app.server

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

class HotspotAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var pendingDesiredState: Boolean? = null
    private var pendingResult: CompletableDeferred<Pair<Boolean, String>>? = null
    private var toggleAttempted = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val desired = pendingDesiredState ?: return
        if (toggleAttempted) return

        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != "com.android.settings") return

        tryPerformToggle(root, desired)
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    suspend fun toggleHotspot(turnOn: Boolean): Pair<Boolean, String> {
        val deferred = CompletableDeferred<Pair<Boolean, String>>()
        pendingDesiredState = turnOn
        pendingResult = deferred
        toggleAttempted = false

        mainHandler.post {
            openSamsungHotspotSettings()
        }

        mainHandler.postDelayed({
            if (!toggleAttempted && pendingDesiredState == turnOn) {
                rootInActiveWindow?.let { root ->
                    if (root.packageName?.toString() == "com.android.settings") {
                        tryPerformToggle(root, turnOn)
                    }
                }
            }
        }, 900L)

        return withTimeoutOrNull(10_000L) {
            deferred.await()
        } ?: run {
            clearPending()
            performGlobalAction(GLOBAL_ACTION_HOME)
            false to "Timed out waiting for Samsung Hotspot toggle in Settings."
        }
    }

    private fun openSamsungHotspotSettings() {
        val candidates = listOf(
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.android.settings.Settings\$TetherSettingsActivity"
                )
            },
            Intent().apply {
                component = ComponentName(
                    "com.android.settings",
                    "com.samsung.android.settings.wifi.mobileap.WifiApSettings"
                )
            },
            Intent(Settings.ACTION_WIRELESS_SETTINGS)
        )

        for (candidate in candidates) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            if (candidate.resolveActivity(packageManager) != null) {
                startActivity(candidate)
                return
            }
        }
    }

    private fun tryPerformToggle(root: AccessibilityNodeInfo, desiredState: Boolean) {
        val switchNode = findHotspotSwitchNode(root) ?: return
        toggleAttempted = true

        val currentlyChecked = switchNode.isChecked
        if (currentlyChecked == desiredState) {
            val stateText = if (desiredState) "ON" else "OFF"
            finishWithResult(true, "Mobile Hotspot was already $stateText.")
            return
        }

        val clicked = clickNodeOrParent(switchNode)
        if (clicked) {
            val stateText = if (desiredState) "ON" else "OFF"
            finishWithResult(true, "Mobile Hotspot toggled $stateText.")
        } else {
            finishWithResult(false, "Found Hotspot switch but could not click it.")
        }
    }

    private fun findHotspotSwitchNode(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        val allSwitches = mutableListOf<AccessibilityNodeInfo>()
        collectSwitches(root, allSwitches)
        if (allSwitches.isEmpty()) return null

        for (node in allSwitches) {
            val desc = buildString {
                append(node.text ?: "")
                append(" ")
                append(node.contentDescription ?: "")
                append(" ")
                append(node.parent?.let { collectRowText(it) } ?: "")
            }.lowercase()

            if (desc.contains("hotspot") || desc.contains("mobile ap") || desc.contains("tethering")) {
                return node
            }
        }
        return allSwitches.firstOrNull()
    }

    private fun collectSwitches(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        val cls = node.className?.toString().orEmpty()
        if (node.isCheckable && (cls.contains("Switch", ignoreCase = true) || cls.contains("Toggle", ignoreCase = true))) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collectSwitches(it, out) }
        }
    }

    private fun collectRowText(node: AccessibilityNodeInfo): String {
        val sb = StringBuilder()
        if (!node.text.isNullOrBlank()) sb.append(node.text).append(" ")
        if (!node.contentDescription.isNullOrBlank()) sb.append(node.contentDescription).append(" ")
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child ->
                if (!child.text.isNullOrBlank()) sb.append(child.text).append(" ")
            }
        }
        return sb.toString()
    }

    private fun clickNodeOrParent(node: AccessibilityNodeInfo): Boolean {
        if (node.isClickable && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 4) {
            if (parent.isClickable && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return true
            }
            parent = parent.parent
            depth++
        }
        return false
    }

    private fun finishWithResult(success: Boolean, message: String) {
        val resultTarget = pendingResult
        clearPending()
        mainHandler.postDelayed({
            performGlobalAction(GLOBAL_ACTION_HOME)
            resultTarget?.complete(success to message)
        }, 700L)
    }

    private fun clearPending() {
        pendingDesiredState = null
        pendingResult = null
        toggleAttempted = false
    }

    companion object {
        @Volatile
        var instance: HotspotAccessibilityService? = null
            private set

        fun isEnabled(context: Context): Boolean {
            if (instance != null) return true
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val expectedName = ComponentName(context, HotspotAccessibilityService::class.java).flattenToString()
            return enabledServices.split(':').any { it.equals(expectedName, ignoreCase = true) }
        }
    }
}
