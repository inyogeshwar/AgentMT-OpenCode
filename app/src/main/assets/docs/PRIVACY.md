# Privacy

**Short version:** your projects, chats and keys stay on your device. There is no account, no analytics and no telemetry in AgentMT.

## What stays on the device
- Projects, files and chat history (Room database and app-private storage).
- API keys, SSH keys/passwords, MCP tokens and custom auth headers, Instabox machine keys, PC pairing tokens, saved browser logins and `{{secret:…}}` placeholders in the encrypted vault (`SecretVault`, AES-256-GCM under an Android Keystore key).
- Undo/redo file checkpoints (kept in memory per chat, newest 20, never written to disk).
- Event log (a masked ring buffer kept in memory; only exported when you ask) and the local crash report in app storage. Crash text is redacted and never uploaded.

## What leaves the device
Only what you deliberately configure:
- Prompts, relevant chat history, attachments and tool results go to the model provider you selected, using the key you added for that provider.
- `web_search`, `web_fetch` and the built-in browser contact the URLs, search engines or optional search/Jina providers you configured. `web_fetch` refuses private, loopback, link-local and metadata addresses.
- **REA and Craft Anything** (optional, full build): nothing is installed until you tap Install in Settings → Reverse engineering. Setup then downloads Node.js, the REA npm package, JADX, Ghidra, optional analysis tools or the Craft Anything release from their official sources (GitHub, npm, nodejs.org, package mirrors). The CLIs run inside Ubuntu Linux on your phone; their output stays in the chat or in logs on the device.
- **Instabox cloud machines**: commands and files you send go to the configured Instabox API endpoint and your machine; their output is returned to the chat.
- **VPS / SSH hosts**: commands, uploads and downloads go only to the server you configured, over SSH/SFTP.
- **Connect to PC**: the phone and companion talk over plain HTTP on your local network to the PC you paired. Use it on networks you trust (home Wi-Fi or a VPN); do not expose its port to the internet.
- **Other opt-in integrations**: Telegram (messages/files to your bot and chat), GitHub CLI, Google Stitch, Firebase, Supabase and Vercel CLIs use their own services with keys you provide. Each sends only what its workflow needs.
- Keys are never sent to a different model provider. A key is bound to the provider credential it belongs to and is resolved on-device only for the tool call that needs it.

## Backups
Workspace backups are stored in a file you choose. Secrets are included only when you set a passphrase, encrypted with AES-256; without it they cannot be read. Anyone with the backup file and passphrase can read it, so store it carefully.

## Permissions
Storage access, notifications, foreground service, internet and voice input are used only for the features described in Settings. Android 11+ may require All files access for folders outside app storage.
