package org.id4.studio

import android.net.ConnectivityManager
import android.os.Bundle
import android.text.InputType
import android.view.WindowManager
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val demo = Demo()
    private lateinit var body: LinearLayout
    private lateinit var result: TextView
    private var busy = false
    private val choose = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) perform(R.string.valid) {
            check(contentResolver.openInputStream(uri)?.use { Catalog.AACP.matches(it) } == true)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val pad = (resources.displayMetrics.density * 22).toInt()
            setPadding(pad, pad, pad, pad)
        }
        setContentView(ScrollView(this).apply {
            fitsSystemWindows = true
            addView(body)
        })
        home()
    }

    private fun label(id: Int, size: Float = 16f) = TextView(this).apply {
        setText(id)
        textSize = size
        setPadding(0, 20, 0, 20)
        body.addView(this)
    }

    private fun button(id: Int, click: () -> Unit) = MaterialButton(this).apply {
        setText(id)
        setOnClickListener { if (!busy) click() }
        body.addView(this)
    }

    private fun field(title: Int, secret: Boolean = false) = TextInputEditText(this).apply {
        setHint(title)
        isSaveEnabled = false
        importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO
        inputType = InputType.TYPE_CLASS_TEXT or
            (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        body.addView(this)
    }

    private fun home() {
        body.removeAllViews()
        label(R.string.title, 30f)
        label(R.string.locked)
        button(R.string.demo) { simulation() }
        label(R.string.archive, 21f)
        label(R.string.source)
        button(R.string.choose) { choose.launch(arrayOf("*/*")) }
        label(R.string.read, 21f)
        label(R.string.instructions)
        val pin = field(R.string.pin)
        val password = field(R.string.password, true)
        button(R.string.inspect) {
            val fingerprint = pin.text.toString().trim()
            val bytes = password.text.toString().toByteArray()
            password.text?.clear()
            perform(R.string.detected) {
                try { EthernetReader(getSystemService(ConnectivityManager::class.java)).inspect(fingerprint, bytes) }
                finally { bytes.fill(0) }
            }
        }
        result = label(R.string.idle)
        result.accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
    }

    private fun perform(success: Int, task: () -> Unit) {
        if (busy) return
        busy = true
        result.setText(R.string.waiting)
        worker.execute {
            val status = try { task(); success } catch (_: Exception) { R.string.failed }
            runOnUiThread {
                busy = false
                if (!isDestroyed) {
                    result.setText(status)
                    result.requestRectangleOnScreen(android.graphics.Rect(0,0,result.width,result.height))
                }
            }
        }
    }

    private fun simulation() {
        body.removeAllViews()
        label(R.string.demo, 28f)
        label(R.string.synthetic)
        label(when {
            demo.pending() -> R.string.interrupted
            demo.installed() -> R.string.installed
            else -> R.string.empty
        }, 20f)
        fun action(id: Int, op: Demo.Action, fault: Demo.Fault = Demo.Fault.NONE) {
            button(id) {
                MaterialAlertDialogBuilder(this).setTitle(id).setMessage(R.string.confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        try { demo.apply(op, true, fault) }
                        catch (_: java.io.IOException) { /* render current disk state */ }
                        simulation()
                    }.show()
            }
        }
        if (demo.pending()) action(R.string.recover, Demo.Action.RECOVER)
        else {
            if (demo.installed()) action(R.string.remove, Demo.Action.REMOVE)
            else {
                action(R.string.install, Demo.Action.INSTALL)
                action(R.string.drop, Demo.Action.INSTALL, Demo.Fault.DROP_FIRST)
            }
            if (demo.hasBackup()) action(R.string.restore, Demo.Action.RESTORE)
        }
        button(R.string.home) { home() }
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }
}
