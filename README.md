# Nimbus

Mod awan untuk Minecraft 26.2 dan 26.1.2 (NeoForge dan Fabric), hanya di sisi client. Awan vanila diganti awan buatan Nimbus, dan hampir semuanya bisa diatur dari menu.

## Isi

- Sampai 4 lapis awan. Tiap lapis punya ketinggian, ketebalan, cakupan, ukuran gumpalan, dan seed sendiri.
- Warna awan, gradasi dari dasar ke puncak, terang per sisi, warna fajar/senja, dan Sun Glow (awan di depan matahari atau bulan jadi bercahaya).
- Outline di tepi awan, biasa atau bercahaya.
- Kecepatan dan arah angin per lapis. Cloud Change membuat bentuk awan berganti pelan-pelan dengan sendirinya.
- Kabut saat terbang masuk ke dalam awan.
- Tiga preset, menu terang/gelap, dan Preview untuk mencoba waktu, hujan, dan kecepatan awan tanpa mengubah dunia.
- Jalan bersama shaderpack Iris dan Distant Horizons.

Tekan **N** untuk membuka menu. Tombolnya bisa diganti di Controls.

## Build

Butuh Java 25. Branch `main` untuk 26.2, branch `mc-26.1.2` untuk 26.1.2. Taruh jar Iris, Distant Horizons dan Mod Menu untuk versi itu di folder `libs/` (hanya dipakai saat compile), lalu:

```
./gradlew build
```

Jar-nya ada di `build/libs/`.

## Lisensi

All Rights Reserved, lihat [LICENSE](LICENSE). Boleh dipakai di modpack dan video. Kode tidak boleh diambil untuk mod lain, dan jar tidak boleh diunggah ulang.
