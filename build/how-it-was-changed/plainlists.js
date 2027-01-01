// The card code asks our PlainLists class first: under a video and on pages with a back arrow the rows stay plain.
const fs=require('fs'),f='s12/app/morphe/extension/youtube/patches/FeedCardLayoutPatch.smali';let s=fs.readFileSync('FeedCardLayoutPatch.clean.smali','utf8').replace(/\r\n/g,'\n');
const a=s.indexOf('.method public static setFeedCardLayout([B)[B'),b=s.indexOf('.end method',a);let m=s.slice(a,b);
if(!/:cond_5\s+(?::goto_\d+\s+)?return-object p0/.test(m))throw Error('cond_5 is not the unchanged return');
const n=m.replace(/(FeedCardLayout;->cards:Z\n\s*if-eqz v1, :cond_0\n)/,(x)=>x+'\n    invoke-static {}, Lapp/local/design/PlainLists;->here()Z\n\n    move-result v1\n\n    if-nez v1, :cond_5\n');
if(n===m)throw Error('place not found');fs.writeFileSync(f,s.slice(0,a)+n+s.slice(b));console.log('plain rows rule connected');
