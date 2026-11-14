# STATE (update after every task, keep < 40 lines)
Updated: 2026-11-14
Phase: Phase 1 — Tailscale detection & ConnectionResolver
IN PROGRESS: none
Last done: feat(remote): Phase 1 Tailscale detection, RFC1918 Jellyfin auth & Client ConnectionResolver
Next: Phase 2 (Tailscale embedding / user approval)
Blockers: S3 outcome requires 24h manual device test — fill spikes/background-survival/README.md after test
Notes (<=10 lines, only what a fresh session must know):
- Repo root: remote-movie-pc-downloader/ (server app, Kotlin/Android)
- Client app: pocketnode-client/ (Jetpack Compose, ExoPlayer)
- Website: pocketnode-website/ (static)
- Spikes complete: S1 relay, S2 torrent-stream, S3 uptime-logger, S4 clock-sync
- Modules: :app :core :network :storage :media :adapters :sources :engine-torrent :telegram
- M1 complete: UserManager, TokenManager, PairingManager, WatchStateManager
- Fixes applied post-v1.0.0: WebDAV path traversal (isPathSafe), WebDAV PUT ByteReadChannel→ByteArray, TorrentEngine init seedingOutgoingConnections guard, WatchPartyHub double-send eliminated
