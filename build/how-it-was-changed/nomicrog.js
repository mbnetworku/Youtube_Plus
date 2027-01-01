// The app works without MicroG. At the start nothing asks for it, YouTube gets the answer "no accounts" instead of an error
// (after an error it closed the app), and the page that installs MicroG opens when the user adds an account. Runs once.
const fs = require('fs');
// Changes one function in a smali file: file, start of the function's line, what to do with its text.
function change(f, head, todo) {
  let t = fs.readFileSync(f, 'utf8'); const nl = t.includes('\r\n') ? '\r\n' : '\n'; t = t.replace(/\r\n/g, '\n');
  const i = t.indexOf(head); if (i < 0 || t.indexOf(head, i + 1) >= 0) throw new Error('function not found: ' + head);
  const j = t.indexOf('.end method', i), m = t.slice(i, j); if (m.includes('# Ours: no MicroG')) throw new Error('is already in');
  fs.writeFileSync(f, (t.slice(0, i) + todo(m) + t.slice(j)).replace(/\n/g, nl)); console.log('changed', head);
}
// Puts lines behind a piece of text that must be there once.
function behind(m, place, add) { const p = m.match(place); if (!p || m.split(p[0]).length !== 2) throw new Error('place not found: ' + place); return m.replace(p[0], () => p[0] + add); }
const gap = '\\n(?:\\s*\\n|\\s*\\.line \\d+\\n)*';
change('s12/app/morphe/extension/shared/patches/MicroGSupportPatch.smali', '.method public static checkGmsCore(', m => {
  const open = '    invoke-static {p0}, Lapp/morphe/extension/shared/patches/OldMicroGActivity;->replaceApp(Landroid/app/Activity;)V\n';
  if (m.split(open).length !== 4) throw new Error('page not found'); // 1: MicroG is being installed (stays), 2: only an old MicroG, 3: none.
  const a = m.indexOf(open) + open.length, b = m.indexOf(open, a); m = m.slice(0, b) + '    # Ours: no MicroG that fits, the app works without it.\n' + m.slice(b + open.length);
  return behind(m, new RegExp('if-nez v4, :cond_9' + gap + '\\s*if-nez v3, :cond_9\\n'), '\n    # Ours: no MicroG, the app works without it.\n    return-void\n'); });
const none = (reg, label) => `\n    # Ours: no MicroG means no accounts.\n    invoke-static {p0}, Lapp/local/design/SignIn;->noMicroG(Landroid/content/Context;)Z\n\n    move-result ${reg}\n\n    if-eqz ${reg}, :${label}\n\n    const/4 ${reg}, 0x0\n\n    new-array ${reg}, ${reg}, [Landroid/accounts/Account;\n\n    return-object ${reg}\n\n    :${label}\n`;
const ctx = /check-cast p0, Landroid\/content\/Context;\n/;
change('s9/mzb.smali', '.method public final aR()[Landroid/accounts/Account;', m => behind(m, ctx, none('v1', 'ours_there')));
change('s9/mzb.smali', '.method public final aS([Ljava/lang/String;)[Landroid/accounts/Account;', m => behind(m, ctx, none('v0', 'ours_there')));
change('s9/acmm.smali', '.method public final g(Landroid/app/Activity;', m => behind(m, /\.locals 9\n/, '\n    # Ours: no MicroG, so first the page that installs it.\n    invoke-static {p1}, Lapp/local/design/SignIn;->open(Landroid/app/Activity;)Z\n\n    move-result v0\n\n    if-eqz v0, :ours_there\n\n    return-void\n\n    :ours_there\n'));
