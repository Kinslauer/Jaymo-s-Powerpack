package com.jaymospowers.power.zfighter.outer;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ten creatures of deep space and the uncharted worlds (Andy's picks, 2026-12-29). One class for all, what each does by its
 * {@link Kind}: those that {@link Kind#flies} have no paths, only somewhere to be. Shapes, skins and movements: {@code tools/gen_outer_beasts.py}.
 * Who comes where is {@link OuterLife}'s.
 */
public final class OuterBeast extends PathfinderMob implements GeoEntity {
	/** What each is: how tough, how hard it bites, its armour, how fast, how big, whether it flies and whether it hunts, and its voice. */
	public enum Kind {
		/** A great dark ray. It'll carry anybody who asks, where they look. */
		VOID_RAY(90, 4, 4, 0.42, 3.4F, 1.0F, true, false, "entity.phantom.ambient", "entity.phantom.hurt", "entity.phantom.death", 0.35F),
		/** Walks on nothing, on its way somewhere. Struck, it isn't there any more. */
		NEBULA_STRIDER(140, 6, 2, 0.12, 2.2F, 7.2F, true, false, "block.amethyst_block.resonate", "block.amethyst_block.hit", "block.amethyst_cluster.break", 0.5F),
		/** Holds on to wrecks, and to whoever comes to them. */
		HULL_LEECH(28, 6, 4, 0.5, 0.9F, 0.7F, true, true, "entity.silverfish.ambient", "entity.silverfish.hurt", "entity.silverfish.death", 0.6F),
		/** Hunts in packs, up in the giants. Hurt enough it comes apart into mist, and pulls itself together behind you. */
		VAPOR_HOUND(48, 9, 2, 0.5, 1.1F, 1.4F, true, true, "entity.breeze.idle_air", "entity.breeze.hurt", "entity.breeze.death", 0.8F),
		/** A whale of the giants' skies. Nobody falls who's near it. */
		CLOUDBACK(320, 8, 8, 0.2, 5.4F, 3.4F, true, false, "entity.camel.ambient", "entity.dolphin.hurt", "entity.dolphin.death", 0.4F),
		/** Crystal all over, and when it dies the crystal goes everywhere. */
		SHARD_SKITTERER(56, 9, 8, 0.33, 1.3F, 0.95F, false, true, "entity.spider.ambient", "block.amethyst_block.hit", "block.amethyst_cluster.break", 1.3F),
		/** Stands quite still for as long as anybody looks at it. */
		RIME_STALKER(80, 12, 4, 0.4, 0.9F, 2.7F, false, true, "block.powder_snow.step", "entity.skeleton.hurt", "entity.skeleton.death", 0.5F),
		/** Goes under the sand, and comes up where you are. */
		DUSTMAW(130, 15, 8, 0.28, 1.6F, 1.5F, false, true, "entity.hoglin.ambient", "entity.hoglin.hurt", "entity.hoglin.death", 0.5F),
		/** Comes to a light, and stays by whoever carries one. */
		LANTERN_MOTH(20, 1, 0, 0.3, 1.1F, 0.9F, true, false, "entity.bat.takeoff", "entity.bat.hurt", "entity.bat.death", 0.6F),
		/** Big, mossy, slow to anger, and very bad to have angered. */
		MIREHORN(150, 14, 6, 0.2, 2.0F, 2.4F, false, false, "entity.cow.ambient", "entity.cow.hurt", "entity.cow.death", 0.45F);

		public final String key = this.name().toLowerCase(java.util.Locale.ROOT);
		final double health, damage, armor, speed;
		public final float wide, high;
		final float pitch;
		public final boolean flies, hunts;
		final String voice, hurt, dies;
		EntityType<OuterBeast> type;

		Kind(double health, double damage, double armor, double speed, float wide, float high, boolean flies, boolean hunts, String voice, String hurt, String dies, float pitch) {
			this.health = health;
			this.damage = damage;
			this.armor = armor;
			this.speed = speed;
			this.wide = wide;
			this.high = high;
			this.flies = flies;
			this.hunts = hunts;
			this.voice = voice;
			this.hurt = hurt;
			this.dies = dies;
			this.pitch = pitch;
		}

		public EntityType<OuterBeast> type() {
			return this.type;
		}

		/** Whether its model has something to show while it's {@link OuterBeast#special}, and whether that's held rather than gone on with. */
		boolean shows() {
			return this == VAPOR_HOUND || this == RIME_STALKER || this == DUSTMAW;
		}

		boolean holds() {
			return this != VAPOR_HOUND;
		}
	}

	private static final EntityDataAccessor<Boolean> SPECIAL = SynchedEntityData.defineId(OuterBeast.class, EntityDataSerializers.BOOLEAN);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle"), WALK = RawAnimation.begin().thenLoop("walk"), ATTACK = RawAnimation.begin().thenPlay("attack"),
		HELD = RawAnimation.begin().thenPlayAndHold("special"), ON = RawAnimation.begin().thenLoop("special");
	private static final Identifier GROWN = JaymosPowers.id("outer_grown");
	/** Whoever meets one has this many levels for it to be twice as strong, and it's never more than this much stronger. */
	private static final double LEVELS = 60.0, MOST = 2.5;
	/** How long a hound's mist lasts, and how long till it can again (ticks); how long a dustmaw's under at the most, and how long it's up. */
	private static final int MIST = 50, SOLID = 260, UNDER = 120, UP = 130;
	/** How fast a ray carries somebody (blocks a tick). */
	private static final double CARRIES = 1.1;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private final Kind kind;
	private double heading = this.random.nextDouble() * Math.PI * 2.0;
	private int spell, rests = 60, bites;
	private @Nullable Vec3 goal;

	public OuterBeast(Kind kind, EntityType<? extends OuterBeast> type, Level level) {
		super(type, level);
		this.kind = kind;
		this.xpReward = kind.hunts ? 12 : 4;
		this.setNoGravity(kind.flies);
		this.goals();
	}

	public Kind kind() {
		// (asked for once before it's set, as it's made)
		return this.kind == null ? Kind.MIREHORN : this.kind;
	}

	static AttributeSupplier.Builder attributes(Kind kind) {
		return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, kind.health).add(Attributes.ATTACK_DAMAGE, kind.damage).add(Attributes.ARMOR, kind.armor)
			.add(Attributes.MOVEMENT_SPEED, kind.flies ? 0.25 : kind.speed).add(Attributes.FOLLOW_RANGE, 36.0).add(Attributes.STEP_HEIGHT, kind.wide > 1.2F ? 1.2 : 0.7)
			.add(Attributes.KNOCKBACK_RESISTANCE, kind.wide > 1.4F ? 0.8 : 0.2);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SPECIAL, false);
	}

	public boolean special() {
		return this.entityData.get(SPECIAL);
	}

	private void special(boolean on) {
		if (this.special() != on) {
			this.entityData.set(SPECIAL, on);
		}
	}

	/** As strong as the world round it is for {@code player}: harder the more they've learned. */
	void grow(Player player) {
		double more = Math.min(MOST, 1.0 + player.experienceLevel / LEVELS) - 1.0;
		set(Attributes.MAX_HEALTH, more);
		set(Attributes.ATTACK_DAMAGE, more * 0.6);
		this.setHealth(this.getMaxHealth());
	}

	private void set(net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, double more) {
		AttributeInstance instance = this.getAttribute(attribute);
		if (instance != null) {
			instance.addOrReplacePermanentModifier(new AttributeModifier(GROWN, more, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
		}
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return !this.hasCustomName() && !this.isVehicle();
	}

	private static boolean fair(@Nullable LivingEntity one) {
		return one != null && one.isAlive() && !(one instanceof Player p && (p.isCreative() || p.isSpectator()));
	}

	private @Nullable Player nearest(double reach) {
		Player best = null;
		double least = reach * reach;
		for (Player player : this.level().players()) {
			double off = player.distanceToSqr(this);
			// (whoever sits in a craft is out of reach)
			if (fair(player) && off < least && (player.getVehicle() == null || player.getVehicle() instanceof LivingEntity)) {
				best = player;
				least = off;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- on foot

	/** (Not {@code registerGoals}: that's called before it's known which this is.) */
	private void goals() {
		if (this.kind.flies) {
			return;
		}
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.15, true) {
			@Override
			public boolean canUse() {
				return !OuterBeast.this.special() && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return !OuterBeast.this.special() && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7) {
			@Override
			public boolean canUse() {
				return !OuterBeast.this.special() && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		if (this.kind != Kind.RIME_STALKER) {
			this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F));
		}
		if (this.kind.hunts) {
			this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
		}
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity target) {
		this.triggerAnim("act", "attack");
		boolean hurt = super.doHurtTarget(level, target);
		if (hurt && this.kind == Kind.RIME_STALKER) {
			target.setTicksFrozen(Math.min(target.getTicksRequiredToFreeze() + 80, target.getTicksFrozen() + 70));
		}
		return hurt;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean hurt = super.hurtServer(level, source, this.special() && this.kind != Kind.RIME_STALKER ? amount * 0.15F : amount);
		if (hurt && this.isAlive()) {
			if (this.kind == Kind.VAPOR_HOUND && !this.special() && this.rests <= 0 && this.getHealth() < this.getMaxHealth() * 0.65F) {
				this.special(true);
				this.spell = MIST;
				level.playSound(null, this.blockPosition(), SoundEvents.BREEZE_SHOOT, SoundSource.HOSTILE, 1.0F, 0.6F);
			} else if (this.kind == Kind.NEBULA_STRIDER) {
				this.away(level);
			}
		}
		return hurt;
	}

	@Override
	public void die(DamageSource source) {
		super.die(source);
		if (this.kind == Kind.SHARD_SKITTERER && this.level() instanceof ServerLevel level) {
			MagicFx.burst(level, this.getX(), this.getY() + 0.5, this.getZ(), 0xC8A8FC, 1.2F, 40, 1.6, 0.8, 1.6);
			this.bursts(level, 3.2, 5.0F, 0.5);
		}
	}

	/** Everyone near but its own kind struck and thrown off. */
	private void bursts(ServerLevel level, double reach, float damage, double throwing) {
		Vec3 at = this.position();
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(reach), e -> !(e instanceof OuterBeast) && fair(e) && e.position().distanceTo(at) < reach + e.getBbWidth() * 0.5)) {
			if (one.hurtServer(level, this.damageSources().mobAttack(this), damage)) {
				Vec3 away = one.position().subtract(at).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? Vec3.ZERO : away.normalize().scale(throwing);
				one.push(away.x, throwing, away.z);
				one.needsSync = true;
			}
		}
	}

	// ---------------------------------------------------------------- every tick

	@Override
	public void aiStep() {
		super.aiStep();
		if (!(this.level() instanceof ServerLevel level) || !this.isAlive() || this.isNoAi()) {
			return;
		}
		this.spell--;
		this.rests--;
		this.bites--;
		switch (this.kind) {
			case VOID_RAY -> ray(level);
			case NEBULA_STRIDER -> strides(level);
			case HULL_LEECH -> hunts(level, 30.0, 0.0);
			case VAPOR_HOUND -> hound(level);
			case CLOUDBACK -> drifts(level);
			case RIME_STALKER -> stalks();
			case DUSTMAW -> burrows(level);
			case LANTERN_MOTH -> moth(level);
			default -> {
			}
		}
		if (this.kind.flies) {
			this.resetFallDistance();
			Vec3 go = this.getDeltaMovement();
			if (go.horizontalDistanceSqr() > 1.0E-4) {
				float yaw = (float) (Mth.atan2(go.z, go.x) * Mth.RAD_TO_DEG) - 90.0F;
				this.setYRot(Mth.approachDegrees(this.getYRot(), yaw, this.kind.wide > 3.0F ? 2.0F : 12.0F));
				this.yBodyRot = this.yHeadRot = this.getYRot();
			}
		}
	}

	/** Eased toward {@code to}. */
	private void steer(Vec3 to, double speed, double grip) {
		Vec3 way = to.subtract(this.position());
		Vec3 step = way.lengthSqr() > speed * speed ? way.normalize().scale(speed) : way;
		this.setDeltaMovement(this.getDeltaMovement().scale(1.0 - grip).add(step.scale(grip)));
	}

	private boolean inSpace() {
		return this.level().dimension() == SpaceFlight.DEEP_SPACE;
	}

	/** Somewhere new to be now and then: on round, at about the height it's at, and over the ground if there is any. */
	private Vec3 wander(ServerLevel level, double far, double over) {
		if (this.goal == null || this.tickCount % 120 == 0 || this.goal.distanceToSqr(this.position()) < 9.0) {
			this.heading += (this.random.nextDouble() - 0.5) * 1.4;
			double y = this.getY() + (this.random.nextDouble() - 0.5) * far * 0.3;
			if (!this.inSpace()) {
				int x = (int) Math.floor(this.getX() + Math.cos(this.heading) * far), z = (int) Math.floor(this.getZ() + Math.sin(this.heading) * far);
				int ground = level.isLoaded(new BlockPos(x, 64, z)) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) : (int) this.getY();
				y = ground > level.getMinY() + 2 ? Mth.clamp(y, ground + over, ground + over * 3.0) : y;
			}
			this.goal = new Vec3(this.getX() + Math.cos(this.heading) * far, y, this.getZ() + Math.sin(this.heading) * far);
		}
		if (this.horizontalCollision) {
			this.heading += 1.2;
			this.goal = null;
			return this.position().add(0.0, 4.0, 0.0);
		}
		return this.goal;
	}

	private void ray(ServerLevel level) {
		if (this.getFirstPassenger() instanceof Player rider) {
			Vec3 look = rider.getLookAngle();
			this.setDeltaMovement(this.getDeltaMovement().scale(0.94).add(look.scale(CARRIES * 0.06)));
			this.goal = null;
			return;
		}
		this.steer(this.wander(level, 48.0, 14.0), this.kind.speed, 0.04);
	}

	/** One way, at its own pace, for as long as it lives. */
	private void strides(ServerLevel level) {
		if (this.tickCount % 200 == 0) {
			this.heading += (this.random.nextDouble() - 0.5) * 0.5;
		}
		this.steer(this.position().add(Math.cos(this.heading) * 8.0, 0.0, Math.sin(this.heading) * 8.0), this.kind.speed, 0.1);
		if (this.tickCount % 12 == 0) {
			// (where it puts its feet, the dark shines a moment)
			MagicFx.burst(level, this.getX(), this.getY() + 0.1, this.getZ(), 0xFFA8D0, 0.5F, 4, 1.4, 0.1, 1.4);
		}
	}

	private void away(ServerLevel level) {
		MagicFx.burst(level, this.getX(), this.getY() + 4.0, this.getZ(), 0xFFA8D0, 1.4F, 50, 1.2, 3.4, 1.2);
		level.playSound(null, this.blockPosition(), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.NEUTRAL, 1.6F, 0.6F);
		double a = this.random.nextDouble() * Math.PI * 2.0;
		this.setPos(this.getX() + Math.cos(a) * 46.0, this.getY() + this.random.nextInt(21) - 10, this.getZ() + Math.sin(a) * 46.0);
		this.heading = a;
	}

	/** After whoever's nearest, round them and in, and off again. */
	private void hunts(ServerLevel level, double sees, double over) {
		LivingEntity prey = this.getTarget();
		if (!fair(prey) || prey.distanceTo(this) > sees * 1.8 || prey.level() != level) {
			prey = this.nearest(sees);
			this.setTarget(prey);
		}
		if (prey == null) {
			this.steer(this.wander(level, 16.0, 4.0), this.kind.speed * 0.4, 0.08);
			return;
		}
		double turn = this.tickCount * 0.09 + this.getId() * 1.9, wide = this.bites > 0 ? 6.5 : 0.0;
		Vec3 to = prey.position().add(Math.cos(turn) * wide, prey.getBbHeight() * 0.4 + over + (this.bites > 0 ? 1.5 : 0.0), Math.sin(turn) * wide);
		this.steer(to, this.kind.speed, 0.16);
		this.getLookControl().setLookAt(prey, 30.0F, 30.0F);
		if (this.bites <= 0 && this.getBoundingBox().inflate(0.4).intersects(prey.getBoundingBox())) {
			this.bites = 32 + this.random.nextInt(16);
			this.doHurtTarget(level, prey);
		}
	}

	private void hound(ServerLevel level) {
		if (this.special()) {
			LivingEntity prey = this.getTarget();
			level.sendParticles(ParticleTypes.CLOUD, this.getX(), this.getY() + 0.8, this.getZ(), 6, 0.6, 0.5, 0.6, 0.02);
			if (this.spell > 0) {
				if (prey != null) {
					// (behind them)
					Vec3 look = prey.getLookAngle().multiply(1.0, 0.0, 1.0);
					this.steer(prey.position().subtract(look.lengthSqr() < 1.0E-4 ? Vec3.ZERO : look.normalize().scale(4.0)).add(0.0, 0.6, 0.0), this.kind.speed * 1.4, 0.2);
				}
				return;
			}
			this.special(false);
			this.rests = SOLID;
			this.bites = 6;
			return;
		}
		this.hunts(level, 34.0, 0.0);
	}

	private void drifts(ServerLevel level) {
		this.steer(this.wander(level, 90.0, 26.0), this.kind.speed, 0.02);
		if (this.tickCount % 20 == 0) {
			for (Player player : level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(14.0, 24.0, 14.0))) {
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 60, 0, true, false));
			}
		}
	}

	private void moth(ServerLevel level) {
		Player with = null;
		double best = 24.0 * 24.0;
		for (Player player : level.players()) {
			double d = player.distanceToSqr(this);
			if (d < best && !player.isSpectator() && (light(player.getMainHandItem()) || light(player.getOffhandItem()))) {
				best = d;
				with = player;
			}
		}
		if (with == null) {
			this.steer(this.wander(level, 14.0, 5.0), this.kind.speed * 0.5, 0.12);
			return;
		}
		this.goal = null;
		double turn = this.tickCount * 0.06 + this.getId();
		this.steer(with.position().add(Math.cos(turn) * 2.6, 2.4 + Math.sin(turn * 1.7) * 0.6, Math.sin(turn) * 2.6), this.kind.speed, 0.14);
	}

	private static boolean light(ItemStack stack) {
		return stack.getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().getLightEmission() >= 10;
	}

	/** Nobody looking: on it comes. Somebody looking: it hasn't moved, has it? */
	private void stalks() {
		LivingEntity prey = this.getTarget();
		boolean seen = false;
		for (Player player : this.level().players()) {
			if (!player.isSpectator() && player.distanceToSqr(this) < 40.0 * 40.0 && !player.hasEffect(MobEffects.BLINDNESS)) {
				Vec3 to = this.getBoundingBox().getCenter().subtract(player.getEyePosition()).normalize();
				seen |= player.getLookAngle().dot(to) > 0.62 && player.hasLineOfSight(this);
			}
		}
		boolean still = seen && prey != null && this.hurtTime <= 0 && prey.distanceTo(this) > 2.6;
		this.special(still);
		if (still) {
			this.getNavigation().stop();
			this.setDeltaMovement(this.getDeltaMovement().multiply(0.0, 1.0, 0.0));
		}
	}

	private void burrows(ServerLevel level) {
		LivingEntity prey = this.getTarget();
		if (!this.special()) {
			if (prey != null && this.rests <= 0 && this.onGround() && this.distanceTo(prey) > 5.0) {
				this.special(true);
				this.spell = UNDER;
				level.playSound(null, this.blockPosition(), SoundEvents.SAND_BREAK, SoundSource.HOSTILE, 1.6F, 0.5F);
			}
			return;
		}
		BlockState under = level.getBlockState(this.getOnPos());
		if (!under.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), this.getX(), this.getY() + 0.1, this.getZ(), 10, 0.8, 0.1, 0.8, 0.1);
		}
		if (this.tickCount % 8 == 0) {
			level.playSound(null, this.blockPosition(), SoundEvents.SAND_STEP, SoundSource.HOSTILE, 1.0F, 0.5F);
		}
		if (prey != null) {
			this.getNavigation().moveTo(prey, 1.9);
		}
		if (this.spell <= 0 || prey == null || prey.position().subtract(this.position()).horizontalDistance() < 1.6 && Math.abs(prey.getY() - this.getY()) < 3.0) {
			this.special(false);
			this.rests = UP;
			if (prey != null && prey.distanceTo(this) < 4.0) {
				this.triggerAnim("act", "attack");
				this.bursts(level, 3.0, (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.75);
			}
			level.playSound(null, this.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.HOSTILE, 0.8F, 0.6F);
			if (!under.isAir()) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), this.getX(), this.getY() + 0.6, this.getZ(), 90, 1.4, 0.8, 1.4, 0.3);
			}
		}
	}

	// ---------------------------------------------------------------- the ray's riders

	@Override
	protected InteractionResult mobInteract(Player player, InteractionHand hand) {
		if (this.kind == Kind.VOID_RAY && this.getPassengers().size() < 2 && !player.isSecondaryUseActive()) {
			if (player instanceof ServerPlayer rider) {
				rider.startRiding(this);
				rider.sendOverlayMessage(Component.translatable("message.jaymospowers.void_ray.ride"));
			}
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.kind == Kind.VOID_RAY && this.getPassengers().size() < 2;
	}

	@Override
	public @Nullable LivingEntity getControllingPassenger() {
		return null;
	}

	// ---------------------------------------------------------------- the rest

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return !this.kind().flies && super.causeFallDamage(distance, multiplier, source);
	}

	private static SoundEvent sound(String id) {
		return BuiltInRegistries.SOUND_EVENT.getValue(Identifier.withDefaultNamespace(id));
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.special() ? null : sound(this.kind().voice);
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return sound(this.kind().hurt);
	}

	@Override
	protected SoundEvent getDeathSound() {
		return sound(this.kind().dies);
	}

	@Override
	public float getVoicePitch() {
		return this.kind().pitch * (0.92F + this.random.nextFloat() * 0.16F);
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<OuterBeast>("move", 5, test -> test.setAndContinue(this.kind().shows() && test.animatable().special() ? this.kind().holds() ? HELD : ON : test.isMoving() ? WALK : IDLE)));
		controllers.add(new AnimationController<OuterBeast>("act", 2, test -> PlayState.STOP).triggerableAnim("attack", ATTACK));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
