package com.jaymospowers.power.nanite.mob;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.gamerules.GameRules;
import org.jspecify.annotations.Nullable;

/**
 * Nanite-touched mobs (Nanotech Body's): the same mob, but some of it is loose cubes (with a few glints pulsing from black
 * to amethyst, the corruption in wild nanites), its name stays its own, it has a trick or two of its own (see
 * NaniteMobTricks, NaniteAbilities), and it may drop Seed Nanites; an animal's nanites more often leave iron nuggets.
 * None come into the world on their own (Andy's nanite mob picks s1): wild nanites fall from the sky and spread mob to
 * mob, the way our symbiotes do. Whether a mob is one is saved with it, and copied to what it turns into (a cured zombie
 * villager, a zombie that drowns...). When one dies, a third of the time (an animal, a fifth) its nanites leave it and fly
 * into another mob nearby, which is a nanite mob from then on.
 */
public final class NaniteMobs {
	private NaniteMobs() {
	}

	/** Is this mob nanite-touched (no value: not decided)? Saved with it, and everyone's game knows (they draw it). */
	public static final AttachmentType<Boolean> NANITE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_mob"),
		builder -> builder
			.persistent(com.mojang.serialization.Codec.BOOL)
			.copyOnDeath()
			.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all())
	);
	/**
	 * The chance one drops Seed Nanites when it dies, and how much more each level of Looting adds (a monster 0.15
	 * and 0.05, an animal 0.06 and 0.03). An animal that
	 * drops none leaves iron nuggets about half the time.
	 */
	public static final double DROP_CHANCE = 0.15;
	public static final double ANIMAL_DROP_CHANCE = 0.06;
	public static final double ANIMAL_DROP_PER_LOOTING = 0.03;
	public static final double ANIMAL_NUGGET_CHANCE = 0.5;
	public static final double DROP_PER_LOOTING = 0.05;
	/** Nanite animals run faster (a fifth faster: they get away a little better). */
	public static final double ANIMAL_SPEED = 0.2;
	/**
	 * When one dies, its nanites leave it and fly into another mob nearby this often (a third of the time), from
	 * this far at most (blocks), at this speed (blocks a tick). Not settable in a world; tests set the chance to be sure.
	 */
	public static double JUMP_CHANCE = 1.0 / 3.0;
	/** An animal's nanites leave it less often: one time in five. */
	public static double ANIMAL_JUMP_CHANCE = 0.2;
	public static final double JUMP_RANGE = 8.0;
	public static final double JUMP_SPEED = 0.5;
	/**
	 * The cubes' colors on the way: wild nanites' amethyst and the near-black they pulse down to (Andy: wild nanites
	 * pulse from black to amethyst, the corruption in them), and their grey.
	 */
	public static final int AMETHYST = 0xA861FF;
	public static final int BLACK = 0x1A0F24;
	private static final int GREY = 0x8E9BA3;

	/** Nanites on their way from a mob that died to another (a nanite mob once they're in it). */
	private record Jump(ServerLevel level, net.minecraft.world.phys.Vec3 from, Mob host, long start, int ticks,
		com.jaymospowers.power.nanite.wild.@Nullable WildStrain strain) {
	}

	private static final java.util.List<Jump> JUMPS = new java.util.ArrayList<>();
	private static final Identifier ANIMAL_SPEED_ID = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_speed");

	public static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register(NaniteMobs::died);
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> jumping());
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> JUMPS.clear());
		NaniteMobTricks.init();
		NaniteAbilities.init();
		NaniteEggs.init();
		NaniteLoot.init();
		Swarms.init();
	}

	/** Is this a nanite mob? */
	public static boolean is(final @Nullable Entity entity) {
		return entity != null && Boolean.TRUE.equals(entity.getAttached(NANITE));
	}

	/** Makes it a nanite mob (or not), with what goes with it. */
	public static void set(final Mob mob, final boolean nanite) {
		mob.setAttached(NANITE, nanite);
		traits(mob);
	}

	/** The numbers a nanite mob's abilities change (all taken off again if it isn't one). */
	private static final Identifier TRAIT_ID = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_trait");

	/** Puts a mob's nanite numbers right: added if it's a nanite mob and they're missing, taken off if it isn't. */
	public static void traits(final Mob mob) {
		final boolean nanite = is(mob);
		final var speed = mob.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			final boolean wants = nanite && (mob instanceof Animal || mob instanceof net.minecraft.world.entity.monster.zombie.Drowned);
			if (wants != speed.hasModifier(ANIMAL_SPEED_ID)) {
				speed.removeModifier(ANIMAL_SPEED_ID);
				if (wants) {
					// (animals get away better; a drowned swims faster)
					speed.addPermanentModifier(new AttributeModifier(ANIMAL_SPEED_ID, ANIMAL_SPEED, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
				}
			}
		}
		// spring legs; a pig that steps up whole blocks; a faster vindicator; a tougher brute; harder-hitting hoglins;
		// quicker flyers
		trait(mob, Attributes.JUMP_STRENGTH, nanite && mob instanceof net.minecraft.world.entity.animal.equine.AbstractHorse, 0.35,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		trait(mob, Attributes.STEP_HEIGHT, nanite && mob instanceof net.minecraft.world.entity.animal.pig.Pig, 0.5, AttributeModifier.Operation.ADD_VALUE);
		trait(mob, Attributes.MOVEMENT_SPEED, nanite && mob instanceof net.minecraft.world.entity.monster.illager.Vindicator, 0.3,
			AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
		trait(mob, Attributes.ARMOR, nanite && mob instanceof net.minecraft.world.entity.monster.piglin.PiglinBrute, 6.0, AttributeModifier.Operation.ADD_VALUE);
		final boolean hoglin = mob instanceof net.minecraft.world.entity.monster.hoglin.Hoglin || mob instanceof net.minecraft.world.entity.monster.Zoglin;
		trait(mob, Attributes.ATTACK_KNOCKBACK, nanite && hoglin, 0.8, AttributeModifier.Operation.ADD_VALUE);
		trait(mob, Attributes.ATTACK_DAMAGE, nanite && hoglin, 2.0, AttributeModifier.Operation.ADD_VALUE);
		final boolean flyer = mob instanceof net.minecraft.world.entity.animal.allay.Allay || mob instanceof net.minecraft.world.entity.animal.happyghast.HappyGhast;
		trait(mob, Attributes.FLYING_SPEED, nanite && flyer, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
	}

	private static void trait(final Mob mob, final net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, final boolean wants,
		final double amount, final AttributeModifier.Operation operation) {
		final var instance = mob.getAttribute(attribute);
		if (instance == null || wants == instance.hasModifier(TRAIT_ID)) {
			return;
		}
		instance.removeModifier(TRAIT_ID);
		if (wants) {
			instance.addPermanentModifier(new AttributeModifier(TRAIT_ID, amount, operation));
		}
	}

	/**
	 * Can this kind of mob be one? (Not bosses, nor the warden: they're meant to be what they are; nor any of the mod's own
	 * creatures: all nanites already, known by the nanites' namespace in their id, so a new one is never missed.)
	 */
	public static boolean canBe(final Mob mob) {
		return !(mob instanceof EnderDragon || mob instanceof WitherBoss || mob instanceof Warden
			|| NaniteBody.MOD_ID.equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getNamespace()));
	}

	/** One died: a nanite mob may drop Seed Nanites (more likely with Looting), if the world lets mobs drop things. */
	private static void died(final LivingEntity entity, final net.minecraft.world.damagesource.DamageSource source) {
		if (!is(entity) || !(entity.level() instanceof ServerLevel level)) {
			return;
		}
		// a third of the time its nanites leave it for another mob nearby (drops or not); an animal's, a fifth
		final boolean animal = !(entity instanceof net.minecraft.world.entity.monster.Enemy);
		if (entity.getRandom().nextDouble() < (animal ? ANIMAL_JUMP_CHANCE : JUMP_CHANCE)) {
			jump(level, entity);
		}
		if (!level.getGameRules().get(GameRules.MOB_DROPS)) {
			return;
		}
		int looting = 0;
		if (source.getEntity() instanceof LivingEntity killer) {
			looting = EnchantmentHelper.getEnchantmentLevel(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING), killer);
		}
		if (entity.getRandom().nextDouble() < (animal ? ANIMAL_DROP_CHANCE + ANIMAL_DROP_PER_LOOTING * looting : DROP_CHANCE + DROP_PER_LOOTING * looting)) {
			entity.spawnAtLocation(level, new ItemStack(NanoItems.SEED_NANITES, 1 + entity.getRandom().nextInt(2 + looting)));
			// unlike any other drop: a little burst of amethyst cubes and a soft chime, so you notice something odd fell
			level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(AMETHYST, 1.1F), entity.getX(), entity.getY() + 0.4, entity.getZ(),
				16, 0.3, 0.25, 0.3, 0.02);
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
				net.minecraft.sounds.SoundSource.NEUTRAL, 0.9F, 1.7F);
		} else if (animal && entity.getRandom().nextDouble() < ANIMAL_NUGGET_CHANCE) {
			// an animal's nanites mostly leave a little iron: what they'd made of it
			entity.spawnAtLocation(level, new ItemStack(net.minecraft.world.item.Items.IRON_NUGGET, 1 + entity.getRandom().nextInt(3 + looting)));
		}
	}

	/**
	 * Its nanites leave it: a puff of cubes where it died, and they're on their way to the nearest mob within reach that
	 * could take them (the same mobs a swarm can sink into: plain, alive, not a boss, not someone's pet). None near: they
	 * just scatter.
	 */
	private static void jump(final ServerLevel level, final LivingEntity dead) {
		final net.minecraft.world.phys.Vec3 from = dead.getBoundingBox().getCenter();
		Mob host = null;
		double nearest = JUMP_RANGE * JUMP_RANGE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(JUMP_RANGE), mob -> mob != dead && NaniteSwarm.hostFor(mob))) {
			final double distance = mob.getBoundingBox().getCenter().distanceToSqr(from);
			if (distance <= nearest) {
				host = mob;
				nearest = distance;
			}
		}
		if (host == null) {
			return;
		}
		final int ticks = Math.max(8, Math.min(20, (int) Math.round(Math.sqrt(nearest) / JUMP_SPEED)));
		JUMPS.add(new Jump(level, from, host, level.getGameTime(), ticks, com.jaymospowers.power.nanite.wild.WildNanites.strain(dead)));
		level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(AMETHYST, 1.0F), from.x, from.y, from.z, 14, 0.25, 0.3, 0.25, 0.02);
		level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(GREY, 1.0F), from.x, from.y, from.z, 10, 0.25, 0.3, 0.25, 0.02);
		level.playSound(null, from.x, from.y, from.z, com.jaymospowers.power.nanite.NanoSounds.SCATTER, net.minecraft.sounds.SoundSource.NEUTRAL, 0.7F, 1.3F);
	}

	/** Every tick: the nanites on their way fly on, in a low arc, and go into their mob when they get there. */
	private static void jumping() {
		if (JUMPS.isEmpty()) {
			return;
		}
		for (java.util.Iterator<Jump> it = JUMPS.iterator(); it.hasNext(); ) {
			final Jump jump = it.next();
			final Mob host = jump.host;
			if (!host.isAlive() || host.isRemoved() || host.level() != jump.level) {
				it.remove(); // (it died or went somewhere else first: they scatter)
				continue;
			}
			final long age = jump.level.getGameTime() - jump.start;
			final net.minecraft.world.phys.Vec3 to = host.getBoundingBox().getCenter();
			final double t = Math.min(1.0, (double) age / jump.ticks);
			final net.minecraft.world.phys.Vec3 at = jump.from.lerp(to, t).add(0.0, Math.sin(Math.PI * t) * 1.2, 0.0);
			final int lit = jump.strain != null ? jump.strain.color : AMETHYST;
			jump.level.sendParticles(new net.minecraft.core.particles.DustParticleOptions((jump.level.getGameTime() / 6) % 2 == 0 ? lit : BLACK, 0.9F), at.x, at.y, at.z, 5, 0.12, 0.12, 0.12, 0.0);
			jump.level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(GREY, 0.8F), at.x, at.y, at.z, 3, 0.16, 0.16, 0.16, 0.0);
			if (age < jump.ticks) {
				continue;
			}
			it.remove();
			if (NaniteSwarm.hostFor(host)) {
				set(host, true);
				// (wild nanites stay wild: their strain goes on with them)
				com.jaymospowers.power.nanite.wild.WildNanites.setStrain(host, jump.strain);
				com.jaymospowers.power.nanite.seed.SeedServer.effect(jump.level, BlockPos.containing(to), com.jaymospowers.power.nanite.seed.SeedPayloads.Effect.NANITEBALL_HIT, 0);
				jump.level.playSound(null, host.getX(), host.getY(), host.getZ(), com.jaymospowers.power.nanite.NanoSounds.GATHER, net.minecraft.sounds.SoundSource.NEUTRAL, 0.8F, 1.0F);
			}
		}
	}
}
