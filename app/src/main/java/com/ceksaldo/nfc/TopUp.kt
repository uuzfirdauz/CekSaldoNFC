package com.ceksaldo.nfc

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/** Aplikasi resmi untuk top up per jenis kartu. Kalau tidak terpasang → Play Store. */
object TopUp {
    data class BankApp(val label: String, val pkg: String?, val search: String)

    fun appFor(cardType: String): BankApp = when {
        cardType.startsWith("Mandiri") -> BankApp("Livin' by Mandiri", "id.bmri.livin", "Livin by Mandiri")
        cardType.startsWith("BCA")     -> BankApp("BCA mobile", "com.bca", "BCA mobile")
        cardType.startsWith("BNI")     -> BankApp("wondr by BNI", "id.bni.wondr", "wondr by BNI")
        cardType.startsWith("BRI")     -> BankApp("BRImo", "id.co.bri.brimo", "BRImo")
        // Paket belum dipastikan → pakai pencarian Play Store
        cardType.contains("JakCard")   -> BankApp("JakOne Mobile", null, "JakOne Mobile Bank DKI")
        cardType.contains("MegaCash")  -> BankApp("M-Smile Bank Mega", null, "Bank Mega M-Smile")
        cardType.contains("KMT")       -> BankApp("Access by KAI Commuter", null, "KAI Commuter")
        else -> BankApp("aplikasi bank", null, "top up e-money")
    }

    /** Aplikasi umum yang juga menjual top up e-money. */
    val OTHERS = listOf(
        BankApp("Shopee", "com.shopee.id", "Shopee"),
        BankApp("DANA", "id.dana", "DANA dompet digital"),
        BankApp("Tokopedia", "com.tokopedia.tkpd", "Tokopedia"),
        BankApp("GoPay", "com.gojek.gopay", "GoPay"),
        BankApp("OVO", "ovo.id", "OVO"),
        BankApp("LinkAja", "com.telkom.mwallet", "LinkAja"),
    )

    /** Daftar pilihan: aplikasi resmi kartu di urutan pertama, lalu aplikasi lain. */
    fun choices(cardType: String) = listOf(appFor(cardType)) + OTHERS

    fun isInstalled(ctx: Context, app: BankApp) =
        app.pkg != null && ctx.packageManager.getLaunchIntentForPackage(app.pkg) != null

    fun open(ctx: Context, app: BankApp) {
        // 1. Sudah terpasang → buka
        app.pkg?.let { p ->
            ctx.packageManager.getLaunchIntentForPackage(p)?.let { ctx.startActivity(it); return }
        }
        // 2. Belum terpasang → Play Store (aplikasi), lalu browser sebagai cadangan
        val market = app.pkg?.let { "market://details?id=$it" } ?: "market://search?q=${Uri.encode(app.search)}"
        val web = app.pkg?.let { "https://play.google.com/store/apps/details?id=$it" }
            ?: "https://play.google.com/store/search?q=${Uri.encode(app.search)}&c=apps"
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(market)))
        } catch (e: ActivityNotFoundException) {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web)))
        }
    }
}
