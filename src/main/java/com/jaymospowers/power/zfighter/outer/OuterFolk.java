package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/** One of the ten peoples of the uncharted worlds ({@link OuterPeople}), at home in one of their towns ({@link OuterTowns}). {@link OuterFolks} says who is where; it is never saved. */
public class OuterFolk extends PathfinderMob {
	/** How many skins each people has. */
	public static final int LOOKS = 3;
	private static final EntityDataAccessor<Integer> PEOPLE = SynchedEntityData.defineId(OuterFolk.class, EntityDataSerializers.INT), LOOK = SynchedEntityData.defineId(OuterFolk.class, EntityDataSerializers.INT);

	public static EntityType<OuterFolk> TYPE;

	/** What they do there ("speaker", "trader", "smith", "guard", "folk"), and whose place in which town they have. */
	private String does = "folk", place = "";

	public OuterFolk(EntityType<? extends OuterFolk> type, Level level) {
		super(type, level);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("outer_folk"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<OuterFolk>of(OuterFolk::new, MobCategory.MISC)
			.sized(0.7F, 1.9F).eyeHeight(1.6F).clientTrackingRange(8).noLootTable().noSave().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 40.0).add(Attributes.ATTACK_DAMAGE, 7.0).add(Attributes.MOVEMENT_SPEED, 0.27)
			.add(Attributes.FOLLOW_RANGE, 24.0).add(Attributes.ARMOR, 4.0).add(Attributes.STEP_HEIGHT, 1.1));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PEOPLE, 0);
		builder.define(LOOK, 0);
	}

	public OuterPeople people() {
		return OuterPeople.values()[Math.floorMod(this.entityData.get(PEOPLE), OuterPeople.values().length)];
	}

	public int look() {
		return Math.floorMod(this.entityData.get(LOOK), LOOKS);
	}

	public String does() {
		return this.does;
	}

	public String place() {
		return this.place;
	}

	void be(OuterPeople people, int look, String does, String place, Component name) {
		this.entityData.set(PEOPLE, people.ordinal());
		this.entityData.set(LOOK, look);
		this.does = does;
		this.place = place;
		this.setCustomName(name);
		this.goalSelector.addGoal(0, new FloatGoal(this));
		if (does.equals("guard")) {
			this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true));
			this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
			this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Monster.class, true));
			this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, OuterBeast.class, 10, true, false, (one, level) -> one instanceof OuterBeast beast && beast.kind().hunts));
		} else {
			this.goalSelector.addGoal(1, new PanicGoal(this, 1.3));
		}
		this.goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 0.8));
		this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.55));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || !this.isAlive()) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer asks) {
			this.getNavigation().stop();
			OuterFolkTalk.talk(asks, this);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return switch (this.people()) {
			case VELARI -> SoundEvents.ALLAY_AMBIENT_WITHOUT_ITEM;
			case KORRUN -> SoundEvents.CAMEL_AMBIENT;
			case IXI -> SoundEvents.ENDERMITE_AMBIENT;
			case LUMENID -> SoundEvents.AMETHYST_BLOCK_CHIME;
			case SENNITH -> SoundEvents.LLAMA_AMBIENT;
			case CORUNDI -> SoundEvents.PIGLIN_BRUTE_AMBIENT;
			case THALLOI -> SoundEvents.CREAKING_AMBIENT;
			case KAAVI -> SoundEvents.PARROT_AMBIENT;
			case MURREL -> SoundEvents.FOX_AMBIENT;
			case FERRIK -> SoundEvents.COPPER_GOLEM_SPIN;
		};
	}

	@Override
	public int getAmbientSoundInterval() {
		return 420;
	}

	@Override
	protected float getSoundVolume() {
		return 0.35F;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return this.people() == OuterPeople.KORRUN || this.people() == OuterPeople.CORUNDI ? SoundEvents.STONE_HIT : this.people() == OuterPeople.FERRIK ? SoundEvents.IRON_GOLEM_DAMAGE : SoundEvents.VILLAGER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.VILLAGER_DEATH;
	}
}
