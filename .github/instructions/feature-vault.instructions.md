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
- Video (`VaultPreviewKind.VIDEO`: `video/*` or mp4/m4v/mkv/webm/3gp/mov) plays without any
  plaintext copy: `VaultRepository.openContent` returns a `VaultSeekableContent` backed by Tink's
  seekable decrypting channel (1 MiB segments decrypted on demand), read by `VaultDataSource`
  (Media3 `BaseDataSource`) inside `VaultVideoPlayer` (ExoPlayer + `PlayerView`, secure surface).
  The player is released when the composable leaves (lock, account change, back). An already open
  content keeps the cipher it holds until closed; new opens need the vault unlocked. Media3 is
  pinned to 1.10.x: 1.11+ requires Kotlin 2.2 and the project compiles with 2.0.21. The Media3
  data source and player are not covered by unit tests; only `openContent` is.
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

## Passwords (Senhas)

- Reached from the "Senhas" card at the top of the unlocked vault list. Routes:
  `vault_password_list_screen`, `vault_password_detail_screen?entryId={entryId}` (missing id = new)
  and `vault_password_sync_screen`, all in `FeatureGate` under `vault`. Same lock rules as the rest
  of the vault (`availabilityFor`): list and sync screens leave on lock; the detail form keeps an
  unsaved draft hidden behind "Desbloquear"; an account change discards everything.
- `VaultPassword`: title and password required; username, url, notes, favorite optional.
  `normalized()`/`validationError()` are shared by save and the form. The list shows a Favoritas
  section first and then every password grouped by the first letter of the title (accent-insensitive,
  non letters under `#`) with sticky headers and a side letter rail (`toVaultSections`); search
  matches title, username or url.
- Local storage: one file `passwords.enc` per account next to `index.enc`, encrypted with the vault
  master key (associated data `vault:v1:{uid}:passwords:`), holding all records plus deletion
  tombstones (`VaultPasswordSet`, fixed binary `VaultPasswordCodec`, kept sorted by id). It is
  independent from the file/note index and blobs. A vault without the file simply has no passwords.
- `VaultPasswordGenerator` uses `SecureRandom`, guarantees one character of each chosen set and
  skips ambiguous characters. `VaultClipboard` marks copies as sensitive and clears them after 30 s
  only on a best-effort basis: Android lets an app read/clear the clipboard only while focused, so
  the clear runs at the deadline or the next time a vault screen gains focus. Do not promise more.

### Cloud backup (optional, end-to-end encrypted)

- The vault master key never leaves the device, so the backup uses a second key: a random 256-bit
  **recovery key** shown once as 11 groups of 5 Crockford Base32 characters with a 2-byte typo check
  (`VaultRecoveryKey`). It is stored on the device only inside the vault (`sync.enc`, encrypted by the
  master key, together with the last seen revision and a dirty flag) and is never sent anywhere.
- Server: a single document `users/{uid}/vault_sync/passwords` = `{schema: 1, revision, ciphertext,
  updatedAt}`. `ciphertext` is the whole `VaultPasswordSet` encrypted with the recovery key through
  the same streaming AEAD (associated data `vaultsync:v1:{uid}:passwords`). Titles, counts and
  per-item timestamps are inside the ciphertext. Only passwords sync; files and notes stay local.
- `VaultPasswordRepositoryImpl.sync`: read (server only) → decrypt → `mergeWith` (latest `updatedAt`
  wins per item, a later tombstone deletes, tombstones live 90 days, result independent of the side)
  → write local → transactional upload that requires `revision` = previous + 1, retried after a
  conflict. A wrong key or tampered document fails AEAD (`VaultWrongRecoveryKeyException`) before
  anything local changes. Changes made offline stay local and flagged pending. A backup deleted by
  another device, or recreated with another key, disables sync locally (passwords kept) instead of
  being recreated silently or failing forever. Snapshots above 900 000 bytes are refused with a
  message, never truncated.
- `sync.enc` also records id → `updatedAt` of every password at the last completed sync. A local
  password still equal to that record but missing from the backup was deleted elsewhere and is
  dropped before merging, so deletions reach a device even after the tombstone expired or another
  device's clock jumped forward. Never rely on tombstones alone.
- `save` rejects a form whose `updatedAt` differs from the stored one (a sync merged a newer version
  while the form was open); the user reopens the item instead of overwriting the other device's edit.
