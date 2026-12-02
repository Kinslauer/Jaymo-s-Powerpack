package com.jaymoskingdoms.bosses;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.util.GeckoLibUtil;
import com.jaymoskingdoms.BossBars;
import com.jaymoskingdoms.BossPosture;
import com.jaymoskingdoms.Fx;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A great foe that fights in three stages, the base every staged boss shares (the four Elemental Titans). Ported from Celestial
 * Ascent's {@code CelestialBoss} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}), on our own systems:
 * <ul>
 * <li><b>Stages</b> ({@link #STAGES}): at two thirds and at one third of its health it changes stage. It stops for
 * {@link #STAGE_TICKS}, can't be hurt while it does, plays its "phase" animation, grows a little, and its model shows the
 * bones named {@code stage2_*} / {@code stage3_*} and darkens with veins of its {@link #stageColor} (the client's
 * {@code StagedBossRenderer}). New moves unlock by {@link BossAttack#stage}; the third stage has an ultimate whose way to
 * survive goes on the action bar ({@link #hint}). Everyone in the fight sees a banner naming the new stage.</li>
 * <li><b>Its bar</b>: a Kingdoms boss bar ({@link BossBars#show}), drawn as a staged bar on our clients ({@link BossStages}),
 * with its posture bar ({@link BossPosture}) under it.</li>
 * <li><b>More players, more health</b>: {@link #HEALTH_PER_PLAYER} more for each player past the first within
 * {@link #PLAYER_RANGE} as the fight starts or they join. Health past the attribute's cap becomes damage resistance.</li>
 * <li><b>Loot</b> only for the players who dealt at least {@link #LOOT_SHARE} of its health, each their own roll of its
 * loot table, dropped at their feet for them alone.</li>
 * <li>It is never pushed, led or carried off, never despawns, keeps to its {@link #setHome home} and comes after a target it
 * can't reach.</li>
 * </ul>
 * Animation names (GeckoLib): "idle", "walk" ({@link #moveAnimation}), "death", "phase", and "attack.&lt;id&gt;" per move.
 */
public abstract class StagedBoss extends Monster implements GeoEntity {
	/** The share of its health at which it enters its second and third stage. */
	public static final float[] STAGES = {0.66F, 0.33F};
	/** Extra health for each player past the first within {@link #PLAYER_RANGE} (0.5: +50% each). */
	public static final double HEALTH_PER_PLAYER = 0.5;
	public static final double PLAYER_RANGE = 64.0;
	/** The share of its (scaled) health a player must deal to get loot. */
	public static final float LOOT_SHARE = 0.05F;
	/** The most one blow can take, as a share of its health (one-shot weapons, exploits), unless it kneels (a riposte lands whole). */
	public static final float MOST_PER_BLOW = 0.08F;
	/** Ticks: its death, and a stage change. */
	public static final int DEATH_TICKS = 60, STAGE_TICKS = 40;
	/** The max-health attribute's cap; health beyond it becomes damage resistance. */
	public static final double ATTRIBUTE_CAP = 1024.0;
	/** It goes home if led further than this from it; it comes after a target it hasn't reached in this many ticks. */
	static final double LEASH = 48.0;
	static final int STUCK_TICKS = 160;
	/** How far its banner, hints and stage are told. */
	static final double TELL_RANGE = 48.0;

	private static final EntityDataAccessor<Integer> STAGE = SynchedEntityData.defineId(StagedBoss.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Boolean> ATTACKING = SynchedEntityData.defineId(StagedBoss.class, EntityDataSerializers.BOOLEAN);
	private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
	private static final RawAnimation DEATH = RawAnimation.begin().thenPlayAndHold("death");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	protected final List<BossAttack> attacks = new ArrayList<>();
	private final Map<String, Integer> cooldowns = new HashMap<>();
	private final Map<UUID, Float> damageBy = new HashMap<>();
	/** The players whose game has been told this bar's stage. */
	private final Set<UUID> told = new HashSet<>();
	private @Nullable ServerBossEvent bar;
	private @Nullable BossAttack current;
	private int attackTick;
	private int transitionTicks;
	private int globalCooldown = 40;
	private int unreachableTicks;
	/** The most players that have been in the fight at once (its health is scaled to them). */
	private int fightPlayers;
	private float damageScale = 1.0F;
	private @Nullable BlockPos home;

	// the client's: when it last changed stage, for the growth
	private int stageChangedTick = -1000;
	private int stageBefore;
	private int stageNow;

	protected StagedBoss(EntityType<? extends Monster> type, Level level) {
		super(type, level);
		this.xpReward = 500;
		this.registerAttacks();
	}

	// ---- what each boss says --------------------------------------------------------------------------------------

	/** Its health before more players scale it. */
	public abstract double baseMaxHealth();

	/** Its element's colour: the bar, the banner, the hints and its veins. */
	public abstract int stageColor();

	/** Fills {@link #attacks}. Called from the constructor; the moves' lambdas run later. */
	protected abstract void registerAttacks();

	protected void onStageChange(int stage) {
	}

	/** Every server tick outside a stage change (auras, hazards). {@code target} may be null. */
	protected void passiveTick(ServerLevel level, @Nullable LivingEntity target) {
	}

	protected String moveAnimation() {
		return "walk";
	}

	/** Blend ticks between its looping animations (0 for models with parts spinning whole turns). */
	protected int animTransition() {
		return 5;
	}

	// ---- helpers ----------------------------------------------------------------------------------------------------

	/** The stage's index (0 the first, 1 the second, 2 the third). */
	public int stage() {
		return this.entityData.get(STAGE);
	}

	public boolean isAttacking() {
		return this.entityData.get(ATTACKING);
	}

	public boolean inTransition() {
		return this.transitionTicks > 0;
	}

	public @Nullable BossAttack currentAttack() {
		return this.current;
	}

	public void setHome(BlockPos pos) {
		this.home = pos;
	}

	/** Where it keeps to (its altar, throne or beacon's spot), or null. */
	public @Nullable BlockPos home() {
		return this.home;
	}

	/** Whether it flies ({@link FlyingStagedBoss}): it isn't counted stuck for being off the ground or circling. */
	protected boolean flies() {
		return false;
	}

	/** Its entity type's id, as its lang keys use it. */
	public String bossKey() {
		return BuiltInRegistries.ENTITY_TYPE.getKey(this.getType()).toString();
	}

	/** Stage index for a share of health: how many thresholds it is at or under. */
	public static int stageFor(float share) {
		int s = 0;
		for (float t : STAGES) {
			if (share <= t) {
				s++;
			}
		}
		return s;
	}

	/** Max health for {@code players} in the fight. */
	public static double scaledHealth(double base, int players) {
		return base * (1.0 + HEALTH_PER_PLAYER * Math.max(0, players - 1));
	}

	/** Players near it (alive, not watching, not in creative). */
	public List<Player> playersNear(double radius) {
		return this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(radius),
			p -> p.isAlive() && !p.isSpectator() && !p.isCreative());
	}

	/** The ground at (x, z): the top of the first solid block at or under {@code fromY} + 3. */
	public Vec3 ground(double x, double z, double fromY) {
		BlockPos.MutableBlockPos m = BlockPos.containing(x, fromY + 3, z).mutable();
		for (int i = 0; i < 16 && !this.level().getBlockState(m.below()).isSolid(); i++) {
			m.move(0, -1, 0);
		}
		return new Vec3(x, m.getY(), z);
	}

	/** A point {@code forward} blocks ahead of it at {@code heightFraction} of its height. */
	public Vec3 front(double forward, double heightFraction) {
		Vec3 look = Vec3.directionFromRotation(0, this.getYRot());
		return this.position().add(look.scale(forward)).add(0, this.getBbHeight() * heightFraction, 0);
	}

	public double horizontalDistance(Entity e) {
		double dx = e.getX() - this.getX(), dz = e.getZ() - this.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** A move's way to survive, on the action bar of everyone near ({@code hint.jaymoskingdoms.boss.<key>}). */
	public void hint(String key) {
		Component msg = Component.translatable("hint.jaymoskingdoms.boss." + key).withColor(this.stageColor());
		for (Player p : this.playersNear(TELL_RANGE)) {
			if (p instanceof ServerPlayer sp) {
				sp.sendOverlayMessage(msg);
			}
		}
	}

	/** Its damage, scaled to nobody but itself, to everything (but other staged bosses) within {@code radius}. */
	public void hitArea(Vec3 center, double radius, float damage, double knockback) {
		AABB box = new AABB(center, center).inflate(radius);
		for (LivingEntity e : this.level().getEntitiesOfClass(LivingEntity.class, box, e -> e != this && !(e instanceof StagedBoss) && e.isAlive())) {
			if (e.position().distanceTo(center) > radius + e.getBbWidth()) {
				continue;
			}
			this.hitTarget(e, damage);
			if (knockback > 0) {
				Vec3 push = e.position().subtract(center).normalize().scale(knockback);
				e.push(push.x, 0.35 * knockback, push.z);
				e.syncVelocity = true;
			}
		}
	}

	public void hitTarget(LivingEntity e, float damage) {
		if (this.level() instanceof ServerLevel level) {
			e.hurtServer(level, this.damageSources().mobAttack(this), damage);
		}
	}

	/** The way from it to {@code target} along the ground (a unit vector); straight ahead if they stand on it. */
	public Vec3 flatDirTo(LivingEntity target) {
		Vec3 d = target.position().subtract(this.position());
		Vec3 flat = new Vec3(d.x, 0, d.z);
		return flat.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0, this.getYRot()) : flat.normalize();
	}

	/** Whether {@code e} is inside a cone from {@code origin} along {@code dir}. */
	public static boolean inCone(LivingEntity e, Vec3 origin, Vec3 dir, double halfAngleDeg, double length) {
		Vec3 to = e.position().add(0, e.getBbHeight() / 2, 0).subtract(origin);
		double dist = to.length();
		if (dist > length || dist < 0.01) {
			return dist < 0.01;
		}
		return to.normalize().dot(dir.normalize()) >= Math.cos(Math.toRadians(halfAngleDeg));
	}

	/** Turns it to face {@code p} at once (moves that aim). */
	public void faceTowards(Vec3 p) {
		float yaw = (float)(Mth.atan2(p.z - this.getZ(), p.x - this.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		this.setYRot(yaw);
		this.setYBodyRot(yaw);
		this.setYHeadRot(yaw);
	}

	// ---- set up -----------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STAGE, 0);
		builder.define(ATTACKING, false);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(2, new BossChaseGoal(this));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 32.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, false));
	}

	// ---- each tick --------------------------------------------------------------------------------------------------

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.tickCount % 20 == 0 || this.fightPlayers == 0) {
			this.updateScaling();
		}
		if (this.tickCount % 10 == 0) {
			this.showBar(level);
		}
		int newStage = stageFor(this.getHealth() / this.getMaxHealth());
		if (newStage > this.stage()) {
			this.beginStage(level, newStage);
		}
		if (this.transitionTicks > 0) {
			if (--this.transitionTicks == 0) {
				this.entityData.set(ATTACKING, false);
			}
			this.getNavigation().stop();
			return;
		}
		this.cooldowns.replaceAll((k, v) -> Math.max(0, v - 1));
		LivingEntity target = this.getTarget();
		if (target != null && !target.isAlive()) {
			target = null;
		}
		this.passiveTick(level, target);
		if (BossPosture.kneeling(this)) {
			// down on a knee: no moves till it rises
			this.endAttack(null);
			return;
		}
		if (this.current != null) {
			if (target == null) {
				this.endAttack(null);
			} else {
				if (this.current.locksMovement) {
					this.getNavigation().stop();
				}
				this.getLookControl().setLookAt(target, 30.0F, 30.0F);
				this.current.onTick.run(this, target, this.attackTick);
				this.attackTick++;
				if (this.current != null && this.attackTick >= this.current.duration) {
					this.endAttack(target);
				}
			}
		} else if (target != null) {
			if (this.globalCooldown > 0) {
				this.globalCooldown--;
			} else {
				this.pickAttack(target);
			}
		}
		this.antiCheese(level, target);
	}

	private void showBar(ServerLevel level) {
		if (this.bar == null) {
			this.bar = new ServerBossEvent(this.getUUID(), this.getDisplayName(), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_10);
			this.refreshBarName();
		}
		this.bar.setProgress(this.getHealth() / this.getMaxHealth());
		BossBars.show(level, this, this.bar);
		// a game newly shown the bar learns whose it is and its stage
		Set<UUID> now = new HashSet<>();
		for (ServerPlayer p : this.bar.getPlayers()) {
			now.add(p.getUUID());
			if (this.told.add(p.getUUID())) {
				BossStages.send(p, this.stagePayload(false));
			}
		}
		this.told.retainAll(now);
	}

	private BossStages.Stage stagePayload(boolean announce) {
		return new BossStages.Stage(this.getUUID(), this.bossKey(), this.stage(), this.stageColor(), announce);
	}

	private void pickAttack(LivingEntity target) {
		int total = 0;
		List<BossAttack> options = new ArrayList<>();
		for (BossAttack a : this.attacks) {
			if (this.cooldowns.getOrDefault(a.id, 0) == 0 && a.usable(this, target, this.stage())) {
				options.add(a);
				total += a.weight;
			}
		}
		if (options.isEmpty()) {
			return;
		}
		int roll = this.random.nextInt(total);
		for (BossAttack a : options) {
			roll -= a.weight;
			if (roll < 0) {
				this.startAttack(a, target);
				return;
			}
		}
	}

	private void startAttack(BossAttack a, LivingEntity target) {
		this.current = a;
		this.attackTick = 0;
		this.entityData.set(ATTACKING, true);
		if (a.animated) {
			this.triggerAnim("attack", a.animation);
		}
		a.onStart.run(this, target, 0);
	}

	private void endAttack(@Nullable LivingEntity target) {
		if (this.current == null) {
			return;
		}
		if (target != null) {
			this.current.onEnd.run(this, target, this.attackTick);
		}
		this.cooldowns.put(this.current.id, this.current.cooldown);
		this.current = null;
		this.entityData.set(ATTACKING, false);
		this.globalCooldown = this.stage() >= 2 ? 6 : this.stage() == 1 ? 12 : 20;
	}

	private void beginStage(ServerLevel level, int newStage) {
		if (this.current != null) {
			this.endAttack(this.getTarget());
		}
		this.entityData.set(STAGE, newStage);
		this.entityData.set(ATTACKING, true);
		this.transitionTicks = STAGE_TICKS;
		this.triggerAnim("attack", "phase");
		this.playSound(SoundEvents.WITHER_SPAWN, 2.0F, 0.6F + 0.1F * newStage);
		Vec3 mid = this.position().add(0, this.getBbHeight() / 2, 0);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, mid.x, mid.y, mid.z, 2, 0.5, 0.5, 0.5, 0);
		Fx.ring(level, this.position().add(0, 0.2, 0), 9.0F, this.stageColor());
		this.onStageChange(newStage);
		this.refreshBarName();
		// the banner: everyone in its fight, and everyone near
		Set<ServerPlayer> to = new HashSet<>(this.bar != null ? this.bar.getPlayers() : List.of());
		for (Player p : this.playersNear(TELL_RANGE)) {
			if (p instanceof ServerPlayer sp) {
				to.add(sp);
			}
		}
		for (ServerPlayer p : to) {
			BossStages.send(p, this.stagePayload(true));
			this.told.add(p.getUUID());
		}
	}

	/** Its name on the bar for games without this mod: the name and the stage's. */
	private void refreshBarName() {
		if (this.bar == null) {
			return;
		}
		String key = this.bossKey();
		Component name = this.stage() == 0 ? this.getDisplayName()
			: Component.empty().append(this.getDisplayName()).append(Component.literal(" · ").withColor(0xAAAAAA))
				.append(Component.translatable("boss." + key.replace(':', '.') + ".stage" + (this.stage() + 1)).withColor(this.stageColor()));
		this.bar.setName(name);
	}

	/** Health scaled to the most players that have been in the fight at once; never down again while it lives. */
	private void updateScaling() {
		int players = Math.max(1, this.playersNear(PLAYER_RANGE).size());
		if (players <= this.fightPlayers) {
			return;
		}
		this.fightPlayers = players;
		double effective = scaledHealth(this.baseMaxHealth(), players);
		double attribute = Math.min(effective, ATTRIBUTE_CAP);
		this.damageScale = (float)Math.max(1.0, effective / ATTRIBUTE_CAP);
		AttributeInstance inst = this.getAttribute(Attributes.MAX_HEALTH);
		if (inst != null && Math.abs(inst.getBaseValue() - attribute) > 0.5) {
			float share = this.getHealth() / this.getMaxHealth();
			inst.setBaseValue(attribute);
			this.setHealth((float)(share * this.getMaxHealth()));
		}
	}

	private void antiCheese(ServerLevel level, @Nullable LivingEntity target) {
		if (this.home != null && this.distanceToSqr(Vec3.atCenterOf(this.home)) > LEASH * LEASH) {
			this.teleportTo(this.home.getX() + 0.5, this.home.getY() + 1, this.home.getZ() + 0.5);
			this.setTarget(null);
			return;
		}
		if (target == null) {
			this.unreachableTicks = 0;
			return;
		}
		boolean stuck = !this.flies() && this.getNavigation().isDone() && this.distanceTo(target) > 6;
		boolean above = !this.flies() && target.getY() - this.getY() > 4 && this.horizontalDistance(target) < 8;
		this.unreachableTicks = stuck || above ? this.unreachableTicks + 1 : 0;
		if (this.unreachableTicks > STUCK_TICKS) {
			this.unreachableTicks = 0;
			level.sendParticles(Fx.spark(this.stageColor(), 1.0F), this.getX(), this.getY() + 1, this.getZ(), 40, 0.6, 1, 0.6, 0.05);
			Vec3 p = target.position().add((this.random.nextDouble() - 0.5) * 4, 0, (this.random.nextDouble() - 0.5) * 4);
			this.teleportTo(p.x, target.getY(), p.z);
			this.playSound(SoundEvents.LIGHTNING_BOLT_THUNDER, 2.0F, 1.4F);
		}
	}

	// ---- harm -------------------------------------------------------------------------------------------------------

	@Override
	public boolean isInvulnerableTo(ServerLevel level, DamageSource src) {
		if (src.is(DamageTypes.IN_WALL) || src.is(DamageTypes.DROWN) || src.is(DamageTypes.FALL) || src.is(DamageTypes.CACTUS)
			|| src.is(DamageTypes.SWEET_BERRY_BUSH) || src.is(DamageTypes.CRAMMING) || src.is(DamageTypes.FLY_INTO_WALL)) {
			return true;
		}
		return super.isInvulnerableTo(level, src);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource src, float amount) {
		if (!src.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			if (this.transitionTicks > 0 || this.isDeadOrDying()) {
				return false;
			}
			if (!BossPosture.kneeling(this)) {
				amount = Math.min(amount, this.getMaxHealth() * MOST_PER_BLOW * this.damageScale);
			}
			amount /= this.damageScale;
		}
		float before = this.getHealth();
		boolean hit = super.hurtServer(level, src, amount);
		if (hit && src.getEntity() instanceof Player p) {
			this.damageBy.merge(p.getUUID(), Math.max(0.0F, before - this.getHealth()), Float::sum);
		}
		return hit;
	}

	// ---- death and loot ---------------------------------------------------------------------------------------------

	/** The players who dealt at least {@link #LOOT_SHARE} of its health. */
	public List<ServerPlayer> eligiblePlayers(ServerLevel level) {
		List<ServerPlayer> out = new ArrayList<>();
		float need = this.getMaxHealth() * LOOT_SHARE;
		this.damageBy.forEach((id, dealt) -> {
			if (dealt >= need && level.getPlayerByUUID(id) instanceof ServerPlayer sp) {
				out.add(sp);
			}
		});
		return out;
	}

	/** On death, lights its constellation for the players who earned its loot and whoever struck the last blow. */
	@Override
	public void die(DamageSource src) {
		boolean was = this.dead;
		super.die(src);
		if (!was && this.dead && this.level() instanceof ServerLevel level) {
			List<ServerPlayer> players = this.eligiblePlayers(level);
			if (src.getEntity() instanceof ServerPlayer killer && !players.contains(killer)) {
				players.add(killer);
			}
			BossConstellations.lit(level, this, players);
		}
	}

	@Override
	protected void dropFromLootTable(ServerLevel level, DamageSource src, boolean byPlayer) {
		List<ServerPlayer> players = this.eligiblePlayers(level);
		if (players.isEmpty() || this.getLootTable().isEmpty()) {
			super.dropFromLootTable(level, src, byPlayer);
			return;
		}
		for (ServerPlayer sp : players) {
			this.dropFromLootTable(level, src, true, this.getLootTable().get(), stack -> giveOwned(level, sp, stack));
		}
	}

	/** A stack at {@code player}'s feet that only they can pick up. */
	public static void giveOwned(ServerLevel level, ServerPlayer player, ItemStack stack) {
		ItemEntity item = new ItemEntity(level, player.getX(), player.getY() + 0.5, player.getZ(), stack);
		item.setTarget(player.getUUID());
		item.setPickUpDelay(10);
		item.setGlowingTag(true);
		level.addFreshEntity(item);
	}

	@Override
	protected void tickDeath() {
		this.deathTime++;
		if (this.level() instanceof ServerLevel level) {
			if (this.deathTime % 4 == 0) {
				level.sendParticles(ParticleTypes.EXPLOSION, this.getRandomX(1.5), this.getRandomY(), this.getRandomZ(1.5), 1, 0, 0, 0, 0);
			}
			if (this.deathTime >= DEATH_TICKS && !this.isRemoved()) {
				level.broadcastEntityEvent(this, (byte)60);
				this.remove(Entity.RemovalReason.KILLED);
			}
		}
	}

	@Override
	public void remove(Entity.RemovalReason reason) {
		if (this.bar != null) {
			this.bar.removeAllPlayers();
		}
		super.remove(reason);
	}

	// ---- the client's growth as it changes stage ---------------------------------------------------------------------

	@Override
	public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
		super.onSyncedDataUpdated(key);
		if (STAGE.equals(key) && this.level().isClientSide()) {
			this.stageBefore = this.tickCount > 5 ? this.stageNow : this.stage();
			this.stageNow = this.stage();
			if (this.tickCount > 5) {
				this.stageChangedTick = this.tickCount;
			}
		}
	}

	/** 0 to 1 over the second after its last stage change (eased); 1 otherwise. */
	public float stageGrowth(float partialTick) {
		float t = Mth.clamp((this.tickCount + partialTick - this.stageChangedTick) / 20.0F, 0.0F, 1.0F);
		return t * t * (3 - 2 * t);
	}

	/** The stage it was in before its last change (client). */
	public int stageBefore() {
		return this.stageBefore;
	}

	/** It grows 8% a stage, easing into its new size over a second. */
	public float stageScale(float partialTick) {
		float to = 1 + 0.08F * this.stage(), from = 1 + 0.08F * Math.max(0, this.stage() - 1);
		return from + (to - from) * this.stageGrowth(partialTick);
	}

	// ---- never led off ----------------------------------------------------------------------------------------------

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public boolean requiresCustomPersistence() {
		return true;
	}

	@Override
	public void checkDespawn() {
	}

	@Override
	public boolean canBeLeashed() {
		return false;
	}

	@Override
	public boolean startRiding(Entity vehicle, boolean force, boolean sendEvent) {
		return false;
	}

	@Override
	public boolean canUsePortal(boolean allowPassengers) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("Stage", this.stage());
		output.putFloat("DamageScale", this.damageScale);
		output.putInt("FightPlayers", this.fightPlayers);
		if (this.home != null) {
			output.store("Home", BlockPos.CODEC, this.home);
		}
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(STAGE, input.getIntOr("Stage", 0));
		this.damageScale = Math.max(1.0F, input.getFloatOr("DamageScale", 1.0F));
		this.fightPlayers = input.getIntOr("FightPlayers", 0);
		this.home = input.read("Home", BlockPos.CODEC).orElse(null);
	}

	// ---- GeckoLib ---------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		RawAnimation move = RawAnimation.begin().thenLoop(this.moveAnimation());
		controllers.add(new AnimationController<StagedBoss>("main", this.animTransition(), test -> {
			StagedBoss boss = test.animatable();
			if (boss.isDeadOrDying()) {
				return test.setAndContinue(DEATH);
			}
			if (boss.isAttacking()) {
				return PlayState.STOP;
			}
			return test.setAndContinue(test.isMoving() ? move : IDLE);
		}));
		AnimationController<StagedBoss> attack = new AnimationController<StagedBoss>("attack", 2, test -> PlayState.STOP);
		attack.triggerableAnim("phase", RawAnimation.begin().thenPlay("phase"));
		Set<String> added = new HashSet<>();
		for (BossAttack a : this.attacks) {
			if (a.animated && added.add(a.animation)) {
				attack.triggerableAnim(a.animation, RawAnimation.begin().thenPlay(a.animation));
			}
		}
		controllers.add(attack);
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
