package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.fight.tactics.MobAmmo;
import com.jaymoskingdoms.Moons;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.forms.GuardDrills;
import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.monsters.MonsterGear;
import com.mojang.serialization.Codec;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jspecify.annotations.Nullable;

/**
 * Four bodies of their own for skeletons (Andy, 2026-12-25: "Can we give skeletons the same treatment?", his picks on the
 * New skeleton page), as {@link RisenBodies} are for the risen dead. Each is still the game's skeleton (or stray, bogged or
 * parched, in that one's colours) underneath; the body is written on it the first time it stands in a world, saved and
 * synced, and client/BoneBodyLayer draws it.
 * <ul>
 * <li>{@link Body#CAVEGROWN}, at home in the deep caves: it lay so long that the stone grew over it. The crust takes
 * {@link #CRUST_BLOWS} blows before any reach the bone, but a pickaxe breaks it off at once.</li>
 * <li>{@link Body#RAGBONES}: what a zombie is that rotted down to bone and got up again (Jaymo's Kitchen's risen bones), and
 * nothing else is. It rushes at you while its hands are empty.</li>
 * <li>{@link Body#BRONZE_GUARD}, at home in deserts, dungeons and old ruins: a sword in hand, and a round shield that stops
 * arrows from the front.</li>
 * <li>{@link Body#STAGBONE}, at home in forests and snowy woods: a hunter who sees and shoots further, and butts whoever
 * gets close.</li>
 * </ul>
 * At home one skeleton in {@link #HOME_ONE_IN} has that place's body; anywhere else one in {@link #AWAY_ONE_IN} has one or
 * another, and twice as many under a blood moon. The named, a guard's drill and Jaymo's Powers' future keep their own.
 */
public final class BoneBodies {
	public enum Body {
		NONE, CAVEGROWN, RAGBONES, BRONZE_GUARD, STAGBONE;

		/** Its textures' folder, its name's key and its egg's. */
		public final String id = this.name().toLowerCase(java.util.Locale.ROOT);
	}

