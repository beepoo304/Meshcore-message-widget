package pl.beepoo.messagewidget

import android.annotation.SuppressLint
import java.math.BigInteger
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Szyfrowanie wiadomości MeshCore.
 *
 * - PRV CHANNEL (GRP_TXT, typ 5): 1:1 jak ChannelCrypto w M2 – skrót kanału = SHA-256(sekret)[0],
 *   MAC = 2 bajty HMAC-SHA256 (klucz = sekret dopełniony zerami do 32 B), treść AES-128-ECB.
 * - DIRECT (TXT_MSG, typ 2): jak firmware meshcore-dev/meshcore (Mesh.cpp, Utils::MACThenDecrypt,
 *   lib/ed25519/key_exchange.c) – wspólny sekret = X25519(mój klucz prywatny, klucz publiczny
 *   nadawcy przeliczony z Ed25519 na Montgomery), dalej ten sam MAC i AES co w kanałach.
 *
 * Arytmetyka krzywej na BigInteger: minSdk 26 nie ma X25519 w systemie, a bez dodatkowych bibliotek.
 */
object MeshCrypto {
    /** Odszyfrowana treść: czas nadawcy (s), bajt flag i tekst (do pierwszego bajtu 0). */
    class Plain(val senderTimeSec: Long, val flags: Int, val text: String)

    // ───────────── hex ─────────────

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun unhex(s: String): ByteArray? {
        val t = s.trim()
        if (t.isEmpty() || t.length % 2 != 0) return null
        return try {
            ByteArray(t.length / 2) { t.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
        } catch (_: NumberFormatException) {
            null
        }
    }

    private val HEX_CHANNEL = Regex("^[0-9a-fA-F]{32}([0-9a-fA-F]{32})?$")
    private val HEX_PRV = Regex("^[0-9a-fA-F]{128}$")

    /** Klucz prywatnego kanału: 16 albo 32 bajty hex (jak w M2). */
    fun isValidChannelKey(s: String) = HEX_CHANNEL.matches(s.trim())

    /** Klucz prywatny MeshCore (eksport z aplikacji companion): 64 bajty = 128 znaków hex. */
    fun isValidPrivateKey(s: String) = HEX_PRV.matches(s.trim())

    // ───────────── MAC + AES (wspólne dla kanałów i DIRECT) ─────────────

    /** Skrót kanału (1 bajt) – tak jak channelHashHex w API. */
    fun channelHash(secret: ByteArray): Int =
        MessageDigest.getInstance("SHA-256").digest(secret)[0].toInt() and 0xff

    fun validMac(secret: ByteArray, mac: ByteArray, encrypted: ByteArray): Boolean {
        if (mac.size < 2) return false
        val key = ByteArray(32).also { secret.copyInto(it, 0, 0, minOf(secret.size, 32)) }
        val actual = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(encrypted)
        }
        return actual[0] == mac[0] && actual[1] == mac[1]
    }

