# Matrix SDK patch for Android

`app/libs/matrix-sdk-android-tls-init.aar` is a custom ARM64 build of the Matrix Rust SDK. It contains
`android-tokio-reactor.patch`, which starts the Tokio runtime before the Android certificate verifier.
Without it the app fails with "there is no reactor running".

## Rebuild the library

| Source | Commit |
| --- | --- |
| https://github.com/matrix-org/matrix-rust-sdk | `955837c4677cd7e92e79447169b69666c0debae6` |
| https://github.com/matrix-org/matrix-rust-components-kotlin | `68e07d1dd116de3afc6f765921e5d625d21ad376` |

1. Clone both repositories and check out the commits above.
2. In `matrix-rust-sdk`, run `git apply <this folder>/android-tokio-reactor.patch`.
3. Install an Android NDK and set `ANDROID_NDK` and `ANDROID_NDK_HOME` to its folder. The last build script used r27c;
   r27d was installed as well.
4. In `matrix-rust-components-kotlin`, run this in Git Bash:

   ```bash
   scripts/build.sh -r -p <matrix-rust-sdk> -m sdk -t aarch64-linux-android -o <output>.aar
   ```

5. Replace `app/libs/matrix-sdk-android-tls-init.aar` with the result.

The build also regenerates the Kotlin bindings, so changed `.kt` files in the second repository are expected.
