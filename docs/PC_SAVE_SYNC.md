# PC save sync (Cyber Sleuth / Time Stranger)

Tamers Lab can use the save file on the gaming PC as the live document instead of a copy on the
phone. After one pairing, transfers made in the app are written straight to the PC save; the player
closes the app, opens the game, and the change is already there. No manual file copying is needed.

## User flow

1. In the phone: **Transfer → Connect local PC → Save PC companion (.zip)**. The ZIP is bundled in
   the APK and contains the Windows companion with its own Java runtime.
2. Extract it on the PC and run `start-pc-companion.bat`. It finds the standard Cyber Sleuth
   `SaveGames` folder and `gamedata/savedata` folders under common game locations automatically.
   If the game is installed somewhere unusual, pass `--save-dir "<folder>"` or drag the folder onto
   the batch file.
3. Scan the QR code shown in the companion window from the phone (Connect local PC → Scan QR code), or paste the printed pairing link. The phone discovers the save files.
4. Link the active save. It is now a **writable** source.
5. Close the game, send/move a Digimon in the app, then open the game. The PC file was replaced
   atomically.

## Safety model

- **Local only**: the companion binds to local addresses and accepts only paired, pinned-TLS clients.
- **Explicit roots**: only the save folders selected on the PC are exposed (auto-detected or
  `--save-dir`); discovery is bounded and skips `backups` folders and symlinks.
- **No stale overwrite**: every write carries the SHA-256 of the exact source revision the app read.
  The companion refuses with HTTP 409 if the PC file changed meanwhile.
- **Backup first**: the previous bytes are saved under
  `%USERPROFILE%\.vbhelper-companion\save-backups` before replacement.
- **Game guard**: recognized running game processes block writes (HTTP 423). Use `--read-only` to
  turn writes off entirely; `--game-process <exe>` adds another executable name.
- **Atomic replacement**: the candidate is written to a temporary file in the same directory,
  flushed, and moved over the original. The app rereads the remote file after the write and verifies
  the exact revision before acknowledging the transfer.

## Protocol

The existing read-only protocol is extended compatibly:

| Endpoint | Method | Meaning |
|----------|--------|---------|
| `/v1/sources` | GET | listing; `writeEnabled` advertises write capability |
| `/v1/saves/{id}` | GET | exact bytes and `X-Content-SHA256` |
| `/v1/saves/{id}` | PUT | body + `X-Expected-SHA256`; 204 on success, 409 stale, 423 game running, 403 read-only |

## Code map

| Area | Files |
|------|-------|
| protocol | `companion-protocol/.../CompanionProtocol.kt` |
| companion | `pc-save-companion/.../ReadOnlyCompanionServer.kt`, `CompanionMain.kt`, `CompanionSaveLocator.kt` |
| app write routing | `app/.../gameSave/SaveDocumentWrite.kt`, `LocalCompanionClient.kt` |
| app send/move integration | `ExperimentalWorldDsSendRepository.kt`, `ExperimentalWorldDsMoveRepository.kt`, `DefaultAppContainer.kt` |
| setup UI | `app/.../transfer/ui/TransferLocationsPanel.kt`, `PcCompanionBundle.kt` |
| embedded bundle | `app/src/main/assets/pc-companion/pc-save-companion.zip` |

The embedded ZIP is regenerated from `:pc-save-companion:distZip` plus a `jlink` runtime. It is
Windows x64 (the target PC platform); the source module remains buildable with Java 11+ for other
platforms.
