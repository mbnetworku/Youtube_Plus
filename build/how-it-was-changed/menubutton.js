// "Hold a video to open its menu": only the button within 48 dp of the edge is the three-dot button.
// The app took the first button in the last fifth of the card, which is "save" on cards with action buttons.
const fs=require('fs'),f='s12/app/morphe/extension/youtube/patches/FeedVideoActionsPatch.smali';let s=fs.readFileSync(f,'utf8').replace(/\r\n/g,'\n');
const dp='    const/16 v6, 0x30\n\n    invoke-static {p0, v6}, Lapp/morphe/extension/youtube/patches/FeedVideoActionsPatch;->dp(Landroid/view/View;I)I\n\n    move-result v6\n\n    int-to-float v6, v6\n\n';
const swap=(from,to)=>{const n=s.replace(from,()=>to);if(n===s)throw Error('place not found '+from);s=n;};
swap(/    const v6, 0x3f4ccccd    # 0\.8f\n\s*(?:\.line \d+\n\s*)?mul-float\/2addr v5, v6\n/,dp+'    sub-float/2addr v5, v6\n');
swap(/    const v6, 0x3e4ccccc    # 0\.19999999f\n\s*(?:\.line \d+\n\s*)?mul-float\/2addr v5, v6\n/,dp+'    move v5, v6\n');
fs.writeFileSync(f,s);console.log('menu button rule changed');
