package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.HeavyHold;
import com.jaymospowers.compat.ComboClashCompat;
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
import net.minecraft.util.Mth;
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

	/**
	 * Better Combat's own classes, only ever loaded when it is. A held swing is paced by where it should be, not by how
	 * fast: the swing's motion is played up to the blow's own clock ({@link HeavyHold.Hold#at}) a tick at a time, sped up
	 * to catch up and slowed to wait. Paced only by speed, it fell behind (the swing began a moment after the blow on the
	 * server, then crept while the server's word was on its way), so a heavy let go came through a few ticks after it had
	 * landed (Andy, 2026-12-11: held heavies don't "animate cleanly or fire on release").
	 */
	private static final class Better {
		private static final Identifier ATTACK = Identifier.fromNamespaceAndPath("bettercombat", "attack");
		/** Slow creep while holding LMB before the server's {@code HeavyHold.HOLD} arrives (so the swing never plays out on tick 0-2). */
		private static final float PREDICT_RATE = 0.08F;
		/** Max ticks we hold locally waiting for server sync before letting the swing finish naturally. */
		private static final int PREDICT_MAX_TICKS = 6;
		/** The most a paced swing is sped up by in a tick to catch up with its blow (times its own pace). */
		private static final float CATCH_UP = 3.0F;
		/** How near its blow's clock a swing counts as caught up (ticks of its motion). */
		private static final float CAUGHT = 0.05F;

		/** The speeds the attack had, to go back to. */
		private record Kept(float speed, List<net.bettercombat.client.animation.TransmissionSpeedModifier.Gear> gears) {
		}

		/** A swing being paced: its own speeds, how far into its motion it has been played (ticks), and the pace for the tick under way. */
		private static final class Paced {
			final Kept kept;
			float played, rate;

			Paced(Kept kept, float played) {
				this.kept = kept;
				this.played = played;
			}
		}

		private static final Map<AbstractClientPlayer, Paced> PACED = new WeakHashMap<>();
		private static final Map<AbstractClientPlayer, Long> SWING_AT = new WeakHashMap<>();

		static void onSwingStart(AbstractClientPlayer player) {
			PACED.remove(player);
			long now = player.level().getGameTime();
			SWING_AT.put(player, now);
			Minecraft minecraft = Minecraft.getInstance();
			if (player == minecraft.player && com.jaymospowers.client.compat.ComboClashClient.attackHeld()
				&& com.zigythebird.playeranim.api.PlayerAnimationAccess.getPlayerAnimationLayer(player, ATTACK)
				instanceof net.bettercombat.client.animation.AttackAnimationStack stack && stack.isActive()) {
				Paced paced = new Paced(new Kept(stack.speed.speed, stack.speed.gears), 0.0F);
				PACED.put(player, paced);
				pace(stack, paced, PREDICT_RATE);
			}
		}

		static void tick(AbstractClientPlayer player) {
			HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
			Paced paced = PACED.get(player);
			if (hold == null && paced == null || !(com.zigythebird.playeranim.api.PlayerAnimationAccess.getPlayerAnimationLayer(player, ATTACK)
				instanceof net.bettercombat.client.animation.AttackAnimationStack stack)) {
				return;
			}
			if (paced != null && !stack.speed.gears.isEmpty()) {
				// a new swing has set its own
				PACED.remove(player);
				paced = null;
			}
			long now = player.level().getGameTime();
			Long started = SWING_AT.get(player);
			if (paced != null) {
				// the tick just gone
				paced.played += paced.rate;
			}
			if (hold == null) {
				if (paced == null) {
					return;
				}
				boolean predict = player == Minecraft.getInstance().player && com.jaymospowers.client.compat.ComboClashClient.attackHeld()
					&& started != null && now - started <= PREDICT_MAX_TICKS && stack.isActive();
				if (predict) {
					pace(stack, paced, PREDICT_RATE);
					return;
				}
				// let go as a plain blow (or the server never held it): caught up with the time since it began, then left to itself
				float want = started == null ? paced.played : now - started + 1.0F;
				if (want - paced.played <= CAUGHT || !stack.isActive()) {
					restore(stack, paced, player);
				} else {
					pace(stack, paced, Math.min(CATCH_UP, want - paced.played));
				}
				return;
			}
			float age = now - hold.start();
			if (paced == null) {
				if (hold.released() >= 0L || !stack.isActive()) {
					return;
				}
				// (one we didn't see begin: taken to be where the blow's clock is)
				float played = started != null && player == Minecraft.getInstance().player ? Math.min(now - started, hold.at(age)) : hold.at(age);
				paced = new Paced(new Kept(stack.speed.speed, stack.speed.gears), played);
				PACED.put(player, paced);
			}
			float want = hold.at(age + 1.0F);
			boolean landed = hold.released() >= 0L && now >= hold.released() + hold.left();
			if (landed && want - paced.played <= 1.0F + CAUGHT || !stack.isActive()) {
				// the blow has landed and the swing is with it: on at its own pace
				restore(stack, paced, player);
				return;
			}
			pace(stack, paced, Mth.clamp(want - paced.played, HeavyHold.SLOWEST, CATCH_UP));
		}

		/** The swing goes at {@code rate} of its own pace for the coming tick. */
		private static void pace(net.bettercombat.client.animation.AttackAnimationStack stack, Paced paced, float rate) {
			paced.rate = rate;
			stack.speed.set(paced.kept.speed * rate, List.of());
		}

		/** The swing goes on at its own speeds, from as far into it as it has been played. */
		private static void restore(net.bettercombat.client.animation.AttackAnimationStack stack, Paced paced, AbstractClientPlayer player) {
			List<net.bettercombat.client.animation.TransmissionSpeedModifier.Gear> left = new ArrayList<>();
			for (net.bettercombat.client.animation.TransmissionSpeedModifier.Gear gear : paced.kept.gears) {
				left.add(new net.bettercombat.client.animation.TransmissionSpeedModifier.Gear(Math.max(0.0F, gear.time() - paced.played), gear.speed()));
			}
			stack.speed.set(paced.kept.speed, left);
			PACED.remove(player);
		}
	}
}
