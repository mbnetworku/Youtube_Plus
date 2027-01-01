// If the app is opened while MicroG is still being installed, show the setup screen instead of starting (and closing).
const fs = require("fs"), f = "s12/app/morphe/extension/shared/patches/MicroGSupportPatch.smali"; const s = fs.readFileSync(f, "utf8");
const n = s.replace(/(\.method public static checkGmsCore\(Landroid\/app\/Activity;\)V\n\s*\.locals \d+\n)/, `$1
    invoke-static {p0}, Lapp/local/design/SignIn;->isInstalling(Landroid/content/Context;)Z

    move-result v0

    if-eqz v0, :not_installing

    invoke-static {p0}, Lapp/morphe/extension/shared/patches/OldMicroGActivity;->replaceApp(Landroid/app/Activity;)V

    return-void

    :not_installing
`); if (n === s) throw new Error("place not found"); fs.writeFileSync(f, n);
