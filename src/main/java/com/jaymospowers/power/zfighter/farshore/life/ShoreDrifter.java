package com.jaymospowers.power.zfighter.farshore.life;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The beasts of the Far Shore that swim or fly: no paths, only somewhere to be and how fast to get there. */
public abstract class ShoreDrifter extends ShoreBeast {
	private final ShoreKind kind;

	protected ShoreDrifter(ShoreKind kind, EntityType<? extends ShoreBeast> type, Level level) {
		super(type, level);
		this.kind = kind;
		this.setNoGravity(true);
	}

	@Override
	public final ShoreKind kind() {
		return this.kind == null ? ShoreKind.SKIMMER : this.kind;
	}

	@Override
	protected void registerGoals() {
		// (they go by their own tick)
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel level && this.isAlive() && this.getControllingPassenger() == null) {
			this.lives(level);
			this.face();
		}
	}

	protected abstract void lives(ServerLevel level);

	/** Turned the way it's going. */
	private void face() {
		Vec3 go = this.getDeltaMovement();
		if (go.horizontalDistanceSqr() > 1.0E-4) {
			float yaw = (float) (Mth.atan2(go.z, go.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, this.kind().wide > 3.0F ? 1.5F : 12.0F));
			this.yBodyRot = this.yHeadRot = this.getYRot();
		}
	}

	/** Eased toward {@code goal}. */
	protected final void steer(Vec3 goal, double speed, double grip) {
		Vec3 way = goal.subtract(this.position());
		Vec3 step = way.lengthSqr() > speed * speed ? way.normalize().scale(speed) : way;
		this.setDeltaMovement(this.getDeltaMovement().scale(1.0 - grip).add(step.scale(grip)));
	}

	protected final boolean wet(Vec3 at) {
		return this.level().getFluidState(BlockPos.containing(at)).is(FluidTags.WATER);
	}

	// ================================================================ Fathom

	/** A turtle the size of a farm, with trees on it. Climb on: it's going somewhere, slowly, and it doesn't mind. */
	public static final class Raftback extends ShoreDrifter {
		private static final double PACE = 0.035, SITS = 1.7;
		private double heading = this.random.nextDouble() * Math.PI * 2.0;

		public Raftback(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.RAFTBACK, type, level);
		}

		@Override
		public boolean canBeCollidedWith(@Nullable Entity other) {
			return this.isAlive();
		}

		@Override
		public boolean isPushable() {
			return false;
		}

		@Override
		public boolean canBreatheUnderwater() {
			return true;
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.tickCount % 40 == 0) {
				this.heading += (this.random.nextDouble() - 0.5) * 0.12;
				Vec3 ahead = this.position().add(Math.cos(this.heading) * 14.0, 0.0, Math.sin(this.heading) * 14.0);
				if (level.isLoaded(BlockPos.containing(ahead)) && !this.wet(new Vec3(ahead.x, ShoreLand.SEA - 1.0, ahead.z))) {
					// (round the weed)
					this.heading += 0.5;
				}
			}
			double afloat = ShoreWorld.of(level) == ShoreWorld.FATHOM ? ShoreLand.SEA + 1.0 - SITS : this.getY() + (this.isInWater() ? 0.02 : -0.05);
			this.setDeltaMovement(Math.cos(this.heading) * PACE, Mth.clamp(afloat - this.getY(), -0.05, 0.05), Math.sin(this.heading) * PACE);
			if (this.tickCount % 60 == 0) {
				level.sendParticles(ParticleTypes.SPLASH, this.getX(), ShoreLand.SEA + 1.0, this.getZ(), 20, 6.0, 0.1, 6.0, 0.1);
			}
		}

		/** Whoever stands on it goes with it. */
		@Override
		public void tick() {
			Vec3 was = this.position();
			super.tick();
			Vec3 went = this.position().subtract(was);
			if (went.lengthSqr() < 1.0E-8) {
				return;
			}
			AABB on = this.getBoundingBox().move(0.0, 0.2, 0.0).inflate(0.0, 0.2, 0.0);
			for (Entity rider : this.level().getEntities(this, on, e -> !e.isPassenger() && !(e instanceof Raftback) && e.getY() >= this.getBoundingBox().maxY - 0.3)) {
				// (a player moves on their own screen, everything else here)
				if (this.level().isClientSide() ? rider instanceof Player player && player.isLocalPlayer() : !(rider instanceof Player)) {
					rider.move(MoverType.SELF, went);
				}
			}
		}
	}

	/** Its lure looks like a lantern on a dark night. It isn't one. */
	public static final class Lampjaw extends ShoreDrifter implements Enemy {
		private static final double SEES = 15.0;
		private int waits, lunges;
		private @Nullable Vec3 at, home;

		public Lampjaw(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.LAMPJAW, type, level);
		}

		@Override
		public boolean canBreatheUnderwater() {
			return true;
		}

		@Override
		protected void lives(ServerLevel level) {
			if (!this.isInWater()) {
				this.setDeltaMovement(this.getDeltaMovement().multiply(0.9, 1.0, 0.9).add(0.0, -0.08, 0.0));
				return;
			}
			if (this.home == null) {
				this.home = this.position();
			}
			if (this.tickCount % 12 == 0) {
				level.sendParticles(MagicFx.mote(0xFFCC58, 1.4F), this.getX() - Mth.sin(this.getYRot() * Mth.DEG_TO_RAD) * 1.1, this.getY() + 1.3, this.getZ() + Mth.cos(this.getYRot() * Mth.DEG_TO_RAD) * 1.1, 1, 0.05, 0.05, 0.05, 0.0);
			}
			if (this.lunges > 0) {
				this.lunges--;
				if (this.at != null) {
					this.steer(this.at, 0.95, 0.5);
				}
				for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(0.4), e -> !(e instanceof ShoreBeast) && fair(e))) {
					this.doHurtTarget(level, one);
					// (and down with it)
					one.push(0.0, -0.5, 0.0);
					one.needsSync = true;
					this.lunges = 0;
				}
				if (this.lunges == 0) {
					this.waits = 60;
				}
				return;
			}
			Player prey = this.nearest(SEES);
			if (this.waits > 0) {
				this.waits--;
				if (this.waits == 0 && prey != null && prey.isInWater()) {
					this.at = prey.position().add(prey.getKnownMovement().scale(4.0));
					this.lunges = 22;
					level.playSound(null, this.blockPosition(), SoundEvents.DOLPHIN_ATTACK, SoundSource.HOSTILE, 1.6F, 0.5F);
				}
			} else if (prey != null && prey.isInWater() && this.hasLineOfSight(prey)) {
				// it opens its mouth first
				this.waits = 18;
				this.strikes();
				level.playSound(null, this.blockPosition(), SoundEvents.ELDER_GUARDIAN_AMBIENT, SoundSource.HOSTILE, 1.2F, 1.4F);
				Vec3 to = prey.position().subtract(this.position());
				this.setYRot((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F);
			}
			double sway = (this.tickCount + this.getId() * 31) * 0.02;
			Vec3 rest = this.home.add(Math.cos(sway) * 3.0, Math.sin(sway * 1.7), Math.sin(sway) * 3.0);
			this.steer(rest, 0.06, 0.1);
		}
	}

	/** Flat, silver, and good to eat. They leap and glide in shoals. Feed a big one and it'll take you along. */
	public static final class Skimmer extends ShoreDrifter {
		static final double BIG = 2.6;
		private static final double PACE = 0.34, RIDES = 0.85;
		private double heading = this.random.nextDouble() * Math.PI * 2.0;
		private int leap = this.random.nextInt(120);

		public Skimmer(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.SKIMMER, type, level);
		}

		void big() {
			var scale = this.getAttribute(Attributes.SCALE);
			if (scale != null) {
				scale.setBaseValue(BIG);
			}
			var health = this.getAttribute(Attributes.MAX_HEALTH);
			if (health != null) {
				health.setBaseValue(80.0);
				this.setHealth(80.0F);
			}
		}

		boolean isBig() {
			return this.getAttributeBaseValue(Attributes.SCALE) > 1.5;
		}

		@Override
		public boolean canBreatheUnderwater() {
			return true;
		}

		@Override
		protected InteractionResult mobInteract(Player player, InteractionHand hand) {
			if (!this.isBig()) {
				return super.mobInteract(player, hand);
			}
			var held = player.getItemInHand(hand);
			if (held.is(net.minecraft.tags.ItemTags.FISHES) || held.is(net.minecraft.world.item.Items.KELP)) {
				if (this.level() instanceof ServerLevel level) {
					held.consume(1, player);
					this.keep();
					this.heal(10.0F);
					level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 1.0, this.getZ(), 5, 0.6, 0.3, 0.6, 0.0);
					level.playSound(null, this.blockPosition(), SoundEvents.DOLPHIN_EAT, SoundSource.NEUTRAL, 1.0F, 0.8F);
				}
				return InteractionResult.SUCCESS;
			}
			// (asked of the server alone: only it knows who's been fed)
			if (this.level().isClientSide()) {
				return InteractionResult.SUCCESS;
			}
			if (this.kept() && !this.isVehicle()) {
				player.startRiding(this);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public @Nullable LivingEntity getControllingPassenger() {
			return this.getFirstPassenger() instanceof Player rider ? rider : null;
		}

		@Override
		protected void tickRidden(Player rider, Vec3 input) {
			super.tickRidden(rider, input);
			this.setRot(rider.getYRot(), rider.getXRot() * 0.5F);
			this.yRotO = this.yBodyRot = this.yHeadRot = this.getYRot();
		}

		/** Under a rider: along the top of the water the way they look, and out over it when they jump. */
		@Override
		public void travel(Vec3 input) {
			if (!(this.getControllingPassenger() instanceof Player rider)) {
				super.travel(input);
				return;
			}
			Vec3 go = this.getDeltaMovement();
			boolean wet = this.isInWater();
			Vec3 look = Vec3.directionFromRotation(wet ? rider.getXRot() * 0.7F : 0.0F, rider.getYRot());
			double pace = rider.zza > 0.0F ? RIDES : 0.0;
			double up = wet ? look.y * pace + (rider.isJumping() ? 0.9 : 0.06) : go.y - (rider.isJumping() ? 0.02 : 0.05);
			Vec3 want = new Vec3(look.x * pace, 0.0, look.z * pace);
			Vec3 next = new Vec3(Mth.lerp(wet ? 0.2 : 0.06, go.x, want.x), wet ? Mth.lerp(0.4, go.y, up) : Math.max(-0.6, up), Mth.lerp(wet ? 0.2 : 0.06, go.z, want.z));
			this.setDeltaMovement(next);
			this.move(MoverType.SELF, next);
			this.resetFallDistance();
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.tickCount % 20 == 0) {
				List<Skimmer> shoal = level.getEntitiesOfClass(Skimmer.class, this.getBoundingBox().inflate(12.0));
				if (!shoal.isEmpty() && shoal.get(0) != this) {
					// all the one way
					this.heading = Mth.lerp(0.4, this.heading, shoal.get(0).heading);
				} else {
					this.heading += (this.random.nextDouble() - 0.5) * 0.5;
				}
				if (!this.wet(this.position().add(Math.cos(this.heading) * 5.0, -0.5, Math.sin(this.heading) * 5.0)) && this.isInWater()) {
					this.heading += 1.1;
				}
			}
			this.leap++;
			Vec3 go = this.getDeltaMovement();
			if (this.isInWater()) {
				this.special(false);
				boolean leaps = this.leap > 130 && this.leap < 150;
				if (this.leap > 150) {
					this.leap = this.random.nextInt(60);
				}
				double top = level.getHeight(Heightmap.Types.WORLD_SURFACE, this.getBlockX(), this.getBlockZ()) - 1.6;
				double rise = leaps ? 0.42 : Mth.clamp((top - this.getY()) * 0.1, -0.1, 0.1);
				this.setDeltaMovement(Mth.lerp(0.15, go.x, Math.cos(this.heading) * PACE), Mth.lerp(0.3, go.y, rise), Mth.lerp(0.15, go.z, Math.sin(this.heading) * PACE));
			} else {
				// out of it: wings held, coming down slowly
				this.special(true);
				this.setDeltaMovement(go.x * 0.995, Math.max(-0.35, go.y - 0.022), go.z * 0.995);
			}
		}
	}

	// ================================================================ Twain

	/** A great slow ray that lives where nothing weighs anything. It'll carry you, wherever it was going. */
	public static final class Gapwing extends ShoreDrifter {
		private double round = this.random.nextDouble() * Math.PI * 2.0;
		private @Nullable Vec3 middle;

		public Gapwing(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.GAPWING, type, level);
		}

		@Override
		protected InteractionResult mobInteract(Player player, InteractionHand hand) {
			if (this.getPassengers().size() < 2 && !player.isSecondaryUseActive()) {
				if (!this.level().isClientSide()) {
					player.startRiding(this);
				}
				return InteractionResult.SUCCESS;
			}
			return super.mobInteract(player, hand);
		}

		@Override
		protected boolean canAddPassenger(Entity passenger) {
			return this.getPassengers().size() < 2;
		}

		@Override
		public @Nullable LivingEntity getControllingPassenger() {
			return null;
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.middle == null) {
				this.middle = this.position();
			}
			this.round += 0.0045;
			double high = ShoreWorld.of(level) == ShoreWorld.TWAIN ? ShoreWorld.MIDDLE - 9.0 : this.middle.y;
			this.steer(new Vec3(this.middle.x + Math.cos(this.round) * 44.0, high + Math.sin(this.round * 3.0) * 4.0, this.middle.z + Math.sin(this.round) * 44.0), 0.26, 0.06);
		}
	}

	// ================================================================ Cullet

	/** They come in clouds, and every one of them cuts. A shield, a wall or a fire sees them off. */
	public static final class Glasswing extends ShoreDrifter implements Enemy {
		private int bites;

		public Glasswing(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.GLASSWING, type, level);
		}

		@Override
		public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
			// (fire is the end of them)
			return super.hurtServer(level, source, source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE) ? amount * 5.0F : amount);
		}

		@Override
		protected void lives(ServerLevel level) {
			Player prey = this.nearest(24.0);
			double turn = this.tickCount * 0.16 + this.getId() * 1.7;
			if (prey == null) {
				int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, this.getBlockX(), this.getBlockZ());
				this.steer(new Vec3(this.getX() + Math.cos(turn * 0.3) * 3.0, ground + 3.0 + Math.sin(turn), this.getZ() + Math.sin(turn * 0.3) * 3.0), 0.16, 0.2);
				return;
			}
			double wide = 1.6 + Math.sin(turn * 0.31) * 1.4;
			this.steer(prey.position().add(Math.cos(turn) * wide, 1.0 + Math.sin(turn * 0.7) * 0.8, Math.sin(turn) * wide), 0.42, 0.25);
			if (this.bites > 0) {
				this.bites--;
			} else if (this.getBoundingBox().inflate(0.35).intersects(prey.getBoundingBox())) {
				this.bites = 30;
				prey.hurtServer(level, this.damageSources().mobAttack(this), (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE));
			}
		}
	}
}
