// Add one <provider> to a compiled AndroidManifest.xml: closed for other apps, but single addresses can be given to one app for reading.
// Use: node manifestprovider.js <in> <out> <class> <authority>
const fs = require("fs"); const [, , inFile, outFile, cls, authority] = process.argv;
const b = fs.readFileSync(inFile), pool = 8, poolSize = b.readUInt32LE(pool + 4), count = b.readUInt32LE(pool + 8), utf8 = !!(b.readUInt32LE(pool + 16) & 256), strings = b.readUInt32LE(pool + 20);
if (b.readUInt32LE(pool + 12)) throw new Error("styles in the texts are not supported");
const offs = Array.from({ length: count }, (_, i) => b.readUInt32LE(pool + 28 + i * 4));
// Read text number i of the file.
const text = i => { let p = pool + strings + offs[i]; if (utf8) { p += b[p] & 128 ? 2 : 1; let n = b[p]; if (n & 128) { n = ((n & 127) << 8) | b[p + 1]; p += 2; } else p++; return b.toString("utf8", p, p + n); } const n = b.readUInt16LE(p); return b.toString("utf16le", p + 2, p + 2 + n * 2); };
const names = offs.map((_, i) => text(i)); if (names.includes(cls)) throw new Error("already there");
// The list of texts, with two more at the end.
let data = b.subarray(pool + strings, pool + poolSize);
for (const add of [cls, authority]) { if (add.length > 127) throw new Error("too long"); offs.push(data.length); data = Buffer.concat([data, utf8 ? Buffer.concat([Buffer.from([add.length, add.length]), Buffer.from(add), Buffer.from([0])]) : Buffer.concat([Buffer.from([add.length, 0]), Buffer.from(add, "utf16le"), Buffer.from([0, 0])])]); }
while (data.length % 4) data = Buffer.concat([data, Buffer.from([0])]);
const head = Buffer.from(b.subarray(pool, pool + 28)), table = Buffer.alloc(offs.length * 4); offs.forEach((o, i) => table.writeUInt32LE(o, i * 4));
head.writeUInt32LE(offs.length, 8); head.writeUInt32LE(28 + table.length, 20); head.writeUInt32LE(28 + table.length + data.length, 4);
const rest = b.subarray(pool + poolSize), mapCount = (rest.readUInt32LE(4) - 8) / 4;
// The place of an Android attribute in the list of texts, by its number.
const attribute = id => { for (let i = 0; i < mapCount; i++) if (rest.readUInt32LE(8 + i * 4) === id) return i; throw new Error("attribute missing " + id.toString(16)); };
const android = names.indexOf("http://schemas.android.com/apk/res/android"), element = names.indexOf("provider"); if (android < 0 || element < 0) throw new Error("names missing");
// One attribute: a text (type 3) or yes/no (type 0x12).
const put = (id, type, value) => { const a = Buffer.alloc(20); a.writeUInt32LE(android, 0); a.writeUInt32LE(attribute(id), 4); a.writeUInt32LE(type === 3 ? value : 0xffffffff, 8); a.writeUInt16LE(8, 12); a[15] = type; a.writeUInt32LE(value, 16); return a; };
const all = Buffer.concat([put(0x01010003, 3, count), put(0x01010010, 0x12, 0), put(0x01010018, 3, count + 1), put(0x0101001b, 0x12, 0xffffffff)]);
const start = Buffer.alloc(36); start.writeUInt16LE(0x0102, 0); start.writeUInt16LE(16, 2); start.writeUInt32LE(36 + all.length, 4); start.writeUInt32LE(1, 8); start.writeUInt32LE(0xffffffff, 12); start.writeUInt32LE(0xffffffff, 16); start.writeUInt32LE(element, 20); start.writeUInt16LE(20, 24); start.writeUInt16LE(20, 26); start.writeUInt16LE(4, 28);
const end = Buffer.alloc(24); end.writeUInt16LE(0x0103, 0); end.writeUInt16LE(16, 2); end.writeUInt32LE(24, 4); end.writeUInt32LE(1, 8); end.writeUInt32LE(0xffffffff, 12); end.writeUInt32LE(0xffffffff, 16); end.writeUInt32LE(element, 20);
// It goes right before the end of <application>.
const application = names.indexOf("application"); let at = -1; for (let p = 0; p < rest.length; p += rest.readUInt32LE(p + 4)) if (rest.readUInt16LE(p) === 0x0103 && rest.readUInt32LE(p + 20) === application) at = p;
if (at < 0) throw new Error("no application"); const out = Buffer.concat([b.subarray(0, 8), head, table, data, rest.subarray(0, at), start, all, end, rest.subarray(at)]); out.writeUInt32LE(out.length, 4); fs.writeFileSync(outFile, out); console.log("added", cls, out.length);
