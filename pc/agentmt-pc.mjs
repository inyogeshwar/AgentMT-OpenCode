#!/usr/bin/env node
// AgentMT PC companion — lets the AgentMT Android app run commands and edit files on this computer over your LAN.
//
// MIT License
// Copyright (c) 2026 Yogeshwar Kumar (inyogeshwar)
// Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
// documentation files (the "Software"), to deal in the Software without restriction, including without limitation
// the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and
// to permit persons to whom the Software is furnished to do so, subject to the following conditions:
// The above copyright notice and this permission notice shall be included in all copies or substantial portions
// of the Software.
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO
// THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF
// CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER
// DEALINGS IN THE SOFTWARE.
//
// Usage: node agentmt-pc.mjs [--port 1250] [--name NAME] [--root DIR] [--no-exec] [--pair]
//        node agentmt-pc.mjs --list | --revoke DEVICE_NAME
// Node 18+, no npm dependencies.

import http from 'node:http';
import https from 'node:https';
import dgram from 'node:dgram';
import os from 'node:os';
import fs from 'node:fs';
import fsp from 'node:fs/promises';
import path from 'node:path';
import crypto from 'node:crypto';
import { spawn, execFileSync } from 'node:child_process';
import readline from 'node:readline';
import { fileURLToPath } from 'node:url';

const VERSION = '0.12.0';
const DISCOVERY_PORT = 1251;
const CODE_TTL_MS = 10 * 60 * 1000;
const NONCE_TTL_MS = 2 * 60 * 1000;
const MAX_READ = 5 * 1024 * 1024;
const MAX_BODY = 8 * 1024 * 1024;
const MAX_OUTPUT = 1024 * 1024;
const MAX_FAILED_PROOFS = 10;
const HMAC_SKEW_SEC = 300;
const HMAC_NONCE_TTL_MS = 10 * 60 * 1000;
const seenReqNonces = new Map(); // `${deviceId}:${nonce}` -> expiresAtMs

/** Canonical request signature shared with PcLink.kt: HMAC-SHA256(key, METHOD\nPATH\nTS\nNONCE\nSHA256(body)). */
export function signRequest(hmacKey, method, pathWithQuery, ts, nonce, bodyBuf) {
  const bodyHash = crypto.createHash('sha256').update(bodyBuf || Buffer.alloc(0)).digest('hex');
  const msg = `${String(method).toUpperCase()}\n${pathWithQuery}\n${ts}\n${nonce}\n${bodyHash}`;
  return crypto.createHmac('sha256', Buffer.from(String(hmacKey), 'utf8')).update(Buffer.from(msg, 'utf8')).digest('hex');
}

// ---------- arguments ----------
function parseArgs(argv) {
  const o = { port: 1250, name: os.hostname(), root: null, exec: true, pair: false, revoke: null, list: false, help: false, insecureHttp: false, tlsCert: null, tlsKey: null };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    const next = () => { if (i + 1 >= argv.length) fail(`${a} needs a value`); return argv[++i]; };
    if (a === '--port') o.port = Number(next());
    else if (a === '--name') o.name = next();
    else if (a === '--root') o.root = path.resolve(next());
    else if (a === '--no-exec') o.exec = false;
    else if (a === '--insecure-http') o.insecureHttp = true;
    else if (a === '--tls-cert') o.tlsCert = path.resolve(next());
    else if (a === '--tls-key') o.tlsKey = path.resolve(next());
    else if (a === '--pair') o.pair = true;
    else if (a === '--revoke') o.revoke = next();
    else if (a === '--list') o.list = true;
    else if (a === '-h' || a === '--help') o.help = true;
    else fail(`Unknown option ${a}`);
  }
  if (!Number.isInteger(o.port) || o.port < 1 || o.port > 65535) fail('Bad --port');
  o.name = String(o.name).replace(/\s+/g, '-').slice(0, 64) || 'PC';
  return o;
}
function fail(msg) { console.error(msg); process.exit(2); }

const HELP = `AgentMT PC companion ${VERSION}
  node agentmt-pc.mjs              start (pairing opens automatically when no phone is paired yet)
  --pair                           open pairing: print a new 6-digit code (valid 10 minutes)
  --port N                         HTTP port (default 1250); discovery uses UDP 1251
  --name NAME                      name shown on the phone (default: hostname)
  --root DIR                       only allow files and commands inside DIR
  --no-exec                        disable running commands (/exec)
  --tls-cert FILE --tls-key FILE   use an existing TLS certificate and key
  --insecure-http                  disable TLS (not recommended on shared Wi-Fi)
  --list                           list paired phones
  --revoke NAME                    remove a paired phone (its token stops working)
While running, type "pair" and press Enter for a new code.`;

