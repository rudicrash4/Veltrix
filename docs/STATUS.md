# Status Implementasi (0.3.0)

Semua perubahan 0.3.0 **belum diuji pada perangkat fisik**.

## Hasil uji fisik pemilik (versi 0.2.0)
Galaxy A07 dan Oppo A18: lebih lancar. Oppo: Aksesibilitas tidak bisa diaktifkan dan tidak ada opsi "izinkan setelan terbatas".
Bluetooth: kursor lag/loncat, scroll patah (saat Wi-Fi aktif). Wi-Fi: mouse lancar, UI dan tombol klik kurang rapi.
Screen control: sentuhan tertunda sampai beberapa detik.

## Diuji otomatis (emulator Android 15 dan 16, satu emulator sebagai pengendali sekaligus target)
- Pairing, TLS, sambung ulang, tap/swipe/pointer/drag, sentuhan langsung (turun-gerak-angkat).
- Teks dan Backspace lewat Aksesibilitas; frame video didekode dan di-ACK; kirim file 3 MB.
- Semua layar dan tab terbuka; keyboard muat di portrait dan landscape; rotasi tetap benar saat bahasa/tema dipilih.
- APK release (R8) terpasang, terbuka, dan layanan Aksesibilitasnya tersambung.
- Unit test: antrean report HID, urutan request USB AOA, pembatas frame video, pemetaan tombol, layer Fn, validasi protokol Rust.

## Diuji sebagian
- USB: hanya byte request (unit test) dan tampilan "tidak didukung" di emulator.
- Keyboard Veltrix (IME) menerima KEY_EVENT: hanya pemetaan kode yang diuji.

## Belum diuji
- Bluetooth: discovery, pairing, reconnect, kelancaran kursor, koeksistensi dengan Wi-Fi 2,4 GHz.
- USB pada dua ponsel nyata (termasuk apakah A07/A18 menerima HID dari host Android).
- Penurunan delay Screen Control pada jaringan nyata; CPU, baterai.
- Samsung One UI dan Oppo ColorOS, termasuk efek `exported="true"` pada Aksesibilitas Oppo.

## Batasan Android / perangkat
- Restricted settings tidak bisa dan tidak akan dilewati. Jika ColorOS tidak memberi opsi, Aksesibilitas tidak aktif;
  mouse/keyboard Bluetooth atau USB serta melihat layar tetap bisa. Jalur resmi lain: pemasangan lewat toko aplikasi atau `adb install`.
- Tanpa root, aplikasi tidak bisa menjadikan ponsel USB HID *device*; mode USB hanya berjalan dengan ponsel pengendali sebagai host.
- Tanpa keyboard Veltrix, F1-F12 dan sebagian kombinasi tidak bisa dikirim lewat Wi-Fi (tombolnya diredupkan).

## Masalah yang diketahui
- APK ditandatangani kunci debug; bila pemasangan ditolak karena tanda tangan berbeda, copot versi lama dulu.
- Belum ada review independen.

## Urutan uji fisik yang disarankan
1. Pasang 0.3.0 di kedua ponsel.
2. Bluetooth: cari perangkat, pairing, gerak dan scroll; ulangi dengan Wi-Fi mati, 2,4 GHz, 5 GHz.
3. USB: ikuti petunjuk di layar Kabel USB, coba kedua arah (Samsung host, lalu Oppo host).
4. Wi-Fi: Direct Touch (geser lama, ketuk cepat), keyboard.
5. Oppo: coba aktifkan Aksesibilitas; jika gagal, "Salin laporan aksesibilitas" di layar Target dan kirimkan.
