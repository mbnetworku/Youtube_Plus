// Switch off some true/false marks of one activity in a compiled AndroidManifest.xml.
// Use: node manifestflags.js <in> <out> <activity class> <mark> [<mark>…]
const fs = require("fs"); const [, , inFile, outFile, activity, ...marks] = process.argv;
const b = fs.readFileSync(inFile), pool = 8, count = b.readUInt32LE(pool + 8), utf8 = !!(b.readUInt32LE(pool + 16) & 256), strings = pool + b.readUInt32LE(pool + 20);
// Read text number i of the file.
const text = i => { let p = strings + b.readUInt32LE(pool + 28 + i * 4); if (utf8) { p += b[p] & 128 ? 2 : 1; let n = b[p]; if (n & 128) { n = ((n & 127) << 8) | b[p + 1]; p += 2; } else p++; return b.toString("utf8", p, p + n); } const n = b.readUInt16LE(p); return b.toString("utf16le", p + 2, p + 2 + n * 2); };
const names = Array.from({ length: count }, (_, i) => text(i));
let changed = 0;
for (let p = pool + b.readUInt32LE(pool + 4); p < b.length; p += b.readUInt32LE(p + 4)) {
  if (b.readUInt16LE(p) !== 0x0102) continue; // only the start of an element has attributes
  const first = p + 16 + b.readUInt16LE(p + 24), n = b.readUInt16LE(p + 28), at = i => first + i * 20;
  const all = Array.from({ length: n }, (_, i) => at(i));
  if (!all.some(a => names[b.readUInt32LE(a + 4)] === "name" && names[b.readUInt32LE(a + 16)] === activity)) continue;
  for (const a of all) if (marks.includes(names[b.readUInt32LE(a + 4)])) { console.log(names[b.readUInt32LE(a + 4)], b.readUInt32LE(a + 16).toString(16), "-> 0"); b.writeUInt32LE(0, a + 16); changed++; }
}
if (changed !== marks.length) throw new Error("changed " + changed + " of " + marks.length);
fs.writeFileSync(outFile, b);
