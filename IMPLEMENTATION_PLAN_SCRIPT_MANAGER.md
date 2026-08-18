# IMPLEMENTATION PLAN: SCRIPT MANAGER UNTUK TERMUC

Dokumen ini berisi rencana implementasi teknis fitur **Script Manager**, **Script Editor**, dan **Script Executor** pada aplikasi **TermuC**, yang dirancang murni berdasarkan arsitektur dan source code aktual TermuC.

---

## 1. Audit Arsitektur & Source Code Aktual (Existing Codebase)

Berdasarkan audit mendalam terhadap source code aktual TermuC:

### 1.1 `cn.rbc.termuc.Utils`
- **Mekanisme Eksekusi Termux (`Utils.run`)**:
  - Mengirim Intent ke Service: `com.termux.app.RunCommandService` dengan Action `com.termux.RUN_COMMAND`.
  - Extras yang digunakan:
    - `com.termux.RUN_COMMAND_PATH`: Binary atau script yang akan dieksekusi (misal `/data/data/com.termux/files/usr/bin/bash`).
    - `com.termux.RUN_COMMAND_ARGUMENTS`: Array argumen (`String[]`).
    - `com.termux.RUN_COMMAND_WORKDIR`: Lokasi working directory (`String pwd`).
    - `com.termux.RUN_COMMAND_BACKGROUND`: Boolean flag (`true` untuk background, `false` untuk sesi foreground/interaktif).
    - `com.termux.RUN_COMMAND_SESSION_ACTION`: String (`"0"` untuk open session baru).
  - Menggunakan `startForegroundService` (Android 8.0+) atau `startService`.
- **Verifikasi Instalasi Termux (`Utils.testApp`)**: Memeriksa keberadaan package `com.termux` melalui `PackageManager.getPackageInfo(TERMUX, ...)`.
- **Inisialisasi Termux (`Utils.initBack`, `Utils.copyJump`)**: Memandu setup storage, draw over apps, ignore battery optimization, dan allow-external-apps.
- **Escape Argument (`Utils.escape`)**: Menangani escaping karakter spesial shell (`\`, `` ` ``, `$`, `"`).

### 1.2 `cn.rbc.termuc.FileHelper`
- **Abstraksi File System Ganda**:
  - Storage Biasa / External Storage (`/storage/emulated/0/...`): Menggunakan API `java.io.File`, `FileInputStream`, `FileOutputStream`.
  - Termux Private Storage (`/data/data/com.termux/...`): Menggunakan Storage Access Framework (SAF) melalui `DocumentsContract` dan `Application.getInstance().treeUri`.
- **Operasi I/O**:
  - `lists(File f, FileFilter filter)`: Menampilkan isi folder baik file lokal maupun Document SAF Termux.
  - `createFile(File f, boolean isDir)`: Membuat file/folder baru.
  - `rename(File f, String n)`: Mengubah nama file/folder.
  - `removeFiles(File f)`: Menghapus file atau folder rekursif.
  - `openInputStream(File f)` & `openOutputStream(File f)`: Stream I/O transparan.
  - `resolveUriToFile(Context context, Uri uri)`: Resolusi URI dari file manager eksternal.

### 1.3 `cn.rbc.termuc.MainActivity`
- **Orkestrasi UI Utama**:
  - Mengelola browser file side panel (`FileAdapter`, `pwd`), tab editor (`HeaderAdapter`, `tabScroller`), action bar menu, debugging panel.
  - Membuka file ke editor melalui `openFile(File f)`.
  - Membuka file project multi-tab melalui `openProjFiles(List<String> opens)`.
  - Manajemen lifecycle dan state persistence (`onSaveInstanceState`, `onRestoreInstanceState`).

### 1.4 `cn.rbc.termuc.EditFragment`
- **Editor Core**:
  - Membungkus komponen `TextEditor` (`cn.rbc.codeeditor.view.TextEditor`).
  - Menentukan tipe file (`EditFragment.fileType(File f)`): Mendeteksi C/C++, Java, JS, JSON, XML, Sh, Py, MD, TXT.
  - Memeriksa status executable (`EditFragment.isExecutable(int type)`).
  - Menyimpan isi berkas (`save()`).

### 1.5 `AndroidManifest.xml`
- **Permission Termux**: Sudah mendeklarasikan `<uses-permission android:name="com.termux.permission.RUN_COMMAND"/>`.
- **Permission Storage**: Mendeklarasikan `MANAGE_EXTERNAL_STORAGE`, `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE`.
- **Query Package**: Mendeklarasikan `<queries><package android:name="com.termux"/></queries>` untuk visibilitas package Termux di Android 11+.

