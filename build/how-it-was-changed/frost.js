// Hooks for the frosted bar, the self-repair of videos and the removed messages. Run once; the files before it are kept in "keep".
const fs = require('fs');
const M = 's12/app/morphe/extension/shared/', N = 's15/app/morphe/extension/shared/', L = N + 'ui/glass/liquid/', LP = 'Lapp/morphe/extension/shared/ui/glass/liquid/';
// Replaces one piece of code; stops if it is not there exactly once.
function swap(file, from, to) { let t = fs.readFileSync(file, 'utf8').replace(/\r\n/g, '\n'); const n = t.split(from).length - 1; if (n !== 1) throw new Error(file + ': found ' + n + ' times: ' + from.slice(0, 90)); fs.writeFileSync(file, t.replace(from, () => to)); console.log('ok', file.split('/').pop(), to.trim().split('\n')[0].slice(0, 110)); }
// Replaces the whole body of a method.
function body(file, head, locals, code) { let t = fs.readFileSync(file, 'utf8').replace(/\r\n/g, '\n'); const i = t.indexOf(head); if (i < 0 || t.indexOf(head, i + 1) >= 0) throw new Error(file + ': method ' + head); const e = t.indexOf('.end method', i); fs.writeFileSync(file, t.slice(0, i) + head + '\n    .locals ' + locals + '\n\n' + code + '\n' + t.slice(e)); console.log('ok', file.split('/').pop(), head); }
// 1. The bar with the tabs is always drawn by our frosted look, whatever style the rest of the app has.
swap(L + 'LiquidGlassNavBar.smali', `invoke-static {}, ${LP}LiquidGlass;->isActive()Z`, `invoke-static {p0}, ${LP}BarLook;->draws(${LP}LiquidGlassPlace;)Z`);
swap(L + 'LiquidGlassCapsule.smali', `invoke-static {}, ${LP}LiquidGlass;->isActive()Z`, `iget-object v0, p0, ${LP}LiquidGlassCapsule;->place:${LP}LiquidGlassPlace;\n\n    invoke-static {v0}, ${LP}BarLook;->draws(${LP}LiquidGlassPlace;)Z`);
swap(M.replace('shared/', 'youtube/') + 'patches/NavigationBarPatch.smali', `invoke-static {}, ${LP}LiquidGlass;->isActive()Z`, `invoke-static {}, ${LP}BarLook;->isGlass()Z`);
// 2. The look is set just before the glass is drawn, the highlight is drawn right after it.
{ const f = L + 'LiquidGlassCapsule.smali'; let t = fs.readFileSync(f, 'utf8').replace(/\r\n/g, '\n');
  const old = new RegExp(`\\n +invoke-static \\{p0, p4, v10\\}, ${LP.replace(/[/$]/g, '\\$&')}BarLook;->apply\\([^\\n]*\\n`); if (!old.test(t)) throw new Error('old hook not found'); t = t.replace(old, '\n');
  const d = t.indexOf('.method public draw(Lapp/morphe/extension/shared/ui/glass/GlassCapsuleDrawable;'); if (d < 0) throw new Error('draw'); const e = t.indexOf('.end method', d); let m = t.slice(d, e);
  const call = /( +invoke-direct\/range \{v2 \.\. v9\}, [^\n]*->drawGlass\([^\n]*\n)/; if (!call.test(m)) throw new Error('drawGlass call'); const first = m.indexOf('LiquidGlassCapsule;->surface:'); if (first < 0) throw new Error('surface'); const line = m.lastIndexOf('\n', first) + 1;
  m = m.slice(0, line) + `    invoke-static {p0, p4, v10}, ${LP}BarLook;->before(${LP}LiquidGlassCapsule;${LP}LiquidGlassEngine$Params;F)V\n\n` + m.slice(line);
  m = m.replace(call, (x) => x + `\n    invoke-static {v3, p4}, ${LP}BarLook;->after(Landroid/graphics/Canvas;${LP}LiquidGlassEngine$Params;)V\n`);
  console.log(m.split('\n')[1], m.split('\n').filter(l => /BarLook/.test(l)).length, 'hooks in draw'); fs.writeFileSync(f, t.slice(0, d) + m + t.slice(e)); }
// 3. No message when videos stop: the app repairs that itself.
body(M + 'spoof/MicroGStreamSpoofingPatch.smali', '.method private static declared-synchronized showFailingDialog()V', 0, '    invoke-static {}, Lapp/local/design/KeepPlaying;->passRefused()V\n\n    return-void');
swap(M + 'spoof/MicroGStreamSpoofingPatch.smali', '.method private static declared-synchronized showFailingDialog()V', '.method private static showFailingDialog()V');
{ const f = M + 'spoof/MicroGStreamSpoofingPatch.smali'; let t = fs.readFileSync(f, 'utf8'); const r = /const-string p0, "morphe_microg_stream_spoofing_unsupported_toast"[\s\S]*?showToastLong\(Ljava\/lang\/String;\)V/; if (!r.test(t)) throw new Error('toast'); fs.writeFileSync(f, t.replace(r, 'invoke-static {}, Lapp/local/design/KeepPlaying;->noPass()V')); console.log('ok toast'); }
// 4. No window about a newer MicroG, and no "Restart required" on the first start.
body(M + 'patches/MicroGSupportPatch.smali', '.method private static checkForMicroGUpdate(Landroid/app/Activity;)V', 0, '    return-void');
{ const f = N + 'patches/InitializationPatch.smali'; let t = fs.readFileSync(f, 'utf8').replace(/\r\n/g, '\n'); const a = t.indexOf('.method public static onGlobalConfigUpdated()V'), s = t.indexOf('BooleanSetting;->save(Ljava/lang/Object;)V', a), e = t.indexOf('.end method', a); if (a < 0 || s < 0 || s > e) throw new Error('config'); const x = t.indexOf('\n', s) + 1; fs.writeFileSync(f, t.slice(0, x) + '\n    return-void\n' + t.slice(e)); console.log('ok InitializationPatch'); }
