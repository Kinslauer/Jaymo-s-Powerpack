package com.jaymoskingdoms.geese;

import com.jaymoskingdoms.creatures.Looks;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wild goose (Andy's migration picks, 2026-12-21): our own grey-brown goose with a black neck and a white cheek strap,
 * drawn by {@code CreatureRenderer} from {@code tools/gen_wild_geese.py}'s shape. It lives on lakes, rivers and fields in
 * the lands with seasons from spring to autumn, grazes, swims and honks, and is off from anyone who comes at it.
 * <ul>
 * <li><b>On the ground</b> it walks and grazes (head down now and then on grass), floats on water, and keeps an eye out:
 * a player who isn't sneaking within {@link #WARY}, a monster within {@link #WARY_MONSTER}, or a blow puts it to flight, a
 * honk and up and away to come down {@link #STARTLE_FAR} or so further off.</li>
 * <li><b>In the air</b> it is flown, not pathed: each tick it's steered toward the spot it was given ({@link #flyTo} for a
 * place in the sky, {@link #settleAt} for one to come down on), climbing over anything ahead and keeping clear of the
 * ground till it's coming down. {@link Migration} flies the flocks with it.</li>
 * <li>It's a real bird: an arrow brings it down, and it leaves feathers and a raw goose (roast if it burned).</li>
 * </ul>
 */
public class WildGoose extends Animal implements Looks {
	/** Poses for the renderer: standing, head down (grazing), and flying (it flaps from this one). */
	public static final int STANDING = 0, HEAD_DOWN = 1, FLYING = 2;
	static final double HEALTH = 10.0, SPEED = 0.22;
	/** Who puts it to flight: a player not sneaking this near, a monster this near (blocks); how far off it comes down. */
	static final double WARY = 6.0, WARY_MONSTER = 10.0, STARTLE_FAR = 28.0;
	/** Flying: its cruising pace (blocks a tick asked of it; it makes about six tenths of that), how quickly it turns to it. */
	static final double CRUISE = 0.75, TURN = 0.2;
	/** Flying: how high over the land it keeps when not coming down, and how high it goes on the way to a spot still far off. */
	static final double CLEAR = 4.0, OVER = 8.0;
	/** The longest a flight to the ground lasts (ticks) before it just comes down where it is. */
	static final int LONGEST_LANDING = 1200;
	/** Grazing: the odds each tick on grass, and how long the head stays down. */
	static final int GRAZE_ODDS = 300, GRAZE_TICKS = 60;
	/** How often it honks on the ground (ticks, on average). */
	static final int CALL_INTERVAL = 360;

	private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(WildGoose.class, EntityDataSerializers.INT);

	private boolean flying;
	private @Nullable Vec3 target;
	private boolean landing;
	private double pace = 1.0;
	private int flightTicks;
	private int headDownUntil;
	/** Flying off for good (Migration): gone once out of everyone's sight. Saved, so one reloaded on its way is let go. */
	private boolean leaving;

	public WildGoose(EntityType<? extends WildGoose> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Startle());
		this.goalSelector.addGoal(3, new Graze());
		this.goalSelector.addGoal(5, new RandomStrollGoal(this, 0.9) {
			@Override
			public boolean canUse() {
				return !WildGoose.this.flying && super.canUse();
			}
		});
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(LOOK, STANDING);
	}

	@Override
	public int look() {
		return this.entityData.get(LOOK);
	}

	private void setLook(int look) {
		if (this.look() != look) {
			this.entityData.set(LOOK, look);
		}
	}

	@Override
	public float fullness() {
		return 0.0F;
	}

	// ---- flight -----------------------------------------------------------------------------------------------------

	/** On the wing. */
	public boolean flying() {
		return this.flying;
	}

	/** Flies to {@code to} (a place in the sky; it stays up there) at {@code pace} times its cruise. */
	public void flyTo(Vec3 to, double pace) {
		this.takeOff();
		this.target = to;
		this.landing = false;
		this.pace = pace;
	}

	/** Flies to {@code spot} on the ground or the water and comes down on it. */
	public void settleAt(Vec3 spot) {
		this.takeOff();
		this.target = spot;
		this.landing = true;
		this.pace = 1.0;
		this.flightTicks = 0;
	}

	/** Flying off for good (Migration): it's gone once nobody can see it. */
	public void leave() {
		this.leaving = true;
	}

	public boolean leaving() {
		return this.leaving;
	}

	private void takeOff() {
		if (this.flying) {
			return;
		}
		this.flying = true;
		this.flightTicks = 0;
		this.setNoGravity(true);
		this.getNavigation().stop();
		Vec3 v = this.getDeltaMovement();
		this.setDeltaMovement(v.x, 0.4, v.z);
	}

	private void land() {
		this.flying = false;
		this.target = null;
		this.landing = false;
		this.setNoGravity(false);
	}

	/** One tick of flight: toward its spot, over what's ahead, clear of the ground until it's coming down. */
	private void steer(ServerLevel level) {
		this.flightTicks++;
		this.getNavigation().stop();
		Vec3 here = this.position();
		int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(here.x), Mth.floor(here.z));
		Vec3 to = this.target;
		if (to == null) {
			// (nowhere given: it comes down below)
			to = new Vec3(here.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mth.floor(here.x), Mth.floor(here.z)), here.z);
			this.target = to;
			this.landing = true;
		}
		double dx = to.x - here.x, dz = to.z - here.z;
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (this.landing && (this.flightTicks > LONGEST_LANDING || this.flightTicks > 10 && flat < 2.5 && (this.onGround() || this.isInWater()))) {
			this.land();
			return;
		}
		double ty = to.y;
		if (this.landing && flat > 12.0) {
			ty = Math.max(to.y, ground) + OVER;
		}
		Vec3 want = new Vec3(dx, ty - here.y, dz);
		double length = want.length();
		double speed = CRUISE * this.pace * (this.landing ? Math.min(1.0, 0.35 + flat / 14.0) : 1.0);
		want = length < 1.0E-3 ? Vec3.ZERO : want.scale(Math.min(speed, length) / length);
		// over what's ahead, and (but for coming down) clear of the land
		Vec3 ahead = here.add(want.x * 6.0, 0.0, want.z * 6.0);
		boolean blocked = this.horizontalCollision || !level.getBlockState(BlockPos.containing(ahead)).getCollisionShape(level, BlockPos.containing(ahead)).isEmpty();
		if (blocked || !this.landing && here.y < ground + CLEAR) {
			want = new Vec3(want.x * 0.5, Math.max(want.y, 0.3), want.z * 0.5);
		}
		Vec3 v = this.getDeltaMovement();
		Vec3 next = v.add(want.subtract(v).scale(TURN));
		this.setDeltaMovement(next);
		if (next.horizontalDistanceSqr() > 1.0E-4) {
			float yaw = (float) (Mth.atan2(next.z, next.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(yaw);
			this.yBodyRot = yaw;
			this.yHeadRot = yaw;
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.flying) {
			this.steer(level);
		}
		if (this.headDownUntil != 0 && this.tickCount >= this.headDownUntil) {
			this.headDownUntil = 0;
		}
		this.setLook(this.flying ? FLYING : this.headDownUntil != 0 ? HEAD_DOWN : STANDING);
	}

	/** Up and away from {@code from}, to come down {@link #STARTLE_FAR} or so off. */
	void startle(ServerLevel level, Vec3 from) {
		Vec3 away = this.position().subtract(from).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			double a = this.random.nextDouble() * Math.PI * 2.0;
			away = new Vec3(Math.cos(a), 0.0, Math.sin(a));
		}
		Vec3 spot = this.position().add(away.normalize().scale(STARTLE_FAR + this.random.nextDouble() * 8.0));
		int x = Mth.floor(spot.x), z = Mth.floor(spot.z);
		if (!com.jaymoskingdoms.Loaded.made(level, x, z)) {
			spot = this.position();
			x = Mth.floor(spot.x);
			z = Mth.floor(spot.z);
		}
		this.settleAt(new Vec3(spot.x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), spot.z));
		this.honk(1.0F);
	}

	/** Its call. */
	public void honk(float volume) {
		this.playSound(Geese.HONK, volume, 0.9F + this.random.nextFloat() * 0.2F);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, amount);
		if (hurt && this.isAlive() && !this.flying) {
			Entity by = source.getEntity();
			this.startle(level, by != null ? by.position() : this.position());
		}
		return hurt;
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	// ---- goals ------------------------------------------------------------------------------------------------------

	/** Off from anyone who comes at it: a player not sneaking, or a monster. */
	private final class Startle extends Goal {
		Startle() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			WildGoose me = WildGoose.this;
			if (me.flying || (me.tickCount + me.getId()) % 10 != 0 || !(me.level() instanceof ServerLevel level)) {
				return false;
			}
			LivingEntity threat = null;
			for (Player p : level.getEntitiesOfClass(Player.class, me.getBoundingBox().inflate(WARY), p -> !p.isSpectator() && !p.isCreative() && !p.isShiftKeyDown())) {
				threat = p;
			}
			if (threat == null) {
				List<LivingEntity> monsters = level.getEntitiesOfClass(LivingEntity.class, me.getBoundingBox().inflate(WARY_MONSTER), e -> e instanceof Enemy && e.isAlive());
				threat = monsters.isEmpty() ? null : monsters.get(0);
			}
			if (threat == null) {
				return false;
			}
			me.startle(level, threat.position());
			return false;
		}
	}

	/** Head down on grass now and then. */
	private final class Graze extends Goal {
		@Override
		public boolean canUse() {
			WildGoose me = WildGoose.this;
			return !me.flying && me.onGround() && me.headDownUntil == 0 && me.random.nextInt(GRAZE_ODDS) == 0
				&& me.level().getBlockState(me.blockPosition().below()).is(BlockTags.DIRT);
		}

		@Override
		public void start() {
			WildGoose.this.getNavigation().stop();
			WildGoose.this.headDownUntil = WildGoose.this.tickCount + GRAZE_TICKS;
		}

		@Override
		public boolean canContinueToUse() {
			return false;
		}
	}

	// ---- voice, food, saving ----------------------------------------------------------------------------------------

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return Geese.HONK;
	}

	@Override
	public int getAmbientSoundInterval() {
		return CALL_INTERVAL;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Geese.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Geese.DEATH;
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return false;
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		return null;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Leaving", this.leaving);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.leaving = input.getBooleanOr("Leaving", false);
		// (a flight isn't saved: reloaded, it comes down where it is)
		this.setNoGravity(false);
	}
}
