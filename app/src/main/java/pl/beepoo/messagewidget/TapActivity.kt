package pl.beepoo.messagewidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent

/**
 * Niewidoczna obsługa gestów widgetu:
 * 1× dotknięcie – odświeżenie od razu,
 * 2× dotknięcie w krótkim odstępie – otwarcie ustawień.
 *
 * Po pierwszym dotknięciu to przezroczyste okno leży nad ekranem głównym, więc drugie
 * dotknięcie trafia zwykle w nie, a nie w widget. Dlatego drugi tap to dotyk okna
 * albo ponowne uruchomienie z widgetu ([onNewIntent]).
 */
class TapActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val close = Runnable { closeQuietly() }
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sendBroadcast(
            Intent(this, MessageWidgetProvider::class.java)
                .setAction(MessagePollingService.ACTION_REFRESH)
        )
        handler.postDelayed(close, DOUBLE_TAP_MS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openSettings()
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) openSettings()
        return true
    }

    private fun openSettings() {
        if (handled) return
        handled = true
        handler.removeCallbacks(close)
        startActivity(
            Intent(this, SettingsActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        closeQuietly()
    }

    private fun closeQuietly() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        handler.removeCallbacks(close)
        super.onDestroy()
    }

    companion object {
        const val DOUBLE_TAP_MS = 500L
    }
}
