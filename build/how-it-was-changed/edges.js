// The glass bar copies the page again when the page's inner edges (padding) change, for example after leaving Shorts.
const fs=require('fs'),f='s15/app/morphe/extension/shared/ui/glass/GlassBackdrop.smali';let s=fs.readFileSync(f,'utf8').replace(/\r\n/g,'\n');
const m=s.match(/\.method public static liveStateHash\([\s\S]*?\.end method/)[0];
const r=/(invoke-virtual \{p0\}, Landroid\/view\/View;->getHeight\(\)I\s*move-result v0\s*add-int\/2addr v5, v0\n)/g;if((m.match(r)||[]).length!==1)throw Error('place');
const add=['getPaddingLeft','getPaddingTop','getPaddingRight','getPaddingBottom'].map(g=>`\n    mul-int/lit8 v5, v5, 0x1f\n\n    invoke-virtual {p0}, Landroid/view/View;->${g}()I\n\n    move-result v0\n\n    add-int/2addr v5, v0\n`).join('');
s=s.replace(m,()=>m.replace(r,(x)=>x+add));fs.writeFileSync(f,s);console.log('edges added');
