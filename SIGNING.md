# Persistent APK signing

All distributed builds on this branch use one owner-controlled PKCS12 key (alias hubmobile).
The package dev.hubmobile is unchanged. Set these GitHub Actions repository secrets once:
HUB_SIGNING_KEYSTORE (base64 of the PKCS12 file) and HUB_SIGNING_PASSWORD (the store/key password).
Never commit the keystore/password or share them in chats. Keep a secure offline backup.

## Initial setup (local JDK and authenticated GitHub CLI)

Do not run key generation again if a permanent key already exists.

```sh
umask 077
keytool -genkeypair -storetype PKCS12 -keystore "$HOME/hubmobile-signing.p12" -alias hubmobile -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Hub Mobile"
base64 < "$HOME/hubmobile-signing.p12" | tr -d '\r\n' | gh secret set HUB_SIGNING_KEYSTORE --repo Lisenokf/Moondrop-hub-mobile
gh secret set HUB_SIGNING_PASSWORD --repo Lisenokf/Moondrop-hub-mobile
```

Enter the same password when the last command prompts. Use a unique strong password.
Confirm names with gh secret list --repo Lisenokf/Moondrop-hub-mobile.
Only the repository owner needs to do this. GitHub CI fails before APK publication
if either secret is missing, and checks the signed APK certificate against the supplied key.
Local development without those variables may still use ordinary debug signing; do not distribute those APKs.
Do not rotate or regenerate the key. Keep incrementing versionCode for new releases.
The first permanently signed APK cannot update an older APK signed by an unrelated temporary key.
Export/save data as appropriate before the one-time uninstall. Subsequent builds signed with
the same permanent key and compatible versionCode can be installed as updates.