// ---------- state ----------
const STATE_DIR = path.join(os.homedir(), '.agentmt-pc');
const DEVICES = path.join(STATE_DIR, 'devices.json');
const DEFAULT_CERT = path.join(STATE_DIR, 'cert.pem');
const DEFAULT_KEY = path.join(STATE_DIR, 'key.pem');

function ensureTlsCert(opts) {
  const certPath = opts.tlsCert || DEFAULT_CERT;
  const keyPath = opts.tlsKey || DEFAULT_KEY;
  if (!fs.existsSync(certPath) || !fs.existsSync(keyPath)) {
    if (opts.tlsCert || opts.tlsKey) fail('Provided --tls-cert or --tls-key file does not exist.');
    fs.mkdirSync(STATE_DIR, { recursive: true, mode: 0o700 });
    const args = [
      'req', '-x509', '-newkey', 'rsa:2048', '-nodes',
      '-keyout', keyPath, '-out', certPath,
      '-days', '3650', '-subj', `/CN=${opts.name || 'agentmt-pc'}`,
    ];
    // MSYS_NO_PATHCONV prevents Git Bash on Windows from rewriting "/CN=..." into a file path.
    const env = { ...process.env, MSYS_NO_PATHCONV: '1' };
    try {
      let ok = false;
      const tryBins = process.platform === 'win32'
        ? ['openssl', 'C:\\Program Files\\Git\\usr\\bin\\openssl.exe', 'C:\\Program Files\\Git\\mingw64\\bin\\openssl.exe', 'C:\\Program Files (x86)\\Git\\usr\\bin\\openssl.exe']
        : ['openssl'];
      for (const bin of tryBins) {
        if (bin !== 'openssl' && !fs.existsSync(bin)) continue;
        try { execFileSync(bin, args, { stdio: 'ignore', env }); ok = true; break; } catch {}
      }
      if (!ok) throw new Error('openssl not found');
      try { fs.chmodSync(keyPath, 0o600); } catch {}
    } catch {
      fail('HTTPS requires openssl to generate a local certificate. Install openssl (or Git for Windows), pass --tls-cert/--tls-key, or pass --insecure-http (still HMAC-SHA256 signed).');
    }
  }
  const cert = fs.readFileSync(certPath);
  const key = fs.readFileSync(keyPath);
  const x509 = new crypto.X509Certificate(cert);
  const fingerprint = x509.fingerprint256.replace(/:/g, '').toLowerCase();
  return { cert, key, fingerprint };
}

function loadDevices() {
  try { const d = JSON.parse(fs.readFileSync(DEVICES, 'utf8')); return Array.isArray(d.devices) ? d.devices : []; }
  catch { return []; }
}
function saveDevices(list) {
  fs.mkdirSync(STATE_DIR, { recursive: true, mode: 0o700 });
  const tmp = DEVICES + '.tmp';
  fs.writeFileSync(tmp, JSON.stringify({ devices: list }, null, 2), { mode: 0o600 });
  fs.renameSync(tmp, DEVICES);
}
const sha256 = (s) => crypto.createHash('sha256').update(s).digest('hex');

/** proof = hex(HMAC-SHA256(key = pairing code, message = nonce)). The code itself never travels. */
export function pairingProof(code, nonce) {
  return crypto.createHmac('sha256', Buffer.from(String(code), 'utf8')).update(Buffer.from(String(nonce), 'utf8')).digest('hex');
}

function safeEqualHex(a, b) {
  const x = Buffer.from(String(a), 'utf8'), y = Buffer.from(String(b), 'utf8');
  return x.length === y.length && crypto.timingSafeEqual(x, y);
}

function lanAddresses() {
  const out = [];
  for (const [ifname, addrs] of Object.entries(os.networkInterfaces())) {
    for (const a of addrs || []) if (a.family === 'IPv4' && !a.internal) out.push({ ifname, address: a.address });
  }
  return out;
}

// ---------- pairing ----------
let pairing = null; // { code, expires, failures }
const nonces = new Map(); // nonce -> expires

