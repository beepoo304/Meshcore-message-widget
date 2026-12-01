package pl.beepoo.messagewidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper

/**
 * Niewidoczna obsługa gestów widgetu:
 * 1× dotknięcie – odświeżenie,
 * 2× dotknięcie w krótkim odstępie – otwarcie aplikacji.
 */
class TapActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private val singleTapRefresh = Runnable {
        sendBroadcast(
            Intent(this, MessageWidgetProvider::class.java)
                .setAction(MessagePollingService.ACTION_REFRESH)
        )
        finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handler.postDelayed(singleTapRefresh, DOUBLE_TAP_MS)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // Drugi tap anuluje pojedyncze odświeżenie i otwiera aplikację.
        handler.removeCallbacks(singleTapRefresh)
        startActivity(
            Intent(this, MessagesActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        )
        finish()
    }

    override fun onDestroy() {
        handler.removeCallbacks(singleTapRefresh)
        super.onDestroy()
    }

    companion object {
        const val DOUBLE_TAP_MS = 650L
    }
}
