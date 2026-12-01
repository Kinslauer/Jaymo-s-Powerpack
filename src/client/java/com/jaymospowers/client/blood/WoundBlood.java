package com.jaymospowers.client.blood;

import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.core.wounds.CutDepth;
import com.jaymospowers.core.wounds.WoundMarks;
import java.util.List;
import java.util.Random;
import org.jspecify.annotations.Nullable;

/**
 * Andy, after Visceral's blood ("runs down from the wound"): a body's blood starts at its wounds and runs down it, instead
 * of lying in one fixed pattern whoever was cut where. From a body's {@link WoundMarks} (a corpse's
 * {@link WoundMarks#CORPSE_MARKS}), this works out an order for every pixel of a humanoid skin (64 by 64, the player's
 * layout, the same rectangles {@code WoundMarksLayer} paints its marks in): high around each bleeding wound, spreading a
 * little sideways and less upward, and along a few runs that trickle down from it, wandering a pixel now and then, over
 * the edge of the part and on down the one below (the head onto the chest, the trunk onto the legs on that side). The
 * blood coat ({@code ArmourGrimeTextures}) paints a pixel once its order passes the coat's threshold, so a little blood
 * shows only round the wound and the runs lengthen as the body bleeds more. Blood that isn't the body's own (splashed
 * from a foe) still shows as the old spatter pattern, fainter ({@link #SPATTER}).
 * <p>
 * Bruises and scorches don't bleed, nor do seared cuts; a body with no bleeding wound keeps the old pattern whole.
 */
public final class WoundBlood {
	/** The skin's size in skin pixels: the field's grid. */
	static final int SIZE = 64;
	/** How far round a wound its soak reaches, as a share of the smaller side of its face (at full strength). */
	static final float SOAK = 0.55F;
	/** The soak spreads this much less far upward than sideways, and this much further downward. */
	static final float UP_STRETCH = 2.2F, DOWN_STRETCH = 0.6F;
	/** A run starts at this order and loses this share of it by its end; it goes this many faces' heights at full strength. */
	static final float RUN_START = 0.95F, RUN_FADE = 0.55F, RUN_LENGTH = 1.3F;
	/** A run's thin side trickle beside it, this strong a share of the run. */
	static final float TRICKLE = 0.6F;
	/** With wounds to run from, the old pattern (blood splashed on from outside) shows at this share of its order. */
	public static final float SPATTER = 0.55F;

	/** Each pixel's order (0 none, up to 1), row by row, and a short key for it (the marks that made it). */
	private final float[] order;
	private final String key;

	private WoundBlood(float[] order, String key) {
		this.order = order;
		this.key = key;
	}

	public String key() {
		return this.key;
	}

	/** The order at pixel {@code (x, y)} of a {@code w} by {@code h} picture of the skin (at any size, square). */
	public float at(int x, int y, int w, int h) {
		int sx = x * SIZE / w, sy = y * SIZE / h;
		return sx < 0 || sy < 0 || sx >= SIZE || sy >= SIZE ? 0.0F : this.order[sy * SIZE + sx];
	}

	/** {@link #at(int, int, int, int)} for a pixel packed as {@code y * w + x}. */
	public float at(int packed, int w, int h) {
		return this.at(packed % w, packed / w, w, h);
	}

	/** A speckle for pixel (x, y), 0 to 1, the same every time: the soak's grain where the old pattern has none. */
	public static float grain(int x, int y) {
		int n = x * 374761393 + y * 668265263;
		n = (n ^ n >>> 13) * 1274126177;
		return ((n ^ n >>> 16) & 0xFF) / 255.0F;
	}

	/** Fields worked out lately, by the marks that made them: a body is drawn every frame, its wounds seldom change. */
	private static final java.util.Map<String, WoundBlood> CACHE = new java.util.LinkedHashMap<>(64, 0.75F, true) {
		@Override
		protected boolean removeEldestEntry(java.util.Map.Entry<String, WoundBlood> eldest) {
			return this.size() > 128;
		}
	};
	/** Stands in the cache for marks none of which bleed. */
	private static final WoundBlood NONE = new WoundBlood(new float[0], "");

