package pl.beepoo.messagewidget

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.SeekBar
import android.widget.TextView

class SettingsActivity : Activity() {
    private val refreshOptions = intArrayOf(5, 15, 25, 35, 45, 55, 60)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        val settings = AppSettings(this)
        val server = findViewById<EditText>(R.id.server_url)
        val refresh = findViewById<SeekBar>(R.id.refresh_slider)
        val refreshValue = findViewById<TextView>(R.id.refresh_value)
        val publicChannels = findViewById<EditText>(R.id.public_channels)
        val privateChannels = findViewById<EditText>(R.id.private_channels)
        val directKey = findViewById<EditText>(R.id.direct_private_key)
        val contacts = findViewById<EditText>(R.id.direct_contacts)
        val mention = findViewById<EditText>(R.id.mention_name)

        server.setText(settings.serverUrl)
        publicChannels.setText(settings.publicChannels.joinToString("\n"))
        privateChannels.setText(settings.privateChannels.joinToString("\n") { "${it.name}|${it.secretHex}" })
        directKey.setText(settings.directPrivateKey)
        contacts.setText(settings.directContacts.joinToString("\n") { "${it.name}|${it.publicKeyHex}" })
        mention.setText(settings.mentionName)

        refresh.max = refreshOptions.lastIndex
        refresh.progress = refreshOptions.indexOf(settings.refreshSeconds).coerceAtLeast(0)
        refreshValue.text = "Refresh interval: ${refreshOptions[refresh.progress]} s"
        refresh.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                refreshValue.text = "Refresh interval: ${refreshOptions[progress]} s"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })

        findViewById<Button>(R.id.save_settings).setOnClickListener {
            settings.serverUrl = server.text.toString().ifBlank { AppSettings.DEFAULT_SERVER }
            settings.refreshSeconds = refreshOptions[refresh.progress]
            settings.publicChannels = publicChannels.text.toString().lines()
            settings.privateChannels = privateChannels.text.toString().lines().mapNotNull { line ->
                val parts = line.split("|", limit = 2)
                if (parts.size == 2) PrivateChannelConfig(parts[0].trim(), parts[1].trim()) else null
            }
            settings.directPrivateKey = directKey.text.toString()
            settings.directContacts = contacts.text.toString().lines().mapNotNull { line ->
                val parts = line.split("|", limit = 2)
                if (parts.size == 2) DirectContact(parts[0].trim(), parts[1].trim()) else null
            }
            settings.mentionName = mention.text.toString()
            stopService(Intent(this, MessagePollingService::class.java))
            startServiceCompat()
            MessageWidgetProvider.refreshAll(this)
            finish()
        }
        startServiceCompat()
    }

    private fun startServiceCompat() {
        val intent = Intent(this, MessagePollingService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }
}
