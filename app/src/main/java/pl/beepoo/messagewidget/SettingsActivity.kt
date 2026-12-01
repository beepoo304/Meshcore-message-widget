package pl.beepoo.messagewidget

import android.Manifest
import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

/**
 * Ustawienia w stylu WhatsAppa: zielony pasek, sekcje na białych kartach.
 * Budowane w kodzie (jak SettingsScreen w MESHCORE-WIDGET-OBSERVER-x2), bez zależności AndroidX.
 */
class SettingsActivity : Activity() {
    private lateinit var settings: AppSettings
    private lateinit var mention: EditText
    private lateinit var directKey: EditText
    private lateinit var hashtags: EditText
    private lateinit var privateChannels: EditText
    private lateinit var contacts: EditText
    private lateinit var pushDirect: Switch
    private lateinit var pushHashtag: Switch
    private lateinit var pushPrivate: Switch
    private lateinit var pushMention: Switch
    private lateinit var interval: SeekBar
    private lateinit var intervalLabel: TextView
    private val servers = mutableListOf<EditText>()
    private var qrForChannel = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        window.statusBarColor = TEAL_DARK
        setContentView(buildUi())
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        MessagePollingService.start(this)
    }

    // ───────────── UI ─────────────

    private fun buildUi(): View {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(BG) }

        root.addView(TextView(this).apply {
            text = "Mesh Messages"
            setTextColor(Color.WHITE)
            textSize = 20f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setBackgroundColor(TEAL)
            setPadding(dp(18), dp(16), dp(18), dp(16))
        }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(8), dp(12), dp(24)) }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // Ja
        content.addView(card("Ja") {
            mention = field(it, "Nazwa do wzmianek (bez @)", settings.mentionName, "Pawel")
            directKey = field(it, "Mój klucz prywatny MeshCore (128 hex) – do DIRECT", settings.directPrivateKey, "eksport z aplikacji MeshCore",
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        })

        // Kanały #
        content.addView(card("Kanały #") {
            note(it, "Jeden kanał w linii, np. bot albo #katowice. Nazwa kanału na widgecie pochodzi z API.")
            hashtags = field(it, null, settings.publicChannels.joinToString("\n") { c -> "#$c" }, "#bot\n#katowice", multiline = true)
        })

        // Kanały PRV
        content.addView(card("Kanały PRV (po kluczu)") {
            note(it, "Linia: nazwa|klucz albo sam klucz (32/64 hex). Możesz dodać z kodu QR.")
            privateChannels = field(it, null,
                settings.privateChannels.joinToString("\n") { c -> if (c.name.isBlank()) c.secretHex else "${c.name}|${c.secretHex}" },
                "Ekipa|0123456789abcdef0123456789abcdef", multiline = true)
            qrButtons(it, channel = true)
        })

        // Kontakty DIRECT
        content.addView(card("Kontakty DIRECT") {
            note(it, "Linia: nazwa|klucz publiczny (64 hex). Możesz dodać z kodu QR.")
            contacts = field(it, null,
                settings.directContacts.joinToString("\n") { c -> "${c.name}|${c.publicKeyHex}" },
                "Kolega|64 znaki klucza publicznego", multiline = true)
            qrButtons(it, channel = false)
        })

        // Powiadomienia
        content.addView(card("Powiadomienia PUSH") {
            note(it, "Koperta na pasku statusu. Osobno dla każdego rodzaju wiadomości.")
            pushDirect = switch(it, "DIRECT", settings.pushDirect, WidgetColors.accent(MessageKind.DIRECT))
            pushPrivate = switch(it, "Kanały PRV", settings.pushPrivate, WidgetColors.accent(MessageKind.PRIVATE))
            pushHashtag = switch(it, "Kanały #", settings.pushHashtag, WidgetColors.accent(MessageKind.HASHTAG))
            pushMention = switch(it, "Wzmianki @", settings.pushMentions, WidgetColors.accent(MessageKind.MENTION))
        })

        // Odświeżanie
        content.addView(card("Odświeżanie") {
            intervalLabel = TextView(this).apply { setTextColor(TEXT); textSize = 15f }
            it.addView(intervalLabel)
            interval = SeekBar(this).apply {
                max = AppSettings.MAX_INTERVAL - AppSettings.MIN_INTERVAL
                progress = settings.refreshSeconds - AppSettings.MIN_INTERVAL
                progressTintList = android.content.res.ColorStateList.valueOf(GREEN)
                thumbTintList = android.content.res.ColorStateList.valueOf(TEAL)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = updateIntervalLabel()
                    override fun onStartTrackingTouch(s: SeekBar?) = Unit
                    override fun onStopTrackingTouch(s: SeekBar?) = Unit
                })
            }
            it.addView(interval)
            updateIntervalLabel()
            note(it, "Jeden interwał dla wszystkiego. Licznik i przycisk ⟳ są na widgecie.")
        })

        // Serwery API
        content.addView(card("Serwery API") {
            note(it, "Gdy API1 nie odpowiada, aplikacja przełącza się na API2, potem API3. Widget pokazuje to na czerwono.")
            servers.clear()
            (1..3).forEach { slot ->
                servers += field(it, "API$slot", settings.server(slot), AppSettings.DEFAULT_SERVERS[slot - 1], InputType.TYPE_TEXT_VARIATION_URI)
            }
        })

        root.addView(Button(this).apply {
            text = "ZAPISZ"
            setTextColor(Color.WHITE)
            textSize = 16f
            background = rounded(GREEN, dp(24).toFloat())
            setOnClickListener { save() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(52)).apply { setMargins(dp(16), dp(8), dp(16), dp(16)) })
        return root
    }

    private fun updateIntervalLabel() {
        intervalLabel.text = "Interwał odświeżania: ${interval.progress + AppSettings.MIN_INTERVAL} s"
    }

    private fun card(title: String, body: (LinearLayout) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Color.WHITE, dp(12).toFloat())
            elevation = dp(1).toFloat()
            setPadding(dp(16), dp(12), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        box.addView(TextView(this).apply {
            text = title
            setTextColor(TEAL)
            textSize = 14f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })
        body(box)
        return box
    }

    private fun note(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply { this.text = text; setTextColor(MUTED); textSize = 12f; setPadding(0, 0, 0, dp(4)) })
    }

    private fun field(
        parent: LinearLayout, label: String?, value: String, hint: String,
        type: Int = InputType.TYPE_CLASS_TEXT, multiline: Boolean = false
    ): EditText {
        if (label != null) parent.addView(TextView(this).apply { text = label; setTextColor(MUTED); textSize = 12f; setPadding(0, dp(6), 0, 0) })
        val edit = EditText(this).apply {
            setText(value)
            this.hint = hint
            setTextColor(TEXT)
            setHintTextColor(0xFFB0BEC5.toInt())
            textSize = 14f
            inputType = if (multiline) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            else type or InputType.TYPE_CLASS_TEXT
            if (multiline) { minLines = 3; gravity = Gravity.TOP or Gravity.START } else isSingleLine = true
            backgroundTintList = android.content.res.ColorStateList.valueOf(GREEN)
        }
        parent.addView(edit, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return edit
    }

    private fun switch(parent: LinearLayout, label: String, checked: Boolean, color: Int): Switch {
        val sw = Switch(this).apply {
            text = label
            isChecked = checked
            setTextColor(TEXT)
            textSize = 15f
            thumbTintList = android.content.res.ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(color, 0xFFECEFF1.toInt()))
            setPadding(0, dp(8), 0, dp(8))
        }
        parent.addView(sw, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return sw
    }

    private fun qrButtons(parent: LinearLayout, channel: Boolean) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, 0) }
        fun button(label: String, action: () -> Unit) = Button(this).apply {
            text = label
            setTextColor(TEAL)
            textSize = 12f
            isAllCaps = false
            background = rounded(0xFFE7F8EE.toInt(), dp(18).toFloat())
            setOnClickListener { action() }
        }
        row.addView(button("QR ze zdjęcia") { pickQr(channel) }, LinearLayout.LayoutParams(0, dp(40), 1f).apply { marginEnd = dp(8) })
        row.addView(button("Wklej link meshcore://") { pasteQr(channel) }, LinearLayout.LayoutParams(0, dp(40), 1f))
        parent.addView(row)
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ───────────── QR ─────────────

    private fun pickQr(channel: Boolean) {
        qrForChannel = channel
        startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_QR)
    }

    private fun pasteQr(channel: Boolean) {
        val clip = getSystemService(ClipboardManager::class.java).primaryClip
        val text = clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        applyQr(text, channel)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_QR || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val text = try { QrImport.decode(applicationContext, uri) } catch (_: Exception) { null }
        if (text == null) toast("Nie znaleziono kodu QR na obrazie") else applyQr(text, qrForChannel)
    }

    private fun applyQr(text: String, channel: Boolean) {
        val qr = MeshQr.parse(text, channel)
        when {
            qr == null -> toast("To nie jest kod MeshCore")
            qr.channel -> {
                append(privateChannels, if (qr.name.isBlank()) qr.key else "${qr.name}|${qr.key}")
                toast("Dodano kanał ${qr.name.ifBlank { "PRV" }} – naciśnij ZAPISZ")
            }
            else -> {
                append(contacts, "${qr.name.ifBlank { qr.key.take(8).uppercase() }}|${qr.key}")
                toast("Dodano kontakt ${qr.name} – naciśnij ZAPISZ")
            }
        }
    }

    private fun append(edit: EditText, line: String) {
        val current = edit.text.toString().trimEnd()
        edit.setText(if (current.isEmpty()) line else "$current\n$line")
    }

    // ───────────── zapis ─────────────

    private fun save() {
        val key = directKey.text.toString().trim()
        if (key.isNotEmpty() && !MeshCrypto.isValidPrivateKey(key)) {
            toast("Klucz prywatny musi mieć 128 znaków hex"); return
        }
        val badChannels = privateChannels.text.lines().filter { it.isNotBlank() && AppSettings.parsePrivateChannel(it) == null }
        val badContacts = contacts.text.lines().filter { it.isNotBlank() && AppSettings.parseContact(it) == null }
        if (badChannels.isNotEmpty()) { toast("Błędny klucz kanału: ${badChannels.first().take(30)}"); return }
        if (badContacts.isNotEmpty()) { toast("Błędny klucz kontaktu: ${badContacts.first().take(30)}"); return }

        settings.mentionName = mention.text.toString()
        settings.directPrivateKey = key
        settings.publicChannels = hashtags.text.lines()
        settings.privateChannels = privateChannels.text.lines().mapNotNull(AppSettings::parsePrivateChannel)
        settings.directContacts = contacts.text.lines().mapNotNull(AppSettings::parseContact)
        settings.pushDirect = pushDirect.isChecked
        settings.pushHashtag = pushHashtag.isChecked
        settings.pushPrivate = pushPrivate.isChecked
        settings.pushMentions = pushMention.isChecked
        settings.refreshSeconds = interval.progress + AppSettings.MIN_INTERVAL
        settings.setServers(servers.map { it.text.toString().ifBlank { "" } }
            .mapIndexed { i, s -> s.ifBlank { AppSettings.DEFAULT_SERVERS[i] } })

        // Nowa konfiguracja = lista od nowa (bez powiadomień o starych wiadomościach).
        MessageStore.clear(this)
        MessageWidgetProvider.refreshAll(this)
        MessagePollingService.start(this, refreshNow = true)
        toast("Zapisano")
        finish()
    }

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQ_QR = 7
        private const val TEAL = 0xFF075E54.toInt()
        private const val TEAL_DARK = 0xFF054D44.toInt()
        private const val GREEN = 0xFF25D366.toInt()
        private const val BG = 0xFFF0F2F5.toInt()
        private const val TEXT = 0xFF111B21.toInt()
        private const val MUTED = 0xFF667781.toInt()
    }
}
