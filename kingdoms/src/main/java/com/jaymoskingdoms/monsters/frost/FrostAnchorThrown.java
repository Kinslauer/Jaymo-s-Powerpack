package com.jaymoskingdoms.monsters.frost;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A frost anchor in the air, stuck where it landed, or being hauled back ({@link FrostAnchorItem}). The anchor is the
 * projectile: throwing it takes it out of the hand, so it is the one anchor and is not made from nothing. It flies on a chain
 * ({@code fly}), hurts what it strikes (harder the higher it was thrown from: {@link #HEIGHT_BONUS}) and sticks where it stops
 * ({@code stuck}). Its thrower hauls it back ({@code haul}: sneak and use, or use on it), and it tears through whatever is in the
 * way, hurting it and dragging it along, and comes to their hand. Walked over by its thrower it is picked up. One that is let be
 * too long, or whose thrower is gone, falls as the item it is.
 */
public class FrostAnchorThrown extends Projectile implements GeoEntity {
	// ---- tuning ----
	/** The harm of the throw (half hearts), the bonus per block it was thrown from above what it strikes, and the most of that bonus. */
	public static final float THROW_DAMAGE = 14.0F, HEIGHT_BONUS = 0.9F, HEIGHT_BONUS_MOST = 14.0F;
	/** The harm of the haul to what it tears through, and how hard it drags it. */
	static final float HAUL_DAMAGE = 7.0F;
	static final double HAUL_SPEED = 1.5, HAUL_REACH = 1.3, DRAG = 0.5;
	/** How fast it is thrown, how far it goes (blocks) before it turns back by itself, and how it falls (blocks a tick squared). */
	public static final float THROW_SPEED = 2.4F;
	static final double RANGE = 34.0, GRAVITY = 0.025;
	/** How far (blocks) from its thrower an anchor is still theirs to haul. */
	public static final double RANGE_OUT = 64.0;
	/** How long it sticks before it falls as an item (ticks), and how near its thrower picks it up (blocks). */
	static final int STUCK_LIFE = 20 * 60 * 5;
	static final double PICK_UP = 1.8;
	/** Its state: in the air, stuck, being hauled. */
	static final int FLYING = 0, STUCK = 1, HAULING = 2;

	static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(FrostAnchorThrown.class, EntityDataSerializers.INT);

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private static final RawAnimation FLY = RawAnimation.begin().thenLoop("animation.frost_anchor_thrown.fly"),
		STUCK_ANIM = RawAnimation.begin().thenLoop("animation.frost_anchor_thrown.stuck"),
		HAUL = RawAnimation.begin().thenLoop("animation.frost_anchor_thrown.haul");

	private ItemStack anchor = ItemStack.EMPTY;
	private double thrownFrom;
	private int stuckFor;
	private boolean keep = true;
	private final Set<Integer> torn = new HashSet<>();

	public FrostAnchorThrown(EntityType<? extends FrostAnchorThrown> type, Level level) {
		super(type, level);
	}

	/** The anchor {@code stack} thrown by {@code thrower}; {@code keep} false for one thrown by someone who has infinite materials (it is not returned). */
	public FrostAnchorThrown(Level level, LivingEntity thrower, ItemStack stack, boolean keep) {
		this(FrostGiants.FROST_ANCHOR_THROWN, level);
		this.setOwner(thrower);
		this.anchor = stack;
		this.keep = keep;
		this.thrownFrom = thrower.getEyeY();
		this.setPos(thrower.getX(), thrower.getEyeY() - 0.2, thrower.getZ());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(STATE, FLYING);
	}

	public int state() {
		return this.entityData.get(STATE);
	}

	private void state(int state) {
		this.entityData.set(STATE, state);
	}

	/** Its thrower has it hauled back (the haul starts only from the air or from where it stuck). */
	public void haul() {
		if (this.state() != HAULING) {
			this.state(HAULING);
			this.torn.clear();
			this.setNoGravity(true);
			this.playSound(SoundEvents.CHAIN_PLACE, 1.2F, 0.6F);
		}
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<FrostAnchorThrown>("state", 2, test -> test.setAndContinue(switch (test.animatable().state()) {
			case STUCK -> STUCK_ANIM;
			case HAULING -> HAUL;
			default -> FLY;
		})));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	@Override
	protected boolean canHitEntity(Entity entity) {
		return super.canHitEntity(entity) && entity instanceof LivingEntity && entity != this.getOwner() && !(entity instanceof FrostGiant)
			&& !this.torn.contains(entity.getId());
	}

	@Override
	public void tick() {
		super.tick();
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		Entity owner = this.getOwner();
		if (owner == null || !owner.isAlive() || owner.level() != this.level()) {
			this.fall(level);
			return;
		}
		switch (this.state()) {
			case FLYING -> this.fly(level, owner);
			case STUCK -> this.stuck(level, owner);
			default -> this.hauling(level, owner);
		}
		this.pointAway(owner);
	}

	/** Its front faces away from its thrower: the chain trails back to them. */
	private void pointAway(Entity owner) {
		Vec3 out = this.position().subtract(owner.getEyePosition());
		if (out.lengthSqr() > 1.0E-4) {
			this.setYRot((float) (Mth.atan2(out.x, out.z) * Mth.RAD_TO_DEG));
			this.setXRot((float) (Mth.atan2(-out.y, out.horizontalDistance()) * Mth.RAD_TO_DEG));
			this.yRotO = this.getYRot();
			this.xRotO = this.getXRot();
		}
	}

	private void fly(ServerLevel level, Entity owner) {
		Vec3 move = this.getDeltaMovement().add(0.0, -GRAVITY, 0.0);
		this.setDeltaMovement(move);
		HitResult hit = ProjectileUtil.getHitResultOnMoveVector(this, this::canHitEntity);
		if (hit.getType() == HitResult.Type.ENTITY) {
			this.strike(level, ((EntityHitResult) hit).getEntity(), owner);
			return;
		}
		if (hit.getType() == HitResult.Type.BLOCK) {
			this.setPos(hit.getLocation());
			this.stick(level, Vec3.atCenterOf(((BlockHitResult) hit).getBlockPos()));
			return;
		}
		this.setPos(this.position().add(move));
		if (this.position().distanceToSqr(owner.getEyePosition()) > RANGE * RANGE) {
			this.haul();
		}
		if (this.tickCount % 3 == 0) {
			level.sendParticles(ParticleTypes.SNOWFLAKE, this.getX(), this.getY(), this.getZ(), 1, 0.05, 0.05, 0.05, 0.0);
		}
	}

	/** It strikes {@code target}: hurt, harder for the height it came from, and it sticks there. */
	private void strike(ServerLevel level, Entity target, Entity owner) {
		float bonus = (float) Mth.clamp((this.thrownFrom - target.getY()) * HEIGHT_BONUS, 0.0, HEIGHT_BONUS_MOST);
		if (target.hurtServer(level, owner instanceof LivingEntity living ? this.damageSources().mobProjectile(this, living) : this.damageSources().thrown(this, owner),
			THROW_DAMAGE + bonus)) {
			level.playSound(null, target.blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.9F, 0.8F);
			level.sendParticles(ParticleTypes.SNOWFLAKE, target.getX(), target.getY(0.5), target.getZ(), 14, 0.3, 0.4, 0.3, 0.1);
		}
		this.setPos(target.getX(), target.getY(0.5), target.getZ());
		this.stick(level, this.position());
	}

	private void stick(ServerLevel level, Vec3 at) {
		this.setDeltaMovement(Vec3.ZERO);
		this.state(STUCK);
		this.stuckFor = 0;
		level.playSound(null, this.blockPosition(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	private void stuck(ServerLevel level, Entity owner) {
		if (++this.stuckFor > STUCK_LIFE) {
			this.fall(level);
			return;
		}
		if (owner instanceof Player player && player.distanceToSqr(this) < PICK_UP * PICK_UP) {
			this.giveBack(level, player);
		}
	}

	private void hauling(ServerLevel level, Entity owner) {
		Vec3 to = owner.getBoundingBox().getCenter().subtract(this.position());
		if (to.length() < HAUL_REACH) {
			if (owner instanceof Player player) {
				this.giveBack(level, player);
			} else {
				this.fall(level);
			}
			return;
		}
		Vec3 step = to.normalize().scale(HAUL_SPEED);
		this.setDeltaMovement(step);
		this.setPos(this.position().add(step));
		// what it passes is hurt once and dragged along with it
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(HAUL_REACH), this::canHitEntity)) {
			this.torn.add(e.getId());
			if (e.hurtServer(level, owner instanceof LivingEntity living ? this.damageSources().mobProjectile(this, living) : this.damageSources().thrown(this, owner), HAUL_DAMAGE)) {
				e.setDeltaMovement(e.getDeltaMovement().add(step.scale(DRAG)));
				e.syncVelocity = true;
			}
		}
		level.sendParticles(ParticleTypes.SNOWFLAKE, this.getX(), this.getY(), this.getZ(), 2, 0.1, 0.1, 0.1, 0.0);
	}

	/** It comes to {@code player}'s hand (or their pack, or their feet if that is full). */
	private void giveBack(ServerLevel level, Player player) {
		if (this.keep) {
			ItemStack stack = this.anchor.copy();
			player.getInventory().placeItemBackInInventory(stack, net.minecraft.util.Prediction.SERVER_ONLY);
			level.playSound(null, player.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.8F, 0.8F);
		}
		this.discard();
	}

	/** It falls as the item it is, where it is. */
	private void fall(ServerLevel level) {
		if (this.keep && !this.anchor.isEmpty()) {
			level.addFreshEntity(new ItemEntity(level, this.getX(), this.getY(), this.getZ(), this.anchor.copy()));
		}
		this.discard();
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		if (player == this.getOwner() && this.state() != HAULING) {
			if (!this.level().isClientSide()) {
				this.haul();
			}
			return InteractionResult.SUCCESS;
		}
		return super.interact(player, hand, location);
	}

	@Override
	public boolean isPickable() {
		return this.state() == STUCK;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		if (!this.anchor.isEmpty()) {
			output.store("Anchor", ItemStack.CODEC, this.anchor);
		}
		output.putInt("State", this.state());
		output.putBoolean("Keep", this.keep);
		output.putDouble("ThrownFrom", this.thrownFrom);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.anchor = input.read("Anchor", ItemStack.CODEC).orElse(ItemStack.EMPTY);
		this.state(input.getIntOr("State", FLYING));
		this.keep = input.getBooleanOr("Keep", true);
		this.thrownFrom = input.getDoubleOr("ThrownFrom", this.getY());
		this.setNoGravity(this.state() == HAULING);
	}
}
