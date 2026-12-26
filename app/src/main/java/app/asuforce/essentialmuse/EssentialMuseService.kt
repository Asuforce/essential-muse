package app.asuforce.essentialmuse

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class EssentialMuseService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var lastEssentialDownMs = 0L
    private var lastTriggerMs = 0L
    private var pendingDeadlineMs = 0L
    private var chatTabClickedAtMs = 0L

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (pendingDeadlineMs == 0L) return
            if (tryActivateVoiceInput()) return
            if (SystemClock.uptimeMillis() < pendingDeadlineMs) {
                handler.postDelayed(this, POLL_INTERVAL_MS)
            } else {
                Log.w(TAG, "Timed out waiting for Muse voice input button")
                pendingDeadlineMs = 0L
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "EssentialMuseService connected")
    }

    override fun onDestroy() {
        handler.removeCallbacks(pollRunnable)
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    override fun onInterrupt() {
        handler.removeCallbacks(pollRunnable)
        pendingDeadlineMs = 0L
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val scanCode = event.scanCode
        val keyCode = event.keyCode

        if (scanCode !in IGNORED_LOG_SCAN_CODES && event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val summary = "scanCode=$scanCode keyCode=$keyCode (${KeyEvent.keyCodeToString(keyCode)})"
            lastKeySummary = summary
            Log.d(TAG, "Key DOWN: $summary")
        }

        if (scanCode != ESSENTIAL_KEY_SCAN_CODE) {
            return false
        }

        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val now = SystemClock.uptimeMillis()
            if (lastEssentialDownMs > 0L && (now - lastEssentialDownMs) <= DOUBLE_CLICK_WINDOW_MS) {
                lastEssentialDownMs = 0L
                Log.i(TAG, "Essential Key double-click detected")
                triggerMuseVoiceInput()
            } else {
                lastEssentialDownMs = now
            }
            return true
        }

        if (event.action == KeyEvent.ACTION_UP) {
            return true
        }

        return false
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (pendingDeadlineMs == 0L) return
        if (event?.packageName?.toString() == MUSE_PACKAGE) {
            tryActivateVoiceInput()
        }
    }

    fun triggerMuseVoiceInput() {
        handler.post {
            val now = SystemClock.uptimeMillis()
            if (now - lastTriggerMs < TRIGGER_DEBOUNCE_MS) {
                Log.d(TAG, "Trigger ignored (debounce)")
                return@post
            }
            lastTriggerMs = now
            pendingDeadlineMs = now + MAX_WAIT_MS
            chatTabClickedAtMs = 0L

            if (!isMuseInForeground()) {
                launchMuse()
            }

            handler.removeCallbacks(pollRunnable)
            handler.post(pollRunnable)
        }
    }

    private fun isMuseInForeground(): Boolean {
        if (rootInActiveWindow?.packageName?.toString() == MUSE_PACKAGE) {
            return true
        }
        return windows.any { it.root?.packageName?.toString() == MUSE_PACKAGE }
    }

    private fun launchMuse() {
        val intent = packageManager.getLaunchIntentForPackage(MUSE_PACKAGE)
            ?: Intent(Intent.ACTION_MAIN).apply {
                component = ComponentName(MUSE_PACKAGE, MUSE_MAIN_ACTIVITY)
            }
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        )
        try {
            startActivity(intent)
            Log.i(TAG, "Launched Muse")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to launch Muse", e)
            pendingDeadlineMs = 0L
        }
    }

    private fun tryActivateVoiceInput(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (pendingDeadlineMs == 0L || now > pendingDeadlineMs) {
            pendingDeadlineMs = 0L
            handler.removeCallbacks(pollRunnable)
            return true
        }

        val roots = collectMuseRoots()
        if (roots.isEmpty()) return false

        for (root in roots) {
            val voiceNode = findNode(root) { node ->
                val desc = node.contentDescription?.toString()
                desc != null && desc in VOICE_INPUT_DESCS
            }
            if (voiceNode != null) {
                val clicked = clickNodeOrGesture(voiceNode)
                if (clicked) {
                    Log.i(TAG, "Activated Muse voice input")
                    pendingDeadlineMs = 0L
                    handler.removeCallbacks(pollRunnable)
                    return true
                }
            }
        }

        if (now - chatTabClickedAtMs > CHAT_TAB_COOLDOWN_MS) {
            for (root in roots) {
                val chatTab = findNode(root) { node ->
                    node.viewIdResourceName == CHAT_TAB_ID ||
                        node.contentDescription?.toString() in CHAT_TAB_DESCS
                }
                if (chatTab != null && !chatTab.isSelected) {
                    val clicked = clickNodeOrGesture(chatTab)
                    if (clicked) {
                        Log.i(TAG, "Switched Muse to Chat tab")
                        chatTabClickedAtMs = now
                    }
                    break
                }
            }
        }

        return false
    }

    private fun collectMuseRoots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>()
        for (window in windows) {
            val root = window.root ?: continue
            if (root.packageName?.toString() == MUSE_PACKAGE) {
                result.add(root)
            }
        }
        val activeRoot = rootInActiveWindow
        if (activeRoot != null && activeRoot.packageName?.toString() == MUSE_PACKAGE && result.none { it == activeRoot }) {
            result.add(activeRoot)
        }
        return result
    }

    private fun findNode(
        root: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo) -> Boolean,
    ): AccessibilityNodeInfo? {
        val stack = ArrayDeque<AccessibilityNodeInfo>()
        stack.addLast(root)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (predicate(current)) {
                return current
            }
            for (i in current.childCount - 1 downTo 0) {
                current.getChild(i)?.let { stack.addLast(it) }
            }
        }
        return null
    }

    private fun clickNodeOrGesture(node: AccessibilityNodeInfo): Boolean {
        var target: AccessibilityNodeInfo? = node
        while (target != null && !target.isClickable) {
            target = target.parent
        }
        if (target != null && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            return true
        }
        val rect = Rect()
        node.getBoundsInScreen(rect)
        if (rect.isEmpty) return false
        val path = Path().apply {
            moveTo(rect.exactCenterX(), rect.exactCenterY())
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 50L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        private const val TAG = "EssentialMuse"
        private const val MUSE_PACKAGE = "com.facebook.aura"
        private const val MUSE_MAIN_ACTIVITY = "com.facebook.aura.main.AuraMainActivity"
        private const val ESSENTIAL_KEY_SCAN_CODE = 250
        private const val DOUBLE_CLICK_WINDOW_MS = 450L
        private const val TRIGGER_DEBOUNCE_MS = 1200L
        private const val MAX_WAIT_MS = 6000L
        private const val POLL_INTERVAL_MS = 150L
        private const val CHAT_TAB_COOLDOWN_MS = 600L
        private const val CHAT_TAB_ID = "hatch-fixed-tab-chat"

        private val VOICE_INPUT_DESCS = setOf("音声入力", "Voice input", "Dictate")
        private val CHAT_TAB_DESCS = setOf("チャット", "Chat")
        private val IGNORED_LOG_SCAN_CODES = setOf(114, 115, 116)

        @Volatile
        var instance: EssentialMuseService? = null

        @Volatile
        var lastKeySummary: String? = null
    }
}
