# Status Implementasi (0.1.0)

Belum ada satu pun fitur yang diuji pada perangkat Android fisik maupun emulator. Aplikasi ini **belum memenuhi kriteria selesai**.

## Sudah diuji otomatis
- Rust core (unit test): descriptor dan report HID, validasi frame, antrean prioritas, kode pairing, pemetaan koordinat.
- Jembatan JNI: smoke test manual di JVM host dengan `-Xcheck:jni` (belum menjadi bagian CI).
- Kotlin (unit test): parsing QR, batas alamat lokal, rate limiter, helper payload.
- GitHub Actions: kompilasi Rust untuk dua ABI, lint, APK debug dan release.

## Diimplementasikan, belum diuji di perangkat
- Bluetooth HID: deteksi dukungan, mouse/touchpad, keyboard US, tombol khusus, pintasan preset dan buatan sendiri, tombol media.
- Wi-Fi: TLS 1.3 dua arah, pairing dengan kode 6 digit, QR, IP manual, NSD, perangkat tersimpan, riwayat, cabut kepercayaan.
- Mode Target: foreground service, gesture Accessibility, keyboard Veltrix (IME), navigasi, media.
- Layar: MediaProjection + H.264, Direct Touch, Mouse Preview, rotasi, pilihan 480p/720p.
- Transfer file dua arah: konfirmasi, progres, CRC per potongan, SHA-256, lanjutkan saat dikirim ulang.
- Clipboard manual (mati secara default), diagnostik, salin log, UI Indonesia/Inggris, tema terang/gelap.

## Hanya sebagian
- Kualitas adaptif: frame dibuang saat jaringan tertinggal, tetapi resolusi dan bitrate hanya dipilih manual.
- Pemulihan koneksi: sambung ulang dilakukan manual, tidak otomatis.
- Pintasan buatan sendiri hanya untuk Bluetooth. Wi-Fi hanya menyediakan aksi yang tetap.
- Clipboard dari target hanya diterima saat layar "Keyboard dan tombol" terbuka.
- Pengendali tidak memakai foreground service, sehingga Android bisa memutus sesi saat aplikasi lama di latar belakang.

## Belum dikerjakan
- Pengukuran PSS, heap, CPU, latensi, dan baterai.
- Uji integrasi/instrumentasi Android dan uji kompatibilitas Android 15/16, termasuk Galaxy A07.
- Tanda tangan rilis dengan keystore milik pemilik.

## Tidak didukung karena batasan Android
- Penyuntikan tombol hardware sembarang lewat Wi-Fi.
- Menampilkan layar aman/DRM atau melewati lock screen dan dialog izin.
- Menyalakan hotspot otomatis.
- Bluetooth HID pada ponsel yang stack-nya tidak menyediakan profil HID Device.

## Urutan uji yang disarankan
1. Pasang APK di dua ponsel, buka Diagnostik.
2. Bluetooth HID: izin, daftar HID, pasangkan, mouse, keyboard.
3. Wi-Fi: aktifkan Mode Target, pairing lewat daftar, QR, dan IP; coba tolak.
4. Aktifkan Aksesibilitas, uji tap/swipe/drag, lalu berbagi layar dan rotasi.
5. Kirim file kecil dan besar, putuskan di tengah, kirim ulang.
6. Putus-sambung berulang sambil memantau crash dan memori.