- The password list signals "must leave" through `VaultPasswordListUiState.isClosed`, not a one-shot
  effect: it can sit under the detail form while the vault locks and reopens. Vault routes show
  snackbars with `launch { }` so a message never delays a navigation effect, and Back goes through
  the guarded `leave()`.
- Flows: enable (generate key, user retypes the last group, first upload; refused when a backup
  already exists), connect (existing backup + key, validated by decrypting before saving), reveal key
  (re-authenticates through `VaultAuthenticator`), disable on this device, delete the cloud backup.
  The password list syncs on resume when enabled. Wiping the local vault does not delete the backup.
- Rules (`web/firestore.rules`, tests in `web/rules-tests/vaultSync.test.cjs`): owner only, only doc
  `passwords`, only those four fields, `ciphertext` bytes ≤ 950 000, revision 1 on create and +1 on
  update, `updatedAt == request.time`. Deploy rules before enabling the backup in the app.
- `FirestoreVaultSyncRemote` is bound in `:app` `DaoModule`; `VaultPasswordRepository` in
  `RepositoryModule`. Deletion runs in a transaction so it fails offline instead of being queued.

### File and note backup (on demand)

- Same backup and same recovery key as the passwords, but **nothing is automatic**: a file or note
  goes to the cloud only when the user sends it from `vault_backup_files_screen`, and stays there
  until removed. The backup screen (`vault_password_sync_screen`, title "Backup na nuvem", reached
  from the vault list and from the password list) must keep the two scopes visibly separate:
  "Senhas — todas, automaticamente" and "Arquivos e notas — somente os que você escolher".
- `VaultFileBackupRepositoryImpl`: content is decrypted from the vault and re-encrypted with the
  recovery key (associated data `vaultsync:v1:{uid}:file:{contentId}`) into a temp file in
  `cacheDir/vault_tmp/` (ciphertext only), uploaded to Storage `vault_backup/{uid}/{contentId}.bin`
  (`FirebaseVaultBackupRemote`) and then listed in the encrypted manifest
  `users/{uid}/vault_sync/files` (`VaultIndexCodec` entries, associated data
  `vaultsync:v1:{uid}:files`, same revision transaction as the passwords document).
  `VaultSyncRemote` takes the document name (`PASSWORDS` / `FILES`).
- `contentId` is the local blob id (`VaultRepository.contentIds`); notes get a new one on every
  save. States: `LOCAL_ONLY`, `BACKED_UP`, `OUTDATED` (this device changed the item after sending),
  `CLOUD_NEWER` (the manifest entry has a later `updatedAt`: another device sent a newer version, so
  the screen offers the download and `backUp` refuses to overwrite it) and `CLOUD_ONLY`. Updating
  re-uploads only when the content id changed; the old object is deleted after the manifest points
  to the new one. Removal deletes the object first, then the manifest entry, so a failure leaves a
  listed item that can be retried.
