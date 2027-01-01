// names10.js FILE: writes the names of the code files in a speed list the way Android 10 and 11 look for them:
// "base.apk" for the first one and "base.apk!classes2.dex" for the others. Google's tool leaves "base.apk" out, and then Android finds nothing.
const fs = require("fs"), zlib = require("zlib"), file = process.argv[2], all = fs.readFileSync(file);
const count = all[8], body = zlib.inflateSync(all.slice(17)), parts = [];
let at = 0;
for (let i = 0; i < count; i++) {
    const size = body.readUInt16LE(at), head = Buffer.from(body.slice(at, at + 16)), name = body.slice(at + 16, at + 16 + size).toString();
    if (!/^classes\d*\.dex$/.test(name)) throw new Error("unexpected name " + name);
    const right = Buffer.from(name === "classes.dex" ? "base.apk" : "base.apk!" + name);
    head.writeUInt16LE(right.length, 0);
    parts.push(head, right);
    at += 16 + size;
}
const text = Buffer.concat([...parts, body.slice(at)]), packed = zlib.deflateSync(text, {level: 9}), start = Buffer.from(all.slice(0, 17));
start.writeUInt32LE(text.length, 9);
start.writeUInt32LE(packed.length, 13);
fs.writeFileSync(file, Buffer.concat([start, packed]));
