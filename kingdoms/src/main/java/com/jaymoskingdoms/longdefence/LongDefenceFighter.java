package com.jaymoskingdoms.longdefence;

import com.jaymoskingdoms.JaymosKingdoms;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Somebody at the long defence, on either side, for whoever goes back to that night ({@link LongDefence}, which says whom each goes for and where they stand).
 * They wear the skins the film of it has. They're never saved: the night is laid afresh for each visit. None of them has a name.
 */
public final class LongDefenceFighter extends PathfinderMob {
	/** What each is: their health, blow and pace, how many faces there are, and which side they're on. */
	public enum Kind {
		SOLDIER(26.0, 5.0, 0.3, 3, false), WARRIOR(30.0, 6.0, 0.33, 3, true), ORC(30.0, 5.0, 0.27, 3, true),
		AMBROSE(200.0, 3.0, 0.28, 1, false), THESSALY(200.0, 3.0, 0.28, 1, false), GRIMSBY(200.0, 9.0, 0.34, 1, false), VARRO(240.0, 10.0, 0.3, 1, false),
		QUIET(200.0, 10.0, 0.38, 1, false), SORCERER(300.0, 0.0, 0.25, 1, true);

		final double health, damage, speed;
		public final int faces;
		final boolean foe;

		Kind(double health, double damage, double speed, int faces, boolean foe) {
			this.health = health;
			this.damage = damage;
			this.speed = speed;
			this.faces = faces;
			this.foe = foe;
		}

		/** One of the five. */
		boolean great() {
			return this.ordinal() >= AMBROSE.ordinal() && this != SORCERER;
		}
	}

	public static EntityType<LongDefenceFighter> TYPE;
	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(LongDefenceFighter.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Integer> FACE = SynchedEntityData.defineId(LongDefenceFighter.class, EntityDataSerializers.INT);

	/** Fought for the sorcerer, and has been brought over. */
	boolean turned;
	/** Where they stand when there's nobody to fight. */
	Vec3 post = Vec3.ZERO;

	public LongDefenceFighter(EntityType<? extends LongDefenceFighter> type, Level level) {
		super(type, level);
		this.setPersistenceRequired();
		this.getNavigation().setCanFloat(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("long_defence_fighter"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<LongDefenceFighter>of(LongDefenceFighter::new, MobCategory.MISC)
			.noSave().noLootTable().sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(10).build(key));
		FabricDefaultAttributeRegistry.register(TYPE, attributes());
	}

	private static AttributeSupplier.Builder attributes() {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 26.0).add(Attributes.ATTACK_DAMAGE, 5.0).add(Attributes.MOVEMENT_SPEED, 0.3)
			.add(Attributes.FOLLOW_RANGE, 48.0).add(Attributes.STEP_HEIGHT, 1.0).add(Attributes.KNOCKBACK_RESISTANCE, 0.2);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(KIND, 0);
		builder.define(FACE, 0);
	}

	public Kind kind() {
		return Kind.values()[Math.clamp(this.entityData.get(KIND), 0, Kind.values().length - 1)];
	}

	public int face() {
		return this.entityData.get(FACE);
	}

	/** Whether they're against the Keep. */
	public boolean foe() {
		return this.kind().foe && !this.turned;
	}

	/** Makes them a {@code kind}, armed. The line wears whatever leather, mail and iron it has; the host's armour is dark. */
	void be(Kind kind) {
		this.entityData.set(KIND, kind.ordinal());
		this.entityData.set(FACE, this.random.nextInt(kind.faces));
		this.getAttribute(Attributes.MAX_HEALTH).setBaseValue(kind.health);
		this.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(kind.damage);
		this.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(kind.speed);
		this.setHealth(this.getMaxHealth());
		switch (kind) {
			case SOLDIER -> {
				this.wear(EquipmentSlot.MAINHAND, Items.IRON_SWORD, Items.IRON_SWORD, Items.IRON_AXE, Items.IRON_SPEAR);
				this.wear(EquipmentSlot.HEAD, Items.CHAINMAIL_HELMET, Items.IRON_HELMET, Items.LEATHER_HELMET, null);
				this.wear(EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE, Items.IRON_CHESTPLATE);
				this.wear(EquipmentSlot.LEGS, Items.LEATHER_LEGGINGS, Items.CHAINMAIL_LEGGINGS, null);
				this.wear(EquipmentSlot.FEET, Items.LEATHER_BOOTS, Items.IRON_BOOTS);
				this.wear(EquipmentSlot.OFFHAND, Items.SHIELD, null, null);
			}
			case WARRIOR -> {
				this.wear(EquipmentSlot.MAINHAND, Items.IRON_SWORD, Items.NETHERITE_SWORD, Items.IRON_AXE);
				this.wear(EquipmentSlot.CHEST, Items.NETHERITE_CHESTPLATE, Items.CHAINMAIL_CHESTPLATE);
				this.wear(EquipmentSlot.FEET, Items.NETHERITE_BOOTS);
			}
			case ORC -> {
				this.wear(EquipmentSlot.MAINHAND, Items.IRON_AXE, Items.STONE_AXE, Items.IRON_SWORD);
				this.wear(EquipmentSlot.CHEST, Items.CHAINMAIL_CHESTPLATE, null, null);
			}
			case GRIMSBY -> {
				this.wear(EquipmentSlot.MAINHAND, Items.IRON_SWORD);
				this.wear(EquipmentSlot.OFFHAND, Items.IRON_AXE);
			}
			case VARRO -> this.wear(EquipmentSlot.MAINHAND, Items.NETHERITE_AXE);
			case QUIET -> this.wear(EquipmentSlot.MAINHAND, Items.IRON_SWORD);
			default -> {
			}
		}
		for (EquipmentSlot slot : EquipmentSlot.values()) {
			this.setDropChance(slot, 0.0F);
		}
	}

	private void wear(EquipmentSlot slot, ItemLike... any) {
		ItemLike one = any[this.random.nextInt(any.length)];
		this.setItemSlot(slot, one == null ? ItemStack.EMPTY : new ItemStack(one));
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.1, true));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 10.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
	}

	/** The sorcerer can't be touched, nor the line by its own side; and none of the five fell that night, whoever's there to see it. */
	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		Kind kind = this.kind();
		if (kind == Kind.SORCERER || source.getEntity() instanceof LongDefenceFighter by && by.foe() == this.foe() || kind.great() && source.getEntity() instanceof ServerPlayer) {
			return false;
		}
		if (kind.great()) {
			amount = Math.min(amount, this.getHealth() - this.getMaxHealth() / 2.0F);
			if (amount <= 0.0F) {
				return false;
			}
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.kind() == Kind.ORC ? SoundEvents.PIGLIN_BRUTE_HURT : SoundEvents.PLAYER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return this.kind() == Kind.ORC ? SoundEvents.PIGLIN_BRUTE_DEATH : SoundEvents.PLAYER_DEATH;
	}

	@Override
	protected boolean shouldDropLoot(ServerLevel level) {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
