// Runs hair.js in a fake window and writes the hair models as Java: everything in ZFighterHairStyles from STYLES to the constructor.
// One method per model: all of them in one array initializer is over the 64 KB a Java method may be ("code too large").
const fs = require('fs');
const window = {}; const console2 = {log() {}};
new Function('window', 'console', fs.readFileSync('hair.js', 'utf8'))(window, console2);
const f = v => { const s = (Math.round(v * 10000) / 10000).toString(); return (s.includes('.') ? s : s + '.0') + 'F'; };
const method = spec => spec.name[0].toLowerCase() + spec.name.slice(1).replace(' ', '');
let out = '\tstatic final Style[] STYLES = {\n';
for (let i = 0; i < window.SPECS.length; i += 3) {
  out += '\t\t' + window.SPECS.slice(i, i + 3).map(s => method(s) + '()').join(', ') + (i + 3 < window.SPECS.length ? ',\n' : '\n\t};\n');
}
for (const spec of window.SPECS) {
  out += `\n\tprivate static Style ${method(spec)}() {\n\t\treturn new Style(new float[][] {\n`;
  out += spec.cap.map(b => '\t\t\t{' + [b[0], b[1], b[2], b[3], b[4], b[5], b[6] || 0].map(f).join(', ') + '}').join(',\n') + '\n\t\t}, new float[][] {\n';
  out += spec.locks.map(l => '\t\t\t{' + [...l.p, ...l.r, ...l.seg.flat()].map(f).join(', ') + '}').join(',\n') + '\n\t\t});\n\t}\n';
}
fs.writeFileSync('styles.java.txt', out);
console.log(window.SPECS.map(s => s.name + ' ' + s.locks.length + ' locks ' + s.locks.reduce((a, l) => a + l.seg.length, 0) + ' segs').join('\n'));
