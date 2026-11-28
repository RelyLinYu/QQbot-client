const fs = require('fs');
const p = 'D:/dsh-build/guanji/app/src/main/java/top/aryun/botclient/ui/AppRoot.kt';
const lines = fs.readFileSync(p, 'utf8').split(/\r?\n/);
let depth = 0;
let inBlock = false;
const from = Number(process.argv[2] || 300);
const to = Number(process.argv[3] || 390);

lines.forEach((line, idx) => {
  let s = line.replace(/"(?:\\.|[^"\\])*"/g, '""');
  if (inBlock) {
    const end = s.indexOf('*/');
    if (end < 0) return;
    s = s.slice(end + 2);
    inBlock = false;
  }
  const bStart = s.indexOf('/*');
  if (bStart >= 0) {
    const bEnd = s.indexOf('*/', bStart);
    if (bEnd >= 0) s = s.slice(0, bStart) + s.slice(bEnd + 2);
    else { s = s.slice(0, bStart); inBlock = true; }
  }
  s = s.replace(/\/\/.*$/, '');
  let before = depth;
  for (const ch of s) {
    if (ch === '{') depth++;
    else if (ch === '}') depth--;
  }
  const n = idx + 1;
  if (n >= from && n <= to) {
    console.log(String(n).padStart(4), String(before).padStart(3), '->', String(depth).padStart(3), line.trim().slice(0, 60));
  }
});
