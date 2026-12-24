/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * common/entity/Chameleon.java), GNU General Public License v3: see kingdoms/src/main/resources/licenses/cold-sweat/LICENSE.
 * An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: its trusted players, edible cooldowns, last shed and meal time live on the server only, not in synced data;
 * its colour follows the biome's own temperature (Cold Sweat's world temperature is a Cold Sweat system); it climbs onto
 * a trusted player's head from an empty hand; its hurt fade counts in game time; shedding uses Cold Sweat's default
 * timings as constants; the eat animation is an entity event, not a packet; no advancements or death message; it grows
 * no smaller as a baby than vanilla's baby scale.
 */
package com.jaymoskingdoms.chameleon;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Cold Sweat's chameleon (Andy's Cold Sweat picks, 2026-12-24): a jungle lizard that trusts whoever feeds it spider eyes
 * or fish ({@code jaymoskingdoms:chameleon/taming}), rides on a trusted player's head, snaps up thrown food and
 * silverfish with its tongue, turns red in hot lands and blue in cold, and sheds its skin now and then
 * ({@link Chameleons#MOLT}). Fed a hot, cold or humid thing by someone it trusts, it points its tail toward the nearest
 * land of that kind ({@link ChameleonEdibles}).
 */
public class Chameleon extends Animal {
	static final EntityDataAccessor<Integer> SHED_TIME = SynchedEntityData.defineId(Chameleon.class, EntityDataSerializers.INT);
	static final EntityDataAccessor<Long> HURT_AT = SynchedEntityData.defineId(Chameleon.class, EntityDataSerializers.LONG);
	static final EntityDataAccessor<BlockPos> TRACKING_POS = SynchedEntityData.defineId(Chameleon.class, EntityDataSerializers.BLOCK_POS);
	static final EntityDataAccessor<Float> TEMPERATURE = SynchedEntityData.defineId(Chameleon.class, EntityDataSerializers.FLOAT);
	static final EntityDataAccessor<Boolean> SEARCHING = SynchedEntityData.defineId(Chameleon.class, EntityDataSerializers.BOOLEAN);

	/** Its eat animation (an entity event). */
	static final byte EAT_EVENT = 72;
	/** Cold Sweat's shedding timings: a try every 400 ticks, 36000 between sheds, a 10% chance; 600 ticks to come loose; 6000 to be pulled off. */
	static final int SHED_INTERVAL = 400, SHED_COOLDOWN = 36000, TIME_TO_SHED = 600, SHED_TIME_LIMIT = 6000;
	static final double SHED_CHANCE = 0.10;
	static final int EAT_ANIM_LENGTH = 6;
	/** The colour's range (biome temperature): the middle stays green, the ends go full red or blue. */
	public static final float MIN_TEMP = -0.5F, MAX_TEMP = 2.0F, MID_TEMP = (MIN_TEMP + MAX_TEMP) / 2.0F;

	private int ageTicks = 0;
	private int feedCooldown = 0;
	private int lastShed = 0;
	private int eatTimestamp = 0;
	private boolean hasBred = false;
	private final Set<UUID> trusted = new HashSet<>();
	private final Map<String, Integer> cooldowns = new HashMap<>();

	// the model's look, kept between frames (client)
	public float xRotHead = 0;
	public float yRotHead = 0;
	public float xRotLeftEye = 0;
	public float yRotLeftEye = 0;
	public float xRotRightEye = 0;
	public float yRotRightEye = 0;
	public float xRotTail = 0;
	public float tailPhase = 0;
	public float opacity = 1;
	public float animTime = 0;
	public final Map<String, Object> animStates = new HashMap<>();

	float eatAnimationTimer = 0;
	float desiredTemp = MID_TEMP;

	boolean mountSneaking = false;
	int mountSneakCount = 0;
	int lastMountSneak = 0;

	public Chameleon(EntityType<? extends Chameleon> type, Level level) {
		super(type, level);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.6));
		this.goalSelector.addGoal(2, new BreedGoal(this, 1.0D));
		this.goalSelector.addGoal(3, new ChameleonGoals.EatObjects(this, Chameleons.EATS));
		this.goalSelector.addGoal(4, new ChameleonGoals.EdibleTempt(this, 1.25, false));
		this.goalSelector.addGoal(4, new FollowParentGoal(this, 1.1D));
		this.goalSelector.addGoal(5, new ChameleonGoals.LazyLook(this));
		this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 1.0D));
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, 10.0D).add(Attributes.MOVEMENT_SPEED, 0.16D).add(Attributes.ATTACK_KNOCKBACK, 0.0D)
			.add(Attributes.ATTACK_DAMAGE, 4.0D);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SHED_TIME, -1);
		builder.define(HURT_AT, 0L);
		builder.define(TRACKING_POS, BlockPos.ZERO);
		builder.define(TEMPERATURE, MID_TEMP);
		builder.define(SEARCHING, false);
	}

	@Override
	public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
		if (this.getVehicle() instanceof Player player) {
			// on your head it's out of harm's way, and you can't hit it yourself
			if (source.is(net.minecraft.tags.DamageTypeTags.IS_FALL) || source.getEntity() == player
				|| source.typeHolder().is(net.minecraft.world.damagesource.DamageTypes.IN_WALL)) {
				return true;
			}
			return player.isCreative() || player.isInvulnerableTo(level, source);
		}
		return super.isInvulnerableTo(level, source);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		// pull loose skin off
		if (makeShed(this)) {
			return InteractionResult.SUCCESS;
		}
		ItemStack stack = player.getItemInHand(hand);
		ChameleonEdibles.Edible edible = ChameleonEdibles.of(stack);
		if (edible != null) {
			if (this.feedCooldown <= 0 && this.getCooldown(edible) <= 0 && edible.shouldEat(stack, this, player)) {
				this.feedCooldown = 10;
				if (!player.level().isClientSide()) {
					// toss it one, for it to snap up
					ItemEntity dropped = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), stack.copyWithCount(1));
					dropped.setDeltaMovement(player.getLookAngle().scale(0.3));
					dropped.setPickUpDelay(40);
					dropped.setThrower(player);
					dropped.setAttached(Chameleons.RECIPIENT, this.getUUID());
					player.level().addFreshEntity(dropped);
					player.stopUsingItem();
					this.usePlayerItem(player, hand, stack);
				}
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.CONSUME;
		}
		if (stack.isEmpty() && this.isPlayerTrusted(player) && player.getPassengers().isEmpty() && !this.level().isClientSide()) {
			if (this.startRiding(player) && player instanceof ServerPlayer sp) {
				sp.connection.send(new ClientboundSetPassengersPacket(player));
			}
			return InteractionResult.SUCCESS;
		}
		return InteractionResult.PASS;
	}

	public static boolean makeShed(Entity entity) {
		if (entity instanceof Chameleon chameleon && chameleon.canShed()) {
			chameleon.shedItems();
			chameleon.lastShed = chameleon.ageTicks;
			chameleon.stopShedding();
			if (!entity.level().isClientSide()) {
				chameleon.playSound(Chameleons.SHED, chameleon.getSoundVolume(), chameleon.getVoicePitch());
			}
			return true;
		}
		return false;
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(Chameleons.TAMING);
	}

	@Override
	public boolean canFallInLove() {
		return super.canFallInLove() && !this.isBaby() && !this.isInLove() && !this.hasBred;
	}

	@Override
	protected void ageBoundaryReached() {
		super.ageBoundaryReached();
		if (!this.isBaby() && this.level() instanceof ServerLevel) {
			this.shedItems();
		}
	}

	private void shedItems() {
		if (this.level() instanceof ServerLevel level) {
			int count = 1 + this.random.nextInt(3);
			this.spawnAtLocation(level, new ItemStack(Chameleons.MOLT, count));
		}
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob parent) {
		return Chameleons.CHAMELEON.create(level, EntitySpawnReason.BREEDING);
	}

	@Override
	public void spawnChildFromBreeding(ServerLevel level, Animal mate) {
		super.spawnChildFromBreeding(level, mate);
		this.hasBred = true;
		if (mate instanceof Chameleon other) {
			other.hasBred = true;
		}
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.isSearching() ? null : Chameleons.AMBIENT;
	}

	@Override
	protected @Nullable SoundEvent getHurtSound(DamageSource source) {
		return Chameleons.HURT;
	}

	@Override
	protected @Nullable SoundEvent getDeathSound() {
		return Chameleons.DEATH;
	}

	@Override
	protected float getSoundVolume() {
		return 0.7F;
	}

	public boolean isWalking() {
		Vec3 move = this.getDeltaMovement();
		return Math.sqrt(move.x * move.x + move.z * move.z) > 0.005;
	}

	@Override
	public int getHeadRotSpeed() {
		return 20;
	}

	@Override
	public int getMaxHeadYRot() {
		return 60;
	}

	@Override
	public void tick() {
		super.tick();
		this.ageTicks++;
		if (this.feedCooldown > 0) {
			this.feedCooldown--;
		}
		if (this.eatAnimationTimer > 0) {
			this.eatAnimationTimer--;
		}

		if (this.level() instanceof ServerLevel level) {
			int shedTime = this.getShedTime();
			if (this.tickCount % SHED_INTERVAL == 0 && shedTime < 0 && !this.isBaby() && this.random.nextDouble() < SHED_CHANCE
				&& this.ageTicks - this.lastShed > SHED_COOLDOWN) {
				this.startShedding();
			}
			if (shedTime > -1) {
				this.setShedTime(shedTime + 1);
			}
			if (shedTime == TIME_TO_SHED) {
				this.gameEvent(GameEvent.ENTITY_ACTION);
				this.playSound(Chameleons.SHED_READY, this.getSoundVolume(), this.getVoicePitch());
			}
			if (shedTime - TIME_TO_SHED > SHED_TIME_LIMIT) {
				// nobody pulled it off: it comes away in flakes
				this.stopShedding();
				this.lastShed = this.ageTicks;
				this.playSound(Chameleons.SHED_FAIL, this.getSoundVolume(), this.getVoicePitch());
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Chameleons.MOLT), this.getX(), this.getY() + this.getBbHeight() / 2,
					this.getZ(), 20, this.getBbWidth() / 2 + 0.2, this.getBbHeight() / 2 + 0.2, this.getBbWidth() / 2 + 0.2, 0.05);
			}
			// its colour follows the land's warmth
			if (this.tickCount % 20 == 0 || this.tickCount == 1) {
				this.desiredTemp = Mth.clamp(landTemperature(level, this.blockPosition()), MIN_TEMP, MAX_TEMP);
			}
			this.setTemperature(this.getTemperature() + (this.desiredTemp - this.getTemperature()) * 0.03F);
			// a trusted rider's double sneak lets it down
			if (this.getVehicle() instanceof ServerPlayer player) {
				if (player.isCrouching()) {
					if (!this.mountSneaking) {
						if (player.tickCount - this.lastMountSneak < 8 || this.mountSneakCount == 0) {
							this.mountSneakCount++;
						} else {
							this.mountSneakCount = 0;
						}
						this.lastMountSneak = player.tickCount;
						this.mountSneaking = true;
						if (this.mountSneakCount >= 2) {
							this.stopRiding();
							player.connection.send(new ClientboundSetPassengersPacket(player));
							this.boardingCooldown = 10;
							this.mountSneakCount = 0;
						}
					}
				} else {
					this.mountSneaking = false;
				}
			}
			// pointing the way: green sparks; after 5 minutes, or once you're there, it lets it go
			if (this.tickCount % 5 == 0 && this.isTracking()) {
				if (this.random.nextDouble() < 0.3) {
					level.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + this.getBbHeight() / 2, this.getZ(), 1, 0.5, 0.5, 0.5, 0.01);
				}
				if (this.tickCount % 20 == 0) {
					BlockPos to = this.getTrackingPos();
					if (this.ageTicks - this.eatTimestamp > 6000) {
						this.clearTrackingPos();
					} else if (Math.sqrt(Math.pow(this.getX() - to.getX(), 2) + Math.pow(this.getZ() - to.getZ(), 2)) < 20) {
						this.clearTrackingPos();
						this.particles(ParticleTypes.HAPPY_VILLAGER, 20);
					}
				}
			}
			this.cooldowns.replaceAll((k, v) -> Math.max(0, v - 1));
		} else if (this.random.nextDouble() < 0.2 && this.canShed()) {
			this.level().addParticle(new ItemParticleOption(ParticleTypes.ITEM, Chameleons.MOLT),
				this.getX() + (this.random.nextDouble() - 0.5) * this.getBbWidth(), this.getY() + this.random.nextDouble() * this.getBbHeight(),
				this.getZ() + (this.random.nextDouble() - 0.5) * this.getBbWidth(), 0.01, 0.05, 0.01);
		}

		// riding: it looks where you look
		if (this.getVehicle() instanceof Player player) {
			float playerHeadYaw = player.yHeadRot;
			this.yHeadRot = Mth.clamp(this.yHeadRot, playerHeadYaw - 50, playerHeadYaw + 50);
			this.yBodyRot = playerHeadYaw;
		}
	}

	/** How warm the land at {@code pos} is, as a biome's temperature (the Nether counts as 2). */
	static float landTemperature(ServerLevel level, BlockPos pos) {
		return level.getBiome(pos).value().getBaseTemperature();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() != null && !this.isInvulnerableTo(level, source)) {
			this.entityData.set(HURT_AT, level.getGameTime());
		}
		return super.hurtServer(level, source, amount);
	}

	/** It snapped {@code entity} up. */
	void onEatEntity(Entity entity) {
		if (this.level().isClientSide()) {
			return;
		}
		if (entity instanceof ItemEntity item) {
			ItemStack stack = item.getItem();
			ChameleonEdibles.Edible edible = ChameleonEdibles.of(stack);
			if (edible != null) {
				if (edible.onEaten(stack, this, item.getOwner()) == ChameleonEdibles.Result.SUCCESS) {
					this.setCooldown(edible, edible.cooldown(this.random));
				} else {
					this.setCooldown(edible, edible.cooldown(this.random) / 4);
				}
			}
		}
		this.eatTimestamp = this.ageTicks;
	}

	void eatAnimation() {
		if (this.eatAnimationTimer <= 0) {
			this.level().broadcastEntityEvent(this, EAT_EVENT);
			this.eatAnimationTimer = EAT_ANIM_LENGTH;
		}
	}

	@Override
	public void handleEntityEvent(byte id) {
		if (id == EAT_EVENT) {
			this.eatAnimationTimer = EAT_ANIM_LENGTH;
		} else {
			super.handleEntityEvent(id);
		}
	}

	void particles(ParticleOptions particle, int count) {
		if (this.level() instanceof ServerLevel level) {
			level.sendParticles(particle, this.getX(), this.getY() + this.getBbHeight() / 2, this.getZ(), count,
				this.getBbWidth() / 2 + 0.2, this.getBbHeight() / 2 + 0.2, this.getBbWidth() / 2 + 0.2, 0.01);
		}
	}

	public float getEatTimer() {
		return this.eatAnimationTimer;
	}

	public int getEatAnimLength() {
		return EAT_ANIM_LENGTH;
	}

	public int getTimeToShed() {
		return TIME_TO_SHED;
	}

	public int getShedTime() {
		return this.entityData.get(SHED_TIME);
	}

	void setShedTime(int shedTime) {
		this.entityData.set(SHED_TIME, shedTime);
	}

	void startShedding() {
		if (this.getShedTime() < 0) {
			this.setShedTime(0);
		}
	}

	void stopShedding() {
		this.setShedTime(-1);
	}

	public boolean isShedding() {
		return this.getShedTime() >= 0;
	}

	public boolean canShed() {
		return this.getShedTime() >= TIME_TO_SHED;
	}

	void addTrustedPlayer(UUID player) {
		this.trusted.add(player);
	}

	boolean isPlayerTrusted(@Nullable Entity player) {
		return player != null && this.trusted.contains(player.getUUID());
	}

	boolean isPlayerTrusted(UUID player) {
		return this.trusted.contains(player);
	}

	public float getTemperature() {
		return this.entityData.get(TEMPERATURE);
	}

	void setTemperature(float temperature) {
		this.entityData.set(TEMPERATURE, temperature);
	}

	void setSearching(boolean searching) {
		this.entityData.set(SEARCHING, searching);
	}

	boolean isSearching() {
		return this.entityData.get(SEARCHING);
	}

	/** The game time it was last hurt by something. */
	public long getHurtAt() {
		return this.entityData.get(HURT_AT);
	}

	void setTrackingPos(BlockPos pos) {
		this.entityData.set(TRACKING_POS, pos);
	}

	void clearTrackingPos() {
		this.entityData.set(TRACKING_POS, BlockPos.ZERO);
	}

	public BlockPos getTrackingPos() {
		return this.entityData.get(TRACKING_POS);
	}

	public boolean isTracking() {
		return !this.entityData.get(TRACKING_POS).equals(BlockPos.ZERO);
	}

	void setCooldown(ChameleonEdibles.Edible edible, int time) {
		this.cooldowns.put(edible.name(), time);
	}

	int getCooldown(ChameleonEdibles.Edible edible) {
		return this.cooldowns.getOrDefault(edible.name(), 0);
	}

	boolean isTamingItem(ItemStack item) {
		return item.is(Chameleons.TAMING);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.store("TrustedPlayers", UUIDUtil.CODEC.listOf(), List.copyOf(this.trusted));
		output.putInt("LastShed", this.lastShed);
		output.putInt("ShedTime", this.getShedTime());
		output.putInt("AgeTicks", this.ageTicks);
		output.putInt("EatTimestamp", this.eatTimestamp);
		output.putBoolean("HasBred", this.hasBred);
		if (this.isTracking()) {
			output.putLong("TrackingPos", this.getTrackingPos().asLong());
		}
		output.putFloat("Temperature", this.getTemperature());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.trusted.clear();
		this.trusted.addAll(input.read("TrustedPlayers", UUIDUtil.CODEC.listOf()).orElse(List.of()));
		this.lastShed = input.getIntOr("LastShed", 0);
		this.setShedTime(input.getIntOr("ShedTime", -1));
		this.ageTicks = input.getIntOr("AgeTicks", 0);
		this.eatTimestamp = input.getIntOr("EatTimestamp", 0);
		this.hasBred = input.getBooleanOr("HasBred", false);
		long tracking = input.getLongOr("TrackingPos", 0L);
		this.setTrackingPos(tracking == 0L ? BlockPos.ZERO : BlockPos.of(tracking));
		this.setTemperature(input.getFloatOr("Temperature", MID_TEMP));
		this.desiredTemp = this.getTemperature();
	}
}
