// back.js: Back goes from another tab at the top of Home to the tab "Home" first, and only then leaves the app (app code part 9). Run once.
const fs = require('fs'); const nl = '\r\n', file = 's9/koa.smali'; let t = fs.readFileSync(file, 'utf8');
const start = t.indexOf('.method private final ad()Z'), end = t.indexOf('.end method', start); if (start < 0) throw new Error('ad()');
let m = t.slice(start, end); const from = 'iget-object v0, p0, Lkoa;->A:Lakja;'; if (m.split(from).length !== 2 || m.includes('goHome')) throw new Error('place');
m = m.replace(from, ['invoke-static {}, Lapp/local/design/TopRow;->goHome()Z', '', '    move-result v0', '', '    if-eqz v0, :at_home', '', '    return v3', '', '    :at_home', '    ' + from].join(nl)); fs.writeFileSync(file, t.slice(0, start) + m + t.slice(end)); console.log('ok');
