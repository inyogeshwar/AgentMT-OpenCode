# AgentMT PC companion

A single Node.js file (`pc/agentmt-pc.mjs`) that lets the AgentMT app on your phone run commands and read/write files on your computer over your Wi-Fi (LAN). No `npm install`, no dependencies. MIT, part of AgentMT.

## 1. What to install

1. **Node.js 18 or newer** (required)
   - Check: `node -v`
   - Windows: download LTS from https://nodejs.org or run `winget install OpenJS.NodeJS.LTS`
   - macOS: `brew install node`
   - Linux (Ubuntu/Debian): `sudo apt install nodejs`
2. **OpenSSL** (needed once to generate the local HTTPS certificate; not needed if you pass `--insecure-http` or your own `--tls-cert`/`--tls-key`)
   - Check: `openssl version`
   - Windows: install **Git for Windows** (includes `openssl`, and `agentmt-pc.mjs` auto-detects `C:\Program Files\Git\usr\bin\openssl.exe` even in PowerShell) — or run inside **Git Bash**
   - macOS: pre-installed (or `brew install openssl`)
   - Linux (Ubuntu/Debian): `sudo apt install openssl`

## 2. Clone or update the repo

```sh
git clone https://github.com/inyogeshwar/AgentMT.git
cd AgentMT
```

Already cloned? Update first:

```sh
cd AgentMT
git pull origin main
```

## 3. Run it (choose your shell)

### From the repo root (`AgentMT/`) — recommended
```sh
# Linux / macOS / Windows Git Bash:
node pc/agentmt-pc.mjs --pair

# Windows PowerShell:
node pc\agentmt-pc.mjs --pair
```

### From inside the `pc/` folder (`AgentMT/pc/`)
```sh
cd pc
node agentmt-pc.mjs --pair
```

