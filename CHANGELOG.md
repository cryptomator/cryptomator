# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

The changelog starts with version 1.19.0.
Changes to prior versions can be found on the [Github release page](https://github.com/cryptomator/cryptomator/releases).


## [Unreleased](https://github.com/cryptomator/cryptomator/compare/1.20.0...HEAD)

### Changed
* Updated dependencies:
  - `org.cryptomator:fskit-nio-adapter` from 0.6.0 to 0.7.1

### Fixed
* macOS: Fixed files in iCloud Drive failing to open or save with "Stale NFS file handle" on FSKit volumes after iCloud had removed the local copy and downloaded it again ([#4455](https://github.com/cryptomator/cryptomator/issues/4455), [cryptomator/fskit-nio-adapter#2](https://github.com/cryptomator/fskit-nio-adapter/pull/2))
* macOS: Fixed a file on an FSKit volume staying unopenable until the vault was locked when it was opened right after a sync client had replaced it
* macOS: Fixed changes made by sync clients directly in the vault's root staying hidden on FSKit volumes. Requires macOS 27.3 or later ([cryptomator/fskit-nio-adapter#3](https://github.com/cryptomator/fskit-nio-adapter/pull/3))


## [1.20.0](https://github.com/cryptomator/cryptomator/releases/1.20.0) - 2026-12-17
### Security
* Fixed words of an entered recovery key being written to the log file and shown in the details of the error window when the recovery key was malformed ([#4373](https://github.com/cryptomator/cryptomator/pull/4373))
* Fixed potential write of hub keys to the log file when Cryptomator Hub returned a key in an unexpected format ([#4373](https://github.com/cryptomator/cryptomator/pull/4373))
* Fixed unlock accepted Hub vault config with other URL schemes than http(s) ([#4434](https://github.com/cryptomator/cryptomator/pull/4434))
* Windows: Fixed system tools being started without an absolute path, so a planted executable in the working directory could run instead: `reg` for the OneDrive location presets, `explorer.exe` when revealing a drive or file, `net` and `reg` for WebDAV mounts ([0157cd7](https://github.com/cryptomator/cryptomator/commit/0157cd79146fe67796fa1c1bb9d896f5c44b941c), [cryptomator/integrations-win#183](https://github.com/cryptomator/integrations-win/pull/183), [cryptomator/webdav-nio-adapter#166](https://github.com/cryptomator/webdav-nio-adapter/pull/166), [GHSA-92ph-73xf-c2w2](https://github.com/cryptomator/cryptomator/security/advisories/GHSA-92ph-73xf-c2w2))

### Added
* Added FSKit as a volume type on Apple silicon Macs running macOS 27 or later ([#4339](https://github.com/cryptomator/cryptomator/pull/4339))
* Built-in updater on Windows. Installations managed by package managers can opt out by passing the installer property `INSTALLTYPE` (e.g. `INSTALLTYPE=winget`)
* macOS: The built-in updater now updates installations made with Homebrew through Homebrew ([#4436](https://github.com/cryptomator/cryptomator/pull/4436))
* Warning when changes to an open file could not be saved because the file was changed elsewhere, for example through sync or on another device. It appears as a notification and in the event view ([cryptomator/cryptofs#385](https://github.com/cryptomator/cryptofs/pull/385), [#4404](https://github.com/cryptomator/cryptomator/pull/4404))
* Post-quantum hybrid key exchange for TLS 1.3: connections to servers like Cryptomator Hub are protected against "harvest now, decrypt later" attacks by future quantum computers, if the server supports it ([JEP 527](https://openjdk.org/jeps/527))
* Software bill of materials (SBOM) in CycloneDX format for every release artifact (MSI, EXE, DMG and AppImage), published with a GPG signature next to the artifact ([#4415](https://github.com/cryptomator/cryptomator/pull/4415))

### Changed
* macOS: The tray menu is now a native menu bar item instead of being rendered via AWT ([#4393](https://github.com/cryptomator/cryptomator/pull/4393))
* Touch ID: Fall back to the device password when biometrics are unavailable
* Improved write performance ([cryptomator/cryptofs#370](https://github.com/cryptomator/cryptofs/pull/370))
* Updated to JDK 27 ([#4379](https://github.com/cryptomator/cryptomator/pull/4379), [#4414](https://github.com/cryptomator/cryptomator/pull/4414))
* Windows: Updated bundled WinFsp to version 2.2
* Updated dependencies:
  - `org.cryptomator:cryptofs` from 2.11.1 to 2.13.0
  - `org.cryptomator:fuse-nio-adapter` from 7.0.0 to 7.1.0
  - `org.cryptomator:fskit-nio-adapter` 0.6.0 (new)
  - `org.cryptomator:integrations-api` from 1.10.0 to 1.11.0
  - `org.cryptomator:integrations-mac` from 1.5.1 to 1.8.0
  - `org.cryptomator:integrations-win` from 1.6.2 to 1.9.0
  - `org.cryptomator:webdav-nio-adapter` from 3.0.3 to 4.0.0
  - `ch.qos.logback:logback-core` from 1.6.5 to 1.6.8
  - `ch.qos.logback:logback-classic` from 1.6.5 to 1.6.8
  - `com.nimbusds:nimbus-jose-jwt` from 10.5 to 10.11
  - `org.apache.commons:commons-lang3` from 3.21.0 to 3.22.0
  - `com.fasterxml.jackson.core:jackson-databind` from 2.21.8 to 2.21.9
  - `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` from 2.21.8 to 2.21.9
  - `com.google.dagger:dagger` from 2.60.1 to 2.61

### Fixed
* Fixed files with long names becoming undecryptable when moved while open, or when replacing an open file ([cryptomator/cryptofs#374](https://github.com/cryptomator/cryptofs/pull/374))
* Fixed an open file still showing its old content after it was overwritten by a copy ([cryptomator/cryptofs#374](https://github.com/cryptomator/cryptofs/pull/374))
* Fixed an incomplete write to disk going unnoticed and leaving a corrupted file chunk behind ([cryptomator/cryptofs#370](https://github.com/cryptomator/cryptofs/pull/370))
* Fixed background threads piling up with every unlock and lock of a vault ([#4339](https://github.com/cryptomator/cryptomator/pull/4339))
* Fixed vaults showing as unlocked while still locking when locking several vaults at once and one of them failed to lock ([#4339](https://github.com/cryptomator/cryptomator/pull/4339))
* Fixed a vault showing as locked while unlocked when the tray menu was opened during its unlock ([#4339](https://github.com/cryptomator/cryptomator/pull/4339))
* Fixed an error window ("Vault not locked." or "Vault not unlocked.") appearing when a vault was unlocked or locked twice in quick succession, for example from a stale tray menu ([#4339](https://github.com/cryptomator/cryptomator/pull/4339))
* Fixed a custom mount point not being restored when closing the vault's volume failed during lock ([#4339](https://github.com/cryptomator/cryptomator/pull/4339))
* Fixed a notification showing the text and button of an earlier, already dismissed notification ([#4404](https://github.com/cryptomator/cryptomator/pull/4404))
* Fixed the "file in use" notification still showing the file name and the other user after the vault was locked ([#4404](https://github.com/cryptomator/cryptomator/pull/4404))
* Fixed the event view naming files with long names or symbolic links "contents.c9r" or "symlink.c9r" when they failed to decrypt ([#4404](https://github.com/cryptomator/cryptomator/pull/4404))
* Fixed the "Visit Download Page" button in the update preferences doing nothing while a vault was unlocked ([#4400](https://github.com/cryptomator/cryptomator/issues/4400))
* Fixed restoring the vault config or masterkey from a backup following a symbolic link ([#4411](https://github.com/cryptomator/cryptomator/pull/4411))
* Fixed a second app instance starting in rare cases although Cryptomator was already running ([#3680](https://github.com/cryptomator/cryptomator/issues/3680), [#4432](https://github.com/cryptomator/cryptomator/pull/4432))
* Fixed a vault locking right away when the auto-lock time was cleared or set to 0 in the vault options ([#4432](https://github.com/cryptomator/cryptomator/pull/4432))
* Fixed settings possibly getting corrupted by a system crash or power loss shortly after they were saved ([#4432](https://github.com/cryptomator/cryptomator/pull/4432))
* Fixed the password reveal toggle having no accessible name for screen readers ([#4432](https://github.com/cryptomator/cryptomator/pull/4432))
* Fixed button labels being cut off in dialogs such as "Remove Vault" with longer translations ([#3338](https://github.com/cryptomator/cryptomator/issues/3338), [#4387](https://github.com/cryptomator/cryptomator/pull/4387))
* macOS: Fixed clicking a vault entry in the tray menu closing the menu instead of opening its submenu ([#1977](https://github.com/cryptomator/cryptomator/issues/1977))
* macOS: Keep creation date when copying files into vaults using Fuse-T ([#2700](https://github.com/cryptomator/cryptomator/issues/2700))
* Windows: Fixed possible app crash when locking a vault mounted with WinFsp ([cryptomator/jfuse#176](https://github.com/cryptomator/jfuse/issues/176))
* Windows: Fixed Chinese text in the tray menu being shown as squares ([#4384](https://github.com/cryptomator/cryptomator/pull/4384))
* Windows: Fixed the vault wizard accepting reserved device names such as `CON` or `NUL` as vault name ([#4432](https://github.com/cryptomator/cryptomator/pull/4432))
* Windows: Fixed the installer silently skipping its configuration steps (WebDAV loopback alias, disabling the update check) when installing to a drive other than the system drive ([#4432](https://github.com/cryptomator/cryptomator/pull/4432))


## [1.19.7](https://github.com/cryptomator/cryptomator/releases/1.19.7) - 2026-11-18
### Security
* Disabled the JVM's Base64 intrinsics (`-XX:-UseBASE64Intrinsics`), removing the attack surface for CVE-2026-114938 (Java4Shell)


## [1.19.6](https://github.com/cryptomator/cryptomator/releases/1.19.6) - 2026-10-31
### Fixed
* Fixed supporter certificates being rejected once the certificate that signed them was rotated out: the certificate chain is now required to be valid at the certificate's issue date instead of at verification time


## [1.19.5](https://github.com/cryptomator/cryptomator/releases/1.19.5) - 2026-10-28
### Security
* Windows: Fixed a standard user being able to plant the admin config `C:\ProgramData\Cryptomator\config.properties` before installation and thereby make other users load arbitrary plugins. The installer now secures the directory before writing into it and Cryptomator ignores the admin config unless it, its directory and all ancestors are owned by SYSTEM, Administrators or TrustedInstaller and cannot be modified by other principals ([#4362](https://github.com/cryptomator/cryptomator/pull/4362))

### Added
* Supporter certificates signed via a certificate chain (`x5c` header) are now accepted ([#4171](https://github.com/cryptomator/cryptomator/pull/4171))

### Fixed
* Fixed "Locate encrypted file" opening the file instead of revealing it in the file manager on Linux ([#4272](https://github.com/cryptomator/cryptomator/issues/4272))
* Fixed password retrieval from keychain not working while the system keychain is locked on Linux ([#4294](https://github.com/cryptomator/cryptomator/pull/4294), [#4301](https://github.com/cryptomator/cryptomator/pull/4301), [#4302](https://github.com/cryptomator/cryptomator/pull/4302))
* Fixed keychain backend and quick access settings being reset when the selected service was unavailable at startup ([#4346](https://github.com/cryptomator/cryptomator/pull/4346))
* Fixed changing the keychain backend leaving the Hub device key behind; the previous backend is now kept if moving the saved passwords fails ([#4346](https://github.com/cryptomator/cryptomator/pull/4346))
* Fixed Hub unlock failing until manual cleanup when the device key file and its stored passphrase did not match ([#4346](https://github.com/cryptomator/cryptomator/pull/4346))
* Fixed stucked/hanging vault (no directory listing or vault lock possible) by single broken directory link file (e.g. an empty `dir.c9r`) ([cryptomator/cryptofs#365](https://github.com/cryptomator/cryptofs/issues/365))

### Changed
* Improved usability of the trust on first use dialog ([#4295](https://github.com/cryptomator/cryptomator/pull/4295))
* Added Maven profile to run the app from the command line ([#4317](https://github.com/cryptomator/cryptomator/pull/4317))
* Masterkey files whose scrypt parameters require more than 64 MiB of memory are now rejected before key derivation, with a dedicated error dialog on unlock and password change ([#4355](https://github.com/cryptomator/cryptomator/pull/4355))
* Updated to JavaFX 25.0.5 including several (security) fixes (see [release notes](https://gluonhq.com/products/javafx/openjfx-25-release-notes/#release-notes-for-javafx-2505)) ([#4356](https://github.com/cryptomator/cryptomator/pull/4356))
* Updated Flatpak runtime to Freedesktop 26.08 ([#4352](https://github.com/cryptomator/cryptomator/pull/4352))
* Updated translations ([#4261](https://github.com/cryptomator/cryptomator/pull/4261))
* Updated dependencies:
  - `org.cryptomator:cryptofs` from 2.10.0 to 2.11.1
  - `org.cryptomator:cryptolib` from 2.2.2 to 2.4.0
  - `org.cryptomator:fuse-nio-adapter` from 6.0.1 to 7.0.0 ([#4353](https://github.com/cryptomator/cryptomator/pull/4353))
  - `org.cryptomator:integrations-api` from 1.9.0 to 1.10.0
  - `org.cryptomator:integrations-linux` from 1.7.0 to 1.8.0
  - `org.cryptomator:integrations-mac` from 1.5.0 to 1.5.1
  - `org.cryptomator:integrations-win` from 1.6.1 to 1.6.2
  - `org.cryptomator:webdav-nio-adapter` from 3.0.2 to 3.0.3
  - `org.cryptomator:webdav-nio-adapter-servlet` from 1.2.12 to 1.2.15
  - `ch.qos.logback:logback-core` from 1.5.35 to 1.6.5
  - `ch.qos.logback:logback-classic` from 1.5.35 to 1.6.5
  - `com.auth0:java-jwt` from 4.5.2 to 4.6.2
  - `com.fasterxml.jackson.core:jackson-databind` from 2.21.4 to 2.21.8
  - `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` from 2.21.4 to 2.21.8
  - `com.github.ben-manes.caffeine:caffeine` from 3.2.4 to 3.3.1
  - `com.google.dagger:dagger` from 2.59.2 to 2.60.1
  - `org.apache.commons:commons-lang3` from 3.20.0 to 3.21.0
  - `org.slf4j:slf4j-api` from 2.0.18 to 2.0.20


## [1.19.4](https://github.com/cryptomator/cryptomator/releases/1.19.4) - 2026-10-21
### Security
* Removed compromised eMudhra certs from app internal CA store ([62a0f41](https://github.com/cryptomator/cryptomator/commit/62a0f41523d5e1818d76ef3e9b6f4560053f2445))


## [1.19.3](https://github.com/cryptomator/cryptomator/releases/1.19.3) - 2026-06-29
### Added
* New error dialog if importing a vault fails ([#4243](https://github.com/cryptomator/cryptomator/pull/4243))

### Fixed
* Fixed Cryptomator file extensions were not registered on Windows ([#4219](https://github.com/cryptomator/cryptomator/issues/4219))
* Fixed warning was displayed when accessing update tab in settings even though an update check did not ran ([#4194](https://github.com/cryptomator/cryptomator/pull/4194))
* Fixed the same vault could be added several times to the vault list ([#4243](https://github.com/cryptomator/cryptomator/pull/4243))
* Fixed several Decrypt Name dialogs could be opened on the same vault ([#4164](https://github.com/cryptomator/cryptomator/pull/4164))
* Fixed not all mount options in vault specific settings could be displayed ([#4227](https://github.com/cryptomator/cryptomator/pull/4227))
* Fixed localhost alias on Windows was not removed on uninstall ([#3993](https://github.com/cryptomator/cryptomator/issues/3993))

### Changed
* Refactored release pipeline to allow immutable releases ([#4205](https://github.com/cryptomator/cryptomator/pull/4205))
* Updated to JDK 26.0.1 ([#4244](https://github.com/cryptomator/cryptomator/pull/4244))
* Updated to JavaFX 25.0.3 ([#4255](https://github.com/cryptomator/cryptomator/pull/4255))
* Drop signing with Actalis issued certificate ([#4169](https://github.com/cryptomator/cryptomator/pull/4169), [#4262](https://github.com/cryptomator/cryptomator/pull/4262))
* Fix dagger binding graph issues ([#4147](https://github.com/cryptomator/cryptomator/pull/4147))
* Added flatpak build to CI ([#4199](https://github.com/cryptomator/cryptomator/pull/4199))
* Added monthly distribution builds to CI ([#4187](https://github.com/cryptomator/cryptomator/pull/4187))
* Replaced Guava cache with Caffeine
* Updated translations ([#4223](https://github.com/cryptomator/cryptomator/pull/4223))
* Updated dependencies:
  - `org.cryptomator:webdav-nio-adapter` from 3.0.1 to 3.0.2
  - `org.cryptomator:integrations-api` from 1.8.0 to 1.9.0
  - `org.slf4j:slf4j-api` from 2.0.17 to 2.0.18
  - `ch.qos.logback:logback-core` from 1.5.32 to 1.5.35
  - `ch.qos.logback:logback-classic` from 1.5.32 to 1.5.35
  - `com.auth0:java-jwt` from 4.5.1 4.5.2
  - `com.fasterxml.jackson.core:jackson-databind` from 2.21.1 to 2.21.4
  - `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` from 2.21.1 to 2.21.4
  - `com.github.ben-manes.caffeine:caffeine` from 3.2.3 to 3.2.4


## [1.19.2](https://github.com/cryptomator/cryptomator/releases/1.19.2) - 2026-03-20

### Security
* Cryptomamtor Hub Vaults: Additional patch for (#4179, [GHSA-34rf-rwr3-7g43](https://github.com/cryptomator/cryptomator/security/advisories/GHSA-34rf-rwr3-7g43))


## [1.19.1](https://github.com/cryptomator/cryptomator/releases/1.19.1) - 2026-03-12

### Security
* Cryptomamtor Hub Vaults: Fixed possible man-in-the-middle attack with tampered vault config (#4179, [GHSA-34rf-rwr3-7g43](https://github.com/cryptomator/cryptomator/security/advisories/GHSA-34rf-rwr3-7g43))
* Disallow unencrypted http connections to hub by default ([CVE-2026-32309](https://github.com/cryptomator/cryptomator/security/advisories/GHSA-vv33-h7qx-c264))
* Disallow loading of masterkey file from arbitrary paths (#4180, [CVE-2026-32310](https://github.com/cryptomator/cryptomator/security/advisories/GHSA-5phc-5pfx-hr52))
* Fixed not-configured plugin directory does not disable plugin search ([#4176](https://github.com/cryptomator/cryptomator/pull/4176))

### Added
* Trust on first use, adding new config properties `cryptomator.hub.allowedHosts` and `cryptomator.hub.enableTrustOnFirstUse` (#4179)

### Fixed
* Fixed Finder window opens twice when revealing vault on macOS ([#4177](https://github.com/cryptomator/cryptomator/pull/4177))
* Fixed app does not start due to secret service detection failure on Linux ([#4175](https://github.com/cryptomator/cryptomator/pull/4175))

### Changed
* Pin version of appimagetool([#4181](https://github.com/cryptomator/cryptomator/pull/4181))
* Updated translations
* Updated dependencies:
  * `org.cryptomator:integrations-api` from 1.8.0-beta1 to 1.8.0
  * `org.cryptomator:integrations-linux` from 1.7.0-beta4 to 1.7.0
  * `org.cryptomator:integrations-mac` from 1.5.0-beta3 to 1.5.0



## [1.19.0](https://github.com/cryptomator/cryptomator/releases/tag/1.19.0) - 2026-03-09

### Added
* Self-Update Mechanism ([#3948](https://github.com/cryptomator/cryptomator/pull/3948))
  * Implemented `.dmg` update mechanism
  * Implemented Flatpak update mechanism
* App notifications ([#4069](https://github.com/cryptomator/cryptomator/pull/4069))
* Mark files in-use for Hub vaults ([#4078](https://github.com/cryptomator/cryptomator/pull/4078))
* Accessibility: Adjust app to be used with a screen reader ([#547](https://github.com/cryptomator/cryptomator/issues/547))
* Show Archived Vault Dialog on unlock when Hub returns 410 ([#4081](https://github.com/cryptomator/cryptomator/pull/4081))
* Support automatic app theme selection according to OS theme on Linux ([#4027](https://github.com/cryptomator/cryptomator/issues/4027))
* Admin configuration: Allow overwriting certain app properties by external config file ([#4105](https://github.com/cryptomator/cryptomator/pull/4105))
* New keychain backend using [secret service API](https://specifications.freedesktop.org/secret-service/0.2) for Linux ([#4025](https://github.com/cryptomator/cryptomator/pull/4025))
* Liquid Glass icon for macOS ([#4166](https://github.com/cryptomator/cryptomator/pull/4166))

### Fixed
* Fixed password reset/show recovery possible for vaults without masterkey file ([#4120](https://github.com/cryptomator/cryptomator/pull/4120))
* Fixed restore vault config failed due to selecting a directory instead of file ([#4141](https://github.com/cryptomator/cryptomator/issues/4141))
* Fixed leaking of cleartext paths into application log ([GHSA-j83j-mwhc-rcgw](https://github.com/cryptomator/cryptomator/security/advisories/GHSA-j83j-mwhc-rcgw))

### Changed
* Disable user defined app start config on Windows ([#4132](https://github.com/cryptomator/cryptomator/issues/4132))
* Disable plugin loading by default ([#4136](https://github.com/cryptomator/cryptomator/4136))
* Use JDK 25 ([#4031](https://github.com/cryptomator/cryptomator/pull/4031))
* Update JavaFX to 25.0.2 ([#4145](https://github.com/cryptomator/cryptomator/pull/4145))
* Updated translations
* Updated dependencies
  * `ch.qos.logback:*` from 1.5.19 to 1.5.32
  * `com.fasterxml.jackson.core:jackson-databind` from 2.20.0 to 2.21.1
  * `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` from 2.20.0 to 2.21.1
  * `com.github.ben-manes.caffeine:caffeine` from 3.2.2 to 3.2.3
  * `com.google.dagger:*` from 2.57.2 to 2.59.2
  * `org.apache.commons:commons-lang3` from 3.19.0 to 3.20.0
  * `org.cryptomator:cryptofs` from 2.9.0 to 2.10.0
  * `org.cryptomator:cryptolib` from 2.2.1 to 2.2.2
  * `org.cryptomator:fuse-nio-adapter` from 5.1.0 to 6.0.1
  * `org.cryptomator:integrations-api` from 1.7.0 to 1.8.0-beta1
  * `org.cryptomator:integrations-linux` from 1.6.1 to 1.7.0-beta4
  * `org.cryptomator:integrations-mac` from 1.4.1 to 1.5.0-beta3
  * `org.cryptomator:integrations-win` from 1.5.1 to 1.6.0
  * `org.cryptomator:webdav-nio-adapter` from 3.0.0 to 3.0.1
  * `org.cryptomator:webdav-nio-adapter-servlet` to 1.2.12