function openPairing() {
  const code = String(crypto.randomInt(0, 1_000_000)).padStart(6, '0');
  pairing = { code, expires: Date.now() + CODE_TTL_MS, failures: 0 };
  console.log(`\n  Pairing code: ${code.slice(0, 3)} ${code.slice(3)}   (valid 10 minutes)`);
  console.log('  In AgentMT: Settings → Connect to PC → Add a PC, pick this PC and enter the code.\n');
}
function pairingOpen() { return pairing && Date.now() < pairing.expires; }

// ---------- paths ----------
function baseDir(opts) { return opts.root || os.homedir(); }

/** Resolves a user path against the root (or home); with --root, refuses anything outside it (symlinks included). */
async function resolvePath(opts, p, { mustExist = false } = {}) {
  const raw = (p === undefined || p === null || p === '') ? '.' : String(p);
  const expanded = raw === '~' ? os.homedir() : raw.startsWith('~/') ? path.join(os.homedir(), raw.slice(2)) : raw;
  const abs = path.resolve(baseDir(opts), expanded);
  if (opts.root) {
    // realpath of the deepest existing ancestor, so a symlink can't lead out of the root.
    let probe = abs, rest = [];
    for (;;) {
      try { const real = await fsp.realpath(probe); const full = path.join(real, ...rest); if (!inside(opts.rootReal, full)) throw httpError(403, 'Path is outside the allowed root'); break; }
      catch (e) { if (e.status) throw e; const parent = path.dirname(probe); if (parent === probe) throw httpError(403, 'Path is outside the allowed root'); rest.unshift(path.basename(probe)); probe = parent; }
    }
    if (!inside(opts.root, abs) && !inside(opts.rootReal, abs)) throw httpError(403, 'Path is outside the allowed root');
  }
  if (mustExist && !fs.existsSync(abs)) throw httpError(404, 'Not found: ' + abs);
  return abs;
}
function inside(root, p) { const r = path.relative(root, p); return r === '' || (!r.startsWith('..') && !path.isAbsolute(r)); }
function httpError(status, message) { const e = new Error(message); e.status = status; return e; }

// ---------- exec ----------
function runCommand(cmd, cwd, timeoutSec) {
  return new Promise((resolve) => {
    const win = process.platform === 'win32';
    let file, args;
    if (win) { file = 'powershell.exe'; args = ['-NoProfile', '-NonInteractive', '-Command', cmd]; }
    else { file = fs.existsSync('/bin/bash') || fs.existsSync('/usr/bin/bash') ? 'bash' : 'sh'; args = file === 'bash' ? ['-lc', cmd] : ['-c', cmd]; }
    const started = Date.now();
    let stdout = '', stderr = '', outCut = false, errCut = false, timedOut = false;
    let child;
    try { child = spawn(file, args, { cwd, env: process.env, windowsHide: true, detached: !win }); }
    catch (e) { return resolve({ exitCode: -1, stdout: '', stderr: String(e.message || e), timedOut: false, durationMs: 0 }); }
    child.stdout.on('data', (d) => { if (stdout.length < MAX_OUTPUT) stdout += d; else outCut = true; });
    child.stderr.on('data', (d) => { if (stderr.length < MAX_OUTPUT) stderr += d; else errCut = true; });
    const timer = setTimeout(() => {
      timedOut = true;
      try { if (win) spawn('taskkill', ['/pid', String(child.pid), '/T', '/F']); else process.kill(-child.pid, 'SIGKILL'); } catch { try { child.kill('SIGKILL'); } catch {} }
    }, timeoutSec * 1000);
    child.on('error', (e) => { stderr += String(e.message || e); });
    child.on('close', (code, signal) => {
      clearTimeout(timer);
      resolve({ exitCode: timedOut ? -1 : (code ?? -1), signal: signal || null, timedOut,
        stdout: stdout.slice(0, MAX_OUTPUT) + (outCut ? '\n… output truncated' : ''),
        stderr: stderr.slice(0, MAX_OUTPUT) + (errCut ? '\n… output truncated' : ''), durationMs: Date.now() - started });
    });
  });
}