---

## 2. Arsitektur Fitur Baru (Single Responsibility Principle)

Fitur Script Manager dirancang secara modular tanpa membuat "God Class", "Manager Raksasa", atau merusak arsitektur TermuC yang sudah ada:

```
                          ┌───────────────────────────┐
                          │       MainActivity        │
                          └─────────────┬─────────────┘
                                        │ Buka UI Script Manager / Open File
                                        ▼
                          ┌───────────────────────────┐
                          │   ScriptManagerDialog /   │ (UI Layer: Dialog & List)
                          │   ScriptBottomSheet       │
                          └──────┬─────────────┬──────┘
                                 │             │
                    Aksi File    │             │ Aksi Eksekusi
                                 ▼             ▼
       ┌───────────────────────────┐         ┌───────────────────────────┐
       │     ScriptRepository      │         │      ScriptExecutor       │
       └─────────────┬─────────────┘         └─────────────┬─────────────┘
                     │                                     │
                     │ Menggunakan                         │ Memanfaatkan Intent
                     ▼                                     ▼
       ┌───────────────────────────┐         ┌───────────────────────────┐
       │        FileHelper         │         │  Utils.run / Termux API   │
       │ (Mekanisme I/O Existing)  │         │    (Contract Existing)    │
       └───────────────────────────┘         └───────────────────────────┘
```

### 2.1 Komponen & Tanggung Jawab

| Komponen | Layer | Tanggung Jawab |
|---|---|---|
| `ScriptModel` | Model | Menyimpan entitas data script: `name`, `file` (`java.io.File`), `extension`, `isExecutable`, `size`, `lastModified`, `locationType` (Termux/External). |
| `ScriptRepository` | Data/Repository | Mengambil daftar script dari direktori target (Termux scripts / storage), membuat script baru, menghapus, mengubah nama, dan validasi ekstensi menggunakan `FileHelper`. |
| `ScriptExecutor` | Domain/Service | Menyiapkan command string, argumen shell, working directory, validasi ketersediaan Termux, validasi permissions, dan mendelegasikan eksekusi ke `Utils.run`. |
| `ScriptActionCallback` | Contract/Interface | Interface callback antara UI Script Manager dengan `MainActivity` (misal untuk membuka file di editor atau menampilkan snackbar/toast). |
| `ScriptManagerDialog` | Presentation/UI | Menampilkan daftar script dalam Dialog/BottomSheet, tombol Create, Search/Filter, serta Context Menu untuk aksi (Edit, Run, Run with Args, Rename, Delete). |
| `ScriptAdapter` | Presentation/Adapter | Adapter RecyclerView/ListView untuk merender list item script beserta badge status eksekusi (`.sh`, `.py`, `bash`, shebang `#bin`). |

---

## 3. Detail Fungsionalitas & Alur Komponen

### 3.1 Lokasi Script (Storage Strategy)
Script Manager akan mencari dan mengelola script dari direktori yang ditentukan secara deterministik:
1. **Termux Home Scripts Directory**:
   - Jika `Application.getInstance().treeUri` tersedia: `$HOME/scripts` atau `$HOME/.termux/scripts` atau `$HOME` direktori root Termux.
2. **External Storage Scripts Directory**:
   - Direktori `Utils.ROOT/TermuC/scripts` atau folder kerja aktif saat ini (`MainActivity.pwd`).
3. **Fleksibilitas Direktori**: Pengguna dapat memilih folder sumber script (Termux vs External) menggunakan mekanisme pemilihan direktori yang sudah ada di `MainActivity.popStorage`.

### 3.2 Script Actions & Alur Kerja

#### A. Create Script
1. Pengguna menekan tombol "New Script" pada `ScriptManagerDialog`.
2. Menampilkan dialog input nama script (misal: `backup.sh`, `deploy.py`).
3. `ScriptRepository.createScript(File targetDir, String name, String templateShebang)` memanggil `FileHelper.createFile(...)`.
4. Jika berhasil, template awal (`#!/bin/bash\n\n`) diisi ke file.
5. List di-refresh dan file langsung dibuka di editor via `MainActivity.openFile(file)`.

#### B. Edit Script (Integrasi Editor Existing)
1. Pengguna memilih aksi **Edit** pada item script.
2. `ScriptManagerDialog` memanggil callback `onScriptOpenRequested(File file)`.
3. `MainActivity` mengeksekusi `openFile(file)` yang sudah ada.
4. `EditFragment` memuat berkas dan mengaktifkan syntax highlighting serta tool editing TermuC.

