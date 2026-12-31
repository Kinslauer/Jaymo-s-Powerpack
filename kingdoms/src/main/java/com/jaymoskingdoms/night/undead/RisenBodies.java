package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.Climate;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Moons;
import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.Sorcery;
import com.jaymoskingdoms.forms.GuardDrills;
import com.mojang.serialization.Codec;
import java.util.EnumMap;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Three bodies of their own for the risen dead (Andy, 2026-12-25: "Can you make a new zombie model?", his picks on the New
 * zombie page). Each is still the game's zombie (or husk) underneath, so hordes, bodies, quests and the rest treat it as
 * one; the body is written on it the first time it stands in a world, saved and synced, and client/RisenBodyLayer draws it.
 * <ul>
 * <li>{@link Body#GRAVEBOUND}: in its winding sheet with its coffin's lid roped to its back. The lid stops blows and shots
 * from behind until it breaks off ({@link #LID_BLOWS}). Andy: "the gravebound looks like a mummy so it should spawn more
 * often in the desert".</li>
 * <li>{@link Body#STARVELING}: what a zombie is once the flesh has rotted off it (Andy: "the starveling should just be what a
 * zombie becomes when it decays to that point"): every zombie at the last of its skins' stages of rot, and one that got up
 * again after rotting or being eaten bare in the Kitchen ({@link #BARED_TAG}). Its arms reach further; it is frailer.</li>
 * <li>{@link Body#SOLDIER}: "fallensoldiers should reanimate from dead guards and anyone actually armed. not necessarily
 * that model everytime": about half the zombies that rise with a weapon in hand, and of the armed dead that a necromancer
 * raises or the blight gets up. The half shield on its arm turns a blow from the front now and then.</li>
 * </ul>
 * The future's dead (Jaymo's Powers), babies, the named, and zombies that are something else besides (a guard's drill, the
 * headless rider) keep their own.
 */
public final class RisenBodies {
	public enum Body {
		NONE, GRAVEBOUND, STARVELING, SOLDIER;

		/** Its textures' folder. */
		public final String id = this.name().toLowerCase(java.util.Locale.ROOT);

		/** Its name's and its egg's. */
		String key() {
			return this == SOLDIER ? "fallen_soldier" : this.id;
		}
	}

	/** Of the zombies that rise, one in this many is a Gravebound: anywhere, and in the deserts and badlands. */
	static final int GRAVEBOUND_ONE_IN = 8, DESERT_ONE_IN = 3;
	/** Under a blood moon, this many times as many. */
	static final float BLOOD_MOON = 2.0F;
	/** Of the armed dead, the share that rise as fallen soldiers. */
	static final float SOLDIER_SHARE = 0.5F;
	/** How many blows or shots from behind the lid takes: the last breaks it off. */
	public static final int LID_BLOWS = 3;
	/** How often a soldier's half shield turns a blow from the front. */
	static final float SHIELD_CHANCE = 0.25F;
	/** How far behind (or in front) a blow must come from, as the cosine from straight behind (straight ahead). */
	static final double SIDE = 0.35;
	/** The Starveling's longer reach (blocks) and its lost health (share). */
	static final double REACH = 0.5, FRAIL = -0.2;
	/** Stages of rot, and skins of each: the last stage is the Starveling's (client/OldDeadSkins picks by the same sum). */
	public static final int STAGES = 3, VARIANTS = 3;
	/** Jaymo's Kitchen's, on a zombie that got up after its body had rotted or been eaten to the bone somewhere. */
	static final String BARED_TAG = "jaymoskitchen.bared";

	/** On a zombie: its {@link Body} (ordinal). Saved, synced to everyone. */
	public static final AttachmentType<Integer> BODY = AttachmentRegistry.create(JaymosKingdoms.id("risen_body"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** On a Gravebound: the blows its lid has taken. Saved, synced to everyone. */
	public static final AttachmentType<Integer> LID = AttachmentRegistry.create(JaymosKingdoms.id("coffin_lid"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private static final Map<Body, Item> EGGS = new EnumMap<>(Body.class);

	private RisenBodies() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(RisenBodies::loaded);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(RisenBodies::allowDamage);
		for (Body body : Body.values()) {
			if (body != Body.NONE) {
				ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(body.key() + "_spawn_egg"));
				EGGS.put(body, Registry.register(BuiltInRegistries.ITEM, key, new Egg(new Item.Properties().setId(key), body)));
			}
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> EGGS.values().forEach(output::accept));
	}

	// ---- which body ------------------------------------------------------------------------------------------------------

	/** The body {@code entity} rose in ({@link Body#NONE} for the plain one, and for anything but a zombie). */
	public static Body of(Entity entity) {
		Integer body = entity.getAttached(BODY);
		return body == null ? Body.NONE : Body.values()[Math.floorMod(body, Body.values().length)];
	}

	/** A Gravebound with its lid still on. */
	public static boolean lidOn(Entity entity) {
		return of(entity) == Body.GRAVEBOUND && entity.getAttachedOrElse(LID, 0) < LID_BLOWS;
	}

	/** The stage of rot its skin is drawn at (0 to {@link #STAGES} - 1), by its id. */
	public static int stage(Entity zombie) {
		return Math.floorMod(zombie.getUUID().hashCode(), STAGES * VARIANTS) / VARIANTS;
	}

	private static boolean wears(Entity entity) {
		return entity.getType() == EntityTypes.ZOMBIE || entity.getType() == EntityTypes.HUSK;
	}

	private static void loaded(Entity entity, ServerLevel level) {
		if (!wears(entity) || !(entity instanceof Zombie zombie) || zombie.isBaby() || level.dimension() == RisenLooks.FUTURE) {
			return;
		}
		if (zombie.hasAttached(BODY)) {
			// (it lay dead and rotted since: it gets up as what's left of it)
			if (zombie.getType() == EntityTypes.ZOMBIE && of(zombie) == Body.NONE && zombie.entityTags().contains(BARED_TAG)) {
				give(zombie, Body.STARVELING);
			}
			return;
		}
		if (zombie.hasCustomName() || zombie.entityTags().contains(GuardDrills.FOE_TAG) || zombie.entityTags().contains(HeadlessRider.TAG)) {
			return;
		}
		give(zombie, roll(level, zombie));
	}

	private static Body roll(ServerLevel level, Zombie zombie) {
		RandomSource random = zombie.getRandom();
		if (Rearm.isWeapon(zombie.getMainHandItem()) && random.nextFloat() < SOLDIER_SHARE) {
			return Body.SOLDIER;
		}
		if (zombie.entityTags().contains(BARED_TAG) && zombie.getType() == EntityTypes.ZOMBIE) {
			return Body.STARVELING;
		}
		Holder<Biome> biome = level.getBiome(zombie.blockPosition());
		boolean desert = biome.is(ConventionalBiomeTags.IS_DESERT) || biome.is(ConventionalBiomeTags.IS_BADLANDS);
		float chance = 1.0F / (desert ? DESERT_ONE_IN : GRAVEBOUND_ONE_IN) * (Moons.blood(level.getServer()) ? BLOOD_MOON : 1.0F);
		if (random.nextFloat() < chance) {
			return Body.GRAVEBOUND;
		}
		return zombie.getType() == EntityTypes.ZOMBIE && stage(zombie) == STAGES - 1 ? Body.STARVELING : Body.NONE;
	}

	/** {@code zombie} has this body from now on. */
	public static void give(Zombie zombie, Body body) {
		zombie.setAttached(BODY, body.ordinal());
		var health = zombie.getAttribute(Attributes.MAX_HEALTH);
		if (health == null) {
			return;
		}
		var frail = JaymosKingdoms.id("starveling");
		boolean whole = zombie.getHealth() >= zombie.getMaxHealth();
		health.removeModifier(frail);
		if (body == Body.STARVELING) {
			health.addPermanentModifier(new AttributeModifier(frail, FRAIL, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		if (whole || zombie.getHealth() > zombie.getMaxHealth()) {
			zombie.setHealth(zombie.getMaxHealth());
		}
	}

	/** (mixin.hordes.RisenBodyNameMixin) What it's called, or null for a plain zombie. */
	public static @Nullable Component name(Entity entity) {
		if (!wears(entity)) {
			return null;
		}
		Body body = of(entity);
		return body == Body.NONE ? null : Component.translatable("entity.jaymoskingdoms." + body.key());
	}

	// ---- what each does --------------------------------------------------------------------------------------------------

	/** How much further than the game has it {@code entity}'s blow reaches (blocks). */
	public static double reach(Entity entity) {
		return of(entity) == Body.STARVELING ? REACH : 0.0;
	}

	/** The lid on a Gravebound's back, and a soldier's half shield. */
	private static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (amount <= 0.0F || !wears(entity) || !(entity instanceof Zombie zombie) || !(entity.level() instanceof ServerLevel level)) {
			return true;
		}
		Body body = of(entity);
		if (body == Body.GRAVEBOUND && lidOn(entity) && turned(entity, source, -1)) {
			knock(level, zombie);
		} else if (body == Body.SOLDIER && turned(entity, source, 1) && zombie.getRandom().nextFloat() < SHIELD_CHANCE) {
			level.playSound(null, entity.getX(), entity.getY(), entity.getZ(), SoundEvents.SHIELD_BLOCK, SoundSource.HOSTILE, 1.0F, 0.8F);
		} else {
			return true;
		}
		// (it still knows who struck it, and turns on them)
		if (source.getEntity() instanceof LivingEntity by && by != entity) {
			zombie.setLastHurtByMob(by);
		}
		return false;
	}

	/** Whether wood and iron would stop this blow, and it comes from ahead ({@code way} 1) or from behind (-1). */
	static boolean turned(LivingEntity entity, DamageSource source, int way) {
		Vec3 from = source.getSourcePosition();
		if (from == null || !solid(source)) {
			return false;
		}
		Vec3 to = from.subtract(entity.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() > 1.0E-4 && Vec3.directionFromRotation(0.0F, entity.yBodyRot).dot(to.normalize()) * way > SIDE;
	}

	/**
	 * A blow or shot that wood, iron or stone could stop. Not a power that counts as thrown with nothing flying (its thrower
	 * is what struck): an avalanche someone brought down.
	 */
	static boolean solid(DamageSource source) {
		return source.getDirectEntity() != null && !(source.is(DamageTypeTags.IS_PROJECTILE) && source.getDirectEntity() instanceof LivingEntity)
			&& !source.is(DamageTypeTags.BYPASSES_SHIELD) && !source.is(DamageTypeTags.IS_FIRE)
			&& !source.is(DamageTypeTags.IS_EXPLOSION) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	/** The lid takes a blow; the last one breaks it off. */
	private static void knock(ServerLevel level, Zombie zombie) {
		int blows = zombie.getAttachedOrElse(LID, 0) + 1;
		zombie.setAttached(LID, blows);
		boolean broken = blows >= LID_BLOWS;
		Vec3 back = zombie.position().subtract(Vec3.directionFromRotation(0.0F, zombie.yBodyRot).scale(0.4));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.DARK_OAK_PLANKS.defaultBlockState()), back.x, zombie.getY(0.6), back.z,
			broken ? 40 : 10, 0.25, 0.4, 0.25, 0.05);
		level.playSound(null, zombie.getX(), zombie.getY(), zombie.getZ(), broken ? SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR : SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR,
			SoundSource.HOSTILE, 0.7F, broken ? 1.0F : 1.3F);
	}

	// ---- the armed dead --------------------------------------------------------------------------------------------------

	/** Whether someone died armed: a weapon in hand, or a breastplate on. */
	public static boolean armed(LivingEntity dead) {
		return Rearm.isWeapon(dead.getMainHandItem()) || !dead.getItemBySlot(EquipmentSlot.CHEST).isEmpty();
	}

	/** The same of a body of Jaymo's Kitchen's, by what is still on it. */
	static boolean armed(ServerLevel level, Entity corpse) {
		CompoundTag look = KitchenCompat.lookTag(corpse);
		return look != null && (look.getCompoundOrEmpty("equipment").contains("chest") || Rearm.isWeapon(weapon(level, corpse)));
	}

	private static ItemStack weapon(ServerLevel level, Entity corpse) {
		CompoundTag look = KitchenCompat.lookTag(corpse);
		Tag held = look == null ? null : look.getCompoundOrEmpty("equipment").get("mainhand");
		return held == null ? ItemStack.EMPTY
			: ItemStack.CODEC.parse(level.registryAccess().createSerializationContext(NbtOps.INSTANCE), held).result().orElse(ItemStack.EMPTY);
	}

	/** Villagers, MCA's too: raised, they are zombie villagers, or (MCA's) nothing. */
	private static boolean villager(@Nullable EntityType<?> type) {
		return type == EntityTypes.VILLAGER || type == EntityTypes.WANDERING_TRADER || type == EntityTypes.ZOMBIE_VILLAGER
			|| type != null && "mca".equals(BuiltInRegistries.ENTITY_TYPE.getKey(type).getNamespace());
	}

	/**
	 * What the dead of {@code type} rise as when raised: {@code as} ({@link Sorcery#risenAs}), but an armed villager half the
	 * time as a zombie, to be a fallen soldier, and a guard of MCA's (nothing else raises those) always.
	 */
	public static @Nullable EntityType<? extends Mob> risesAs(@Nullable EntityType<? extends Mob> as, @Nullable EntityType<?> type, boolean armed, Climate climate,
		RandomSource random) {
		boolean soldier = armed && villager(type) && (as == null || as == EntityTypes.ZOMBIE_VILLAGER && random.nextFloat() < SOLDIER_SHARE);
		return soldier ? Sorcery.zombieOf(climate) : as;
	}

	/** {@link #risesAs} for a body of Jaymo's Kitchen's. */
	public static @Nullable EntityType<? extends Mob> risesAs(ServerLevel level, @Nullable EntityType<? extends Mob> as, Entity corpse, Climate climate) {
		return risesAs(as, KitchenCompat.sourceType(corpse), armed(level, corpse), climate, level.getRandom());
	}

	/** {@code risen} was just raised from {@code corpse}: if that one died armed it is a fallen soldier (half the time), with the weapon it died with. */
	public static void raised(ServerLevel level, Entity corpse, @Nullable Mob risen) {
		if (!(risen instanceof Zombie zombie) || !wears(risen) || !armed(level, corpse)) {
			return;
		}
		if (villager(KitchenCompat.sourceType(corpse)) || level.getRandom().nextFloat() < SOLDIER_SHARE) {
			give(zombie, Body.SOLDIER);
		}
		ItemStack weapon = weapon(level, corpse);
		if (Rearm.isWeapon(weapon)) {
			zombie.setItemSlot(EquipmentSlot.MAINHAND, weapon.copyWithCount(1));
		}
	}

	/** An armed body the blight gets up, half the time: a fallen soldier where it lay (not yet in the world), else null. */
	static @Nullable Zombie blighted(ServerLevel level, Entity corpse) {
		if (!villager(KitchenCompat.sourceType(corpse)) || !armed(level, corpse) || level.getRandom().nextFloat() >= SOLDIER_SHARE) {
			return null;
		}
		Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.EVENT);
		if (zombie != null) {
			raised(level, corpse, zombie);
		}
		return zombie;
	}

	// ---- the eggs --------------------------------------------------------------------------------------------------------

	/** Spawns a zombie in one of the bodies. (Not the game's own egg item: one of those would become every zombie's.) */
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
			Zombie zombie = EntityTypes.ZOMBIE.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
			if (zombie == null) {
				return InteractionResult.FAIL;
			}
			zombie.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
			if (this.body == Body.SOLDIER) {
				zombie.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			}
			give(zombie, this.body);
			level.addFreshEntity(zombie);
			context.getItemInHand().consume(1, context.getPlayer());
			return InteractionResult.SUCCESS;
		}
	}
}
