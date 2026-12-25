package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Looking after themselves (Andy's picks s1 and s3, 2026-12-19: "LIFE IS TOO CHEAP AROUND HERE ... NPCS SHOULD HAVE MORE SELF
 * PRESERVATION SENSE"). The fighters' side, s2, is {@link BreakOff}'s lines.
 * <ul>
 * <li><b>Struck</b> (s1): a non-fighter hurt by anyone (a guard, a player, a neighbour) runs from them crying for help
 * ({@link Frights#scare}); they never stand and take the blows. Struck again with the one who did it close
 * ({@link #CORNERED}) soon after running, or down, or held by the guards, they beg instead.</li>
 * <li><b>Walking into trouble</b> (s3): nobody walks toward a fight (blood drawn there lately, {@link Panics#bloodNear}), a
 * panic ({@link Panics#inPanic}), a body (not one laid out after a peaceful death) or a monster on their errands: work,
 * chores and talk wait where they are ({@link #WAITING}: their walk that way put off) until it's calm. Not those whose work it is: the guards, the bearers and diggers, whoever is
 * tending the downed, a family at a vigil ({@link Vigils}), a healer once the fighting's stopped.</li>
 * </ul>
 */
final class SelfPreservation {
	/** Looked at this often (ticks); errands near players this far. */
	static final int EVERY = 20;
	static final double AROUND = 48.0;
	/** Struck again this soon after running (ticks), with the one who did it this close: cornered. */
	static final long CORNERED_TICKS = 60L;
	static final double CORNERED = 3.0;
	/** One line each at most this often (ticks); the downed beg whoever stands this close. */
	static final long SAY_GAP = 20L * 5, DOWN_BEG_GAP = 20L * 8;
	static final double DOWN_BEG_NEAR = 4.0;
	/** An errand's end this near a danger waits (blocks); the walk has to be at least this long to count. */
	static final double TROUBLE = 8.0, ERRAND_LEAST = 4.0;
	/** How long each wait holds before it's looked at again (ticks). */
	static final long WAIT_TICKS = 60L;
	static final int LINES = 4;
	static final double SAY_RANGE = 16.0;

	private record Wait(Vec3 end, long until) {
	}

	private static final Map<UUID, Long> RAN = new HashMap<>();
	/** Who's waiting, where they were going, and till when (looked at again by then). */
	private static final Map<UUID, Wait> WAITING = new HashMap<>();
	private static final Map<UUID, Long> SAID = new HashMap<>();

	private SelfPreservation() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity instanceof Villager v && v.level() instanceof ServerLevel level && source.getEntity() instanceof LivingEntity by
				&& by != v && Bloodshed.person(by)) {
				struck(level, v, by);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(SelfPreservation::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RAN.clear();
			SAID.clear();
			WAITING.clear();
		});
	}

	/** A non-fighter: not a guard, soldier or one of a side's fighters, nor one of the brave with a weapon (they help: {@link Panics}). */
	static boolean nonFighter(Villager v) {
		return !Downed.isGuard(v) && !McaCompat.isGuard(v) && !Bloodshed.fighter(v) && !(v instanceof Worker w && WarParties.isSoldier(w)) && !Panics.helper(v);
	}

	/** (s1) {@code v} was struck by {@code by}, a person. */
	private static void struck(ServerLevel level, Villager v, LivingEntity by) {
		if (!nonFighter(v) || Panics.excused(v, by) || Captives.bound(v) && !Arrests.held(v)) {
			return;
		}
		long now = level.getGameTime();
		Long ran = RAN.get(v.getUUID());
		boolean cornered = ran != null && now - ran <= CORNERED_TICKS && v.distanceTo(by) <= CORNERED;
		if (cornered && !v.isBaby() && !Downed.isDowned(v) && !Arrests.held(v) && FightToSafety.turnsOn(v, by)) {
			// (Andy's fight-to-safety picks, a2) cornered by one out to kill (armed): no begging, they fight their way out
			// (FightToSafety turns them on whoever caught them); one roughing them up with fists is still begged
			Frights.scare(level, v, by.position());
			return;
		}
		if (Downed.isDowned(v) || Arrests.held(v) || cornered) {
			say(level, v, "beg", now);
			return;
		}
		RAN.put(v.getUUID(), now);
		say(level, v, "help", now);
		Frights.scare(level, v, by.position());
	}

	private static void say(ServerLevel level, Villager v, String kind, long now) {
		if (v.isBaby() && kind.equals("beg")) {
			kind = "child";
		}
		Long said = SAID.get(v.getUUID());
		if (said != null && now - said < SAY_GAP) {
			return;
		}
		SAID.put(v.getUUID(), now);
		Speech.say(level, v, Component.translatable("plea.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SAY_RANGE);
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (!WAITING.isEmpty() && server.getTickCount() % 2 == 0) {
			waits(server, now);
		}
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		RAN.values().removeIf(t -> now - t > CORNERED_TICKS * 4);
		SAID.values().removeIf(t -> now - t > DOWN_BEG_GAP * 2);
		for (ServerLevel level : server.getAllLevels()) {
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator()) {
					continue;
				}
				for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(AROUND), Villager::isAlive)) {
					if (Downed.isDowned(v)) {
						downedBeg(level, v, now);
					} else {
						errand(level, v, now);
					}
				}
			}
		}
	}

	/** (s1) Down, with the one who put them there standing over them: they beg. */
	private static void downedBeg(ServerLevel level, Villager v, long now) {
		LivingEntity by = v.getLastHurtByMob();
		if (by == null || !by.isAlive() || !Bloodshed.person(by) || v.distanceTo(by) > DOWN_BEG_NEAR || !nonFighter(v)) {
			return;
		}
		Long said = SAID.get(v.getUUID());
		if (said == null || now - said >= DOWN_BEG_GAP) {
			say(level, v, "beg", now);
		}
	}

	/** (s3) On an errand toward trouble: they wait where they are. */
	private static void errand(ServerLevel level, Villager v, long now) {
		if (v.isSleeping() || Frights.afraid(v.getUUID()) || Panics.hiding(v) || !nonFighter(v) || v.isPassenger()) {
			return;
		}
		if (Vigils.attending(v.getUUID()) || Bearers.busy(v) || Undertakers.busy(v) || Gravediggers.busy(v) || Sextons.busy(v) || Downed.helping(v) || FieldMedics.busy(v)
			|| Arrests.held(v) || Captives.bound(v) || McaCompat.following(v) != null || McaCompat.hiredMercenary(v)) {
			return;
		}
		WalkTarget walk = v.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET) == null ? null
			: v.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET).orElse(null);
		if (walk == null) {
			return;
		}
		BlockPos to = walk.getTarget().currentBlockPosition();
		Vec3 end = Vec3.atBottomCenterOf(to);
		if (v.position().distanceToSqr(end) < ERRAND_LEAST * ERRAND_LEAST) {
			return;
		}
		String why = trouble(level, v, end);
		if (why == null) {
			return;
		}
		if (WAITING.put(v.getUUID(), new Wait(end, now + WAIT_TICKS)) == null) {
			JaymosKingdoms.LOGGER.debug("{} waits: {} where they were going", v.getName().getString(), why);
		}
		hold(v, end);
	}

	/** {@code v} stays where it is, its walk to {@code end} put off, looking that way. */
	private static void hold(Villager v, Vec3 end) {
		WalkTarget walk = v.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET) == null ? null
			: v.getBrain().getMemoryInternal(MemoryModuleType.WALK_TARGET).orElse(null);
		if (walk == null || Vec3.atBottomCenterOf(walk.getTarget().currentBlockPosition()).distanceToSqr(end) > (TROUBLE + 2.0) * (TROUBLE + 2.0)) {
			return;
		}
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		v.getLookControl().setLookAt(end.x, end.y + 1.0, end.z);
	}

	/** Those waiting: each kept from walking that way (their brain sets the walk again as it pleases). */
	private static void waits(MinecraftServer server, long now) {
		WAITING.entrySet().removeIf(e -> e.getValue().until() < now);
		for (Map.Entry<UUID, Wait> e : WAITING.entrySet()) {
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(e.getKey()) instanceof Villager v && v.isAlive()) {
					if (!Frights.afraid(v.getUUID()) && !Panics.hiding(v)) {
						hold(v, e.getValue().end());
					}
					break;
				}
			}
		}
	}

	/** What's at {@code end} that {@code v} shouldn't walk into: a fight, a panic, a body, a monster; null if nothing. */
	private static @Nullable String trouble(ServerLevel level, Villager v, Vec3 end) {
		if (Panics.inPanic(level, end) && !Panics.inPanic(level, v.position())) {
			return "panic";
		}
		if (Panics.bloodNear(level, end, TROUBLE, 20L * 30) && !Panics.healer(v)) {
			return "fight";
		}
		if (Frights.dangerAt(level, BlockPos.containing(end), TROUBLE)) {
			return "monster";
		}
		if (!level.getEntities((Entity)null, new AABB(BlockPos.containing(end)).inflate(TROUBLE),
			e -> e.isAlive() && DeadBodies.isVillagerBody(e) && !Panics.peacefulBody(e)).isEmpty()) {
			return "body";
		}
		return null;
	}
}
