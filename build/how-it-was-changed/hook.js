// Connect our classes to the app: before its settings are read, when a screen is created, and in place of the MicroG download page.
const fs = require("fs"), d = "s12/app/morphe/extension/shared/";
const edit = (f, fn) => { const s = fs.readFileSync(d + f, "utf8").replace(/\r\n/g, "\n"), n = fn(s); if (n === s) throw new Error("nothing changed in " + f); fs.writeFileSync(d + f, n); };
edit("Utils.smali", s => {
  s = s.replace(/[ \t]*invoke-static \{p0\}, Lapp\/local\/cards\/HomeCards;->attach\(Landroid\/app\/Activity;\)V\n\n?/, "").replace(/[ \t]*invoke-static \{p0\}, Lapp\/local\/design\/Setup;->\w+\([^)]*\)V\n\n?/g, "");
  s = s.replace(/(\.method public static setActivity\(Landroid\/app\/Activity;\)V\n\s*\.locals \d+\n)/, "$1\n    invoke-static {p0}, Lapp/local/design/Setup;->attach(Landroid/app/Activity;)V\n");
  return s.replace(/(\.method public static setContext\(Landroid\/content\/Context;\)V\n\s*\.locals \d+\n)/, "$1\n    invoke-static {p0}, Lapp/local/design/Setup;->prepare(Landroid/content/Context;)V\n");
});
edit("patches/MicroGSupportPatch.smali", s => s.replace(/(\.method public static openGmsCoreDownload\(Landroid\/app\/Activity;\)V\n)[\s\S]*?(\.end method)/,
  "$1    .locals 0\n\n    invoke-static {p0}, Lapp/local/design/SignIn;->install(Landroid/app/Activity;)V\n\n    return-void\n$2"));