// ---------- http ----------
function send(res, status, obj) {
  const body = JSON.stringify(obj);
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Content-Length': Buffer.byteLength(body), 'Cache-Control': 'no-store' });
  res.end(body);
}
function readRawBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0; const chunks = [];
    req.on('data', (c) => { size += c.length; if (size > MAX_BODY) { reject(httpError(413, 'Request too large')); req.destroy(); } else chunks.push(c); });
    req.on('end', () => resolve(size ? Buffer.concat(chunks) : Buffer.alloc(0)));
    req.on('error', reject);
  });
}
function parseJsonBuf(buf) {
  if (!buf || !buf.length) return {};
  try { return JSON.parse(buf.toString('utf8')); } catch { throw httpError(400, 'Body must be JSON'); }
}
function authorized(req, rawBody) {
  const sig = String(req.headers['x-amt-sig'] || '').toLowerCase();
  const deviceId = String(req.headers['x-amt-device'] || '');
  const tsRaw = String(req.headers['x-amt-ts'] || '');
  const nonce = String(req.headers['x-amt-nonce'] || '');
  const devices = loadDevices();
  if (sig || deviceId || tsRaw || nonce) {
    if (!sig || !deviceId || !tsRaw || !nonce || nonce.length < 16 || nonce.length > 128) return null;
    const ts = Number(tsRaw);
    const nowSec = Math.floor(Date.now() / 1000);
    if (!Number.isInteger(ts) || Math.abs(nowSec - ts) > HMAC_SKEW_SEC) return null;
    const device = devices.find((d) => d.id && d.id === deviceId && d.hmacKey);
    if (!device) return null;
    const nowMs = Date.now();
    for (const [k, exp] of seenReqNonces) if (exp < nowMs) seenReqNonces.delete(k);
    const nKey = `${deviceId}:${nonce}`;
    if (seenReqNonces.has(nKey)) return null;
    const expected = signRequest(device.hmacKey, req.method, req.url, ts, nonce, rawBody);
    if (!safeEqualHex(expected, sig)) return null;
    seenReqNonces.set(nKey, nowMs + HMAC_NONCE_TTL_MS);
    return device;
  }
  // Legacy Bearer fallback is only allowed for older devices paired without an HMAC key.
  const h = req.headers.authorization || '';
  const m = /^Bearer\s+([A-Za-z0-9_-]{20,200})$/.exec(h);
  if (!m) return null;
  const hash = sha256(m[1]);
  const legacy = devices.find((d) => !d.hmacKey && safeEqualHex(d.tokenSha256, hash));
  return legacy || null;
}

