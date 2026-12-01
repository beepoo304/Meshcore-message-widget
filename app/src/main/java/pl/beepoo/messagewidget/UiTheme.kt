package pl.beepoo.messagewidget

/** Kolory WhatsAppa: ciemny (domyślny) i jasny motyw – dla aplikacji i widgetu. */
class UiTheme(val dark: Boolean) {
    val header = if (dark) 0xFF202C33.toInt() else 0xFF008069.toInt()
    val statusBar = if (dark) 0xFF111B21.toInt() else 0xFF017561.toInt()
    val background = if (dark) 0xFF0B141A.toInt() else 0xFFF0F2F5.toInt()
    val surface = if (dark) 0xFF111B21.toInt() else 0xFFFFFFFF.toInt()
    val card = if (dark) 0xFF1F2C34.toInt() else 0xFFFFFFFF.toInt()
    val text = if (dark) 0xFFE9EDEF.toInt() else 0xFF111B21.toInt()
    val muted = if (dark) 0xFF8696A0.toInt() else 0xFF667781.toInt()
    val divider = if (dark) 0xFF222D34.toInt() else 0xFFE9EDEF.toInt()
    val headerText = if (dark) 0xFFE9EDEF.toInt() else 0xFFFFFFFF.toInt()
    val accent = 0xFF00A884.toInt()
    val accentSoft = if (dark) 0xFF103629.toInt() else 0xFFE7F8EE.toInt()
    val error = if (dark) 0xFFF15C6D.toInt() else 0xFFE53935.toInt()
    val widgetBg = if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg
    val widgetHeaderBg = if (dark) R.drawable.widget_header_bg_dark else R.drawable.widget_header_bg

    companion object {
        fun of(settings: AppSettings) = UiTheme(settings.darkTheme)
    }
}
