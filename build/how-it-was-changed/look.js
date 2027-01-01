// Gives the bottom bar softer glass (BarLook) and a clearly visible highlight: grey in dark, a light shade in white.
const fs=require('fs'),d='s15/app/morphe/extension/shared/ui/glass/liquid/',L='Lapp/morphe/extension/shared/ui/glass/liquid/';
const edit=(f,list)=>{let s=fs.readFileSync(d+f,'utf8').replace(/\r\n/g,'\n');for(const [a,b] of list){if(s.split(a).length!==2)throw Error(f+' not once: '+a.slice(0,70));s=s.replace(a,()=>b)}fs.writeFileSync(d+f,s)};
const shader=[['half(adaptiveTint * 0.35)','half(adaptiveTint * 0.90)'],['float bFill = mix(0.08, 0.05, localDark);','float bFill = mix(0.07, 0.14, isDark);'],['half3 bTint = mix(half3(1.0), half3(0.96, 0.97, 0.99), half(localDark));','half3 bTint = half3(half(isDark));']];
edit('LiquidGlassEngine.smali',shader);edit('LiquidGlassEngine$Shaders.smali',shader);
edit('LiquidGlassCapsule.smali',[['.field private final place:','.field final place:'],[`    invoke-virtual {p4, v0}, ${L}LiquidGlassEngine$Params;->setRadius(F)V\n\n    if-eqz p3, :cond_7`,`    invoke-virtual {p4, v0}, ${L}LiquidGlassEngine$Params;->setRadius(F)V\n\n    invoke-static {p0, p4, v10}, ${L}BarLook;->apply(${L}LiquidGlassCapsule;${L}LiquidGlassEngine$Params;F)V\n\n    if-eqz p3, :cond_7`]]);
console.log('look changed');
