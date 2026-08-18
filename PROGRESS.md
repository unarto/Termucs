# Progress Status TERMUC

## SELESAI
- [x] Audit struktur project TERMUC dan mekanisme pembukaan file (`MainActivity`, `FileHelper`, `EditFragment`).
- [x] Konfigurasi `<intent-filter>` pada `AndroidManifest.xml` untuk `MainActivity` dengan `android:launchMode="singleTask"`, menangani `ACTION_VIEW` dan `ACTION_EDIT`, skema `content` dan `file`, serta MIME type relevan (`text/*`, `application/json`, `application/xml`, `application/javascript`, `application/x-sh`, `application/x-c`, `application/x-c++`, `application/octet-stream`) dan ekstensi file kode sumber umum.
- [x] Implementasi URI resolver di `FileHelper.resolveUriToFile` yang menangani skema `file://` dan `content://` secara aman (termasuk Storage Access Framework Document URI, `MediaStore`, dan fallback streaming via `ContentResolver` untuk Scoped Storage).
- [x] Implementasi `handleIncomingIntent` dan `onNewIntent` di `MainActivity.java` untuk menangani `ACTION_VIEW`, `ACTION_EDIT`, `ACTION_SEND`, `ACTION_SEND_MULTIPLE` baik saat app baru dibuat (`onCreate`) maupun saat sudah berjalan (`onNewIntent`).
- [x] Konfigurasi GitHub Actions workflow (`.github/workflows/build-debug.yml`) dengan regenerasi otomatis `gradle-wrapper.jar` segar (`gradle wrapper --gradle-version 8.2 --distribution-type bin`) untuk mengatasi isu corrupt binary wrapper jar pada repo hasil import.
- [x] Konfigurasi APK ABI Split pada `app/build.gradle` untuk arsitektur `arm64-v8a`, `armeabi-v7a`, `x86_64`, dan `x86`.
- [x] Validasi kompilasi Gradle (`compile_applet`) sukses.

## SEDANG DIKERJAKAN
- Tidak ada.

## TERTUNDA
- Tidak ada.

## BELUM DIKERJAKAN
- Tidak ada.

## DITEMUKAN
- Tidak ada kendala baru.

## DIBATALKAN
- [x] Penghapusan asumsi integrasi eksternal RunCommandService Termux CLI wrapper (digantikan dengan target langsung editor internal TERMUC).
