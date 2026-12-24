# Catatan Lanjutan v0.2.0

Branch: `feature/v0.2.0`. Dikerjakan satu agen (tanpa sub-agen, untuk menghemat kuota).
Jika sesi terhenti: baca file ini, `git log`, lalu hasil CI terakhir, kemudian lanjutkan item yang belum dicentang.

## Diagnosis awal (belum terbukti di perangkat)
- Controller sering putus: tidak ada foreground service/WifiLock di pengendali, target tanpa wake lock, batas diam 15 dtk, tidak ada sambung ulang.
- Direct Touch / Accessibility: status "aktif" dibaca dari Settings walau layanan belum tersambung; kegagalan gesture tidak dilaporkan; antrean gesture bisa macet; APK sideload kena "setelan terbatas".
- Delay mouse Bluetooth: setiap gerakan jadi satu report yang antre tanpa digabung.

## Tahap
- [x] A. Rust: pesan pointer (mouse Wi-Fi), antrean video pendek
- [x] B. Trackpad bersama + scroll strip, penggabungan report BT, keyboard PC (landscape/portrait)
- [x] C. Stabilitas: foreground service pengendali, lock, resume sesi, bitrate adaptif
- [x] D. Accessibility: status nyata, diagnostik, laporan error ke pengendali, kursor di target, mouse Wi-Fi
- [x] E. Test: unit, smoke JNI di CI, instrumented end-to-end di emulator
- [x] F. Versi 0.2.0, CHANGELOG, dokumentasi, rilis
Status: semua tahap selesai di branch. Rilis terbit otomatis setelah PR digabung ke `main`. Berikutnya: hasil uji fisik 0.2.0 (lihat STATUS.md).
