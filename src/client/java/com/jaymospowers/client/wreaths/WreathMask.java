package com.jaymospowers.client.wreaths;

import com.jaymospowers.wreaths.SigilWreath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.util.Mth;

/** The mask of a wreath's suit ({@code WreathSuit#masked}), one to each of the nine: drawn in from the brow down as the suit closes, all of it light. */
final class WreathMask {
	/** Each mask from in front: two rows over the head, and then the face's eight. 1 to 4 are the wreath's tones, dark to white; the white is the eyes. */
	private static final String[][] FACES = {
		// (resolve: a brow of leaves)
		{"...33...", "2..32..2", "22.33.22", "12233221", ".122221.", "14422441", ".121121.", "..1..1..", "........", "........"},
		// (hope: a drop falling between the eyes)
		{"...33...", "...33...", "..3223..", ".322223.", "32222223", "24411442", ".221122.", "..1111..", "...11...", "........"},
		// (wrath: horns, and a jaw of flame)
		{"3......3", "3......3", "23....32", "12233221", "11222211", "14411441", "12211221", "21.11.12", "2.1221.2", "..2..2.."},
		// (dread: nothing left of the face but eyes)
		{"........", "2.2..2.2", "12222221", "11222211", "12111121", "14411441", "11111111", "13131313", "31313131", ".111111."},
		// (avarice: tusks and a heavy brow)
		{"........", "2......2", "33222233", "13333331", "11222211", "14411441", "12222221", "3.1111.3", "3......3", "33....33"},
		// (mercy: a veil)
		{"...3....", "..3.....", "..33333.", ".3222223", "32222223", "24422442", "12222221", "12222221", "11222211", ".112211."},
		// (devotion: a crystal opened over the brow)
		{"...3....", "...33...", ".3.33.3.", ".332233.", "..3223..", "34422443", "32211223", ".3....3.", "........", "........"},
		// (eclipse: half of it is gone)
		{"........", "..3333..", ".3222...", "3222....", "322.....", "244..44.", "322.....", "3222....", ".3222...", "..3333.."},
		// (dawn: rays, and an open face)
		{"3..33..3", ".3.33.3.", "33333333", "2.3223.2", "2......2", "24....42", "2......2", "2......2", ".2....2.", "........"},
	};
	/** How far back along the head it goes by row of the face (pixels), as a band. */
	private static final int[] BACK = {2, 4, 5, 4, 3, 2, 1, 0};
	/** When it starts to come, and how long each row takes (seconds into the suit's forming). */
	private static final float FROM = 1.5F, ROW = 0.07F, IN = 0.2F;

	private WreathMask() {
	}

	/** Drawn at the head's own pivot, {@code over} pixels out from the skin. */
	static void draw(VertexConsumer to, PoseStack.Pose pose, SigilWreath wreath, float clock, float time, float over) {
		int[] tones = WreathSuitMesh.tones(wreath);
		String[] rows = FACES[wreath.ordinal()];
		float grow = (4.0F + over) / 4.0F, z = 4.0F + over;
		for (int row = 0; row < rows.length; row++) {
			float in = (clock - FROM - row * ROW) / IN;
			if (in <= 0.0F) {
				break;
			}
			float hot = Mth.clamp(1.6F - in * 0.6F, 0.0F, 1.0F), size = Mth.clamp(in, 0.0F, 1.0F) * 0.5F, y = 4.0F + (5.5F - row) * grow;
			for (int column = 0; column < 8; column++) {
				int tone = rows[row].charAt(column) - '1';
				if (tone < 0) {
					continue;
				}
				float x = (column - 3.5F) * grow, half = size * grow;
				int color = WreathLayer.mix(tones[tone], tones[3], Math.max(hot, tone == 3 ? 1.0F : 0.12F + 0.12F * Mth.sin(time * 2.5F + row * 0.7F)));
				quad(to, pose, color, new float[] {x - half, y - half, z, x + half, y - half, z, x + half, y + half, z, x - half, y + half, z}, 0.0F, 1.0F);
				if (row < 2) {
					// (over the head it's seen from behind too)
					quad(to, pose, color, new float[] {x + half, y - half, z, x - half, y - half, z, x - half, y + half, z, x + half, y + half, z}, 0.0F, -1.0F);
				}
			}
			if (row < 2) {
				continue;
			}
			for (int side = -1; side <= 1; side += 2) {
				int edge = rows[row].charAt(side < 0 ? 0 : 7) - '1';
				for (int back = 0; back < BACK[row - 2] && edge >= 0; back++) {
					float x = side * z, d = (3.5F - back) * grow, half = size * grow;
					int color = WreathLayer.mix(tones[back == BACK[row - 2] - 1 ? 0 : Math.min(edge, 1)], tones[3], hot);
					quad(to, pose, color, new float[] {x, y - half, d + side * half, x, y - half, d - side * half, x, y + half, d - side * half, x, y + half, d + side * half}, side, 0.0F);
				}
			}
		}
	}

	private static void quad(VertexConsumer to, PoseStack.Pose pose, int color, float[] at, float nx, float nz) {
		for (int i = 0; i < 12; i += 3) {
			WreathLayer.vertex(to, pose, at[i], at[i + 1], at[i + 2], color, nx, 0.0F, nz);
		}
	}
}
