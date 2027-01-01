package com.jaymoskingdoms.client;

import com.jaymoskingdoms.KarmaMarks;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.player.skills.Sparks;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

/**
 * Andy: "there should be a sparking crystal like symbol in the middle of the hotbar that illuminates when you have one held",
 * then "The icon should replace the xp number ... that clearly splits your hotbar down the middle. The center icon should
 * stay grey and dormant until some new sort of ultimate ability is unlocked", and "Make it resemble an amethyst shard
 * instead with no box in background". His picks (2026-12-06): on the hotbar's top edge, centred; the XP level number
 * hidden; a shard ({@link #SHARD}) grey and dormant, amethyst and softly glowing while a spark is held ({@link Sparks#held}),
 * and blazing pale violet once an ultimate is unlocked ({@link #ultimate}). The glow hugs the shard's outline: no box.
 * <p>
 * Andy: "it should slowly shift to dark red with your alignment". The darker your karma's marks ({@link KarmaMarks}:
 * blood and malice against light, the coarse stages every client already sees on your face), the further the shard's
 * colours drift to a dark red ({@link #RED}), eased over a few seconds ({@link #DRIFT}). A corrupted power (Powers' Fate,
 * {@link PowersCompat#corrupted}) turns it void purple ({@link #CORRUPT}, still reddened by the karma) with its outline in
 * negative (Andy: "i dont like the negative colors though, maybe a negative outline and a purple theme instead").
 */
public final class SparkCrystalHud {
	/**
	 * The shard, top row first, its bottom sitting on the hotbar's top edge: a tall crystal leaning right with a small one at
	 * its foot. O outline, D dark facet, M middle, L light, H highlight, '.' nothing.
	 */
	private static final String[] SHARD = {
		"......OO...",
		".....OHLO..",
		".....OHMO..",
		"....OHLMDO.",
		"....OHLMDO.",
		"...OHLMMDO.",
		"...OHLMDDO.",
		"OO.OHLMDDO.",
		"OHOOLMMDO..",
		"OLMOLMMDO..",
		".OMOLMDDO..",
		".OMDOMDO...",
		"..ODOMDO...",
		"..OOODO....",
		"....OO....."};
	private static final String KEYS = "ODMLH";
	/** The colours of {@link #KEYS}: dormant, spark held, ultimate unlocked. */
	private static final int[][] LOOKS = {
		{0xFF2A2830, 0xFF4A4852, 0xFF6A6874, 0xFF8C8A96, 0xFFB4B2BC},
		{0xFF3A1E5A, 0xFF6A3AA8, 0xFF9A5CE0, 0xFFC890F8, 0xFFF0DCFF},
		{0xFF5A2A78, 0xFFA050E8, 0xFFD08CFF, 0xFFF0C8FF, 0xFFFFFFFF}};
	/** The glow round a lit shard (RGB): amethyst for a spark, near white for an ultimate. */
	private static final int[] GLOW = {0, 0xC88CFF, 0xF0D2FF};
	/** A corrupted shard's colours of {@link #KEYS} (its outline is the negative of the uncorrupted one instead), and its glow. */
	private static final int[][] CORRUPT = {
		{0, 0xFF24122E, 0xFF3A1E4A, 0xFF54306A, 0xFF74508C},
		{0, 0xFF3C0E5C, 0xFF6A1CA0, 0xFF9E3CD8, 0xFFD8A0FF},
		{0, 0xFF5A1488, 0xFF8E2CD0, 0xFFC070FF, 0xFFF4DCFF}};
	private static final int[] CORRUPT_GLOW = {0, 0x9E3CD8, 0xD8A0FF};
	/** The shard wholly dark (the colours of {@link #KEYS}, and its glow): a dark red; a dormant shard's is this, dimmed. */
	private static final int[] RED = {0xFF24060A, 0xFF520C14, 0xFF7E1820, 0xFFA82C34, 0xFFD45C5C};
	private static final int RED_GLOW = 0xC02030;
	/** How much of the way to the karma's darkness the shown darkness moves each frame (a few seconds to settle). */
	static final float DRIFT = 0.01F;
	/** The darkness shown now (0 to 1), easing toward the karma's. */
	private static float dark = -1.0F;

	private SparkCrystalHud() {
	}

	public static void register() {
		// (not calling the old element: the level number is gone, Andy's pick)
		HudElementRegistry.replaceElement(VanillaHudElements.EXPERIENCE_LEVEL, old -> SparkCrystalHud::draw);
	}