### Without OpenSSL (still HMAC-SHA256 signed, no TLS encryption)
```sh
node pc/agentmt-pc.mjs --pair --insecure-http
```
*(In the phone app's pairing dialog, tick **Allow HTTP (no TLS)**.)*

### With npm (same thing)
```sh
cd pc
npm start             # runs agentmt-pc.mjs
npm run check         # syntax-checks agentmt-pc.mjs
```

### Useful combinations
```sh
node pc/agentmt-pc.mjs --pair --root ~/code       # restrict files & initial cwd to ~/code
node pc/agentmt-pc.mjs --pair --no-exec           # file read/write only, disable commands
node pc/agentmt-pc.mjs --port 2250 --name Laptop  # custom port and display name
```

## 4. Pair the phone

1. Keep phone and PC on the **same Wi-Fi**. Allow Node through the firewall for **TCP 1250** (HTTPS) and **UDP 1251** (discovery) when asked.
2. In AgentMT (full or Play build): **Settings → Connections → Connect to PC → Add a PC**.
3. Pick the PC from the list, or tap **Not listed? Enter address** and type `<ip>:1250` printed in the terminal.
4. Enter the **6-digit code** shown in the PC terminal.
   - Default (HTTPS): the app pins the PC's **TLS SHA-256 certificate fingerprint** AND enables **HMAC-SHA256 signed requests**.
   - With `--insecure-http`: tick **Allow HTTP (no TLS)** before tapping **Pair** — requests are still HMAC-SHA256 signed so the token never travels on Wi-Fi.
5. Turn on **Connect to PC** and tap the PC to use it. The agent gets `run_command` (`environment: "pc"`), `pc_read_file`, `pc_write_file`, and `pc_list_dir`.

The pairing code expires in 10 minutes (one phone per code). While running, type `pair` + Enter to generate a new code, or restart with `--pair`.

## 5. All CLI options

| Flag | Description |
|---|---|
| `--pair` | Open pairing and print a new 6-digit code (valid 10 minutes) |
| `--port N` | Server port (default `1250`); discovery uses UDP `1251` |
| `--name NAME` | Name shown on the phone (default: hostname) |
| `--root DIR` | Only allow file access (and initial command cwd) inside `DIR` |
| `--no-exec` | Disable `POST /exec` (files only) |
| `--tls-cert FILE` | Use an existing TLS certificate PEM file |
| `--tls-key FILE` | Use an existing TLS private key PEM file |
| `--insecure-http` | Disable TLS (still HMAC-SHA256 signed; trusted LAN/VPN only) |
| `--list` | List paired phones |
| `--revoke NAME` | Remove a paired phone (immediately invalidates its credentials) |
| `-h`, `--help` | Show CLI help |

## 6. Troubleshooting

- **`Error: Cannot find module '...\agentmt-pc.mjs'`**
  You are inside the `AgentMT` root folder instead of `AgentMT/pc`. Run `node pc/agentmt-pc.mjs --pair` (PowerShell: `node pc\agentmt-pc.mjs --pair`), **or** `cd pc` first and then `node agentmt-pc.mjs --pair`.
- **`HTTPS requires openssl to generate a local certificate`**
  Run `git pull origin main` first (latest script auto-detects Git for Windows' `openssl.exe`), or run inside **Git Bash**, or install OpenSSL (`winget install Git.Git` / `apt install openssl`), or run with `--insecure-http` and tick **Allow HTTP (no TLS)** on the phone.
- **Phone cannot discover the PC automatically**
  Confirm both devices are on the same Wi-Fi (disable AP/client isolation if on guest Wi-Fi), allow **TCP 1250** + **UDP 1251** in the firewall, or enter the printed IP address manually.
- **Old plain-HTTP pairing shows warning**
  Remove the old PC entry on the phone and pair again to enable TLS + HMAC-SHA256.

## Security

- Pairing sends only an HMAC-SHA256 proof of the code, never the code. 10 wrong codes close pairing.
- Each phone gets a random 256-bit token (SHA-256 stored in `~/.agentmt-pc/devices.json`, mode 600) plus a separate HMAC-SHA256 signing key. On every request, the phone sends `X-AMT-Device`, `X-AMT-Ts`, `X-AMT-Nonce`, and `X-AMT-Sig = HMAC-SHA256(key, METHOD\nPATH\nTS\nNONCE\nSHA256(body))` — the token is never sent on the network, replays older than 5 minutes or reused nonces are rejected, and body tampering fails verification.
- Traffic uses **HTTPS (TLS)** by default with a self-signed certificate (`~/.agentmt-pc/cert.pem` and `key.pem`, key mode 600) pinned by SHA-256 fingerprint on the phone at pairing time. Do not expose port 1250 to the internet.
- If the PC has no `openssl`, passing `--insecure-http` (and checking **Allow HTTP (no TLS)** in the phone's pairing dialog) still protects tokens/commands with HMAC-SHA256 signatures, though response text is not encrypted on the LAN. Use a VPN (Tailscale/WireGuard) if needed.
- `--root` limits file paths (symlinks included) and the command working directory to that folder. A command itself can still reach anything your PC user can; use `--no-exec` if you only want file access.
- Anyone holding a paired phone can run commands as your PC user while the companion runs. Stop it with Ctrl+C when you don't need it; revoke lost phones with `--revoke`.

## API (for reference)

`GET /` (status, `tls`, `tlsFingerprint`, `auth`) · `GET /pair/nonce` (`nonce`, `tlsFingerprint`, `auth`) · `POST /pair {deviceName, nonce, proof}` → `{token, deviceId, hmacKey, auth: "hmac"}` · signed with `X-AMT-Device`, `X-AMT-Ts`, `X-AMT-Nonce`, `X-AMT-Sig` (legacy Bearer fallback only for old pairings without `hmacKey`): `GET /info`, `POST /exec {cmd, cwd?, timeoutSec?}`, `GET /fs/list?path=`, `GET /fs/read?path=` (≤ 5 MB, base64), `POST /fs/write {path, contentBase64}`, `POST /fs/mkdir {path}`, `POST /fs/delete {path, recursive}`. Discovery: UDP broadcast `AGENTMT_DISCOVER` to 1251, reply `AGENTMT_PC <name> <port>`.
