---
applyTo: "android/feature-vault/**"
---

# Vault feature (Cofre)

- `:feature-vault` is a flavorless Android library used only by `:app`: files of any type and text
  notes stored **encrypted on the device only**. No content, file name or metadata ever goes to
  Firestore/Storage; the only backend touch is the boolean flag `vault`. Keep the shared Kotlin root
  `com.vfdeginformatica.mysuperapp` and vault-specific class names.
- Follow data/domain/presentation layering and Route/Screen/ViewModel/contract packages. Reuse
  `Resource` and `AppScaffold` from `:feature-qrcode`. App-local DI: `android/app/.../di/DaoModule.kt`
  (`VaultFileStore`, `VaultKeyWrapper`, `VaultSession`, `VaultAccount`) and `RepositoryModule.kt`
  (`VaultRepository`, `VaultAutoLocker`, `VaultAuthenticator`, `VaultDocuments`).
  `MySuperApplication.onCreate` calls `VaultAutoLocker.start()`.
- Routes in shared `Screen`: `vault_list_screen` (setup / unlock / list),
  `vault_file_view_screen/{entryId}`, `vault_note_detail_screen?entryId={entryId}` (missing id = new
  note). Home card and drawer item open the list **without** `ResolveProtectedNavigationUseCase`:
  the vault runs its own prompt because authentication must release the key, not just the route.

## Encryption

- Envelope scheme. Per-account KEK in the Android Keystore (`vault_kek_{uid}`, AES-256-GCM,
  `KeystoreVaultKeyWrapper`): user authentication required, usable for 15 s after strong biometrics
  or the device credential, not invalidated by biometric enrollment. It wraps a random 256-bit
  master key (`key.bin`). Removing the device lock screen invalidates the KEK permanently.
- Content uses Tink streaming AEAD (`AesGcmHkdfStreaming`, AES-256-GCM-HKDF, 1 MiB segments,
  `TinkVaultCipherFactory`) keyed by the master key. Associated data `vault:v1:{uid}:{kind}:{id}`
  binds every blob/index to its account and item, so swapped or copied blobs fail to decrypt.
- Do not use `androidx.security:security-crypto` (deprecated), do not hand-roll stream encryption
  and do not encrypt content directly with the Keystore key.
- The master key lives only in `VaultSession` (memory). `lock()` zeroes that copy; operations in
  flight finish with the cipher they already hold. Zeroing is best effort on the JVM.
- `BiometricVaultAuthenticator`: `BIOMETRIC_STRONG | DEVICE_CREDENTIAL` on API 30+,
  `BIOMETRIC_WEAK | DEVICE_CREDENTIAL` below (the only combination BiometricPrompt accepts there).
  On API 28–29 a weak biometric does not release the key; `unlock` then fails with
  `VaultAuthRequiredException` and the user must use the device credential.
- Always authenticate first (`OpenVaultUseCase`) and call `repository.create/unlock` immediately.

## Storage

- `context.noBackupFilesDir/vault/{uid}/` — outside Auto Backup and device transfer on purpose
  (backed-up data would be unreadable without the Keystore key). Never move it to `filesDir`.
  - `key.bin`: wrapped master key, written **last** during creation (the vault exists only when complete).
  - `index.enc`: encrypted index (`VaultIndexCodec`, fixed binary format, no reflection) with id,
    blob id, type FILE/NOTE, name, MIME, size, timestamps. File names never sit in plaintext.
    Written atomically (`VaultFileStore.writeAtomic`: temp file + fsync + rename).
  - `blobs/{blobId}.bin`: encrypted content. Notes get a new blob on every save.
- Write order: blob (fsynced) → index (failed index write deletes the blob). Delete order: index →
  blob. Orphan blobs are removed on unlock, but only when the index was read successfully and never
  while they are still being written (`pendingBlobs`): an import can outlive a lock/unlock cycle.
  A missing `index.enc` on an existing vault is an error, never an empty vault.
- One vault per account. Every repository call checks the signed-in uid; `VaultAutoLocker` locks on
  account change and when the app goes to background, except for up to 2 minutes while a system
  picker opened by the vault is active (`setExternalFlowActive`).
- PDF preview needs a real file: `decryptToTemp` writes a plaintext copy to `cacheDir/vault_tmp/`,
  cleared on lock, when the viewer closes and at app start. Images and text stay in memory only.
- Export streams the decrypted content straight into the SAF destination (`CreateDocument`); there is
  no `FileProvider` and no "open with another app". Importing never deletes the original.

## Behaviour

- `VaultStatus`: `NoAccount`, `DeviceNotSecure` (no lock screen), `NotCreated`, `Locked`, `Unlocked`,
  `Invalidated` (KEK gone → only "Apagar e criar novo"). `unlock` deletes the KEK alias when the
  Keystore reports permanent invalidation; other key errors are treated as transient, so "Apagar
  cofre" is also offered on the locked screen for a vault that can no longer be opened.
- Creation requires acknowledging the data-loss warnings (uninstall, clear data, new device, removing
  the lock screen). There is no recovery and none must be promised.
- All vault screens call `VaultSecureWindow()` (`FLAG_SECURE`, reference counted across transitions).
- When the vault locks, the file viewer leaves; the note editor leaves unless it has unsaved changes,
  in which case the draft stays in memory behind a locked placeholder with "Desbloquear". An account
  change always discards the draft.
- Notes: title required, explicit Save, discard confirmation. Preview limits live in
  `LoadVaultPreviewUseCase` (image 32 MB, text 1 MB, PDF 200 MB); larger items are export-only.
- Independent flag `vault` (missing = true): `FeatureFlags`, mapper, per-uid DataStore,
  `hasAnyEnabled`, Home/drawer visibility and `FeatureGate` for all three routes. Portal switch is in
  `web/public/my-super-app/index.html`; permitted flag keys are in Firestore rules. `:app-qrcode`
  has no vault.

## Tests and validation

- `.\gradlew.bat -p android :feature-vault:testDebugUnitTest` and `:feature-vault:lintDebug`.
  `VaultRepositoryTest` runs the real cipher and file store in a temp directory with a fake key
  wrapper/account; `VaultViewModelsTest` drives the three ViewModels over the same fixture.
- The Keystore key and BiometricPrompt are **not** covered by unit tests. After touching
  `KeystoreVaultKeyWrapper` or `BiometricVaultAuthenticator`, check on a device: create, unlock with
  biometrics and with PIN, auto-lock on background, import/export through the pickers, and a device
  on API 28–29 if available.
- Rollout: deploy Firestore rules before Hosting (`firebase deploy --only firestore:rules`, then
  `--only hosting`, from `web\`), otherwise the portal cannot save the `vault` key. Older app builds
  ignore the flag. Do not deploy automatically.
