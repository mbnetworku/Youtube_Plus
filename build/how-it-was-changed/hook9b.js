// Calls Setup.first as the very first thing when the app starts. Runs once.
const fs = require('fs'), f = 's9/ikr.smali'; let t = fs.readFileSync(f, 'utf8'); const nl = t.includes('\r\n') ? '\r\n' : '\n'; t = t.replace(/\r\n/g, '\n');
if (t.includes('app/local/design')) throw new Error('is already in');
const at = '.method protected final attachBaseContext(Landroid/content/Context;)V\n    .locals 2\n'; if (t.split(at).length !== 2) throw new Error('place not found');
t = t.replace(at, at + '\n    # Ours: puts the first-day switches in before anything reads them.\n    invoke-static {p1}, Lapp/local/design/Setup;->first(Landroid/content/Context;)V\n'); fs.writeFileSync(f, t.replace(/\n/g, nl)); console.log('done');
