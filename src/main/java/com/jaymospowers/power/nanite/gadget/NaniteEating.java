package com.jaymospowers.power.nanite.gadget;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.seed.SeedPayloads;
import com.jaymospowers.power.nanite.seed.SeedServer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The world's side of the Naniteball (see NaniteballRules): the creatures its nanites are eating at, and the blocks they're
 * eating away. A coat bites every half second until it's done (or fire burns it off). A block cracks a little more as
 * the nanites work at it, then turns into churning nanites and dissolves, dropping what it was made of, the way a
 * Nanite Digger's blocks do.
 */
public final class NaniteEating {
	private NaniteEating() {
	}

	/** A creature (or player) the nanites are eating at. */
	private static final class Coat {
		@Nullable UUID by;
		int age;
		/** Ticks since fire caught it (-1: it hasn't). */
		int burning = -1;

		Coat(final @Nullable UUID by) {
			this.by = by;
		}
	}

	/** A block the nanites are eating away. */
	private static final class Eat {
		final ServerLevel level;
		final BlockPos pos;
		BlockState state;
		final @Nullable UUID by;
		/** Who's "breaking" it, as far as the game's cracks go (a number of our own, never a creature's). */
		final int breaker;
		int ticks;
		int total;
		int stage = -1;

		Eat(final ServerLevel level, final BlockPos pos, final BlockState state, final @Nullable UUID by, final int breaker, final int total) {
			this.level = level;
			this.pos = pos;
			this.state = state;
			this.by = by;
			this.breaker = breaker;
			this.total = total;
		}
	}