#### C. Run Script (Integrasi Executor Existing)
1. Pengguna memilih aksi **Run** (atau **Run with Arguments**):
   - Jika *Run standard*: Argumen kosong.
   - Jika *Run with Arguments*: Dialog kecil muncul meminta string parameter/arguments.
2. `ScriptExecutor.execute(Context context, ScriptModel script, String args, boolean background)`:
   - Memeriksa apakah Termux terinstal (`Utils.testApp`).
   - Menentukan interpreter berdasarkan ekstensi/shebang:
     - `.sh` / `.bash` -> `/data/data/com.termux/files/usr/bin/bash`
     - `.py` -> `/data/data/com.termux/files/usr/bin/python`
     - `.js` / `.node` -> `/data/data/com.termux/files/usr/bin/node`
     - Tanpa ekstensi / biner -> langsung path script (jika executable).
   - Menyiapkan parameter array dan working directory (`script.getFile().getParent()`).
   - Memanggil `Utils.run(context, interpreterPath, finalArgs, workingDir, background)`.

#### D. Rename Script
1. Pengguna memilih aksi **Rename**.
2. Dialog input nama baru ditampilkan.
3. `ScriptRepository.renameScript(File scriptFile, String newName)` memanggil `FileHelper.rename(...)`.
4. Refresh list dan update tab jika file sedang terbuka di editor.

#### E. Delete Script
1. Pengguna memilih aksi **Delete** dengan konfirmasi dialog.
2. `ScriptRepository.deleteScript(File scriptFile)` memanggil `FileHelper.removeFiles(...)`.
3. Refresh list dan tutup tab jika file sedang terbuka.

---

## 4. Daftar File yang Akan Dibuat dan Diubah

### 4.1 File Baru yang Akan Dibuat
1. **`app/src/main/java/cn/rbc/termuc/script/ScriptModel.java`**
   - Data class representasi entitas script.
2. **`app/src/main/java/cn/rbc/termuc/script/ScriptRepository.java`**
   - Class pengelola operasi I/O file script menggunakan `FileHelper`.
3. **`app/src/main/java/cn/rbc/termuc/script/ScriptExecutor.java`**
   - Service class untuk orkestrasi eksekusi Termux `RunCommandService`.
4. **`app/src/main/java/cn/rbc/termuc/script/ScriptManagerDialog.java`**
   - Dialog UI untuk melihat daftar script, membuat, dan memilih aksi.
5. **`app/src/main/java/cn/rbc/termuc/script/ScriptAdapter.java`**
   - Adapter untuk list item script.
6. **`app/src/main/res/layout/dialog_script_manager.xml`**
   - Layout dialog daftar script dengan search bar, filter tipe, dan tombol New Script.
7. **`app/src/main/res/layout/item_script.xml`**
   - Layout untuk tiap baris script (nama file, badge ekstensi, path, action button).
8. **`app/src/main/res/layout/dialog_script_args.xml`**
   - Layout dialog input argumen sebelum eksekusi.

### 4.2 File Existing yang Akan Diubah
1. **`app/src/main/res/menu/main.xml`**
   - Menambahkan menu item `R.id.script_manager` ("Scripts") di action bar / overflow menu.
2. **`app/src/main/res/values/strings.xml`**
   - Menambahkan string resource baru: `scripts`, `new_script`, `run_script`, `run_with_args`, `script_args_hint`, `no_scripts_found`, `termux_not_available`, `script_executing`.
3. **`app/src/main/java/cn/rbc/termuc/MainActivity.java`**
   - Menambahkan handler menu `R.id.script_manager` untuk memunculkan `ScriptManagerDialog`.
   - Mengimplementasikan callback saat script dibuka atau dihapus.

---

## 5. Security & Permission Considerations

1. **Permission `com.termux.permission.RUN_COMMAND`**:
   - Wajib dipastikan di `AndroidManifest.xml` (sudah ada).
   - Pengguna perlu menyetujui izin runtime pada sistem Android jika diperlukan.
2. **Termux Configuration Requirement (`allow-external-apps`)**:
   - Termux v0.118+ mengharuskan properti `allow-external-apps = true` pada file `~/.termux/termux.properties`.
   - `Utils.initBack` sudah memiliki template panduan untuk ini. `ScriptExecutor` akan memberikan pesan informatif jika Termux menolak Intent karena konfigurasi tersebut belum aktif.
