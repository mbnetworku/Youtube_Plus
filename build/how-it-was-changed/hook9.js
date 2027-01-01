// Puts our question "may a preview go on?" into the place where a muted preview on Home takes its next step. Runs once.
const fs = require('fs'), f = 's9/com/google/android/apps/youtube/app/common/ui/inline/InlinePlaybackLifecycleController.smali';
let t = fs.readFileSync(f, 'utf8'); const crlf = t.includes('\r\n'); if (crlf) t = t.replace(/\r\n/g, '\n'); if (t.includes('app/local/design')) throw new Error('is already in');
const at = '.method public final m(ILklx;)V\n    .locals 8\n'; if (t.split(at).length !== 2) throw new Error('place not found');
t = t.replace(at, at + `
    # Ours: a preview must not go on while a video page is open. 3 = the request is given up.
    if-eqz p1, :local_go

    invoke-static {}, Lapp/local/design/KeepPlaying;->previewAllowed()Z

    move-result v0

    if-nez v0, :local_go

    const/4 v0, 0x3

    iput v0, p2, Lklx;->g:I

    :local_go
`); fs.writeFileSync(f, crlf ? t.replace(/\n/g, '\r\n') : t); console.log('done');
