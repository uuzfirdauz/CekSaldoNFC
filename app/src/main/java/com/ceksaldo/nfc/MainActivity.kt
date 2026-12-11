package com.ceksaldo.nfc

import android.app.PendingIntent
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import java.text.NumberFormat
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private var nfc: NfcAdapter? = null
    private lateinit var sw: MaterialSwitch
    private lateinit var tvStatus: TextView
    private lateinit var card: MaterialCardView
    private var diag = false
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Default terang; abaikan tema sistem kecuali user menyalakan mode gelap
        AppCompatDelegate.setDefaultNightMode(
            if (prefs.getBoolean("dark", false)) AppCompatDelegate.MODE_NIGHT_YES
            else AppCompatDelegate.MODE_NIGHT_NO)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        nfc = NfcAdapter.getDefaultAdapter(this)
        sw = findViewById(R.id.switchNfc)
        tvStatus = findViewById(R.id.tvStatus)
        card = findViewById(R.id.cardResult)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.title = "Ceksaldo ${BuildConfigVersion.name(this)}"
        toolbar.inflateMenu(R.menu.main_menu)
        toolbar.menu.findItem(R.id.menu_dark).isChecked = prefs.getBoolean("dark", false)
        toolbar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_share -> startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(Intent.EXTRA_TEXT, SHARE_TEXT), "Bagikan"))
                R.id.menu_dark -> {
                    val on = !item.isChecked; item.isChecked = on
                    prefs.edit().putBoolean("dark", on).apply()
                    AppCompatDelegate.setDefaultNightMode(if (on) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO)
                }
                R.id.menu_reminder -> showReminderDialog()
                R.id.menu_diag -> { item.isChecked = !item.isChecked; diag = item.isChecked
                    Toast.makeText(this, if (diag) "Mode diagnosa aktif: tempelkan kartu" else "Mode diagnosa mati", Toast.LENGTH_SHORT).show() }
                R.id.menu_about -> showAboutDialog()
            }
            true
        }
        val openSettings = View.OnClickListener { startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
        sw.setOnClickListener(openSettings)
        tvStatus.setOnClickListener { if (nfc?.isEnabled != true) openSettings.onClick(it) }

        if (nfc == null) { tvStatus.text = "Perangkat ini tidak punya NFC"; sw.isEnabled = false }
        intent?.let { handleIntent(it) }
    }

    override fun onResume() {
        super.onResume()
        refreshNfcState()
        nfc?.let {
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val pi = PendingIntent.getActivity(this, 0,
                Intent(this, javaClass).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), flags)
            it.enableForegroundDispatch(this, pi,
                arrayOf(IntentFilter(NfcAdapter.ACTION_TECH_DISCOVERED)),
                arrayOf(arrayOf(android.nfc.tech.IsoDep::class.java.name), arrayOf(android.nfc.tech.NfcF::class.java.name)))
        }
    }

    override fun onPause() { super.onPause(); nfc?.disableForegroundDispatch(this) }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleIntent(intent) }

    private fun refreshNfcState() {
        val on = nfc?.isEnabled == true
        sw.isChecked = on
        if (nfc != null) tvStatus.text = getString(if (on) R.string.tap_card else R.string.enable_nfc)
        if (!on) card.visibility = View.GONE
    }

    @Suppress("DEPRECATION")
    private fun handleIntent(intent: Intent) {
        val tag: Tag = (if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(NfcAdapter.EXTRA_TAG, Tag::class.java)
        else intent.getParcelableExtra(NfcAdapter.EXTRA_TAG)) ?: return
        tvStatus.setText(R.string.reading)
        thread {
            val log = ApduLog()
            val res = runCatching { CardReader.read(tag, log) }
            runOnUiThread {
                if (diag) showLog(log.toString() + "\nHASIL: " + (res.getOrNull()?.let { "${it.type} ${it.balance}" } ?: res.exceptionOrNull()?.message))
                res.onSuccess { r ->
                    tvStatus.text = "Berhasil dibaca"
                    card.visibility = View.VISIBLE
                    findViewById<TextView>(R.id.tvCardType).text = r.type
                    findViewById<com.google.android.material.button.MaterialButton>(R.id.btnTopUp)
                        .setOnClickListener { showTopUpChooser(r.type) }
                    findViewById<TextView>(R.id.tvCardNumber).text = r.number?.chunked(4)?.joinToString(" ") ?: ""
                    findViewById<TextView>(R.id.tvBalance).text =
                        r.balance?.let { b -> NumberFormat.getCurrencyInstance(Locale("in", "ID")).apply { maximumFractionDigits = 0 }.format(b) } ?: "Saldo terkunci (kartu terenkripsi)"
                }.onFailure { e ->
                    card.visibility = View.GONE
                    tvStatus.text = "Gagal: ${e.message ?: "kartu terlepas"}\nTempelkan lagi"
                }
            }
        }
    }

    private fun showLog(text: String) {
        AlertDialog.Builder(this).setTitle("Log APDU")
            .setMessage(text)
            .setPositiveButton("Bagikan") { _, _ ->
                startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, text), "Bagikan log"))
            }.setNegativeButton("Tutup", null).show()
    }

    private fun showTopUpChooser(cardType: String) {
        val apps = TopUp.choices(cardType)
        val labels = apps.mapIndexed { i, a ->
            val tag = if (TopUp.isInstalled(this, a)) "terpasang" else "unduh"
            (if (i == 0) "★ " else "") + "${a.label}  ($tag)"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Top up lewat aplikasi")
            .setItems(labels) { _, i -> TopUp.open(this, apps[i]) }
            .setNegativeButton("Batal", null).show()
    }

    private fun showAboutDialog() {
        val v = layoutInflater.inflate(R.layout.dialog_about, null)
        v.findViewById<TextView>(R.id.tvAboutVersion).text = "Versi ${BuildConfigVersion.name(this)}"
        v.findViewById<View>(R.id.tvAboutEmail).setOnClickListener {
            openUri("mailto:${getString(R.string.about_email)}?subject=" + Uri.encode("Cek Saldo NFC"))
        }
        v.findViewById<View>(R.id.btnDonate).setOnClickListener { openUri(URL_SAWERIA) }
        v.findViewById<View>(R.id.btnGithub).setOnClickListener { openUri(URL_REPO) }
        v.findViewById<View>(R.id.btnUpdate).setOnClickListener { openUri("$URL_REPO/releases/latest") }
        AlertDialog.Builder(this).setView(v).setPositiveButton("Tutup", null).show()
    }

    private fun openUri(uri: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
            .onFailure { Toast.makeText(this, "Tidak ada aplikasi untuk membuka tautan", Toast.LENGTH_SHORT).show() }
    }

    // 0 = tidak melakukan apapun, 1 = tampilkan pesan, 2 = buka pengaturan NFC
    private fun showReminderDialog() {
        val opts = arrayOf("Tidak melakukan apapun", "Tampilkan pesan saja", "Buka pengaturan NFC")
        AlertDialog.Builder(this).setTitle("Ketika keluar aplikasi dengan NFC masih aktif:")
            .setSingleChoiceItems(opts, prefs.getInt("reminder", 0)) { d, i ->
                prefs.edit().putInt("reminder", i).apply(); d.dismiss()
            }.show()
    }

    override fun finish() {
        if (nfc?.isEnabled == true) when (prefs.getInt("reminder", 0)) {
            1 -> Toast.makeText(this, "NFC masih aktif, matikan untuk hemat baterai", Toast.LENGTH_LONG).show()
            2 -> startActivity(Intent(Settings.ACTION_NFC_SETTINGS))
        }
        super.finish()
    }
}

private const val URL_REPO = "https://github.com/uuzfirdauz/CekSaldoNFC"
private const val URL_SAWERIA = "https://saweria.co/uuzfirdauzz"
private const val URL_DOWNLOAD = "$URL_REPO/releases/latest/download/CekSaldoNFC.apk"
private const val SHARE_TEXT = "💳 Cek saldo e-money, Flazz, Brizzi, TapCash, KMT cukup tempel kartu ke HP!\n" +
    "Gratis, tanpa iklan, tanpa internet.\n\n" +
    "⬇️ Download Cek Saldo NFC:\n$URL_DOWNLOAD\n\n" +
    "Syarat: HP Android dengan fitur NFC."

object BuildConfigVersion {
    fun name(a: AppCompatActivity): String =
        runCatching { a.packageManager.getPackageInfo(a.packageName, 0).versionName }.getOrNull() ?: ""
}
