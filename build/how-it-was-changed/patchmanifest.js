// Add one <uses-permission> line to a compiled AndroidManifest.xml by copying an existing one.
const fs = require("fs"); const [, , inFile, outFile, model, wanted] = process.argv;
let b = fs.readFileSync(inFile);
const poolStart = 8, poolSize = b.readUInt32LE(poolStart + 4), count = b.readUInt32LE(poolStart + 8), styles = b.readUInt32LE(poolStart + 12);
const flags = b.readUInt32LE(poolStart + 16), strings = b.readUInt32LE(poolStart + 20), utf8 = !!(flags & 256);
if (styles) throw new Error("styles in the string pool are not supported");
const offs = []; for (let i = 0; i < count; i++) offs.push(b.readUInt32LE(poolStart + 28 + i * 4));
// Read text number i.
const text = i => { let p = poolStart + strings + offs[i]; if (utf8) { p += b[p] & 128 ? 2 : 1; let n = b[p]; if (n & 128) { n = ((n & 127) << 8) | b[p + 1]; p += 2; } else p++; return b.toString("utf8", p, p + n); } let n = b.readUInt16LE(p); p += 2; return b.toString("utf16le", p, p + n * 2); };
const names = offs.map((_, i) => text(i));
if (names.includes(wanted)) { fs.writeFileSync(outFile, b); console.log("already there"); process.exit(); }
const old = names.indexOf(model); if (old < 0) throw new Error("model permission not found");
// New string pool: same strings, plus one at the end.
let data = b.subarray(poolStart + strings, poolStart + poolSize);
let enc = utf8 ? Buffer.concat([Buffer.from([wanted.length, wanted.length]), Buffer.from(wanted), Buffer.from([0])]) : Buffer.concat([Buffer.from([wanted.length, 0]), Buffer.from(wanted, "utf16le"), Buffer.from([0, 0])]);
const newOff = data.length; data = Buffer.concat([data, enc]); while (data.length % 4) data = Buffer.concat([data, Buffer.from([0])]);
const head = Buffer.from(b.subarray(poolStart, poolStart + 28)); const table = Buffer.alloc((count + 1) * 4); offs.concat(newOff).forEach((o, i) => table.writeUInt32LE(o, i * 4));
head.writeUInt32LE(count + 1, 8); head.writeUInt32LE(28 + table.length, 20); head.writeUInt32LE(28 + table.length + data.length, 4);
const pool = Buffer.concat([head, table, data]);
// Find the element that names the model permission, and copy its start and end.
let rest = b.subarray(poolStart + poolSize), p = 0, at = -1, copy;
while (p < rest.length) {
  const type = rest.readUInt16LE(p), size = rest.readUInt32LE(p + 4);
  if (type === 0x0102) { const n = rest.readUInt16LE(p + 28); for (let i = 0; i < n; i++) { const a = p + 16 + rest.readUInt16LE(p + 24) + i * 20; if (rest.readUInt32LE(a + 8) === old) { const end = p + size; const endSize = rest.readUInt32LE(end + 4); copy = Buffer.from(rest.subarray(p, end + endSize)); copy.writeUInt32LE(count, a - p + 8); copy.writeUInt32LE(count, a - p + 16); at = end + endSize; } } }
  if (at >= 0) break; p += size;
}
if (at < 0) throw new Error("element not found");
const out = Buffer.concat([b.subarray(0, 8), pool, rest.subarray(0, at), copy, rest.subarray(at)]); out.writeUInt32LE(out.length, 4);
fs.writeFileSync(outFile, out); console.log("added", wanted);
