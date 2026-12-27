package com.jaymospowers.client.wounds;

import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.client.sound.MusicFilter;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Crawl;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.DownedLie;
import com.jaymospowers.core.wounds.DownedTurn;
import com.jaymospowers.fight.FightModules;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * What going down is like from inside. Andy's picks (2026-12-27): "a hard fall, then the world goes far away": your body
 * lands with a thud and a jolt ({@link #LANDS}), the world's sounds lose their edge under your heartbeat, more as you bleed
 * out ({@link #dull}, laid by {@link MusicFilter#world}), and the ring at the screen's edges ({@code DownedHud}) closes in.
 * And: "a tap of shift while face down should slowly roll you over, and you'll be able to see like before, otherwise it
 * should go dark": face down there's all but nothing to see ({@link #PRONE_DARK}), and it lifts over the roll.
 * <p>
 * Never dark sat against a wall, carried, adrift, out of your body, or pushing yourself up (Sneak held).
 */
public final class DownFeel {
	/** The body hits the ground this many ticks after you go down; how hard it jolts the view (degrees, ticks). */
	static final int LANDS = 8, JOLT_TICKS = 9;
	static final float JOLT = 2.6F;
	/** How dark it is with your face in the dirt (0-1), and how long it takes to come over you after the fall (ticks). */
	static final float PRONE_DARK = 0.95F;
	static final int DARK_IN = 12;
	/** How much of the sounds' high end is left just down, and bled out (0-1); how fast it comes and goes (a share a tick). */
	static final float DULL_STRONG = 0.16F, DULL_SPENT = 0.03F, DULL_EASE = 0.08F;

	private static int down;
	private static float dark, darkBefore, dull;

	private DownFeel() {
	}

	public static void init() {
		if (FightModules.FALL_FEEL) {
			ClientTickEvents.END_CLIENT_TICK.register(DownFeel::tick);
		}
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		darkBefore = dark;
		boolean downed = player != null && player.isAlive() && Downed.isDowned(player) && !OutOfBodyClient.drifting();
		if (!downed) {
			down = 0;
			dark = Math.max(0.0F, dark - 1.0F / DARK_IN);
		} else {
			if (++down == LANDS && Downed.awake(player)) {
				player.level().playLocalSound(player, SoundEvents.PLAYER_BIG_FALL, SoundSource.PLAYERS, 1.0F, 0.55F);
				player.level().playLocalSound(player, SoundEvents.WOOL_FALL, SoundSource.PLAYERS, 1.0F, 0.5F);
				ScreenShake.add(JOLT, JOLT_TICKS, null);
			}
			boolean blind = down > LANDS && faceDown(player);
			// (down into it quickly; back out as slowly as the body rolls)
			dark = Mth.clamp(dark + (blind ? 1.0F / DARK_IN : -1.0F / DownedTurn.TURN_TICKS), 0.0F, 1.0F);
		}
		float want = downed && down > LANDS ? 1.0F - Mth.lerp(Downed.strength(player), DULL_SPENT, DULL_STRONG) : 0.0F;
		dull = Math.abs(want - dull) < 0.01F ? want : dull + (want - dull) * DULL_EASE;
		MusicFilter.world(minecraft, dull);
	}

	/** Awake on your belly with your face in the ground: nothing to see. */
	private static boolean faceDown(LocalPlayer player) {
		return Downed.awake(player) && !Crawl.supine(player) && !Downed.adrift(player) && !Carry.isCarried(player) && !player.isPassenger()
			&& !player.hasAttached(DownedLie.PROPPED) && !player.hasAttached(Downed.RISING) && !player.isShiftKeyDown() && !player.isSleeping();
	}

	/** Over the world and under the HUD's lines, from {@code DownedHud}. */
	static void render(GuiGraphicsExtractor graphics, float partial) {
		float d = Mth.lerp(partial, darkBefore, dark);
		if (d > 0.0F) {
			d = d * d * (3.0F - 2.0F * d);
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), Math.round(d * PRONE_DARK * 255.0F) << 24);
		}
	}
}
