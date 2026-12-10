package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import com.jaymoskitchen.pw.combat.HeavyHold;
import com.jaymoskitchen.pw.compat.ComboClashCompat;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A held heavy's motion ({@link HeavyHold}) in the two mods that draw some of our swings themselves: Better Combat's
 * attack layer is slowed through its own speed, and Combo Clash's clip is kept back ({@code AnimStateMixin}). Our own
 * poses ask {@link HeavyHold} themselves.
 */
public final class HeavyHoldClient {
	private static final boolean BETTER_COMBAT = FabricLoader.getInstance().isModLoaded("bettercombat")
		&& FabricLoader.getInstance().isModLoaded("player_animation_library");

	/** One of Combo Clash's clips kept back: whose, where its start was, and how many whole ticks that has been moved on. */
	private record Clip(AbstractClientPlayer player, long start, long moved) {
	}

	private static final Map<Object, Clip> CLIPS = new WeakHashMap<>();
	private static @Nullable Method stateOf;
	private static @Nullable Field start;

	private HeavyHoldClient() {
	}

	public static void init() {
		if (FabricLoader.getInstance().isModLoaded(ComboClashCompat.MOD_ID)) {
			try {
				Class<?> state = Class.forName("com.comboclash.client.anim.AnimState");
				stateOf = state.getMethod("of", Player.class);
				start = state.getDeclaredField("start");
				start.setAccessible(true);
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				JaymosPowers.LOGGER.warn("Couldn't reach Combo Clash's motions (a newer Combo Clash?); a held heavy's won't wait", e);
				stateOf = null;
			}
		}
		ClientTickEvents.END_CLIENT_TICK.register(HeavyHoldClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			CLIPS.clear();
			return;
		}
		for (AbstractClientPlayer player : minecraft.level.players()) {
			if (BETTER_COMBAT) {
				Better.tick(player);
			}
			if (stateOf != null && start != null) {
				clip(player);
			}
		}
	}

	private static void clip(AbstractClientPlayer player) {
		try {
			Object state = stateOf.invoke(null, player);
			Clip clip = CLIPS.get(state);
			long at = start.getLong(state);
			if (clip != null && at != clip.start + clip.moved) {
				// another clip has taken its place (a dash, the next blow)
				CLIPS.remove(state);
				clip = null;
				if (player.getAttached(HeavyHold.HOLD) instanceof HeavyHold.Hold) {
					CLIPS.put(state, new Clip(player, Long.MIN_VALUE, 0L));
				}
				return;
			}
			if (player.getAttached(HeavyHold.HOLD) == null) {
				CLIPS.remove(state);
				return;
			}
			if (clip == null) {
				clip = new Clip(player, at, 0L);
			} else if (clip.start == Long.MIN_VALUE) {
				return;
			}
			// (whole ticks on its start, so it doesn't end or sound early; the part of one in the mixin)
			long moved = (long)HeavyHold.delay(player, 0.0F);
			start.setLong(state, clip.start + moved);
			CLIPS.put(state, new Clip(player, clip.start, moved));
		} catch (ReflectiveOperationException | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't hold Combo Clash's motion back", e);
			stateOf = null;
		}
	}

	/** Called when Better Combat starts a Combo Clash swing on {@code player}, so a held LMB slows wind-up immediately instead of waiting for server sync. */
	public static void onSwingStart(AbstractClientPlayer player) {
		if (BETTER_COMBAT) {
			Better.onSwingStart(player);
		}
	}

	/** From {@code AnimStateMixin}: how much further back (ticks) Combo Clash's clip {@code state} is, {@code partial} into the tick. */
	public static float behind(Object state, float partial) {
		Clip clip = CLIPS.get(state);
		return clip == null || clip.start == Long.MIN_VALUE ? 0.0F : HeavyHold.delay(clip.player, partial) - clip.moved;
	}

