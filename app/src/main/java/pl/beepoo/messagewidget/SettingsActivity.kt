package pl.beepoo.messagewidget

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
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
 * Ustawienia w stylu WhatsAppa (ciemny/jasny motyw). Kanały i kontakty to listy:
 * „+ Dodaj” otwiera okienko z nazwą, kluczem, QR, wklejeniem linku i pobraniem nazwy z API.
 * Dodanie/usunięcie zapisuje się od razu; pozostałe pola – przyciskiem ZAPISZ.
 */
class SettingsActivity : Activity() {
    private lateinit var settings: AppSettings
    private lateinit var theme: UiTheme
    private lateinit var mention: EditText
    private lateinit var directKey: EditText
    private lateinit var myNode: TextView
    private lateinit var hashtagList: LinearLayout
    private lateinit var privateList: LinearLayout
    private lateinit var contactList: LinearLayout
    private lateinit var pushDirect: Switch
    private lateinit var pushHashtag: Switch
    private lateinit var pushPrivate: Switch
    private lateinit var pushMention: Switch
    private lateinit var interval: SeekBar
    private lateinit var intervalLabel: TextView
    private val servers = mutableListOf<EditText>()

    /** Pola otwartego okienka – wypełniane z QR ze zdjęcia. */
    private var dialogName: EditText? = null
    private var dialogKey: EditText? = null
    private var dialogChannel = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = AppSettings(this)
        build()
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        MessagePollingService.start(this)
    }

    // ───────────── budowa ekranu ─────────────

    private fun build() {
        theme = UiTheme.of(settings)
        window.statusBarColor = theme.statusBar
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(theme.background) }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(theme.header)
            setPadding(dp(6), dp(8), dp(8), dp(8))
        }
        header.addView(headerButton("←") { finish() })
        header.addView(TextView(this).apply {
            text = "Ustawienia"
            setTextColor(theme.headerText)
            textSize = 19f
            setTypeface(typeface, Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        header.addView(headerButton(if (theme.dark) "☀" else "☾") { toggleTheme() })
        root.addView(header, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), dp(4), dp(12), dp(24)) }
        root.addView(ScrollView(this).apply { addView(content) }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        content.addView(card("Ja") {
            mention = field(it, "Nazwa do wzmianek (bez @)", settings.mentionName, "Pawel")
            directKey = field(it, "Mój klucz prywatny MeshCore (128 hex) – do DIRECT", settings.directPrivateKey,
                "eksport z aplikacji MeshCore", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
            myNode = note(it, myNodeText())
            it.addView(smallButton("Pobierz nazwę z API") { fetchMyName() })
        })

        content.addView(card("Kanały #") {
            note(it, "Po nazwie (np. #katowice), po kluczu albo z kodu QR. Każdy kanał to osobna pozycja.")
            hashtagList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            it.addView(hashtagList)
            it.addView(smallButton("+ Dodaj kanał #") { channelDialog(hashtag = true) })
        })

        content.addView(card("Kanały PRV") {
            note(it, "Po kluczu (32/64 hex) albo z kodu QR. Nazwę można pobrać z API.")
            privateList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            it.addView(privateList)
            it.addView(smallButton("+ Dodaj kanał PRV") { channelDialog(hashtag = false) })
        })

        content.addView(card("Kontakty DIRECT") {
            note(it, "Klucz publiczny (64 hex) albo kod QR. Nazwę można wpisać albo pobrać z API.")
            contactList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            it.addView(contactList)
            it.addView(smallButton("+ Dodaj kontakt") { contactDialog() })
        })

        content.addView(card("Powiadomienia PUSH") {
            note(it, "Koperta na pasku statusu. Osobno dla każdej grupy wiadomości.")
            pushDirect = switch(it, "DIRECT", settings.pushDirect, WidgetColors.accent(MessageKind.DIRECT))
            pushPrivate = switch(it, "Kanały PRV", settings.pushPrivate, WidgetColors.accent(MessageKind.PRIVATE))
            pushHashtag = switch(it, "Kanały #", settings.pushHashtag, WidgetColors.accent(MessageKind.HASHTAG))
            pushMention = switch(it, "Wzmianki @", settings.pushMentions, WidgetColors.accent(MessageKind.MENTION))
        })

        content.addView(card("Odświeżanie") {
            intervalLabel = TextView(this).apply { setTextColor(theme.text); textSize = 15f }
            it.addView(intervalLabel)
            interval = SeekBar(this).apply {
                max = AppSettings.MAX_INTERVAL - AppSettings.MIN_INTERVAL
                progress = settings.refreshSeconds - AppSettings.MIN_INTERVAL
                progressTintList = ColorStateList.valueOf(theme.accent)
                thumbTintList = ColorStateList.valueOf(theme.accent)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) = updateIntervalLabel()
                    override fun onStartTrackingTouch(s: SeekBar?) = Unit
                    override fun onStopTrackingTouch(s: SeekBar?) = Unit
                })
            }
            it.addView(interval)
            updateIntervalLabel()
            note(it, "Jeden interwał dla wszystkiego. Na widgecie: licznik i ⟳ (odśwież teraz). 1× dotknięcie wiadomości – treść, 2× – ustawienia.")
        })

        content.addView(card("O aplikacji") {
            note(it, "Meshcore message widget · wersja ${AppVersion.name(this)} (build ${AppVersion.code(this)})")
        })

        content.addView(card("Serwery API") {
            note(it, "Gdy API1 nie odpowiada, aplikacja przełącza się na API2, potem API3. Widget pokazuje to na czerwono.")
            servers.clear()
            (1..3).forEach { slot ->
                servers += field(it, "API$slot", settings.server(slot), AppSettings.DEFAULT_SERVERS[slot - 1], InputType.TYPE_TEXT_VARIATION_URI)
            }
        })

        root.addView(Button(this).apply {
            text = "ZAPISZ"
            setTextColor(0xFF111B21.toInt())
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            background = rounded(theme.accent, dp(24).toFloat())
            setOnClickListener { save() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(50)).apply { setMargins(dp(16), dp(8), dp(16), dp(14)) })

        applySystemBarsPadding(root, header)
        setContentView(root)
        renderLists()
    }

    private fun toggleTheme() {
        settings.darkTheme = !settings.darkTheme
        MessageWidgetProvider.refreshAll(this)
        build()
    }

    private fun updateIntervalLabel() {
        intervalLabel.text = "Interwał odświeżania: ${interval.progress + AppSettings.MIN_INTERVAL} s"
    }

    // ───────────── listy ─────────────

    private fun renderLists() {
        val stored = MessageStore.read(this)
        fun count(channel: String) = stored.count { it.channel.equals(channel, ignoreCase = true) }

        hashtagList.removeAllViews()
        settings.hashtagChannels.forEach { c ->
            val n = count(c.name)
            listRow(hashtagList, c.name, MessageKind.HASHTAG,
                (if (c.secretHex.isBlank()) "klucz z nazwy" else "własny klucz ${c.secretHex.take(8)}…") + " · ✓ zapisany · wiadomości: $n") {
                settings.hashtagChannels = settings.hashtagChannels - c
                listsChanged("Usunięto ${c.name}")
            }
        }
        if (settings.hashtagChannels.isEmpty()) emptyRow(hashtagList, "Brak kanałów #")

        privateList.removeAllViews()
        settings.privateChannels.forEach { c ->
            val label = c.name.ifBlank { "PRV %02X".format(MeshCrypto.channelHash(MeshCrypto.unhex(c.secretHex) ?: ByteArray(1))) }
            val n = count(c.name.ifBlank { label })
            listRow(privateList, label, MessageKind.PRIVATE, "klucz ${c.secretHex.take(8)}… · ✓ zapisany · wiadomości: $n") {
                settings.privateChannels = settings.privateChannels - c
                listsChanged("Usunięto $label")
            }
        }
        if (settings.privateChannels.isEmpty()) emptyRow(privateList, "Brak kanałów PRV")

        contactList.removeAllViews()
        settings.directContacts.forEach { c ->
            val n = stored.count { it.kind == MessageKind.DIRECT && it.sender == c.name }
            listRow(contactList, c.name, MessageKind.DIRECT, "klucz ${c.publicKeyHex.take(8).uppercase()}… · ✓ zapisany · wiadomości: $n") {
                settings.directContacts = settings.directContacts - c
                listsChanged("Usunięto ${c.name}")
            }
        }
        if (settings.directContacts.isEmpty()) emptyRow(contactList, "Brak kontaktów")
    }

    private fun listRow(parent: LinearLayout, title: String, kind: MessageKind, subtitle: String, onDelete: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        row.addView(View(this).apply {
            background = GradientDrawable().apply { setColor(WidgetColors.accent(kind)); cornerRadius = dp(4).toFloat() }
        }, LinearLayout.LayoutParams(dp(4), dp(34)).apply { marginEnd = dp(10) })
        val text = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text.addView(TextView(this).apply { this.text = title; setTextColor(theme.text); textSize = 15f; setTypeface(typeface, Typeface.BOLD) })
        text.addView(TextView(this).apply { this.text = subtitle; setTextColor(theme.muted); textSize = 11f })
        row.addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(TextView(this).apply {
            this.text = "✕"
            setTextColor(theme.error)
            textSize = 18f
            setPadding(dp(12), dp(4), dp(4), dp(4))
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity, dialogTheme())
                    .setMessage("Usunąć: $title?")
                    .setPositiveButton("Usuń") { _, _ -> onDelete() }
                    .setNegativeButton("Anuluj", null)
                    .show()
            }
        })
        parent.addView(row)
    }

    private fun emptyRow(parent: LinearLayout, text: String) {
        parent.addView(TextView(this).apply { this.text = text; setTextColor(theme.muted); textSize = 13f; setPadding(0, dp(4), 0, dp(4)) })
    }

    /** Lista zmieniona: zapis od razu, lista wiadomości od nowa, pobranie teraz. */
    private fun listsChanged(message: String) {
        MessageStore.clear(this)
        renderLists()
        toast(message)
        Refresher.refreshNow(this) { runOnUiThread { if (!isFinishing) renderLists() } }
    }

    // ───────────── okienka dodawania ─────────────

    private fun channelDialog(hashtag: Boolean) {
        val box = dialogBox()
        val name = field(box, if (hashtag) "Nazwa kanału (np. #katowice)" else "Nazwa (opcjonalnie)", "", if (hashtag) "#katowice" else "Ekipa")
        val key = field(box, if (hashtag) "Klucz (opcjonalnie, 32/64 hex)" else "Klucz kanału (32/64 hex)", "", "0123…",
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        dialogName = name; dialogKey = key; dialogChannel = true
        qrRow(box, channel = true)
        val info = note(box, "")
        box.addView(smallButton("Pobierz nazwę z API") {
            val k = key.text.toString().trim()
            if (!MeshCrypto.isValidChannelKey(k)) { toast("Najpierw wpisz albo zeskanuj klucz"); return@smallButton }
            info.text = "Szukam nazwy w API…"
            Thread {
                val found = Api(settings).channelName(k)
                runOnUiThread {
                    if (found != null) { name.setText(found); info.text = "✓ Nazwa z API: $found" }
                    else info.text = "API nie zna nazwy tego kanału – wpisz ją ręcznie."
                }
            }.start()
        })

        AlertDialog.Builder(this, dialogTheme())
            .setTitle(if (hashtag) "Dodaj kanał #" else "Dodaj kanał PRV")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Dodaj", null)
            .setNegativeButton("Anuluj", null)
            .create().apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val n = name.text.toString().trim()
                        val k = key.text.toString().trim().lowercase()
                        if (k.isNotEmpty() && !MeshCrypto.isValidChannelKey(k)) { toast("Klucz musi mieć 32 albo 64 znaki hex"); return@setOnClickListener }
                        // Kanał z nazwą zaczynającą się od # trafia do listy #, pozostałe do PRV.
                        val asHashtag = hashtag || n.startsWith("#")
                        if (asHashtag) {
                            val cfg = AppSettings.parseHashtagChannel(if (k.isEmpty()) n else "$n|$k")
                            if (cfg == null) { toast("Wpisz nazwę kanału, np. #katowice"); return@setOnClickListener }
                            settings.hashtagChannels = settings.hashtagChannels.filterNot { it.name.equals(cfg.name, true) } + cfg
                            listsChanged("✓ Dodano kanał ${cfg.name}")
                        } else {
                            if (k.isEmpty()) { toast("Kanał PRV wymaga klucza"); return@setOnClickListener }
                            val cfg = ChannelConfig(n, k)
                            settings.privateChannels = settings.privateChannels.filterNot { it.secretHex == k } + cfg
                            listsChanged("✓ Dodano kanał PRV ${n.ifBlank { k.take(8) }}")
                        }
                        dismiss()
                    }
                }
                setOnDismissListener { dialogName = null; dialogKey = null }
            }.show()
    }

    private fun contactDialog() {
        val box = dialogBox()
        val name = field(box, "Nazwa (opcjonalnie – można pobrać z API)", "", "Kolega")
        val key = field(box, "Klucz publiczny (64 hex)", "", "64 znaki", InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)
        dialogName = name; dialogKey = key; dialogChannel = false
        qrRow(box, channel = false)
        val info = note(box, "")
        val fetch = {
            val k = key.text.toString().trim()
            if (!Regex("(?i)^[0-9a-f]{64}$").matches(k)) toast("Najpierw wpisz albo zeskanuj klucz publiczny")
            else {
                info.text = "Szukam nazwy w API…"
                Thread {
                    val found = Api(settings).nodeName(k)
                    runOnUiThread {
                        if (found != null) { name.setText(found); info.text = "✓ Nazwa z API: $found" }
                        else info.text = "API nie zna tego węzła – wpisz nazwę ręcznie."
                    }
                }.start()
            }
        }
        box.addView(smallButton("Pobierz nazwę z API") { fetch() })

        AlertDialog.Builder(this, dialogTheme())
            .setTitle("Dodaj kontakt DIRECT")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Dodaj", null)
            .setNegativeButton("Anuluj", null)
            .create().apply {
                setOnShowListener {
                    getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val cfg = AppSettings.parseContact("${name.text.toString().trim()}|${key.text.toString().trim()}")
                        if (cfg == null) { toast("Klucz publiczny musi mieć 64 znaki hex"); return@setOnClickListener }
                        settings.directContacts = settings.directContacts.filterNot { it.publicKeyHex == cfg.publicKeyHex } + cfg
                        listsChanged("✓ Dodano kontakt ${cfg.name}")
                        dismiss()
                    }
                }
                setOnDismissListener { dialogName = null; dialogKey = null }
            }.show()
    }

    private fun qrRow(parent: LinearLayout, channel: Boolean) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0) }
        row.addView(smallButton("QR ze zdjęcia") {
            dialogChannel = channel
            startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE), REQ_QR)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(6) })
        row.addView(smallButton("Wklej link") {
            val clip = getSystemService(ClipboardManager::class.java).primaryClip
            fillFromQr(clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty(), channel)
        }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        parent.addView(row)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_QR || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val text = try { QrImport.decode(applicationContext, uri) } catch (_: Exception) { null }
        if (text == null) toast("Nie znaleziono kodu QR na obrazie") else fillFromQr(text, dialogChannel)
    }

    private fun fillFromQr(text: String, channel: Boolean) {
        val qr = MeshQr.parse(text, channel)
        when {
            qr == null -> toast("To nie jest kod MeshCore")
            qr.channel != channel -> toast(if (qr.channel) "To kod kanału, nie kontaktu" else "To kod kontaktu, nie kanału")
            else -> {
                dialogKey?.setText(qr.key)
                if (qr.name.isNotBlank()) dialogName?.setText(qr.name)
                toast("✓ Wczytano z QR" + if (qr.name.isNotBlank()) ": ${qr.name}" else "")
            }
        }
    }

    // ───────────── mój węzeł ─────────────

    private fun myNodeText() =
        if (settings.myNodeName.isBlank()) "Mój węzeł: nazwa jeszcze nie pobrana"
        else "Mój węzeł: ✓ ${settings.myNodeName}"

    private fun fetchMyName() {
        val key = directKey.text.toString().trim()
        if (!MeshCrypto.isValidPrivateKey(key)) { toast("Klucz prywatny musi mieć 128 znaków hex"); return }
        myNode.text = "Liczę klucz publiczny i pytam API…"
        Thread {
            val pub = MeshCrypto.hex(MeshCrypto.publicKey(MeshCrypto.unhex(key)!!))
            val name = Api(settings).nodeName(pub)
            runOnUiThread {
                if (name != null) {
                    settings.directPrivateKey = key
                    settings.myNodeName = name
                    if (mention.text.isBlank() || mention.text.toString() == "Pawel") mention.setText(name)
                    myNode.text = "Mój węzeł: ✓ $name · ${pub.take(8).uppercase()}"
                    toast("✓ Pobrano nazwę: $name")
                } else {
                    myNode.text = "API nie zna węzła ${pub.take(8).uppercase()}… – wyślij advert z radia i spróbuj ponownie."
                }
            }
        }.start()
    }

    // ───────────── zapis ─────────────

    private fun save() {
        val key = directKey.text.toString().trim()
        if (key.isNotEmpty() && !MeshCrypto.isValidPrivateKey(key)) { toast("Klucz prywatny musi mieć 128 znaków hex"); return }
        if (key.lowercase() != settings.directPrivateKey) settings.myNodeName = ""
        settings.mentionName = mention.text.toString()
        settings.directPrivateKey = key
        settings.pushDirect = pushDirect.isChecked
        settings.pushHashtag = pushHashtag.isChecked
        settings.pushPrivate = pushPrivate.isChecked
        settings.pushMentions = pushMention.isChecked
        settings.refreshSeconds = interval.progress + AppSettings.MIN_INTERVAL
        settings.setServers(servers.mapIndexed { i, s -> s.text.toString().ifBlank { AppSettings.DEFAULT_SERVERS[i] } })

        MessageStore.clear(this)
        MessageWidgetProvider.refreshAll(this)
        MessagePollingService.start(this, refreshNow = true)
        toast("✓ Zapisano")
        finish()
    }

    // ───────────── elementy UI ─────────────

    private fun dialogTheme() =
        if (theme.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert

    private fun dialogBox() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }

    private fun headerButton(label: String, action: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(theme.headerText)
        textSize = 22f
        gravity = Gravity.CENTER
        setPadding(dp(12), 0, dp(12), 0)
        setOnClickListener { action() }
    }

    private fun card(title: String, body: (LinearLayout) -> Unit): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(theme.card, dp(12).toFloat())
            setPadding(dp(16), dp(12), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }
        box.addView(TextView(this).apply {
            text = title
            setTextColor(theme.accent)
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(0, 0, 0, dp(6))
        })
        body(box)
        return box
    }

    private fun note(parent: LinearLayout, text: String): TextView =
        TextView(this).apply { this.text = text; setTextColor(theme.muted); textSize = 12f; setPadding(0, dp(2), 0, dp(4)) }
            .also { parent.addView(it) }

    private fun field(parent: LinearLayout, label: String?, value: String, hint: String, type: Int = 0): EditText {
        if (label != null) parent.addView(TextView(this).apply { text = label; setTextColor(theme.muted); textSize = 12f; setPadding(0, dp(6), 0, 0) })
        val edit = EditText(this).apply {
            setText(value)
            this.hint = hint
            setTextColor(theme.text)
            setHintTextColor(theme.muted)
            textSize = 14f
            inputType = InputType.TYPE_CLASS_TEXT or type
            isSingleLine = true
            backgroundTintList = ColorStateList.valueOf(theme.accent)
        }
        parent.addView(edit, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return edit
    }

    private fun switch(parent: LinearLayout, label: String, checked: Boolean, color: Int): Switch {
        val sw = Switch(this).apply {
            text = label
            isChecked = checked
            setTextColor(theme.text)
            textSize = 15f
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(color, 0xFF8696A0.toInt()))
            setPadding(0, dp(8), 0, dp(8))
        }
        parent.addView(sw, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        return sw
    }

    private fun smallButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        setTextColor(theme.accent)
        textSize = 13f
        isAllCaps = false
        background = rounded(theme.accentSoft, dp(18).toFloat())
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, dp(40)).apply { topMargin = dp(6) }
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply { setColor(color); cornerRadius = radius }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    companion object {
        private const val REQ_QR = 7
    }
}