	/**
	 * Whether {@code player} has an ultimate unlocked: the shard's full blaze. Andy: "until some new sort of ultimate
	 * ability is unlocked". No such ultimate exists in Kingdoms yet, so this is never true; whatever unlocks it answers here.
	 */
	static boolean ultimate(Player player) {
		return false;
	}

	/**
	 * How dark {@code player}'s karma shows (0 to 1): the stages of blood and malice (0 to 3 each) less the light's,
	 * the darkest at four stages of dark beyond the light.
	 */
	static float darkness(Player player) {
		int dark = KarmaMarks.stage(player, KarmaMarks.BLOOD) + KarmaMarks.stage(player, KarmaMarks.MALICE) - KarmaMarks.stage(player, KarmaMarks.LIGHT);
		return Mth.clamp(dark / 4.0F, 0.0F, 1.0F);
	}

	/** {@code argb} toward dark red by {@code t}. */
	private static int shade(int argb, int red, float t) {
		return ARGB.srgbLerp(t, argb, red);
	}

	private static int negative(int argb) {
		return ARGB.color(ARGB.alpha(argb), 255 - ARGB.red(argb), 255 - ARGB.green(argb), 255 - ARGB.blue(argb));
	}

	private static boolean solid(int x, int y) {
		return y >= 0 && y < SHARD.length && x >= 0 && x < SHARD[y].length() && SHARD[y].charAt(x) != '.';
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer self = minecraft.player;
		if (self == null || self.isSpectator()) {
			return;
		}
		int look = ultimate(self) ? 2 : Sparks.held(self) ? 1 : 0;
		float want = darkness(self);
		dark = dark < 0.0F ? want : dark + (want - dark) * DRIFT;
		boolean corrupted = PowersCompat.corrupted(self);
		int[] c = new int[KEYS.length()];
		for (int i = 0; i < c.length; i++) {
			// (a dormant shard goes a dull, dim red)
			int red = look == 0 ? ARGB.scaleRGB(RED[i], 0.75F) : RED[i];
			int own = shade(LOOKS[look][i], red, dark);
			c[i] = !corrupted ? own : i == 0 ? negative(own) : shade(CORRUPT[look][i], red, dark);
		}
		float t = self.tickCount + delta.getGameTimeDeltaPartialTick(false);
		int w = SHARD[0].length();
		int x0 = graphics.guiWidth() / 2 - w / 2, y0 = graphics.guiHeight() - 22 + 1 - SHARD.length;
		// a lit shard's glow: one pixel round its outline, breathing
		if (look > 0) {
			float pulse = 0.5F + 0.5F * Mth.sin(t * (look == 2 ? 0.25F : 0.12F));
			int alpha = Math.round((look == 2 ? 120 : 70) + (look == 2 ? 100 : 60) * pulse);
			int glow = ARGB.color(alpha, shade(0xFF000000 | (corrupted ? CORRUPT_GLOW : GLOW)[look], 0xFF000000 | RED_GLOW, dark) & 0xFFFFFF);
			for (int y = -1; y <= SHARD.length; y++) {
				for (int x = -1; x <= w; x++) {
					if (!solid(x, y) && (solid(x - 1, y) || solid(x + 1, y) || solid(x, y - 1) || solid(x, y + 1))) {
						graphics.fill(x0 + x, y0 + y, x0 + x + 1, y0 + y + 1, glow);
					}
				}
			}
		}
		for (int y = 0; y < SHARD.length; y++) {
			String row = SHARD[y];
			for (int x = 0; x < row.length(); x++) {
				int k = KEYS.indexOf(row.charAt(x));
				if (k >= 0) {
					graphics.fill(x0 + x, y0 + y, x0 + x + 1, y0 + y + 1, c[k]);
				}
			}
		}
		// a lit shard sparkles: a twinkle that moves round its tip and sides
		if (look > 0) {
			int phase = (int)(t / (look == 2 ? 3 : 6)) % 6;
			int[][] at = {{8, 1}, {11, 6}, {2, 5}, {10, 10}, {6, -1}, {0, 10}};
			if (look == 2 || phase % 2 == 0) {
				int sx = x0 + at[phase][0], sy = y0 + at[phase][1];
				graphics.fill(sx, sy - 1, sx + 1, sy + 2, c[4]);
				graphics.fill(sx - 1, sy, sx + 2, sy + 1, c[4]);
			}
		}
	}
}
