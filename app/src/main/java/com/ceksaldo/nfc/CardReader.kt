package com.ceksaldo.nfc

import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.NfcF

/*
 * Perintah APDU disusun dari dua proyek open-source:
 *  - github.com/muhakmal/osp-kue-reader (Apache-2.0)
 *  - github.com/rivaldiekaptrrr/Track-app
 * Keduanya hasil reverse-engineering komunitas, bukan dokumentasi resmi bank.
 */

data class CardResult(val type: String, val number: String?, val balance: Long?)

class ApduLog {
    val lines = mutableListOf<String>()
    fun send(iso: IsoDep, cmd: ByteArray): ByteArray {
        val r = runCatching { iso.transceive(cmd) }
            .getOrElse { lines += ">> ${cmd.toHex()}\n<< ERROR ${it.message}"; throw it }
        lines += ">> ${cmd.toHex()}\n<< ${r.toHex()}"
        return r
    }
    override fun toString() = lines.joinToString("\n")
}

interface CardBalanceReader {
    val name: String
    fun read(iso: IsoDep, log: ApduLog): CardResult?
}

object CardReader {
    private val READERS = listOf(MandiriReader, FlazzReader, TapCashReader, BrizziReader, JakCardReader, MegaCashReader)

    fun read(tag: Tag, log: ApduLog = ApduLog()): CardResult {
        log.lines += "UID: ${tag.id.toHex()}  Tech: ${tag.techList.joinToString { it.substringAfterLast('.') }}"
        // KMT (KAI Commuter) memakai FeliCa, bukan IsoDep
        NfcF.get(tag)?.let { f -> KmtReader.read(f, log)?.let { return it } }

        val iso = IsoDep.get(tag) ?: error("Kartu tidak didukung")
        iso.use {
            it.connect(); it.timeout = 3000
            for (r in READERS) {
                log.lines += "--- coba ${r.name}"
                runCatching { r.read(it, log) }.getOrNull()?.let { res -> return res }
            }
        }
        error("Jenis kartu belum dikenali")
    }
}

/* ---------- Mandiri e-money (termasuk JakLingko co-brand Mandiri) ---------- */
object MandiriReader : CardBalanceReader {
    override val name = "Mandiri e-money"
    override fun read(iso: IsoDep, log: ApduLog): CardResult? {
        val sel = listOf("00A40400080000000000000001", "00A4040008A000000003000000")
            .any { log.send(iso, hex(it)).isOk() }
        if (!sel) return null
        val info = log.send(iso, hex("00B300003F"))
        val number = if (info.isOk() && info.size >= 10) info.copyOfRange(0, 8).toHex() else null
        val bal = log.send(iso, hex("00B500000A"))
        if (!bal.isOk() || bal.size < 6) return null
        return CardResult(name, number, bal.le(0, 4))
    }
}

/* ---------- BCA Flazz ---------- */
object FlazzReader : CardBalanceReader {
    override val name = "BCA Flazz"
    override fun read(iso: IsoDep, log: ApduLog): CardResult? {
        // Gen 2
        if (log.send(iso, hex("00A404000BA0000000180F0000018001")).isOk() &&
            log.send(iso, hex("00A40100020200")).isOk()) {
            val track = log.send(iso, hex("00B081008E"))
            val number = if (track.isOk()) String(track.copyOfRange(0, track.size - 2), Charsets.US_ASCII)
                .filter { it.isDigit() }.take(16).ifEmpty { null } else null
            val b = log.send(iso, hex("80320003040000000000"))
            if (b.size >= 5) return CardResult("$name Gen 2", number, b.be(1, 3))
            return CardResult("$name Gen 2", number, null)
        }
        // Gen 1 lama
        if (log.send(iso, hex("00A4040009A00000000386980701")).isOk()) {
            val b = log.send(iso, hex("805C000204"))
            return CardResult("$name Gen 1", null, if (b.isOk() && b.size >= 6) b.be(1, 3) else null)
        }
        return null
    }
}

/* ---------- BNI TapCash (juga JakLingko co-brand BNI) ---------- */
object TapCashReader : CardBalanceReader {
    override val name = "BNI TapCash"
    override fun read(iso: IsoDep, log: ApduLog): CardResult? {
        val sel = listOf("00A4040008A000424E49100001", "905A00000399999900",
            "00A4040008A000424E49999999", "00A4040006112233445566")
            .any { log.send(iso, hex(it)).isAnyOk() }
        if (!sel) return null
        // Cara 1: baca file data (saldo byte 2..4, nomor kartu byte 8..15)
        val f = log.send(iso, hex("90BD0000070100000029000000"))
        if (f.isAnyOk() && f.size >= 16) return CardResult(name, f.copyOfRange(8, 16).toHex(), f.be(2, 3))
        // Cara 2
        val b = log.send(iso, hex("9032030000"))
        if (b.isAnyOk() && b.size >= 5) return CardResult(name, null, b.be(2, 3))
        return CardResult(name, null, null)
    }
}

