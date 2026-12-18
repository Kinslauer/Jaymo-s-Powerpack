package com.jaymoskingdoms.gritshell;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.beasts.ActingMonster;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;

/**
 * The gritshell (ported from Gritshell, mod id dirtymonster, by Rofoo and Monkey_Biznec, MIT: see
 * licenses/gritshell-MIT.txt): a great mud turtle that sleeps buried in a round mud pan of the swamps ({@link MudPit}) and
 * comes up when a player steps within {@link #WAKE_RANGE} or digs the mud near it. While it wears its shell
 * ({@link #SHELL_POINTS}) only a blow to its head hurts it: other blows crack the shell, arrows and other shots glance off,
 * blasts and fire wear the shell first. It bites, spits mud ({@link MudBall}), crushes what's in front of it, and
 * pulls into its shell to spin through everything round it. Once the shell breaks it roars, fights harder, and digs
 * under to come up behind you. Its numbers are the mod's except health, bite and shell (Andy's picks: tougher).
 */
public class Gritshell extends ActingMonster {
	private static final EntityDataAccessor<Boolean> HIDE = SynchedEntityData.defineId(Gritshell.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> SHELL = SynchedEntityData.defineId(Gritshell.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Integer> SHELL_HEALTH = SynchedEntityData.defineId(Gritshell.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> SIT = SynchedEntityData.defineId(Gritshell.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> SPIN = SynchedEntityData.defineId(Gritshell.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Boolean> BURIED = SynchedEntityData.defineId(Gritshell.class, EntityDataSerializers.BOOLEAN);

	/** Andy's picks: health, bite, shell points. The mod's: armour-free, knockback resistance, follow range. */
	static final double HEALTH = 160.0, BITE = 7.0, KNOCKBACK_RESIST = 0.3, FOLLOW = 48.0;
	public static final int SHELL_POINTS = 80;
	/** Walking pace (the mod moved it with its own inertial controls; this is close to a zombie's) and its chase. */
	static final double SPEED = 0.2, CHASE = 1.0;
	/** Roar: bite and pace it gains; underground and swimming paces. */
	static final double ROAR_BITE = 4.0, ROAR_SPEED = 0.1, RUN_SPEED = 0.15, SWIM_SPEED = 0.4;
	static final float CRUSH_DAMAGE = 3.0F, SPIN_DAMAGE = 6.0F;
	/** Ticks the crush lasts, use is blocked for whatever it crushes, a crushed or spun shield is down. */
	static final int CRUSH_TICKS = 40, ITEM_LOCK_TICKS = 80, SHIELD_DOWN_TICKS = 100;
	static final int SPIN_TICKS = 100;
	static final double WAKE_RANGE = 3.0, MUD_HEARING = 10.0;
	static final double BITE_RANGE = 5.0, SPIT_MIN = 5.0, SPIT_MAX = 15.0, CRUSH_RANGE = 6.0;
	static final int XP_SHELLED = 20, XP_BARE = 50;
	/** Where its head is (blocks out in front, up), stretched out and pulled in; its size. */
	static final Vec3 HEAD_OUT = new Vec3(0.0, 0.2, 1.5), HEAD_IN = new Vec3(0.0, 0.2, 0.2);
	static final double HEAD_WIDTH = 1.0, HEAD_HEIGHT = 1.1;
	static final EntityDimensions IN_SHELL = EntityDimensions.scalable(2.2F, 2.0F), UNDER = EntityDimensions.scalable(0.3F, 0.3F);

	static final String BITE_LEFT = "bite_left", BITE_RIGHT = "bite_right", CRUSH = "crush", ROAR = "roar", SNIFF = "pukpuk",
		EMERGE = "emerge", DOWN = "down", UP = "up", SPIT = "spit", DIG_DOWN = "dig_down", DIG_UP = "dig_up";
	private static final String[] ACTIONS = {BITE_LEFT, BITE_RIGHT, CRUSH, ROAR, SNIFF, EMERGE, DOWN, UP, SPIT, DIG_DOWN, DIG_UP};

	private static final net.minecraft.resources.Identifier ROAR_BITE_ID = Gritshells.id("gritshell_roar_bite"),
		ROAR_SPEED_ID = Gritshells.id("gritshell_roar_speed"), RUN_ID = Gritshells.id("gritshell_run"), SWIM_ID = Gritshells.id("gritshell_swim");

	// ---- server timers ------------------------------------------------------------------------------------------------
	private int spinLeft, attackCooldown, spitCooldown, spinCooldown, crushCooldown, sitCooldown, backstabCooldown, idleCooldown;
	/** Ticks to the roar after the shell broke (0 none); a roar is owed once it is up out of its shell. */
	private int roarIn;
	private boolean pendingRoar;
	/** Backstab: ticks till it comes up behind its foe, then till it digs up; whether a crush follows. */
	private int backstabIn = -1, digUpIn = -1;
	private boolean crushAfterDig, backstabbing;
	private boolean landNav = true;
	private final PathNavigation waterNavigation;
	private final PathNavigation groundNavigation;
	/** Client: how muddy it looks (0-1), eased toward 1 while it lies buried. */
	public float mudAlpha = -1.0F;
	/** Client: the swimming roll it's drawn with. */
	public float swimRoll;

	public Gritshell(EntityType<? extends Gritshell> type, Level level) {
		super(type, level);
		this.xpReward = XP_SHELLED;
		this.groundNavigation = this.navigation;
		this.waterNavigation = new AmphibiousPathNavigation(this, level);
		this.setPathfindingMalus(PathType.WATER, 0.0F);
		this.setPathfindingMalus(PathType.WATER_BORDER, 0.0F);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ATTACK_DAMAGE, BITE)
			.add(Attributes.KNOCKBACK_RESISTANCE, KNOCKBACK_RESIST).add(Attributes.FOLLOW_RANGE, FOLLOW).add(Attributes.MOVEMENT_SPEED, SPEED)
			.add(Attributes.ATTACK_KNOCKBACK, 0.0).add(Attributes.STEP_HEIGHT, 1.3);
	}

	@Override
	protected String[] actions() {
		return ACTIONS;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(HIDE, false);
		entityData.define(SHELL, true);
		entityData.define(SHELL_HEALTH, SHELL_POINTS);
		entityData.define(SIT, false);
		entityData.define(SPIN, false);
		entityData.define(BURIED, false);
	}

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (HIDE.equals(key) || SIT.equals(key) || SPIN.equals(key) || BURIED.equals(key)) {
			this.refreshDimensions();
		}
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new Chase(this, this::canMove, this::acting));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10.0F) {
			@Override
			public boolean canUse() {
				return Gritshell.this.canMove() && super.canUse();
			}
		});
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this) {
			@Override
			public boolean canUse() {
				return Gritshell.this.canMove() && super.canUse();
			}
		});
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true) {
			@Override
			public boolean canUse() {
				return !Gritshell.this.hidden() && super.canUse();
			}
		});
		this.targetSelector.addGoal(2, new HurtByTargetGoal(this).setAlertOthers(Gritshell.class, OldTurtle.class));
	}

	// ---- state (both sides) ------------------------------------------------------------------------------------------

	public boolean hidden() {
		return this.entityData.get(HIDE);
	}

	public boolean shelled() {
		return this.entityData.get(SHELL);
	}

	public int shellHealth() {
		return this.entityData.get(SHELL_HEALTH);
	}

	public boolean sitting() {
		return this.entityData.get(SIT);
	}

	public boolean spinning() {
		return this.entityData.get(SPIN);
	}

	public boolean buried() {
		return this.entityData.get(BURIED);
	}

	/** Lies hidden in the mud until something comes near (as placed in a mud pit). */
	public void hide() {
		this.entityData.set(HIDE, true);
	}

	/** Free to walk and bite: not tucked in, not under, not in the middle of a move that roots it. */
	public boolean canMove() {
		return !this.spinning() && !this.buried() && !this.sitting() && !this.hidden()
			&& !(this.acting(UP) || this.acting(DOWN) || this.acting(DIG_DOWN) || this.acting(DIG_UP) || this.acting(EMERGE) || this.acting(ROAR));
	}

	/** Whether its head is pulled in. */
	private boolean tucked() {
		return this.hidden() || this.spinning() || this.sitting();
	}

	/** Its head's box: out in front where it looks, or pulled in under the shell. */
	public AABB headBox() {
		Vec3 offset = this.tucked() ? HEAD_IN : HEAD_OUT;
		Vec3 at = this.position().add(offset.yRot(-this.yHeadRot * Mth.DEG_TO_RAD));
		return new AABB(at.x - HEAD_WIDTH / 2, at.y, at.z - HEAD_WIDTH / 2, at.x + HEAD_WIDTH / 2, at.y + HEAD_HEIGHT, at.z + HEAD_WIDTH / 2);
	}

	@Override
	protected EntityDimensions getDefaultDimensions(Pose pose) {
		if (this.buried() || this.hidden()) {
			return UNDER;
		}
		if (this.spinning() || this.sitting()) {
			return IN_SHELL;
		}
		return super.getDefaultDimensions(pose);
	}

	// ---- being hurt -------------------------------------------------------------------------------------------------

	/** A shot that doesn't find its head glances off the shell, up and away. */
	@Override
	public ProjectileDeflection deflection(Projectile projectile) {
		if (!this.shelled() || this.hidden() || this.headBox().inflate(0.3).clip(projectile.position(),
			projectile.position().add(projectile.getDeltaMovement().scale(2.0))).isPresent()) {
			return super.deflection(projectile);
		}
		return (shot, by, random, power) -> {
			Vec3 center = this.getBoundingBox().getCenter();
			Vec3 away = shot.position().subtract(center).normalize();
			shot.setPos(center.x + away.x * (this.getBbWidth() * 0.5 + 0.4), center.y + away.y * (this.getBbHeight() * 0.5 + 0.4),
				center.z + away.z * (this.getBbWidth() * 0.5 + 0.4));
			Vec3 bounce = new Vec3(away.x * 0.35, Math.abs(away.y) * 0.2 + 0.25, away.z * 0.35);
			shot.setDeltaMovement(bounce);
			float yaw = (float) (Mth.atan2(bounce.x, bounce.z) * Mth.RAD_TO_DEG);
			float pitch = (float) (Mth.atan2(bounce.y, bounce.horizontalDistance()) * Mth.RAD_TO_DEG);
			shot.setYRot(yaw);
			shot.setXRot(pitch);
			shot.yRotO = yaw;
			shot.xRotO = pitch;
			shot.needsSync = true;
			this.playSound(SoundEvents.SHIELD_BLOCK.value(), 1.0F, 0.8F + this.random.nextFloat() * 0.4F);
		};
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		if (this.hidden() || this.buried() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		if (!this.shelled() || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return super.hurtServer(level, source, damage);
		}
		int health = this.shellHealth();
		if (source.is(DamageTypeTags.IS_EXPLOSION) || source.is(DamageTypeTags.IS_FIRE)) {
			// the shell takes it first; what's left over gets through
			int worn = (int) damage;
			if (health - worn > 0) {
				this.crack(health, worn);
				return false;
			}
			this.breakShell(level, null, this.isDeadOrDying() ? 1 + this.random.nextInt(2) : 2 + this.random.nextInt(2));
			float through = worn - health;
			return through > 0.0F && super.hurtServer(level, source, through);
		}
		if (!blow(source)) {
			return super.hurtServer(level, source, damage);
		}
		Entity by = source.getEntity();
		if (by instanceof Player attacker && this.onHead(attacker)) {
			return super.hurtServer(level, source, damage);
		}
		if (source.getDirectEntity() instanceof Projectile) {
			// one that got past the glance (it hit the head) hurts; anything else is turned
			return this.headBox().inflate(0.5).intersects(source.getDirectEntity().getBoundingBox()) && super.hurtServer(level, source, damage);
		}
		boolean silk = by instanceof Player player && silk(level, player.getMainHandItem());
		int worn = (int) (damage * (silk ? 2 : 1));
		if (health - worn > 0) {
			this.crack(health, worn);
		} else {
			this.breakShell(level, silk ? (Player) by : null, 0);
		}
		return false;
	}

	/** A blow or a shot from something (what the shell turns), not a fall, a drowning or the like. */
	private static boolean blow(DamageSource source) {
		return source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.ARROW)
			|| source.is(DamageTypes.TRIDENT) || source.is(DamageTypes.MOB_PROJECTILE) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
			|| source.is(Gritshells.MUD_DAMAGE) || source.getDirectEntity() instanceof Projectile;
	}

	/** Whether {@code attacker} is looking at its head, within reach. */
	private boolean onHead(Player attacker) {
		Vec3 eye = attacker.getEyePosition();
		return this.headBox().clip(eye, eye.add(attacker.getLookAngle().scale(attacker.entityInteractionRange() + 1.0))).isPresent();
	}

	private static boolean silk(ServerLevel level, ItemStack stack) {
		Holder<net.minecraft.world.item.enchantment.Enchantment> silk = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
			.getOrThrow(Enchantments.SILK_TOUCH);
		return EnchantmentHelper.getItemEnchantmentLevel(silk, stack) > 0;
	}

	private void crack(int health, int worn) {
		int left = health - worn;
		this.entityData.set(SHELL_HEALTH, left);
		if (ShellCrack.of(health, SHELL_POINTS) != ShellCrack.of(left, SHELL_POINTS)) {
			this.playSound(Gritshells.SHELL_CRACK, 1.0F, 0.9F + this.random.nextFloat() * 0.2F);
		}
		this.playSound(Gritshells.SHELL_HIT, 1.0F, 0.9F + this.random.nextFloat() * 0.2F);
	}

	/**
	 * The shell gives: off whole to {@code silkBy}'s silk-touched blow (the Shell item), else in {@code scutes} scutes (0:
	 * six or seven), and it roars a little later, angry.
	 */
	private void breakShell(ServerLevel level, @Nullable Player silkBy, int scutes) {
		this.entityData.set(SHELL, false);
		this.entityData.set(SHELL_HEALTH, 0);
		this.xpReward = XP_BARE;
		this.playSound(SoundEvents.SHIELD_BREAK.value(), 1.0F, 0.8F);
		Vec3 mid = this.position().add(0.0, this.getBbHeight() * 0.6, 0.0);
		level.sendParticles(Gritshells.SHELL_SHARD, mid.x, mid.y, mid.z, 40, this.getBbWidth() * 0.4, this.getBbHeight() * 0.3,
			this.getBbWidth() * 0.4, 0.15);
		if (silkBy != null) {
			this.spawnAtLocation(level, new ItemStack(Gritshells.SHELL));
		} else {
			int n = scutes > 0 ? scutes : 6 + this.random.nextInt(2);
			for (int i = 0; i < n; i++) {
				this.fling(level, new ItemStack(Gritshells.SCUTE));
			}
		}
		if (!this.isNoAi() && this.getTarget() != null) {
			this.pendingRoar = this.spinning() || this.acting(DOWN) || this.acting(UP);
			if (!this.pendingRoar) {
				this.roarIn = 20;
			}
		}
	}

	private void fling(ServerLevel level, ItemStack stack) {
		ItemEntity item = new ItemEntity(level, this.getX(), this.getY() + this.getBbHeight() * 0.5, this.getZ(), stack);
		float angle = this.random.nextFloat() * Mth.TWO_PI;
		item.setDeltaMovement(Mth.cos(angle) * 0.2, 0.4, Mth.sin(angle) * 0.2);
		item.setDefaultPickUpDelay();
		level.addFreshEntity(item);
	}

	@Override
	protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean killedByPlayer) {
		super.dropCustomDeathLoot(level, source, killedByPlayer);
		if (this.shelled()) {
			for (int i = 6 + this.random.nextInt(2); i > 0; i--) {
				this.fling(level, new ItemStack(Gritshells.SCUTE));
			}
		}
	}

	// ---- its moves (server) ------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		LivingEntity target = this.getTarget();
		this.swapNavigation();
		this.paces();
		this.attackCooldown--;
		this.spitCooldown--;
		this.spinCooldown--;
		this.crushCooldown--;
		this.sitCooldown--;
		this.backstabCooldown--;
		this.idleCooldown--;

		if (this.hidden()) {
			if (this.tickCount % 10 == 0) {
				Player near = level.getNearestPlayer(this.getX(), this.getY(), this.getZ(), WAKE_RANGE + 1.0,
					p -> p.isAlive() && p instanceof Player pl && !pl.isCreative() && !pl.isSpectator());
				if (near != null) {
					this.emerge(near);
				}
			}
			return;
		}
		if (this.roarIn > 0 && --this.roarIn == 0 && !this.acting()) {
			this.act(ROAR, 55);
		}
		this.runAction(level, target);
		this.runSpin(level, target);
		this.runBackstab(level, target);

		// sitting: heals; gets up when something picks a fight
		if (this.sitting()) {
			if (this.tickCount % 20 == 0) {
				this.heal(1.0F);
			}
			if ((target != null || this.getLastHurtByMob() != null) && !this.acting()) {
				this.entityData.set(SIT, false);
				this.act(UP, 46);
			}
			return;
		}
		if (this.acting() || this.spinning() || this.buried()) {
			return;
		}
		if (target == null) {
			if (this.sitCooldown <= 0) {
				this.sitCooldown = 100;
				if (this.random.nextFloat() < 0.6F && this.shelled() && !this.isInWater() && this.getLastHurtByMob() == null) {
					this.navigation.stop();
					this.entityData.set(SIT, true);
					this.act(DOWN, 58);
					return;
				}
			}
			if (this.idleCooldown <= 0) {
				this.idleCooldown = 200;
				if (this.random.nextFloat() < 0.6F && !this.isInWater()) {
					this.act(SNIFF, 76);
				}
			}
			return;
		}
		float dist = this.distanceTo(target);
		boolean ahead = this.inFront(target);
		// spin (shell on)
		if (this.spinCooldown <= 0) {
			this.spinCooldown = 200;
			if (this.random.nextFloat() < 0.6F && this.shelled() && !this.isInWater() && !this.isVehicle()) {
				this.spinLeft = SPIN_TICKS;
				this.navigation.stop();
				this.act(DOWN, 58);
				return;
			}
		}
		// spit
		if (this.spitCooldown <= 0) {
			this.spitCooldown = 90;
			if (this.random.nextFloat() < 0.8F && !this.isInWater() && !this.isVehicle() && dist > SPIT_MIN && dist <= SPIT_MAX && ahead) {
				this.act(SPIT, 16);
				return;
			}
		}
		// backstab (shell off)
		if (this.backstabCooldown <= 0) {
			this.backstabCooldown = 80;
			if (this.random.nextFloat() < 0.6F && !this.shelled() && !this.pendingRoar && this.roarIn <= 0 && !this.isInWater()
				&& target.isAlive()) {
				this.digDown(level);
				this.backstabbing = true;
				this.backstabIn = 40;
				return;
			}
		}
		// crush
		if (this.crushCooldown <= 0) {
			this.crushCooldown = 60;
			if (this.random.nextFloat() < 0.7F && dist <= CRUSH_RANGE && ahead) {
				this.act(CRUSH, CRUSH_TICKS);
				return;
			}
		}
		// bite
		if (this.attackCooldown <= 0 && dist <= this.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + 1.5) {
			this.attackCooldown = 30;
			this.act(this.random.nextBoolean() ? BITE_LEFT : BITE_RIGHT, 16);
		}
	}

	/** What the move under way does on this tick of it. */
	private void runAction(ServerLevel level, @Nullable LivingEntity target) {
		String action = this.action();
		if (action == null || !this.acting()) {
			return;
		}
		int t = this.actionRun();
		switch (action) {
			case BITE_LEFT, BITE_RIGHT -> {
				if (t == 1) {
					this.playSound(Gritshells.BITE, 1.0F, 0.9F + this.random.nextFloat() * 0.2F);
				}
				if (t == 7 && target != null && this.distanceTo(target) <= BITE_RANGE) {
					this.doHurtTarget(level, target);
					target.push((this.getX() - target.getX()) * 0.25, 0.0, (this.getZ() - target.getZ()) * 0.25);
					target.needsSync = true;
				}
			}
			case CRUSH -> {
				int c = t % 10;
				if (c == 3 || c == 8) {
					this.crush(level);
				}
			}
			case ROAR -> {
				if (t == 1) {
					this.roar(level);
					AttributeInstance bite = this.getAttribute(Attributes.ATTACK_DAMAGE);
					if (bite != null && !bite.hasModifier(ROAR_BITE_ID)) {
						bite.addPermanentModifier(new AttributeModifier(ROAR_BITE_ID, ROAR_BITE, AttributeModifier.Operation.ADD_VALUE));
					}
					AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
					if (speed != null && !speed.hasModifier(ROAR_SPEED_ID)) {
						speed.addPermanentModifier(new AttributeModifier(ROAR_SPEED_ID, ROAR_SPEED, AttributeModifier.Operation.ADD_VALUE));
					}
				}
			}
			case SNIFF -> {
				if (t == 20) {
					this.playSound(Gritshells.SNIFF, 1.0F, 1.0F);
					Vec3 nose = this.headBox().getCenter().add(Vec3.directionFromRotation(0.0F, this.yHeadRot).scale(0.6));
					level.sendParticles(Gritshells.SLIMY_SMOKE, nose.x, nose.y, nose.z, 4, 0.15, 0.05, 0.15, 0.02);
				}
			}
			case EMERGE -> {
				if (t <= 22) {
					this.digDust(level);
				}
				if (t == 39) {
					this.roar(level);
				}
				if (t >= 60 && t <= 80 && t % 3 == 0) {
					this.throwMud(level, 1);
					this.playSound(SoundEvents.WOLF_SHAKE, 1.0F, 1.0F);
				}
			}
			case DOWN -> {
				if (t == 38 || t == 40) {
					this.groundBreak();
				}
			}
			case UP -> {
				if (t == 8 || t == 13) {
					this.groundBreak();
				}
			}
			case SPIT -> {
				if (t == 4) {
					this.playSound(SoundEvents.FOX_SPIT, 1.4F, 1.1F + this.random.nextFloat() * 0.1F);
				}
				if (t >= 4 && t <= 6 && target != null) {
					this.spit(level, target, t != 4);
				}
			}
			case DIG_DOWN -> {
				if (t == 8) {
					this.playSound(Gritshells.DIG, 1.5F, 0.9F + this.random.nextFloat() * 0.2F);
					this.throwMud(level, 6);
				}
			}
			case DIG_UP -> {
				if (t == 3) {
					this.playSound(Gritshells.DIG, 1.5F, 0.9F + this.random.nextFloat() * 0.2F);
					this.throwMud(level, 6);
				}
			}
			default -> {
			}
		}
	}

	@Override
	protected void onActionEnd() {
		String ended = this.lastAction;
		if (DOWN.equals(ended)) {
			if (!this.sitting() && this.spinLeft > 0) {
				this.entityData.set(SPIN, true);
				this.playSound(Gritshells.SPIN, 1.2F, 1.0F);
			}
		} else if (UP.equals(ended)) {
			if (this.pendingRoar) {
				this.pendingRoar = false;
				this.act(ROAR, 55);
			}
		} else if (DIG_UP.equals(ended)) {
			this.entityData.set(BURIED, false);
			if (this.crushAfterDig) {
				this.crushAfterDig = false;
				this.act(CRUSH, CRUSH_TICKS);
			}
		}
	}

	private String lastAction = "";

	@Override
	public void aiStep() {
		String now = this.action();
		if (now != null) {
			this.lastAction = now;
		}
		super.aiStep();
	}

	/** Its spin: every three ticks it batters all round it and flings mud, edging toward its foe; then it comes up. */
	private void runSpin(ServerLevel level, @Nullable LivingEntity target) {
		if (!this.spinning()) {
			return;
		}
		if (this.spinLeft <= 0 || !this.shelled() || this.isInWater()) {
			this.spinLeft = 0;
			this.entityData.set(SPIN, false);
			this.act(UP, 46);
			return;
		}
		this.spinLeft--;
		if (this.spinLeft % 3 != 0) {
			return;
		}
		this.digDust(level);
		level.sendParticles(Gritshells.MUD, this.getX(), this.getY() + 0.6, this.getZ(), 6, 0.6, 0.25, 0.6, 0.2);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(1.5, 0.6, 1.5),
			e -> e != this && e.isAlive() && !e.isSpectator() && !(e instanceof Gritshell))) {
			if (e.hurtServer(level, this.damageSources().mobAttack(this), SPIN_DAMAGE)) {
				this.setLastHurtMob(e);
				e.push((e.getX() - this.getX()) / 2.0, 0.1, (e.getZ() - this.getZ()) / 2.0);
				e.needsSync = true;
				this.shieldDown(level, e, true);
			}
		}
		if (target != null) {
			Vec3 dir = target.position().subtract(this.position()).normalize();
			this.setDeltaMovement(new Vec3(dir.x * 0.08, this.getDeltaMovement().y, dir.z * 0.08));
			this.needsSync = true;
		}
		for (int i = 0; i < 24; i++) {
			if (this.random.nextFloat() < 0.3F) {
				MudBall mud = new MudBall(level, this);
				mud.setPos(this.getX(), this.getY() + this.getBbHeight() * 0.3, this.getZ());
				mud.shootFromRotation(this, (this.random.nextFloat() - 0.5F) * 35.0F, i * 15.0F, 0.0F, 0.9F, 1.0F);
				level.addFreshEntity(mud);
			}
		}
	}

	/** Under the ground: after a while it comes up behind its foe, then crushes. */
	private void runBackstab(ServerLevel level, @Nullable LivingEntity target) {
		if (!this.buried()) {
			return;
		}
		if (this.tickCount % 3 == 0) {
			this.digDust(level);
		}
		if (this.digUpIn >= 0 && --this.digUpIn < 0) {
			this.digUp();
			return;
		}
		if (this.backstabIn >= 0 && --this.backstabIn < 0) {
			this.backstabbing = false;
			if (target != null && target.isAlive() && this.behind(level, target)) {
				this.crushAfterDig = true;
				this.digUpIn = 7;
			} else {
				this.digUp();
			}
			return;
		}
		if (!this.backstabbing && this.digUpIn < 0 && !this.acting() && target == null) {
			this.digUp();
			return;
		}
		if (target != null && !this.acting() && this.tickCount % 10 == 0) {
			this.navigation.moveTo(target, CHASE);
		}
	}

	private boolean behind(ServerLevel level, LivingEntity target) {
		float[] offsets = {0.0F, Mth.PI / 12, -Mth.PI / 12, Mth.PI / 6, -Mth.PI / 6};
		int height = Mth.ceil(this.getType().getDimensions().height());
		for (float offset : offsets) {
			float angle = target.getYRot() * Mth.DEG_TO_RAD + Mth.PI + offset;
			double x = target.getX() - Mth.sin(angle) * 2.5;
			double z = target.getZ() + Mth.cos(angle) * 2.5;
			int y = Mth.floor(target.getY());
			for (int checkY = y - 2; checkY <= y + 2; checkY++) {
				boolean empty = true;
				for (int h = 1; h <= height; h++) {
					if (!level.isEmptyBlock(new BlockPos(Mth.floor(x), checkY + h, Mth.floor(z)))) {
						empty = false;
						break;
					}
				}
				if (empty && level.getBlockState(new BlockPos(Mth.floor(x), checkY, Mth.floor(z))).isSolid()) {
					this.teleportTo(x, checkY + 1.0, z);
					this.setYRot(target.getYRot());
					this.yBodyRot = target.getYRot();
					this.yHeadRot = target.getYRot();
					return true;
				}
			}
		}
		return false;
	}

	private void digDown(ServerLevel level) {
		this.navigation.stop();
		this.entityData.set(BURIED, true);
		this.act(DIG_DOWN, 20);
	}

	private void digUp() {
		this.navigation.stop();
		this.backstabbing = false;
		this.act(DIG_UP, 27);
	}

	/** Comes up out of its mud pit at {@code who}. */
	void emerge(@Nullable Player who) {
		if (!this.hidden()) {
			return;
		}
		this.entityData.set(HIDE, false);
		this.setPersistenceRequired();
		this.playSound(SoundEvents.SNIFFER_DIGGING, 1.2F, 0.5F);
		this.act(EMERGE, 90);
		if (who != null) {
			this.setTarget(who);
		}
	}

	/** A player broke mud within earshot while it lay hidden ({@link Gritshells}' block-break hook). */
	static void mudBroken(ServerLevel level, Player player, BlockPos pos) {
		for (Gritshell g : level.getEntitiesOfClass(Gritshell.class, new AABB(pos).inflate(MUD_HEARING), Gritshell::hidden)) {
			g.emerge(player);
		}
	}

	private void crush(ServerLevel level) {
		this.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 1.1F + this.random.nextFloat() * 0.2F);
		Vec3 origin = this.position().add(0.0, this.getBbHeight() * 0.5, 0.0);
		AABB area = new AABB(origin, origin).expandTowards(Vec3.directionFromRotation(0.0F, this.getYRot()).scale(4.0)).inflate(1.0, 0.5, 1.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, area,
			e -> e != this && !(e instanceof Gritshell) && e.isAlive() && !e.isSpectator() && this.canAttack(e))) {
			if (e instanceof Player player) {
				Mudding.lockUse(player, ITEM_LOCK_TICKS);
			}
			if (e.hurtServer(level, this.damageSources().mobAttack(this), CRUSH_DAMAGE)) {
				this.setLastHurtMob(e);
				this.shieldDown(level, e, false);
			}
		}
	}

	/** A raised shield of {@code e}'s is beaten down for a while. */
	private void shieldDown(ServerLevel level, LivingEntity e, boolean breakSound) {
		if (!(e instanceof Player player) || !player.isUsingItem()) {
			return;
		}
		ItemStack held = player.getUseItem();
		if (held.isEmpty() || !held.has(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS)) {
			return;
		}
		player.stopUsingItem();
		player.getCooldowns().addCooldown(held, SHIELD_DOWN_TICKS);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), breakSound ? SoundEvents.SHIELD_BREAK.value() : SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR,
			SoundSource.PLAYERS, 1.0F, 0.8F + this.random.nextFloat() * 0.3F);
	}

	private void roar(ServerLevel level) {
		this.gameEvent(net.minecraft.world.level.gameevent.GameEvent.ENTITY_ACTION);
		if (!this.isSilent()) {
			level.playSound(null, this.getX(), this.getY(), this.getZ(), Gritshells.ROAR, SoundSource.HOSTILE, 1.2F, 1.0F);
		}
		PowersCompat.shakeAround(level, this.position().add(0.0, this.getBbHeight() * 0.5, 0.0), 15.0, 0.8F);
	}

	private void spit(ServerLevel level, LivingEntity target, boolean spread) {
		Vec3 origin = this.headBox().getCenter().add(0.0, 0.35, 0.0).add(Vec3.directionFromRotation(this.getXRot(), this.yHeadRot).scale(0.8));
		Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
		double flat = Math.sqrt(Mth.square(to.x - origin.x) + Mth.square(to.z - origin.z));
		int flight = (int) Math.max(10.0, flat * 2.7);
		// the throw that lands on it after {@code flight} ticks under the ball's gravity and drag
		Vec3 dir = MudBall.aim(origin, to, flight);
		if (spread) {
			dir = dir.add((this.random.nextFloat() - 0.5F) * 0.3F, (this.random.nextFloat() - 0.5F) * 0.3F, (this.random.nextFloat() - 0.5F) * 0.3F);
		}
		MudBall mud = new MudBall(level, this);
		mud.setPos(origin.x, origin.y, origin.z);
		mud.setDeltaMovement(dir);
		mud.setYRot((float) (Mth.atan2(dir.x, dir.z) * Mth.RAD_TO_DEG));
		mud.setXRot((float) (Mth.atan2(dir.y, dir.horizontalDistance()) * Mth.RAD_TO_DEG));
		mud.yRotO = mud.getYRot();
		mud.xRotO = mud.getXRot();
		level.addFreshEntity(mud);
	}

	/** {@code n} gobs of mud thrown up and out all round from its feet. */
	private void throwMud(ServerLevel level, int n) {
		for (int i = 0; i < n; i++) {
			MudBall mud = new MudBall(level, this);
			mud.setPos(this.getX(), this.getY() + 0.2, this.getZ());
			mud.shootFromRotation(this, -20.0F - this.random.nextFloat() * 15.0F, this.random.nextFloat() * 360.0F, 0.0F,
				0.4F + this.random.nextFloat() * 0.4F, 1.0F);
			level.addFreshEntity(mud);
		}
	}

	private void digDust(ServerLevel level) {
		BlockState under = level.getBlockState(this.getOnPos());
		if (under.isAir()) {
			return;
		}
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, under), this.getX(), this.getY() + 0.1, this.getZ(), 8,
			1.0, 0.1, 1.0, 0.15);
	}

	private void groundBreak() {
		BlockState under = this.level().getBlockState(this.getOnPos());
		this.playSound(under.getSoundType().getBreakSound(), 1.0F, 1.1F);
	}

	private boolean inFront(LivingEntity target) {
		Vec3 to = target.position().subtract(this.position()).multiply(1.0, 0.0, 1.0);
		return to.lengthSqr() < 1.0E-4 || to.normalize().dot(Vec3.directionFromRotation(0.0F, this.getYRot())) > Math.cos(Math.PI / 4);
	}

	/** Swaps to swimming paths in water and walking ones on land. */
	private void swapNavigation() {
		boolean land = !this.isInWater();
		if (land != this.landNav) {
			this.landNav = land;
			this.navigation.stop();
			this.navigation = land ? this.groundNavigation : this.waterNavigation;
		}
	}

	/** Its pace: faster swimming and underground. */
	private void paces() {
		AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		toggle(speed, RUN_ID, RUN_SPEED, this.buried());
		toggle(speed, SWIM_ID, SWIM_SPEED, this.isInWater());
	}

	private static void toggle(AttributeInstance attribute, net.minecraft.resources.Identifier id, double amount, boolean on) {
		if (on && !attribute.hasModifier(id)) {
			attribute.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_VALUE));
		} else if (!on && attribute.hasModifier(id)) {
			attribute.removeModifier(id);
		}
	}

	@Override
	public void travel(Vec3 input) {
		if (!this.canMove() && !this.buried()) {
			super.travel(Vec3.ZERO);
			return;
		}
		if (this.isEffectiveAi() && this.isInWater()) {
			this.moveRelative(0.1F, input);
			this.move(net.minecraft.world.entity.MoverType.SELF, this.getDeltaMovement());
			this.setDeltaMovement(this.getDeltaMovement().scale(0.9));
			return;
		}
		super.travel(input);
	}

	// ---- the rest ---------------------------------------------------------------------------------------------------

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		this.setPersistenceRequired();
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("Hidden", this.hidden());
		output.putBoolean("Shell", this.shelled());
		output.putInt("ShellHealth", this.shellHealth());
		output.putBoolean("Sit", this.sitting());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(HIDE, input.getBooleanOr("Hidden", false));
		this.entityData.set(SHELL, input.getBooleanOr("Shell", true));
		this.entityData.set(SHELL_HEALTH, input.getIntOr("ShellHealth", SHELL_POINTS));
		this.entityData.set(SIT, input.getBooleanOr("Sit", false));
		this.xpReward = this.shelled() ? XP_SHELLED : XP_BARE;
	}

	@Override
	public boolean canAttack(LivingEntity target) {
		return super.canAttack(target) && !this.hidden();
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity entity) {
		if (!this.buried() && !this.hidden()) {
			super.doPush(entity);
		}
	}

	@Override
	public void push(Entity entity) {
		if (!this.buried() && !this.hidden()) {
			super.push(entity);
		}
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return this.spinning();
	}

	@Override
	public boolean isPickable() {
		return !this.buried() && super.isPickable();
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return !(vehicle instanceof AbstractBoat) && !(vehicle instanceof AbstractMinecart) && super.canRide(vehicle);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	public boolean canBreatheUnderwater() {
		return true;
	}

	@Override
	protected int increaseAirSupply(int currentSupply) {
		return currentSupply;
	}

	@Override
	public boolean isPreventingPlayerRest(ServerLevel level, Player player) {
		return !this.sitting() && !this.hidden();
	}

	@Override
	public int getMaxHeadYRot() {
		return 25;
	}

	@Override
	public int getMaxHeadXRot() {
		return 20;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return this.canMove() ? Gritshells.IDLE : null;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return Gritshells.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return Gritshells.DEATH;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.playSound(this.isInWater() ? SoundEvents.PLAYER_SWIM : Gritshells.STEP, 1.0F, 1.0F);
	}

	@Override
	protected float loadingHint() {
		// a heavy tread: a step every block and a half of walking, as the mod's walk cycle
		return this.moveDist + 1.5F;
	}

	/** Walks to its foe and keeps at it, turning to face it, whenever it's free to move ({@code free}) and not mid-move. */
	static final class Chase extends Goal {
		private final net.minecraft.world.entity.Mob mob;
		private final java.util.function.BooleanSupplier free, busy;
		private int repath;

		Chase(net.minecraft.world.entity.Mob mob, java.util.function.BooleanSupplier free, java.util.function.BooleanSupplier busy) {
			this.mob = mob;
			this.free = free;
			this.busy = busy;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity target = this.mob.getTarget();
			return target != null && target.isAlive() && this.free.getAsBoolean();
		}

		@Override
		public void stop() {
			this.mob.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			LivingEntity target = this.mob.getTarget();
			if (target == null) {
				return;
			}
			this.mob.getLookControl().setLookAt(target, 30.0F, 30.0F);
			double reach = this.mob.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + 1.0;
			if (this.mob.distanceTo(target) <= reach || this.busy.getAsBoolean()) {
				this.mob.getNavigation().stop();
				return;
			}
			if (--this.repath <= 0) {
				this.repath = 10;
				this.mob.getNavigation().moveTo(target, CHASE);
			}
		}
	}
}
