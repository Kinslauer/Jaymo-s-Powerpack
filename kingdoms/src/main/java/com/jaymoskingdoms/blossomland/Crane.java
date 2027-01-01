package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.KitchenCompat;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The red-crowned crane of the paddies, in pairs.
 * <ul>
 * <li><b>What it does.</b> It wades the fields by day picking the pests off the young crop
 * ({@link #FORAGE_EVERY}), keeps by its mate, and in spring the pair dance: wings out, bowing and leaping.
 * It will not be run at: it leaves a sprinting player well alone, and lets a walking one come close.</li>
 * <li><b>Its nest.</b> A pair that has danced builds a nest on a paddy's bank ({@link CraneNest}) and lays an egg or two.
 * They take turns on it, and it hatches only while one is there. The brown chicks follow their parents about the paddy
 * and are grown in {@link #CHICK_TICKS}.</li>
 * <li><b>What comes back.</b> Every crop a crane has picked over grows on a stage, so a village whose paddies keep
 * their cranes takes in more rice than one that has driven them off.</li>
 * <li><b>Looked after.</b> Nothing to give it: leave the paddies wet and walk, don't run, among them. Break a
 * nest with eggs in it and the pair cry out and are gone; they don't build again for days ({@link #NEST_REST}).</li>
 * </ul>
 */
public class Crane extends BlossomAnimal {
	/** The dancing pose (wings out); the model flaps from this pose number up. */
	public static final int DANCING = 2;
	static final double HEALTH = 12.0, SPEED = 0.22;
	static final int FORAGE_EVERY = 1200, FORAGE_JITTER = 600, PECK_TICKS = 40;
	static final int DANCE_TICKS = 120, DANCE_REST = 6000, HOP_EVERY = 20;
	static final double MATE_RANGE = 5.0;

	/** How far they look for a place to nest, and how often (ticks). */
	static final int NEST_RANGE = 12, NEST_EVERY = 100;
	/** After a brood, or a nest lost, they build no other this long (ticks). */
	static final int NEST_REST = 72000;
	/** No nest this near another (blocks), and none where this many cranes live this near already. */
	static final int NEST_APART = 8, CRANES_MOST = 8;
	static final double CRANES_NEAR = 32.0;
	/** Each turn on the nest (ticks); each second of it, one in this many that the eggs come on a step: about a day to hatch. */
	static final int TURN = 3000, BROOD_ODDS = 400;
	static final int CHICK_TICKS = 48000;
	static final float CHICK_SIZE = 0.45F, TWO_EGGS = 0.6F;

	private int forageIn, danceRest, danceLeft, nestRest;
	/** Its nest, with eggs in it; whether it is the one that laid them (the two sit by turns). */
	private @Nullable BlockPos nest;
	private boolean laid;
	/** It has danced and is looking for a place to nest with this one. */
	private @Nullable Crane with;

	public Crane(EntityType<? extends Crane> type, Level level) {
		super(type, level);
		this.forageIn = this.random.nextInt(FORAGE_EVERY);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.SAFE_FALL_DISTANCE, 12.0);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, this.fleePredators(12.0F, 1.5));
		this.goalSelector.addGoal(1, new AvoidEntityGoal<>(this, Player.class, 10.0F, 1.4, 1.8, e -> e.isSprinting()));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.8));
		this.goalSelector.addGoal(2, new Dance());
		this.goalSelector.addGoal(3, new Sit());
		this.goalSelector.addGoal(3, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(3, new SeekBlock(NEST_RANGE, 3, NEST_EVERY, 1.0, 1.8) {
			@Override
			protected boolean wants() {
				return Crane.this.with != null && Crane.this.with.isAlive() && Crane.this.nestRest == 0 && Crane.this.nest == null;
			}

			@Override
			protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
				return CraneNest.spot(level, pos, state);
			}

			@Override
			protected void arrive(ServerLevel level, BlockPos pos) {
				Crane.this.settle(level, pos);
			}
		});
		this.goalSelector.addGoal(4, new SeekBlock(8, 2, 100, 1.0, 1.8) {
			@Override
			protected boolean wants() {
				return !Crane.this.isBaby() && Crane.this.forageIn == 0 && Crane.this.level().isBrightOutside();
			}

			@Override
			protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
				return state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state);
			}

			@Override
			protected void arrive(ServerLevel level, BlockPos pos) {
				// the pests it takes off a young plant are a stage of growth given back
				BlockState state = level.getBlockState(pos);
				CropBlock crop = (CropBlock) state.getBlock();
				level.setBlock(pos, crop.getStateForAge(Math.min(crop.getMaxAge(), crop.getAge(state) + 1)), 2);
				Crane.this.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
				Crane.this.headDown(PECK_TICKS);
				Crane.this.forageIn = FORAGE_EVERY + Crane.this.random.nextInt(FORAGE_JITTER);
			}
		});
		this.goalSelector.addGoal(5, new KeepTogether(8.0, 1.0));
		this.goalSelector.addGoal(6, new RandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.forageIn > 0) {
			this.forageIn--;
		}
		if (this.danceRest > 0) {
			this.danceRest--;
		}
		if (this.nestRest > 0) {
			this.nestRest--;
		}
		if (this.nest != null && (this.tickCount + this.getId()) % 40 == 0 && level.isLoaded(this.nest) && !eggs(level, this.nest)) {
			// hatched under the other one, or gone
			this.nest = null;
			this.nestRest = NEST_REST;
		}
	}

	// ---- the nest -----------------------------------------------------------------------------------------------------------

	private static boolean eggs(ServerLevel level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return state.is(BlossomAnimals.CRANE_NEST) && state.getValue(CraneNest.EGGS) > 0;
	}

	@Nullable BlockPos nest() {
		return this.nest;
	}

	/** The dance is done: the two of them look for a place to nest. */
	void pairUp(Crane mate) {
		if (!this.isBaby() && !mate.isBaby() && this.nest == null && mate.nest == null && this.nestRest == 0 && mate.nestRest == 0) {
			this.with = mate;
		}
	}

	/** Builds at {@code pos} and lays, unless another pair has the place or there are cranes enough. */
	private void settle(ServerLevel level, BlockPos pos) {
		Crane mate = this.with;
		this.with = null;
		if (mate == null) {
			return;
		}
		boolean taken = level.getEntitiesOfClass(Crane.class, this.getBoundingBox().inflate(CRANES_NEAR, 16.0, CRANES_NEAR)).size() >= CRANES_MOST;
		for (BlockPos p : BlockPos.betweenClosed(pos.offset(-NEST_APART, -2, -NEST_APART), pos.offset(NEST_APART, 2, NEST_APART))) {
			taken |= eggs(level, p);
		}
		if (taken) {
			return;
		}
		CraneNest.lay(level, pos, this.random.nextFloat() < TWO_EGGS ? 2 : 1);
		this.headDown(PECK_TICKS);
		this.nest = mate.nest = pos;
		this.laid = true;
		mate.laid = false;
	}

	/** The eggs come on a step under it, and hatch at the last. */
	void brood(ServerLevel level) {
		BlockPos at = this.nest;
		if (at == null) {
			return;
		}
		for (int chicks = CraneNest.brood(level, at); chicks > 0; chicks--) {
			Crane chick = BlossomAnimals.CRANE.create(level, EntitySpawnReason.BREEDING);
			if (chick != null) {
				chick.setAge(-CHICK_TICKS);
				chick.snapTo(at.getX() + 0.3 + 0.4 * this.random.nextDouble(), at.getY() + 0.3, at.getZ() + 0.3 + 0.4 * this.random.nextDouble(), this.random.nextFloat() * 360.0F, 0.0F);
				level.addFreshEntity(chick);
			}
		}
	}

	/** {@code player} broke the nest at {@code pos}: whoever's it was cries out and makes off. */
	static void robbed(ServerLevel level, BlockPos pos, Player player) {
		for (Crane c : level.getEntitiesOfClass(Crane.class, new AABB(pos).inflate(CRANES_NEAR), c -> pos.equals(c.nest))) {
			c.nest = null;
			c.nestRest = NEST_REST;
			c.setLastHurtByMob(player);
			c.playSound(SoundEvents.PARROT_HURT, 1.6F, 0.5F);
		}
	}

	@Override
	public float size() {
		return this.isBaby() ? CHICK_SIZE : 1.0F;
	}

	@Override
	public String coat() {
		return this.isBaby() ? "chick" : "";
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.storeNullable("nest", BlockPos.CODEC, this.nest);
		output.putBoolean("laid", this.laid);
		output.putInt("nest_rest", this.nestRest);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.nest = input.read("nest", BlockPos.CODEC).orElse(null);
		this.laid = input.getBooleanOr("laid", false);
		this.nestRest = input.getIntOr("nest_rest", 0);
	}

	/** Spring, or a world with no seasons. */
	private boolean courting() {
		String season = KitchenCompat.season(this.level());
		return season == null || season.equals("spring");
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.PARROT_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.PARROT_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.PARROT_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return this.isBaby() ? 1.5F : 0.6F;
	}

	/** Its turn on the eggs: it stands over them, bends to them now and then, and they come on under it. */
	private final class Sit extends Goal {
		Sit() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Crane me = Crane.this;
			return me.nest != null && (me.level().getGameTime() / TURN % 2L == 0L) == me.laid;
		}

		@Override
		public void tick() {
			Crane me = Crane.this;
			if (me.nest == null || !(me.level() instanceof ServerLevel level)) {
				return;
			}
			Vec3 on = Vec3.atBottomCenterOf(me.nest);
			if (me.position().distanceToSqr(on.add(0.0, me.getY() - on.y, 0.0)) > 0.3 || Math.abs(me.getY() - on.y) > 1.0) {
				if (me.getNavigation().isDone()) {
					me.getNavigation().moveTo(on.x, on.y, on.z, 1.0);
				}
				return;
			}
			me.getNavigation().stop();
			if (me.random.nextInt(60) == 0) {
				me.headDown(PECK_TICKS);
			}
			// (a goal is ticked every other tick)
			if (me.random.nextInt(BROOD_ODDS * 10) == 0) {
				me.brood(level);
			}
		}
	}

	/** The pair's dance: both stand facing, wings out, and hop. */
	private final class Dance extends Goal {
		private Crane mate;

		Dance() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			Crane me = Crane.this;
			if (me.danceLeft > 0) {
				return true;
			}
			if (me.isBaby() || me.danceRest > 0 || (me.tickCount + me.getId()) % 60 != 0 || !me.level().isBrightOutside() || !me.courting()) {
				return false;
			}
			List<Crane> near = me.level().getEntitiesOfClass(Crane.class, me.getBoundingBox().inflate(MATE_RANGE), c -> c != me && !c.isBaby() && c.danceRest == 0 && c.danceLeft == 0);
			if (near.isEmpty()) {
				return false;
			}
			this.mate = near.get(0);
			me.danceLeft = DANCE_TICKS;
			this.mate.danceLeft = DANCE_TICKS;
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return Crane.this.danceLeft > 0;
		}

		@Override
		public void start() {
			Crane.this.getNavigation().stop();
			Crane.this.setLook(DANCING);
		}

		@Override
		public void tick() {
			Crane me = Crane.this;
			me.danceLeft--;
			Crane partner = this.mate != null ? this.mate : me.level().getEntitiesOfClass(Crane.class, me.getBoundingBox().inflate(MATE_RANGE), c -> c != me).stream().findFirst().orElse(null);
			if (partner != null) {
				me.getLookControl().setLookAt(partner);
			}
			if (me.danceLeft % HOP_EVERY == (me.getId() & 1) * (HOP_EVERY / 2) && me.onGround()) {
				me.getJumpControl().jump();
			}
		}

		@Override
		public void stop() {
			if (Crane.this.danceLeft <= 0 && this.mate != null) {
				Crane.this.pairUp(this.mate);
			}
			Crane.this.danceLeft = 0;
			Crane.this.danceRest = DANCE_REST;
			Crane.this.setLook(STANDING);
			this.mate = null;
		}
	}
}
