# Glass AI Next v0.8.1
The full Glass AI app is installed separately as kr.glassai.next (label Glass AI Next), versionCode 11. The old kr.glassai.app installation, data, signature and update feed remain unchanged. 
- Official XR camera integration on Android 16/API36 or later with separate glasses permission, explicit capture and preview review.
- Existing AI app handoff, voice, history, settings, quick tile and optional automation retained. Use only one accessibility automation service: turn off the old Glass AI service before enabling Glass AI Next. In Next, simultaneous legacy service use is blocked.
- Private app cache for direct captures, isolated share provider and app preferences. Old app data is not imported or automatically copied. Manual selection or vendor-glasses newly imported pictures remain available.
- Next's updater has no active feed; it never checks the old main/release endpoint, and update/install permissions and receivers are absent. Future Next updates must retain kr.glassai.next, increment versionCode and use the same Next signing certificate. A separate signed Next feed can be enabled later after explicit approval.
- Actual XR hardware, coexistence installation, and real external AI operation still require acceptance checks; do not uninstall the old app.

## Local signing
Use scripts/sign-next-local.ps1 with the unsigned release from the verified build, a new local output path, and -InitializeKey only once. A dedicated protected Next signing directory is created in the Windows user's LocalAppData, with a PKCS12 key and user-bound DPAPI encrypted password. It is never stored in Git or CI. Future builds reuse the same key without -InitializeKey. DPAPI is tied to the current Windows user/profile; a backup of the keystore alone is insufficient. Arrange an authorized encrypted backup/recovery method before losing or replacing the PC/profile. Never send the key or password via chat or public GitHub.

