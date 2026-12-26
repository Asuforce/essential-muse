package app.asuforce.essentialmuse

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private lateinit var statusText: TextView
    private lateinit var keyText: TextView
    private lateinit var testButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = dp(24)
        val gap = dp(16)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        statusText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        }

        keyText = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(0, dp(8), 0, gap)
        }

        val settingsButton = Button(this).apply {
            text = getString(R.string.action_open_accessibility)
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        testButton = Button(this).apply {
            text = getString(R.string.action_test_voice)
            setOnClickListener {
                EssentialMuseService.instance?.triggerMuseVoiceInput()
                refreshStatus()
            }
        }

        root.addView(statusText)
        root.addView(keyText)
        root.addView(settingsButton)
        root.addView(
            testButton,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(12) },
        )

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private fun refreshStatus() {
        val active = EssentialMuseService.instance != null
        statusText.text = getString(if (active) R.string.status_enabled else R.string.status_disabled)
        val keySummary = EssentialMuseService.lastKeySummary ?: getString(R.string.key_none)
        keyText.text = getString(R.string.last_key_format, keySummary)
        testButton.isEnabled = active
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics,
        ).toInt()
}
