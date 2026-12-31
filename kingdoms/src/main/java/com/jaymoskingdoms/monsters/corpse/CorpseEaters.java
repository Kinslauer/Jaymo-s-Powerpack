package com.jaymoskingdoms.monsters.corpse;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.beasts.Beasts;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road 3: the corpse-eaters (Kingdoms' plan rows B1, B5, B6, B7, F1 and F2; the plan is Picklists/HuntersRoad-Plan.md
 * in the live vault), each a GeckoLib mob or a block on our own models (kingdoms/art/, #2331):
 * <ul>
 * <li>grave-gnawers and their spined pack leader ({@link GraveGnawer}): packs out at night, drawn to the dead left lying
 * ({@link #tick}: a pack comes where bodies lie unburied), eating them a limb at a time (Kitchen's scavengers, by tag); a badly
 * hurt one knits back together unless it is finished, burning or dusted with the stopper;</li>
 * <li>the bloated dead and the spined bloated dead ({@link BloatedDead}): they swell (a red glint) and slam, and burst when
 * they die in gore that hurts and sickens; the spined throw out spines that cut;</li>
 * <li>the grave-brute ({@link GraveBrute}): a deep-cave miniboss with a band of bloated dead, whose charge (a red glint)
 * breaks stone; it has a boss bar and counts as a great foe for the world tiers (never the knowledge ladder);</li>
 * <li>bone-burrowers and the heavy ones ({@link BoneBurrower}): cave corpse-eaters that dig under and leap out (gold glint);
 * the heavy one's bite gives grave rot ({@link #GRAVE_ROT}: the stomach eats everything, wounds mend slowly);</li>
 * <li>corpse nests ({@link CorpseNestBlock}): they grow where the dead were left for days, and by the gibbets; they breed
 * gnawers or burrowers, and only a blast or a well-enchanted shovel breaks one;</li>
 * <li>old bones ({@link OldBonesBlock}): a slumped skeleton or a kneeling fallen warrior in the caves, now and then with his
 * blade still on him ({@link OldBonesFeature}).</li>
 * </ul>
 * The villages' side (the word passed when a body is found, the hurry to bury the dead before dark) is
 * {@link com.jaymoskingdoms.world.hunters.DeadWord}. Kinds are in data/jaymoskingdoms/tags/entity_type/kind/ (gnawers and burrowers are
 * corpse-eaters; the bloated dead and the brute are the dead), so silver, the oils and the bestiary know them. Nothing here
 * copies The Conjunction of the Spheres: the code, names and art are our own.
 */
public final class CorpseEaters {
	public static EntityType<GraveGnawer> GRAVE_GNAWER;
	public static EntityType<GraveGnawer> GRAVE_GNAWER_LEADER;
	public static EntityType<BloatedDead> BLOATED_DEAD;
	public static EntityType<BloatedDead> BLOATED_DEAD_SPINED;
	public static EntityType<GraveBrute> GRAVE_BRUTE;
	public static EntityType<BoneBurrower> BONE_BURROWER;
	public static EntityType<BoneBurrower> BONE_BURROWER_HEAVY;
	public static Block CORPSE_NEST;
	public static Block OLD_SKELETON;
	public static Block FALLEN_WARRIOR;
	public static Item CORPSE_NEST_ITEM, OLD_SKELETON_ITEM, FALLEN_WARRIOR_ITEM;
	/** Grave rot, from a heavy bone-burrower's bite: food goes through you and wounds mend slowly. */
	public static Holder<MobEffect> GRAVE_ROT;

	// ---- tuning ----
	/** Pack sizes for nest-bound grave-gnawers; natural cave spawn weights for the rest. */
	static final int GNAWER_MIN = 2, GNAWER_MAX = 3;
	static final int BLOATED_WEIGHT = 5, SPINED_WEIGHT = 2;
	static final int BURROWER_WEIGHT = 6, HEAVY_WEIGHT = 2;
	static final int BRUTE_WEIGHT = 1;
	/** Burrowers and the bloated keep below this height (and out of the sky); the brute below this one. */
	static final int CAVE_TOP = 40, DEEP_TOP = 0;
	/**
	 * Sky light at least this counts as out under the sky: open ground, under trees, or sheltering just inside a cave's mouth.
	 * Less is underground, at any height ({@link #underground}).
	 */
	public static final int OPEN_SKY = 8;
	/** How far from their surface nest grave-gnawers patrol and answer unburied bodies (blocks). */
	public static final int PATROL_RADIUS = 200;
	/** A gnawer with no hive takes the nearest one within this many blocks as its own; with none that near, it lurks round the nearest kingdom. */
	public static final int ADOPT_REACH = 100;
	/** At most this many gnawers out for a single nest across loaded ground, and the chance a patrol appears at night. */
	static final int NEST_PATROL_CAP = 5;
	static final float PATROL_CHANCE = 0.04F;
	/** How often the dead left lying and nest territories are looked over near each player (ticks). */
	static final int LOOK_EVERY = 200;
	/** How far round a player bodies are looked for, and how long one must have lain before it draws a pack (ticks). */
	static final double BODY_REACH = 48.0;
	static final long DRAWS_AFTER = 2400L;
	/** The chance each look that the dead lying draw a pack from a nearby nest, for each body (at most {@link #PACK_CHANCE_MOST}). */
	static final float PACK_CHANCE_PER_BODY = 0.06F, PACK_CHANCE_MOST = 0.45F;
	/** No more gnawers than this within {@link #PACK_CAP_REACH} of the player for a new pack to come. */
	static final int PACK_CAP = 4;
	static final double PACK_CAP_REACH = 64.0;
	/** A pack comes in this far from the player at least and at most (blocks); a leader with it if this many bodies lie, at this chance. */
	static final int PACK_NEAR = 20, PACK_FAR = 34, LEADER_BODIES = 3;
	static final float LEADER_CHANCE = 0.35F;
	/** A body left this long (ticks: two days) grows a nest where it lies, at this chance each look; nests are kept this far apart. */
	static final long NEST_AFTER = 24000L * 2;
	static final float NEST_CHANCE = 0.25F, GIBBET_NEST_CHANCE = 0.02F;
	static final int NEST_APART = 40;
	/** Sparse wild surface nests: checked this often (ticks), this likely, kept this far from other nests and settlements. */
	static final int WILD_NEST_EVERY = 2400, WILD_NEST_APART = 600, WILD_SEAT_CLEAR = 120, WILD_MIN = 48, WILD_MAX = 96;
	static final float WILD_NEST_CHANCE = 0.05F;
	/** Grave rot: how much each second costs the stomach (exhaustion), and how much of any healing it takes away. */
	public static final float ROT_EXHAUSTION = 0.6F, ROT_HEAL_LOST = 0.6F;

	/** Surface corpse nests in each level (packed block positions), so gnawer patrols stay anchored to real nests. */
	static final AttachmentType<List<Long>> SURFACE_NESTS = AttachmentRegistry.create(JaymosKingdoms.id("corpse_nests"),
		builder -> builder.persistent(Codec.LONG.listOf()));

	static final TagKey<Biome> HAS_GRAVE_GNAWER = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_grave_gnawer"));
	static final TagKey<Biome> HAS_BLOATED_DEAD = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_bloated_dead"));
	static final TagKey<Biome> HAS_BONE_BURROWER = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_bone_burrower"));
	/** The hanging trees by the roads into town ({@code PlacementReasons}): the hanged draw the corpse-eaters. */
	static final TagKey<Structure> GIBBETS = TagKey.create(Registries.STRUCTURE, JaymosKingdoms.id("gibbets_by_towns"));

	private CorpseEaters() {
	}

	public static void register() {
		GRAVE_GNAWER = Beasts.type("grave_gnawer", EntityType.Builder.of(GraveGnawer::new, MobCategory.MONSTER).sized(0.6F, 1.1F)
			.clientTrackingRange(10), GraveGnawer.createAttributes(false));
		GRAVE_GNAWER_LEADER = Beasts.type("grave_gnawer_leader", EntityType.Builder.of(GraveGnawer::new, MobCategory.MONSTER).sized(0.85F, 1.9F)
			.clientTrackingRange(10), GraveGnawer.createAttributes(true));
		BLOATED_DEAD = Beasts.type("bloated_dead", EntityType.Builder.of(BloatedDead::new, MobCategory.MONSTER).sized(1.0F, 2.2F)
			.clientTrackingRange(10), BloatedDead.createAttributes(false));
		BLOATED_DEAD_SPINED = Beasts.type("bloated_dead_spined", EntityType.Builder.of(BloatedDead::new, MobCategory.MONSTER).sized(1.0F, 2.2F)
			.clientTrackingRange(10), BloatedDead.createAttributes(true));
		GRAVE_BRUTE = Beasts.type("grave_brute", EntityType.Builder.of(GraveBrute::new, MobCategory.MONSTER).sized(1.8F, 2.6F)
			.clientTrackingRange(12), GraveBrute.createAttributes());
		BONE_BURROWER = Beasts.type("bone_burrower", EntityType.Builder.of(BoneBurrower::new, MobCategory.MONSTER).sized(0.9F, 0.8F)
			.clientTrackingRange(10), BoneBurrower.createAttributes(false));
		BONE_BURROWER_HEAVY = Beasts.type("bone_burrower_heavy", EntityType.Builder.of(BoneBurrower::new, MobCategory.MONSTER).sized(1.0F, 0.95F)
			.clientTrackingRange(10), BoneBurrower.createAttributes(true));

		CORPSE_NEST = block("corpse_nest", new CorpseNestBlock(props("corpse_nest").mapColor(MapColor.TERRACOTTA_BROWN)
			.strength(CorpseNestBlock.HARDNESS, CorpseNestBlock.BLAST_RESISTANCE).sound(SoundType.BONE_BLOCK).noOcclusion().randomTicks()
			.pushReaction(PushReaction.IMMOVEABLE)));
		OLD_SKELETON = block("old_skeleton", new OldBonesBlock(props("old_skeleton").mapColor(MapColor.TERRACOTTA_WHITE).strength(0.8F)
			.sound(SoundType.BONE_BLOCK).noOcclusion().pushReaction(PushReaction.POPPED)));
		FALLEN_WARRIOR = block("fallen_warrior", new OldBonesBlock(props("fallen_warrior").mapColor(MapColor.METAL).strength(1.2F)
			.sound(SoundType.BONE_BLOCK).noOcclusion().pushReaction(PushReaction.POPPED)));
		CORPSE_NEST_ITEM = item("corpse_nest", CORPSE_NEST);
		OLD_SKELETON_ITEM = item("old_skeleton", OLD_SKELETON);
		FALLEN_WARRIOR_ITEM = item("fallen_warrior", FALLEN_WARRIOR);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			output.accept(CORPSE_NEST_ITEM);
			output.accept(OLD_SKELETON_ITEM);
			output.accept(FALLEN_WARRIOR_ITEM);
		});
		GRAVE_ROT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKingdoms.id("grave_rot"), new GraveRot());

		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosKingdoms.id("old_bones"), OldBonesFeature.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_DECORATION,
			ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id("old_bones")));

		SpawnPlacements.register(GRAVE_GNAWER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GraveGnawer::checkSpawn);
		SpawnPlacements.register(GRAVE_GNAWER_LEADER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GraveGnawer::checkSpawn);
		SpawnPlacements.register(BLOATED_DEAD, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BloatedDead::checkSpawn);
		SpawnPlacements.register(BLOATED_DEAD_SPINED, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BloatedDead::checkSpawn);
		SpawnPlacements.register(GRAVE_BRUTE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GraveBrute::checkSpawn);
		SpawnPlacements.register(BONE_BURROWER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BoneBurrower::checkSpawn);
		SpawnPlacements.register(BONE_BURROWER_HEAVY, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BoneBurrower::checkSpawn);
		// Grave-gnawers do not spawn randomly everywhere: they patrol within PATROL_RADIUS of a surface corpse nest.
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_BLOATED_DEAD), MobCategory.MONSTER, BLOATED_DEAD, BLOATED_WEIGHT, 1, 2);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_BLOATED_DEAD), MobCategory.MONSTER, BLOATED_DEAD_SPINED, SPINED_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_BONE_BURROWER), MobCategory.MONSTER, BONE_BURROWER, BURROWER_WEIGHT, 1, 2);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_BONE_BURROWER), MobCategory.MONSTER, BONE_BURROWER_HEAVY, HEAVY_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_BONE_BURROWER), MobCategory.MONSTER, GRAVE_BRUTE, BRUTE_WEIGHT, 1, 1);

		JaymosKingdoms.LOGGER.debug("corpse nests attachment: {}", SURFACE_NESTS);
		ServerTickEvents.END_SERVER_TICK.register(server -> tick(server.overworld()));
		GnawerWays.register();
		BloodRise.register();
	}

	private static BlockBehaviour.Properties props(String name) {
		return BlockBehaviour.Properties.of().setId(ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name)));
	}

	private static Block block(String name, Block block) {
		return Registry.register(BuiltInRegistries.BLOCK, ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name)), block);
	}

	private static Item item(String name, Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}

	// ---- what the corpse-eaters are ------------------------------------------------------------------------------------

	/** A gnawer or a burrower: what a nest breeds, and what counts against a nest's or a pack's cap. */
	static boolean eater(Entity e) {
		EntityType<?> t = e.getType();
		return t == GRAVE_GNAWER || t == GRAVE_GNAWER_LEADER || t == BONE_BURROWER || t == BONE_BURROWER_HEAVY;
	}

	/**
	 * Whether {@code pos} is out of the sky's reach: a cave, a mine or a catacomb, at any height (its sky light, or the light just
	 * above it, under {@link #OPEN_SKY}). Shade under trees and the first few blocks of a cave's mouth are not underground. In a
	 * stacked world an island in the sky keeps the light off the land far under it, so a dark spot with none of its own land's
	 * ground over it (the height Powers' {@code StackedHeightMixin} answers with) is open too.
	 */
	public static boolean underground(LevelReader level, BlockPos pos) {
		int sky = Math.max(level.getBrightness(LightLayer.SKY, pos), level.getBrightness(LightLayer.SKY, pos.above()));
		return sky < OPEN_SKY && underground(sky, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()), pos.getY());
	}

	/** {@link #underground(LevelReader, BlockPos)} for a spot at {@code y} with this sky light, its land's first open height being {@code top}. */
	public static boolean underground(int sky, int top, int y) {
		return sky < OPEN_SKY && top > y + 1;
	}

	// ---- Kitchen's scavengers -------------------------------------------------------------------------------------------

	private static @Nullable MethodHandle feeding;
	private static boolean lookedForFeeding;

	/**
	 * Whether Kitchen has {@code mob} eating (tearing at a body or chewing a part of it): the gnawers and burrowers are in its
	 * scavengers tag, so it is Kitchen that leads them to the dead. False without Kitchen.
	 */
	static boolean feeding(Mob mob) {
		if (!lookedForFeeding) {
			lookedForFeeding = true;
			if (FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
				try {
					feeding = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskitchen.corpse.Scavengers"), "feeding",
						MethodType.methodType(boolean.class, Entity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Kitchen's scavengers: the corpse-eaters won't show feeding", e);
				}
			}
		}
		if (feeding == null) {
			return false;
		}
		try {
			return (boolean) feeding.invoke((Entity) mob);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---- surface nests and patrols -------------------------------------------------------------------------------------

	/** Records {@code pos} as a surface corpse nest (underground cave nests breed burrowers, not surface gnawers). */
	static void noteNest(ServerLevel level, BlockPos pos) {
		if (underground(level, pos)) {
			return;
		}
		long packed = pos.asLong();
		List<Long> known = level.getAttachedOrElse(SURFACE_NESTS, List.<Long>of());
		if (known.contains(packed)) {
			return;
		}
		List<Long> next = new ArrayList<>(known);
		next.add(packed);
		level.setAttached(SURFACE_NESTS, List.copyOf(next));
	}

	/** Removes {@code pos} from the level's tracked surface nests when broken or gone. */
	static void forgetNest(ServerLevel level, BlockPos pos) {
		long packed = pos.asLong();
		List<Long> known = level.getAttachedOrElse(SURFACE_NESTS, List.<Long>of());
		if (!known.contains(packed)) {
			return;
		}
		List<Long> next = new ArrayList<>(known);
		next.remove(packed);
		level.setAttached(SURFACE_NESTS, List.copyOf(next));
	}

	/** Horizontal distance squared between two block positions. */
	static long horizontalSqr(BlockPos a, BlockPos b) {
		long dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
		return dx * dx + dz * dz;
	}

	/**
	 * The nearest tracked surface corpse nest within {@code radius} horizontal blocks of {@code at}, or null if none.
	 * Prunes any loaded position whose nest block is no longer there.
	 */
	public static @Nullable BlockPos surfaceNestNear(ServerLevel level, BlockPos at, double radius) {
		List<Long> known = level.getAttachedOrElse(SURFACE_NESTS, List.<Long>of());
		if (known.isEmpty()) {
			return null;
		}
		double limitSqr = radius * radius;
		BlockPos best = null;
		double bestD = limitSqr;
		List<Long> stale = null;
		for (long packed : known) {
			BlockPos pos = BlockPos.of(packed);
			if (Loaded.made(level, pos) && (!level.getBlockState(pos).is(CORPSE_NEST) || underground(level, pos))) {
				if (stale == null) {
					stale = new ArrayList<>();
				}
				stale.add(packed);
				continue;
			}
			double d = horizontalSqr(pos, at);
			if (d <= bestD) {
				bestD = d;
				best = pos;
			}
		}
		if (stale != null) {
			List<Long> kept = new ArrayList<>(known);
			kept.removeAll(stale);
			level.setAttached(SURFACE_NESTS, List.copyOf(kept));
		}
		return best;
	}

	/** How many living grave-gnawers belonging to {@code nest} (or loitering right beside it) exist in loaded ground around {@code around}. */
	static int gnawersForNest(ServerLevel level, BlockPos nest, BlockPos around) {
		return level.getEntitiesOfClass(GraveGnawer.class, new AABB(around).inflate(PATROL_RADIUS),
			g -> g.isAlive() && (nest.equals(g.nest()) || g.nest() == null && horizontalSqr(g.blockPosition(), nest) <= 24L * 24L)).size();
	}

	/** Whether an alive spined leader already belongs to {@code nest} in loaded ground around {@code around}. */
	static boolean leaderForNest(ServerLevel level, BlockPos nest, BlockPos around) {
		return !level.getEntitiesOfClass(GraveGnawer.class, new AABB(around).inflate(PATROL_RADIUS),
			g -> g.isAlive() && g.leader() && (nest.equals(g.nest()) || g.nest() == null && horizontalSqr(g.blockPosition(), nest) <= 24L * 24L)).isEmpty();
	}

	// ---- where the dead were left ---------------------------------------------------------------------------------------

	/**
	 * Near each player, now and then: bodies left unburied for days grow a nest, gibbets may grow one, and rare wild nests
	 * can appear far apart in the wilds. After dark, only within {@link #PATROL_RADIUS} of a real surface nest do packs of
	 * grave-gnawers come to bodies or patrol the area.
	 */
	private static void tick(ServerLevel level) {
		if (GRAVE_GNAWER == null || level.getDifficulty() == Difficulty.PEACEFUL) {
			return;
		}
		long now = level.getGameTime();
		RandomSource random = level.getRandom();
		if (now % WILD_NEST_EVERY == 0 && random.nextFloat() < WILD_NEST_CHANCE) {
			wildNest(level, random);
		}
		if (now % LOOK_EVERY != 0) {
			return;
		}
		boolean corpses = KitchenCompat.corpsesExist();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			List<Entity> dead = corpses ? KitchenCompat.fallenNear(level, player.position(), BODY_REACH) : List.of();
			if (!dead.isEmpty()) {
				grow(level, dead, random);
			}
			if (level.isDarkOutside() && random.nextFloat() < GIBBET_NEST_CHANCE) {
				gibbet(level, player.blockPosition(), random);
			}
			if (!level.isDarkOutside() || !patrolsReach(level, player)) {
				continue;
			}
			BlockPos nest = surfaceNestNear(level, player.blockPosition(), PATROL_RADIUS);
			if (nest == null) {
				continue;
			}
			if (dead.isEmpty() || !pack(level, player, nest, dead, random)) {
				patrol(level, player, nest, random);
			}
		}
	}

	/** Whether a night's pack or patrol may come to {@code player}: only out under the sky, never to one underground. */
	public static boolean patrolsReach(ServerLevel level, ServerPlayer player) {
		return !underground(level, player.blockPosition());
	}

	/** A pack comes in from {@code nest}'s territory where the dead have lain a while after dark. */
	private static boolean pack(ServerLevel level, ServerPlayer player, BlockPos nest, List<Entity> dead, RandomSource random) {
		List<Entity> lain = dead.stream().filter(e -> KitchenCompat.sinceDeath(e) >= DRAWS_AFTER).toList();
		if (lain.isEmpty() || random.nextFloat() >= Math.min(PACK_CHANCE_MOST, PACK_CHANCE_PER_BODY * lain.size())) {
			return false;
		}
		Entity body = lain.get(random.nextInt(lain.size()));
		int size = GNAWER_MIN + random.nextInt(GNAWER_MAX - GNAWER_MIN + 1);
		boolean wantsLeader = lain.size() >= LEADER_BODIES && random.nextFloat() < LEADER_CHANCE;
		return spawnPack(level, player, nest, body.getBlockY(), size, wantsLeader, random);
	}

	/** Occasional night patrol inside a surface nest's 200-block territory when none of its pack is near the player yet. */
	private static void patrol(ServerLevel level, ServerPlayer player, BlockPos nest, RandomSource random) {
		if (random.nextFloat() >= PATROL_CHANCE) {
			return;
		}
		if (!level.getEntitiesOfClass(GraveGnawer.class, player.getBoundingBox().inflate(PACK_CAP_REACH), GraveGnawer::isAlive).isEmpty()) {
			return;
		}
		int size = GNAWER_MIN + random.nextInt(GNAWER_MAX - GNAWER_MIN + 1);
		boolean wantsLeader = random.nextFloat() < LEADER_CHANCE;
		spawnPack(level, player, nest, player.getBlockY(), size, wantsLeader, random);
	}

	/** Spawns a nest-bound pack inside {@link #PATROL_RADIUS} of {@code nest}, coming in from the nest's side. */
	private static boolean spawnPack(ServerLevel level, ServerPlayer player, BlockPos nest, int hintY, int size, boolean wantsLeader, RandomSource random) {
		if (level.getEntitiesOfClass(GraveGnawer.class, player.getBoundingBox().inflate(PACK_CAP_REACH), GraveGnawer::isAlive).size() >= PACK_CAP) {
			return false;
		}
		int room = NEST_PATROL_CAP - gnawersForNest(level, nest, player.blockPosition());
		if (room <= 0) {
			return false;
		}
		int count = Math.min(size, room);
		boolean leader = wantsLeader && !leaderForNest(level, nest, player.blockPosition());
		double toNest = Math.atan2(nest.getZ() - player.getZ(), nest.getX() - player.getX());
		boolean nearNest = horizontalSqr(player.blockPosition(), nest) < PACK_FAR * PACK_FAR;
		for (int tries = 0; tries < 10; tries++) {
			double angle = nearNest ? random.nextDouble() * Math.PI * 2.0 : toNest + (random.nextDouble() - 0.5) * (Math.PI * 0.85);
			int r = PACK_NEAR + random.nextInt(PACK_FAR - PACK_NEAR + 1);
			int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * r);
			int z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * r);
			BlockPos at = openGroundNear(level, new BlockPos(x, hintY, z));
			if (at == null || level.getMaxLocalRawBrightness(at) > 7 || at.distSqr(player.blockPosition()) < PACK_NEAR * PACK_NEAR * 0.6
				|| horizontalSqr(at, nest) > (long) PATROL_RADIUS * PATROL_RADIUS) {
				continue;
			}
			boolean any = false;
			for (int i = 0; i < count; i++) {
				Mob spawned = spawn(level, i == 0 && leader ? GRAVE_GNAWER_LEADER : GRAVE_GNAWER,
					at.offset(random.nextInt(3) - 1, 0, random.nextInt(3) - 1), random);
				if (spawned instanceof GraveGnawer g) {
					g.setNest(nest);
					any = true;
				}
			}
			if (any) {
				return true;
			}
		}
		return false;
	}

	/** Places a rare wild surface corpse nest far from other nests and settlements, in gnawer country. */
	private static void wildNest(ServerLevel level, RandomSource random) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && p.isAlive()).toList();
		if (players.isEmpty()) {
			return;
		}
		ServerPlayer player = players.get(random.nextInt(players.size()));
		for (int tries = 0; tries < 8; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = WILD_MIN + random.nextInt(WILD_MAX - WILD_MIN + 1);
			int x = player.getBlockX() + (int) Math.round(Math.cos(angle) * r);
			int z = player.getBlockZ() + (int) Math.round(Math.sin(angle) * r);
			BlockPos column = new BlockPos(x, player.getBlockY(), z);
			if (!Loaded.made(level, column)) {
				continue;
			}
			BlockPos top = Loaded.top(level, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (top.getY() < CAVE_TOP || !level.canSeeSky(top) || !Loaded.biome(level, top).is(HAS_GRAVE_GNAWER)) {
				continue;
			}
			if (!level.getBlockState(top).canBeReplaced() || !level.getFluidState(top).isEmpty()
				|| !level.getBlockState(top.below()).isFaceSturdy(level, top.below(), Direction.UP)) {
				continue;
			}
			if (surfaceNestNear(level, top, WILD_NEST_APART) != null || nestNear(level, top)) {
				continue;
			}
			if (level.getNearestPlayer(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, WILD_MIN * 0.75, false) != null) {
				continue;
			}
			if (nearSettlement(level, top)) {
				continue;
			}
			level.setBlockAndUpdate(top, CORPSE_NEST.defaultBlockState());
			noteNest(level, top);
			return;
		}
	}

	static boolean nearSettlement(ServerLevel level, BlockPos pos) {
		if (Factions.at(level.getServer(), level, pos) != null) {
			return true;
		}
		long clearSqr = (long) WILD_SEAT_CLEAR * WILD_SEAT_CLEAR;
		for (Faction f : Factions.all(level.getServer())) {
			if (!f.fallen() && horizontalSqr(f.seat(), pos) < clearSqr) {
				return true;
			}
		}
		return false;
	}

	/** A body left lying for days grows a nest where it lies (none near already). */
	private static void grow(ServerLevel level, List<Entity> dead, RandomSource random) {
		for (Entity body : dead) {
			if (KitchenCompat.decayTicks(body) < NEST_AFTER || random.nextFloat() >= NEST_CHANCE) {
				continue;
			}
			BlockPos at = body.blockPosition();
			if (nestNear(level, at) || !level.getBlockState(at).canBeReplaced() || !level.getBlockState(at.below()).isFaceSturdy(level, at.below(),
				Direction.UP)) {
				continue;
			}
			level.setBlockAndUpdate(at, CORPSE_NEST.defaultBlockState());
			noteNest(level, at);
			level.playSound(null, at, net.minecraft.sounds.SoundEvents.SLIME_SQUISH, net.minecraft.sounds.SoundSource.HOSTILE, 0.8F, 0.5F);
			return;
		}
	}

	/** Under a hanging tree, now and then, a nest (none near already). */
	private static void gibbet(ServerLevel level, BlockPos near, RandomSource random) {
		if (!Loaded.structureWithPieceAt(level, near, h -> h.is(GIBBETS)).isValid()) {
			return;
		}
		for (int tries = 0; tries < 6; tries++) {
			BlockPos at = groundNear(level, near.offset(random.nextInt(13) - 6, 0, random.nextInt(13) - 6));
			if (at != null && !nestNear(level, at) && level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 10.0, false) == null) {
				level.setBlockAndUpdate(at, CORPSE_NEST.defaultBlockState());
				noteNest(level, at);
				return;
			}
		}
	}

	/** Whether a nest stands within {@link #NEST_APART} of {@code at} (tracked nests first, then loaded ground). */
	static boolean nestNear(ServerLevel level, BlockPos at) {
		if (surfaceNestNear(level, at, NEST_APART) != null) {
			return true;
		}
		int r = NEST_APART, h = 12;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r; dx += 2) {
			for (int dz = -r; dz <= r; dz += 2) {
				// (isLoaded is also true of land still being made, and reading that waits on the server thread)
				if (!Loaded.made(level, at.getX() + dx, at.getZ() + dz)) {
					continue;
				}
				for (int dy = -h; dy <= h; dy++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					if (level.getBlockState(p).is(CORPSE_NEST)) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** Open footing at or a few blocks above or below {@code pos}: air (or a plant) over solid ground, with headroom. */
	static @Nullable BlockPos groundNear(ServerLevel level, BlockPos pos) {
		// (isLoaded is also true of land still being made, and reading that waits on the server thread)
		if (!Loaded.made(level, pos)) {
			return null;
		}
		BlockPos.MutableBlockPos p = pos.mutable().move(0, 6, 0);
		for (int i = 0; i < 14; i++, p.move(0, -1, 0)) {
			BlockState here = level.getBlockState(p), below = level.getBlockState(p.below());
			if (here.canBeReplaced() && here.getFluidState().isEmpty() && level.getBlockState(p.above()).canBeReplaced()
				&& below.isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) {
				return p.immutable();
			}
		}
		return null;
	}

	/** As {@link #groundNear}, but only footing out under the sky ({@link #underground}): where the gnawers go. */
	public static @Nullable BlockPos openGroundNear(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return null;
		}
		BlockPos.MutableBlockPos p = pos.mutable().move(0, 6, 0);
		for (int i = 0; i < 14; i++, p.move(0, -1, 0)) {
			BlockState here = level.getBlockState(p), below = level.getBlockState(p.below());
			if (here.canBeReplaced() && here.getFluidState().isEmpty() && level.getBlockState(p.above()).canBeReplaced()
				&& below.isFaceSturdy(level, p.below(), Direction.UP) && !underground(level, p)) {
				return p.immutable();
			}
		}
		return null;
	}

	/** One corpse-eater of {@code type} set down at {@code at}, as an event spawn (it is a natural one and can despawn). */
	static @Nullable Mob spawn(ServerLevel level, EntityType<? extends Mob> type, BlockPos at, RandomSource random) {
		Mob mob = type.create(level, EntitySpawnReason.EVENT);
		if (mob == null) {
			return null;
		}
		mob.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		if (!level.noCollision(mob)) {
			mob.discard();
			return null;
		}
		mob.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
		level.addFreshEntityWithPassengers(mob);
		return mob;
	}

	/** How many corpse-eaters (gnawers and burrowers) are within {@code range} of {@code at}. */
	static int eatersNear(ServerLevel level, BlockPos at, double range) {
		return level.getEntities((Entity) null, new AABB(at).inflate(range), e -> e.isAlive() && eater(e)).size();
	}

	/** Whether a living thing is fair prey: a player who can be hurt, or a villager. */
	static boolean prey(LivingEntity e) {
		return !(e instanceof Player p) || !p.isCreative() && !p.isSpectator();
	}

	/** Grave rot: it shows in the bearer's effects; each second it eats at the stomach (and its healing is cut in LivingEntityHealMixin). */
	private static final class GraveRot extends MobEffect {
		GraveRot() {
			super(MobEffectCategory.HARMFUL, 0x5A6B2E);
		}

		@Override
		public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
			return duration % 20 == 0;
		}

		@Override
		public boolean applyEffectTick(ServerLevel level, LivingEntity body, int amplifier) {
			if (body instanceof Player player) {
				player.causeFoodExhaustion(ROT_EXHAUSTION * (amplifier + 1));
			}
			return true;
		}
	}

	/** Whether {@code body} has grave rot (its healing is cut). */
	public static boolean rotting(LivingEntity body) {
		return GRAVE_ROT != null && body.hasEffect(GRAVE_ROT);
	}
}
