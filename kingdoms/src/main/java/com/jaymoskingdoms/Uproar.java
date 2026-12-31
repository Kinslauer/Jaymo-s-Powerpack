package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.Footsteps;
import com.jaymoskingdoms.fight.stealth.Hearing;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dege (2026-12-13): "firing a musket in a city for example should alert guards and scare villagers, same with loud monster
 * noises or crashing block noises". A loud noise ({@link #loud}) sends the villagers who can see where it came from (Andy,
 * 2026-12-25) running and hiding, as a blast
 * does ({@link Frights#blast}; guards, archers, soldiers and anyone fighting stand their ground, {@link BlastFright#standsGround}),
 * and brings the guards who hear it over to see ({@link Footsteps#heard}, a realm's and MCA's own). The loud noises:
 * <ul>
 * <li><b>Gunshots</b> ({@link #shot}, from {@link Hearing#fired}): anyone's, a player's or an NPC's, heard {@link #SHOT} blocks
 * (a suppressed TaCZ gun's {@link #SHOT_SUPPRESSED}).</li>
 * <li><b>Monsters</b> ({@link #voice}, from {@code EntityVoiceMixin}): a monster's sound played at {@link #LOUD_VOLUME} or louder,
 * or any from the loud kinds ({@link #LOUD_MONSTERS}: a ravager, a warden, a ghast...), heard {@link #MONSTER} blocks, once every
 * {@link #MONSTER_GAP} ticks a monster.</li>
 * <li><b>Crashing blocks</b> ({@link #broken}, from {@link Awareness#heard}): a block a monster breaks (a zombie through a door, a
 * ravager through the hedges; not an enderman's quiet lift), or a player tearing down {@link #CRASH_BLOCKS} blocks within
 * {@link #CRASH_TICKS} ticks, heard {@link #CRASH} blocks. A farmer at his crops is no crash.</li>
 * </ul>
 * Noises close together (within {@link #SAME_NEAR} blocks and {@link #SAME_TICKS} ticks) count once. Explosions keep their own
 * reach ({@link BlastFright}).
 */
public final class Uproar {
	/** How far (blocks) each noise sends villagers running and brings guards. */
	static final double SHOT = 32.0, SHOT_SUPPRESSED = 8.0, MONSTER = 24.0, CRASH = 20.0;
	/** A monster's sound this loud (1: an ordinary mob's) is loud. */
	static final float LOUD_VOLUME = 2.0F;
	/** The loud kinds: {@code jaymoskingdoms:loud_monsters}. */
	public static final TagKey<EntityType<?>> LOUD_MONSTERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("loud_monsters"));
	static final int MONSTER_GAP = 100;
	/** A player tearing down this many blocks within this many ticks, within {@link #CRASH_NEAR} blocks of the first, crashes. */
	static final int CRASH_BLOCKS = 8, CRASH_TICKS = 40;
	static final double CRASH_NEAR = 8.0;
	static final double SAME_NEAR = 12.0;
	static final long SAME_TICKS = 20L;

	private record Breaking(Vec3 at, long since, int count) {
	}

	private static final Map<UUID, Breaking> BREAKING = new HashMap<>();
	private static final Map<Entity, Long> LAST_VOICE = new WeakHashMap<>();
	private static @Nullable ServerLevel lastLevel;
	private static Vec3 lastAt = Vec3.ZERO;
	private static long lastTick = Long.MIN_VALUE;

	private Uproar() {
	}

	/** A gun went off at {@code at} ({@code suppressed}: a TaCZ gun with a suppressor). */
	public static void shot(ServerLevel level, Vec3 at, boolean suppressed, @Nullable Entity shooter) {
		loud(level, at, suppressed ? SHOT_SUPPRESSED : SHOT, shooter);
	}

	/** {@code entity} made {@code sound} at {@code volume}: a monster's loud one is an uproar. */
	public static void voice(Entity entity, SoundEvent sound, float volume) {
		if (!(entity instanceof Enemy) || !(entity.level() instanceof ServerLevel level) || entity.isSilent()) {
			return;
		}
		if (volume < LOUD_VOLUME && !entity.getType().builtInRegistryHolder().is(LOUD_MONSTERS)) {
			return;
		}
		long now = level.getGameTime();
		Long last = LAST_VOICE.get(entity);
		if (last != null && now - last < MONSTER_GAP) {
			return;
		}
		LAST_VOICE.put(entity, now);
		loud(level, entity.position(), MONSTER, entity);
	}

	/** A block was broken at {@code at} by {@code source} (or by nobody we know of). */
	public static void broken(ServerLevel level, Vec3 at, @Nullable Entity source) {
		if (source instanceof Enemy && !"minecraft:enderman".equals(BuiltInRegistries.ENTITY_TYPE.getKey(source.getType()).toString())) {
			loud(level, at, CRASH, source);
			return;
		}
		if (!(source instanceof ServerPlayer player)) {
			// (a farmer at his crops, a sheep at the grass: everyday work, no crash)
			return;
		}
		long now = level.getGameTime();
		Breaking b = BREAKING.get(player.getUUID());
		if (b == null || now - b.since > CRASH_TICKS || b.at.distanceToSqr(at) > CRASH_NEAR * CRASH_NEAR) {
			BREAKING.put(player.getUUID(), new Breaking(at, now, 1));
			return;
		}
		if (b.count + 1 >= CRASH_BLOCKS) {
			BREAKING.remove(player.getUUID());
			loud(level, at, CRASH, player);
		} else {
			BREAKING.put(player.getUUID(), new Breaking(b.at, b.since, b.count + 1));
		}
	}

	/** A loud noise at {@code at}, heard {@code reach} blocks: villagers run, guards come. */
	static void loud(ServerLevel level, Vec3 at, double reach, @Nullable Entity source) {
		long now = level.getGameTime();
		if (level == lastLevel && now - lastTick < SAME_TICKS && at.distanceToSqr(lastAt) < SAME_NEAR * SAME_NEAR) {
			return;
		}
		lastLevel = level;
		lastAt = at;
		lastTick = now;
		Frights.blast(level, at, reach);
		ServerPlayer player = source instanceof ServerPlayer p ? p : null;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(at, at).inflate(reach),
			m -> m != source && m.isAlive() && m.getTarget() == null && !m.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
				&& m.distanceToSqr(at) <= reach * reach && guard(m))) {
			if (Footsteps.guard(mob)) {
				Footsteps.heard(level, mob, player, at, reach, reach - Math.sqrt(mob.distanceToSqr(at)) + Footsteps.COME_LOUDNESS, Hearing.Kind.CALL);
			} else if (!mob.isSleeping()) {
				// one of MCA's own guards: over to see
				mob.getLookControl().setLookAt(at.x, at.y, at.z);
				mob.getNavigation().moveTo(at.x, at.y, at.z, Footsteps.COME_SPEED);
			}
		}
	}

	/** A realm's or camp's guard or archer, or one of MCA's own village guards. */
	private static boolean guard(Mob mob) {
		return Footsteps.guard(mob) || mob instanceof Villager v && McaCompat.isGuard(v);
	}
}
