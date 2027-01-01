// player.js: the page of the open video like in the picture (app code parts 12 and 15). Run once.
const fs = require('fs'); const nl = '\r\n';
// Puts lines at the start of one method, right after its ".locals" line, and stops when the method is not there exactly once.
function atStart(file, method, lines) { const t = fs.readFileSync(file, 'utf8'); const at = t.indexOf(nl + method); if (at < 0 || t.indexOf(nl + method, at + 1) >= 0) throw new Error(file + ': ' + method); const end = t.indexOf(nl, t.indexOf('.locals', at)) + 2; fs.writeFileSync(file, t.slice(0, end) + nl + lines.map(l => '    ' + l + nl + nl).join('') + t.slice(end)); console.log('ok', method.slice(0, 90)); }
// Every text goes through our code, which changes the font of the title only.
atStart('s12/app/morphe/extension/youtube/patches/ReturnYouTubeDislikePatch.smali', '.method public static onLithoTextLoaded(Lapp/morphe/extension/shared/patches/components/ContextInterface;Ljava/lang/CharSequence;)Ljava/lang/CharSequence;', ['invoke-static {p0, p1}, Lapp/local/design/PlayerLook;->onText(Lapp/morphe/extension/shared/patches/components/ContextInterface;Ljava/lang/CharSequence;)Ljava/lang/CharSequence;', 'move-result-object p1']);
// No numbers under the like and dislike icons. Likes stay in the line under the title, both stay in the description.
atStart('s15/app/morphe/extension/shared/returnyoutubedislike/ReturnYouTubeDislikeButtons$IconButtonCountDrawable.smali', '.method public draw(Landroid/graphics/Canvas;)V', ['return-void']);
