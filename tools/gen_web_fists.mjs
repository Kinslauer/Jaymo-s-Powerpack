// Draws the webbed fists' wrap: src/main/resources/assets/jaymospowers/textures/entity/web_fists_<0-3>.png (64x32).
// Top half: the matted web (solid). Bottom half: the loose strands over it (see-through between).
// Run from the repo's root: node tools/gen_web_fists.mjs
import fs from 'node:fs';
import zlib from 'node:zlib';

const W = 64, H = 32, FRAMES = 4;
const DIR = 'src/main/resources/assets/jaymospowers/textures/entity/';
const hash = (x, y, s) => {
	let n = Math.imul(x * 374761393 + y * 668265263 + s * 974711, 1274126177);
	n = Math.imul(n ^ (n >>> 13), 1274126177);
	return ((n ^ (n >>> 16)) >>> 0) / 4294967296;
};
const chunk = (type, data) => {
	const body = Buffer.concat([Buffer.from(type), data]), out = Buffer.alloc(body.length + 8);
	out.writeUInt32BE(data.length, 0);
	body.copy(out, 4);
	out.writeUInt32BE(zlib.crc32(body) >>> 0, body.length + 4);
	return out;
};
for (let f = 0; f < FRAMES; f++) {
	const rows = Buffer.alloc((W * 4 + 1) * H);
	for (let y = 0; y < H; y++) {
		for (let x = 0; x < W; x++) {
			const at = y * (W * 4 + 1) + 1 + x * 4;
			let v, a = 255;
			if (y < 16) {
				// matted: pale blotches, a darker seam where a strand crosses, a glint running along it frame by frame
				v = 192 + hash(x, y, 1) * 30 + hash(x >> 1, y >> 1, 2) * 18;
				if ((x * 2 + y * 3) % 11 === 0 || (x * 3 - y * 2 + 64) % 13 === 0) v -= 38;
				if ((x + y + f * 2) % 8 === 0) v += 14;
			} else {
				// loose strands, shifting along frame by frame
				const on = (x + (y - 16) * 2 + f) % 7 === 0 || (x * 2 - (y - 16) * 3 + f * 2 + 192) % 11 === 0;
				v = 222 + hash(x, y, 3) * 28;
				a = on ? 255 : 0;
			}
			v = Math.max(120, Math.min(250, Math.round(v)));
			rows.set([v, v, v + 4, a], at);
		}
	}
	const head = Buffer.alloc(13);
	head.writeUInt32BE(W, 0);
	head.writeUInt32BE(H, 4);
	head[8] = 8;
	head[9] = 6;
	fs.writeFileSync(`${DIR}web_fists_${f}.png`, Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
		chunk('IHDR', head), chunk('IDAT', zlib.deflateSync(rows)), chunk('IEND', Buffer.alloc(0))]));
}
