package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.wild.WildYear;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A songbird of the blossom lands: an oriole, a flycatcher, a redstart, a long-tailed tit or a white-eye ({@link #KINDS}).
 * <ul>
 * <li><b>What it does.</b> It sits in under or among the leaves of a tree, where it's hard to see, and sings: each kind its own
 * song, heard a good way off, most at dawn and never at night ({@code wild.WildSigns}' chorus). It flits from tree to
 * tree, and is off to another from anyone who comes close without sneaking. It goes quiet when a hunter is about or a
 * storm is coming.</li>
 * <li><b>What comes back.</b> It strips ripe berry bushes and sows new ones where it goes, which feed more birds
 * ({@code wild.WildYear}). With no tree left standing round it, it has nowhere to sing from, and leaves.</li>
 * <li><b>Looked after.</b> One given seed, by hand or scattered on the ground, loses its fear of people for a day and
 * picks the grubs off the crops near it, which grow the better for it. One left alone does no harm.</li>
 * </ul>
 * Its shape, sheets and songs come from {@code tools/feudal_birds.py}.
 */
public class Songbird extends BlossomAnimal {
	/** In flight (the renderer flaps its wings from this pose on). */
	public static final int FLYING = 2;
	/** The kinds, by their sheets' names. */
	public static final List<String> KINDS = List.of("oriole", "flycatcher", "redstart", "tit", "white_eye");
	static final double HEALTH = 4.0;
	/** Who puts it to flight: a player not sneaking this near, a monster this near (blocks); how far off it goes. */
	static final double WARY = 7.0, WARY_MONSTER = 8.0;
	static final int STARTLE_FAR = 14;
	/** A perch is looked for this far across and up or down (blocks), this many places at a time. */
	static final int PERCH_ACROSS = 10, PERCH_UP = 7, PERCH_TRIES = 24;
	/** It moves to another perch about this often (ticks), and looks for berries or a crop this often when it wants one. */
	static final int FLIT_ODDS = 240, FORAGE_EVERY = 300;
	/** Between songs (ticks, about), and how loud: the sound itself carries 48 blocks. */
	static final int SONG_INTERVAL = 260;
	static final float SONG_VOLUME = 1.0F;
	/** Fed by someone for this long (a day); a bush fills it for this long, and it rests this long between crops. */
	static final int SEED_FOR = 24000, BERRIES_FOR = 4800, GRUBS_REST = 1200;
	/** With no perch found for this long (ticks), it leaves. */
	static final int HOMELESS = 20 * 60 * 3;

	private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(Songbird.class, EntityDataSerializers.INT);
	private static final SoundEvent[] SONGS = new SoundEvent[KINDS.size()];
	private static SoundEvent hurt;

	/** Tick counts: when it last found a perch, and until when it wants no more berries or grubs. */
	private int perchedAt, fullUntil, grubsUntil;
	private boolean sitting;

	public Songbird(EntityType<? extends Songbird> type, Level level) {
		super(type, level);
		this.moveControl = new FlyingMoveControl(this, 20, false);
	}

	static void sounds() {
		for (int i = 0; i < SONGS.length; i++) {
			SONGS[i] = sound(KINDS.get(i));
		}
		hurt = sound("hurt");
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id("songbird." + name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.FLYING_SPEED, 0.6).add(Attributes.MOVEMENT_SPEED, 0.2);
	}

	@Override
	protected PathNavigation createNavigation(Level level) {
		FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
		navigation.setCanFloat(true);
		return navigation;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Startle());
		this.goalSelector.addGoal(2, new Seed());
		this.goalSelector.addGoal(3, new Berries());
		this.goalSelector.addGoal(3, new Grubs());
		this.goalSelector.addGoal(4, new Flit());
		this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
	}

	// ---- its kind ---------------------------------------------------------------------------------------------------

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(KIND, 0);
	}

	public String kind() {
		return KINDS.get(Math.floorMod(this.entityData.get(KIND), KINDS.size()));
	}

	void setKind(int kind) {
		this.entityData.set(KIND, kind);
	}

	/** Its sheet. */
	@Override
	public String coat() {
		return this.kind();
	}

	@Override
	protected Component getTypeName() {
		return Component.translatable("entity.jaymoskingdoms.songbird." + this.kind());
	}

	/** Those that come together are of a kind. */
	private static final class Flock extends net.minecraft.world.entity.AgeableMob.AgeableMobGroupData {
		private final int kind;

		private Flock(int kind) {
			super(false);
			this.kind = kind;
		}
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason, @Nullable SpawnGroupData group) {
		Flock flock = group instanceof Flock f ? f : new Flock(level.getRandom().nextInt(KINDS.size()));
		this.setKind(flock.kind);
		return super.finalizeSpawn(level, difficulty, reason, flock);
	}

	// ---- song -------------------------------------------------------------------------------------------------------

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		// (asleep at night)
		return this.level().isDarkOutside() ? null : SONGS[KINDS.indexOf(this.kind())];
	}

	@Override
	public int getAmbientSoundInterval() {
		return SONG_INTERVAL;
	}

	@Override
	protected float getSoundVolume() {
		return SONG_VOLUME;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return hurt;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return hurt;
	}

	// ---- the air ----------------------------------------------------------------------------------------------------

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel level) {
			// (leaves are soft in this pack, and everything sinks through them: a bird holds on where it sits)
			this.sitting = this.getNavigation().isDone() && !this.isInWater() && this.hold(level, this.blockPosition());
			if (this.sitting) {
				this.setNoGravity(true);
				this.setDeltaMovement(Vec3.ZERO);
				return;
			}
			if (this.getNavigation().isDone()) {
				this.setNoGravity(false);
			}
		}
		Vec3 v = this.getDeltaMovement();
		if (!this.onGround() && v.y < 0.0) {
			this.setDeltaMovement(v.multiply(1.0, 0.6, 1.0));
		}
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (!this.onGround() && !this.isInWater() && !this.sitting) {
			this.setLook(FLYING);
		} else if (this.look() == FLYING) {
			this.setLook(STANDING);
		}
		if (this.tickCount - this.perchedAt > HOMELESS && this.tickCount % 100 == 0 && !this.fed() && !this.isPersistenceRequired() && !this.hasCustomName()
			&& com.jaymoskingdoms.OutOfView.unseen(level, this.position())) {
			// (no tree left to sing from)
			this.discard();
		}
	}

	@Override
	public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
		return false;
	}

	@Override
	protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {
	}

	private void fly(BlockPos to, double speed) {
		this.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed);
	}

	/** Somewhere to sit at {@code pos}: an open block on a leaf or a branch. */
	static boolean perch(ServerLevel level, BlockPos pos) {
		BlockState on = level.getBlockState(pos.below());
		return (on.is(BlockTags.LEAVES) || on.is(BlockTags.LOGS)) && level.getBlockState(pos).isAir();
	}

	/** Whether it can hold on at {@code pos}: on a leaf or a branch, or in among the leaves. */
	private boolean hold(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).is(BlockTags.LEAVES) || perch(level, pos) && this.getY() - pos.getY() < 0.3;
	}

	/** Sitting in a tree. */
	boolean sitting() {
		return this.sitting;
	}

	/** Under more leaves, out of sight from above and from far off. */
	static boolean hidden(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos.above()).is(BlockTags.LEAVES) || level.getBlockState(pos.above(2)).is(BlockTags.LEAVES);
	}

	/** A perch near {@code round}, one under the leaves if there is one; null when nothing was found in {@link #PERCH_TRIES} places. */
	@Nullable BlockPos findPerch(ServerLevel level, BlockPos round) {
		RandomSource random = this.getRandom();
		BlockPos open = null;
		for (int i = 0; i < PERCH_TRIES; i++) {
			int x = round.getX() + random.nextInt(PERCH_ACROSS * 2 + 1) - PERCH_ACROSS, z = round.getZ() + random.nextInt(PERCH_ACROSS * 2 + 1) - PERCH_ACROSS;
			if (!com.jaymoskingdoms.Loaded.made(level, x, z)) {
				continue;
			}
			BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, round.getY() + PERCH_UP, z);
			for (int y = 0; y <= PERCH_UP * 2; y++, p.move(0, -1, 0)) {
				if (perch(level, p)) {
					if (hidden(level, p)) {
						return p.immutable();
					}
					open = open == null ? p.immutable() : open;
				}
			}
		}
		return open;
	}

	// ---- food and friends -------------------------------------------------------------------------------------------

	static boolean seed(ItemStack stack) {
		return stack.is(ItemTags.PARROT_FOOD);
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		InteractionResult fed = this.handFeed(player, hand, Songbird::seed, SEED_FOR);
		return fed != InteractionResult.PASS ? fed : super.mobInteract(player, hand);
	}

	/** Whoever it would fly from: nobody while it's fed but monsters; and a player holding out seed or sneaking is let near. */
	private @Nullable LivingEntity threat(ServerLevel level) {
		if (!this.fed()) {
			for (Player p : level.getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(WARY),
				p -> p.isAlive() && !p.isSpectator() && !p.isShiftKeyDown() && !seed(p.getMainHandItem()) && !seed(p.getOffhandItem()))) {
				return p;
			}
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(WARY_MONSTER), e -> e.isAlive() && (e instanceof Enemy || predator(e)))) {
			return e;
		}
		return null;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		boolean done = super.hurtServer(level, source, amount);
		if (done && this.isAlive()) {
			this.flee(level, source.getEntity() != null ? source.getEntity().position() : this.position());
		}
		return done;
	}

	/** Off to a tree away from {@code from}, or just up and away. */
	private void flee(ServerLevel level, Vec3 from) {
		Vec3 away = this.position().subtract(from).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		BlockPos round = BlockPos.containing(this.position().add(away.scale(STARTLE_FAR)).add(0.0, 3.0, 0.0));
		BlockPos perch = this.findPerch(level, round);
		this.fly(perch != null ? perch : round, 1.3);
	}

	private final class Startle extends Goal {
		Startle() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Songbird me = Songbird.this;
			if ((me.tickCount + me.getId()) % 10 != 0 || !(me.level() instanceof ServerLevel level)) {
				return false;
			}
			LivingEntity threat = me.threat(level);
			if (threat != null) {
				me.flee(level, threat.position());
			}
			return threat != null;
		}

		@Override
		public boolean canContinueToUse() {
			return !Songbird.this.getNavigation().isDone();
		}
	}

	/** From one perch to another now and then; straight to one when it's on the ground or has none. */
	private final class Flit extends Goal {
		Flit() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Songbird me = Songbird.this;
			if ((me.tickCount + me.getId()) % 20 != 0 || !(me.level() instanceof ServerLevel level) || !me.getNavigation().isDone()) {
				return false;
			}
			if (me.sitting) {
				me.perchedAt = me.tickCount;
				if (level.isDarkOutside() || me.getRandom().nextInt(FLIT_ODDS / 20) != 0) {
					return false;
				}
			} else if (me.onGround() && me.getRandom().nextInt(4) != 0) {
				return false;
			}
			BlockPos to = me.findPerch(level, me.blockPosition());
			if (to == null) {
				return false;
			}
			me.perchedAt = me.tickCount;
			me.fly(to, 1.0);
			return true;
		}

		@Override
		public boolean canContinueToUse() {
			return !Songbird.this.getNavigation().isDone();
		}
	}

	/** Down to seed scattered on the ground. */
	private final class Seed extends Goal {
		private @Nullable ItemEntity seed;
		private int left;

		Seed() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			Songbird me = Songbird.this;
			if ((me.tickCount + me.getId()) % 20 != 0 || me.fed() || me.level().isDarkOutside()) {
				return false;
			}
			List<ItemEntity> lying = me.level().getEntitiesOfClass(ItemEntity.class, me.getBoundingBox().inflate(12.0, 8.0, 12.0), i -> i.isAlive() && i.onGround() && seed(i.getItem()));
			this.seed = lying.isEmpty() ? null : lying.getFirst();
			return this.seed != null;
		}

		@Override
		public void start() {
			this.left = 200;
		}

		@Override
		public boolean canContinueToUse() {
			return this.seed != null && this.seed.isAlive() && --this.left > 0 && !Songbird.this.fed();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Songbird me = Songbird.this;
			if (this.seed == null || !(me.level() instanceof ServerLevel level)) {
				return;
			}
			if (me.distanceToSqr(this.seed) < 1.5) {
				me.getNavigation().stop();
				ItemStack rest = this.seed.getItem().copy();
				rest.shrink(1);
				if (rest.isEmpty()) {
					this.seed.discard();
				} else {
					this.seed.setItem(rest);
				}
				me.feed(level, SEED_FOR);
				me.headDown(30);
			} else if (this.left % 10 == 0) {
				me.fly(this.seed.blockPosition(), 1.0);
			}
		}
	}

	/** A ripe berry bush, stripped; its seeds go with the bird. */
	private final class Berries extends SeekBlock {
		Berries() {
			super(8, 5, FORAGE_EVERY, 1.0, 1.6);
		}

		@Override
		protected boolean wants() {
			return Songbird.this.tickCount >= Songbird.this.fullUntil && !Songbird.this.level().isDarkOutside()
				&& Songbird.this.level() instanceof ServerLevel level && level.getGameRules().get(GameRules.MOB_GRIEFING);
		}

		@Override
		protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
			return state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) >= 2;
		}

		@Override
		protected void arrive(ServerLevel level, BlockPos pos) {
			level.setBlockAndUpdate(pos, level.getBlockState(pos).setValue(SweetBerryBushBlock.AGE, 1));
			WildYear.ate(Songbird.this, pos);
			Songbird.this.fullUntil = Songbird.this.tickCount + BERRIES_FOR;
			Songbird.this.headDown(30);
		}
	}

	/** A fed bird picks the grubs off a growing crop: it comes on a stage. */
	private final class Grubs extends SeekBlock {
		Grubs() {
			super(8, 5, FORAGE_EVERY, 1.0, 1.6);
		}

		@Override
		protected boolean wants() {
			return Songbird.this.fed() && Songbird.this.tickCount >= Songbird.this.grubsUntil && !Songbird.this.level().isDarkOutside();
		}

		@Override
		protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
			return state.getBlock() instanceof CropBlock crop && !crop.isMaxAge(state);
		}

		@Override
		protected void arrive(ServerLevel level, BlockPos pos) {
			BlockState state = level.getBlockState(pos);
			if (state.getBlock() instanceof CropBlock crop) {
				level.setBlock(pos, crop.getStateForAge(Math.min(crop.getMaxAge(), crop.getAge(state) + 1)), 2);
				level.sendParticles(ParticleTypes.HAPPY_VILLAGER, pos.getX() + 0.5, pos.getY() + 0.4, pos.getZ() + 0.5, 4, 0.25, 0.2, 0.25, 0.0);
			}
			Songbird.this.grubsUntil = Songbird.this.tickCount + GRUBS_REST;
			Songbird.this.headDown(30);
		}
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putString("kind", this.kind());
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.setKind(Math.max(0, KINDS.indexOf(input.getStringOr("kind", KINDS.getFirst()))));
	}
}
