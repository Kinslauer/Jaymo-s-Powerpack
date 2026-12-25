package com.jaymospowers.power.nanite.mob;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.armadillo.Armadillo;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.cow.AbstractCow;
import net.minecraft.world.entity.animal.dolphin.Dolphin;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.feline.Ocelot;
import net.minecraft.world.entity.animal.fox.Fox;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.animal.squid.GlowSquid;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.animal.turtle.Turtle;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Strider;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.LargeFireball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownLingeringPotion;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownSplashPotion;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumables;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.consume_effects.RemoveStatusEffectsConsumeEffect;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What makes a nanite mob more than a mob with cubes on: each kind gets an ability that's what that animal or monster
 * already does, made better by its nanites (a sheep's wool changes color like a chameleon's skin, a pig roots up
 * more than truffles, a cat really does have nine lives, an enderman throws the block it's carrying...). The older
 * tricks (a zombie digging under, a spider's strand, a slime swallowing drops, snowballs, a drowned's trident) are in
 * NaniteMobTricks. Everything here happens on the server.
 *
 * Also here: making them yourself (Seed Nanites used on a mob) and Nanite Milk.
 */
public final class NaniteAbilities {
	private NaniteAbilities() {
	}

	/** For the tests: every chance comes up (so each ability can be checked without waiting on luck). */
	public static boolean always;

	/** A nanite cat's lives left (it starts with eight more after the first), saved with it. */
	public static final AttachmentType<Integer> LIVES = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_lives"), builder -> builder.persistent(com.mojang.serialization.Codec.INT));
	/** A nanite zombie that already pulled itself back together once (it won't again). */
	public static final AttachmentType<Boolean> ROSE = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_rose"), builder -> builder.persistent(com.mojang.serialization.Codec.BOOL));
	/** A nanite sheep someone dyed: it keeps that color instead of matching the ground. */
	public static final AttachmentType<Boolean> OWN_COLOR = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_own_color"), builder -> builder.persistent(com.mojang.serialization.Codec.BOOL)
			// (everyone's game knows, to leave a dyed sheep's wool alone, see SheepWool)
			.syncWith(net.minecraft.network.codec.ByteBufCodecs.BOOL, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));
	/**
	 * A nanite sheep hiding, until when (game time): it holds still with its head down as if grazing, and its wool
	 * takes on the ground all round it (see SheepWool, in everyone's game). Mobs more than HIDE_SEEN blocks away lose track
	 * of it (see hidden). Not saved: a sheep that's loaded again has stopped hiding.
	 */
	public static final AttachmentType<Long> HIDING = AttachmentRegistry.create(
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_hiding"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));
	/** The chance a hurt nanite sheep hides, after a dash this long (ticks); how long it hides; how close something must be to still see it (blocks). */
	public static final float HIDE_CHANCE = 0.5F;
	public static final int HIDE_AFTER = 30;
	public static final int HIDE_FOR = 120;
	public static final double HIDE_SEEN = 4.0;
	/** Hurt nanite sheep about to hide (when), and what scared each one. */
	private static final Map<Sheep, Long> HIDE_AT = new WeakHashMap<>();
	private static final Map<Sheep, Entity> SCARED_BY = new WeakHashMap<>();
	/**
	 * The trouble each nanite sheep has seen coming (it reacts once to each), how often it looks, and how near
	 * trouble is before it's noticed (blocks): a mob after it; a player with a weapon out coming at it, running, walking up
	 * or creeping up crouched.
	 */
	private static final Map<Sheep, Entity> SENSED = new WeakHashMap<>();
	private static final int SENSE_EVERY = 10;
	private static final double SENSE_MOB = 12.0;
	private static final double SENSE_RUNNING = 8.0;
	private static final double SENSE_WALKING = 4.5;
	private static final double SENSE_CREEPING = 2.0;
	private static final Identifier HIDING_ID = Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_hiding");

	/** A cat's lives on top of its first, and the damage that's too much to come back from anyway (/kill, the void). */
	public static final int CAT_LIVES = 8;
	/** Sheared, a nanite sheep's wool grows back about this often, in chances each 5 seconds (one in four: about 20 s). */
	public static final float SHEEP_REGROW = 0.25F;
	/** A pig roots something up about once in this many seconds (on grass or dirt). */
	public static final int PIG_EVERY = 120;
	/** A hen lays an iron nugget instead of an egg this often. */
	public static final float HEN_NUGGET = 0.25F;
	/** A wolf pounces from this far (blocks), and waits this long between pounces (ticks). */
	public static final double POUNCE_NEAR = 3.5;
	public static final double POUNCE_FAR = 8.5;
	public static final int POUNCE_EVERY = 50;
	/** Turtles and armadillos shed a scute about once in this many seconds. */
	public static final int SCUTE_EVERY = 300;
	/** An enderman throws at most this often (ticks), from this far (blocks); and pulls you down at most this often. */
	public static final int THROW_EVERY = 70;
	public static final double THROW_NEAR = 4.0;
	public static final double THROW_FAR = 18.0;
	public static final int PULL_EVERY = 300;
	/** How high above an enderman you can stand before it pulls you down (blocks), within this far across. */
	public static final double PULL_ABOVE = 3.5;
	public static final double PULL_ACROSS = 10.0;
	/** A guided arrow turns toward its target at most this much a tick (degrees), for this long (ticks). */
	public static final float ARROW_TURN = 2.5F;
	public static final int ARROW_GUIDED = 80;
	/** A potion, fireball or shulker bullet splits into this many, spread this far apart (degrees). */
	public static final float SPLIT_SPREAD = 11.0F;
	/** How long a fox's decoy runs before it falls apart, and an evoker's swarms last (ticks). */
	public static final int DECOY_TICKS = 100;
	public static final int SUMMONED_TICKS = 600;
	/** A still creeper shows again when someone's this close (blocks): far enough to back off before it goes off. */
	public static final double CREEPER_SHOWS = 7.0;
	/** A rabbit pops up this far away (blocks). */
	public static final double BURROW_NEAR = 8.0;
	public static final double BURROW_FAR = 12.0;

	/** On the decoys and summoned swarms (they're gone after a while, and after a restart). */
	public static final String TEMPORARY = "jaymosnanites_temporary";
	/** On the extra potions, fireballs and bullets: they don't split again. */
	private static final String COPY = "jaymosnanites_copy";

	/** When each mob can do each thing again (game time), by its UUID and the thing. */
	private static final Map<String, Long> READY = new HashMap<>();
	/** Arrows from nanite skeletons, still steering. */
	private static final Set<AbstractArrow> GUIDED = Collections.newSetFromMap(new WeakHashMap<>());
	/** Decoys and summoned swarms, and when they go (game time). */
	private static final Map<Entity, Long> EXPIRES = new WeakHashMap<>();
	/** Things to do at the end of this tick (adding entities while another is being added is asking for trouble). */
	private static final List<Runnable> LATER = new ArrayList<>();
	/** Nanite slimes that just died (where, how big, when): their little ones come out of them a moment later. */
	private static final List<double[]> SPLITTING = new ArrayList<>();

	public static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HIDE_AT.clear();
			SCARED_BY.clear();
			SENSED.clear();
			READY.clear();
			GUIDED.clear();
			EXPIRES.clear();
			LATER.clear();
			SPLITTING.clear();
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register(NaniteAbilities::allowDeath);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(NaniteAbilities::allowDamage);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(NaniteAbilities::afterDamage);
		ServerLivingEntityEvents.AFTER_DEATH.register(NaniteAbilities::afterDeath);
		ServerEntityEvents.ENTITY_LOAD.register(NaniteAbilities::loaded);
		ServerTickEvents.END_SERVER_TICK.register(NaniteAbilities::serverTick);
		UseEntityCallback.EVENT.register(NaniteAbilities::use);
	}

	// ---------------------------------------------------------------- every tick, for each nanite mob

	/** One tick of a nanite mob (called from the mob's own tick, on the server). */
	public static void tick(final ServerLevel level, final Mob mob) {
		final long now = level.getGameTime();
		if (mob instanceof Sheep sheep) {
			sheep(level, sheep, now);
		} else if (mob instanceof Pig pig) {
			pig(level, pig, now);
		} else if (mob instanceof Chicken chicken) {
			chicken(level, chicken, now);
		} else if (mob instanceof Wolf wolf) {
			wolf(level, wolf, now);
		} else if (mob instanceof Parrot parrot) {
			parrot(level, parrot, now);
		} else if (mob instanceof Bat bat) {
			bat(level, bat, now);
		} else if (mob instanceof Bee bee) {
			bee(level, bee, now);
		} else if (mob instanceof IronGolem golem) {
			golem(golem, now);
		} else if (mob instanceof Dolphin dolphin) {
			dolphin(level, dolphin, now);
		} else if (mob instanceof Turtle || mob instanceof Armadillo) {
			scutes(level, mob, now);
		} else if (mob instanceof PolarBear bear) {
			bear(level, bear, now);
		} else if (mob instanceof Strider strider) {
			strider(strider, now);
		} else if (mob instanceof Enderman enderman) {
			enderman(level, enderman, now);
		} else if (mob instanceof Creeper creeper) {
			creeper(level, creeper, now);
		} else if (mob instanceof Phantom phantom) {
			phantom(phantom, now);
		} else if (mob instanceof Guardian guardian) {
			guardian(guardian);
		} else if (mob instanceof AbstractCubeMob slime) {
			slimeMerge(level, slime, now);
		}
	}

	/** Every so often (spread out over mobs by their ids, so they don't all look at once). */
	private static boolean every(final Entity entity, final long now, final int ticks) {
		return (now + entity.getId()) % ticks == 0;
	}

	/** Is this mob's next one ready (and if so, starts the wait for the one after)? */
	private static boolean ready(final Entity entity, final String what, final long now, final int wait) {
		final String key = entity.getUUID() + what;
		final Long at = READY.get(key);
		if (at != null && now < at) {
			return false;
		}
		READY.put(key, now + wait);
		if (READY.size() > 4096) {
			READY.values().removeIf(t -> t < now);
		}
		return true;
	}

	private static boolean chance(final Entity entity, final float p) {
		return always || entity.getRandom().nextFloat() < p;
	}

	/** A puff of nanite-blue specks (what the nanites doing something looks like). */
	public static void puff(final ServerLevel level, final Entity at, final int count) {
		level.sendParticles(new DustParticleOptions(0x5EE6F2, 0.9F), at.getX(), at.getY() + at.getBbHeight() * 0.5, at.getZ(), count,
			at.getBbWidth() * 0.4, at.getBbHeight() * 0.35, at.getBbWidth() * 0.4, 0.02);
	}

	// ---- sheep: wool the color of the ground under its hooves, hiding when hurt, and wool that grows back on its own

	private static void sheep(final ServerLevel level, final Sheep sheep, final long now) {
		hide(level, sheep, now);
		sense(level, sheep, now);
		if (every(sheep, now, 100) && sheep.isSheared() && !sheep.isBaby() && chance(sheep, SHEEP_REGROW)) {
			sheep.setSheared(false);
			puff(level, sheep, 14);
			level.playSound(null, sheep, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.7F, 1.4F);
		}
		// its wool's dye (what shearing it gives): the ground under its four hooves, mixed (see WoolMix). Everyone's
		// game draws the wool from the very pixels under them as it walks (see SheepWool); this is the dye nearest that.
		if (every(sheep, now, 40) && !Boolean.TRUE.equals(sheep.getAttached(OWN_COLOR))) {
			final WoolMix mix = new WoolMix();
			final double yaw = Math.toRadians(sheep.yBodyRot);
			final double forwardX = -Math.sin(yaw);
			final double forwardZ = Math.cos(yaw);
			final float size = sheep.getAgeScale();
			for (double[] hoof : HOOVES) {
				final double x = sheep.getX() + (forwardX * hoof[1] - forwardZ * hoof[0]) * size;
				final double z = sheep.getZ() + (forwardZ * hoof[1] + forwardX * hoof[0]) * size;
				final BlockPos below = BlockPos.containing(x, sheep.getY() - 0.01, z);
				final MapColor map = level.getBlockState(below).getMapColor(level, below);
				if (map != MapColor.NONE) {
					mix.add(map.col);
				}
			}
			final int rgb = mix.rgb();
			if (rgb >= 0) {
				final DyeColor dye = nearestDye(rgb);
				if (dye != sheep.getColor()) {
					sheep.setColor(dye);
				}
			}
		}
	}

	/** Where a sheep's hooves are (blocks from its middle: to its left, and forward), standing still. */
	private static final double[][] HOOVES = {{0.1875, 0.3125}, {-0.1875, 0.3125}, {0.1875, -0.4375}, {-0.1875, -0.4375}};

	/** A hurt nanite sheep: hiding, it's found and bolts; else, now and then, it dashes off and then hides. */
	private static void sheepHurt(final Sheep sheep, final @Nullable Entity attacker) {
		if (sheep.getAttached(HIDING) != null) {
			// found: it bolts (the hit just now set it panicking, the game's own way)
			sheep.removeAttached(HIDING);
			still(sheep, false);
			SCARED_BY.remove(sheep);
			return;
		}
		if (attacker == null || HIDE_AT.containsKey(sheep) || sheep.getRandom().nextFloat() >= HIDE_CHANCE) {
			return;
		}
		HIDE_AT.put(sheep, sheep.level().getGameTime() + HIDE_AFTER);
		SCARED_BY.put(sheep, attacker);
	}

	/**
	 * Trouble coming, before the hit: a nanite sheep that sees it reacts once, and not always the same way (the
	 * nanites keep it unpredictable): about half the time it freezes and blends in, the other half it bolts. With nothing
	 * after it, it never hides.
	 */
	private static void sense(final ServerLevel level, final Sheep sheep, final long now) {
		if (!every(sheep, now, SENSE_EVERY) || sheep.getAttached(HIDING) != null || HIDE_AT.containsKey(sheep)) {
			return;
		}
		final LivingEntity threat = danger(level, sheep);
		if (threat == null) {
			SENSED.remove(sheep);
			return;
		}
		if (threat == SENSED.get(sheep)) {
			return;
		}
		SENSED.put(sheep, threat);
		if (sheep.getRandom().nextFloat() < HIDE_CHANCE) {
			HIDE_AT.put(sheep, now); // (it freezes where it stands: no dash first, nothing's hit it yet)
			SCARED_BY.put(sheep, threat);
		} else {
			sheep.setLastHurtByMob(threat); // (it bolts, the game's own way, as if it had been hit)
		}
	}

	/**
	 * What's about to attack this sheep, if anything: the nearest mob after it, or a player coming at it with a
	 * weapon out or a bow or crossbow in hand, looking at it (noticed farther off running, nearer walking up, only close
	 * up creeping up crouched). Null: nothing (players in creative count; spectators don't).
	 */
	public static @Nullable LivingEntity danger(final ServerLevel level, final Sheep sheep) {
		LivingEntity nearest = null;
		double best = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, sheep.getBoundingBox().inflate(SENSE_MOB), one -> one != sheep && one.isAlive()
			&& one.getTarget() == sheep)) {
			final double away = mob.distanceToSqr(sheep);
			if (away < best) {
				best = away;
				nearest = mob;
			}
		}
		for (Player player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			final net.minecraft.world.item.ItemStack held = player.getMainHandItem();
			if (!held.has(DataComponents.WEAPON) && !(held.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem)) {
				continue;
			}
			final double reach = player.isCrouching() ? SENSE_CREEPING : player.isSprinting() ? SENSE_RUNNING : SENSE_WALKING;
			final double away = player.distanceToSqr(sheep);
			if (away > reach * reach || away >= best) {
				continue;
			}
			// (looking its way: within about 30 degrees of it)
			final net.minecraft.world.phys.Vec3 to = sheep.getBoundingBox().getCenter().subtract(player.getEyePosition()).normalize();
			if (player.getViewVector(1.0F).dot(to) < 0.86) {
				continue;
			}
			best = away;
			nearest = player;
		}
		return nearest;
	}

	/** A sheep's dash before it hides, and its hiding: holding still, head down, mobs losing track of it. */
	private static void hide(final ServerLevel level, final Sheep sheep, final long now) {
		final Long at = HIDE_AT.get(sheep);
		if (at != null && now >= at) {
			HIDE_AT.remove(sheep);
			if (sheep.isAlive() && sheep.onGround() && !sheep.isOnFire() && !sheep.isInWater() && !sheep.isPassenger() && !sheep.isLeashed()) {
				sheep.setAttached(HIDING, now + HIDE_FOR);
				still(sheep, true);
				sheep.setLastHurtByMob(null); // (it stops running: holding still is its way out now)
				sheep.getNavigation().stop();
				puff(level, sheep, 10);
				level.playSound(null, sheep, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 0.35F, 1.6F);
			} else {
				SCARED_BY.remove(sheep);
			}
		}
		final Long until = sheep.getAttached(HIDING);
		if (until == null) {
			return;
		}
		if (now >= until || !sheep.isAlive() || sheep.isOnFire() || sheep.isInWater() || sheep.isPassenger() || sheep.isLeashed()) {
			sheep.removeAttached(HIDING);
			still(sheep, false);
			// whatever scared it still close by: it bolts now; gone: it goes back to grazing
			final Entity scared = SCARED_BY.remove(sheep);
			if (scared instanceof LivingEntity threat && threat.isAlive() && threat.level() == level && threat.distanceToSqr(sheep) < 10.0 * 10.0) {
				sheep.setLastHurtByMob(threat);
			}
			return;
		}
		sheep.getNavigation().stop();
	}

	/** Holds a sheep still (its speed taken away while it hides), or lets it go again. */
	private static void still(final Sheep sheep, final boolean still) {
		final net.minecraft.world.entity.ai.attributes.AttributeInstance speed = sheep.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (still) {
			if (!speed.hasModifier(HIDING_ID)) {
				speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HIDING_ID, -1.0,
					net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		} else {
			speed.removeModifier(HIDING_ID);
		}
	}

	/** Has this mob lost track of a hiding nanite sheep (more than HIDE_SEEN blocks away)? Players see it, if they look. */
	public static boolean hidden(final LivingEntity looker, final LivingEntity target) {
		return target instanceof Sheep && !(looker instanceof Player) && !looker.level().isClientSide() && target.getAttached(HIDING) != null
			&& looker.distanceToSqr(target) > HIDE_SEEN * HIDE_SEEN;
	}

	/** Is this sheep hiding (for the tests)? */
	public static boolean hiding(final Sheep sheep) {
		return sheep.getAttached(HIDING) != null;
	}

	/** Makes a nanite sheep hide right away, as if it had been scared (for the tests). */
	public static void hideNow(final Sheep sheep, final @Nullable Entity scaredBy) {
		HIDE_AT.put(sheep, sheep.level().getGameTime());
		if (scaredBy != null) {
			SCARED_BY.put(sheep, scaredBy);
		}
	}

	/** Each dye's color, as wool shows it (white, orange, magenta, light blue, yellow, lime, pink, gray, light gray, cyan, purple, blue, brown, green, red, black). */
	private static final int[] DYE_RGB = {0xF9FFFE, 0xF9801D, 0xC74EBD, 0x3AB3DA, 0xFED83D, 0x80C71F, 0xF38BAA, 0x474F52, 0x9D9D97, 0x169C9C,
		0x8932B8, 0x3C44AA, 0x835432, 0x5E7C16, 0xB02E26, 0x1D1D21};

	/** The dye closest to a color (the one that looks closest, see WoolMix; before, red, green and blue each counted the same). */
	public static DyeColor nearestDye(final int rgb) {
		final float[] lab = WoolMix.lab(rgb);
		DyeColor best = DyeColor.WHITE;
		float bestDistance = Float.MAX_VALUE;
		for (DyeColor dye : DyeColor.values()) {
			final float distance = WoolMix.distance(lab, DYE_LAB[dye.getId()]);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = dye;
			}
		}
		return best;
	}

	private static final float[][] DYE_LAB = new float[DYE_RGB.length][];

	static {
		for (int i = 0; i < DYE_RGB.length; i++) {
			DYE_LAB[i] = WoolMix.lab(DYE_RGB[i]);
		}
	}

	// ---- pig: a truffle snout (for more than truffles)

	private static void pig(final ServerLevel level, final Pig pig, final long now) {
		if (pig.isBaby() || pig.isPassenger() || !every(pig, now, 20) || !(always || pig.getRandom().nextInt(PIG_EVERY) == 0)) {
			return;
		}
		final BlockPos below = pig.getBlockPosBelowThatAffectsMyMovement();
		final BlockState ground = level.getBlockState(below);
		if (!ground.is(BlockTags.DIRT) && !ground.is(Blocks.GRASS_BLOCK)) {
			return;
		}
		pig.spawnAtLocation(level, truffle(pig.getRandom().nextInt(100)));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), pig.getX(), pig.getY() + 0.1, pig.getZ(), 14, 0.3, 0.05, 0.3, 0.1);
		level.playSound(null, pig, SoundEvents.SNIFFER_DIGGING, SoundSource.NEUTRAL, 0.8F, 1.4F);
	}

	/** What a pig roots up (out of 100): mostly things to eat and plant, a few nuggets, now and then an emerald. */
	public static ItemStack truffle(final int roll) {
		if (roll < 22) {
			return new ItemStack(Items.POTATO);
		} else if (roll < 44) {
			return new ItemStack(Items.CARROT);
		} else if (roll < 58) {
			return new ItemStack(Items.WHEAT_SEEDS, 2);
		} else if (roll < 70) {
			return new ItemStack(Items.BEETROOT_SEEDS, 2);
		} else if (roll < 82) {
			return new ItemStack(Items.IRON_NUGGET, 2);
		} else if (roll < 90) {
			return new ItemStack(Items.GOLD_NUGGET, 2);
		} else if (roll < 96) {
			return new ItemStack(Items.FLINT);
		} else if (roll < 99) {
			return new ItemStack(Items.BONE);
		}
		return new ItemStack(Items.EMERALD);
	}

	// ---- chicken: real wings, and now and then a metal egg

	private static void chicken(final ServerLevel level, final Chicken chicken, final long now) {
		if (!chicken.isBaby() && chicken.eggTime <= 1 && chance(chicken, HEN_NUGGET)) {
			chicken.spawnAtLocation(level, new ItemStack(Items.IRON_NUGGET));
			chicken.playSound(SoundEvents.CHICKEN_EGG, 1.0F, 0.8F);
			chicken.eggTime = chicken.getRandom().nextInt(6000) + 6000;
		}
		// scared (hurt lately): it flaps up, as high as a roof, instead of just running
		final boolean scared = chicken.getLastHurtByMob() != null && chicken.tickCount - chicken.getLastHurtByMobTimestamp() < 80;
		if (scared && every(chicken, now, 8) && airBelow(level, chicken.blockPosition(), 5) < 5) {
			Vec3 flat = chicken.getDeltaMovement().multiply(1.0, 0.0, 1.0);
			if (flat.lengthSqr() < 1.0E-4) {
				flat = Vec3.directionFromRotation(0.0F, chicken.getYRot()).multiply(1.0, 0.0, 1.0);
			}
			flat = flat.normalize().scale(0.22);
			chicken.setDeltaMovement(flat.x, 0.5, flat.z);
			chicken.needsSync = true;
		}
	}

	/** How many blocks of air are right under this spot (up to `most`). */
	private static int airBelow(final Level level, final BlockPos from, final int most) {
		int air = 0;
		BlockPos at = from.below();
		while (air < most && level.getBlockState(at).getCollisionShape(level, at).isEmpty()) {
			air++;
			at = at.below();
		}
		return air;
	}

	// ---- wolf: it pounces

	private static void wolf(final ServerLevel level, final Wolf wolf, final long now) {
		final LivingEntity target = wolf.getTarget();
		if (target != null && target.isAlive() && wolf.onGround() && !wolf.isOrderedToSit()) {
			final double distance = wolf.distanceTo(target);
			if (distance > POUNCE_NEAR && distance < POUNCE_FAR && ready(wolf, "pounce", now, POUNCE_EVERY)) {
				final Vec3 to = target.position().subtract(wolf.position());
				final Vec3 flat = to.multiply(1.0, 0.0, 1.0).normalize();
				final double speed = Math.min(1.25, distance * 0.16);
				wolf.setDeltaMovement(flat.x * speed, 0.42 + Math.clamp(to.y * 0.1, 0.0, 0.25), flat.z * speed);
				wolf.needsSync = true;
				puff(level, wolf, 10);
				level.playSound(null, wolf, SoundEvents.FOX_AGGRO, SoundSource.NEUTRAL, 0.8F, 0.7F);
			}
		}
		// a tame one mends itself, slowly
		if (wolf.isTame() && wolf.getHealth() < wolf.getMaxHealth() && every(wolf, now, 60)) {
			wolf.heal(1.0F);
		}
	}

	// ---- parrot: a spotter (monsters going for someone near it light up)

	private static void parrot(final ServerLevel level, final Parrot parrot, final long now) {
		if (!every(parrot, now, 20)) {
			return;
		}
		boolean any = false;
		for (Monster monster : level.getEntitiesOfClass(Monster.class, parrot.getBoundingBox().inflate(24.0),
			m -> m.getTarget() instanceof Player player && player.distanceToSqr(parrot) < 16.0 * 16.0)) {
			monster.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0, false, false));
			any = true;
		}
		if (any && ready(parrot, "squawk", now, 100)) {
			level.playSound(null, parrot, SoundEvents.PARROT_AMBIENT, SoundSource.NEUTRAL, 1.0F, 1.5F);
		}
	}

	// ---- bat: echoes (monsters around it light up for a moment, through walls)

	private static void bat(final ServerLevel level, final Bat bat, final long now) {
		if (!every(bat, now, 50) || level.getNearestPlayer(bat, 24.0) == null) {
			return;
		}
		final List<Monster> near = level.getEntitiesOfClass(Monster.class, bat.getBoundingBox().inflate(12.0));
		if (near.isEmpty()) {
			return;
		}
		for (Monster monster : near) {
			monster.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false));
		}
		level.playSound(null, bat, SoundEvents.BAT_AMBIENT, SoundSource.NEUTRAL, 0.9F, 1.7F);
	}

	// ---- bee: its stinger grows back, and it's a great pollinator

	private static void bee(final ServerLevel level, final Bee bee, final long now) {
		if (bee.hasStung()) {
			((com.jaymospowers.power.nanite.mixin.BeeAccessor) bee).nanotech$setHasStung(false);
			puff(level, bee, 4);
		}
		if (bee.hasNectar() && every(bee, now, 40)) {
			final BlockPos at = bee.blockPosition();
			for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, -3, -2), at.offset(2, 0, 2))) {
				final BlockState state = level.getBlockState(pos);
				if (state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state)) {
					level.setBlock(pos, crop.getStateForAge(crop.getAge(state) + 1), net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0.0);
					break;
				}
			}
		}
	}

	// ---- iron golem: it mends itself between fights (its throw is in afterDamage)

	private static void golem(final IronGolem golem, final long now) {
		if (golem.getTarget() == null && golem.getHealth() < golem.getMaxHealth() && every(golem, now, 40)) {
			golem.heal(1.0F);
		}
	}

	// ---- dolphin: shares its air, and a stronger Dolphin's Grace

	private static void dolphin(final ServerLevel level, final Dolphin dolphin, final long now) {
		if (!every(dolphin, now, 20)) {
			return;
		}
		for (Player player : level.getEntitiesOfClass(Player.class, dolphin.getBoundingBox().inflate(6.0), p -> p.isInWater() && !p.isSpectator())) {
			player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 200, 0, true, true), dolphin);
			player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 100, 1, true, true), dolphin);
		}
	}

	// ---- turtle and armadillo: scutes, now and then

	private static void scutes(final ServerLevel level, final Mob mob, final long now) {
		if (mob.isBaby() || !every(mob, now, 20) || !(always || mob.getRandom().nextInt(SCUTE_EVERY) == 0)) {
			return;
		}
		final boolean turtle = mob instanceof Turtle;
		mob.spawnAtLocation(level, new ItemStack(turtle ? Items.TURTLE_SCUTE : Items.ARMADILLO_SCUTE));
		level.playSound(null, mob, turtle ? SoundEvents.TURTLE_SHAMBLE : SoundEvents.ARMADILLO_SCUTE_DROP, SoundSource.NEUTRAL, 0.9F, 1.1F);
	}

	// ---- polar bear: frost paws (water freezes under it; its swipe chills, see afterDamage)

	private static void bear(final ServerLevel level, final PolarBear bear, final long now) {
		if (!every(bear, now, 4) || bear.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4) {
			return;
		}
		freezeAround(level, bear.blockPosition(), 2);
	}

	/**
	 * Water at the surface around here turns to frosted ice (which melts back on its own), like Frost Walker: around
	 * where it stands at the edge of water, or around it as it swims (so it climbs out onto the ice).
	 */
	public static int freezeAround(final ServerLevel level, final BlockPos feet, final int radius) {
		int frozen = 0;
		for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-radius, -1, -radius), feet.offset(radius, 0, radius))) {
			final int dx = pos.getX() - feet.getX();
			final int dz = pos.getZ() - feet.getZ();
			if (dx * dx + dz * dz > radius * radius + 1 || dx == 0 && dz == 0 && pos.getY() == feet.getY()) {
				continue; // (not the block it's in: that would shut it in ice)
			}
			if (level.getBlockState(pos).is(Blocks.WATER) && level.getFluidState(pos).isSource() && level.getBlockState(pos.above()).isAir()) {
				level.setBlockAndUpdate(pos, Blocks.FROSTED_ICE.defaultBlockState());
				level.scheduleTick(pos.immutable(), Blocks.FROSTED_ICE, Mth.nextInt(level.getRandom(), 60, 120));
				frozen++;
			}
		}
		return frozen;
	}

	// ---- strider: a heat shield for whoever rides it

	private static void strider(final Strider strider, final long now) {
		if (every(strider, now, 20) && strider.getFirstPassenger() instanceof LivingEntity rider) {
			rider.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 60, 0, true, true), strider);
		}
	}

	// ---- enderman: throws the block it's carrying (or a ball of its nanites), and pulls you down off a pillar

	private static void enderman(final ServerLevel level, final Enderman enderman, final long now) {
		if (!(enderman.getTarget() instanceof ServerPlayer player) || player.isCreative() || player.isSpectator() || !player.isAlive()) {
			return;
		}
		final double distance = enderman.distanceTo(player);
		if (distance > THROW_NEAR && distance < THROW_FAR && enderman.hasLineOfSight(player) && ready(enderman, "throw", now, THROW_EVERY)) {
			throwAt(level, enderman, player);
		}
		final double above = player.getY() - enderman.getY();
		final double across = Math.hypot(player.getX() - enderman.getX(), player.getZ() - enderman.getZ());
		// (standing up there: not flying past, gliding or riding something)
		if (above > PULL_ABOVE && across < PULL_ACROSS && player.onGround() && !player.isFallFlying() && !player.isPassenger()
			&& ready(enderman, "pull", now, PULL_EVERY)) {
			pullDown(level, enderman, player);
		}
	}

	/** The enderman throws: the block in its hands if it has one (it lands as that block), or else a ball of nanites. */
	public static void throwAt(final ServerLevel level, final Enderman enderman, final LivingEntity target) {
		final Vec3 ahead = Vec3.directionFromRotation(0.0F, enderman.getYRot()).scale(0.6);
		final Vec3 from = enderman.position().add(ahead.x, enderman.getBbHeight() * 0.62, ahead.z);
		final Vec3 aim = target.getEyePosition().add(0.0, -0.3, 0.0).subtract(from);
		final double across = aim.horizontalDistance();
		final BlockState carried = enderman.getCarriedBlock();
		final BlockPos hands = BlockPos.containing(from);
		if (carried != null && level.getBlockState(hands).isAir()) {
			final FallingBlockEntity block = FallingBlockEntity.fall(level, hands, carried);
			block.setPos(from.x, from.y, from.z);
			// a lob: fast enough to get there in about a second, up enough to arc
			final double time = Math.max(6.0, across / 0.9);
			block.setDeltaMovement(aim.x / time, aim.y / time + 0.04 * time * 0.5, aim.z / time);
			block.setHurtsEntities(1.5F, 12);
			enderman.setCarriedBlock(null);
		} else {
			final com.jaymospowers.power.nanite.gadget.Naniteball ball = new com.jaymospowers.power.nanite.gadget.Naniteball(level, enderman,
				new ItemStack(com.jaymospowers.power.nanite.gadget.Gadgets.NANITEBALL));
			ball.setPos(from.x, from.y, from.z);
			ball.shoot(aim.x, aim.y + across * 0.12, aim.z, 1.4F, 2.0F);
			level.addFreshEntity(ball);
		}
		level.playSound(null, enderman, SoundEvents.ENDERMAN_STARE, SoundSource.HOSTILE, 0.6F, 1.5F);
	}

	/** You climbed out of its reach: it teleports you down to the ground next to it. */
	public static boolean pullDown(final ServerLevel level, final Enderman enderman, final ServerPlayer player) {
		final BlockPos spot = standableNear(level, enderman.blockPosition(), 2);
		if (spot == null) {
			return false;
		}
		level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.8, 0.4, 0.4);
		player.teleportTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
		player.resetFallDistance();
		level.sendParticles(ParticleTypes.PORTAL, player.getX(), player.getY() + 1.0, player.getZ(), 40, 0.4, 0.8, 0.4, 0.4);
		level.playSound(null, player.blockPosition(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.0F, 0.9F);
		return true;
	}

	/** A spot near here where something player-sized can stand (solid under, two clear above), not right on top of here. */
	private static @Nullable BlockPos standableNear(final ServerLevel level, final BlockPos around, final int reach) {
		for (int r = 1; r <= reach; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
						continue;
					}
					for (int dy = 1; dy >= -1; dy--) {
						final BlockPos at = around.offset(dx, dy, dz);
						if (standable(level, at)) {
							return at;
						}
					}
				}
			}
		}
		return null;
	}

	private static boolean standable(final ServerLevel level, final BlockPos at) {
		return level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)
			&& level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& level.getFluidState(at).isEmpty() && level.getFluidState(at.below()).isEmpty();
	}

	// ---- creeper: a lurker (sitting still, it fades to a shimmer)

	private static void creeper(final ServerLevel level, final Creeper creeper, final long now) {
		if (!every(creeper, now, 10)) {
			return;
		}
		final boolean still = creeper.getDeltaMovement().horizontalDistanceSqr() < 1.0E-4;
		final boolean close = level.getNearestPlayer(creeper, CREEPER_SHOWS) != null;
		if (still && !close && creeper.getSwellDir() <= 0) {
			creeper.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 25, 0, false, false));
		} else if (creeper.hasEffect(MobEffects.INVISIBILITY) && (close || creeper.getSwellDir() > 0 || !still)) {
			creeper.removeEffect(MobEffects.INVISIBILITY);
		}
	}

	// ---- phantom: cloaked until it dives

	private static void phantom(final Phantom phantom, final long now) {
		if (!every(phantom, now, 10)) {
			return;
		}
		final LivingEntity target = phantom.getTarget();
		if (target == null || phantom.distanceToSqr(target) > 14.0 * 14.0) {
			phantom.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 25, 0, false, false));
		} else if (phantom.hasEffect(MobEffects.INVISIBILITY)) {
			phantom.removeEffect(MobEffects.INVISIBILITY);
		}
	}

	// ---- guardian: its beam pulls you in while it charges

	/**
	 * How long each guardian's beam has been charging (ticks). (The game counts it only in your own game, for drawing the
	 * beam, so the server keeps its own count here.)
	 */
	private static final java.util.Map<Guardian, Integer> CHARGING = new java.util.WeakHashMap<>();

	private static void guardian(final Guardian guardian) {
		final LivingEntity target = guardian.getActiveAttackTarget();
		if (target == null || !guardian.hasActiveAttackTarget()) {
			CHARGING.remove(guardian);
			return;
		}
		final int charged = CHARGING.merge(guardian, 1, Integer::sum);
		if (charged < guardian.getAttackDuration() / 10 || target instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return;
		}
		final Vec3 pull = guardian.position().subtract(target.position()).normalize().scale(0.045);
		if (target instanceof net.minecraft.server.level.ServerPlayer player) {
			// (a player moves themselves: their own movement, with the pull on it, is sent to their game)
			player.setDeltaMovement(player.getKnownMovement().add(pull));
			player.syncVelocity = true;
		} else {
			target.setDeltaMovement(target.getDeltaMovement().add(pull));
			target.needsSync = true;
		}
	}

	// ---- slimes: the little ones crawl back together

	private static void slimeMerge(final ServerLevel level, final AbstractCubeMob slime, final long now) {
		if (slime.getSize() >= 4 || slime.tickCount < 200 || !every(slime, now, 20) || !slime.isAlive()) {
			return;
		}
		for (AbstractCubeMob other : level.getEntitiesOfClass(AbstractCubeMob.class, slime.getBoundingBox().inflate(1.5),
			o -> o != slime && o.getType() == slime.getType() && o.getSize() == slime.getSize() && o.isAlive() && o.tickCount >= 200 && NaniteMobs.is(o))) {
			if (slime.getId() < other.getId()) {
				other.discard();
				slime.setSize(slime.getSize() * 2, true);
				puff(level, slime, 20);
				level.playSound(null, slime, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
			}
			return;
		}
	}

	// ---------------------------------------------------------------- hits, deaths, things coming into the world

	private static boolean allowDeath(final LivingEntity entity, final DamageSource source, final float amount) {
		if (!NaniteMobs.is(entity) || !(entity.level() instanceof ServerLevel level) || source.is(DamageTypes.GENERIC_KILL)
			|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return true;
		}
		// a cat really does have nine lives: it bursts into cubes and pulls back together
		if (entity instanceof Cat || entity instanceof Ocelot) {
			final int lives = entity.getAttachedOrElse(LIVES, CAT_LIVES);
			if (lives <= 0) {
				return true;
			}
			entity.setAttached(LIVES, lives - 1);
			entity.setHealth(entity.getMaxHealth());
			entity.clearFire();
			entity.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 40, 0, false, false));
			entity.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 100, 4, false, false));
			puff(level, entity, 40);
			level.playSound(null, entity, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 1.0F, 1.5F);
			return false;
		}
		// a zombie won't stay down (once): unless fire got it
		if (entity instanceof Zombie && !Boolean.TRUE.equals(entity.getAttached(ROSE)) && !source.is(DamageTypeTags.IS_FIRE) && !entity.isOnFire()) {
			entity.setAttached(ROSE, true);
			entity.setHealth(entity.getMaxHealth() / 2.0F);
			entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 6, false, false));
			entity.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 30, 0, false, false));
			puff(level, entity, 50);
			level.playSound(null, entity, SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, 1.0F, 0.6F);
			return false;
		}
		return true;
	}

	private static boolean allowDamage(final LivingEntity entity, final DamageSource source, final float amount) {
		// a fox's decoy falls apart at a touch
		if (entity.entityTags().contains(TEMPORARY) && entity instanceof Fox && entity.level() instanceof ServerLevel level) {
			poof(level, entity);
			return false;
		}
		// spring legs: no fall damage for a nanite horse, nor for whoever's riding one
		if (source.is(DamageTypeTags.IS_FALL)) {
			if (entity instanceof AbstractHorse && NaniteMobs.is(entity)
				|| entity.getVehicle() instanceof AbstractHorse horse && NaniteMobs.is(horse)) {
				return false;
			}
		}
		final Entity direct = source.getDirectEntity();
		if (direct instanceof Projectile projectile && NaniteMobs.is(entity)) {
			// a turtle's shell turns arrows away; so does a blaze's ring of rods, from in front
			final boolean turtle = entity instanceof Turtle;
			final boolean blaze = entity instanceof Blaze && fromFront(entity, projectile);
			if (turtle || blaze) {
				projectile.setDeltaMovement(projectile.getDeltaMovement().scale(-0.25));
				if (entity.level() instanceof ServerLevel level) {
					level.sendParticles(blaze ? ParticleTypes.FLAME : ParticleTypes.CRIT, projectile.getX(), projectile.getY(), projectile.getZ(), 6, 0.1, 0.1, 0.1, 0.05);
					level.playSound(null, entity, SoundEvents.SHIELD_BLOCK.value(), SoundSource.HOSTILE, 0.7F, 1.4F);
				}
				return false;
			}
		}
		return true;
	}

	/** Did this come at it from in front (within 70 degrees of where it's facing)? */
	private static boolean fromFront(final LivingEntity entity, final Entity from) {
		final Vec3 facing = Vec3.directionFromRotation(0.0F, entity.getYHeadRot());
		final Vec3 toward = from.position().subtract(entity.position()).multiply(1.0, 0.0, 1.0);
		return toward.lengthSqr() > 1.0E-6 && facing.dot(toward.normalize()) > Math.cos(Math.toRadians(70.0));
	}

	private static void afterDamage(final LivingEntity entity, final DamageSource source, final float base, final float taken, final boolean blocked) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		final Entity attacker = source.getEntity();
		final Entity direct = source.getDirectEntity();
		if (!blocked && taken > 0.0F && entity instanceof Sheep sheep && NaniteMobs.is(sheep) && sheep.isAlive()) {
			sheepHurt(sheep, attacker);
		}
		if (!blocked && taken > 0.0F) {
			// llama spit: a coat of nanites that slows you
			if (direct instanceof LlamaSpit spit && spit.getOwner() instanceof Llama llama && NaniteMobs.is(llama)) {
				entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 70, 1), llama);
				puff(level, entity, 16);
			}
			// pillager bolts pin you in place a moment
			if (direct instanceof AbstractArrow bolt && bolt.getOwner() instanceof Pillager pillager && NaniteMobs.is(pillager)) {
				entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3), pillager);
			}
			if (attacker != null && attacker == direct && NaniteMobs.is(attacker)) {
				if (attacker instanceof WitherSkeleton && entity instanceof Player player) {
					// rust: the armor wears out faster
					for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
						final ItemStack armor = player.getItemBySlot(slot);
						if (!armor.isEmpty() && armor.isDamageableItem()) {
							armor.hurtAndBreak(3, player, slot);
						}
					}
				} else if (attacker instanceof PolarBear) {
					// frost paws: the swipe chills
					entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 1), attacker);
					entity.setTicksFrozen(Math.min(entity.getTicksFrozen() + 80, entity.getTicksRequiredToFreeze() + 40));
				} else if (attacker instanceof Goat) {
					// the ram throws you twice as far
					final Vec3 away = entity.position().subtract(attacker.position()).multiply(1.0, 0.0, 1.0);
					if (away.lengthSqr() > 1.0E-6) {
						final Vec3 push = away.normalize().scale(1.1);
						entity.push(push.x, 0.35, push.z);
						entity.needsSync = true;
					}
				} else if (attacker instanceof IronGolem) {
					// a nanite golem throws them higher still
					entity.push(0.0, 0.45, 0.0);
					entity.needsSync = true;
				}
			}
		}
		if (!NaniteMobs.is(entity) || !entity.isAlive()) {
			return;
		}
		final long now = level.getGameTime();
		if (entity instanceof GlowSquid glow) {
			// glowing ink: everything near it lights up
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, glow.getBoundingBox().inflate(6.0), e -> e != glow)) {
				near.addEffect(new MobEffectInstance(MobEffects.GLOWING, 200, 0), glow);
			}
			level.sendParticles(ParticleTypes.GLOW_SQUID_INK, glow.getX(), glow.getY() + 0.5, glow.getZ(), 40, 1.5, 1.0, 1.5, 0.05);
		} else if (entity instanceof Squid squid) {
			// an ink cloud: anyone near can't see, and whatever was after it loses track
			for (Player player : level.getEntitiesOfClass(Player.class, squid.getBoundingBox().inflate(5.0), p -> !p.isCreative() && !p.isSpectator())) {
				player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, 80, 0), squid);
			}
			for (Mob mob : level.getEntitiesOfClass(Mob.class, squid.getBoundingBox().inflate(8.0), m -> m.getTarget() == squid)) {
				mob.setTarget(null);
			}
			level.sendParticles(ParticleTypes.SQUID_INK, squid.getX(), squid.getY() + 0.5, squid.getZ(), 60, 1.5, 1.0, 1.5, 0.05);
		} else if (entity instanceof Fox fox && attacker instanceof LivingEntity && !fox.entityTags().contains(TEMPORARY) && ready(fox, "decoy", now, 200)) {
			decoy(level, fox, attacker);
		} else if (entity instanceof Rabbit rabbit && ready(rabbit, "burrow", now, 160)) {
			burrow(level, rabbit);
		}
	}

	/** The fox leaves a copy of itself running one way, and slips off the other, unseen for a few seconds. */
	public static @Nullable Fox decoy(final ServerLevel level, final Fox fox, final Entity from) {
		final Fox copy = net.minecraft.world.entity.EntityTypes.FOX.create(level, EntitySpawnReason.TRIGGERED);
		if (copy == null) {
			return null;
		}
		copy.snapTo(fox.getX(), fox.getY(), fox.getZ(), fox.getYRot(), fox.getXRot());
		((com.jaymospowers.power.nanite.mixin.FoxAccessor) copy).nanotech$setVariant(fox.getVariant());
		copy.setBaby(fox.isBaby());
		copy.addTag(TEMPORARY);
		NaniteMobs.set(copy, true);
		final Vec3 away = fox.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		final Vec3 dir = away.lengthSqr() > 1.0E-6 ? away.normalize() : Vec3.directionFromRotation(0.0F, fox.getYRot());
		final Vec3 side = new Vec3(-dir.z, 0.0, dir.x);
		final long now = level.getGameTime();
		LATER.add(() -> {
			EXPIRES.put(copy, now + DECOY_TICKS); // (first: coming into the world without it, it would be taken for one left over)
			level.addFreshEntity(copy);
			copy.addEffect(new MobEffectInstance(MobEffects.SPEED, DECOY_TICKS, 2, false, false));
			copy.getNavigation().moveTo(fox.getX() + dir.x * 10.0 + side.x * 6.0, fox.getY(), fox.getZ() + dir.z * 10.0 + side.z * 6.0, 1.6);
		});
		fox.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, DECOY_TICKS, 0, false, false));
		fox.addEffect(new MobEffectInstance(MobEffects.SPEED, DECOY_TICKS, 1, false, false));
		fox.getNavigation().moveTo(fox.getX() + dir.x * 10.0 - side.x * 6.0, fox.getY(), fox.getZ() + dir.z * 10.0 - side.z * 6.0, 1.6);
		puff(level, fox, 16);
		return copy;
	}

	/** The rabbit dives into the ground and pops up a little way off. */
	public static boolean burrow(final ServerLevel level, final Rabbit rabbit) {
		final net.minecraft.util.RandomSource random = rabbit.getRandom();
		for (int attempt = 0; attempt < 16; attempt++) {
			final double angle = random.nextDouble() * Math.PI * 2.0;
			final double reach = BURROW_NEAR + random.nextDouble() * (BURROW_FAR - BURROW_NEAR);
			final BlockPos column = BlockPos.containing(rabbit.getX() + Math.cos(angle) * reach, rabbit.getY(), rabbit.getZ() + Math.sin(angle) * reach);
			for (int dy = 3; dy >= -3; dy--) {
				final BlockPos at = column.above(dy);
				if (standable(level, at)) {
					final BlockState ground = level.getBlockState(rabbit.getBlockPosBelowThatAffectsMyMovement());
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), rabbit.getX(), rabbit.getY(), rabbit.getZ(), 16, 0.25, 0.1, 0.25, 0.1);
					rabbit.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
					rabbit.getNavigation().stop();
					final BlockState there = level.getBlockState(at.below());
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, there), rabbit.getX(), rabbit.getY(), rabbit.getZ(), 16, 0.25, 0.1, 0.25, 0.1);
					level.playSound(null, rabbit, SoundEvents.SNIFFER_DIGGING, SoundSource.NEUTRAL, 0.9F, 1.6F);
					return true;
				}
			}
		}
		return false;
	}

	private static void afterDeath(final LivingEntity entity, final DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		// a nanite frog's catch: two froglights from a magma cube
		if (entity instanceof MagmaCube && source.getEntity() instanceof Frog frog && NaniteMobs.is(frog)
			&& level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.MOB_DROPS)) {
			entity.spawnAtLocation(level, new ItemStack(froglight(frog)));
		}
		// a nanite slime's little ones (they come out of it in a moment) are nanite too
		if (entity instanceof AbstractCubeMob slime && NaniteMobs.is(slime) && slime.getSize() > 1) {
			SPLITTING.add(new double[] {slime.getX(), slime.getY(), slime.getZ(), slime.getSize(), level.getGameTime(),
				slime instanceof MagmaCube ? 1 : 0});
		}
	}

	private static net.minecraft.world.item.Item froglight(final Frog frog) {
		final var variant = frog.getVariant();
		if (variant.is(net.minecraft.world.entity.animal.frog.FrogVariants.WARM)) {
			return Items.PEARLESCENT_FROGLIGHT;
		} else if (variant.is(net.minecraft.world.entity.animal.frog.FrogVariants.COLD)) {
			return Items.VERDANT_FROGLIGHT;
		}
		return Items.OCHRE_FROGLIGHT;
	}

	private static void loaded(final Entity entity, final ServerLevel level) {
		// a decoy or summoned swarm saved before a restart: it was only ever for a moment
		if (entity.entityTags().contains(TEMPORARY) && !EXPIRES.containsKey(entity)) {
			LATER.add(entity::discard);
			return;
		}
		if (entity instanceof Mob mob && NaniteMobs.is(mob)) {
			NaniteMobs.traits(mob); // (one made from an egg or a summon: its abilities' numbers)
		}
		if (entity instanceof AbstractCubeMob slime && slime.tickCount == 0 && !SPLITTING.isEmpty() && slimeChild(slime, level.getGameTime())) {
			NaniteMobs.set(slime, true);
		}
		if (entity.entityTags().contains(COPY) || !(entity instanceof Projectile || entity instanceof Vex)) {
			return;
		}
		final Entity owner = entity instanceof Projectile projectile ? projectile.getOwner() : ((Vex) entity).getOwner();
		if (owner == null || !NaniteMobs.is(owner)) {
			return;
		}
		if (entity instanceof AbstractArrow arrow && owner instanceof AbstractSkeleton) {
			GUIDED.add(arrow);
		} else if (entity instanceof AbstractThrownPotion potion && owner instanceof Witch witch) {
			LATER.add(() -> splitPotion(level, potion, witch));
		} else if (entity instanceof LargeFireball fireball && owner instanceof Ghast ghast) {
			LATER.add(() -> splitFireball(level, fireball, ghast));
		} else if (entity instanceof ShulkerBullet bullet && owner instanceof Shulker shulker) {
			LATER.add(() -> moreBullets(level, bullet, shulker));
		} else if (entity instanceof Vex vex && owner instanceof Evoker evoker) {
			LATER.add(() -> swarmInstead(level, vex, evoker));
		}
	}

	/** Is this new slime one of a nanite slime's little ones (just as big as half of it, right where it died)? */
	private static boolean slimeChild(final AbstractCubeMob slime, final long now) {
		for (Iterator<double[]> it = SPLITTING.iterator(); it.hasNext();) {
			final double[] died = it.next();
			if (now - (long) died[4] > 60) {
				it.remove();
				continue;
			}
			final boolean magma = slime instanceof MagmaCube;
			if ((died[5] == 1) == magma && slime.getSize() * 2 == (int) died[3]
				&& slime.distanceToSqr(died[0], died[1], died[2]) < 9.0) {
				return true;
			}
		}
		return false;
	}

	private static Vec3 turned(final Vec3 v, final float degrees) {
		return v.yRot(degrees * Mth.DEG_TO_RAD);
	}

	private static void splitPotion(final ServerLevel level, final AbstractThrownPotion potion, final Witch witch) {
		if (potion.isRemoved()) {
			return;
		}
		for (float side : new float[] {-SPLIT_SPREAD, SPLIT_SPREAD}) {
			final AbstractThrownPotion copy = potion instanceof ThrownLingeringPotion
				? new ThrownLingeringPotion(level, witch, potion.getItem().copy())
				: new ThrownSplashPotion(level, witch, potion.getItem().copy());
			copy.setPos(potion.getX(), potion.getY(), potion.getZ());
			copy.setDeltaMovement(turned(potion.getDeltaMovement(), side));
			copy.addTag(COPY);
			level.addFreshEntity(copy);
		}
	}

	private static void splitFireball(final ServerLevel level, final LargeFireball fireball, final Ghast ghast) {
		if (fireball.isRemoved()) {
			return;
		}
		for (float side : new float[] {-SPLIT_SPREAD, SPLIT_SPREAD}) {
			final Vec3 direction = turned(fireball.getDeltaMovement(), side);
			final LargeFireball copy = new LargeFireball(level, ghast, direction.normalize(), ghast.getExplosionPower());
			copy.setPos(fireball.getX(), fireball.getY(), fireball.getZ());
			copy.setDeltaMovement(direction);
			copy.addTag(COPY);
			level.addFreshEntity(copy);
		}
	}

	private static void moreBullets(final ServerLevel level, final ShulkerBullet bullet, final Shulker shulker) {
		final LivingEntity target = shulker.getTarget();
		if (bullet.isRemoved() || target == null) {
			return;
		}
		for (int i = 0; i < 2; i++) {
			final ShulkerBullet extra = new ShulkerBullet(level, shulker, target, i == 0 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
			extra.addTag(COPY);
			level.addFreshEntity(extra);
		}
	}

	private static void swarmInstead(final ServerLevel level, final Vex vex, final Evoker evoker) {
		if (vex.isRemoved()) {
			return;
		}
		final NaniteSwarm swarm = Swarms.NANITE_SWARM.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (swarm == null) {
			return;
		}
		swarm.snapTo(vex.getX(), vex.getY(), vex.getZ(), vex.getYRot(), 0.0F);
		swarm.addTag(TEMPORARY);
		swarm.setTarget(evoker.getTarget());
		vex.discard();
		EXPIRES.put(swarm, level.getGameTime() + SUMMONED_TICKS);
		level.addFreshEntity(swarm);
		puff(level, swarm, 20);
	}

	/** It's had its moment: it falls apart into cubes. */
	private static void poof(final ServerLevel level, final Entity entity) {
		level.sendParticles(new DustParticleOptions(0x5EE6F2, 1.1F), entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), 30,
			entity.getBbWidth() * 0.5, entity.getBbHeight() * 0.4, entity.getBbWidth() * 0.5, 0.05);
		entity.discard();
	}

	private static void serverTick(final MinecraftServer server) {
		if (!LATER.isEmpty()) {
			final List<Runnable> now = new ArrayList<>(LATER);
			LATER.clear();
			now.forEach(Runnable::run);
		}
		if (!EXPIRES.isEmpty()) {
			for (Iterator<Map.Entry<Entity, Long>> it = EXPIRES.entrySet().iterator(); it.hasNext();) {
				final Map.Entry<Entity, Long> entry = it.next();
				final Entity entity = entry.getKey();
				if (entity.isRemoved()) {
					it.remove();
				} else if (entity.level() instanceof ServerLevel level && level.getGameTime() >= entry.getValue()) {
					it.remove();
					poof(level, entity);
				}
			}
		}
		if (!GUIDED.isEmpty()) {
			for (Iterator<AbstractArrow> it = GUIDED.iterator(); it.hasNext();) {
				final AbstractArrow arrow = it.next();
				if (!steer(arrow)) {
					it.remove();
				}
			}
		}
	}

	/** A nanite skeleton's arrow curves a little toward what it was shot at. False once it's done steering. */
	private static boolean steer(final AbstractArrow arrow) {
		if (arrow.isRemoved() || arrow.tickCount > ARROW_GUIDED || !(arrow.getOwner() instanceof Mob owner)) {
			return false;
		}
		final Vec3 velocity = arrow.getDeltaMovement();
		final double speed = velocity.length();
		if (speed < 0.2) {
			return false; // stuck, or nearly stopped
		}
		final LivingEntity target = owner.getTarget();
		if (target == null || !target.isAlive()) {
			return true;
		}
		final Vec3 want = target.getEyePosition().add(0.0, -0.3, 0.0).subtract(arrow.position());
		if (want.lengthSqr() < 1.0) {
			return true;
		}
		final Vec3 now = velocity.normalize();
		final Vec3 to = want.normalize();
		final double angle = Math.acos(Math.clamp(now.dot(to), -1.0, 1.0));
		if (angle < 1.0E-3 || angle > Math.toRadians(60.0)) {
			return true; // on course, or it's gone past (it doesn't turn around)
		}
		final double step = Math.min(1.0, Math.toRadians(ARROW_TURN) / angle);
		final Vec3 turned = now.add(to.subtract(now).scale(step)).normalize().scale(speed);
		arrow.setDeltaMovement(turned);
		arrow.needsSync = true;
		return true;
	}

	// ---------------------------------------------------------------- Seed Nanites on a mob, Nanite Milk, dye

	private static InteractionResult use(final Player player, final Level world, final InteractionHand hand, final Entity entity, final @Nullable EntityHitResult hit) {
		if (player.isSpectator() || !(entity instanceof Mob mob)) {
			return InteractionResult.PASS;
		}
		final ItemStack held = player.getItemInHand(hand);
		if (held.is(NanoItems.SEED_NANITES)) {
			if (world.isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (!NaniteMobs.canBe(mob)) {
				player.sendOverlayMessage(Txt.t("nanite_mob.cant", "Seed Nanites don't take on %s", mob.getDisplayName()));
				return InteractionResult.FAIL;
			}
			if (NaniteMobs.is(mob)) {
				player.sendOverlayMessage(Txt.t("nanite_mob.already", "%s is already a nanite mob", mob.getDisplayName()));
				return InteractionResult.SUCCESS;
			}
			final Component name = mob.getDisplayName();
			NaniteMobs.set(mob, true);
			held.consume(1, player);
			if (world instanceof ServerLevel level) {
				puff(level, mob, 30);
				level.playSound(null, mob, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 1.6F);
			}
			player.sendOverlayMessage(Txt.t("nanite_mob.made", "%s is a nanite mob now", name));
			return InteractionResult.SUCCESS;
		}
		if (!NaniteMobs.is(mob)) {
			return InteractionResult.PASS;
		}
		if (held.is(Items.BUCKET) && mob instanceof AbstractCow cow && !cow.isBaby()) {
			if (!world.isClientSide()) {
				player.playSound(SoundEvents.COW_MILK, 1.0F, 1.0F);
				player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, naniteMilk()));
			}
			return InteractionResult.SUCCESS;
		}
		if (held.getItem() instanceof DyeItem && mob instanceof Sheep sheep && !world.isClientSide()) {
			sheep.setAttached(OWN_COLOR, true); // (the game itself dyes it: this just keeps it that color)
		}
		return InteractionResult.PASS;
	}

	/** Nanite Milk: a bucket of milk that takes away only the bad effects (your good ones stay). */
	public static ItemStack naniteMilk() {
		final List<Holder<MobEffect>> harmful = new ArrayList<>();
		for (Holder.Reference<MobEffect> effect : BuiltInRegistries.MOB_EFFECT.listElements().toList()) {
			if (effect.value().getCategory() == MobEffectCategory.HARMFUL) {
				harmful.add(effect);
			}
		}
		final ItemStack milk = new ItemStack(Items.MILK_BUCKET);
		milk.set(DataComponents.ITEM_NAME, Txt.t("nanite_milk", "Nanite Milk"));
		milk.set(DataComponents.LORE, new ItemLore(List.of(Txt.t("nanite_milk.desc", "Takes away only bad effects")
			.withStyle(net.minecraft.ChatFormatting.GRAY))));
		milk.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		milk.set(DataComponents.CONSUMABLE, Consumables.defaultDrink().onConsume(new RemoveStatusEffectsConsumeEffect(HolderSet.direct(harmful))).build());
		return milk;
	}

	/** Is this Nanite Milk? */
	public static boolean isNaniteMilk(final ItemStack stack) {
		return stack.is(Items.MILK_BUCKET) && Boolean.TRUE.equals(stack.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE));
	}

	/** For the tests: how many entities are waiting to fall apart (decoys, summoned swarms). */
	public static int expiring() {
		return EXPIRES.size();
	}

	/** Translatable name pieces (here so the keys sit next to the code that uses them). */
	public static Component eggName(final Component mob) {
		return Txt.t("nanite_spawn_egg", "Nanite %s Spawn Egg", mob);
	}
}