	/** Better Combat's own classes, only ever loaded when it is. */
	private static final class Better {
		private static final Identifier ATTACK = Identifier.fromNamespaceAndPath("bettercombat", "attack");
		/** Slow creep while holding LMB before the server's {@code HeavyHold.HOLD} arrives (so the swing never plays out on tick 0-2). */
		private static final float PREDICT_RATE = 0.08F;
		/** Max ticks we hold locally waiting for server sync before letting the swing finish naturally. */
		private static final int PREDICT_MAX_TICKS = 6;

		/** The speeds the attack had, to go back to. */
		private record Kept(float speed, List<net.bettercombat.client.animation.TransmissionSpeedModifier.Gear> gears) {
		}

		private static final Map<AbstractClientPlayer, Kept> KEPT = new WeakHashMap<>();
		private static final Map<AbstractClientPlayer, Long> SWING_AT = new WeakHashMap<>();

		static void onSwingStart(AbstractClientPlayer player) {
			KEPT.remove(player);
			long now = player.level().getGameTime();
			SWING_AT.put(player, now);
			Minecraft minecraft = Minecraft.getInstance();
			if (player == minecraft.player && com.jaymoskitchen.pw.client.compat.ComboClashClient.attackHeld()
				&& com.zigythebird.playeranim.api.PlayerAnimationAccess.getPlayerAnimationLayer(player, ATTACK)
				instanceof net.bettercombat.client.animation.AttackAnimationStack stack && stack.isActive()) {
				Kept kept = new Kept(stack.speed.speed, stack.speed.gears);
				KEPT.put(player, kept);
				stack.speed.set(kept.speed * PREDICT_RATE, List.of());
			}
		}

		static void tick(AbstractClientPlayer player) {
			HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
			Kept kept = KEPT.get(player);
			if (hold == null && kept == null || !(com.zigythebird.playeranim.api.PlayerAnimationAccess.getPlayerAnimationLayer(player, ATTACK)
				instanceof net.bettercombat.client.animation.AttackAnimationStack stack)) {
				return;
			}
			if (kept != null && !stack.speed.gears.isEmpty()) {
				// a new swing has set its own
				KEPT.remove(player);
				kept = null;
			}
			long now = player.level().getGameTime();
			Long started = SWING_AT.get(player);
			boolean localPredict = hold == null && player == Minecraft.getInstance().player
				&& com.jaymoskitchen.pw.client.compat.ComboClashClient.attackHeld()
				&& started != null && now - started <= PREDICT_MAX_TICKS && stack.isActive();
			if (localPredict) {
				if (kept == null) {
					kept = new Kept(stack.speed.speed, stack.speed.gears);
					KEPT.put(player, kept);
				}
				stack.speed.set(kept.speed * PREDICT_RATE, List.of());
				return;
			}
			boolean over = hold == null || hold.released() >= 0L && now >= hold.released() + hold.left();
			if (over) {
				if (kept != null) {
					// the blow has landed (or LMB was released early as a light): resume at full pace
					List<net.bettercombat.client.animation.TransmissionSpeedModifier.Gear> left = new ArrayList<>();
					float done = hold == null ? 0.0F : hold.impact();
					for (net.bettercombat.client.animation.TransmissionSpeedModifier.Gear gear : kept.gears) {
						left.add(new net.bettercombat.client.animation.TransmissionSpeedModifier.Gear(Math.max(0.0F, gear.time() - done), gear.speed()));
					}
					stack.speed.set(kept.speed, left);
					KEPT.remove(player);
				}
				return;
			}
			if (kept == null) {
				if (hold.released() >= 0L || !stack.isActive()) {
					return;
				}
				kept = new Kept(stack.speed.speed, stack.speed.gears);
				KEPT.put(player, kept);
			}
			float rate = HeavyHold.rate(player);
			if (hold.released() >= 0L) {
				// released: snap crisply through the strike into the impact frame
				rate = Math.max(1.25F, rate);
			}
			stack.speed.set(kept.speed * rate, List.of());
		}
	}
}
