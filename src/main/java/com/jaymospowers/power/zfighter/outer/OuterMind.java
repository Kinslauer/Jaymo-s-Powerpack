package com.jaymospowers.power.zfighter.outer;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.JaymosPowers;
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
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The face that Ommer, the living world ({@link OuterWorld#OMMER}), puts up out of itself to talk to somebody. It comes up out of the ground
 * and goes back into it, is never saved, and can't be hurt: whoever strikes it has struck the world ({@link OuterMinds}, which says when it
 * comes and what it says). Shape, skin and movements: {@code tools/gen_outer_mind.py}.
 */
public final class OuterMind extends PathfinderMob implements GeoEntity {
	private static final EntityDataAccessor<Boolean> LEAVING = SynchedEntityData.defineId(OuterMind.class, EntityDataSerializers.BOOLEAN);
	private static final RawAnimation UP = RawAnimation.begin().thenPlay("rise").thenLoop("idle"), DOWN = RawAnimation.begin().thenPlayAndHold("sink"), TALK = RawAnimation.begin().thenPlay("talk");
	/** How near somebody has to stay for it to (blocks), how long it waits for them, and how long it takes to go (ticks). */
	private static final double NEAR = 16.0;
	private static final int WAITS = 120, GOES = 28;

	public static EntityType<OuterMind> TYPE;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private int alone, going;

	public OuterMind(EntityType<? extends OuterMind> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.setPermanentlyInvulnerable(true);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("ommer_mind"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<OuterMind>of(OuterMind::new, MobCategory.MISC).sized(3.8F, 3.6F).eyeHeight(1.8F)
			.clientTrackingRange(8).noLootTable().noSave().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 1000.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0).add(Attributes.MOVEMENT_SPEED, 0.0));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(LEAVING, false);
	}

	public boolean leaving() {
		return this.entityData.get(LEAVING);
	}

	/** Back into the ground with it. */
	void leaves() {
		if (!this.leaving()) {
			this.entityData.set(LEAVING, true);
			this.going = GOES;
			this.playSound(SoundEvents.ROOTED_DIRT_BREAK, 1.6F, 0.5F);
		}
	}

	void talks() {
		this.triggerAnim("act", "talk");
		this.playSound(SoundEvents.CAMEL_AMBIENT, 1.0F, 0.45F + this.random.nextFloat() * 0.1F);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.leaving()) {
			if (--this.going <= 0) {
				this.discard();
			}
			return;
		}
		Player near = level.getNearestPlayer(this, NEAR);
		this.alone = near == null ? this.alone + 1 : 0;
		if (near != null) {
			float yaw = (float) (Mth.atan2(near.getZ() - this.getZ(), near.getX() - this.getX()) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, 2.0F));
			this.yBodyRot = this.yHeadRot = this.getYRot();
		} else if (this.alone > WAITS) {
			this.leaves();
		}
	}

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || this.leaving()) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer asks) {
			OuterMinds.greets(asks, this);
		}
		return InteractionResult.SUCCESS;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() instanceof ServerPlayer player && !player.isCreative()) {
			OuterMinds.hurts(player, OuterMinds.STRUCK);
			this.leaves();
		}
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity other) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return true;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<OuterMind>("move", 0, test -> test.setAndContinue(this.leaving() ? DOWN : UP)));
		controllers.add(new AnimationController<OuterMind>("act", 2, test -> PlayState.STOP).triggerableAnim("talk", TALK));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
