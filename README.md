# TradeBot Rust Android (`tradebot-android-rs`)

Wrapper Android standalone untuk menjalankan engine Rust [`adipatria1/vstep-rs`](https://github.com/adipatria1/vstep-rs) langsung di HP (tanpa Chaquopy / Python).

## Cara Pakai & Build APK Otomatis (CI/CD)

1. Pastikan repo engine `adipatria1/vstep-rs` sudah di-push commit terbarunya ke `main`.
2. Buat repo GitHub baru bernama **`tradebot-android-rs`** di akun `adipatria1`.
   - Jika repo `adipatria1/vstep-rs` bersifat **Private**, tambahkan secret **`VSTEP_RS_TOKEN`** (PAT dengan izin `repo`) pada *Settings -> Secrets and variables -> Actions* di repo `tradebot-android-rs`. Jika **Public**, tidak perlu secret tambahan.
3. Push folder ini ke GitHub:
   ```bash
   git push -u origin main
   ```
4. Buka tab **Actions** / **Releases** di GitHub repo `tradebot-android-rs` dan unduh **`TradeBot-Rust.apk`** setelah job `build-apk` selesai.
