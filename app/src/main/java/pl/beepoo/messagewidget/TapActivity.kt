package pl.beepoo.messagewidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent

/**
 * Niewidoczna obsługa gestów widgetu:
 * 1× dotknięcie widgetu – odświeżenie,
 * 2× dotknięcie – otwarcie głównego ekranu aplikacji.
 * Dotknięcie konkretnej wiadomości otwiera ekran aplikacji z jej zaznaczeniem.
 */
class TapActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val close = Runnable { closeQuietly() }
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val messageId = intent.getStringExtra(MessagesActivity.EXTRA_MESSAGE_ID)
        if (!messageId.isNullOrBlank()) {
            openMessages(messageId)
            return
        }

        sendBroadcast(
            Intent(this, MessageWidgetProvider::class.java)
                .setAction(MessagePollingService.ACTION_REFRESH)
        )
        handler.postDelayed(close, DOUBLE_TAP_MS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openMessages(intent.getStringExtra(MessagesActivity.EXTRA_MESSAGE_ID))
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) openMessages(null)
        return true
    }

    private fun openMessages(messageId: String?) {
        if (handled) return
        handled = true
        handler.removeCallbacks(close)
        val launchIntent = Intent(this, MessagesActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (!messageId.isNullOrBlank()) {
            launchIntent.putExtra(MessagesActivity.EXTRA_MESSAGE_ID, messageId)
        }
        startActivity(launchIntent)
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
