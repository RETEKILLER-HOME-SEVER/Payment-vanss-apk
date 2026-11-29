# PAY VANSS (Android)

Membaca notifikasi DANA Bisnis dan meneruskannya ke bot `zang.js` (`POST /api/payvanss/notify`, HMAC-SHA256).

## Cara mendapat APK (tanpa Android Studio)

1. Buat akun di https://github.com lalu buat repositori baru (boleh Private), misalnya `pay-vanss`.
2. Unggah **seluruh isi folder ini** (folder `app`, `.github`, dan file `build.gradle.kts`, `settings.gradle.kts`, `gradle.properties`, `.gitignore`):
   - Di repositori: **Add file → Upload files**, seret semua isi folder, lalu **Commit changes**.
   - Pastikan folder tersembunyi `.github/workflows/build.yml` ikut terunggah. Jika tidak: **Add file → Create new file**, ketik nama `.github/workflows/build.yml`, tempel isi file itu, Commit.
3. Buka tab **Actions** → workflow **Build APK PAY VANSS** akan jalan otomatis (3–6 menit). Kalau tidak jalan, pilih workflow itu → **Run workflow**.
4. Setelah centang hijau, klik run tersebut → bagian **Artifacts** → unduh **PAY-VANSS-apk** (zip berisi `app-debug.apk`).
5. Ekstrak zip, pasang `app-debug.apk` di HP Android (izinkan "pasang dari sumber tidak dikenal").

## Setelah terpasang

1. Buka aplikasi → ikuti layar **Persiapan**:
   - **Akses Notifikasi**: nyalakan PAY VANSS.
     Jika abu-abu (Android 13+): Info Aplikasi → ⋮ → **Izinkan pengaturan terbatas**, lalu ulangi.
   - Izin pemberitahuan, baterai **tanpa batasan**, dan **mulai otomatis** (Xiaomi/Oppo/Vivo/Samsung).
   - Kunci aplikasi di Recent Apps.
2. Tab **Pengaturan**: isi **Alamat server** (contoh `http://123.45.67.89:3000`) dan **Kunci rahasia** (dari WhatsApp: `payvanss key`).
3. Ketuk **Tes koneksi**. Harus muncul "Terhubung… PAY VANSS aktif".
4. Di bagian "Aplikasi yang dipantau": bawaan sudah memantau aplikasi yang namanya mengandung "dana". Jika DANA Bisnis tidak terbaca, buat satu notifikasi dari DANA Bisnis lalu nyalakan paketnya di daftar (muncul otomatis).

## Build manual (jika punya Android Studio)

Buka folder ini di Android Studio → Build → Build APK(s).
