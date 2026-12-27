# Status Implementasi (0.4.0)

Semua perubahan 0.4.0 **belum diuji pada perangkat fisik**. Pengguna Bluetooth harus **hapus pairing lalu pairing ulang** (deskriptor HID berubah).

## Hasil uji fisik pemilik (versi 0.3.0)
USB lancar. Bluetooth (tanpa Wi-Fi): kursor patah/loncat/terlalu cepat, tombol kadang tidak merespons. Wi-Fi mouse lancar tetapi
berperilaku lain dari Bluetooth di Blockbench Web.

## Diuji otomatis (emulator Android 15 dan 16, lulus)
- Antrean report: penggabungan, batas, urutan klik, kirim ulang report gagal; modifier + klik; gain pointer; ukuran trackpad.
- Trackpad 3:4 di mouse dan combo (BT, USB, Wi-Fi), portrait dan landscape; keyboard muat di mode keyboard dan combo.
- Koneksi Wi-Fi: setujui tanpa langkah di pengendali, tolak, perangkat tersimpan tetap bertanya, terima otomatis hanya bila diaktifkan, cabut kepercayaan.
- Sambung ulang, sentuhan/pointer, teks, video, transfer file, APK release terpasang dan terbuka.

## Belum diuji
- Bluetooth sama sekali (emulator tidak mendukung): kelancaran, klik, scroll, scroll horizontal, QoS, discovery, pairing, reconnect,
  dengan dan tanpa Wi-Fi. Penyebab lag adalah dugaan kuat dari laporan proyek lain, belum dibuktikan pada ponsel pengguna.
- USB fisik setelah report mouse menjadi 5 byte.
- Wi-Fi tanpa internet (tidak ada kode yang memakai internet, tetapi tidak diuji khusus), Blockbench, CPU, latensi, baterai.
- Dialog pengaturan mouse (dibuka dan digeser) tidak diuji otomatis.

## Batasan Android
- Lewat Wi-Fi hanya sentuhan yang bisa disuntikkan; klik tengah dan modifier + klik tidak tersedia.
- Tanpa root, ponsel tidak bisa menjadi perangkat USB HID; mode USB membutuhkan pengendali sebagai host.
- Restricted settings (Oppo) tidak dilewati.
- Kelas perangkat Bluetooth hanya perkiraan dukungan HID; kepastian baru ada setelah tersambung.

## Masalah yang diketahui
- Koneksi pertama tanpa QR bergantung pada pencocokan kode yang opsional (lihat SECURITY.md).
- APK ditandatangani kunci debug; bila pemasangan ditolak, copot versi lama.
- Audit hanya oleh penulis; tidak ada review independen atau pemeriksaan kebocoran memori khusus.

## Urutan uji fisik yang disarankan
1. Pasang 0.4.0; hapus pairing Bluetooth di kedua perangkat, pairing ulang.
2. Bluetooth: gerak pelan/cepat, klik kiri/tengah/kanan, drag, scroll. Bila patah, Pengaturan mouse > Laju laporan 45; bila lambat, 90.
3. Ulangi dengan Wi-Fi menyala (2,4 GHz dan 5 GHz).
4. USB: pastikan masih lancar.
5. Combo mode, dan Ctrl/Shift + klik di Blockbench lewat Bluetooth/USB.
6. Wi-Fi: hubungkan, setujui di Target.
