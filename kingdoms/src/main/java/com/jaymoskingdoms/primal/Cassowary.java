package com.jaymoskingdoms.primal;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.AnimationState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Primal's cassowary (MIT, see licenses/primal-MIT.txt): an angry bird of the jungle floor. It goes for people and snakes that
 * come close, and from further off at its nest, in lunges that ruin armour and shields; sneaking halves how far off it minds
 * you, and one of the odd fruits in your hand keeps it from minding you at all. Two grown ones that meet fight until one gives
 * way. Petrified fruit or a glistering melon on the ground turns its head from any quarrel.
 */
public class Cassowary extends Animal {
	/** Primal's numbers: health, pace, strike, how hard it kicks and the step it takes without a jump. */
	static final double HEALTH = 30.0, SPEED = 0.23, STRIKE = 3.0, KICK = 1.2, STEP = 1.5;
	/** How near it lets a foe come (blocks), at its nest and elsewhere, and how close to the nest counts. */
	static final double MINDS = 8.0, MINDS_AT_NEST = 12.0, NEST_GROUND = 10.0;
	/** What a hit wears off every piece of armour, or off the shield that stopped it. */
	static final int WEAR = 10;
	/** The lunge: how far off it leaps from, how fast, how long the claws are out and how long till the next (ticks). */
	static final double LEAP_FROM = 2.0, LEAP = 0.9, LEAP_UP = 0.25;
	static final int CLAWS = 13, REST = 20;
	/** It leaves a fight below this much of its health, and never kills a rival. */
	static final float BEATEN = 0.31F;
	/** How long the beaten one runs, a fight lasts at most, one it has fought lets others be, and how long a fed one is calm (ticks). */
	static final int RUNS = 600, FIGHT = 600, RIVALS_EVERY = 24000, CALM = 200;
	/** Pecking up a fruit: how long, and when it's swallowed (ticks). */
	static final int PECK = 38, SWALLOW = 30;
	static final TagKey<EntityType<?>> FOES = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("cassowary_foes"));
	private static final ResourceKey<LootTable> SEEDS = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("gameplay/cassowary_seeds"));
	private static final EquipmentSlot[] WORN = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.BODY};

	/** What it's at, for how it's drawn. */
	public enum Act {
		NONE, SITTING, LUNGING, PECKING
	}

	private static final Act[] ACTS = Act.values();
	private static final EntityDataAccessor<Byte> ACT = SynchedEntityData.defineId(Cassowary.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Boolean> SUNSET = SynchedEntityData.defineId(Cassowary.class, EntityDataSerializers.BOOLEAN);

	/** (Client) its moves. */
	public final AnimationState idle = new AnimationState(), peck = new AnimationState();
	public final PosedMove sit = new PosedMove(5), claws = new PosedMove(3);

	private @Nullable BlockPos nest;
	/** Till when (game time) it runs from a fight, is calm, and leaves rivals be; and when the fight it's in ends. */
	private long runsUntil, calmUntil, rivalsFrom, fightEnds;
	/** It has an egg to lay. */
	private boolean laden;
	/** The rival it's fighting. */
	private @Nullable Cassowary rival;
	/** A rival's claws are on it, which never kill it. */
	private boolean clawed;

	public Cassowary(EntityType<? extends Cassowary> type, Level level) {
		super(type, level);
		this.getNavigation().setCanFloat(true);
		this.xpReward = 10;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.ATTACK_DAMAGE, STRIKE)
			.add(Attributes.ATTACK_KNOCKBACK, KICK).add(Attributes.STEP_HEIGHT, STEP);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Run());
		this.goalSelector.addGoal(2, new Peck());
		this.goalSelector.addGoal(3, new Lunge());
		this.goalSelector.addGoal(4, new Lay());
		this.goalSelector.addGoal(5, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(6, new TemptGoal(this, 1.0, s -> s.is(OddFruits.FRUITS), false));
		this.goalSelector.addGoal(7, new FollowParentGoal(this, 1.1));
		this.goalSelector.addGoal(8, new Sit());
		this.goalSelector.addGoal(9, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(11, new RandomLookAroundGoal(this));
		// (its rivals are seen to in #rivals)
		this.targetSelector.addGoal(1, new HurtByTargetGoal(this, Cassowary.class) {
			@Override
			public boolean canUse() {
				return Cassowary.this.fierce() && super.canUse();
			}
		});
		this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 10, true, false, (foe, level) -> this.minds(foe)) {
			@Override
			public boolean canUse() {
				return Cassowary.this.fierce() && super.canUse();
			}
		});
	}

	// ---- its looks -------------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ACT, (byte) 0);
		builder.define(SUNSET, false);
	}

	public Act act() {
		return ACTS[this.entityData.get(ACT)];
	}

	private void act(Act act) {
		this.entityData.set(ACT, (byte) act.ordinal());
	}

	/** Whether it's the sunset one, of the bamboo jungle, and not the midnight one. */
	public boolean sunset() {
		return this.entityData.get(SUNSET);
	}

	void coat(Holder<Biome> home) {
		this.entityData.set(SUNSET, home.is(Biomes.BAMBOO_JUNGLE));
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		this.coat(level.getBiome(this.blockPosition()));
		return super.finalizeSpawn(level, difficulty, reason, group);
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level().isClientSide()) {
			Act act = this.act();
			this.idle.animateWhen(act != Act.SITTING, this.tickCount);
			this.peck.animateWhen(act == Act.PECKING, this.tickCount);
			this.sit.tick(act == Act.SITTING, this.tickCount);
			this.claws.tick(act == Act.LUNGING, this.tickCount);
		}
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return PrimalCassowary.IDLE;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return PrimalCassowary.HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return PrimalCassowary.DEATH;
	}

	private void show(ServerLevel level, ParticleOptions what) {
		level.sendParticles(what, this.getX(), this.getEyeY() + 0.3, this.getZ(), 5, 0.3, 0.2, 0.3, 0.02);
	}

	// ---- its nest --------------------------------------------------------------------------------------------------------

	void nest(@Nullable BlockPos nest) {
		this.nest = nest == null ? null : nest.immutable();
	}

	@Nullable BlockPos nest() {
		return this.nest;
	}

	/** {@code by} took the egg, or the nest, at {@code pos}: the birds about go for them, fruit in hand or not. */
	static void robbed(ServerLevel level, BlockPos pos, LivingEntity by) {
		for (Cassowary bird : level.getEntitiesOfClass(Cassowary.class, new AABB(pos).inflate(MINDS_AT_NEST), b -> !b.isBaby() && b != by)) {
			bird.calmUntil = 0L;
			if (bird.fierce() && bird.canAttack(by)) {
				bird.setTarget(by);
				bird.show(level, ParticleTypes.ANGRY_VILLAGER);
			}
		}
	}

	// ---- its temper ------------------------------------------------------------------------------------------------------

	boolean calm() {
		return this.level().getGameTime() < this.calmUntil;
	}

	boolean running() {
		return this.level().getGameTime() < this.runsUntil;
	}

	/** Whether it'll fight anybody just now. */
	private boolean fierce() {
		return !this.isBaby() && !this.calm() && !this.running();
	}

	private static boolean fruit(LivingEntity who) {
		return who.getMainHandItem().is(OddFruits.FRUITS) || who.getOffhandItem().is(OddFruits.FRUITS);
	}

	/** Whether {@code foe} is somebody it goes for, this close. */
	boolean minds(LivingEntity foe) {
		if (!foe.is(FOES) || foe instanceof Player && fruit(foe)) {
			return false;
		}
		double far = this.nest != null && foe.blockPosition().closerThan(this.nest, NEST_GROUND) ? MINDS_AT_NEST : MINDS;
		if (foe.isCrouching()) {
			far *= 0.5;
		}
		return this.distanceToSqr(foe) < far * far;
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		LivingEntity foe = this.getTarget();
		if (foe != null && (!this.fierce() || foe instanceof Cassowary && foe != this.rival)) {
			this.setTarget(null);
			foe = null;
		}
		if (this.rival != null && (foe != this.rival || level.getGameTime() > this.fightEnds)) {
			this.truce();
		}
		this.setSprinting(foe != null && !this.isInWater());
		if ((this.tickCount + this.getId()) % 100 == 0) {
			if (this.nest != null && level.isLoaded(this.nest) && !level.getBlockState(this.nest).is(PrimalCassowary.NEST)) {
				this.nest = null;
			}
			this.rivals(level);
		}
	}

	/** Two grown ones that see each other fight it out, once a day at most. */
	private void rivals(ServerLevel level) {
		if (!this.wouldFight(level)) {
			return;
		}
		for (Cassowary other : level.getEntitiesOfClass(Cassowary.class, this.getBoundingBox().inflate(MINDS_AT_NEST, 4.0, MINDS_AT_NEST), b -> b != this)) {
			if (other.wouldFight(level) && this.getSensing().hasLineOfSight(other)) {
				this.fight(level, other);
				other.fight(level, this);
				return;
			}
		}
	}

	private boolean wouldFight(ServerLevel level) {
		return this.isAlive() && this.fierce() && this.getTarget() == null && !this.isInLove() && !this.laden && !this.isLeashed()
			&& level.getGameTime() >= this.rivalsFrom && this.getHealth() > this.getMaxHealth() * BEATEN * 2.0F;
	}

	void fight(ServerLevel level, Cassowary other) {
		this.rival = other;
		this.fightEnds = level.getGameTime() + FIGHT;
		this.rivalsFrom = level.getGameTime() + RIVALS_EVERY;
		this.setTarget(other);
		this.show(level, ParticleTypes.ANGRY_VILLAGER);
	}

	private void truce() {
		this.rival = null;
		if (this.getTarget() instanceof Cassowary) {
			this.setTarget(null);
		}
	}

	/** Whether it's the one that gives way. */
	private boolean beaten() {
		return this.getHealth() < this.getMaxHealth() * BEATEN;
	}

	/** (Whatever makes a blow worse on its way in, one from behind say, a rival's leaves it standing.) */
	@Override
	public void setHealth(float health) {
		super.setHealth(this.clawed ? Math.max(1.0F, health) : health);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		boolean bird = source.getEntity() instanceof Cassowary && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
		if (bird) {
			// (a rival's claws are worse, but never the end of it)
			damage = Math.min(damage + (this.random.nextBoolean() ? 1 + this.random.nextInt(2) : 0), Math.max(0.0F, this.getHealth() - 1.0F));
			if (damage <= 0.0F) {
				return false;
			}
		}
		this.clawed = bird;
		boolean hurt;
		try {
			hurt = super.hurtServer(level, source, damage);
		} finally {
			this.clawed = false;
		}
		if (!hurt || !this.isAlive()) {
			return hurt;
		}
		if (this.act() == Act.SITTING) {
			this.act(Act.NONE);
		}
		if (bird && this.beaten()) {
			this.runsUntil = level.getGameTime() + RUNS;
			this.truce();
			this.show(level, ParticleTypes.ANGRY_VILLAGER);
		} else if (!bird) {
			this.calmUntil = 0L;
			if (this.isBaby() && source.getEntity() instanceof LivingEntity by) {
				robbed(level, this.blockPosition(), by);
			}
		}
		return hurt;
	}

	@Override
	public boolean doHurtTarget(ServerLevel level, Entity foe) {
		ItemStack shield = foe instanceof LivingEntity who ? who.getItemBlockingWith() : null;
		boolean hurt = super.doHurtTarget(level, foe);
		if (!(foe instanceof LivingEntity who)) {
			return hurt;
		}
		if (shield != null) {
			shield.hurtAndBreak(WEAR, who, who.getUsedItemHand());
		} else if (hurt && who instanceof Cassowary other) {
			if (other.beaten()) {
				this.truce();
				this.heal(4 + this.random.nextInt(3));
				this.show(level, ParticleTypes.HAPPY_VILLAGER);
			}
		} else if (hurt) {
			for (EquipmentSlot slot : WORN) {
				ItemStack worn = who.getItemBySlot(slot);
				if (!worn.isEmpty()) {
					worn.hurtAndBreak(WEAR, who, slot);
				}
			}
		}
		return hurt;
	}

	/** It runs at you, and from close by leaps with its claws out; only then can they catch you. */
	private final class Lunge extends Goal {
		private int rest, out, path;
		private boolean struck;

		Lunge() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			LivingEntity foe = Cassowary.this.getTarget();
			return foe != null && foe.isAlive() && !Cassowary.this.isBaby();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.rest = this.out = this.path = 0;
			Cassowary.this.setAggressive(true);
			Cassowary.this.show(getServerLevel(Cassowary.this), ParticleTypes.ANGRY_VILLAGER);
		}

		@Override
		public void stop() {
			Cassowary.this.setAggressive(false);
			Cassowary.this.getNavigation().stop();
			Cassowary.this.act(Act.NONE);
		}

		@Override
		public void tick() {
			Cassowary me = Cassowary.this;
			LivingEntity foe = me.getTarget();
			if (foe == null) {
				return;
			}
			me.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			if (this.out > 0) {
				if (!this.struck && me.getBoundingBox().inflate(0.35, 0.2, 0.35).intersects(foe.getBoundingBox())) {
					this.struck = true;
					me.doHurtTarget(getServerLevel(me), foe);
				}
				if (--this.out == 0) {
					me.act(Act.NONE);
					this.rest = REST;
				}
				return;
			}
			if (this.rest > 0) {
				this.rest--;
			}
			if (this.rest == 0 && me.onGround() && me.getBoundingBox().inflate(LEAP_FROM).intersects(foe.getBoundingBox()) && me.getSensing().hasLineOfSight(foe)) {
				Vec3 to = foe.position().subtract(me.position()).multiply(1.0, 0.0, 1.0);
				Vec3 way = to.lengthSqr() < 1.0E-4 ? me.getLookAngle().multiply(1.0, 0.0, 1.0).normalize() : to.normalize();
				me.getNavigation().stop();
				float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
				me.setYRot(yaw);
				me.yBodyRot = yaw;
				me.setDeltaMovement(way.x * LEAP, LEAP_UP, way.z * LEAP);
				me.playSound(PrimalCassowary.LUNGE, 1.0F, 1.0F);
				me.act(Act.LUNGING);
				this.out = CLAWS;
				this.struck = false;
			} else if (--this.path <= 0) {
				this.path = 6 + me.random.nextInt(5);
				me.getNavigation().moveTo(foe, 1.3);
			}
		}
	}

	/** The beaten one, a burning one and a hurt chick run. */
	private final class Run extends PanicGoal {
		Run() {
			super(Cassowary.this, 1.4);
		}

		@Override
		protected boolean shouldPanic() {
			return Cassowary.this.running() || Cassowary.this.isOnFire() || Cassowary.this.isBaby() && super.shouldPanic();
		}
	}

	// ---- what it eats ----------------------------------------------------------------------------------------------------

	/** What it can't walk past. */
	static boolean treat(ItemStack stack) {
		return stack.is(OddFruits.PETRIFIED.asItem()) || stack.is(Items.GLISTERING_MELON_SLICE);
	}

	@Override
	public boolean isFood(ItemStack stack) {
		return stack.is(OddFruits.FRUITS);
	}

	@Override
	protected void playEatingSound() {
		this.playSound(PrimalCassowary.EAT, 1.0F, 1.0F + (this.random.nextFloat() - this.random.nextFloat()) * 0.2F);
	}

	/** It has swallowed one of {@code stack}. */
	private void swallow(ServerLevel level, ItemStack stack) {
		boolean stone = stack.is(OddFruits.PETRIFIED.asItem());
		stack.shrink(1);
		this.playEatingSound();
		this.heal(2.0F);
		this.calmUntil = level.getGameTime() + CALM;
		this.truce();
		this.setTarget(null);
		if (stone) {
			LootTable seeds = level.getServer().reloadableRegistries().getLootTable(SEEDS);
			for (ItemStack seed : seeds.getRandomItems(new LootParams.Builder(level).withParameter(LootContextParams.THIS_ENTITY, this)
				.withParameter(LootContextParams.ORIGIN, this.position()).create(LootContextParamSets.GIFT))) {
				this.spawnAtLocation(level, seed);
			}
		}
	}

	/** It goes to a treat on the ground, whoever it was after, and pecks it up. */
	private final class Peck extends Goal {
		private static final double SEES = 10.0;
		private @Nullable ItemEntity treat;
		private int at, path, tries;

		Peck() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			Cassowary me = Cassowary.this;
			if (me.calm() || me.random.nextInt(reducedTickDelay(10)) != 0) {
				return false;
			}
			List<ItemEntity> near = me.level().getEntitiesOfClass(ItemEntity.class, me.getBoundingBox().inflate(SEES, 3.0, SEES),
				i -> i.isAlive() && treat(i.getItem()) && me.getSensing().hasLineOfSight(i));
			this.treat = near.stream().min(java.util.Comparator.comparingDouble(me::distanceToSqr)).orElse(null);
			return this.treat != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.treat != null && (this.at > SWALLOW || this.treat.isAlive()) && this.at < PECK && this.tries < 200;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void start() {
			this.at = this.path = this.tries = 0;
		}

		@Override
		public void stop() {
			this.treat = null;
			if (Cassowary.this.act() == Act.PECKING) {
				Cassowary.this.act(Act.NONE);
			}
		}

		@Override
		public void tick() {
			Cassowary me = Cassowary.this;
			if (this.treat == null) {
				return;
			}
			if (this.at == 0) {
				me.getLookControl().setLookAt(this.treat);
				if (me.distanceToSqr(this.treat) > 2.6) {
					this.tries++;
					if (--this.path <= 0) {
						this.path = 10;
						me.getNavigation().moveTo(this.treat, 1.2);
					}
					return;
				}
				me.getNavigation().stop();
				me.act(Act.PECKING);
			}
			if (++this.at == SWALLOW) {
				ItemStack left = this.treat.getItem().copy();
				me.swallow(getServerLevel(me), left);
				if (left.isEmpty()) {
					this.treat.discard();
				} else {
					this.treat.setItem(left);
				}
			}
		}
	}

	// ---- young -----------------------------------------------------------------------------------------------------------

	@Override
	public void spawnChildFromBreeding(ServerLevel level, Animal partner) {
		this.finalizeSpawnChildFromBreeding(level, partner, null);
		this.laden = true;
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(ServerLevel level, AgeableMob partner) {
		Cassowary chick = PrimalCassowary.CASSOWARY.create(level, EntitySpawnReason.BREEDING);
		if (chick != null) {
			chick.entityData.set(SUNSET, (this.random.nextBoolean() ? this : partner instanceof Cassowary other ? other : this).sunset());
		}
		return chick;
	}

	/** An egg goes into its nest, one near by, or on the ground where it stands. */
	private final class Lay extends Goal {
		private int tries;

		Lay() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return Cassowary.this.laden && Cassowary.this.onGround();
		}

		@Override
		public void start() {
			this.tries = 0;
			Cassowary me = Cassowary.this;
			if (me.nest == null || !this.empty(me.nest) || !me.nest.closerToCenterThan(me.position(), 24.0)) {
				me.nest(BlockPos.betweenClosedStream(me.blockPosition().offset(-8, -2, -8), me.blockPosition().offset(8, 2, 8)).filter(this::empty)
					.map(BlockPos::immutable).min(java.util.Comparator.comparingDouble(p -> p.distSqr(me.blockPosition()))).orElse(me.nest));
			}
		}

		private boolean empty(BlockPos at) {
			BlockState state = Cassowary.this.level().getBlockState(at);
			return state.is(PrimalCassowary.NEST) && !state.getValue(CassowaryNest.EGG);
		}

		@Override
		public void tick() {
			Cassowary me = Cassowary.this;
			ServerLevel level = getServerLevel(me);
			if (me.nest != null && this.empty(me.nest) && this.tries < 100) {
				if (me.nest.closerToCenterThan(me.position(), 1.6)) {
					CassowaryNest.lay(level, me.nest);
					me.laden = false;
				} else if (this.tries++ % 10 == 0) {
					me.getNavigation().moveTo(me.nest.getX() + 0.5, me.nest.getY(), me.nest.getZ() + 0.5, 1.0);
				}
				return;
			}
			BlockPos at = me.blockPosition();
			BlockState there = level.getBlockState(at);
			if ((there.isAir() || there.canBeReplaced()) && there.getFluidState().isEmpty() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP)) {
				level.setBlock(at, PrimalCassowary.EGG.defaultBlockState(), Block.UPDATE_ALL);
				me.playSound(net.minecraft.sounds.SoundEvents.CHICKEN_EGG, 1.0F, 0.6F);
				me.laden = false;
			}
		}
	}

	/** Now and then it goes home, and sits down there or wherever it is. */
	private final class Sit extends Goal {
		private static final double ROAMS = 16.0;
		private int left, path;

		Sit() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
		}

		private boolean away() {
			Cassowary me = Cassowary.this;
			return me.nest != null && !me.nest.closerToCenterThan(me.position(), ROAMS) && me.nest.closerToCenterThan(me.position(), ROAMS * 4.0);
		}

		@Override
		public boolean canUse() {
			Cassowary me = Cassowary.this;
			return !me.isBaby() && me.getTarget() == null && !me.isInWater() && !me.isLeashed() && me.onGround()
				&& me.random.nextInt(reducedTickDelay(this.away() ? 100 : 900)) == 0;
		}

		@Override
		public boolean canContinueToUse() {
			Cassowary me = Cassowary.this;
			return this.left > 0 && me.getTarget() == null && !me.isInWater() && !me.isInLove();
		}

		@Override
		public void start() {
			this.left = 400 + Cassowary.this.random.nextInt(800);
			this.path = 0;
		}

		@Override
		public void stop() {
			Cassowary.this.getNavigation().stop();
			Cassowary.this.act(Act.NONE);
		}

		@Override
		public void tick() {
			Cassowary me = Cassowary.this;
			this.left--;
			if (me.act() == Act.SITTING) {
				return;
			}
			if (me.nest == null || me.nest.closerToCenterThan(me.position(), 1.2) || this.path > 30) {
				me.getNavigation().stop();
				me.act(Act.SITTING);
			} else if (this.path++ % 10 == 0) {
				me.getNavigation().moveTo(me.nest.getX() + 0.5, me.nest.getY(), me.nest.getZ() + 0.5, 1.0);
			}
		}
	}

	// ---- kept ------------------------------------------------------------------------------------------------------------

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putBoolean("sunset", this.sunset());
		output.putBoolean("laden", this.laden);
		output.putLong("rivals_from", this.rivalsFrom);
		output.storeNullable("nest", BlockPos.CODEC, this.nest);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(SUNSET, input.getBooleanOr("sunset", false));
		this.laden = input.getBooleanOr("laden", false);
		this.rivalsFrom = input.getLongOr("rivals_from", 0L);
		this.nest = input.read("nest", BlockPos.CODEC).orElse(null);
	}
}
