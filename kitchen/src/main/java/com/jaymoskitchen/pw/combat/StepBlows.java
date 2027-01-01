package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.core.wounds.Downed;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Stepping blows from Hellish Quart (Andy's picks, 2026-12-12; the game's ideas only, nothing of its code or art):
 * <ul>
 * <li><b>The step blows</b>: the first blow of a string, thrown with a way to walk held, steps that way as it goes:
 * forward steps in ({@link #STEP_IN}), back steps out ({@link #STEP_OUT}), left or right steps off the line
 * ({@link #STEP_SIDE}). Whatever blow is picked for the string's first place ({@link StringPicks}) is the one thrown, with
 * the step.</li>
 * <li><b>The feint step</b>: feint a side-stepping first blow (the guard key mid wind-up, {@link Tempo#FEINT_COST}) and the
 * next blow, thrown within {@link #FEINT_STEP_TICKS}, is the real cut: it steps in on the other side
 * ({@link #FEINT_STEP_IN}) and lands on the foe's poise as a heavy blow does ({@link Poise}). A veteran's feint
 * ({@link GuardStances#veteran}, {@link AttackTells}) steps the same way: a step aside as it shows the first line, then
 * in on the other side as the real blow comes.</li>
 * </ul>
 */
public final class StepBlows {
	// ===== the knobs ================================================================================================
	/** How hard each step pushes off (blocks a tick; ground friction makes about twice that the step's length). */
	public static final double STEP_IN = 0.42, STEP_OUT = 0.38, STEP_SIDE = 0.48;
	/** Ticks after a side-stepping first blow starts in which a feint of it is the feint step. */
	public static final int FEINT_WITHIN = 20;
	/** Ticks after the feint step's feint in which the next blow is its real cut. */
	public static final int FEINT_STEP_TICKS = 16;
	/** How hard the real cut steps in, and how much of it goes to the side (the rest forward). */
	public static final double FEINT_STEP_IN = 0.5, FEINT_STEP_ACROSS = 0.6;
	/** Ticks after the real cut starts in which its blow lands as a heavy one on poise. */
	public static final int REAL_CUT_TICKS = 20;
	/** A veteran's feint: how hard it steps aside, and how many ticks before its real blow it steps in on the other side. */
	public static final double NPC_SIDE_STEP = 0.32, NPC_STEP_IN = 0.36;
	public static final int NPC_STEP_IN_LEAD = 2;
	// ================================================================================================================

	/** A step taken with a blow: {@code side} 1 to the left, -1 to the right, 0 straight; when (game time). */
	private record Stepped(int side, long at) {
	}

	/** A veteran's step in on the other side, to come: at this game time, toward this foe. */
	private record NpcStep(int side, long at, LivingEntity foe) {
	}

	/** Each player's first blow's step, while its blow is under way. */
	private static final Map<UUID, Stepped> STEPPED = new HashMap<>();
	/** Each player's feint step: the side it feinted to, and until when its real cut may come. */
	private static final Map<UUID, Stepped> FEINTED = new HashMap<>();
	/** Each player's real cut: until when its blow lands as a heavy one. */
	private static final Map<UUID, Long> REAL_CUT = new HashMap<>();
	/** Veterans' steps in to come. */
	private static final Map<Mob, NpcStep> NPC_STEPS = new WeakHashMap<>();

	private StepBlows() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (NPC_STEPS.isEmpty()) {
				return;
			}
			var it = NPC_STEPS.entrySet().iterator();
			while (it.hasNext()) {
				var entry = it.next();
				Mob mob = entry.getKey();
				NpcStep step = entry.getValue();
				long now = mob.level().getGameTime();
				if (mob.isRemoved() || !mob.isAlive() || step.foe().isRemoved()) {
					it.remove();
				} else if (now >= step.at()) {
					it.remove();
					if (mob.onGround() && !Downed.isDowned(mob)) {
						step(mob, facing(mob, step.foe()), 1.0 - FEINT_STEP_ACROSS, step.side() * FEINT_STEP_ACROSS, NPC_STEP_IN);
					}
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			STEPPED.clear();
			FEINTED.clear();
			REAL_CUT.clear();
			NPC_STEPS.clear();
		});
	}

	private static void forget(UUID id) {
		STEPPED.remove(id);
		FEINTED.remove(id);
		REAL_CUT.remove(id);
	}

	/**
	 * {@code player} starts the {@code blow}th blow of a string (from 1); {@code lunge}, a lunge out of a dodge. The real cut
	 * of a feint step steps in on the other side; a first blow steps the way they hold.
	 */
	public static void swung(ServerPlayer player, int blow, boolean lunge) {
		UUID id = player.getUUID();
		long now = player.level().getGameTime();
		STEPPED.remove(id);
		Stepped feinted = FEINTED.remove(id);
		if (lunge || !player.onGround() || Downed.isDowned(player) || player.isInWater() || player.isPassenger()) {
			return;
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, player.getYRot());
		if (feinted != null && now <= feinted.at()) {
			// the real cut: in on the side away from the feint
			step(player, facing, 1.0 - FEINT_STEP_ACROSS, -feinted.side() * FEINT_STEP_ACROSS, FEINT_STEP_IN);
			REAL_CUT.put(id, now + REAL_CUT_TICKS);
			return;
		}
		if (blow != 1) {
			return;
		}
		var held = player.getLastClientInput();
		int ahead = (held.forward() ? 1 : 0) - (held.backward() ? 1 : 0);
		int side = (held.left() ? 1 : 0) - (held.right() ? 1 : 0);
		if (ahead == 0 && side == 0) {
			return;
		}
		double push = side != 0 ? STEP_SIDE : ahead > 0 ? STEP_IN : STEP_OUT;
		step(player, facing, ahead, side, push);
		STEPPED.put(id, new Stepped(side, now));
	}

	/** {@code player} feinted their blow under way: a side-stepping first blow's feint is the feint step. */
	public static void feinted(ServerPlayer player) {
		UUID id = player.getUUID();
		Stepped stepped = STEPPED.remove(id);
		long now = player.level().getGameTime();
		if (stepped != null && stepped.side() != 0 && now - stepped.at() <= FEINT_WITHIN) {
			FEINTED.put(id, new Stepped(stepped.side(), now + FEINT_STEP_TICKS));
		}
	}

	/** Whether {@code attacker}'s blow landing now is a feint step's real cut: it lands on poise as a heavy blow ({@link Poise}). */
	public static boolean realCut(LivingEntity attacker) {
		if (!(attacker instanceof Player player)) {
			return false;
		}
		Long until = REAL_CUT.get(player.getUUID());
		if (until == null) {
			return false;
		}
		if (player.level().getGameTime() > until) {
			REAL_CUT.remove(player.getUUID());
			return false;
		}
		return true;
	}

	/**
	 * A veteran feints its blow at {@code foe} ({@link AttackTells}), the real one landing at {@code hitAt}: it steps aside
	 * now, and in on the other side just before the real blow.
	 */
	public static void npcFeint(Mob mob, @Nullable LivingEntity foe, long hitAt) {
		// (Vanilla+) only at someone fighting in combat mode (Fights)
		if (!(foe instanceof Player player) || !Fights.ours(player) || !mob.onGround() || Downed.isDowned(mob) || mob.isInWater() || mob.isPassenger()) {
			return;
		}
		int side = mob.getRandom().nextBoolean() ? 1 : -1;
		step(mob, facing(mob, foe), 0.0, side, NPC_SIDE_STEP);
		NPC_STEPS.put(mob, new NpcStep(-side, Math.max(mob.level().getGameTime() + 1L, hitAt - NPC_STEP_IN_LEAD), foe));
	}

	/** The flat way from {@code who} to {@code foe} (else the way it faces). */
	private static Vec3 facing(LivingEntity who, LivingEntity foe) {
		Vec3 to = new Vec3(foe.getX() - who.getX(), 0.0, foe.getZ() - who.getZ());
		return to.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, who.getYRot()) : to.normalize();
	}

	/**
	 * Pushes {@code who} off: {@code ahead} parts along {@code facing} (flat), {@code side} parts to its left (negative,
	 * right), the whole {@code push} hard, with a scuff of the feet.
	 */
	static void step(LivingEntity who, Vec3 facing, double ahead, double side, double push) {
		Vec3 left = new Vec3(facing.z, 0.0, -facing.x);
		Vec3 way = facing.scale(ahead).add(left.scale(side));
		if (way.lengthSqr() < 1.0E-4) {
			return;
		}
		way = way.normalize().scale(push);
		who.push(way.x, 0.0, way.z);
		who.needsSync = true;
		who.syncVelocity = true;
		who.level().playSound(null, who.getX(), who.getY(), who.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), who.getSoundSource(), 0.35F, 1.4F);
	}
}
