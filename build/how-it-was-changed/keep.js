// Two more hooks: the first start tells our code instead of showing a window, and our code may see the pass. Run once, after frost.js.
const fs = require('fs');
// Replaces one piece of code; stops if it is not there exactly once.
function swap(file, from, to) { let t = fs.readFileSync(file, 'utf8').replace(/\r\n/g, '\n'); const n = t.split(from).length - 1; if (n !== 1) throw new Error(file + ': found ' + n + ' times'); fs.writeFileSync(file, t.replace(from, () => to)); console.log('ok', file.split('/').pop()); }
swap('s12/app/morphe/extension/shared/spoof/MicroGStreamSpoofingPatch.smali', '.field private static volatile currentToken:[B', '.field public static volatile currentToken:[B');
swap('s15/app/morphe/extension/shared/patches/InitializationPatch.smali', 'BooleanSetting;->save(Ljava/lang/Object;)V\n\n    return-void', 'BooleanSetting;->save(Ljava/lang/Object;)V\n\n    invoke-static {}, Lapp/local/design/KeepPlaying;->firstSettingsArrived()V\n\n    return-void');