	/** The field for a body with these marks, or null if none of them bleeds (the coat keeps the old pattern). */
	public static @Nullable WoundBlood of(List<WoundMarks.Mark> marks) {
		if (marks.isEmpty()) {
			return null;
		}
		StringBuilder key = new StringBuilder();
		for (WoundMarks.Mark mark : marks) {
			if (strength(mark) > 0.0F && face(mark.part(), mark.side()) != null) {
				key.append(Long.toHexString(mark.shape())).append(',');
			}
		}
		if (key.isEmpty()) {
			return null;
		}
		String id = Integer.toHexString(key.toString().hashCode());
		WoundBlood made;
		synchronized (CACHE) {
			made = CACHE.get(id);
		}
		if (made == null) {
			made = make(marks, id);
			synchronized (CACHE) {
				CACHE.put(id, made);
			}
		}
		return made == NONE ? null : made;
	}

	private static WoundBlood make(List<WoundMarks.Mark> marks, String id) {
		float[] order = null;
		for (WoundMarks.Mark mark : marks) {
			float strength = strength(mark);
			if (strength <= 0.0F) {
				continue;
			}
			int[] face = face(mark.part(), mark.side());
			if (face == null) {
				continue;
			}
			if (order == null) {
				order = new float[SIZE * SIZE];
			}
			bleed(order, mark, face, strength);
		}
		return order == null ? NONE : new WoundBlood(order, id);
	}

	/** How much a mark bleeds (0 for not at all): by its kind and how deep it went. */
	static float strength(WoundMarks.Mark mark) {
		if (mark.isSeared()) {
			return 0.0F;
		}
		float base = switch (mark.kind()) {
			case CUT -> 0.8F;
			case CLAW, STAB -> 0.75F;
			case HOLE -> mark.exit() ? 0.95F : 0.85F;
			case BLAST -> 0.5F;
			default -> 0.0F;
		};
		if (base == 0.0F) {
			return 0.0F;
		}
		return Math.min(1.0F, base + switch (mark.depth()) {
			case CutDepth.DEEP -> 0.2F;
			case CutDepth.NORMAL -> 0.05F;
			default -> -0.15F;
		});
	}

	private static void bleed(float[] order, WoundMarks.Mark mark, int[] face, float strength) {
		Random random = new Random(mark.seed() * 31L + mark.shape());
		float cx = face[0] + face[2] * mark.across(), cy = face[1] + face[3] * mark.down();
		// the soak round the wound: wider than tall, more below than above
		float reach = Math.max(1.5F, Math.min(face[2], face[3]) * SOAK * (0.6F + 0.4F * strength));
		for (int y = face[1]; y < face[1] + face[3]; y++) {
			for (int x = face[0]; x < face[0] + face[2]; x++) {
				float dx = x + 0.5F - cx, dy = y + 0.5F - cy;
				float ey = dy < 0.0F ? dy * UP_STRETCH : dy * DOWN_STRETCH;
				float d = (float) Math.sqrt(dx * dx + ey * ey);
				put(order, x, y, strength * (1.0F - d / reach));
			}
		}
		// the runs: one to three, from the wound's lower edge, down the part and on down the one below
		int runs = 1 + (strength > 0.7F ? 1 : 0) + random.nextInt(2);
		for (int k = 0; k < runs; k++) {
			float start = cx + (random.nextFloat() - 0.5F) * Math.min(3.0F, face[2] * 0.5F);
			float length = face[3] * RUN_LENGTH * strength * (0.6F + random.nextFloat() * 0.6F);
			run(order, mark.part(), mark.side(), face, start, (int) cy, length, strength, random);
		}
	}

