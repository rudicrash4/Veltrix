# Status Implementasi (0.2.0)

Belum semua kriteria selesai terpenuhi: perubahan 0.2.0 **belum diuji pada perangkat fisik**.

## Hasil uji fisik pemilik (versi 0.1.0, bukan 0.2.0)
Galaxy A07 (Android 16) dan Oppo A18: Bluetooth HID, pintasan, dan transfer file berfungsi; mouse dan keyboard perlu perbaikan tata letak; Wi-Fi sering putus; mirroring cukup; Direct Touch gagal; Mode Target berjalan di Samsung; Aksesibilitas gagal di Samsung dan dibatasi sistem di Oppo.

## Lulus uji otomatis di emulator (Android 15 dan 16, satu emulator sebagai pengendali sekaligus target)
- Pairing dengan kode sama di kedua sisi, koneksi TLS.
- Tap (termasuk pemetaan koordinat), swipe, gerak/klik/drag mouse Wi-Fi lewat Aksesibilitas.
- Sambung ulang otomatis setelah socket kontrol ditutup paksa, tanpa persetujuan ulang.
- Frame layar diterima dan didekode; kirim file 3 MB dengan isi sama.
- Putus manual tidak menyambung ulang; tes mandiri Aksesibilitas berhasil.
- Semua layar terbuka; keyboard muat di portrait dan landscape; ketuk ganda trackpad = dua klik.
- APK release (R8) terpasang, terbuka, dan layanan Aksesibilitasnya tersambung.

Juga: unit test Rust dan Kotlin, smoke test JNI, lint, build APK debug dan release.

Catatan: dua run sebelumnya gagal sekali karena tap tidak sampai ke jendela uji. Dugaan penyebabnya dialog sistem emulator yang menutupi aplikasi (terlihat di tangkapan layar); setelah dimatikan run lulus. Dugaan ini belum terbukti.

## Diuji sebagian
- Sambung ulang: hanya dengan menutup socket, bukan Wi-Fi yang benar-benar putus, pindah jaringan, atau layar mati lama.
- Preview Direct Touch: pemetaan koordinat diuji terpisah, tidak sebagai gestur jari penuh di layar mirroring antar dua ponsel.

## Belum diuji
- Bluetooth HID (emulator tidak mendukung), termasuk trackpad baru, penggabungan report, dan keyboard PC di PC/ponsel nyata.
- Perilaku Samsung One UI dan Oppo ColorOS, termasuk penyebab kegagalan Aksesibilitas di Samsung (tidak bisa direproduksi di emulator).
- Foreground service pengendali di latar belakang, penghematan baterai pabrikan, rotasi saat mirroring.
- PSS, CPU, latensi, baterai.

## Tidak didukung karena batasan Android
- Penyuntikan tombol hardware sembarang lewat Wi-Fi.
- Menampilkan layar aman/DRM atau melewati lock screen dan dialog izin.
- Membuka "setelan terbatas" secara otomatis; pengguna harus melakukannya sendiri.
- Menyalakan hotspot otomatis.
- Bluetooth HID pada ponsel tanpa profil HID Device.

## Masalah yang diketahui
- APK ditandatangani kunci debug. Pindah dari 0.1.0 harus copot pemasangan dulu.
- Pintasan buatan sendiri hanya untuk Bluetooth.
- Clipboard dari target hanya diterima saat layar "Keyboard dan tombol" terbuka.
- Belum ada review independen.

## Urutan uji fisik yang disarankan
1. Copot 0.1.0, pasang 0.2.0 di kedua ponsel.
2. Target Samsung: aktifkan Aksesibilitas (jika diblokir: Info aplikasi > menu titik tiga > Izinkan setelan terbatas), lalu jalankan tes mandiri di layar Target.
3. Wi-Fi: Direct Touch, "Mouse saja", diamkan 10 menit, matikan Wi-Fi sebentar.
4. Bluetooth: trackpad, strip scroll, keyboard portrait dan landscape.
5. Jika gagal: salin log dari Diagnostik di kedua ponsel.
