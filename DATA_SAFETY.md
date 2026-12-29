# AutoLedger Data Safety & Upgrade Contract

This document defines mandatory rules so iterative development on `AutoLedger` never wipes or corrupts existing user data on the phone.

## 1. Never Uninstall or Clear App Data During Upgrades
- Always deploy updates in place using `adb -s <device_serial> install -r -g app-debug.apk`.
- Never run `adb uninstall com.autoledger.app` or `adb shell pm clear com.autoledger.app` unless an external JSON backup has been verified first.
- Keep the same `applicationId` (`com.autoledger.app`) and the same signing keystore so Android allows seamless in-place upgrades.

## 2. Explicit Room Migrations Only
- Never call `.fallbackToDestructiveMigration()` on `AppDatabase`.
- Keep Room schema JSON snapshots under `app/schemas/` tracked in Git.
- Whenever `@Database(version = N)` is bumped, add a corresponding `MIGRATION_(N-1)_N` to `DatabaseMigrations.ALL_MIGRATIONS` and test the migration before installing on Moto X40.

## 3. Built-In Rules Must Not Overwrite User Customizations
- Editing any rule in the app marks `isBuiltIn = false`.
- `LedgerRepository.syncBuiltInRulesPreservingEnabledState()` skips any built-in seed rule whose ID has been customized by the user, and preserves the `enabled` state of untouched built-in rules.

## 4. Automatic Out-of-Sandbox Local Backups
- `LocalAutoBackupManager` writes rolling JSON snapshots to `Download/AutoLedgerBackups/` via `MediaStore.Downloads`:
  - `autoledger-latest.json` (updated on app startup when non-empty, and 3 seconds after data changes)
  - `autoledger-YYYY-MM-DD.json` (daily snapshot)
- Because `Download/AutoLedgerBackups/` lives outside the app sandbox, backups survive APK uninstallation, data clearing, or keystore changes.
- Restoring uses **「设置 -> 从 JSON 备份合并恢复」** and chooses `合并恢复` (idempotent by ID) or `覆盖恢复`.

## 5. Safe Account Lifecycle
- Deleting an account with linked transactions is blocked; deactivate it instead (`启用状态 = OFF`) so historical bills retain their original account references.