	/** One run down a face from column {@code x}, row {@code y}, going {@code length} pixels, on down the face below. */
	private static void run(float[] order, BodyPart part, int side, int[] face, float x, int y, float length, float strength,
		Random random) {
		float went = 0.0F;
		int col = Math.round(x - 0.5F);
		BodyPart on = part;
		int[] f = face;
		while (went < length) {
			col = Math.max(f[0], Math.min(f[0] + f[2] - 1, col));
			float v = strength * RUN_START * (1.0F - RUN_FADE * went / length);
			put(order, col, y, v);
			if (random.nextFloat() < 0.3F) {
				// a thin trickle beside it now and then
				put(order, col + (random.nextBoolean() ? 1 : -1), y, v * TRICKLE);
			}
			if (random.nextFloat() < 0.18F) {
				// blood finds its own way down: a step aside
				col += random.nextBoolean() ? 1 : -1;
			}
			went++;
			y++;
			if (y >= f[1] + f[3]) {
				// over the edge: on down the part below, at the same place across, or it drips off
				float across = (col - f[0] + 0.5F) / f[2];
				Below below = below(on, side, across);
				if (below == null) {
					return;
				}
				int[] next = face(below.part(), side);
				if (next == null) {
					return;
				}
				on = below.part();
				f = next;
				col = f[0] + Math.min(f[2] - 1, (int) (below.across() * f[2]));
				y = f[1];
			}
		}
	}

	private static void put(float[] order, int x, int y, float v) {
		if (x < 0 || y < 0 || x >= SIZE || y >= SIZE || v <= 0.0F) {
			return;
		}
		int i = y * SIZE + x;
		order[i] = Math.max(order[i], Math.min(1.0F, v));
	}

	record Below(BodyPart part, float across) {
	}

	/**
	 * Where a run leaving the bottom of {@code part}'s {@code side} face at {@code across} (0 to 1 along the face as the skin
	 * lays it out) carries on, or null if it drips off (arms and legs). On the front, the left of the picture is the body's
	 * right; on the back, its left.
	 */
	static @Nullable Below below(BodyPart part, int side, float across) {
		return switch (part) {
			// the neck: onto the middle of the trunk's same side
			case HEAD -> new Below(BodyPart.BODY, 0.25F + across * 0.5F);
			case BODY -> switch (side) {
				case WoundMarks.FRONT -> across < 0.5F ? new Below(BodyPart.RIGHT_LEG, across * 2.0F) : new Below(BodyPart.LEFT_LEG, across * 2.0F - 1.0F);
				case WoundMarks.BACK -> across < 0.5F ? new Below(BodyPart.LEFT_LEG, across * 2.0F) : new Below(BodyPart.RIGHT_LEG, across * 2.0F - 1.0F);
				case WoundMarks.RIGHT -> new Below(BodyPart.RIGHT_LEG, across);
				default -> new Below(BodyPart.LEFT_LEG, across);
			};
			default -> null;
		};
	}

	/**
	 * A part's face in the 64 by 64 player's layout: x, y, width, height (skin pixels). The same rectangles as
	 * {@code WoundMarksLayer.Painter#rect} for a square skin. Null for a part with no face of its own.
	 */
	static int @Nullable [] face(BodyPart part, int side) {
		int x, y, wide, deep, tall;
		switch (part) {
			case HEAD -> {
				x = 0; y = 0; wide = 8; deep = 8; tall = 8;
			}
			case BODY -> {
				x = 16; y = 16; wide = 8; deep = 4; tall = 12;
			}
			case RIGHT_ARM -> {
				x = 40; y = 16; wide = 4; deep = 4; tall = 12;
			}
			case LEFT_ARM -> {
				x = 32; y = 48; wide = 4; deep = 4; tall = 12;
			}
			case RIGHT_LEG, RIGHT_FOOT -> {
				x = 0; y = 16; wide = 4; deep = 4; tall = 12;
			}
			case LEFT_LEG, LEFT_FOOT -> {
				x = 16; y = 48; wide = 4; deep = 4; tall = 12;
			}
			default -> {
				return null;
			}
		}
		int top = y + deep;
		int[] r = switch (side) {
			case WoundMarks.RIGHT -> new int[] {x, top, deep, tall};
			case WoundMarks.LEFT -> new int[] {x + deep + wide, top, deep, tall};
			case WoundMarks.BACK -> new int[] {x + deep + wide + deep, top, wide, tall};
			default -> new int[] {x + deep, top, wide, tall};
		};
		if (part == BodyPart.LEFT_FOOT || part == BodyPart.RIGHT_FOOT) {
			r[1] += tall * 2 / 3;
			r[3] = tall - tall * 2 / 3;
		}
		return r;
	}
}
