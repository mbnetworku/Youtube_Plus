// ownname.js APP.apk OUTFOLDER: takes the files out of the app that hold its inner name or its visible name, and writes them with the new names.
// The new inner name is as long as the old one, so nothing in the files moves. Run once on the unchanged app; the build then works on the result.
const fs = require("fs"), zlib = require("zlib"), crypto = require("crypto"), path = require("path");
const OLD = "app.morphe.android.youtube", NEW = "app.ytplus.android.youtube", out = process.argv[3]; if (OLD.length !== NEW.length) throw new Error("length");
const zip = fs.readFileSync(process.argv[2]);
// Reads one file of the app.
function take(name) { let e = zip.length - 22; while (zip.readUInt32LE(e) !== 0x06054b50) e--; let p = zip.readUInt32LE(e + 16), n = zip.readUInt16LE(e + 10); while (n--) { const nl = zip.readUInt16LE(p + 28), at = zip.readUInt32LE(p + 42); if (zip.toString("utf8", p + 46, p + 46 + nl) === name) { const s = at + 30 + zip.readUInt16LE(at + 26) + zip.readUInt16LE(at + 28), d = zip.subarray(s, s + zip.readUInt32LE(p + 20)); return zip.readUInt16LE(p + 10) ? zlib.inflateRawSync(d) : Buffer.from(d); } p += 46 + nl + zip.readUInt16LE(p + 30) + zip.readUInt16LE(p + 32); } throw new Error("no " + name); }
// Puts the new inner name everywhere in a file, and says how often.
function rename(data) { let n = 0; for (const how of ["latin1", "utf16le"]) { const a = Buffer.from(OLD, how), b = Buffer.from(NEW, how); let i = -1; while ((i = data.indexOf(a, i + 1)) >= 0) { b.copy(data, i); n++; } } return n; }
// The two check sums at the start of a code file.
function seal(dex) { crypto.createHash("sha1").update(dex.subarray(32)).digest().copy(dex, 12); let a = 1, b = 0; for (let i = 12; i < dex.length; i++) { a = (a + dex[i]) % 65521; b = (b + a) % 65521; } dex.writeUInt32LE(((b << 16) | a) >>> 0, 8); }
// The texts in a code file have to stay in order.
function inOrder(dex) { const n = dex.readUInt32LE(56), at = dex.readUInt32LE(60); let before = null; for (let i = 0; i < n; i++) { let p = dex.readUInt32LE(at + i * 4); while (dex[p++] & 0x80); let q = p; while (dex[q]) q++; const now = dex.subarray(p, q); if (before && before.length < 300 && now.length < 300 && now.every(x => x < 128) && before.every(x => x < 128) && Buffer.compare(before, now) >= 0) return false; before = now; } return true; }
const save = (name, data) => { fs.mkdirSync(path.dirname(out + "/" + name), { recursive: true }); fs.writeFileSync(out + "/" + name, data); };
for (const name of ["classes11.dex"]) { const d = take(name), n = rename(d); seal(d); if (!inOrder(d)) throw new Error("order in " + name); save(name, d); console.log(name, n); }
{ const d = take("res/Yak.xml"); console.log("res/Yak.xml", rename(d)); save("res/Yak.xml", d); }
const r = take("resources.arsc"); console.log("resources.arsc", rename(r));
// The list of all texts.
const pool = 12, count = r.readUInt32LE(pool + 8), utf8 = r.readUInt32LE(pool + 16) & 0x100, start = pool + r.readUInt32LE(pool + 20); if (!utf8) throw new Error("other texts");
const textAt = i => { let p = start + r.readUInt32LE(pool + 28 + i * 4), q = p; q += r[q] & 0x80 ? 2 : 1; const len = r[q] & 0x80 ? (r[q] & 0x7f) << 8 | r[q + 1] : r[q]; const s = q + (r[q] & 0x80 ? 2 : 1); return { p, s, len, text: r.toString("utf8", s, s + len) }; };
// Puts a text that is not longer in the place of another one.
function text(i, from, to) { const t = textAt(i); if (t.text !== from || to.length > from.length || from.length > 127) throw new Error("text " + i + ": " + t.text); r[t.p] = to.length; r[t.p + 1] = to.length; r.write(to + "\0", t.p + 2, "latin1"); console.log("text", i.toString(16), from, "->", textAt(i).text); }
const find = text => { const all = []; for (let i = 0; i < count; i++) if (textAt(i).text === text) all.push(i); return all; };
// Finds the value of a resource in the usual language.
function value(type, entry) { let p = pool + r.readUInt32LE(pool + 4); const end = p + r.readUInt32LE(p + 4); p += r.readUInt16LE(p + 2); while (p < end) { const kind = r.readUInt16LE(p), size = r.readUInt32LE(p + 4); if (kind === 0x201 && r[p + 8] === type) { const cs = r.readUInt32LE(p + 20); if (r.subarray(p + 24, p + 20 + cs).every(x => !x)) { const flags = r[p + 9], n = r.readUInt32LE(p + 12), from = p + r.readUInt32LE(p + 16), list = p + r.readUInt16LE(p + 2); let off = -1; if (flags & 1) { for (let i = 0; i < n; i++) if (r.readUInt16LE(list + i * 4) === entry) off = r.readUInt16LE(list + i * 4 + 2) * 4; } else if (flags & 2) { const o = r.readUInt16LE(list + entry * 2); off = o === 0xffff ? -1 : o * 4; } else if (entry < n) off = r.readInt32LE(list + entry * 4); if (off >= 0) return from + off + 12; } } p += size; } throw new Error("no value"); }
const first = value(0x14, 0x1bb), second = value(0x14, 0x15ae), a = r.readUInt32LE(first), b = r.readUInt32LE(second); if (textAt(a).text !== "YouTube" || textAt(b).text !== "YouTube Morphe") throw new Error(textAt(a).text + " / " + textAt(b).text);
// The usual name becomes the new one, and "YouTube" becomes the second choice in the settings.
r.writeUInt32LE(b, first); r.writeUInt32LE(a, second); text(b, "YouTube Morphe", "YouTube Plus");
for (const [from, to] of [["YT Morphe", "YT Plus"], ["Morphe black", "YouTube Plus"]]) { const all = find(from); if (all.length !== 1) throw new Error(from + " " + all.length); text(all[0], from, to); }
save("resources.arsc", r);
