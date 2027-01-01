// Change settings in a copy of the app's settings file. Arguments: file, then name=value (true/false = switch, digits = number text).
const fs = require("fs"), f = process.argv[2]; let x = fs.readFileSync(f, "utf8");
for (const a of process.argv.slice(3)) {
  const [k, v] = a.split("="), key = "morphe_" + k;
  x = x.replace(new RegExp(`\\s*<(boolean|string|int|long|float) name="${key}"(?:[^>]*/>|>[^<]*</string>)`), "");
  const line = /^(true|false)$/.test(v) ? `<boolean name="${key}" value="${v}" />` : `<string name="${key}">${v}</string>`;
  if (v !== "DELETE") x = x.replace("</map>", `    ${line}\n</map>`);
}
fs.writeFileSync(f, x);