/* ---------- BRI Brizzi (DESFire) ---------- */
object BrizziReader : CardBalanceReader {
    override val name = "BRI Brizzi"
    override fun read(iso: IsoDep, log: ApduLog): CardResult? {
        val sel = listOf("905A00000301000000", "905A00000310000100", "905A00000316000000")
            .any { log.send(iso, hex(it)).isAnyOk() }
        if (!sel) return null
        val info = log.send(iso, hex("90BD0000070000000017000000"))
        val number = if (info.isAnyOk() && info.size > 13) info.toHex().substring(6, 22) else null
        val v = log.send(iso, hex("906C0000010000"))
        if (v.isAnyOk() && v.size >= 6) return CardResult(name, number, v.le(0, 4))
        return CardResult(name, number, null)
    }
}

/* ---------- Bank DKI JakCard (juga JakLingko co-brand DKI) ---------- */
object JakCardReader : CardBalanceReader {
    override val name = "Bank DKI JakCard"
    override fun read(iso: IsoDep, log: ApduLog): CardResult? {
        val ok = log.send(iso, hex("00A4040008A0000005714E4A43")).isOk() ||
                log.send(iso, hex("00A404000E315449432E494341534830310101" + "00")).isOk()
        if (!ok) return null
        val b = log.send(iso, hex("904C000004"))
        if (b.isAnyOk() && b.size >= 6) return CardResult(name, null, b.be(0, 4))
        val b2 = log.send(iso, hex("00B0000004"))
        if (b2.isOk() && b2.size >= 6) return CardResult(name, null, b2.le(0, 4))
        return CardResult(name, null, null)
    }
}

/* ---------- Bank Mega MegaCash (DESFire) ---------- */
object MegaCashReader : CardBalanceReader {
    override val name = "Bank Mega MegaCash"
    override fun read(iso: IsoDep, log: ApduLog): CardResult? {
        if (log.send(iso, hex("905A00000300880000")).isAnyOk()) {
            val info = log.send(iso, hex("90BD000007010000000A000000"))
            val number = if (info.isAnyOk() && info.size > 2) info.copyOfRange(0, info.size - 2).toHex() else null
            val v = log.send(iso, hex("906C0000010000"))
            if (v.isAnyOk() && v.size >= 6) return CardResult(name, number, v.le(0, 4))
            return CardResult(name, number, null)
        }
        if (log.send(iso, hex("00A4040007A0000003860001")).isOk()) {
            val b = log.send(iso, hex("00B0000004"))
            if (b.isOk() && b.size >= 6) return CardResult(name, null, b.le(0, 4))
        }
        return null
    }
}

/* ---------- KAI Commuter KMT (FeliCa / NfcF) ---------- */
object KmtReader {
    private const val SERVICE = 0x90B7
    fun read(f: NfcF, log: ApduLog): CardResult? = runCatching {
        f.connect(); f.timeout = 3000
        f.use {
            val idm = f.tag.id
            fun block(n: Int): ByteArray? {
                val cmd = byteArrayOf(16, 0x06) + idm + byteArrayOf(1, (SERVICE and 0xFF).toByte(),
                    (SERVICE shr 8).toByte(), 1, 0x80.toByte(), n.toByte())
                val r = f.transceive(cmd)
                log.lines += "F>> ${cmd.toHex()}\nF<< ${r.toHex()}"
                return if (r.size >= 29 && r[1] == 0x07.toByte() && r[10] == 0.toByte()) r.copyOfRange(13, 29) else null
            }
            val b0 = block(0) ?: return null
            val number = String(b0, Charsets.US_ASCII).filter { it.isLetterOrDigit() }.ifEmpty { null }
            val b1 = block(1) ?: return CardResult("KAI Commuter KMT", number, null)
            CardResult("KAI Commuter KMT", number, b1.le(0, 4))
        }
    }.onFailure { log.lines += "KMT error: ${it.message}" }.getOrNull()
}

/* ---------- util ---------- */
fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
fun ByteArray.toHex() = joinToString("") { "%02X".format(it) }
fun ByteArray.isOk() = size >= 2 && this[size - 2] == 0x90.toByte() && this[size - 1] == 0.toByte()
fun ByteArray.isAnyOk() = size >= 2 && ((this[size - 2] == 0x90.toByte() || this[size - 2] == 0x91.toByte()) && this[size - 1] == 0.toByte())
fun ByteArray.le(o: Int, n: Int): Long { var v = 0L; for (i in n - 1 downTo 0) v = (v shl 8) or (this[o + i].toLong() and 0xFF); return v }
fun ByteArray.be(o: Int, n: Int): Long { var v = 0L; for (i in 0 until n) v = (v shl 8) or (this[o + i].toLong() and 0xFF); return v }
