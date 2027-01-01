// 1. Without MicroG YouTube's guard over secure connections is not installed (it blocks all of them, and no video could start).
// 2. Fetching a video waits for the internet when it is away for a moment, and asks again. 3. No messages from that code.
// Runs once.
const fs = require('fs');
// Changes one function in a smali file: file, start of the function's line, what to do with its text.
function change(f, head, todo) {
  let t = fs.readFileSync(f, 'utf8'); const nl = t.includes('\r\n') ? '\r\n' : '\n'; t = t.replace(/\r\n/g, '\n');
  const i = t.indexOf(head); if (i < 0 || t.indexOf(head, i + 1) >= 0) throw new Error('function not found: ' + head);
  const j = t.indexOf('.end method', i), m = t.slice(i, j); if (/# Ours: (without MicroG the guard|when the internet|an answer from|waits for the internet|messages about)/.test(m)) throw new Error('is already in: ' + head);
  const n = todo(m); return () => { fs.copyFileSync(f, 'keep/' + f.split('/').pop().replace('.smali', '.before-noguard.smali')); fs.writeFileSync(f, (t.slice(0, i) + n + t.slice(j)).replace(/\n/g, nl)); console.log('changed', head.slice(0, 110)); };
}
// Replaces a piece of text that must be there once.
function swap(m, a, b) { if (m.split(a).length !== 2) throw new Error('place not found: ' + a.slice(0, 90)); return m.replace(a, () => b); }
const SDR = 's15/app/morphe/extension/shared/spoof/requests/StreamingDataRequest.smali', C = 'Lapp/morphe/extension/shared/spoof/requests/StreamingDataRequest';
const first = '    invoke-static {p1}, Lapp/local/design/Setup;->first(Landroid/content/Context;)V\n';
const work = [
  change('s9/ikr.smali', '.method protected final attachBaseContext(', m => swap(m, first, first + `
    # Ours: without MicroG the guard over secure connections blocks all of them. When it finds its own mark it is not installed, and Android's secure connections are used.
    invoke-static {p1}, Lapp/local/design/SignIn;->noMicroG(Landroid/content/Context;)Z

    move-result v0

    if-eqz v0, :ours_guard_stays

    new-instance v0, Lazpr;

    const/4 v1, 0x0

    invoke-direct {v0, p1, v1}, Lazpr;-><init>(Landroid/content/Context;[B)V

    sput-object v0, Lazpr;->c:Lazpr;

    :ours_guard_stays
`)),
  // The step that fetches a video.
  change(SDR, '.method public static synthetic $r8$lambda$wtFn03y5uf9vBSG_zRVF2mVfA_Y(', m => {
    m = swap(m, '.locals 0\n', '.locals 3\n');
    const call = `    invoke-static {p1, p2, p3, p4, p0}, ${C};->fetch(Ljava/lang/String;Ljava/util/Map;Z[Lapp/morphe/extension/shared/spoof/ClientType;Z)${C}$StreamData;\n`;
    const k = m.indexOf(call), r = m.indexOf('move-result-object p1\n', k); if (k < 0 || r < 0) throw new Error('fetch not found');
    return m.slice(0, k) + '    # Ours: when the internet is away for a moment, waits for it and asks again.\n    invoke-static {}, Lapp/local/design/Internet;->begin()Lapp/local/design/Internet;\n\n    move-result-object v0\n\n    :ours_again\n' + call
      + `
    move-result-object v1

    if-nez v1, :ours_done

    invoke-virtual {v0}, Lapp/local/design/Internet;->again()Z

    move-result v2

    if-nez v2, :ours_again

    :ours_done
    move-object p1, v1
` + m.slice(r + 'move-result-object p1\n'.length); }),
];
work.forEach(w => w());
const more = [
  // An answer that was fetched already: may it be used again?
  change(SDR, '.method private canReuse()Z', m => swap(m, '    :cond_2\n', `    :cond_2
    # Ours: an answer from before the internet changed is not used again, its addresses may not work any more.
    iget-wide v3, p0, ${C};->fetchStartTime:J

    invoke-static {v3, v4}, Lapp/local/design/Internet;->changedSince(J)Z

    move-result v0

    if-eqz v0, :ours_same_internet

    return v1

    :ours_same_internet
`)),
];
more.forEach(w => w());
const rest = [
  change('s12/app/morphe/extension/shared/spoof/SpoofVideoStreamsPatch.smali', '.method public static getStreamingData(Ljava/lang/String;Ljava/lang/Object;)[B', m => swap(m,
    '    invoke-static {}, Lapp/morphe/extension/shared/Utils;->isNetworkConnected()Z\n', '    # Ours: waits for the internet when it is away for a moment.\n    invoke-static {}, Lapp/local/design/Internet;->isThereSoon()Z\n')),
  change('s12/app/morphe/extension/shared/Utils.smali', '.method public static showToast(Ljava/lang/String;I)V', m => swap(m, '    new-instance v0, Lapp/morphe/extension/shared/Utils$$ExternalSyntheticLambda15;\n', `    # Ours: messages about fetching videos are not shown, the app helps itself.
    invoke-static {p0}, Lapp/local/design/Messages;->hide(Ljava/lang/String;)Z

    move-result v0

    if-eqz v0, :ours_show

    return-void

    :ours_show
    new-instance v0, Lapp/morphe/extension/shared/Utils$$ExternalSyntheticLambda15;
`)),
];
rest.forEach(w => w());
