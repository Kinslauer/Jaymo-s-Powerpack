package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A pool of molten metal left where one of the Day Stalker's flame pillars burst in his second phase (Soulslike Weaponry's
 * {@code MoltenMetal}): for eight seconds it burns whatever stands in it, and a shield raised in it buckles. It cools away
 * when its time is up, or when the ground under it goes.
 */
public class MoltenMetal extends Entity implements GeoEntity {
	/** How long it lasts (ticks), how long it sets things alight (seconds), and how much a shield raised in it wears. */
	static final int LIFE = 160, BURN = 4, SHIELD_WEAR = 100, SHIELD_REST = 100;

	private static final EntityDataAccessor<Float> WIDTH = SynchedEntityData.defineId(MoltenMetal.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> HEIGHT = SynchedEntityData.defineId(MoltenMetal.class, EntityDataSerializers.FLOAT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable UUID owner;
	private float damage = 6.0F;

	public MoltenMetal(EntityType<? extends MoltenMetal> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	static MoltenMetal of(Level level, @Nullable LivingEntity owner, float damage, float width) {
		MoltenMetal metal = new MoltenMetal(Souls.MOLTEN_METAL, level);
		metal.owner = owner == null ? null : owner.getUUID();
		metal.damage = damage;
		metal.entityData.set(WIDTH, width);
		metal.entityData.set(HEIGHT, 0.3F + (level.getRandom().nextInt(41) - 20) * 0.01F);
		metal.refreshDimensions();
		return metal;
	}

	public float width() {
		return this.entityData.get(WIDTH);
	}

	public float height() {
		return this.entityData.get(HEIGHT);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(WIDTH, 1.0F);
		builder.define(HEIGHT, 0.3F);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> accessor) {
		super.onSyncedDataUpdated(accessor);
		if (WIDTH.equals(accessor) || HEIGHT.equals(accessor)) {
			this.refreshDimensions();
		}
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		return EntityDimensions.scalable(this.width(), this.height());
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			if (this.tickCount % 3 == 0) {
				this.level().addParticle(ParticleTypes.LAVA, this.getRandomX(0.5), this.getY(), this.getRandomZ(0.5), 0.0, 0.0, 0.0);
			}
			return;
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (this.tickCount == 1) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.75F);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, this.getX(), this.getY(), this.getZ(), 15, 0.3, 1.0, 0.3, 0.1);
			level.sendParticles(ParticleTypes.FLAME, this.getX(), this.getY(), this.getZ(), 15, 0.3, 1.0, 0.3, 0.1);
		}
		if (this.random.nextInt(45) == 0) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.LAVA_POP, SoundSource.HOSTILE, 1.0F, 1.0F);
			if (this.tickCount < LIFE - 80) {
				level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.LAVA_AMBIENT, SoundSource.HOSTILE, 1.0F, 1.0F);
			}
		}
		Entity owner = this.owner != null ? level.getEntity(this.owner) : null;
		for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.2), LivingEntity::isAlive)) {
			if (owner != null && (Twin.spared(owner, victim) || victim.isAlliedTo(owner)) || victim instanceof Warmth) {
				continue;
			}
			DamageSource source = owner instanceof LivingEntity mob ? this.damageSources().mobAttack(mob) : this.damageSources().lava();
			victim.hurtServer(level, source, this.damage);
			victim.igniteForSeconds(BURN);
			ItemStack shield = victim.getOffhandItem();
			if (victim instanceof Player player && player.isBlocking() && shield.has(DataComponents.BLOCKS_ATTACKS)
				&& !player.getCooldowns().isOnCooldown(shield)) {
				player.getCooldowns().addCooldown(shield, SHIELD_REST);
				player.stopUsingItem();
				shield.hurtAndBreak(SHIELD_WEAR, player, EquipmentSlot.OFFHAND);
			}
		}
		if (this.tickCount > LIFE || level.getBlockState(this.blockPosition().below()).isAir()) {
			level.sendParticles(ParticleTypes.LAVA, this.getX(), this.getY(), this.getZ(), 50, this.width() / 2, 0.1, this.width() / 2, 0.0);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.LAVA_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.75F);
			this.discard();
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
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
	public boolean fireImmune() {
		return true;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.0;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.damage = input.getFloatOr("damage", 6.0F);
		this.entityData.set(WIDTH, input.getFloatOr("width", 1.0F));
		this.entityData.set(HEIGHT, input.getFloatOr("height", 0.3F));
		String id = input.getStringOr("owner", "");
		try {
			this.owner = id.isEmpty() ? null : UUID.fromString(id);
		} catch (IllegalArgumentException e) {
			this.owner = null;
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		output.putFloat("damage", this.damage);
		output.putFloat("width", this.width());
		output.putFloat("height", this.height());
		if (this.owner != null) {
			output.putString("owner", this.owner.toString());
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
