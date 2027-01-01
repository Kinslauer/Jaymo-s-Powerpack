package com.jaymospowers.past;

import com.jaymospowers.JaymosPowers;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;

/** The pale figure of a player in a past day, walking where they walked ({@link PastFigures}, which moves it). There's nothing to it: it can't be touched, and isn't saved. */
public class PastShade extends Mob {
	public static EntityType<PastShade> TYPE;
	private static final EntityDataAccessor<ResolvableProfile> PROFILE = SynchedEntityData.defineId(PastShade.class, EntityDataSerializers.RESOLVABLE_PROFILE);

	public PastShade(EntityType<? extends PastShade> type, Level level) {
		super(type, level);
		this.setNoAi(true);
		this.setNoGravity(true);
		this.setPermanentlyInvulnerable(true);
		this.setSilent(true);
		this.noPhysics = true;
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("past_shade"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<PastShade>of(PastShade::new, MobCategory.MISC)
			.sized(0.6F, 1.8F).eyeHeight(1.62F).clientTrackingRange(8).updateInterval(2).noLootTable().noSave().noSummon().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, Mob.createMobAttributes());
	}

	/** One of {@code player}, stood at {@code at}, and nobody's to move. */
	public static @org.jspecify.annotations.Nullable PastShade stand(ServerLevel level, UUID player, net.minecraft.world.phys.Vec3 at, float yaw) {
		PastShade shade = new PastShade(TYPE, level);
		shade.of(level.getServer(), player);
		shade.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		return level.addFreshEntity(shade) ? shade : null;
	}

	/** It's {@code player}, whether or not they're on just now. */
	void of(MinecraftServer server, UUID player) {
		ServerPlayer on = server.getPlayerList().getPlayer(player);
		GameProfile profile = on == null ? null : on.getGameProfile();
		this.entityData.set(PROFILE, profile == null ? ResolvableProfile.createUnresolved(player) : ResolvableProfile.createResolved(profile));
	}

	public ResolvableProfile profile() {
		return this.entityData.get(PROFILE);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(PROFILE, ResolvableProfile.Static.EMPTY);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}
}
