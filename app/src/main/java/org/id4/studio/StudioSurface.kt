package org.id4.studio

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.textview.MaterialTextView
import kotlin.math.roundToInt

abstract class StudioSurface : AppCompatActivity() {
    protected abstract val busy: Boolean
    protected abstract fun home()
    protected abstract fun modules()
    protected abstract fun about()
    protected lateinit var body: LinearLayout
    protected lateinit var result: TextView
    private lateinit var scroller: ScrollView
    private lateinit var nav: BottomNavigationView
    private lateinit var header: LinearLayout
    private var container: LinearLayout? = null
    private var atStart = true
    private val Int.dp get() = (this * resources.displayMetrics.density).roundToInt()
    private val full = ViewGroup.LayoutParams.MATCH_PARENT
    private val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
    private fun cell(gap: Int = 0) = LinearLayout.LayoutParams(full,wrap).apply { topMargin = gap.dp }
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.dp.toFloat()
    }
    private fun text(id: Int, size: Float, color: Int = R.color.ink, bold: Boolean = false) =
        MaterialTextView(this).apply {
            setText(id)
            textSize = size
            setTextColor(getColor(color))
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setLineSpacing(1.dp.toFloat(),1.08f)
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        WindowCompat.setDecorFitsSystemWindows(window,false)
        val root = column()
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(bars.left,bars.top,bars.right,bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        header = row().apply { setPadding(20.dp,12.dp,20.dp,8.dp) }
        root.addView(header,cell())
        body = column().apply { setPadding(18.dp,8.dp,18.dp,32.dp) }
        scroller = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(body,FrameLayout.LayoutParams(full, wrap))
        }
        root.addView(scroller,LinearLayout.LayoutParams(full,0,1f))
        nav = BottomNavigationView(this).apply {
            setBackgroundColor(getColor(R.color.paper))
            labelVisibilityMode = BottomNavigationView.LABEL_VISIBILITY_LABELED
            menu.add(0,1,0,R.string.vehicle).setIcon(R.drawable.ic_car)
            menu.add(0,2,1,R.string.modules).setIcon(R.drawable.ic_apps)
            menu.add(0,3,2,R.string.info).setIcon(R.drawable.ic_info)
            setOnItemSelectedListener { item ->
                if (busy) false else {
                    when (item.itemId) {
                        1 -> home()
                        2 -> modules()
                        3 -> about()
                    }
                    true
                }
            }
        }
        root.addView(nav,cell())
        setContentView(root)
        onBackPressedDispatcher.addCallback(this,object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!busy) { if (atStart) finish() else home() }
            }
        })
    }

    protected fun start(tab: Int = 0) {
        atStart = tab == 1
        container = null
        body.removeAllViews()
        header.removeAllViews()
        currentFocus?.clearFocus()
        androidx.core.view.WindowInsetsControllerCompat(window,scroller).hide(WindowInsetsCompat.Type.ime())
        scroller.scrollTo(0,0)
        val sub = tab == 0
        nav.visibility = if (sub) View.GONE else View.VISIBLE
        if (!sub) nav.menu.findItem(tab).isChecked = true
        val logo = if (sub) ImageButton(this).apply {
            setImageResource(R.drawable.ic_back)
            contentDescription = getString(R.string.home)
            background = shape(getColor(R.color.paper),24)
            setOnClickListener { if (!busy) home() }
        } else ImageView(this).apply { setImageResource(R.drawable.ic_studio) }
        val dim = if (sub) 48.dp else 36.dp
        header.addView(logo, LinearLayout.LayoutParams(dim,dim))
        header.addView(text(R.string.title,21f,bold = true).apply {
            setPadding(12.dp,0,4.dp,0)
        },LinearLayout.LayoutParams(0,wrap,1f))
        header.addView(text(R.string.readonly,12f,bold = true).apply {
            setPadding(11.dp,6.dp,11.dp,6.dp)
            background = shape(getColor(R.color.soft),20)
        })
    }

    protected fun group(dark: Boolean = false, content: () -> Unit) {
        val card = MaterialCardView(this).apply {
            radius = 24.dp.toFloat()
            setCardBackgroundColor(if (dark) Color.rgb(13,40,55) else getColor(R.color.paper))
            cardElevation = 0f
            strokeWidth = 0
        }
        val stack = column().apply { setPadding(18.dp,12.dp,18.dp,16.dp) }
        card.addView(stack,FrameLayout.LayoutParams(full,wrap))
        body.addView(card,cell(10))
        container = stack
        content()
        container = null
    }

    protected fun hero(actionText: Int = R.string.enet, action: () -> Unit) = group(true) {
        val stack = requireNotNull(container)
        stack.addView(text(R.string.head_unit,13f,bold = true).apply {
            setTextColor(Color.rgb(130,236,215))
            letterSpacing = 0.065f
        },cell(4))
        stack.addView(text(R.string.first_check,24f,bold = true).apply {
            setTextColor(Color.WHITE)
        },cell(1))
        stack.addView(CoupeArt(this),LinearLayout.LayoutParams(full,114.dp))
        button(actionText,action).apply {
            backgroundTintList = ColorStateList.valueOf(Color.rgb(124,239,210))
            setTextColor(Color.rgb(6,45,46))
            setIconResource(R.drawable.ic_enet)
            iconTint = textColors
            iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        }
    }

    protected fun choice(title: Int, detail: Int, icon: Int, onTap: () -> Unit) {
        val card = MaterialCardView(this).apply {
            radius = 20.dp.toFloat()
            setCardBackgroundColor(getColor(R.color.paper))
            cardElevation = 0f
            strokeWidth = 0
            isClickable = true
            isFocusable = true
            setOnClickListener { if (!busy) onTap() }
        }
        val line = row().apply { setPadding(15.dp,15.dp,14.dp,15.dp) }
        line.addView(ImageView(this).apply {
            setImageResource(icon)
            background = shape(getColor(R.color.soft),16)
            setPadding(10.dp,10.dp,10.dp,10.dp)
        },LinearLayout.LayoutParams(44.dp,44.dp))
        val copy = column().apply { setPadding(14.dp,0,6.dp,0) }
        copy.addView(text(title,17f,bold = true).apply {
            setOnClickListener { card.performClick() }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        },cell())
        copy.addView(text(detail,14f,R.color.muted),cell(2))
        line.addView(copy,LinearLayout.LayoutParams(0,wrap,1f))
        line.addView(ImageView(this).apply { setImageResource(R.drawable.ic_arrow) },
            LinearLayout.LayoutParams(20.dp,20.dp))
        card.contentDescription = getString(title) + ". " + getString(detail)
        card.addView(line,FrameLayout.LayoutParams(full,wrap))
        body.addView(card,cell(10))
    }

    protected fun label(id: Int, size: Float = 16f): TextView {
        val heading = size >= 20f
        val target = container ?: body
        val view = text(id,size,if (heading) R.color.ink else R.color.muted,heading)
        view.setPadding(2.dp,3.dp,2.dp,3.dp)
        if (heading) ViewCompat.setAccessibilityHeading(view,true)
        target.addView(view,cell(if (heading && container == null) 14 else 4))
        return view
    }

    protected fun toggle(id: Int, checked: Boolean, change: (Boolean) -> Unit) {
        val toggle = com.google.android.material.materialswitch.MaterialSwitch(this).apply {
            setText(id)
            setTextColor(getColor(R.color.ink))
            textSize = 16f
            minHeight = 48.dp
            switchPadding = 12.dp
            isChecked = checked
            setOnCheckedChangeListener { _, value -> change(value) }
        }
        (container ?: body).addView(toggle,cell(4))
    }

    protected fun button(id: Int, click: () -> Unit): MaterialButton {
        val secondary = id in setOf(R.string.home,R.string.learn,R.string.releases,
            R.string.plan_detail,R.string.terms,R.string.link)
        val view = MaterialButton(this).apply {
            setText(id)
            isAllCaps = false
            textSize = 15f
            minHeight = 56.dp
            setSingleLine(false)
            if (secondary) {
                backgroundTintList = ColorStateList.valueOf(getColor(R.color.soft))
                setTextColor(getColor(R.color.ink))
            }
            if (id == R.string.report) {
                setIconResource(R.drawable.ic_save)
                iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
            }
            setOnClickListener { if (!busy) click() }
        }
        (container ?: body).addView(view,cell(6))
        return view
    }

    protected fun field(title: Int, secret: Boolean = false): TextInputEditText {
        val box = TextInputLayout(this)
        box.hint = getString(title)
        box.isSaveEnabled = false
        val radius = 16.dp.toFloat()
        box.setBoxCornerRadii(radius,radius,radius,radius)
        val edit = TextInputEditText(box.context).apply {
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = InputType.TYPE_CLASS_TEXT or
                (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
            if (title == R.string.gateway) keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.")
            setSingleLine()
        }
        box.addView(edit,LinearLayout.LayoutParams(full,wrap))
        if (secret) box.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        body.addView(box,cell(16))
        return edit
    }

    protected fun status() {
        result = label(R.string.idle,15f).apply {
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            background = shape(getColor(R.color.soft),16)
            setTextColor(getColor(R.color.ink))
            setPadding(16.dp,13.dp,16.dp,13.dp)
        }
    }

    protected fun page(title: Int, message: Int) {
        start()
        val currentStep = listOf(R.string.prepare,R.string.cable,R.string.access,R.string.identity).indexOf(title)
        if (currentStep >= 0) body.addView(LinearProgressIndicator(this).apply {
            max = 4
            trackThickness = 6.dp
            trackCornerRadius = 3.dp
            setProgressCompat(currentStep + 1,false)
        },cell(12))
        label(title,25f)
        label(message)
        status()
    }
}