	private static final Map<LivingEntity, Coat> COATS = new HashMap<>();
	private static final List<Eat> EATS = new ArrayList<>();
	private static int nextBreaker;

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(NaniteEating::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear());
	}

	// ---------------------------------------------------------------- hits

	/** A Naniteball hit a creature (or a player): it gets a coat, and in water every creature in it nearby gets one too. */
	static void hitCreature(final ServerLevel level, final Entity hit, final @Nullable Entity by, final Vec3 at, final boolean underwater) {
		SeedServer.effect(level, BlockPos.containing(at), SeedPayloads.Effect.NANITEBALL_HIT, (underwater ? 1 << 12 : 0) | within(at));
		if (NaniteballRules.coats(hit, by)) {
			coat(level, (LivingEntity) hit, by);
		}
		if (underwater) {
			spread(level, at, by, hit);
		}
	}

	/** Something else carrying nanites hit a creature (a nanite drowned's trident): the same as a Naniteball would. */
	public static void coatFrom(final ServerLevel level, final Entity hit, final @Nullable Entity by, final Vec3 at, final boolean underwater) {
		hitCreature(level, hit, by, at, underwater);
	}

	/** A Naniteball hit a block: the nanites start eating it (and in water, the blocks around it). */
	static void hitBlock(final ServerLevel level, final BlockPos pos, final @Nullable Entity by, final Vec3 at, final boolean underwater) {
		SeedServer.effect(level, BlockPos.containing(at), SeedPayloads.Effect.NANITEBALL_HIT, (underwater ? 1 << 12 : 0) | within(at));
		for (BlockPos eaten : NaniteballRules.eaten(pos, underwater)) {
			eat(level, eaten, by);
		}
		if (underwater) {
			spread(level, at, by, null);
		}
	}

	/** Just the burst where it hit (nothing gets eaten). */
	static void splat(final ServerLevel level, final Vec3 at, final boolean underwater) {
		SeedServer.effect(level, BlockPos.containing(at), SeedPayloads.Effect.NANITEBALL_HIT, (underwater ? 1 << 12 : 0) | within(at));
	}

	/** In water, the water carries the nanites on to every creature in it this near. */
	private static void spread(final ServerLevel level, final Vec3 at, final @Nullable Entity by, final @Nullable Entity hit) {
		SeedServer.effect(level, BlockPos.containing(at), SeedPayloads.Effect.NANITEBALL_SPREAD,
			(int) Math.round(NaniteballRules.SPREAD * 10.0) << 12 | within(at));
		level.playSound(null, at.x, at.y, at.z, NanoSounds.SCATTER, SoundSource.NEUTRAL, 0.6F, 0.7F + level.getRandom().nextFloat() * 0.15F);
		final AABB area = new AABB(at, at).inflate(NaniteballRules.SPREAD);
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, area, e -> e != hit && e.isInWater()
			&& e.getBoundingBox().getCenter().distanceTo(at) <= NaniteballRules.SPREAD && NaniteballRules.coats(e, by))) {
			coat(level, other, by);
		}
	}

	/** Puts a coat of nanites on it (or starts its coat over: they don't add up). */
	private static void coat(final ServerLevel level, final LivingEntity target, final @Nullable Entity by) {
		final Coat coat = COATS.get(target);
		final UUID who = by != null ? by.getUUID() : null;
		if (coat == null) {
			COATS.put(target, new Coat(who));
		} else {
			coat.by = who;
			coat.age = 0;
			coat.burning = -1;
		}
		SeedServer.effect(level, target.blockPosition(), SeedPayloads.Effect.NANITEBALL_COATED, target.getId());
	}

	/** The nanites start eating a block, if they can take it apart and the thrower may break it here. */
	private static void eat(final ServerLevel level, final BlockPos pos, final @Nullable Entity by) {
		if (!level.isLoaded(pos) || level.isOutsideBuildHeight(pos)) {
			return;
		}
		final BlockState state = level.getBlockState(pos);
		if (!NaniteDiggerBlockEntity.diggable(level, pos, state)) {
			return;
		}
		if (by instanceof ServerPlayer player && (!level.mayInteract(player, pos) || player.blockActionRestricted(level, pos, player.gameMode()))) {
			return;
		}
		for (Eat eat : EATS) {
			if (eat.level == level && eat.pos.equals(pos)) {
				// already being eaten: another ball's nanites halve what's left to go
				eat.total = eat.ticks + Math.max(1, (eat.total - eat.ticks) / 2);
				return;
			}
		}
		nextBreaker = (nextBreaker + 1) % 1_000_000;
		final Eat eat = new Eat(level, pos.immutable(), state, by != null ? by.getUUID() : null, -1_000_000 - nextBreaker,
			NaniteballRules.eatTicks(state.getDestroySpeed(level, pos)));
		EATS.add(eat);
		SeedServer.effect(level, pos, SeedPayloads.Effect.NANITEBALL_EATING, 0);
	}

	/** Still the same block, as far as eating it goes (the same kind, or dirt that grass grew over, or the other way)? */
	private static boolean sameBlock(final BlockState now, final BlockState was) {
		return now.getBlock() == was.getBlock() || now.is(net.minecraft.tags.BlockTags.DIRT) && was.is(net.minecraft.tags.BlockTags.DIRT);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(final MinecraftServer server) {
		final Iterator<Map.Entry<LivingEntity, Coat>> coats = COATS.entrySet().iterator();
		while (coats.hasNext()) {
			final Map.Entry<LivingEntity, Coat> entry = coats.next();
			final LivingEntity target = entry.getKey();
			final Coat coat = entry.getValue();
			if (target.isRemoved() || !target.isAlive() || !(target.level() instanceof ServerLevel level)) {
				coats.remove();
				continue;
			}
			if (target.isInLava()) {
				// lava burns the nanites up at once
				fizz(level, target.getBoundingBox().getCenter(), target);
				coats.remove();
				continue;
			}
			if (coat.burning < 0 && target.isOnFire()) {
				// fire catches them: they burn off over a second, flying off as embers (still biting until they're gone)
				coat.burning = 0;
				SeedServer.effect(level, target.blockPosition(), SeedPayloads.Effect.NANITEBALL_BURN, target.getId());
				final Vec3 middle = target.getBoundingBox().getCenter();
				level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.3F, 1.7F + level.getRandom().nextFloat() * 0.2F);
			}
			if (NaniteballRules.bites(coat.age)) {
				bite(level, target, coat);
				if (!target.isAlive()) {
					coats.remove();
					continue;
				}
			}
			if (coat.burning >= 0) {
				if (coat.burning % 4 == 0) {
					fallback(level, target.getBoundingBox().getCenter(), target.getBbWidth() * 0.4, target.getBbHeight() * 0.35, 3, ParticleTypes.SMALL_FLAME);
				}
				if (++coat.burning >= NaniteballRules.BURN_TICKS) {
					coats.remove();
					continue;
				}
			} else if (coat.age % 4 == 0 && coat.age < NaniteballRules.COAT_TICKS) {
				SeedServer.effect(level, target.blockPosition(), SeedPayloads.Effect.NANITEBALL_COATED, target.getId());
				fallback(level, target.getBoundingBox().getCenter(), target.getBbWidth() * 0.4, target.getBbHeight() * 0.35, 3, null);
			}
			if (++coat.age > NaniteballRules.COAT_TICKS) {
				coats.remove();
			}
		}
		final Iterator<Eat> eats = EATS.iterator();
		while (eats.hasNext()) {
			final Eat eat = eats.next();
			final ServerLevel level = eat.level;
			final BlockState now = level.isLoaded(eat.pos) ? level.getBlockState(eat.pos) : null;
			if (now != eat.state) {
				if (now != null && sameBlock(now, eat.state)) {
					eat.state = now; // (it only changed a little: a lamp went on, grass spread onto the dirt...)
				} else {
					// someone broke it first, or it's something else now
					level.destroyBlockProgress(eat.breaker, eat.pos, -1);
					eats.remove();
					continue;
				}
			}
			eat.ticks++;
			final int stage = Math.min(9, eat.ticks * 10 / eat.total);
			if (stage != eat.stage) {
				eat.stage = stage;
				level.destroyBlockProgress(eat.breaker, eat.pos, stage);
			}
			if (eat.ticks % 5 == 0) {
				SeedServer.effect(level, eat.pos, SeedPayloads.Effect.NANITEBALL_EATING, eat.ticks * 100 / eat.total);
				fallback(level, Vec3.atCenterOf(eat.pos), 0.5, 0.5, 2, null);
			}
			if (eat.ticks % 20 == 10) {
				level.playSound(null, eat.pos, NanoSounds.SWARM, SoundSource.BLOCKS, 0.12F, 1.5F + level.getRandom().nextFloat() * 0.3F);
			}
			if (eat.ticks >= eat.total) {
				// eaten through: it turns to churning nanites and dissolves, the way a Nanite Digger's blocks do
				level.destroyBlockProgress(eat.breaker, eat.pos, -1);
				eats.remove();
				NaniteDiggerBlockEntity.infect(level, eat.pos, eat.by);
			}
		}
	}

	/** A bite: half a heart, from whoever threw it (no knockback: see the damage type's tags). */
	private static void bite(final ServerLevel level, final LivingEntity target, final Coat coat) {
		final Entity by = coat.by != null ? level.getEntity(coat.by) : null;
		final DamageSource source = com.jaymospowers.power.nanite.NanoDamage.of(level, com.jaymospowers.power.nanite.NanoDamage.NANITES, null, by);
		target.hurtServer(level, source, NaniteballRules.BITE_DAMAGE);
	}

	/** Fire or lava burning the nanites off (on {@code entity}, or a ball flying into lava when it's null). */
	static void fizz(final ServerLevel level, final Vec3 at, final @Nullable Entity entity) {
		SeedServer.effect(level, BlockPos.containing(at), SeedPayloads.Effect.NANITEBALL_FIZZ, entity != null ? entity.getId() : -1);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 8, 0.2, 0.2, 0.2, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.35F, 1.6F + level.getRandom().nextFloat() * 0.3F);
	}

	/** Anyone whose game doesn't have the mod still sees something: grey specks where the nanites are (or these). */
	private static void fallback(final ServerLevel level, final Vec3 at, final double spreadSide, final double spreadUp, final int count,
		final net.minecraft.core.particles.@Nullable ParticleOptions particle) {
		net.minecraft.core.particles.ParticleOptions shown = particle;
		for (ServerPlayer watcher : PlayerLookup.around(level, at, 48.0)) {
			if (!ServerPlayNetworking.canSend(watcher, SeedPayloads.Effect.TYPE)) {
				if (shown == null) {
					shown = new DustParticleOptions(0x5A646E, 0.7F);
				}
				level.sendParticles(watcher, shown, false, false, at.x, at.y, at.z, count, spreadSide, spreadUp, spreadSide, 0.0);
			}
		}
	}

	/** Where in its block a spot is, in sixteenths across, up and along (for the looks, which only get the block: see SeedLook.within). */
	private static int within(final Vec3 at) {
		final int x = Math.clamp((long) Math.floor((at.x - Math.floor(at.x)) * 16.0), 0, 15);
		final int y = Math.clamp((long) Math.floor((at.y - Math.floor(at.y)) * 16.0), 0, 15);
		final int z = Math.clamp((long) Math.floor((at.z - Math.floor(at.z)) * 16.0), 0, 15);
		return x << 8 | y << 4 | z;
	}

	/** Everything stops (the world is closing). */
	private static void clear() {
		for (Eat eat : EATS) {
			eat.level.destroyBlockProgress(eat.breaker, eat.pos, -1);
		}
		EATS.clear();
		COATS.clear();
	}

	/** Is the nanites' coat on this creature (tests), and how long has it had it (ticks), or -1? */
	public static int coatAge(final LivingEntity entity) {
		final Coat coat = COATS.get(entity);
		return coat == null ? -1 : coat.age;
	}

	/** How many blocks are being eaten right now (tests). */
	public static int eating() {
		return EATS.size();
	}

	/** Which blocks are being eaten right now (tests). */
	public static List<BlockPos> eatingAt() {
		final List<BlockPos> at = new ArrayList<>();
		for (Eat eat : EATS) {
			at.add(eat.pos);
		}
		return at;
	}
}