    /** Utils::MACThenDecrypt: najpierw MAC, potem AES-128-ECB (pierwsze 16 B sekretu). */
    @SuppressLint("GetInstance") // protokół MeshCore wymaga AES-ECB bez dopełnienia
    fun macThenDecrypt(secret: ByteArray, mac: ByteArray, encrypted: ByteArray): Plain? {
        if (encrypted.isEmpty() || encrypted.size % 16 != 0) return null
        if (!validMac(secret, mac, encrypted)) return null
        return try {
            val plain = Cipher.getInstance("AES/ECB/NoPadding").run {
                init(Cipher.DECRYPT_MODE, SecretKeySpec(secret.copyOf(16), "AES"))
                doFinal(encrypted)
            }
            if (plain.size < 6) return null
            val ts = (plain[0].toLong() and 0xff) or ((plain[1].toLong() and 0xff) shl 8) or
                ((plain[2].toLong() and 0xff) shl 16) or ((plain[3].toLong() and 0xff) shl 24)
            val body = plain.copyOfRange(5, plain.size).takeWhile { it != 0.toByte() }.toByteArray()
            Plain(ts, plain[4].toInt() and 0xff, String(body, Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    /** Treść GRP_TXT „nadawca: tekst” → para (nadawca, tekst), jak w M2. */
    fun splitChannelText(body: String): Pair<String, String> {
        val split = body.indexOf(": ")
        return if (split > 0) body.substring(0, split) to body.substring(split + 2) else "Anonymous" to body
    }

    // ───────────── Ed25519 / X25519 ─────────────

    private val P: BigInteger = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
    private val D: BigInteger = BigInteger.valueOf(-121665).mod(P).multiply(BigInteger.valueOf(121666).modInverse(P)).mod(P)
    private val SQRT_M1: BigInteger = BigInteger.valueOf(2).modPow(P.subtract(BigInteger.ONE).shiftRight(2), P)
    private val A24: BigInteger = BigInteger.valueOf(121665)
    private val TWO = BigInteger.valueOf(2)

    private class Pt(val x: BigInteger, val y: BigInteger)

    private val BASE: Pt by lazy {
        val y = BigInteger.valueOf(4).multiply(BigInteger.valueOf(5).modInverse(P)).mod(P)
        Pt(recoverX(y, 0), y)
    }

    private fun recoverX(y: BigInteger, sign: Int): BigInteger {
        val y2 = y.multiply(y).mod(P)
        val x2 = y2.subtract(BigInteger.ONE).multiply(D.multiply(y2).add(BigInteger.ONE).modInverse(P)).mod(P)
        var x = x2.modPow(P.add(BigInteger.valueOf(3)).shiftRight(3), P)
        if (x.multiply(x).subtract(x2).mod(P).signum() != 0) x = x.multiply(SQRT_M1).mod(P)
        if (x.testBit(0) != (sign == 1)) x = P.subtract(x).mod(P)
        return x
    }

    /** Dodawanie punktów skręconej krzywej Edwardsa (a = −1), współrzędne afiniczne. */
    private fun add(a: Pt, b: Pt): Pt {
        val xx = a.x.multiply(b.x).mod(P)
        val yy = a.y.multiply(b.y).mod(P)
        val dxy = D.multiply(xx).mod(P).multiply(yy).mod(P)
        val x = a.x.multiply(b.y).add(b.x.multiply(a.y)).multiply(BigInteger.ONE.add(dxy).modInverse(P)).mod(P)
        val y = yy.add(xx).multiply(BigInteger.ONE.subtract(dxy).mod(P).modInverse(P)).mod(P)
        return Pt(x, y)
    }

    private fun mul(k: BigInteger, p: Pt): Pt {
        var r = Pt(BigInteger.ZERO, BigInteger.ONE)
        for (i in k.bitLength() - 1 downTo 0) {
            r = add(r, r)
            if (k.testBit(i)) r = add(r, p)
        }
        return r
    }

    private fun leToInt(b: ByteArray, from: Int = 0, len: Int = 32): BigInteger {
        val be = ByteArray(len) { b[from + len - 1 - it] }
        return BigInteger(1, be)
    }

    private fun intToLe(v: BigInteger): ByteArray {
        val be = v.toByteArray()
        val out = ByteArray(32)
        for (i in 0 until minOf(32, be.size)) out[i] = be[be.size - 1 - i]
        return out
    }

    private fun clamp(prv: ByteArray): BigInteger {
        val e = prv.copyOf(32)
        e[0] = (e[0].toInt() and 248).toByte()
        e[31] = ((e[31].toInt() and 63) or 64).toByte()
        return leToInt(e)
    }

    /** Ziarno Ed25519 (32 B) → klucz prywatny w formacie MeshCore (64 B: SHA-512, przycięty). */
    fun privateFromSeed(seed: ByteArray): ByteArray {
        val h = MessageDigest.getInstance("SHA-512").digest(seed)
        h[0] = (h[0].toInt() and 248).toByte()
        h[31] = ((h[31].toInt() and 63) or 64).toByte()
        return h
    }

    /** Klucz publiczny Ed25519 (32 B) z klucza prywatnego MeshCore (pierwsze 32 B = skalar). */
    fun publicKey(prv: ByteArray): ByteArray {
        val pt = mul(clamp(prv), BASE)
        val out = intToLe(pt.y)
        if (pt.x.testBit(0)) out[31] = (out[31].toInt() or 0x80).toByte()
        return out
    }

    /**
     * ed25519_key_exchange z MeshCore: wspólny sekret (32 B) z mojego klucza prywatnego
     * i klucza publicznego Ed25519 drugiej strony.
     */
    fun sharedSecret(myPrv: ByteArray, otherPub: ByteArray): ByteArray {
        val yb = otherPub.copyOf(32)
        yb[31] = (yb[31].toInt() and 0x7f).toByte()
        val y = leToInt(yb)
        // Edwards → Montgomery: u = (1 + y) / (1 − y)
        val u = BigInteger.ONE.add(y).multiply(BigInteger.ONE.subtract(y).mod(P).modInverse(P)).mod(P)
        val k = clamp(myPrv)
        var x2 = BigInteger.ONE
        var z2 = BigInteger.ZERO
        var x3 = u
        var z3 = BigInteger.ONE
        var swap = false
        for (t in 254 downTo 0) {
            val bit = k.testBit(t)
            if (swap != bit) {
                val tx = x2; x2 = x3; x3 = tx
                val tz = z2; z2 = z3; z3 = tz
            }
            swap = bit
            val a = x2.add(z2).mod(P)
            val aa = a.multiply(a).mod(P)
            val b = x2.subtract(z2).mod(P)
            val bb = b.multiply(b).mod(P)
            val e = aa.subtract(bb).mod(P)
            val c = x3.add(z3).mod(P)
            val d = x3.subtract(z3).mod(P)
            val da = d.multiply(a).mod(P)
            val cb = c.multiply(b).mod(P)
            val s1 = da.add(cb).mod(P)
            val s2 = da.subtract(cb).mod(P)
            x3 = s1.multiply(s1).mod(P)
            z3 = u.multiply(s2.multiply(s2).mod(P)).mod(P)
            x2 = aa.multiply(bb).mod(P)
            z2 = e.multiply(aa.add(A24.multiply(e)).mod(P)).mod(P)
        }
        if (swap) {
            x2 = x3; z2 = z3
        }
        return intToLe(x2.multiply(z2.modPow(P.subtract(TWO), P)).mod(P))
    }
}