	/** How many skeletons there are to one with a body: where that body is at home, and anywhere else. */
	static final int HOME_ONE_IN = 3, AWAY_ONE_IN = 12;
	/** Under a blood moon, this many times as many. */
	static final float BLOOD_MOON = 2.0F;
	/** Below this height, out of sight of the sky, is deep in the caves. */
	static final int DEEP_Y = 0;
	/** A spawner this near makes a place a dungeon (blocks). */
	static final double DUNGEON = 10.0;
	/** The old places a Bronze Guard still keeps. */
	static final TagKey<Structure> GUARDED = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("bronze_guard_homes"));

	/** The blows a Cavegrown's crust takes. */
	public static final int CRUST_BLOWS = 3;
	/** How much faster Ragbones comes on with nothing in its hands (share). */
	static final double RUSH = 0.35;
	/** How far a Stagbone shoots, and how much further it sees (blocks). The game's own skeletons shoot from 15. */
	static final float SHOT_RANGE = 24.0F;
	static final double SIGHT = 10.0;
	/** Its butt: how close (blocks, past both bodies), how hard, how far it throws you, and how long between them (ticks). */
	static final double BUTT_REACH = 1.0;
	static final float BUTT_DAMAGE = 3.0F, BUTT_SHOVE = 1.1F;
	static final int BUTT_EVERY = 60;
	/** Powers' part bits ({@code Dismember}). */
	private static final int HEAD = 1, LEFT_ARM = 4;

	/** On a skeleton: its {@link Body} (ordinal). Saved, synced to everyone. */
	public static final AttachmentType<Integer> BODY = AttachmentRegistry.create(JaymosKingdoms.id("bone_body"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On a Cavegrown: the blows its crust has taken. Saved, synced to everyone. */
	public static final AttachmentType<Integer> CRUST = AttachmentRegistry.create(JaymosKingdoms.id("cave_crust"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final Map<Body, Item> EGGS = new EnumMap<>(Body.class);

	private BoneBodies() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(BoneBodies::loaded);
		ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, next) -> {
			if (slot == EquipmentSlot.MAINHAND && entity instanceof AbstractSkeleton skeleton && of(skeleton) == Body.RAGBONES) {
				rush(skeleton, next.isEmpty());
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(BoneBodies::allowDamage);
		for (Body body : Body.values()) {
			if (body != Body.NONE) {
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(body.id + "_spawn_egg"));
				EGGS.put(body, Registry.register(BuiltInRegistries.ITEM, key, new Egg(new Item.Properties().setId(key), body)));
			}
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> EGGS.values().forEach(output::accept));
	}

	// ---- which body ------------------------------------------------------------------------------------------------------

	/** The body {@code entity} has ({@link Body#NONE} for the plain one, and for anything but a skeleton). */
	public static Body of(Entity entity) {
		Integer body = entity.getAttached(BODY);
		return body == null ? Body.NONE : Body.values()[Math.floorMod(body, Body.values().length)];
	}

	/** The skeletons that can have one: those that carry bows (not the wither skeleton). */
	public static boolean wears(Entity entity) {
		return MobAmmo.QUIVER_CARRIERS.contains(entity.getType());
	}

	private static void loaded(Entity entity, ServerLevel level) {
		if (!wears(entity) || !(entity instanceof AbstractSkeleton skeleton)) {
			return;
		}
		if (!skeleton.hasAttached(BODY)) {
			if (skeleton.hasCustomName() || skeleton.entityTags().contains(GuardDrills.FOE_TAG) || level.dimension() == RisenLooks.FUTURE) {
				return;
			}
			give(skeleton, roll(level, skeleton));
		} else if (of(skeleton) == Body.STAGBONE) {
			horns(skeleton);
		}
	}

	private static Body roll(ServerLevel level, AbstractSkeleton skeleton) {
		if (skeleton.entityTags().contains(MonsterGear.RISEN_BONES_TAG)) {
			return skeleton.getType() == EntityTypes.SKELETON ? Body.RAGBONES : Body.NONE;
		}
		RandomSource random = skeleton.getRandom();
		float moon = Moons.blood(level.getServer()) ? BLOOD_MOON : 1.0F;
		Body home = home(level, skeleton.blockPosition());
		if (home != Body.NONE && random.nextFloat() < moon / HOME_ONE_IN) {
			return home;
		}
		if (random.nextFloat() >= moon / AWAY_ONE_IN) {
			return Body.NONE;
		}
		Body[] stray = java.util.stream.Stream.of(Body.CAVEGROWN, Body.BRONZE_GUARD, Body.STAGBONE).filter(b -> b != home).toArray(Body[]::new);
		return stray[random.nextInt(stray.length)];
	}

	/** Whose home {@code pos} is, or {@link Body#NONE}. */
	static Body home(ServerLevel level, BlockPos pos) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
		if (chunk != null) {
			for (BlockEntity be : chunk.getBlockEntities().values()) {
				if (be instanceof SpawnerBlockEntity && be.getBlockPos().closerThan(pos, DUNGEON)) {
					return Body.BRONZE_GUARD;
				}
			}
			if (level.structureManager().getStructureWithPieceAt(pos, structure -> structure.is(GUARDED)).isValid()) {
				return Body.BRONZE_GUARD;
			}
		}
		if (pos.getY() < DEEP_Y && !level.canSeeSky(pos)) {
			return Body.CAVEGROWN;
		}
		Holder<Biome> biome = level.getBiome(pos);
		if (biome.is(ConventionalBiomeTags.IS_DESERT) || biome.is(ConventionalBiomeTags.IS_BADLANDS)) {
			return Body.BRONZE_GUARD;
		}
		return biome.is(ConventionalBiomeTags.IS_FOREST) || biome.is(ConventionalBiomeTags.IS_TAIGA) ? Body.STAGBONE : Body.NONE;
	}

	/** {@code skeleton} has this body from now on. */
	public static void give(AbstractSkeleton skeleton, Body body) {
		skeleton.setAttached(BODY, body.ordinal());
		// (a body it rolled when it came into the world, given over: its quick legs and long sight go with it)
		if (body != Body.RAGBONES) {
			rush(skeleton, false);
		}
		if (body != Body.STAGBONE) {
			AttributeInstance sight = skeleton.getAttribute(Attributes.FOLLOW_RANGE);
			if (sight != null) {
				sight.removeModifier(JaymosKingdoms.id("stagbone"));
			}
		}
		if (body == Body.CAVEGROWN || body == Body.BRONZE_GUARD) {
			// (stone on its back, or a cloak: no quiver)
			skeleton.setAttached(MobAmmo.QUIVER, false);
		}
		if (body == Body.BRONZE_GUARD && !Rearm.isMelee(skeleton.getMainHandItem())) {
			skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COPPER_SWORD));
		} else if (body == Body.RAGBONES) {
			rush(skeleton, skeleton.getMainHandItem().isEmpty());
		} else if (body == Body.STAGBONE) {
			AttributeInstance sight = skeleton.getAttribute(Attributes.FOLLOW_RANGE);
			if (sight != null) {
				sight.addOrReplacePermanentModifier(new AttributeModifier(JaymosKingdoms.id("stagbone"), SIGHT, AttributeModifier.Operation.ADD_VALUE));
			}
			horns(skeleton);
		}
	}

	/** (mixin.hordes.RisenBodyNameMixin) What it's called, or null for a plain skeleton. */
	public static @Nullable Component name(Entity entity) {
		if (!wears(entity)) {
			return null;
		}
		Body body = of(entity);
		return body == Body.NONE ? null : Component.translatable("entity.jaymoskingdoms." + body.id);
	}

	// ---- what each does --------------------------------------------------------------------------------------------------

	/** The blows a Cavegrown's crust has taken so far ({@link #CRUST_BLOWS}: it's gone). */
	public static int crustLost(Entity entity) {
		return Math.min(CRUST_BLOWS, entity.getAttachedOrElse(CRUST, 0));
	}

	/** (mixin.hordes.StagboneShotMixin) How far {@code mob} shoots its bow, squared: {@code game}'s, or a Stagbone's. */
	public static float shotRange(Entity mob, float game) {
		return of(mob) == Body.STAGBONE ? Math.max(game, SHOT_RANGE * SHOT_RANGE) : game;
	}

	private static void rush(AbstractSkeleton skeleton, boolean unarmed) {
		AttributeInstance speed = skeleton.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		var rush = JaymosKingdoms.id("ragbones");
		if (unarmed) {
			speed.addOrReplacePermanentModifier(new AttributeModifier(rush, RUSH, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		} else {
			speed.removeModifier(rush);
		}
	}

	/** A Cavegrown's crust, and a Bronze Guard's shield. */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (amount <= 0.0F || !wears(entity) || !(entity instanceof AbstractSkeleton skeleton) || !(entity.level() instanceof ServerLevel level)) {
			return true;
		}
		Body body = of(entity);
		if (body == Body.CAVEGROWN && crustLost(entity) < CRUST_BLOWS && RisenBodies.solid(source)) {
			ItemStack weapon = source.getWeaponItem();
			boolean pick = weapon != null && weapon.is(ItemTags.PICKAXES);
			crack(level, skeleton, pick ? CRUST_BLOWS : crustLost(entity) + 1);
			if (pick) {
				return true;
			}
		} else if (body == Body.BRONZE_GUARD && source.is(DamageTypeTags.IS_PROJECTILE) && RisenBodies.turned(entity, source, 1)
			&& skeleton.getOffhandItem().isEmpty() && (PowersCompat.lostParts(entity) & LEFT_ARM) == 0) {
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.0F, 1.2F);
		} else {
			return true;
		}
		// (it still knows who struck it, and turns on them)
		if (source.getEntity() instanceof LivingEntity by && by != entity) {
			skeleton.setLastHurtByMob(by);
		}
		return false;
	}

	/** A Cavegrown's crust has now taken {@code blows}: a layer of stone breaks off it, or all of it. */
	private static void crack(ServerLevel level, AbstractSkeleton skeleton, int blows) {
		skeleton.setAttached(CRUST, blows);
		boolean gone = blows >= CRUST_BLOWS;
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DRIPSTONE_BLOCK.defaultBlockState()), skeleton.getX(), skeleton.getY(0.7), skeleton.getZ(),
			gone ? 45 : 18, 0.25, 0.4, 0.25, 0.05);
		level.playSound(null, skeleton.getX(), skeleton.getY(), skeleton.getZ(), SoundEvents.DRIPSTONE_BLOCK_BREAK, SoundSource.HOSTILE, 1.0F, gone ? 0.7F : 1.0F);
	}

	/** Given the goal already (the load event can come more than once for one mob). */
	private static final java.util.Set<AbstractSkeleton> HORNED = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());

	private static void horns(AbstractSkeleton skeleton) {
		if (HORNED.add(skeleton)) {
			((MobAccessor) skeleton).jaymoskingdoms$goals().addGoal(1, new Butt(skeleton));
		}
	}

	/** A Stagbone's foe has got close: it butts them back with its antlers, whatever else it is doing. */
	private static final class Butt extends Goal {
		private final AbstractSkeleton skeleton;
		private long next;

		Butt(AbstractSkeleton skeleton) {
			this.skeleton = skeleton;
			this.setFlags(EnumSet.noneOf(Flag.class));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = this.skeleton.getTarget();
			return foe != null && foe.isAlive() && of(this.skeleton) == Body.STAGBONE && this.skeleton.level().getGameTime() >= this.next
				&& this.skeleton.getBoundingBox().inflate(BUTT_REACH, 0.2, BUTT_REACH).intersects(foe.getBoundingBox())
				&& !Downed.isDowned(this.skeleton) && !Downed.isDowned(foe) && this.skeleton.hasLineOfSight(foe)
				&& this.skeleton.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && (PowersCompat.lostParts(this.skeleton) & HEAD) == 0;
		}

		@Override
		public boolean canContinueToUse() {
			return false;
		}

		@Override
		public void start() {
			LivingEntity foe = this.skeleton.getTarget();
			this.next = this.skeleton.level().getGameTime() + BUTT_EVERY;
			if (foe == null || !(this.skeleton.level() instanceof ServerLevel level)) {
				return;
			}
			DamageSource source = level.damageSources().mobAttack(this.skeleton);
			this.skeleton.getLookControl().setLookAt(foe, 90.0F, 90.0F);
			level.playSound(null, this.skeleton.getX(), this.skeleton.getY(), this.skeleton.getZ(), SoundEvents.GOAT_RAM_IMPACT, SoundSource.HOSTILE, 1.0F, 0.9F);
			if (foe.hurtServer(level, source, BUTT_DAMAGE)) {
				foe.knockback(BUTT_SHOVE, this.skeleton.getX() - foe.getX(), this.skeleton.getZ() - foe.getZ(), source, 0.0F);
				foe.needsSync = true;
			}
		}
	}

	// ---- the eggs --------------------------------------------------------------------------------------------------------

	/** Spawns a skeleton in one of the bodies. (Not the game's own egg item, as {@link RisenBodies.Egg} isn't.) */
	public static final class Egg extends Item {
		private final Body body;

		Egg(Properties properties, Body body) {
			super(properties);
			this.body = body;
		}

		@Override
		public InteractionResult useOn(UseOnContext context) {
			if (!(context.getLevel() instanceof ServerLevel level)) {
				return InteractionResult.SUCCESS;
			}
			BlockPos clicked = context.getClickedPos();
			BlockPos at = level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty() ? clicked : clicked.relative(context.getClickedFace());
			AbstractSkeleton skeleton = EntityTypes.SKELETON.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
			if (skeleton == null) {
				return InteractionResult.FAIL;
			}
			skeleton.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			if (this.body == Body.CAVEGROWN || this.body == Body.STAGBONE) {
				skeleton.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
			}
			give(skeleton, this.body);
			level.addFreshEntity(skeleton);
			context.getItemInHand().consume(1, context.getPlayer());
			return InteractionResult.SUCCESS;
		}
	}
}
