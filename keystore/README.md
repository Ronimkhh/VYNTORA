# Stable update signing key

`ai-motion-debug.p12` is the shared, non-secret signing identity used for the rolling
`debug-latest` APK. Keeping one key for every CI run means a newly downloaded
`app-debug.apk` installs over the previous build as an update instead of failing with a
package/signature conflict.

- Store type: PKCS#12
- Key alias: `upload`
- Store/key password: `ai-motion-debug-2026`
- Application ID (unchanged): `com.aistudio.aimotion.kxmpzq`

CI can override this identity by providing `KEYSTORE_PATH`, `STORE_PASSWORD`,
`KEY_PASSWORD` and optionally `KEY_ALIAS` / `KEYSTORE_TYPE` from repository secrets. The
actions workflow restores those from `AI_MOTION_KEYSTORE_BASE64`,
`AI_MOTION_STORE_PASSWORD`, `AI_MOTION_KEY_PASSWORD` and `AI_MOTION_KEY_ALIAS` when the
base64 and both passwords are present; otherwise it falls back to this bundled update key.
Debug and release builds both use the same resolved signing identity. If the optional
secret override is later removed, builds switch back to this bundled key and may require
one reinstall to change signature again.

Installations created before this key existed were signed by an ephemeral runner debug
key and may require one uninstall. Every build produced after this change shares the same
signature and updates cleanly. `versionCode` is supplied by CI (`100000 + run_number`) so
Android always accepts the newer APK as an update.
