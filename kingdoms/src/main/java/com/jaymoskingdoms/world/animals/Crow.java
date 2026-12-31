package com.jaymoskingdoms.world.animals;

import com.jaymoskingdoms.FarBiomes;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KarmaMarks;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectionContext;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBiomeTags;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.jspecify.annotations.Nullable;

/**
 * The crow of a hanging tree ({@link TreeSites}): a carrion bird in the parrot's frame (the familiar raven's coat, drawn by
 * {@code CrowRenderer}). It follows the three rules of living things:
 * <ul>
 * <li>Sympathy: it perches on the bough over the hanged and now and then flutters down to peck at the remains; its call
 * is the parrot's, pitched low; it is wary, and flies off from any player it doesn't know who comes within
 * {@link #WARY_RANGE} (a hand held out with seeds or meat is no threat: it comes down beside it); it never
 * dances, copies other mobs' voices or takes to anyone.</li>
 * <li>Feedback: it lives off the hanged. When the remains are gone (taken down, buried or burned) it has nothing to
 * stay for: it flies off for good and is gone once out of sight.</li>
 * <li>Stewardship: a player who gives it seeds or meat by hand is known to it from then on (saved with it), is no longer
 * fled from, and once a day, when near its tree, is brought a small trinket and dropped at their feet. Nobody who leaves
 * it alone is punished.</li>
 * </ul>
 * <p>A crow with neither a tree nor a field (one come to a body lying out, {@code wild.HuntWays}) has no perch: it
 * circles high over the body rather than land beside it, scatters from people and monsters that come near, and goes for
 * good once the body is gone, at dusk, or after {@link #CARRION_LIFE}.
 * <p>A wild crow (Andy's picks, 2026-12-18: "spawning naturally"): crows spawn on their own as other animals do, two to
 * four together, in the woods, plains, meadows, taiga, savanna and swamps and on the river banks and beaches beside them
 * ({@link #LANDS}). A wild crow lives there for good: it flits between the treetops and the ground near where it is
 * ({@code Roam}), roosts in a tree at night, and takes off from strangers. A body lying out draws it to circle overhead
 * ({@code wild.HuntWays}), and once the body is gone it goes back to its trees.
 * <p>A crow that shadows a player ({@link KarmaMarks}: blood on their hands, Andy's pick A1) wheels high over them by day,
 * one more for each stage of it, and goes once the blood has ebbed below it, at dusk, in rain, or when they're out of reach.
 * It never lands and never flees them: it is waiting.
 */
public final class Crow extends Parrot {
	// ---- tuning ----
	/** A stranger this near (blocks) puts it to flight; with food in hand, this near. */
	static final double WARY_RANGE = 8.0;
	/** A stranger holding out food this near (blocks) is come down to, and the crow waits this near them. */
	static final double FOOD_RANGE = 16.0, LAND_BESIDE = 2.2;
	/** How often (ticks) a flight is planned again. */
	static final int REPLAN_TICKS = 10;
	/** How far it flies from its perch when put to flight (blocks across, up). */
	static final double FLEE_REACH = 12.0, FLEE_RISE = 6.0;
	/** A friend this near its perch (blocks) is brought a gift (once a day). */
	static final double GIFT_RANGE = 14.0;
	/** How often it pecks at the hanged (1 in this many ticks while it sits), the pecks each time and their spacing (ticks). */
	static final int PECK_ODDS = 400, PECKS = 3, PECK_SPACING = 9;
	/** How often (ticks) it looks for the remains, and how long (ticks) it takes to leave once they're gone. */
	static final int CHECK_TICKS = 40, LEAVE_TICKS = 400;
	/** The longest a field flock's crow keeps flying in to its field (ticks) before it settles wherever it is. */
	static final int LANDING_TICKS = 600;
	/** Out of sight: no player this near (blocks) once it has left for this many ticks. */
	static final double SIGHT_RANGE = 48.0;
	static final int LEAVE_MIN_TICKS = 60;
	/** What it brings a friend, and the chance it's an emerald instead. */
	static final Item[] TRINKETS = {Items.GOLD_NUGGET, Items.IRON_NUGGET, Items.STONE_BUTTON, Items.OAK_BUTTON, Items.STRING, Items.FEATHER};
	static final float EMERALD_CHANCE = 0.12F;
	/** A call is the parrot's, pitched low. */
	static final float PITCH_MIN = 0.55F, PITCH_SPREAD = 0.15F;
	/** Between its calls (ticks; the parrot's is 80). */
	static final int CALL_INTERVAL = 200;

	// ---- tuning: a field flock ({@link FieldCrows}) ----
	/** How far (blocks across, up and down) a flock crow looks for a crop to peck. */
	static final int FIELD_REACH = 8, FIELD_REACH_UP = 3;
	/** 1 in this many ticks a flock crow on the ground sets out to peck, and ticks between its pecks. */
	static final int FIELD_PECK_ODDS = 30, FIELD_PECK_SPACING = 18;
	/** A crow is full after this many pecks and leaves; a flock crow leaves for good after this many ticks in any case. */
	static final int FIELD_FILL = 3, FIELD_LIFE = 9600;
	/** The chance a crow goes for a crop a scarecrow guards, and how many times it turns back from one before it gives up the field. */
	static final float BOLD_CHANCE = 0.12F;
	static final int FIELD_SHY_LIMIT = 3;

