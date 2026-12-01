package pl.beepoo.messagewidget

import android.os.Build
import android.view.View
import android.view.WindowInsets

/**
 * Android 15 (targetSdk 35) rysuje aplikację pod paskiem statusu i nawigacji (edge-to-edge).
 * [header] dostaje odstęp od góry (jego kolor sięga pod pasek statusu, jak w WhatsAppie),
 * [root] – odstępy z boków i od dołu (pasek nawigacji albo klawiatura).
 */
fun applySystemBarsPadding(root: View, header: View) {
    val ht = header.paddingTop
    val rl = root.paddingLeft
    val rr = root.paddingRight
    val rb = root.paddingBottom
    root.setOnApplyWindowInsetsListener { _, insets ->
        val top: Int
        val left: Int
        val right: Int
        val bottom: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            top = bars.top; left = bars.left; right = bars.right; bottom = maxOf(bars.bottom, ime.bottom)
        } else {
            @Suppress("DEPRECATION")
            run {
                top = insets.systemWindowInsetTop; left = insets.systemWindowInsetLeft
                right = insets.systemWindowInsetRight; bottom = insets.systemWindowInsetBottom
            }
        }
        header.setPadding(header.paddingLeft, ht + top, header.paddingRight, header.paddingBottom)
        root.setPadding(rl + left, root.paddingTop, rr + right, rb + bottom)
        insets
    }
    root.requestApplyInsets()
}
