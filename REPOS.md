# Repository map — AgentMT

_Updated 2026-12-25._

| Repo | Visibility | Purpose | Latest |
| --- | --- | --- | --- |
| [inyogeshwar/AgentMT](https://github.com/inyogeshwar/AgentMT) | Private | Main app — full Android feature set, `:core` + `:app` + `:desktop`, docs and PC companion. Branch `main`. | `main` at code 0.14.5 / 31 + REA & Craft, Instabox cloud builds, undo/redo, stop fix, UI pass, docs refresh; latest GitHub release `v0.14.4` (2026-12-13) |
| [yogesh670/agentmt-design-v2](https://github.com/yogesh670/agentmt-design-v2) | Private | Older design v2 base repo (refined UI snapshot). | last pushed 2026-11-21 |
| [inyogeshwar/agentmt-play](https://github.com/inyogeshwar/agentmt-play) | Private | Google Play build repo: no native Linux / GPL binaries, store listing, privacy, licenses. | last pushed 2026-11-21 |
| [inyogeshwar/agentmt-bundle](https://github.com/inyogeshwar/agentmt-bundle) | Private | Offline release bundle (signed APK/AAB, source, signing keys, checksums). | last pushed 2026-11-21 (`v0.0.1`) |

## Which one to use?

- **Daily driver / development** → `inyogeshwar/AgentMT` `main` (private; access through the workspace copy and the `gh` credential helper).
- **Current workspace copy** → `/storage/emulated/0/clone/AgentMT` (not a git checkout; docs and source mirror `main`, pushes are done from a temporary clone).
- **Archived design reference** → `yogesh670/agentmt-design-v2` (snapshot; the main repo has moved on through Nova/0.14).
- **Publish to Play Store** → `inyogeshwar/agentmt-play` (read `PLAY_STORE.md` there) and build the `play` flavor.
- **Signing keys / offline release archive** → private `inyogeshwar/agentmt-bundle`.

## Release notes

- `main` carries `versionName 0.14.5` (`versionCode 31`) plus the changes listed under **Unreleased** in [`CHANGELOG.md`](CHANGELOG.md).
- The latest published GitHub release is `v0.14.4`; earlier tags (`v0.14.1`–`v0.14.4`, `v0.11.1`, and older design-v2 tags `v0.15.0`–`v0.21.0` from another product line) remain in the repo history.
- The full-flavor APK uses application id `in.agentmt`; the Play flavor keeps `com.inyogeshwar.agentmt` (installs as a separate app).
