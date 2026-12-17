package com.jaymospowers.client.combat;

import com.jaymospowers.combat.HeavyHold;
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

/**
 * A held heavy's motion ({@link HeavyHold}) where Better Combat draws our swings (the string's blows): its attack layer is
 * paced through its own speed. Our own poses ask {@link HeavyHold} themselves.
 */
public final class HeavyHoldClient {
	private static final boolean BETTER_COMBAT = FabricLoader.getInstance().isModLoaded("bettercombat")
		&& FabricLoader.getInstance().isModLoaded("player_animation_library");

	private HeavyHoldClient() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(HeavyHoldClient::tick);
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null || !BETTER_COMBAT) {
			return;
		}
		for (AbstractClientPlayer player : minecraft.level.players()) {
			Better.tick(player);
		}
	}

	/** Called when Better Combat starts a string's swing on {@code player}, so a held LMB slows wind-up immediately instead of waiting for server sync. */
	public static void onSwingStart(AbstractClientPlayer player) {
		if (BETTER_COMBAT) {
			Better.onSwingStart(player);
		}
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
		/**
		 * While LMB is held and the server's {@code HeavyHold.HOLD} is still on its way, the swing plays at its own pace this
		 * far into its motion (ticks, the start of its wind-up, which every held heavy plays), then creeps at
		 * {@link #PREDICT_RATE} so it never plays out before the server's word (it catches up to the hold once that comes).
		 */
		private static final float PREDICT_REACH = HeavyHold.CATCH + 1.0F;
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
			if (player == minecraft.player && com.jaymospowers.client.combat.FightingClient.attackHeld()
				&& com.zigythebird.playeranim.api.PlayerAnimationAccess.getPlayerAnimationLayer(player, ATTACK)
				instanceof net.bettercombat.client.animation.AttackAnimationStack stack && stack.isActive()) {
				Paced paced = new Paced(new Kept(stack.speed.speed, stack.speed.gears), 0.0F);
				PACED.put(player, paced);
				pace(stack, paced, predicted(paced));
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
				boolean predict = player == Minecraft.getInstance().player && com.jaymospowers.client.combat.FightingClient.attackHeld()
					&& started != null && now - started <= PREDICT_MAX_TICKS && stack.isActive();
				if (predict) {
					pace(stack, paced, predicted(paced));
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

		/** The pace of a swing held before the server's word: its own up to {@link #PREDICT_REACH}, a creep after. */
		private static float predicted(Paced paced) {
			return Mth.clamp(PREDICT_REACH - paced.played, PREDICT_RATE, 1.0F);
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
