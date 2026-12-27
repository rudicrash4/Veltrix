# Catatan Lanjutan v0.4.0

Branch: `feature/v0.4.0` (dari `main` setelah v0.3.0 rilis). Satu agen, tanpa sub-agen (hemat kuota).
Jika sesi terhenti: baca file ini, `git log`, hasil CI terakhir, lanjutkan item yang belum dicentang.

## Temuan
- USB (lancar menurut uji pengguna) memakai trackpad, delta, dan antrean yang sama dengan Bluetooth -> masalah ada di transport BT.
- Stack BT memaksa sniff mode; report berlebih mengantre lalu datang bergerombol (host Android/Windows lalu mengakselerasinya = loncat).
  Sumber: github.com/oleroma/GyroPhone/pull/2, github.com/Poggecci/couchmouse/issues/6.
- `sendReport` gagal -> report dibuang (klik hilang / tombol tertinggal).
- Modifier keyboard tidak ikut saat klik mouse (Ctrl+klik tidak pernah terkirim).
- Wi-Fi: aplikasi biasa hanya bisa menyuntik sentuhan (Accessibility), bukan event mouse. Tidak bisa disamakan penuh.

## Tahap
- [x] 1. BT/HID: laju report BT, retry, QoS, urutan modifier+mouse
- [x] 2. Pengaturan mouse per koneksi (live), scroll horizontal (AC Pan)
- [x] 3. Trackpad 3:4
- [x] 4. Combo mode
- [x] 5. Wi-Fi: persetujuan cukup di Target, perangkat tepercaya opsional
- [x] 6. Wi-Fi mouse: tombol konsisten, jalur mouse asli lewat BT/USB
- [x] 7. Discovery BT + audit
- [x] 8. Test, dokumen, versi 0.4.0, CI, PR

## Status akhir
Semua tahap selesai; CI hijau (run 52138888671) sebelum pembaruan dokumen. PR ke `main` dibuka; merge merilis v0.4.0.
Sisa: uji fisik (STATUS.md). Jika Bluetooth masih patah, minta: merek/OS kedua perangkat, laju laporan yang dicoba, log Diagnostik.