function makeHandler(opts) {
  return async (req, res) => {
    const url = new URL(req.url, 'http://x');
    const route = `${req.method} ${url.pathname}`;
    try {
      const rawBody = (req.method === 'POST' || req.method === 'PUT') ? await readRawBody(req) : Buffer.alloc(0);
      if (route === 'GET /') return send(res, 200, { app: 'agentmt-pc', version: VERSION, name: opts.name, pairing: !!pairingOpen(), tls: !opts.insecureHttp, tlsFingerprint: opts.tlsFingerprint || '', auth: 'hmac' });
      if (route === 'GET /pair/nonce') {
        if (!pairingOpen()) throw httpError(403, 'Pairing is closed. On the PC run: node agentmt-pc.mjs --pair');
        const nonce = crypto.randomBytes(16).toString('hex');
        nonces.set(nonce, Date.now() + NONCE_TTL_MS);
        for (const [n, exp] of nonces) if (exp < Date.now()) nonces.delete(n);
        return send(res, 200, { nonce, name: opts.name, tlsFingerprint: opts.tlsFingerprint || '', auth: 'hmac' });
      }
      if (route === 'POST /pair') {
        const b = parseJsonBuf(rawBody);
        if (!pairingOpen()) throw httpError(403, 'Pairing is closed or the code expired. On the PC run: node agentmt-pc.mjs --pair');
        const exp = nonces.get(b.nonce);
        nonces.delete(b.nonce);
        if (!exp || exp < Date.now()) throw httpError(400, 'Unknown or expired nonce; ask for a new one');
        if (!safeEqualHex(pairingProof(pairing.code, b.nonce), String(b.proof || '').toLowerCase())) {
          pairing.failures++;
          if (pairing.failures >= MAX_FAILED_PROOFS) { pairing = null; console.log('Too many wrong codes: pairing closed. Type "pair" for a new code.'); }
          throw httpError(401, 'Wrong pairing code');
        }
        const deviceName = String(b.deviceName || 'Android phone').replace(/[\r\n\t]/g, ' ').slice(0, 64);
        const token = crypto.randomBytes(32).toString('base64url');
        const deviceId = crypto.randomBytes(8).toString('hex');
        const hmacKey = crypto.randomBytes(32).toString('base64url');
        const list = loadDevices().filter((d) => d.name !== deviceName);
        list.push({ id: deviceId, name: deviceName, tokenSha256: sha256(token), hmacKey, pairedAt: new Date().toISOString() });
        saveDevices(list);
        pairing = null; // one phone per code
        console.log(`Paired with "${deviceName}". Pairing is now closed.`);
        return send(res, 200, { token, deviceId, hmacKey, auth: 'hmac', name: opts.name, hostname: os.hostname(), os: `${os.type()} ${os.release()}`, platform: process.platform });
      }

      const device = authorized(req, rawBody);
      const readJson = async () => parseJsonBuf(rawBody);
      if (!device) throw httpError(401, 'Not paired (missing or revoked token)');

      if (route === 'GET /info') {
        return send(res, 200, { name: opts.name, hostname: os.hostname(), os: `${os.type()} ${os.release()}`, platform: process.platform,
          arch: process.arch, user: os.userInfo().username, home: os.homedir(), root: baseDir(opts), restricted: !!opts.root,
          exec: opts.exec, shell: process.platform === 'win32' ? 'powershell' : 'bash', node: process.version, version: VERSION, device: device.name });
      }
      if (route === 'POST /exec') {
        if (!opts.exec) throw httpError(403, 'Running commands is disabled on this PC (--no-exec)');
        const b = await readJson(req);
        if (typeof b.cmd !== 'string' || !b.cmd.trim()) throw httpError(400, 'cmd is required');
        const cwd = await resolvePath(opts, b.cwd, { mustExist: true });
        const timeoutSec = Math.min(Math.max(Number(b.timeoutSec) || 60, 1), 3600);
        console.log(`[${new Date().toLocaleTimeString()}] ${device.name} $ ${b.cmd.slice(0, 200)}`);
        return send(res, 200, await runCommand(b.cmd, cwd, timeoutSec));
      }
      if (route === 'GET /fs/list') {
        const p = await resolvePath(opts, url.searchParams.get('path'), { mustExist: true });
        const entries = [];
        for (const d of await fsp.readdir(p, { withFileTypes: true })) {
          let size = 0, mtime = 0;
          try { const st = await fsp.lstat(path.join(p, d.name)); size = st.size; mtime = st.mtimeMs; } catch {}
          entries.push({ name: d.name, type: d.isDirectory() ? 'dir' : d.isSymbolicLink() ? 'link' : d.isFile() ? 'file' : 'other', size, mtime: Math.round(mtime) });
        }
        entries.sort((a, b) => (a.type === 'dir' ? 0 : 1) - (b.type === 'dir' ? 0 : 1) || a.name.localeCompare(b.name));
        return send(res, 200, { path: p, entries });
      }
      if (route === 'GET /fs/read') {
        const p = await resolvePath(opts, url.searchParams.get('path'), { mustExist: true });
        const st = await fsp.stat(p);
        if (!st.isFile()) throw httpError(400, 'Not a file');
        if (st.size > MAX_READ) throw httpError(413, `File is ${st.size} bytes; the limit is ${MAX_READ}`);
        return send(res, 200, { path: p, size: st.size, contentBase64: (await fsp.readFile(p)).toString('base64') });
      }
      if (route === 'POST /fs/write') {
        const b = await readJson(req);
        const p = await resolvePath(opts, b.path);
        if (typeof b.contentBase64 !== 'string') throw httpError(400, 'contentBase64 is required');
        const data = Buffer.from(b.contentBase64, 'base64');
        await fsp.mkdir(path.dirname(p), { recursive: true });
        await fsp.writeFile(p, data);
        return send(res, 200, { ok: true, path: p, size: data.length });
      }
      if (route === 'POST /fs/mkdir') {
        const b = await readJson(req);
        const p = await resolvePath(opts, b.path);
        await fsp.mkdir(p, { recursive: true });
        return send(res, 200, { ok: true, path: p });
      }
      if (route === 'POST /fs/delete') {
        const b = await readJson(req);
        const p = await resolvePath(opts, b.path, { mustExist: true });
        if (p === path.parse(p).root || p === os.homedir() || (opts.root && p === opts.root)) throw httpError(403, 'Refusing to delete ' + p);
        await fsp.rm(p, { recursive: !!b.recursive, force: false });
        return send(res, 200, { ok: true, path: p });
      }
      throw httpError(404, 'No such endpoint');
    } catch (e) {
      const status = e.status || (e.code === 'ENOENT' ? 404 : e.code === 'EACCES' || e.code === 'EPERM' ? 403 : e.code === 'EISDIR' || e.code === 'ENOTEMPTY' || e.code === 'ENOTDIR' ? 400 : 500);
      if (!res.headersSent) send(res, status, { error: e.message || String(e) });
    }
  };
}

