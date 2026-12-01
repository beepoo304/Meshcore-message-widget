package pl.beepoo.messagewidget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.net.URLDecoder

/** Kod QR z MeshCore: kanał (nazwa + sekret) albo kontakt (nazwa + klucz publiczny) – jak w MESHCORE-WIDGET-OBSERVER-x2. */
data class MeshQr(val channel: Boolean, val name: String, val key: String) {
    companion object {
        private val HEX64 = Regex("^[0-9a-fA-F]{64}$")

        /**
         * meshcore://channel/add?name=…&secret=…
         * meshcore://contact/add?name=…&public_key=…
         * Sam hex: w kontekście kanału = sekret (32/64 znaki), kontaktu = klucz publiczny (64 znaki).
         */
        fun parse(text: String, channelContext: Boolean): MeshQr? {
            val t = text.trim()
            if (t.startsWith("meshcore://", ignoreCase = true)) {
                val rest = t.substring("meshcore://".length)
                val path = rest.substringBefore('?').lowercase()
                val params = rest.substringAfter('?', "").split('&').mapNotNull { p ->
                    val k = p.substringBefore('=', "").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                    k.lowercase() to try { URLDecoder.decode(p.substringAfter('=', ""), "UTF-8") } catch (_: Exception) { "" }
                }.toMap()
                val name = params["name"].orEmpty().trim()
                return when {
                    path.startsWith("channel") ->
                        params["secret"]?.trim()?.takeIf { MeshCrypto.isValidChannelKey(it) }?.let { MeshQr(true, name, it.lowercase()) }
                    path.startsWith("contact") ->
                        (params["public_key"] ?: params["pubkey"] ?: params["key"])?.trim()
                            ?.takeIf { HEX64.matches(it) }?.let { MeshQr(false, name, it.lowercase()) }
                    else -> null
                }
            }
            return when {
                channelContext && MeshCrypto.isValidChannelKey(t) -> MeshQr(true, "", t.lowercase())
                !channelContext && HEX64.matches(t) -> MeshQr(false, "", t.lowercase())
                else -> null
            }
        }
    }
}

/** Odczyt kodu QR ze zdjęcia/zrzutu ekranu (ZXing, bez sieci i bez uprawnień). */
object QrImport {
    private const val MAX_SIDE = 1600

    fun decode(ctx: Context, uri: Uri): String? {
        val resolver = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE) sample *= 2
        val bmp: Bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        try {
            val w = bmp.width
            val h = bmp.height
            val pixels = IntArray(w * h)
            bmp.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val hints = mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
            for (bin in listOf(HybridBinarizer(source), GlobalHistogramBinarizer(source))) {
                try {
                    return MultiFormatReader().decode(BinaryBitmap(bin), hints).text
                } catch (_: Exception) {
                }
            }
            return null
        } finally {
            bmp.recycle()
        }
    }
}
