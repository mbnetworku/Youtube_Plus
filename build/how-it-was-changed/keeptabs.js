// keeptabs.js: Home keeps its tabs when it was still loading behind a page that was opened by a link. The app noted "no tabs" for it then, and put that back later.
// The changed class goes into code file 12. The app takes the first one it finds, so the one in code file 14 is not used any more. Run once.
const fs = require('fs'); const nl = '\r\n', name = 'app/morphe/extension/youtube/patches/DisableAutoFeedRefreshPatch$TabsBarState.smali';
let t = fs.readFileSync(process.argv[2] + '/smali_classes14/' + name, 'utf8'); const I = 'Lapp/morphe/extension/youtube/patches/DisableAutoFeedRefreshPatch';
const start = t.indexOf('.method public restore(' + I + '$PaneFragment;)V'), end = t.indexOf('.end method', start); if (start < 0) throw new Error('restore');
let m = t.slice(start, end); const from = '    if-eqz v0, :cond_2'; if (m.split(from).length !== 2) throw new Error('place');
m = m.replace(from, [from, '', '    iget-object v1, p0, ' + I + '$TabsBarState;->tabs:Ljava/util/List;', '', '    invoke-static {v1, v0}, Lapp/local/design/TopRow;->cameLater(Ljava/util/List;Landroid/view/View;)Z', '', '    move-result v1', '', '    if-nez v1, :cond_2'].join(nl));
fs.writeFileSync('s12/' + name, t.slice(0, start) + m + t.slice(end)); console.log('ok');