function startDiscovery(opts) {
  const sock = dgram.createSocket({ type: 'udp4', reuseAddr: true });
  sock.on('message', (msg, rinfo) => {
    if (msg.toString('utf8').trim() !== 'AGENTMT_DISCOVER') return;
    const reply = Buffer.from(`AGENTMT_PC ${opts.name} ${opts.port}`);
    sock.send(reply, rinfo.port, rinfo.address);
  });
  sock.on('error', (e) => console.error(`Discovery (UDP ${DISCOVERY_PORT}) unavailable: ${e.message}. Use "Enter address" on the phone.`));
  sock.bind(DISCOVERY_PORT, '0.0.0.0');
  return sock;
}

// ---------- main ----------
async function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help) { console.log(HELP); return; }
  if (opts.list) {
    const list = loadDevices();
    console.log(list.length ? list.map((d) => `${d.name}  (paired ${d.pairedAt})`).join('\n') : 'No paired phones.');
    return;
  }
  if (opts.revoke) {
    const list = loadDevices();
    const left = list.filter((d) => d.name !== opts.revoke);
    if (left.length === list.length) { console.log(`No paired phone named "${opts.revoke}". Use --list.`); process.exitCode = 1; return; }
    saveDevices(left);
    console.log(`Revoked "${opts.revoke}". Its token no longer works.`);
    return;
  }
  if (opts.root) {
    if (!fs.existsSync(opts.root) || !fs.statSync(opts.root).isDirectory()) fail(`--root ${opts.root} is not a directory`);
    opts.rootReal = fs.realpathSync(opts.root);
  }
  let server;
  if (opts.insecureHttp) {
    console.warn('WARNING: --insecure-http enabled. Traffic and tokens are NOT encrypted on this LAN.');
    opts.tlsFingerprint = '';
    server = http.createServer(makeHandler(opts));
  } else {
    const tls = ensureTlsCert(opts);
    opts.tlsFingerprint = tls.fingerprint;
    server = https.createServer({ key: tls.key, cert: tls.cert }, makeHandler(opts));
  }
  server.requestTimeout = 0; // /exec may run for a long time; it has its own timeout
  server.on('error', (e) => fail(`Cannot listen on port ${opts.port}: ${e.message}`));
  server.listen(opts.port, '0.0.0.0', () => {
    const proto = opts.insecureHttp ? 'http' : 'https';
    console.log(`AgentMT PC companion ${VERSION} — "${opts.name}"`);
    const addrs = lanAddresses();
    if (!addrs.length) console.log('  No LAN address found. Connect this PC to the same Wi-Fi as your phone.');
    for (const a of addrs) console.log(`  ${proto}://${a.address}:${opts.port}   (${a.ifname})`);
    if (opts.tlsFingerprint) console.log(`  TLS SHA-256: ${opts.tlsFingerprint}`);
    console.log(`  Files: ${opts.root ? 'only inside ' + opts.root : 'whole account, relative paths from ' + os.homedir()} · Commands: ${opts.exec ? 'on' : 'off (--no-exec)'}`);
    const devices = loadDevices();
    if (opts.pair || devices.length === 0) openPairing();
    else console.log(`  ${devices.length} paired phone(s). Pairing is closed; run with --pair or type "pair" + Enter to add one.\n`);
  });
  startDiscovery(opts);
  setInterval(() => { if (pairing && Date.now() >= pairing.expires) { pairing = null; console.log('Pairing code expired. Type "pair" + Enter (or restart with --pair) for a new one.'); } }, 5000).unref();
  if (process.stdin.isTTY) {
    const rl = readline.createInterface({ input: process.stdin });
    rl.on('line', (l) => { const c = l.trim().toLowerCase(); if (c === 'pair') openPairing(); else if (c === 'quit' || c === 'exit') process.exit(0); });
  }
}

const isMain = process.argv[1] && path.resolve(process.argv[1]) === path.resolve(fileURLToPath(import.meta.url));
if (isMain) main();
