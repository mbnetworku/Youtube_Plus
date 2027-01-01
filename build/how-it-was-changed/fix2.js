// Hides the grey touch effect of the bar's buttons while the liquid glass style is on.
const fs=require('fs');let f='D:/Android/youtube-microg/source/app/morphe/extension/shared/ui/glass/liquid/TabSlide.java',s=fs.readFileSync(f,'utf8');
const one=(a,b)=>{if(s.split(a).length!==2)throw Error('not once: '+a.slice(0,60));s=s.replace(a,()=>b)};
one('final class TabSlide {','public final class TabSlide {');
one(`    /** The finger touches the bar: send`,`    /** The colour of a button's grey touch effect: invisible with liquid glass, because the moving glass shows the touch. */
    public static int touchColor(int color) {
        return LiquidGlass.isActive() ? 0 : color;
    }

    /** The finger touches the bar: send`);
fs.writeFileSync(f,s);
f='s12/app/morphe/extension/shared/ui/glass/GlassCapsuleDrawable$ButtonRipple.smali';s=fs.readFileSync(f,'utf8').replace(/\r\n/g,'\n');
const re=/(ThemeColorPatch;->getThemedColor\(I\)I(?:\s*\.line \d+)?\s*move-result (\w+)\n)/g;if((s.match(re)||[]).length!==1)throw Error('colour place');
s=s.replace(re,(m,a,r)=>a+`\n    invoke-static {${r}}, Lapp/morphe/extension/shared/ui/glass/liquid/TabSlide;->touchColor(I)I\n\n    move-result ${r}\n`);fs.writeFileSync(f,s);console.log('ok');
