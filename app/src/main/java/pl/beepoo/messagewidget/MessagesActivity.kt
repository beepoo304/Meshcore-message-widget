package pl.beepoo.messagewidget

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.BaseAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextClock
import android.widget.TextView
import java.lang.ref.WeakReference

/** Ekran wiadomości (start aplikacji): pełna treść, etykiety źródła, ⟳ i ⚙ – w stylu WhatsAppa. */
class MessagesActivity : Activity() {
    private lateinit var theme: UiTheme
    private lateinit var list: ListView
    private lateinit var status: TextView
    private lateinit var refreshButton: TextView
    private var items: List<MeshMessage> = emptyList()
    private var highlightId: String? = null
    private var mention = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        highlightId = intent.getStringExtra(EXTRA_MESSAGE_ID)
        build()
        MessagePollingService.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        highlightId = intent.getStringExtra(EXTRA_MESSAGE_ID)
        reload()
    }

    override fun onResume() {
        super.onResume()
        // Po powrocie z ustawień (np. zmiana motywu) – zbuduj ekran od nowa.
        if (UiTheme.of(AppSettings(this)).dark != theme.dark) build() else reload()
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    private fun build() {
        val settings = AppSettings(this)
        theme = UiTheme.of(settings)
        window.statusBarColor = theme.statusBar
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(theme.surface) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.header)
            setPadding(dp(16), dp(10), dp(6), dp(10))
        }
        header.addView(TextView(this).apply {
            text = "Mesh Messages"
            setTextColor(theme.headerText)
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(TextClock(this).apply {
            timeZone = "Europe/Warsaw"
            format24Hour = "HH:mm"
            format12Hour = "HH:mm"
            setTextColor(theme.headerText)
            textSize = 15f
        })
        refreshButton = headerButton("⟳") { refresh() }
        header.addView(refreshButton)
        header.addView(headerButton("⚙") { startActivity(Intent(this, SettingsActivity::class.java)) })
        root.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        status = TextView(this).apply { textSize = 11f; setPadding(dp(16), dp(4), dp(16), dp(4)) }
        root.addView(status)

        list = ListView(this).apply {
            divider = android.graphics.drawable.ColorDrawable(theme.divider)
            dividerHeight = 1
            adapter = Adapter()
            emptyView = null
        }
        root.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        applySystemBarsPadding(root, header)
        setContentView(root)
        reload()
    }

    private fun headerButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(theme.headerText)
        textSize = 22f
        gravity = Gravity.CENTER
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { action() }
    }

    private fun refresh() {
        refreshButton.alpha = 0.4f
        Refresher.refreshNow(this) { runOnUiThread { refreshButton.alpha = 1f } }
    }

    private fun reload() {
        val settings = AppSettings(this)
        mention = settings.mentionName
        items = MessageStore.read(this)
        (list.adapter as BaseAdapter).notifyDataSetChanged()
        val (text, error) = MessageWidgetProvider.apiStatus(this)
        val version = "v${AppVersion.name(this)}"
        status.text = if (items.isEmpty()) "$text · $version\nBrak wiadomości – dodaj kanały, klucz i kontakty w ⚙." else "$text · $version"
        status.setTextColor(if (error) theme.error else theme.muted)
        highlightId?.let { id ->
            val index = items.indexOfFirst { it.id == id }
            if (index >= 0) list.post { list.setSelection(index) }
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(position: Int) = items[position]
        override fun getItemId(position: Int) = items[position].id.hashCode().toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val m = items[position]
            val row = LinearLayout(this@MessagesActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(dp(12), dp(10), dp(14), dp(10))
                setBackgroundColor(if (m.id == highlightId) theme.accentSoft else theme.surface)
            }
            row.addView(TextView(this@MessagesActivity).apply {
                text = m.sender.trim().firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
                setBackgroundResource(WidgetColors.avatarBg(m.sender))
            }, LinearLayout.LayoutParams(dp(40), dp(40)))

            val body = LinearLayout(this@MessagesActivity).apply { orientation = LinearLayout.VERTICAL }
            val top = LinearLayout(this@MessagesActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(TextView(this@MessagesActivity).apply {
                text = m.sender
                setTextColor(theme.text)
                textSize = 15f
                setTypeface(typeface, Typeface.BOLD)
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            top.addView(TextView(this@MessagesActivity).apply {
                text = MessageListService.time(m.timestamp)
                setTextColor(theme.muted)
                textSize = 12f
            })
            body.addView(top)
            body.addView(TextView(this@MessagesActivity).apply {
                text = m.tag(mention)
                setTextColor(Color.WHITE)
                textSize = 10f
                setTypeface(typeface, Typeface.BOLD)
                setPadding(dp(5), dp(1), dp(5), dp(1))
                background = GradientDrawable().apply { setColor(WidgetColors.accent(m.kind)); cornerRadius = dp(5).toFloat() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { topMargin = dp(3) })
            body.addView(TextView(this@MessagesActivity).apply {
                text = m.text
                setTextColor(theme.text)
                textSize = 15f
                setTextIsSelectable(true)
                setPadding(0, dp(4), 0, 0)
            })
            row.addView(body, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) })
            return row
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_MESSAGE_ID = "message_id"
        @Volatile private var current: WeakReference<MessagesActivity>? = null

        /** Wywoływane po każdym pobraniu – odświeża otwarty ekran. */
        fun notifyChanged() {
            val activity = current?.get() ?: return
            activity.runOnUiThread { if (!activity.isFinishing) activity.reload() }
        }
    }
}
