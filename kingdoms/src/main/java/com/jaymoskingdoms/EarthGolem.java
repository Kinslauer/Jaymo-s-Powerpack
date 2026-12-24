package com.jaymoskingdoms;

import java.util.UUID;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * An earth Sorcerer's golem (RPG classes patch 7, E14: "one at a time; it crumbles after 60 s"): packed earth and stone in an iron
 * golem's shape, called up by {@link EarthArts}. It fights for whoever called it: what hurts them, what they strike, and the
 * monsters near; it never turns on a player and follows its caller when there's nothing to fight. After {@link #LIFE} ticks, or
 * when it falls, or when its caller lets the spell go ({@link Concentration}), it crumbles to dust: it drops nothing and is never
 * saved with the world.
 * <p>
 * Drawn by the client's {@code EarthGolemRenderer}: the iron golem tinted the colour of earth, with stones grown over it
 * ({@code GolemGearLayer}).
 */
public final class EarthGolem extends IronGolem {
	/** Its health, blow, armour and pace (a little less than an iron golem's). */
	static final double HEALTH = 60.0, DAMAGE = 10.0, ARMOR = 6.0, SPEED = 0.27;
	/** How long it stands (ticks). */
	static final int LIFE = 20 * 60;
	/** How far from its caller it may wander before it goes back (blocks), and how near it walks up to them. */
	static final double LEASH = 12.0, HEEL = 4.0;
	/** How far round its caller it looks for what to fight (blocks). */
	static final double GUARD = 16.0;

	public static EntityType<EarthGolem> TYPE;

	private @Nullable UUID owner;
	private int age;

	public EarthGolem(EntityType<? extends EarthGolem> type, Level level) {
		super(type, level);
		this.setPlayerCreated(true);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("earth_golem"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<EarthGolem>of(EarthGolem::new, MobCategory.MISC)
			.noLootTable().sized(1.4F, 2.7F).clientTrackingRange(10).build(key));
		FabricDefaultAttributeRegistry.register(TYPE, attributes());
	}

	static AttributeSupplier.Builder attributes() {
		return IronGolem.createAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, DAMAGE)
			.add(Attributes.ARMOR, ARMOR).add(Attributes.MOVEMENT_SPEED, SPEED);
	}

	/** Whose it is. */
	public @Nullable UUID owner() {
		return this.owner;
	}

	void owner(UUID owner) {
		this.owner = owner;
	}

	@Override
	public boolean shouldBeSaved() {
		return false;
	}

	/**
	 * Never a player, a villager, another earth golem, or anyone its caller counts a friend ({@link ElementArts#friend}: their
	 * beasts and summons, their allies).
	 */
	@Override
	public boolean canAttack(LivingEntity target) {
		if (target instanceof Player || target instanceof AbstractVillager || target instanceof EarthGolem || !super.canAttack(target)) {
			return false;
		}
		Player caller = this.owner == null ? null : this.level().getPlayerByUUID(this.owner);
		return caller == null || !ElementArts.friend(caller, target);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		// its caller's own blows pass through it
		if (this.owner != null && source.getEntity() != null && this.owner.equals(source.getEntity().getUUID())) {
			return false;
		}
		return super.hurtServer(level, source, amount);
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Player caller = this.owner == null ? null : level.getPlayerByUUID(this.owner);
		if (++this.age >= LIFE || caller == null || !caller.isAlive() || this.getHealth() <= 1.0F) {
			crumble();
			return;
		}
		if (this.age % 10 != 0) {
			return;
		}
		LivingEntity foe = caller.getLastHurtByMob() != null && caller.getLastHurtByMob().isAlive() ? caller.getLastHurtByMob() : caller.getLastHurtMob();
		if (foe != null && foe.isAlive() && foe != this && this.canAttack(foe) && this.distanceTo(foe) < GUARD * 1.5
			&& (this.getTarget() == null || !this.getTarget().isAlive())) {
			this.setTarget(foe);
		}
		if (this.getTarget() != null && !this.canAttack(this.getTarget())) {
			// (a target set by its own goals: never one of its caller's friends)
			this.setTarget(null);
		}
		if ((this.getTarget() == null || !this.getTarget().isAlive()) && this.distanceTo(caller) > HEEL) {
			if (this.distanceTo(caller) > LEASH * 3) {
				this.teleportTo(caller.getX(), caller.getY(), caller.getZ());
			} else {
				this.getNavigation().moveTo(caller, 1.0);
			}
		}
	}

	/** It falls apart into dust and stones: gone, dropping nothing. */
	public void crumble() {
		if (this.level() instanceof ServerLevel level && !this.isRemoved()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.PACKED_MUD.defaultBlockState()), this.getX(), this.getY(1.0), this.getZ(),
				60, 0.6, 1.0, 0.6, 0.1);
			Fx.blast(level, this.getBoundingBox().getCenter(), 1.6F, EarthArts.COLOUR);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ROOTED_DIRT_BREAK, SoundSource.NEUTRAL, 1.4F, 0.6F);
		}
		this.discard();
	}

	@Override
	public void die(DamageSource source) {
		// no iron, no flowers: it was only ever earth
		crumble();
	}
}
