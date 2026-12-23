package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.primal.EagleBody.Way;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A harpy or a Philippine eagle ({@link EagleBreed}): Primal's bird (MIT, see licenses/primal-MIT.txt), flown by our own
 * {@link EagleMind}. A chick can't fly: it sits in the nest until it's grown.
 */
public class WildEagle extends TamableAnimal implements EagleBody {
	/** Primal's numbers: health, pace on foot and on the wing, strike, sight, and the step it takes without a jump. */
	static final double HEALTH = 20.0, SPEED = 0.24, FLYING = 0.4, STRIKE = 1.5, SIGHT = 48.0, STEP = 2.0;
	/** It beats its wings this often (ticks), as drawn. */
	private static final int BEAT = 15;
	/** What little it slows of itself on the wing, a tick. */
	private static final double DRAG = 0.98;
	private static final byte EVENT_LOOK_OUT = 64, EVENT_PREEN = 65;
	private static final EntityDataAccessor<Byte> WAY = SynchedEntityData.defineId(WildEagle.class, EntityDataSerializers.BYTE);
	private static final Way[] WAYS = Way.values();

	public final EagleBreed breed;
	final EagleMind mind = new EagleMind(this, this);
	/** (Client) its moves. */
	public final AnimationState lookOut = new AnimationState(), preen = new AnimationState();
	/** (Client) how far folded, stooping and gliding it's drawn, each easing to 0 or 1 and as it was a tick ago. */
	private final float[] eased = new float[WAYS.length], easedOld = new float[WAYS.length];

	public WildEagle(EntityType<? extends WildEagle> type, Level level, EagleBreed breed) {
		super(type, level);
		this.breed = breed;
		this.eased[0] = this.easedOld[0] = 1.0F;
		this.moveControl = new Wings(this);
		this.lookControl = new LookControl(this) {
			@Override
			public void tick() {
				// (on the wing it looks where it goes: EagleMind#point)
				if (!WildEagle.this.way().aloft()) {
					super.tick();
				}
			}
		};
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.FLYING_SPEED, FLYING)
			.add(Attributes.ATTACK_DAMAGE, STRIKE).add(Attributes.FOLLOW_RANGE, SIGHT).add(Attributes.STEP_HEIGHT, STEP);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this) {
			@Override
			public boolean canUse() {
				return WildEagle.this.isBaby() && super.canUse();
			}
		});
		// (this runs from the constructor, before its mind is there: its own goals join on the first tick, see customServerAiStep)
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8) {
			@Override
			public boolean canUse() {
				// (a chick keeps to its nest)
				return WildEagle.this.isBaby() && WildEagle.this.mind.nest() == null && super.canUse();
			}
		});
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(WAY, (byte) 0);
	}

	// ---- its body --------------------------------------------------------------------------------------------------------

	@Override
	public Way way() {
		return WAYS[this.entityData.get(WAY)];
	}

	@Override
	public void way(Way way) {
		this.entityData.set(WAY, (byte) way.ordinal());
	}

	@Override
	public void fidget(Fidget what) {
		this.level().broadcastEntityEvent(this, what == Fidget.PREEN ? EVENT_PREEN : EVENT_LOOK_OUT);
	}

	@Override
	public SoundEvent screech() {
		return PrimalEagles.SCREECH;
	}

	/** (Client) how far it's drawn in {@code way}, 0 to 1. */
	public float drawn(Way way, float partialTick) {
		int i = way.ordinal();
		return this.easedOld[i] + (this.eased[i] - this.easedOld[i]) * partialTick;
	}

	@Override
	public void handleEntityEvent(byte id) {
		switch (id) {
			case EVENT_LOOK_OUT -> this.lookOut.start(this.tickCount);
			case EVENT_PREEN -> this.preen.start(this.tickCount);
			default -> super.handleEntityEvent(id);
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			Way way = this.way();
			for (int i = 0; i < WAYS.length; i++) {
				this.easedOld[i] = this.eased[i];
				this.eased[i] += ((i == way.ordinal() ? 1.0F : 0.0F) - this.eased[i]) * 0.35F;
			}
		} else if (this.way() == Way.FLAPPING && this.tickCount % BEAT == 0) {
			this.playSound(PrimalEagles.FLAP, 0.15F, 1.0F);
		}
	}

	private boolean given;

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (!this.given) {
			this.given = true;
			this.goalSelector.addGoal(1, new EagleHunt(this.mind));
			this.goalSelector.addGoal(4, new EagleDay(this.mind));
		}
		boolean flies = !this.isBaby();
		if (flies != this.navigation instanceof FlyingPathNavigation) {
			this.navigation.stop();
			this.navigation = flies ? new FlyingPathNavigation(this, level) : new GroundPathNavigation(this, level);
		}
		this.mind.think(level);
		for (Entity caught : this.getPassengers()) {
			// (its fall is counted from where it's let go)
			caught.resetFallDistance();
		}
	}

	/** On the wing it goes as its mind steers it, without the drag of the air another creature has. */
	@Override
	public void travel(Vec3 input) {
		if (this.way().aloft() && this.isNoGravity()) {
			this.move(MoverType.SELF, this.getDeltaMovement());
			this.setDeltaMovement(this.getDeltaMovement().scale(DRAG));
			return;
		}
		super.travel(input);
	}

	/** Its paths, flown: each stretch is steered by {@link EagleMind#steer}. A chick walks them. */
	private static final class Wings extends MoveControl<WildEagle> {
		Wings(WildEagle eagle) {
			super(eagle);
		}

		@Override
		public void tick() {
			if (!this.mob.way().aloft()) {
				super.tick();
			} else if (this.operation == Operation.MOVE_TO) {
				this.operation = Operation.WAIT;
				this.mob.mind.steer(new Vec3(this.wantedX, this.wantedY, this.wantedZ), EagleMind.PACE * this.speedModifier, 0.25);
			}
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return this.isBaby() && super.causeFallDamage(distance, multiplier, source);
	}

	@Override
	protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
		if (this.isBaby()) {
			super.checkFallDamage(y, onGround, state, pos);
		}
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt) {
			this.mind.hurt();
			if (this.way() == Way.FOLDED) {
				this.way(Way.STANDING);
			}
		}
		return hurt;
	}

	// ---- what it carries -------------------------------------------------------------------------------------------------

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty() && !this.isBaby();
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction move) {
		Vec3 at = EagleMind.hold(this, passenger);
		move.accept(passenger, at.x, at.y, at.z);
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		// (what it has caught never steers it)
		return null;
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		return passenger.position();
	}

	// ---- young -----------------------------------------------------------------------------------------------------------

	@Override
	public boolean isFood(ItemStack stack) {
		return false;
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return PrimalEagles.type(this.breed).create(level, net.minecraft.world.entity.EntitySpawnReason.BREEDING);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("aloft", this.way().aloft());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.way(input.getBooleanOr("aloft", false) ? Way.FLAPPING : Way.STANDING);
	}

	// ---- its voice -------------------------------------------------------------------------------------------------------

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return PrimalEagles.IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return PrimalEagles.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return PrimalEagles.DEATH;
	}

	@Override
	public float getVoicePitch() {
		return super.getVoicePitch() * this.breed.voice;
	}

	@Override
	public int getAmbientSoundInterval() {
		return 400;
	}
}
