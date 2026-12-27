# Catatan Lanjutan v0.3.0

Branch: `feature/v0.3.0` (dari `main` setelah v0.2.0 rilis). Dikerjakan satu agen (tanpa sub-agen, untuk menghemat kuota).
Jika sesi terhenti: baca file ini, `git log`, lalu hasil CI terakhir (`gh run list -b feature/v0.3.0`), lanjutkan item yang belum dicentang.
Permintaan lengkap: hasil uji v0.2.0 (Galaxy A07, Oppo A18) + A auto-discovery BT, B perbaikan mouse BT, C keyboard PC di BT+Wi-Fi,
D mode USB (mouse+keyboard), E pindah kontrol tanpa putus, F redesain UI kaca + ikon vektor, G optimasi terukur, audit, v0.3.0.

## Temuan investigasi
- Mouse BT: report dikirim tanpa jeda, jadi menumpuk saat radio sibuk (Wi-Fi 2,4 GHz) lalu datang sekaligus; tidak ada QoS HID; ambang geser ikut terkirim sebagai loncatan.
- Screen Control: video bisa tertimbun di buffer TCP (256 KB ~ 1,4 dtk pada 1,5 Mbps); gesture baru dikirim saat jari diangkat lalu diputar ulang selama durasi aslinya.
- USB: tanpa root memungkinkan lewat AOA 2.0 HID (pengendali = USB host, pola scrcpy OTG). Target tidak perlu aplikasi.
- Oppo A18: tidak bisa dipastikan dari sini. Manifest `exported=false` berbeda dari contoh resmi (diubah); tambah diagnostik status sebenarnya.
  Tidak akan menyarankan cara melewati "restricted settings".
- Pesan jenis baru ditolak decoder peer lama, jadi harus dijaga bit capability.

## Tahap
- [x] 1. Baseline ukuran APK/RAM di CI
- [x] 2. Rust + protokol: KEY_EVENT(28), TOUCH_STREAM(29), VIDEO_ACK(42)
- [x] 3. Pipa report HID berpacing (BT+USB), QoS, trackpad halus
- [x] 4. Bluetooth discovery/pairing/reconnect
- [x] 5. Mode USB (AOA HID)
- [x] 6. Keyboard PC lintas mode (Fn, Wi-Fi), layar kontrol tunggal dengan tab
- [x] 7. Screen Control: sentuhan langsung, kontrol aliran video
- [x] 8. Accessibility/Oppo: manifest + diagnostik
- [x] 9. UI kaca + ikon vektor
- [x] 10. Optimasi + audit (NSD, pelepasan resource)
- [x] 11. Test, dokumentasi, versi 0.3.0, PR

## Status akhir (2026-12-27)
Semua tahap selesai di branch; CI hijau (run 52049917644, commit sebelum pembaruan dokumen ini). PR ke `main` dibuka.
Sisa: pengguna menguji di perangkat fisik (lihat STATUS.md), lalu merge bila setuju (merge merilis v0.3.0).
Catatan: satu run emulator API 35 sebelumnya gagal sekali pada "timed out waiting for tap" dan lulus pada run berikutnya; penyebab belum diketahui.
