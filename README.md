# MiT File Manager V2 — Tools_* (com.fv7.tools)

Ekstensi MIT App Inventor dengan 18 komponen tools: Base, Dynamic,
Layout, Audio, Video, File, Webview (+mesin AdBlock), Pdf, Downloader,
Image, Compress, Task, Style, Data, Net, List, Chart, Sheet.

## Sumber kebenaran (baca berurutan)

- `ATURAN.md` — hukum proyek (Pasal A–K): blueprint di atas kode,
  versi anotasi 1 untuk semua tool sampai push pertama, push hanya
  atas kata eksplisit pemilik, semua catatan durable di `src/`.
- `Cetak_Biru_Blockv2.md` — spesifikasi blok/event tiap tool
  (48 blok Sheet adalah section terakhir).
- `LANGKAH_V2.md` — catatan kerja berurutan per tool selesai.
- `CURRENT_TASK.json` — ledger append-only penanda kemajuan.

## Status

Implementasi 18/18 tool SELESAI (2026-12-18) dan lulus gerbang
finalisasi: audit silang nama blok/event vs blueprint bersih,
brace scan 54 file bersih, semua @DesignerComponent version = 1,
15 anotasi menggantung di Tools_Webview dihapus (lihat LANGKAH).
Sesudah finalisasi ditambah atas perintah pemilik: satu blok manual
AdBlock bertipe AddManualAdBlock (Webview 175-180; blok manual lama
95/98/99 diputus; keluarga daftar hitam URL 168-174 digabung ke
Type Host/Auto-host blok ini).
Menunggu kata "push" pemilik (Pasal I).

## Build dan push

Mapping commit + catatan build: `build-v2/README.md`.
Build memakai D8 (build.xml menggantikan dx); file bantuan:
`build-v2/r8.jar`, `build-v2/build.xml`,
`build-v2/build-aix-v2.yml`. Dependensi vendored di
`build-v2/libs/` (→ repo `tools/libs/`): zip4j, commons-compress,
xz, paho-mqtt (total ±1,65 MB — anggaran impor .aix adalah risiko
terbuka sampai impor pertama).

## Belum selesai (tercatat)

- Compile lokal belum pernah dilakukan (tidak ada JDK); compile
  pertama = CI pada push pertama.
- Uji runtime marker dispatch event (Shared.fire) menunggu
  perangkat/CI — tidak dapat dijalankan dari lingkungan ini.
- Hosting Fase B: `codec/audio-<abi>.zip`, `codec/video-<abi>.zip`,
  `codec/rar-runtime.zip` (+hash) belum ada di repo; kegagalan
  unduh saat ini jujur lewat event.
- Batas Fase C Tools_Video (resolver YouTube belum ada; header kustom
  dan fit/orientasi hanya disimpan) — lihat LANGKAH entri Tools_Video.


## Status rilis V2 (2026-12-18)

- **v42 (paket V2 ke-3)**: semua pilihan tetap menjadi helper merah `@Options` yang nempel di soket induknya di SEMUA tools (63 blok helper properti lama dicabut; token nilai sama, teks bebas tetap diterima); soket `Dim` SetSheetStyle kini desimal 0.0-1.0 (dulu DimPercent 0-100); setter properti BlockAds diganti blok ungu `SetAdBlockMode` (getter properti `BlockAds` tetap); default RegisterSheet kini gravity tengah (center), -1, -1, dim 0.9, dan soket isinya bernama `container`; versi anotasi Base/Style/Sheet/Chart/File/Webview = 2 (Audio/Video tetap 2), `GetToolsVersion` = 3. Rilis: https://github.com/VB-7/MiT-File_Manager/releases/tag/v42 — link raw `.aix` ada di paling atas body rilis (https://raw.githubusercontent.com/VB-7/MiT-File_Manager/main/dist/Fv7_tools_manager.aix).
- **v41 (paket V2 ke-2)**: Tools_Audio/Tools_Video memasang pack codec sungguhan (verifikasi SHA-1, ekstrak `.so` + `classes.dex`, muat library urut dependency, engine FFmpegKit/LibVLC reflektif); versi anotasi Audio/Video = 2, `GetToolsVersion` = 2; pack audio/video kini berisi `.so` + `classes.dex` engine. Rilis: https://github.com/VB-7/MiT-File_Manager/releases/tag/v41 — link raw `.aix` ada di paling atas body rilis (https://raw.githubusercontent.com/VB-7/MiT-File_Manager/main/dist/Fv7_tools_manager.aix).
- **v40 adalah rilis V2 pertama** (push Pasal I tuntas): 18 komponen palet, semua versi anotasi 1 (`GetToolsVersion` = 1), `.aix` 3455245 byte.
- Rilis v40: https://github.com/VB-7/MiT-File_Manager/releases/tag/v40 — link raw `.aix` ada di paling atas body rilis (https://raw.githubusercontent.com/VB-7/MiT-File_Manager/main/dist/Fv7_tools_manager.aix).
- Breaking V1->V2 tercatat di blok `GetWhatsNew`: Tools_Core menjadi Tools_Dynamic; Tools_PdfView gabung ke Tools_Pdf; Tools_AdBlock keluar palet (manual satu pintu `AddManualAdBlock` di Webview); rename blok Base.
- Termasuk perbaikan persen download selalu 0-100.
- Sisa TUNDA (ledger #212): uji impor `.aix` di MIT + uji runtime perangkat oleh pemilik (termasuk pack codec yang kini terpasang).
