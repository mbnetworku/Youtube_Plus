// Connects TabSlide with the app's own glass bar code (s15). Stops if any place is not found exactly once.
const fs=require('fs'),d='s15/app/morphe/extension/shared/ui/glass/liquid/',L='Lapp/morphe/extension/shared/ui/glass/liquid/',T=L+'TabSlide;->';
const edit=(f,fn)=>{let s=fs.readFileSync(d+f,'utf8').replace(/\r\n/g,'\n');const one=(re,by)=>{const n=(s.match(new RegExp(re.source,'g'))||[]).length;if(n!==1)throw Error(f+': '+n+' matches for '+re.source.slice(0,90));s=s.replace(re,by)};fn(one);fs.writeFileSync(d+f,s)};
const open=(one,names)=>names.forEach(n=>one(new RegExp('\\.field private (final )?'+n+':'),(m,f)=>'.field '+(f||'')+n+':'));
const G='(?:\\s*\\.line \\d+)?\\s*';
edit('LiquidGlassBubble.smali',one=>open(one,['placed','left','right','leftSpeed','rightSpeed','lastStep']));
edit('LiquidGlassTabLens.smali',one=>{
  open(one,['glass','pressed','dragging','lensPlaced','touchX','lensLeft','lensRight','leftSpeed','rightSpeed','lift']);
  one(/(iput v1, p0, [^\n]*;->downY:F\n)/,(m)=>m+`\n    invoke-static {p0, p1}, ${T}press(${L}LiquidGlassTabLens;Landroid/view/View;)V\n`);
  one(new RegExp('(\\.method private endTouch\\(\\)V\\n\\s*\\.locals \\d+\\n)'),(m)=>m+`\n    invoke-static {p0}, ${T}touchEnded(${L}LiquidGlassTabLens;)V\n`);
  one(new RegExp('new-instance v0, [^\\n]*ExternalSyntheticLambda0;'+G+'invoke-direct \\{v0, p1\\}, [^\\n]*ExternalSyntheticLambda0;-><init>\\(Landroid/view/View;\\)V'+G+'invoke-virtual \\{p1, v0\\}, Landroid/view/View;->post\\(Ljava/lang/Runnable;\\)Z'),()=>`invoke-static {p0, p1}, ${T}drop(${L}LiquidGlassTabLens;Landroid/view/View;)V`);
  one(new RegExp('(:cond_e\\n)('+G+'invoke-direct \\{p0\\}, [^\\n]*->endTouch\\(\\)V\\s*return-object p2)'),(m,a,b)=>a+`    invoke-static {p0, p2}, ${T}tap(${L}LiquidGlassTabLens;Landroid/view/MotionEvent;)Landroid/view/MotionEvent;\n\n    move-result-object p2\n`+b);
  one(/(const v1, 0x3df5c28f[^\n]*\n(?:(?!invoke-direct)[^\n]*\n)*?\s*iput-wide v1, p0, [^\n]*->lastStep:J\n)/,(m)=>m+`\n    invoke-static {p0}, ${T}lift(${L}LiquidGlassTabLens;)V\n`);
});
edit('LiquidGlassCapsule.smali',one=>{
  open(one,['bubble']);
  one(/(GlassCapsuleDrawable\$Host;->getSelectedTabView\(\)Landroid\/view\/View;\s*move-result-object v0\n)/,(m)=>m+`\n    invoke-static {v0}, ${T}target(Landroid/view/View;)Landroid/view/View;\n\n    move-result-object v0\n`);
  one(/(\s*invoke-virtual \{p2, v0, v2, v1, p3\}, [^\n]*LiquidGlassBubble;->move\(Landroid\/graphics\/RectF;FFF\)Z\s*move-result p2\n)/,(m)=>`\n    invoke-static {v0}, ${T}aim(Landroid/graphics/RectF;)V\n`+m+`\n    iget-object v0, p0, ${L}LiquidGlassCapsule;->bubble:${L}LiquidGlassBubble;\n\n    invoke-static {v0}, ${T}moved(${L}LiquidGlassBubble;)V\n`);
});
console.log('bar connected');
