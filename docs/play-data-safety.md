# Play Console: Data safety mapping

Check the release configuration and provider retention terms before submitting the form.

## Data sent on request

Dictionary lookups send the requested word. Sharing text into Rewordly opens an editable form.
AI tutoring sends target words, level, UI language and up to 12 conversation turns to the
configured provider when requested. Review the user-generated content category for those requests.
Pronunciation opens the system speech recognizer, which may process audio online. The app receives
text alternatives and does not record or store microphone audio.

- `Web browsing` / `App interactions` — **No**: no analytics, no trackers, no advertising SDKs
  (verified: zero such dependencies in `gradle/libs.versions.toml`).
- `User identifiers` — **No**: requests carry no account or device identifier.

## Third parties

No data is shared for advertising or analytics. See the service list in `privacy-policy.md`.

**Android Auto Backup.** Enabled by default (`allowBackup=true`, `fullBackupOnly=true`,
`data_extraction_rules.xml`). It copies the Room database, DataStore and app files into the *user's own*
Google Drive account; Rewordly never receives those copies and cannot read them. This is a Google
device service. Users can opt
out in Settings → Data → Cloud backup (`RewordlyBackupAgent` skips `onFullBackup()` when off).

## Security practices

- **Data encrypted in transit**: Yes — all endpoints are HTTPS (`FreeApisModule.kt`,
  `AiProvider.kt`, `NetworkModule.kt`).
- **Data deletion request**: users delete everything by uninstalling or via in-app data cleanup;
  a URL for the policy: host `docs/privacy-policy.md` (e.g. GitHub Pages).

## Optional form entries triggered only by user action

If you tick that the app collects "Other user-generated content", explain: a generation prompt
(word lists) is sent to the AI provider the user personally configured with their own key
(`AiProviderClient`, only when `AiSettings.isReady`). Key storage is Android Keystore-encrypted
(`KeystoreSecretCipher`).
