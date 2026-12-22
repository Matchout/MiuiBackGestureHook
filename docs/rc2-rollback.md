# RC2 rollback for the Android 17 island update

This branch preserves the application and native code from RC2 (`4c5ab2c9bf5cceeb1e5548a37877d9464089f3f3`). Its documentation and build configuration commits bring the Git-derived version code to 187, matching the integration of upstream `57be66c1`.

Use the signed whole APK with the guarded deployment procedure in the README. Keep the hot reload and launcher checks enabled. The native library differs from the integrated version.
