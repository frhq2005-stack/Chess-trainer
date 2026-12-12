# Stockfish

The engine binary is bundled at:

    app/src/main/jniLibs/arm64-v8a/libstockfish.so

- Version: Stockfish 19 (`sf_19`)
- Release: https://github.com/official-stockfish/Stockfish/releases/tag/sf_19
- Asset: `stockfish-android-arm64-universal.tar.gz` (official Android arm64 build)
- Inside the archive: `stockfish/stockfish-android-arm64-universal`
- Type: static ELF 64-bit AArch64 executable
- License: GPLv3. Source code is available at the release link above.

It is packaged with `android:extractNativeLibs="true"` and
`packaging { jniLibs { useLegacyPackaging = true } }`, so Android extracts it
into `nativeLibraryDir`, where `Engine.kt` executes it over UCI.
