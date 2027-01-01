// When MicroG is missing, open the app's separate MicroG screen at once, and draw our setup page in it.
const fs = require("fs"), d = "s12/app/morphe/extension/shared/patches/";
const edit = (f, fn) => { const s = fs.readFileSync(d + f, "utf8").replace(/\r\n/g, "\n"), n = fn(s); if (n === s) throw new Error("nothing changed in " + f); fs.writeFileSync(d + f, n); };
edit("MicroGSupportPatch.smali", s => { const i = s.indexOf(".method public static checkGmsCore("), head = s.slice(0, i); let m = s.slice(i);
  const n = m.replace(/(    invoke-interface \{v1\}, Ljava\/util\/List;->size\(\)I\n\s*(?:\.line \d+\n\s*)?move-result v0\n\s*(?:\.line \d+\n\s*)?sub-int\/2addr v0, v6\n)(\s*(?:\.line \d+\n\s*)?:goto_2\n)/,
    "$1\n    if-gez v0, :goto_2\n\n    invoke-static {p0}, Lapp/morphe/extension/shared/patches/OldMicroGActivity;->replaceApp(Landroid/app/Activity;)V\n\n    return-void\n$2");
  if (n === m) throw new Error("place not found"); return head + n; });
edit("OldMicroGActivity.smali", s => s.replace(/\.method public onCreate\(Landroid\/os\/Bundle;\)V\n[\s\S]*?\.end method\n/,
`.method public onCreate(Landroid/os/Bundle;)V
    .locals 0

    invoke-super {p0, p1}, Landroid/app/Activity;->onCreate(Landroid/os/Bundle;)V

    invoke-static {p0}, Lapp/local/design/SignIn;->show(Landroid/app/Activity;)V

    return-void
.end method

.method protected onRestart()V
    .locals 0

    invoke-super {p0}, Landroid/app/Activity;->onRestart()V

    invoke-static {p0}, Lapp/local/design/SignIn;->back(Landroid/app/Activity;)V

    return-void
.end method
`));
