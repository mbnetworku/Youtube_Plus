// Give one activity its own process in a compiled AndroidManifest.xml. The process name must already be a text in the file.
// Use: node manifestprocess.js <in> <out> <activity class> <:process name>
const fs = require("fs"); const [, , inFile, outFile, activity, processName] = process.argv;
let b = fs.readFileSync(inFile); const pool = 8, count = b.readUInt32LE(pool + 8), utf8 = !!(b.readUInt32LE(pool + 16) & 256), strings = pool + b.readUInt32LE(pool + 20);
// Read text number i of the file.
const text = i => { let p = strings + b.readUInt32LE(pool + 28 + i * 4); if (utf8) { p += b[p] & 128 ? 2 : 1; let n = b[p]; if (n & 128) { n = ((n & 127) << 8) | b[p + 1]; p += 2; } else p++; return b.toString("utf8", p, p + n); } const n = b.readUInt16LE(p); return b.toString("utf16le", p + 2, p + 2 + n * 2); };
const names = Array.from({ length: count }, (_, i) => text(i)), value = names.indexOf(processName), attr = names.indexOf("process");
if (value < 0 || attr < 0) throw new Error("text missing");
// The list of attribute numbers (resource map) says which Android attribute a name stands for.
const map = pool + b.readUInt32LE(pool + 4) + 8, id = a => b.readUInt32LE(map + b.readUInt32LE(a + 4) * 4); let done = 0;
for (let p = pool + b.readUInt32LE(pool + 4); p < b.length; p += b.readUInt32LE(p + 4)) {
  if (b.readUInt16LE(p) !== 0x0102) continue; // only the start of an element has attributes
  const first = p + 16 + b.readUInt16LE(p + 24), n = b.readUInt16LE(p + 28), all = Array.from({ length: n }, (_, i) => first + i * 20);
  if (!all.some(a => names[b.readUInt32LE(a + 4)] === "name" && names[b.readUInt32LE(a + 16)] === activity)) continue;
  if (all.some(a => names[b.readUInt32LE(a + 4)] === "process")) throw new Error("has a process already");
  const after = all.filter(a => id(a) < 0x01010011).pop(), at = after + 20; // attributes are kept in the order of their numbers
  const add = Buffer.alloc(20); add.writeUInt32LE(b.readUInt32LE(after), 0); add.writeUInt32LE(attr, 4); add.writeUInt32LE(value, 8); add.writeUInt16LE(8, 12); add[15] = 3; add.writeUInt32LE(value, 16);
  b = Buffer.concat([b.subarray(0, at), add, b.subarray(at)]); b.writeUInt16LE(n + 1, p + 28); b.writeUInt32LE(b.readUInt32LE(p + 4) + 20, p + 4); b.writeUInt32LE(b.readUInt32LE(4) + 20, 4); done++; break;
}
if (done !== 1) throw new Error("activity not found"); fs.writeFileSync(outFile, b); console.log("process set, file", b.length);
