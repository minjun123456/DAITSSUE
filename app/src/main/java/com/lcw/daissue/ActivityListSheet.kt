package com.lcw.daissue

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.button.MaterialButton

internal class ActivityListSheet(private val context: Context, title: String, clearAll: View) {
    private val ui = DaitssueSurface(context)
    private fun dp(value: Int) = ui.dp(value)
    val dialog = Dialog(context)
    val body = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val content = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(6), dp(12), dp(6))
            setBackgroundColor(context.getColor(R.color.app_surface))
            addView(ui.label(title, 22f, R.color.app_title, true).apply { ViewCompat.setAccessibilityHeading(this, true) },
                LinearLayout.LayoutParams(0, -2, 1f))
            addView(clearAll, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(6) })
            addView(ImageButton(context, null, android.R.attr.borderlessButtonStyle).apply {
                setImageResource(R.drawable.activity_close)
                imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_title))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                contentDescription = "화면 닫기"
                setOnClickListener { dialog.dismiss() }
            }, LinearLayout.LayoutParams(dp(48), dp(48)))
        })
        addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(LinearLayout(context).apply {
            setPadding(dp(16), dp(10), dp(16), dp(12))
            setBackgroundColor(context.paletteColor(R.color.app_accent_soft))
            addView(action("닫기") { dialog.dismiss() }, LinearLayout.LayoutParams(-1, -2))
        })
    }

    fun show(owner: LifecycleOwner, onDismiss: () -> Unit) {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        val observer = object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) { dialog.dismiss() }
        }
        owner.lifecycle.addObserver(observer)
        dialog.setOnDismissListener {
            owner.lifecycle.removeObserver(observer)
            onDismiss()
        }
        dialog.setRoundedPanelContent(content)
        dialog.show()
        dialog.window?.setLayout(-1, -1)
    }

    fun emptyArt(resource: Int) = FrameLayout(context).apply {
        fun layer(w: Int, h: Int, color: Int, light: Int, angle: Float): View {
            return View(context).apply {
                rotation = angle
                elevation = dp(if (angle == -12f) 2 else 4).toFloat()
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(light, color)).apply {
                    cornerRadius = dp(20).toFloat()
                }
                addView(this, FrameLayout.LayoutParams(dp(w), dp(h), Gravity.CENTER))
            }
        }
        layer(100, 92, context.paletteColor(R.color.brand_tint), context.getColor(R.color.app_surface), -12f).translationY = -dp(7).toFloat()
        layer(104, 84, context.getColor(R.color.app_border), context.paletteColor(R.color.app_accent_soft), 8f)
        addView(ImageView(context).apply {
            setImageResource(resource)
            imageTintList = ColorStateList.valueOf(context.paletteColor(R.color.app_accent_text))
            elevation = dp(6).toFloat()
            rotation = 8f
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
    }

    fun action(title: String, action: () -> Unit) = MaterialButton(context).apply {
        text = title
        isAllCaps = false
        minHeight = dp(52)
        cornerRadius = dp(28)
        backgroundTintList = ColorStateList.valueOf(context.paletteColor(R.color.brand_primary))
        setTextColor(context.paletteColor(R.color.brand_on_primary))
        setOnClickListener { action() }
    }

}