	// ---- tuning: a carrion crow (come down to a body lying out) ----
	/**
	 * How far (blocks) it looks for a body to stay for (as far as a battlefield draws birds, HuntWays' reach), how long
	 * (ticks) before it first looks, and how long it stays in any case.
	 */
	static final double CARRION_REACH = 192.0;
	static final int CARRION_SETTLE = 200, CARRION_LIFE = 20 * 60 * 5;
	// ---- tuning: a wild crow ----
	/** Its spawns: the weight (a sheep is 12, a pigeon 4) and how many come together. */
	static final int SPAWN_WEIGHT = 6, SPAWN_MIN = 2, SPAWN_MAX = 4;
	/** A river bank or beach is crow land only with crow land this near it (blocks). */
	public static final int SHORE_LAND = 32;
	/** How far (blocks) it looks for its next treetop or patch of ground, and how long (ticks) it tries to get there. */
	static final int ROAM_REACH = 16, ROAM_TICKS = 200;
	/** 1 in this many ticks a wild crow sitting still sets off somewhere new (in the air, 1 in {@link #ROAM_AIR_ODDS}). */
	static final int ROAM_ODDS = 240, ROAM_AIR_ODDS = 10;
	/** The share of its flits that are to a treetop (at night, all of them). */
	static final float TREE_SHARE = 0.6F;
	/** A body has drawn it within this many ticks: its own roaming waits. */
	static final int DRAWN_TICKS = 40;
	/** Where crows live (Andy's pick: not deserts, open sea, snowy peaks, jungles, caves, the Nether, End or Aether). */
	static final List<TagKey<Biome>> LANDS = List.of(BiomeTags.IS_FOREST, BiomeTags.IS_TAIGA, BiomeTags.IS_SAVANNA,
		ConventionalBiomeTags.IS_PLAINS, ConventionalBiomeTags.IS_SWAMP, ConventionalBiomeTags.IS_FOREST, ConventionalBiomeTags.IS_TAIGA,
		ConventionalBiomeTags.IS_SAVANNA, ConventionalBiomeTags.IS_BIRCH_FOREST, ConventionalBiomeTags.IS_DARK_FOREST);
	/** River banks and beaches: crow land only beside crow land ({@link #SHORE_LAND}). */
	static final List<TagKey<Biome>> SHORES = List.of(BiomeTags.IS_RIVER, BiomeTags.IS_BEACH);
	/** Never crow land, whatever else it is tagged. */
	static final List<TagKey<Biome>> NOT_LANDS = List.of(BiomeTags.IS_JUNGLE, BiomeTags.IS_OCEAN, BiomeTags.IS_DEEP_OCEAN, BiomeTags.IS_BADLANDS,
		ConventionalBiomeTags.IS_DESERT, ConventionalBiomeTags.IS_JUNGLE, ConventionalBiomeTags.IS_MOUNTAIN_PEAK, ConventionalBiomeTags.IS_CAVE);
	/** Jaymo's Kitchen's body lying out. */
	private static final Identifier CORPSE = Identifier.fromNamespaceAndPath("jaymoskitchen", "corpse");

	private static final Codec<Map<String, Long>> FRIENDS = Codec.unboundedMap(Codec.STRING, Codec.LONG);
	public static EntityType<Crow> TYPE;

	/** The remains it lives off (the skull), where it sits, and the players it knows (id to the day it last brought them something). */
	private @Nullable BlockPos hanged, perch;
	private final Map<UUID, Long> friends = new HashMap<>();
	private boolean leaving;
	private int leftTicks;
	/** Spawned in the wild (or summoned): it lives in the land for good. */
	private boolean wild;
	/** When a body last drew it to circle (tick count): its own roaming waits meanwhile. */
	private int drawnAt = -1000;
	/** One of a day's flock on open farmland ({@link FieldCrows}), not a hanging tree's: its pecks, how often it turned back from a guarded crop, its age. */
	private boolean field;
	private int fed, shy, fieldAge;
	/** Set while the parrot's own step runs (it would copy a mob's voice), so nothing is said in it. */
	private boolean mute;
	/** The player it shadows (KarmaMarks), and the stage of blood it came for. Not saved: reloaded, it's a carrion crow with nothing to stay for. */
	private @Nullable UUID shadowing;
	private int shadowStage;
	private float nextFlap = 1.0F;
	private int replan;
	/** Where a field flock's crow is flying down to from out of view (FieldCrows), till it gets there. Not saved. */
	private @Nullable Vec3 landing;
	private int landingTicks;

	public Crow(EntityType<? extends Crow> type, Level level) {
		super(type, level);
	}

