// Small corrections in TabSlide.java: finish a waiting page change before a new touch, and redraw the bar safely.
const fs=require('fs'),f='D:/Android/youtube-microg/source/app/morphe/extension/shared/ui/glass/liquid/TabSlide.java';let s=fs.readFileSync(f,'utf8');
const one=(a,b)=>{if(s.split(a).length!==2)throw Error('not once: '+a.slice(0,60));s=s.replace(a,()=>b)};
one(`    /** The finger touches the bar: send the highlight to the tab under it at once. */
    static void press(LiquidGlassTabLens lens, View bar) {
`,`    /** The finger touches the bar: send the highlight to the tab under it at once. */
    static void press(LiquidGlassTabLens lens, View bar) {
        // A very quick second tap: first finish the page change of the first one.
        if (waiting) {
            HANDLER.removeCallbacks(OPEN);
            open();
        }
        HANDLER.removeCallbacks(GIVE_UP);
`);
one(`        } else if (next != null && next.getParent() != null) {
            ((View) next.getParent().getParent()).postInvalidateOnAnimation();
        }`,`        } else if (next != null) {
            redraw(next);
        }`);
one(`        if (tab.getParent() != null) ((View) tab.getParent().getParent()).invalidate();
    }`,`        redraw(tab);
    }

    /** Draws the bar around this tab again in the next frame. */
    private static void redraw(View tab) {
        ViewParent row = tab.getParent();
        if (row != null && row.getParent() instanceof View) ((View) row.getParent()).postInvalidateOnAnimation();
    }`);
one(`import android.view.ViewGroup;
`,`import android.view.ViewGroup;
import android.view.ViewParent;
`);
fs.writeFileSync(f,s);
