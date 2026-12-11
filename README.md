# Cek Saldo NFC

Aplikasi Android untuk cek saldo kartu uang elektronik lewat NFC: e-money, Flazz, Brizzi, TapCash, MegaCash, JakCard, KMT, JakLingko.

## Download

**[⬇️ Download APK terbaru](https://github.com/uuzfirdauz/CekSaldoNFC/releases/latest/download/CekSaldoNFC.apk)**

Cara pasang:
1. Buka link di atas dari HP Android, lalu unduh APK-nya.
2. Buka file APK. Jika diminta, izinkan "Instal aplikasi tidak dikenal" untuk browser atau file manager.
3. Nyalakan NFC, buka aplikasi, lalu tempelkan kartu di belakang HP.

Butuh HP dengan NFC, Android 5.0 atau lebih baru.

## Build sendiri

Buka folder ini di Android Studio → tunggu Gradle sync → Run ke HP (NFC aktif).
Build APK: Build > Build APK(s). Hasil release ±2–4 MB.

Struktur:
- MainActivity.kt: UI, toggle NFC, mode gelap, menu Bagikan, pengingat NFC saat keluar
- CardReader.kt: pembaca kartu. Tambah kartu baru dengan membuat object `CardBalanceReader` baru dan mendaftarkannya di `READERS`.

Catatan: perintah APDU e-money Mandiri diambil dari referensi open-source, bukan dokumentasi resmi. Uji dengan kartu asli.

## Sumber perintah APDU
- github.com/muhakmal/osp-kue-reader (Apache-2.0)
- github.com/rivaldiekaptrrr/Track-app
JakLingko adalah kartu co-brand bank (Mandiri/BNI/DKI/BRI), jadi dibaca lewat pembaca bank penerbitnya.