3. **Sanitasi Path & Argumen Shell**:
   - `ScriptExecutor` wajib memisahkan binary path dan argument array (`String[]`) secara terstruktur melalui extra Intent, bukan menggabungkan string mentah tanpa escape, guna mencegah command injection yang tidak diinginkan.

---

## 6. Error Handling & Edge Cases

| Skenario Error | Penanganan (Handling) |
|---|---|
| **Termux belum terinstall** | Deteksi via `PackageManager`. Munculkan dialog instalasi Termux (`Utils.testApp`). |
| **Izin `RUN_COMMAND` belum aktif** | Tampilkan dialog panduan permission / request runtime permission. |
| **File script tidak ditemukan / terhapus** | Tampilkan peringatan, refresh daftar script otomatis di UI. |
| **Storage Termux belum di-link (treeUri null)** | Arahkan pengguna untuk memilih direktori SAF Termux via `MainActivity.REQ_FOLDER`. |
| **Gagal membuat/menghapus file (I/O error)** | Tangkap `IOException`, tampilkan pesan error yang jelas via Toast/Dialog. |
| **Argumen dengan spasi / tanda kutip** | Parsing argumen menggunakan tokenizer shell yang tepat sebelum dikirim ke `Utils.run`. |

---

## 7. Tahapan Implementasi (Step-by-Step Execution Plan)

### Tahap 1: Persiapan Model & Resource
- Buat layout XML (`dialog_script_manager.xml`, `item_script.xml`, `dialog_script_args.xml`).
- Tambahkan string resources di `strings.xml`.
- Buat kelas `ScriptModel.java`.

### Tahap 2: Implementasi `ScriptRepository`
- Buat fungsi query direktori script menggunakan `FileHelper.lists`.
- Implementasikan filter ekstensi script (`.sh`, `.bash`, `.py`, `.js`, `.pl`, `.rb`, dll.).
- Implementasikan operasi CRUD (`createScript`, `deleteScript`, `renameScript`).

### Tahap 3: Implementasi `ScriptExecutor`
- Buat kelas `ScriptExecutor.java`.
- Hubungkan dengan contract `Utils.run` dan `com.termux.RUN_COMMAND`.
- Tambahkan parser argumen baris perintah (`String` $\rightarrow$ `String[]`).
- Tambahkan validasi kesiapan Termux (`Utils.testApp`).

### Tahap 4: Implementasi Presentation & UI
- Buat `ScriptAdapter.java` dan `ScriptManagerDialog.java`.
- Hubungkan event klik item ke Edit (membuka file di editor) dan Run (menjalankan script).
- Tambahkan menu context / popup untuk Rename, Delete, dan Run with Args.

### Tahap 5: Integrasi dengan `MainActivity`
- Tambahkan menu item "Scripts" di `res/menu/main.xml`.
- Tambahkan handler di `MainActivity.onOptionsItemSelected` untuk membuka `ScriptManagerDialog`.
- Hubungkan callback pembukaan file script ke `MainActivity.openFile`.

### Tahap 6: Validasi & Testing
- Jalankan kompilasi Gradle (`compile_applet`).
- Uji alur Critical User Journey (CUJ):
  1. Buka Script Manager.
  2. Buat script baru `test.sh`.
  3. Buka dan edit isinya di editor TermuC.
  4. Jalankan script dari Script Manager.
  5. Jalankan script dengan argumen.
  6. Ubah nama script (rename).
  7. Hapus script (delete).

---

## 8. Acceptance Criteria

- [ ] **Script Listing**: Script Manager dapat menampilkan daftar script dari direktori yang dipilih dengan ikon dan ekstensi yang sesuai.
- [ ] **Script CRUD**: Dapat membuat script baru, mengubah nama, dan menghapus script secara real-time.
- [ ] **Editor Integration**: Memilih script untuk diedit langsung membukanya di editor bawaan TermuC (`MainActivity.openFile` & `EditFragment`) tanpa membuat editor baru.
- [ ] **Execution Integration**: Menjalankan script menggunakan contract `Utils.run` dan Termux RunCommandService tanpa membuat execution engine terpisah.
- [ ] **Argument Support**: Mendukung input parameter/argumen opsional saat menjalankan script.
- [ ] **Error Resilience**: Menangani kondisi ketika Termux belum terpasang, permission belum diberikan, atau file hilang.
- [ ] **No Architecture Violation**: Tidak ada God Class, tidak ada modifikasi yang merusak fungsionalitas existing TermuC, dan SRP tetap terjaga.
- [ ] **Build Status**: Proyek berhasil dikompilasi tanpa error.