- `backUp` first runs `passwords.sync` (the account backup must exist and still open with this
  device's key before any file is sent, otherwise enabling on another device could purge it) and
  decides upload-or-skip against the same manifest revision it then writes.
- Restore downloads to a temp file, decrypts and calls `VaultRepository.restoreEntry` with the same
  entry id and content id; it refuses to overwrite content the local index already uses.
- Transfers run only while the app is open and the vault unlocked (no WorkManager): locking clears
  the temp folder and the screen cancels the job. One cloud operation at a time. Item limit 500 MB
  (Storage rule 512 MiB); the list document is refused above 900 000 bytes.
- "Apagar o backup da nuvem" deletes passwords, manifest and (best effort, reported when incomplete)
  every object under `vault_backup/{uid}`. Enabling a backup again purges leftovers first, but only
  after confirming that no passwords backup exists. Cloud-only items are lost on deletion.
- Storage rules: `vault_backup/{uid}/{file}` owner-only read/list/write/delete,
  `application/octet-stream`, ≤ 512 MiB. Firestore `vault_sync` allows docs `passwords` and `files`.
  The dev Firebase project has no Storage, so file backup only works on prd.

## Folders

- Folders are organisation only: `VaultFolder(id, name, parentId, createdAt, updatedAt)` records in
  the encrypted index and `VaultEntry.folderId` (`null` = root). Blobs stay flat in `blobs/` and
  cloud objects stay flat in `vault_backup/{uid}/`; there are no real directories anywhere, so
  folder names are never visible outside the ciphertext and moving or renaming never re-uploads.
  Passwords have no folders.
- `VaultIndex(entries, folders)` is what `VaultIndexCodec` reads and writes. Format 2 adds the
  folders; format 1 is still written while no folder exists, so a vault or backup without folders
  remains readable by older builds. A build without folder support refuses format 2 ("criado por
  uma versão mais nova"): update every device before sending the first folder to the backup.
- `VaultTree` is the only way to read the hierarchy. `normalizeVaultFolders` keeps the first folder
  of each id, sends folders with an unknown parent to the root and breaks cycles at the smallest
  id; `VaultIndex.normalized()` also sends items of unknown folders to the root. Nothing is dropped.
- Limits: name ≤ 60 chars, unique among siblings ignoring case and accents, depth ≤ 8, ≤ 1 000
  folders. User actions fail on a duplicate name; automatic moves (deleting a folder, adopting a
  cloud folder) add a " (2)" suffix instead.
- `deleteFolder(deleteItems = false)` lifts items and subfolders to the parent;
  `deleteItems = true` removes the whole subtree from this device only. Backed-up copies stay in
  the cloud and show as `CLOUD_ONLY`. Moving an item or a folder bumps its `updatedAt`.
- Every local change stamps `after(previous)` = `max(now, previous + 1)`, never plain `now()`: an
  item or folder that came from a device with a faster clock must still get a later date when it
  is changed here, otherwise the newer change would lose the last-write-wins comparison.
- Backup: the manifest carries the item's `folderId` plus the folder records that lead to some
  backed-up item (`withoutUnusedFolders`; empty folders are not backed up). An item is `BACKED_UP`
  only when content, name and folder match and no folder on its local path is newer than the
  cloud record; otherwise `OUTDATED` and "Atualizar" rewrites just the manifest. Folder records
  reconcile by id, last `updatedAt` wins, applied on send (`adoptFolders`) and on download
  (`restoreEntry` / `adoptEntry` recreate the path with the same ids). `restore` of an item whose
  content is already here only applies name and folder. Folders are never deleted by a sync.
  After a send, the item's cloud path is created locally when missing, so a folder moved on
  another device into a folder this device lacks converges instead of staying `OUTDATED`. A cloud
  folder whose parent is unknown here is otherwise left untouched (`adoptVaultFolders`).
- Whole-folder actions (`TransferVaultFolderUseCase`, confirmed in a dialog): send = `LOCAL_ONLY`
  and `OUTDATED` items of the subtree; download = `CLOUD_ONLY` items only (`CLOUD_NEWER` stays a
  per-item action because it overwrites the local version). Sequential, a failure does not stop
  the rest, cancellable, one-shot (items added later are not sent automatically).
- UI: `vault_list` and `vault_backup_files` browse folders in place (`folderId` in the UI state,
  `VaultBreadcrumb`, Back and the toolbar arrow go up one level); search covers the whole vault and
  shows each result's path; new files and notes land in the open folder
  (`vault_note_detail_screen?folderId=`). "Mover para…" (`VaultFolderPickerDialog`) is available
  in the list, the file viewer and the note editor. Locking returns the list to the root.

## Tests and validation

- `.\gradlew.bat -p android :feature-vault:testDebugUnitTest` and `:feature-vault:lintDebug`.
  `VaultRepositoryTest` runs the real cipher and file store in a temp directory with a fake key
  wrapper/account; `VaultViewModelsTest` drives the three ViewModels over the same fixture.
  `VaultPasswordTest` covers grouping, generator, recovery key, merge, the encrypted store and sync
  between two fixtures sharing a `FakeVaultSyncRemote`; `VaultPasswordViewModelsTest` the three
  password ViewModels. `VaultFileBackupTest` covers selected-only upload, outdated items, removal,
  tampering, deletion and the files ViewModel with a `FakeVaultBackupRemote`. `VaultFolderTest`
  covers tree repair, codec formats, folder operations, folders across two devices and the
  whole-folder transfer. Firestore and Storage
  themselves are only exercised through the rules emulator tests.
- The Keystore key and BiometricPrompt are **not** covered by unit tests. After touching
  `KeystoreVaultKeyWrapper` or `BiometricVaultAuthenticator`, check on a device: create, unlock with
  biometrics and with PIN, auto-lock on background, import/export through the pickers, and a device
  on API 28–29 if available.
- Rollout: deploy Firestore rules before Hosting (`firebase deploy --only firestore:rules`, then
  `--only hosting`, from `web\`), otherwise the portal cannot save the `vault` key. Older app builds
  ignore the flag. Do not deploy automatically.
