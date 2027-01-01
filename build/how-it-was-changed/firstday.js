// Writes the two blocks of switches as text files next to our source code. build2.sh packs them into the app.
const fs = require('fs'), dir = 'D:/Android/youtube-microg/source/assets/first_day/'; fs.mkdirSync(dir, { recursive: true });
const x = fs.readFileSync('first/youtube_first.xml', 'utf8');
for (const k of ['cold_config_group', 'hot_config_group']) { const v = x.match(new RegExp(k + '">([\\s\\S]*?)</string>'))[1].replace(/&#10;/g, '\n').replace(/\n +/g, '\n').replace(/\n+$/, '\n'); if (/&|</.test(v)) throw new Error('other marks inside ' + k);
  fs.writeFileSync(dir + k, v); console.log(k, v.length, JSON.stringify(v.slice(70, 90)), JSON.stringify(v.slice(-12)), Buffer.from(v.replace(/\s/g, ''), 'base64').length, 'bytes'); }
