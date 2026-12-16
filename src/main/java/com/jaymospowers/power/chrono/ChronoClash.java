package com.jaymospowers.power.chrono;

import com.jaymospowers.compat.ClashMoveSet;
import com.jaymospowers.combat.Fighting;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.SwingAnimationType;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Chrono's overclocked flurry ({@link ChronoFlurry}) in the 4-hit string (Andy, 2026-11-29). Overclocked, with
 * fists (an empty hand or fist gear) and not in Time Flow, each blow of the string is a flurry blow: the first three
 * quick jabs from alternating fists, the fourth the uppercut, which throws the foe limp when it's held. A jab pins its foe where it stands
 * (the string's own little shove is mostly taken back), and while time is slowed it poses and disarms as the flurry's
 * own blows do ({@link ChronoBlitz}). the string keeps the timing, reach and damage, and its soft finisher throw.
 * <p>
 * A held blow (red) is the flurry let loose: through its longer wind-up the fists rain in, a jab every
 * {@link ChronoFlurry#JAB_EVERY} ticks at the flurry's own damage, before the blow itself lands. The held flurry of its
 * own (the attack held while overclocked) stands aside in combat mode ({@code ChronoFlurryClient}): the string is it.
 */
public final class ChronoClash {
	/** A jab keeps this much of the shove the string gives its foe (the flurry pins them). */
	static final double PIN = 0.2;

	private static final class State {
		int side = 1;
		boolean fourth;
		/** A held blow's jabs: the game time they stop, and how many have been thrown. */
		long jabsUntil = -1;
		int jabs;
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final SwingAnimation JAB = new SwingAnimation(SwingAnimationType.WHACK, ChronoFlurry.JAB_EVERY + 2);
	private static final SwingAnimation UPPERCUT = new SwingAnimation(SwingAnimationType.WHACK, ChronoFlurry.FINISH_WINDUP + 4);

	public static final ClashMoveSet SET = new ClashMoveSet() {
		@Override
		public int swing(ServerPlayer player, Blow blow) {
			// (a string's place may hold one of the flurry's blows: thrown out of Overclock too)
			if (!able(player) && !(com.jaymospowers.combat.strings.AbilityPlaces.forcing(this) && placeable(player))) {
				return Fighting.NOT_OURS;
			}
			State state = STATES.computeIfAbsent(player.getUUID(), id -> new State());
			ServerLevel level = player.level();
			state.fourth = blow.fourth();
			state.jabsUntil = -1;
			com.jaymospowers.combat.moves.MoveData.thrown(player, "power_strings", blow.fourth() ? 5 : 4);
			if (blow.fourth()) {
				player.setAttached(ChronoFlow.MOVE, new ChronoFlow.Move(ChronoFlow.UPPERCUT, level.getGameTime(), -1, 1));
				player.swing(InteractionHand.MAIN_HAND, UPPERCUT, true);
			} else {
				state.side = -state.side;
				player.setAttached(ChronoFlow.MOVE, new ChronoFlow.Move(ChronoFlow.RAPID, level.getGameTime(), -1, state.side));
				player.swing(state.side > 0 ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND, JAB, true);
				Vec3 look = player.getLookAngle();
				Vec3 across = new Vec3(-look.z, 0.0, look.x);
				Vec3 fist = player.getEyePosition().add(look.scale(1.2)).add(0.0, -0.3, 0.0)
					.add(across.lengthSqr() < 1.0E-6 ? Vec3.ZERO : across.normalize().scale(0.2 * state.side));
				MagicFx.stroke(level, fist, fist.add(look.scale(0.6)), 0.25F, ChronoFlurry.STROKE_COLOR);
			}
			return blow.outOfDash() && player.onGround() ? Fighting.LUNGE : Fighting.THROWN;
		}

		@Override
		public void held(ServerPlayer player, int left) {
			State state = STATES.get(player.getUUID());
			if (state != null && able(player)) {
				// the fists rain in through the longer wind-up, the blow itself last
				state.jabsUntil = player.level().getGameTime() + Math.max(0, left - 1);
				state.jabs = 0;
			}
		}

		@Override
		public void cancelled(ServerPlayer player) {
			State state = STATES.get(player.getUUID());
			if (state != null) {
				// no more jabs rain in, and the blow isn't drawn over the dash
				state.jabsUntil = -1;
				ChronoFlow.Move move = player.getAttached(ChronoFlow.MOVE);
				if (move != null && (move.style() == ChronoFlow.RAPID || move.style() == ChronoFlow.UPPERCUT)) {
					player.removeAttached(ChronoFlow.MOVE);
				}
			}
		}

		@Override
		public void landed(ServerPlayer player, LivingEntity target, int variant, float damage) {
			State state = STATES.get(player.getUUID());
			if (state == null) {
				return;
			}
			state.jabsUntil = -1;
			ServerLevel level = player.level();
			Vec3 at = target.getBoundingBox().getCenter();
			com.jaymospowers.core.trials.PowerTrials.count(player, "chrono.flurry", 1);
			if (player.hasAttached(ChronoSlowTime.SLOWING)) {
				ChronoBlitz.struck(player, target, false);
			}
			if (state.fourth) {
				if (Fighting.held(player)) {
					// (Andy, 2026-11-29: the 4th blow throws no one, heavies do) thrown limp only by a held uppercut
					ChronoFlow.reel(target, ChronoFlow.FLUNG, 0);
				}
				ChronoFx.crackSound(level, player, at.x, at.y, at.z);
				ChronoFx.particles(level, player, MagicFx.spark(ChronoFlurry.STROKE_COLOR, 1.0F), at.x, at.y, at.z, 6, 0.2, 0.2, 0.2, 0.2);
				MagicFx.ring(level, target.position().add(0.0, 0.1, 0.0), 1.2F, 0xFFFFFF);
				com.jaymospowers.core.Shakes.send(player, ChronoFlurry.FINISH_SHAKE);
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
				return;
			}
			// held in the moment: the jabs pin them where they stand
			Fighting.knock(target, v -> new Vec3(v.x * PIN, Math.min(v.y, 0.1), v.z * PIN));
			ChronoFx.particles(level, player, ParticleTypes.CRIT, at.x, at.y, at.z, 2, 0.2, 0.25, 0.2, 0.2);
			com.jaymospowers.core.Shakes.send(player, ChronoFlurry.SHAKE);
		}
	};

	private ChronoClash() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ChronoClash::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> STATES.remove(handler.player.getUUID()));
	}

	/** Overclocked, fists in hand (no melee weapon: the weapon sets take those), able to fight, not in Time Flow. */
	/** Whether {@code player} could throw a flurry blow for a string's place, Overclock or not. */
	private static boolean placeable(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && com.jaymospowers.core.Powers.has(player, ChronoPower.INSTANCE) && !Downed.isDowned(player)
			&& !ChronoFlow.on(player) && ChronoFlurry.inHand(player) && !ChronoFlurry.weapon(player.getMainHandItem());
	}

	static boolean able(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && ChronoPower.overclocked(player) && !Downed.isDowned(player)
			&& !ChronoFlow.on(player) && ChronoFlurry.inHand(player) && !ChronoFlurry.weapon(player.getMainHandItem());
	}

	/** A held blow's jabs, one every {@link ChronoFlurry#JAB_EVERY} ticks until it lands. */
	private static void tick(MinecraftServer server) {
		if (STATES.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, State> entry = it.next();
			State state = entry.getValue();
			if (state.jabsUntil < 0) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null || !able(player) || !Fighting.ownedBy(player, SET)) {
				state.jabsUntil = -1;
				continue;
			}
			long now = player.level().getGameTime();
			if (now >= state.jabsUntil) {
				state.jabsUntil = -1;
				continue;
			}
			if (now % ChronoFlurry.JAB_EVERY == 0) {
				ChronoFlurry.jab(player, state.jabs++);
			}
		}
	}
}
