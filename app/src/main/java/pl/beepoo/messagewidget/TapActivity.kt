package pl.beepoo.messagewidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Niewidoczna „trampolina” dla dotknięć widgetu:
 * 1× – ekran wiadomości (z zaznaczoną wiadomością), 2× w ciągu [DOUBLE_TAP_MS] – ustawienia.
 */
class TapActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var messageId: String? = null
    private val openMessages = Runnable {
        startActivity(Intent(this, MessagesActivity::class.java)
            .putExtra(MessagesActivity.EXTRA_MESSAGE_ID, messageId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        messageId = intent.getStringExtra(MessagesActivity.EXTRA_MESSAGE_ID)
        handler.postDelayed(openMessages, DOUBLE_TAP_MS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // Drugie dotknięcie, zanim minął czas na pojedyncze: ustawienia.
        handler.removeCallbacks(openMessages)
        startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(openMessages)
        super.onDestroy()
    }

    companion object {
        const val DOUBLE_TAP_MS = 350L
    }
}