	public static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("crow"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.of(Crow::new, MobCategory.CREATURE).sized(0.5F, 0.9F).clientTrackingRange(8).build(key));
		FabricDefaultAttributeRegistry.register(TYPE, Parrot.createAttributes());
		SpawnPlacements.register(TYPE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING, Crow::checkSpawn);
		Predicate<BiomeSelectionContext> lands = context -> {
			for (TagKey<Biome> not : NOT_LANDS) {
				if (context.hasTag(not)) {
					return false;
				}
			}
			for (TagKey<Biome> tag : LANDS) {
				if (context.hasTag(tag)) {
					return true;
				}
			}
			for (TagKey<Biome> tag : SHORES) {
				if (context.hasTag(tag)) {
					return true;
				}
			}
			return context.getBiomeKey().equals(Biomes.MEADOW);
		};
		BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld().and(lands), MobCategory.CREATURE, TYPE, SPAWN_WEIGHT, SPAWN_MIN, SPAWN_MAX);
	}

	/** Crow land: one of {@link #LANDS} (or the meadow), never one of {@link #NOT_LANDS}. */
	static boolean crowLand(Holder<Biome> biome) {
		for (TagKey<Biome> not : NOT_LANDS) {
			if (biome.is(not)) {
				return false;
			}
		}
		if (biome.is(Biomes.MEADOW)) {
			return true;
		}
		for (TagKey<Biome> tag : LANDS) {
			if (biome.is(tag)) {
				return true;
			}
		}
		return false;
	}

	private static boolean shore(Holder<Biome> biome) {
		for (TagKey<Biome> tag : SHORES) {
			if (biome.is(tag)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Where a wild crow may spawn: under the open sky in daylight, on grass, leaves or logs (the parrot's ground), and on a
	 * river bank or beach (sand or gravel too) only with crow land within {@link #SHORE_LAND}, not beside a desert.
	 */
	public static boolean checkSpawn(EntityType<Crow> type, LevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (!level.canSeeSky(pos) || level.getRawBrightness(pos, 0) <= 8) {
			return false;
		}
		BlockState below = level.getBlockState(pos.below());
		Holder<Biome> biome = level.getBiome(pos);
		if (!shore(biome) || crowLand(biome)) {
			return below.is(BlockTags.PARROTS_SPAWNABLE_ON);
		}
		if (!below.is(BlockTags.PARROTS_SPAWNABLE_ON) && !below.is(BlockTags.SAND) && !below.is(Blocks.GRAVEL)) {
			return false;
		}
		// (FarBiomes: as a chunk is made its spawns are rolled too, and these points are past the chunks it may read)
		for (int i = 0; i < 8; i++) {
			double a = i * Math.PI / 4.0;
			if (crowLand(FarBiomes.at(level, pos.offset((int) Math.round(Math.cos(a) * SHORE_LAND), 0, (int) Math.round(Math.sin(a) * SHORE_LAND))))) {
				return true;
			}
		}
		return false;
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
			@Nullable SpawnGroupData data) {
		if (reason == EntitySpawnReason.NATURAL || reason == EntitySpawnReason.CHUNK_GENERATION || reason == EntitySpawnReason.SPAWNER
			|| reason == EntitySpawnReason.SPAWN_ITEM_USE || reason == EntitySpawnReason.COMMAND) {
			this.wild = true;
		}
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	/** A wild crow: it lives in the land for good, and goes back to it after a body. */
	public boolean isWild() {
		return this.wild;
	}

	/** A body draws it to circle now (HuntWays): its own roaming waits a moment. */
	public void drawn() {
		this.drawnAt = this.tickCount;
	}

	private boolean drawnNow() {
		return this.tickCount - this.drawnAt < DRAWN_TICKS;
	}

	/** A crow on {@code perch}, living off the remains at {@code hanged}. */
	public void settle(BlockPos hanged, BlockPos perch) {
		this.hanged = hanged;
		this.perch = perch;
		this.setPersistenceRequired();
	}

	/** One of a flock that has come down to the fields for the day: it has no tree, and goes at dusk or when it has had enough. */
	void joinFlock() {
		this.field = true;
	}

	/** On the wing from out of view, it flies down to {@code to} first (FieldCrows). */
	void comeDown(Vec3 to) {
		this.landing = to;
		this.landingTicks = 0;
	}

	boolean isFlock() {
		return this.field;
	}

	/** Come down to a body lying out: no tree and no field, so no perch to keep to (and not one that lives here). */
	private boolean carrion() {
		return this.hanged == null && !this.field && this.shadowing == null && !this.wild;
	}

	/** Shadows {@code player} for their blood (KarmaMarks): the {@code stage}th crow over them. */
	public void shadow(Player player, int stage) {
		this.shadowing = player.getUUID();
		this.shadowStage = stage;
	}

	/** The player it shadows, or null. */
	@Nullable public UUID shadowing() {
		return this.leaving ? null : this.shadowing;
	}

	/** The stage of blood it came for. */
	public int shadowStage() {
		return this.shadowStage;
	}

	/** Flying off for good (the hunt's circling lets it go). */
	public boolean isLeaving() {
		return this.leaving;
	}

	/** Minding its own business, not the hunt's: a tree's crow (it keeps its bough) or one flying off for good. */
	public boolean ownCourse() {
		return this.leaving || this.hanged != null || this.shadowing != null;
	}

	/** Someone near holds out seeds or meat: it comes down to them rather than circle. */
	public boolean tempted() {
		return this.baiter() != null;
	}

	/** {@code player} is someone it flies from: not a friend, and not holding out food. */
	public boolean shuns(Player player) {
		return this.strange(player);
	}

	/** A body lying out within {@link #CARRION_REACH}: something for a carrion crow to stay for. */
	private boolean bodyNear(ServerLevel level) {
		EntityType<?> corpse = BuiltInRegistries.ENTITY_TYPE.getOptional(CORPSE).orElse(null);
		return corpse != null && !level.getEntities(corpse, this.getBoundingBox().inflate(CARRION_REACH), Entity::isAlive).isEmpty();
	}

	// ---- goals ----

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, new Leave());
		this.goalSelector.addGoal(2, new Flee());
		this.goalSelector.addGoal(2, new Shadow());
		this.goalSelector.addGoal(3, new FlyIn());
		this.goalSelector.addGoal(3, new ComeForFood());
		this.goalSelector.addGoal(4, new Bring());
		this.goalSelector.addGoal(5, new Peck());
		this.goalSelector.addGoal(5, new PeckCrops());
		this.goalSelector.addGoal(6, new ReturnToPerch());
		this.goalSelector.addGoal(6, new Roam());
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
	}

	private static boolean offering(ItemStack stack) {
		return stack.is(ItemTags.PARROT_FOOD) || stack.is(ItemTags.MEAT);
	}

	private static boolean offers(Player player) {
		return offering(player.getMainHandItem()) || offering(player.getOffhandItem());
	}

	/** {@code player} is someone it would fly from: not a friend, and not holding out food. */
	private boolean strange(Player player) {
		return !player.isSpectator() && player.isAlive() && !this.friends.containsKey(player.getUUID()) && !offers(player);
	}

	private boolean wary(Player player) {
		return this.strange(player) && this.distanceTo(player) < WARY_RANGE;
	}

	/** A stranger within {@link #WARY_RANGE} of its perch: it keeps off the perch till they go. */
	private boolean strangerAtPerch() {
		Vec3 home = this.perchSpot();
		for (Player player : this.level().getEntitiesOfClass(Player.class, new AABB(home, home).inflate(WARY_RANGE))) {
			if (this.strange(player) && player.position().distanceTo(home) < WARY_RANGE) {
				return true;
			}
		}
		return false;
	}

	private @Nullable Player stranger() {
		if (this.shadowing != null) {
			// (high over the one it waits on, it fears nobody)
			return null;
		}
		for (Player player : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(WARY_RANGE))) {
			if (this.wary(player)) {
				return player;
			}
		}
		return null;
	}

	/** A stranger near holding out food (it isn't a friend yet): who it comes down to. */
	private @Nullable Player baiter() {
		for (Player player : this.level().getEntitiesOfClass(Player.class, this.getBoundingBox().inflate(FOOD_RANGE))) {
			if (!player.isSpectator() && player.isAlive() && offers(player) && !this.friends.containsKey(player.getUUID())) {
				return player;
			}
		}
		return null;
	}

	/** The middle of the spot it sits on. */
	private Vec3 perchSpot() {
		BlockPos at = this.perch != null ? this.perch : this.blockPosition();
		return Vec3.atBottomCenterOf(at);
	}

	private boolean atPerch() {
		Vec3 at = this.perchSpot();
		return Math.abs(this.getX() - at.x) < 0.6 && Math.abs(this.getZ() - at.z) < 0.6 && Math.abs(this.getY() - at.y) < 1.0;
	}

	private boolean remains() {
		return this.hanged == null || this.level().getBlockState(this.hanged).is(Blocks.SKELETON_SKULL);
	}

	/** The air beside the remains it pecks from, or null. */
	private @Nullable Vec3 peckSpot() {
		if (this.hanged == null) {
			return null;
		}
		for (Direction d : new Direction[] {Direction.EAST, Direction.WEST, Direction.NORTH, Direction.SOUTH}) {
			BlockPos beside = this.hanged.relative(d);
			if (this.level().getBlockState(beside).isAir() && this.level().getBlockState(beside.above()).isAir()) {
				return Vec3.atBottomCenterOf(beside);
			}
		}
		return null;
	}

	/** Flies to {@code to} by the air's paths (round the bough, not through it), straight if there's no path; re-planned every few ticks. */
	private void flyTo(Vec3 to, double speed) {
		if (--this.replan <= 0 || this.getNavigation().isDone()) {
			this.replan = REPLAN_TICKS;
			if (!this.getNavigation().moveTo(to.x, to.y, to.z, speed)) {
				this.getMoveControl().setWantedPosition(to.x, to.y, to.z, speed);
			}
		}
	}

	/** Flying off for good, once the remains are gone. */
	private final class Leave extends Goal {
		private Vec3 away = Vec3.ZERO;

		Leave() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return Crow.this.leaving;
		}

		@Override
		public void start() {
			double angle = Crow.this.getRandom().nextDouble() * Math.PI * 2.0;
			this.away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			// (no path left over from before pulls it back)
			Crow.this.getNavigation().stop();
			Vec3 to = Crow.this.position().add(this.away.scale(20.0)).add(0.0, 8.0, 0.0);
			Crow.this.getMoveControl().setWantedPosition(to.x, to.y, to.z, 1.3);
		}
	}

	/**
	 * A field flock's crow coming in from out of view: on the wing all the way down to the field, by the air's paths, the
	 * last blocks straight in (a stranger near puts it to flight first, and it comes on after). Given up after
	 * {@link #LANDING_TICKS}, on the ground near its spot, or once it's leaving.
	 */
	private final class FlyIn extends Goal {
		FlyIn() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return Crow.this.landing != null && !Crow.this.leaving;
		}

		@Override
		public boolean canContinueToUse() {
			return this.canUse();
		}

		@Override
		public void start() {
			Crow.this.replan = 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Vec3 to = Crow.this.landing;
			if (to == null) {
				return;
			}
			double d = Crow.this.position().distanceToSqr(to);
			if (d < 1.0 || ++Crow.this.landingTicks > LANDING_TICKS || Crow.this.onGround() && d < 16.0) {
				Crow.this.landing = null;
				return;
			}
			if (d > 6.0) {
				Crow.this.flyTo(to, 1.1);
			} else {
				Crow.this.getMoveControl().setWantedPosition(to.x, to.y, to.z, 0.8);
			}
		}

		@Override
		public void stop() {
			Crow.this.getNavigation().stop();
		}
	}

	/** Away from a stranger: up and round the tree. */
	private final class Flee extends Goal {
		private int wait;

		Flee() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (Crow.this.leaving || --this.wait > 0) {
				return false;
			}
			this.wait = 5;
			return Crow.this.stranger() != null;
		}

		@Override
		public boolean canContinueToUse() {
			// (on till the stranger is away from its tree too, not only from the bird: else it flutters home into them)
			return !Crow.this.leaving && (Crow.this.stranger() != null || Crow.this.strangerAtPerch());
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Player p = Crow.this.stranger();
			if (p == null) {
				return;
			}
			Vec3 home = Crow.this.perchSpot();
			Vec3 dir = home.subtract(p.position()).multiply(1.0, 0.0, 1.0);
			dir = dir.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : dir.normalize();
			Crow.this.flyTo(home.add(dir.scale(FLEE_REACH)).add(0.0, FLEE_RISE, 0.0), 1.2);
		}
	}

	/** Down to a stranger who holds out seeds or meat, and waits beside them: a hand to take it from. */
	private final class ComeForFood extends Goal {
		private @Nullable Player to;
		private int wait;

		ComeForFood() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (Crow.this.leaving || --this.wait > 0) {
				return false;
			}
			this.wait = 10;
			this.to = Crow.this.baiter();
			return this.to != null;
		}

		@Override
		public boolean canContinueToUse() {
			Player p = this.to;
			return !Crow.this.leaving && p != null && p.isAlive() && offers(p) && !Crow.this.friends.containsKey(p.getUUID())
				&& Crow.this.distanceTo(p) < FOOD_RANGE * 1.5;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Player p = this.to;
			if (p == null) {
				return;
			}
			Crow.this.getLookControl().setLookAt(p);
			if (Crow.this.distanceTo(p) > LAND_BESIDE) {
				Crow.this.flyTo(p.position(), 1.0);
			} else {
				Crow.this.getNavigation().stop();
			}
		}

		@Override
		public void stop() {
			this.to = null;
		}
	}

	/** To a friend near its tree who hasn't had anything today: a trinket at their feet. */
	private final class Bring extends Goal {
		private @Nullable Player to;
		private boolean given;
		private int wait;

		Bring() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		private long today() {
			return Math.floorDiv(Crow.this.level().getOverworldClockTime(), 24000L);
		}

		@Override
		public boolean canUse() {
			if (Crow.this.leaving || --this.wait > 0 || Crow.this.friends.isEmpty()) {
				return false;
			}
			this.wait = 20;
			Vec3 home = Crow.this.perchSpot();
			long today = this.today();
			for (Player player : Crow.this.level().getEntitiesOfClass(Player.class, Crow.this.getBoundingBox().inflate(GIFT_RANGE * 2.0))) {
				Long last = Crow.this.friends.get(player.getUUID());
				if (last != null && last < today && !player.isSpectator() && player.isAlive() && player.position().distanceTo(home) <= GIFT_RANGE) {
					this.to = player;
					this.given = false;
					return true;
				}
			}
			return false;
		}

		@Override
		public boolean canContinueToUse() {
			return !this.given && !Crow.this.leaving && this.to != null && this.to.isAlive() && Crow.this.distanceTo(this.to) < GIFT_RANGE * 2.0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Player p = this.to;
			if (p == null) {
				return;
			}
			Crow.this.getLookControl().setLookAt(p);
			Crow.this.flyTo(new Vec3(p.getX(), p.getY() + 1.6, p.getZ()), 1.1);
			if (Crow.this.distanceTo(p) < 2.6 && Crow.this.level() instanceof ServerLevel level) {
				Crow.this.bring(level, p);
				Crow.this.friends.put(p.getUUID(), this.today());
				this.given = true;
			}
		}

		@Override
		public void stop() {
			this.to = null;
		}
	}

	/** Now and then, down to the air beside the remains for a few pecks. */
	private final class Peck extends Goal {
		private int pecked, age;

		Peck() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return !Crow.this.leaving && Crow.this.hanged != null && Crow.this.onGround() && Crow.this.getRandom().nextInt(PECK_ODDS) == 0
				&& Crow.this.remains() && Crow.this.peckSpot() != null && Crow.this.stranger() == null;
		}

		@Override
		public boolean canContinueToUse() {
			return !Crow.this.leaving && this.pecked < PECKS && this.age < 200 && Crow.this.remains() && Crow.this.stranger() == null;
		}

		@Override
		public void start() {
			this.pecked = 0;
			this.age = 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			BlockPos skull = Crow.this.hanged;
			Vec3 to = Crow.this.peckSpot();
			if (skull == null || to == null) {
				this.age = Integer.MAX_VALUE / 2;
				return;
			}
			this.age++;
			Vec3 mouth = new Vec3(to.x, to.y + 0.6, to.z);
			if (Crow.this.position().distanceToSqr(mouth) > 1.5) {
				Crow.this.flyTo(mouth, 1.0);
			} else {
				Crow.this.getNavigation().stop();
				Crow.this.getLookControl().setLookAt(skull.getX() + 0.5, skull.getY() + 0.5, skull.getZ() + 0.5);
				if (this.age % PECK_SPACING == 0) {
					this.pecked++;
					Crow.this.level().playSound(null, skull, SoundEvents.BONE_BLOCK_HIT, Crow.this.getSoundSource(), 0.7F, 1.6F + Crow.this.getRandom().nextFloat() * 0.3F);
				}
			}
		}
	}

	/**
	 * A flock crow on open farmland by day: down beside a crop that has begun to grow and pecks it back a stage. A crop a
	 * scarecrow guards is let alone (but for the odd bold bird), and a crow that keeps finding the scarecrow's fields turns
	 * its flock elsewhere; a crow that has pecked its fill is gone.
	 */
	private final class PeckCrops extends Goal {
		private @Nullable BlockPos crop;
		private int age;

		PeckCrops() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (!Crow.this.field || Crow.this.leaving || Crow.this.getRandom().nextInt(FIELD_PECK_ODDS) != 0 || Crow.this.stranger() != null) {
				return false;
			}
			this.crop = Crow.this.pickCrop();
			return this.crop != null;
		}

		@Override
		public boolean canContinueToUse() {
			BlockPos at = this.crop;
			return at != null && !Crow.this.leaving && this.age < 400 && Crow.this.stranger() == null
				&& Crow.this.level().getBlockState(at).getBlock() instanceof CropBlock block && block.getAge(Crow.this.level().getBlockState(at)) > 0;
		}

		@Override
		public void start() {
			this.age = 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			BlockPos at = this.crop;
			if (at == null || !(Crow.this.level() instanceof ServerLevel level)) {
				return;
			}
			this.age++;
			Vec3 spot = new Vec3(at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5);
			if (Crow.this.position().distanceToSqr(spot) > 1.8) {
				Crow.this.flyTo(spot, 1.0);
				return;
			}
			Crow.this.getNavigation().stop();
			Crow.this.getLookControl().setLookAt(spot.x, spot.y, spot.z);
			if (this.age % FIELD_PECK_SPACING == 0) {
				BlockState state = level.getBlockState(at);
				if (state.getBlock() instanceof CropBlock block && block.getAge(state) > 0) {
					level.setBlock(at, block.getStateForAge(block.getAge(state) - 1), 3);
					level.playSound(null, at, SoundEvents.CROP_BREAK, Crow.this.getSoundSource(), 0.5F, 1.5F);
				}
				if (++Crow.this.fed >= FIELD_FILL) {
					Crow.this.leave();
				}
			}
		}

		@Override
		public void stop() {
			this.crop = null;
		}
	}

	/** Starts flying off for good. */
	private void leave() {
		this.leaving = true;
		this.leftTicks = 0;
	}

	/** A crop near it that has begun to grow and lies open to the sky, or null; a guarded one is left (but for a bold bird). */
	private @Nullable BlockPos pickCrop() {
		BlockPos here = this.blockPosition();
		List<BlockPos> found = new ArrayList<>();
		for (BlockPos at : BlockPos.betweenClosed(here.offset(-FIELD_REACH, -FIELD_REACH_UP, -FIELD_REACH), here.offset(FIELD_REACH, FIELD_REACH_UP, FIELD_REACH))) {
			BlockState state = this.level().getBlockState(at);
			if (state.getBlock() instanceof CropBlock block && block.getAge(state) > 0 && this.level().canSeeSky(at)) {
				found.add(at.immutable());
			}
		}
		if (found.isEmpty()) {
			return null;
		}
		BlockPos pick = found.get(this.getRandom().nextInt(found.size()));
		if (KitchenCompat.guardedFromCrows(this.level(), pick) && this.getRandom().nextFloat() >= BOLD_CHANCE) {
			if (++this.shy >= FIELD_SHY_LIMIT) {
				this.leave();
			}
			return null;
		}
		return pick;
	}

	/** High over the player it shadows, wheeling round them as carrion birds wheel over a body (HuntWays' circling). */
	private final class Shadow extends Goal {
		Shadow() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return Crow.this.shadowed() != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.canUse();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Player p = Crow.this.shadowed();
			if (p == null) {
				return;
			}
			int id = Crow.this.getId();
			double r = KarmaMarks.CROW_RADIUS + Math.floorMod(id, 3);
			double h = KarmaMarks.CROW_HIGH + Math.floorMod(id, 4) * 1.5;
			double a = Math.atan2(Crow.this.getZ() - p.getZ(), Crow.this.getX() - p.getX()) + KarmaMarks.CROW_LEAD;
			Crow.this.flyTo(p.position().add(Math.cos(a) * r, h, Math.sin(a) * r), 1.1);
		}
	}

	/** The player it shadows, if they're in this level. */
	private @Nullable Player shadowed() {
		UUID id = this.shadowing();
		return id == null ? null : this.level().getPlayerByUUID(id);
	}

	/** Home to its perch when nothing else is asked of it. */
	private final class ReturnToPerch extends Goal {
		ReturnToPerch() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return !Crow.this.leaving && Crow.this.perch != null && !Crow.this.atPerch() && !Crow.this.strangerAtPerch();
		}

		@Override
		public boolean canContinueToUse() {
			return this.canUse();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Vec3 at = Crow.this.perchSpot();
			if (Crow.this.position().distanceToSqr(at) > 6.0) {
				Crow.this.flyTo(at, 1.0);
			} else {
				// (the last blocks straight in, onto the middle of the bough)
				Crow.this.getMoveControl().setWantedPosition(at.x, at.y, at.z, 1.0);
			}
		}
	}

	/**
	 * A wild crow about its own business: now and then it flits to a treetop or a patch of open ground near it (to a tree
	 * only at night, to roost), and sits there.
	 */
	private final class Roam extends Goal {
		private @Nullable Vec3 to;
		private int ticks;

		Roam() {
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			if (!Crow.this.wild || Crow.this.leaving || Crow.this.drawnNow()
				|| Crow.this.getRandom().nextInt(Crow.this.onGround() ? ROAM_ODDS : ROAM_AIR_ODDS) != 0) {
				return false;
			}
			this.to = Crow.this.roamSpot();
			return this.to != null;
		}

		@Override
		public boolean canContinueToUse() {
			Vec3 at = this.to;
			return at != null && !Crow.this.leaving && !Crow.this.drawnNow() && this.ticks < ROAM_TICKS
				&& Crow.this.position().distanceToSqr(at) > 0.36;
		}

		@Override
		public void start() {
			this.ticks = 0;
			Crow.this.replan = 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			Vec3 at = this.to;
			if (at == null) {
				return;
			}
			this.ticks++;
			if (Crow.this.position().distanceToSqr(at) > 6.0) {
				Crow.this.flyTo(at, 1.0);
			} else {
				// (the last blocks straight in, onto the bough or the ground)
				Crow.this.getMoveControl().setWantedPosition(at.x, at.y, at.z, 0.8);
			}
		}

		@Override
		public void stop() {
			this.to = null;
			Crow.this.getNavigation().stop();
		}
	}

	/** The top of a tree near it, or a patch of open ground (by day, now and then); null if none turned up. */
	private @Nullable Vec3 roamSpot() {
		Level level = this.level();
		boolean night = level instanceof ServerLevel server && !FieldCrows.daylight(server);
		boolean tree = night || this.getRandom().nextFloat() < TREE_SHARE;
		for (int i = 0; i < 10; i++) {
			int x = Mth.floor(this.getX()) + this.getRandom().nextInt(ROAM_REACH * 2 + 1) - ROAM_REACH;
			int z = Mth.floor(this.getZ()) + this.getRandom().nextInt(ROAM_REACH * 2 + 1) - ROAM_REACH;
			if (!Loaded.made(level, x, z)) {
				continue;
			}
			int y = level.getHeight(tree ? Heightmap.Types.MOTION_BLOCKING : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			BlockPos on = new BlockPos(x, y - 1, z);
			BlockState state = level.getBlockState(on);
			if (!state.getFluidState().isEmpty() || !level.getBlockState(on.above()).isAir()) {
				continue;
			}
			if (tree ? state.is(BlockTags.LEAVES) : state.isFaceSturdy(level, on, Direction.UP)) {
				return new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		return null;
	}

	// ---- the step ----

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		// (only a tree's crow keeps a perch: a carrion crow's spot in the air was where it was let into the world, and
		// holding it there left it flapping in place in the sky)
		if (this.perch == null && this.hanged != null) {
			this.perch = this.blockPosition();
		}
		if (this.field && !this.leaving && (++this.fieldAge > FIELD_LIFE || !FieldCrows.daylight(level))) {
			this.leave();
		}
		if (this.carrion() && !this.leaving && (++this.fieldAge > CARRION_LIFE || !FieldCrows.daylight(level)
			|| this.fieldAge > CARRION_SETTLE && this.tickCount % CHECK_TICKS == 0 && !this.bodyNear(level))) {
			this.leave();
		}
		if (this.shadowing != null && !this.leaving && this.tickCount % CHECK_TICKS == 0 && !KarmaMarks.keeps(level, this)) {
			this.leave();
		}
		if (this.leaving) {
			this.leftTicks++;
			if (this.leftTicks > LEAVE_TICKS || this.leftTicks > LEAVE_MIN_TICKS && !level.hasNearbyAlivePlayer(this.getX(), this.getY(), this.getZ(), SIGHT_RANGE)) {
				this.discard();
			}
			return;
		}
		if (this.tickCount % CHECK_TICKS == 0 && this.hanged != null && Loaded.made(level, this.hanged) && !this.remains()) {
			// (nothing left to live off: it goes, and doesn't come back)
			this.leaving = true;
			this.leftTicks = 0;
		}
	}

	/** A hand held out with seeds or meat: a new friend. */
	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		if (this.leaving || !offering(held) || this.friends.containsKey(player.getUUID())) {
			return InteractionResult.PASS;
		}
		if (this.level() instanceof ServerLevel level) {
			if (!player.isCreative()) {
				held.shrink(1);
			}
			this.friends.put(player.getUUID(), -1L);
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PARROT_EAT, this.getSoundSource(), 0.8F, 0.7F);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + 0.7, this.getZ(), 6, 0.3, 0.3, 0.3, 0.0);
		}
		return InteractionResult.SUCCESS;
	}

	/** What a friend is given, dropped at their feet. */
	private void bring(ServerLevel level, Player to) {
		Item item = level.getRandom().nextFloat() < EMERALD_CHANCE ? Items.EMERALD : TRINKETS[level.getRandom().nextInt(TRINKETS.length)];
		level.addFreshEntity(new ItemEntity(level, to.getX(), to.getY() + 0.3, to.getZ(), new ItemStack(item)));
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PARROT_AMBIENT, this.getSoundSource(), 0.8F, PITCH_MIN);
	}

	// ---- voice: the parrot's, pitched low, and never another mob's ----

	@Override
	public void aiStep() {
		// (the parrot's own step now and then copies a nearby mob's voice; nothing is said while it runs)
		this.mute = true;
		try {
			super.aiStep();
		} finally {
			this.mute = false;
		}
	}

	@Override
	public boolean isSilent() {
		return this.mute || super.isSilent();
	}

	private void say(SoundEvent sound, float volume, float pitch) {
		this.level().playSound(null, this.getX(), this.getY(), this.getZ(), sound, this.getSoundSource(), volume, pitch);
	}

	@Override
	protected boolean isFlapping() {
		return this.flyDist > this.nextFlap;
	}

	@Override
	protected void onFlap() {
		this.say(SoundEvents.PARROT_FLY, 0.15F, 0.7F);
		this.nextFlap = this.flyDist + this.flapSpeed / 2.0F;
	}

	@Override
	protected void playStepSound(BlockPos pos, BlockState state) {
		this.say(SoundEvents.PARROT_STEP, 0.15F, 0.8F);
	}

	@Override
	public @Nullable SoundEvent getAmbientSound() {
		return SoundEvents.PARROT_AMBIENT;
	}

	@Override
	public int getAmbientSoundInterval() {
		return CALL_INTERVAL;
	}

	@Override
	public float getVoicePitch() {
		return PITCH_MIN + this.random.nextFloat() * PITCH_SPREAD;
	}

	@Override
	public void setRecordPlayingNearby(BlockPos jukebox, boolean playing) {
		// (it doesn't dance)
	}

	// ---- not anyone's pet ----

	@Override
	public boolean canSitOnShoulder() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	// ---- saving ----

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.storeNullable("Hanged", BlockPos.CODEC, this.hanged);
		output.storeNullable("Perch", BlockPos.CODEC, this.perch);
		Map<String, Long> known = new HashMap<>();
		this.friends.forEach((id, day) -> known.put(id.toString(), day));
		output.store("Friends", FRIENDS, known);
		output.putBoolean("Leaving", this.leaving);
		output.putBoolean("Field", this.field);
		output.putBoolean("Wild", this.wild);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.hanged = input.read("Hanged", BlockPos.CODEC).orElse(null);
		// (a perch saved for a crow with no tree is a spot in the air: let go of it)
		this.perch = this.hanged == null ? null : input.read("Perch", BlockPos.CODEC).orElse(null);
		this.friends.clear();
		input.read("Friends", FRIENDS).orElse(Map.of()).forEach((id, day) -> {
			try {
				this.friends.put(UUID.fromString(id), day);
			} catch (IllegalArgumentException e) {
				// (a mangled id is just not remembered)
			}
		});
		this.leaving = input.getBooleanOr("Leaving", false);
		this.field = input.getBooleanOr("Field", false);
		this.wild = input.getBooleanOr("Wild", false);
	}
}
