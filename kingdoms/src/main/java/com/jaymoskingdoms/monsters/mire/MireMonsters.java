package com.jaymoskingdoms.monsters.mire;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.material.MapColor;

/**
 * Hunter's Road 4: the drowned, hags and fog (Kingdoms' plan rows B2, B3 and B4; the plan is Picklists/HuntersRoad-Plan.md in
 * the live vault). Four monsters of the wet and the dead places, each a GeckoLib mob on our own models
 * (kingdoms/art/river_drowned, mire_hag, grave_hag, fog_wight, fog_wight_wisp, mud_scoop):
 * <ul>
 * <li>the river wretch ({@link RiverWretch}): rivers and swamp water, a gold-glint leap from the bank, fast in the water,
 * clumsy on land, drags the fallen under; more of them where people have drowned ({@link #drowned}) and round wrecks;</li>
 * <li>the mire hag ({@link MireHag}): swamps; stoops at a muddy bank for a clump of mud ({@link MudClump}) and leaves a
 * claw-marked scoop ({@link MudScoopBlock}) where she dug;</li>
 * <li>the grave hag ({@link GraveHag}): by graves at night; a long tongue that lashes and pulls, stronger with each kill in
 * a row;</li>
 * <li>the fog-wight ({@link FogWight}) and its wisps ({@link FogWisp}): swamps and dark woods, only in fog or rain; draws
 * fog round itself and is unseen in it, sends out decoys, and its lights lead villagers off the road.</li>
 * </ul>
 * Their kinds (corpse-eaters, spirits) are in data/jaymoskingdoms/tags/entity_type/kind/, so silver, the oils and the
 * bestiary know them; their organs (Kitchen's monster_organs) are carved with a skinning knife. Nothing here copies The
 * Conjunction of the Spheres: the code, the names and the art are our own.
 */
public final class MireMonsters {
	public static EntityType<RiverWretch> RIVER_WRETCH;
	public static EntityType<MireHag> MIRE_HAG;
	public static EntityType<GraveHag> GRAVE_HAG;
	public static EntityType<FogWight> FOG_WIGHT;
	/** A fog-wight's decoy (no spawn egg: only a wight makes them). */
	public static EntityType<FogWisp> FOG_WISP;
	/** The clump of mud a mire hag throws. */
	public static EntityType<MudClump> MUD_CLUMP;
	/** The scoop a mire hag's claws leave in a muddy bank. */
	public static Block MUD_SCOOP;
	public static Item MUD_SCOOP_ITEM;

	// ---- tuning ----
	/** Natural spawn weights (among the monsters) and group sizes. */
	static final int WRETCH_WEIGHT = 12, WRETCH_MIN = 1, WRETCH_MAX = 3;
	static final int MIRE_HAG_WEIGHT = 4, GRAVE_HAG_WEIGHT = 3, WIGHT_WEIGHT = 3;
	/** How long a drowning is remembered (ticks: three days), how many at most, and how near it a wretch may rise. */
	static final long DROWNING_KEPT = 24000L * 3;
	static final int DROWNINGS_MOST = 64;
	static final double DROWNING_REACH = 48.0;
	/** How often (ticks) a remembered drowning near a player may raise a wretch out of the water, and the chance it does. */
	static final int DROWNING_RISE_EVERY = 600;
	static final float DROWNING_RISE_CHANCE = 0.35F;
	/** A player must be this near a drowning for it to raise anything, and no more wretches than this may already be near it. */
	static final double RISE_PLAYER_REACH = 64.0;
	static final int RISE_CAP = 3;
	/** How far round a spot a grave is looked for (blocks across and up or down). */
	static final int GRAVE_REACH = 6, GRAVE_RISE = 3;

	static final TagKey<Biome> HAS_RIVER_WRETCH = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_river_wretch"));
	static final TagKey<Biome> HAS_MIRE_HAG = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_mire_hag"));
	static final TagKey<Biome> HAS_GRAVE_HAG = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_grave_hag"));
	static final TagKey<Biome> HAS_FOG_WIGHT = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_fog_wight"));

	/** Where people drowned lately: the spot and when (game time), newest last. Overworld only, kept in memory. */
	private record Drowning(BlockPos pos, long at) {
	}

	private static final Deque<Drowning> DROWNINGS = new ArrayDeque<>();

	private MireMonsters() {
	}

	public static void register() {
		RIVER_WRETCH = Beasts.type("river_wretch", EntityType.Builder.of(RiverWretch::new, MobCategory.MONSTER).sized(0.9F, 1.3F)
			.clientTrackingRange(10), RiverWretch.createAttributes());
		MIRE_HAG = Beasts.type("mire_hag", EntityType.Builder.of(MireHag::new, MobCategory.MONSTER).sized(0.8F, 1.9F).clientTrackingRange(10),
			MireHag.createAttributes());
		GRAVE_HAG = Beasts.type("grave_hag", EntityType.Builder.of(GraveHag::new, MobCategory.MONSTER).sized(0.8F, 2.0F).clientTrackingRange(10),
			GraveHag.createAttributes());
		FOG_WIGHT = Beasts.type("fog_wight", EntityType.Builder.of(FogWight::new, MobCategory.MONSTER).sized(0.9F, 2.6F).clientTrackingRange(10),
			FogWight.createAttributes());
		ResourceKey<EntityType<?>> wisp = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("fog_wisp"));
		FOG_WISP = Registry.register(BuiltInRegistries.ENTITY_TYPE, wisp, EntityType.Builder.of(FogWisp::new, MobCategory.MISC)
			.sized(0.6F, 1.4F).clientTrackingRange(10).build(wisp));
		FabricDefaultAttributeRegistry.register(FOG_WISP, FogWisp.createAttributes());
		ResourceKey<EntityType<?>> clump = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("mud_clump"));
		MUD_CLUMP = Registry.register(BuiltInRegistries.ENTITY_TYPE, clump, EntityType.Builder.<MudClump>of(MudClump::new, MobCategory.MISC)
			.sized(0.35F, 0.35F).clientTrackingRange(6).updateInterval(10).build(clump));

		ResourceKey<Block> scoop = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id("mud_scoop"));
		MUD_SCOOP = Registry.register(BuiltInRegistries.BLOCK, scoop, new MudScoopBlock(BlockBehaviour.Properties.of().mapColor(MapColor.TERRACOTTA_CYAN)
			.strength(0.5F).sound(SoundType.MUD).noOcclusion().randomTicks().setId(scoop)));
		ResourceKey<Item> scoopItem = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("mud_scoop"));
		MUD_SCOOP_ITEM = Registry.register(BuiltInRegistries.ITEM, scoopItem, new BlockItem(MUD_SCOOP,
			new Item.Properties().setId(scoopItem).useBlockDescriptionPrefix()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> output.accept(MUD_SCOOP_ITEM));

		SpawnPlacements.register(RIVER_WRETCH, SpawnPlacementTypes.IN_WATER, Heightmap.Types.OCEAN_FLOOR, RiverWretch::checkSpawn);
		SpawnPlacements.register(MIRE_HAG, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, MireHag::checkSpawn);
		SpawnPlacements.register(GRAVE_HAG, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, GraveHag::checkSpawn);
		SpawnPlacements.register(FOG_WIGHT, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, FogWight::checkSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_RIVER_WRETCH), MobCategory.MONSTER, RIVER_WRETCH, WRETCH_WEIGHT, WRETCH_MIN, WRETCH_MAX);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_MIRE_HAG), MobCategory.MONSTER, MIRE_HAG, MIRE_HAG_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_GRAVE_HAG), MobCategory.MONSTER, GRAVE_HAG, GRAVE_HAG_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_FOG_WIGHT), MobCategory.MONSTER, FOG_WIGHT, WIGHT_WEIGHT, 1, 1);

		// a person who drowns is remembered where they went under (players, villagers and the folk)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.is(DamageTypeTags.IS_DROWNING) && (entity instanceof Player || entity instanceof AbstractVillager || isPerson(entity))
				&& entity.level() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
				drowned(entity.blockPosition(), level.getGameTime());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> tick(server.overworld()));
	}

	/** Whether {@code entity} is one of the people (the {@code kind/people} tag): MCA villagers, the folk and the rest. */
	static boolean isPerson(LivingEntity entity) {
		return com.jaymoskingdoms.world.hunters.MonsterKinds.is(entity, "people");
	}

	/** Someone drowned at {@code pos}: the river remembers it a while. */
	public static void drowned(BlockPos pos, long now) {
		synchronized (DROWNINGS) {
			DROWNINGS.addLast(new Drowning(pos.immutable(), now));
			while (DROWNINGS.size() > DROWNINGS_MOST) {
				DROWNINGS.removeFirst();
			}
		}
	}

	/** Whether someone drowned near {@code pos} in the last few days. */
	static boolean nearDrowning(BlockPos pos, long now) {
		synchronized (DROWNINGS) {
			for (Drowning d : DROWNINGS) {
				if (now - d.at() <= DROWNING_KEPT && d.pos().closerThan(pos, DROWNING_REACH)) {
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * Whether {@code pos} is in or by a wreck (a sunk or beached ship): the drowned crews draw the wretches there. Read only
	 * from chunks made and loaded: the game's own lookup loads the wreck's start chunk on the server thread, which can wait
	 * past the 60 s watchdog on the Deck; a wreck whose start chunk isn't loaded just doesn't count this time.
	 */
	static boolean nearWreck(ServerLevel level, BlockPos pos) {
		return com.jaymoskingdoms.Loaded.structureAt(level, pos,
			s -> s.is(BuiltinStructures.SHIPWRECK) || s.is(BuiltinStructures.SHIPWRECK_BEACHED)).isValid();
	}

	/**
	 * Now and then, near a player, a place where someone drowned gives up a wretch: it comes up out of the water there (deep
	 * enough to hide it, after dark or in rain), as long as there aren't already several about.
	 */
	private static void tick(ServerLevel level) {
		if (level.dimension() != Level.OVERWORLD || level.getGameTime() % DROWNING_RISE_EVERY != 0 || RIVER_WRETCH == null) {
			return;
		}
		long now = level.getGameTime();
		Drowning pick = null;
		synchronized (DROWNINGS) {
			for (Iterator<Drowning> it = DROWNINGS.iterator(); it.hasNext(); ) {
				Drowning d = it.next();
				if (now - d.at() > DROWNING_KEPT) {
					it.remove();
				} else if (pick == null && level.getNearestPlayer(d.pos().getX(), d.pos().getY(), d.pos().getZ(), RISE_PLAYER_REACH, false) != null) {
					pick = d;
				}
			}
		}
		RandomSource random = level.getRandom();
		// (made first: isRainingAt reads the column's heightmap, which waits on a chunk still being made)
		if (pick == null || random.nextFloat() >= DROWNING_RISE_CHANCE || !com.jaymoskingdoms.Loaded.made(level, pick.pos())
			|| !(level.isDarkOutside() || level.isRainingAt(pick.pos()))) {
			return;
		}
		if (level.getEntities(RIVER_WRETCH, new net.minecraft.world.phys.AABB(pick.pos()).inflate(DROWNING_REACH), e -> true).size() >= RISE_CAP) {
			return;
		}
		for (int i = 0; i < 8; i++) {
			BlockPos at = pick.pos().offset(random.nextInt(17) - 8, random.nextInt(5) - 2, random.nextInt(17) - 8);
			// (a spot can sit in the next chunk over: skip it unless that chunk is made, so the read never waits on it)
			if (com.jaymoskingdoms.Loaded.made(level, at) && level.getFluidState(at).is(FluidTags.WATER) && level.getFluidState(at.below()).is(FluidTags.WATER)
				&& level.getNearestPlayer(at.getX(), at.getY(), at.getZ(), 12.0, false) == null) {
				RiverWretch wretch = RIVER_WRETCH.create(level, EntitySpawnReason.EVENT);
				if (wretch != null) {
					wretch.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
					level.addFreshEntityWithPassengers(wretch);
				}
				return;
			}
		}
	}

	/** Whether there is a grave (our grave mounds, or a gravestone of The Graveyard mod) within a few blocks of {@code pos}. */
	static boolean graveNear(LevelReader level, BlockPos pos) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dy = -GRAVE_RISE; dy <= GRAVE_RISE; dy++) {
			for (int dx = -GRAVE_REACH; dx <= GRAVE_REACH; dx++) {
				for (int dz = -GRAVE_REACH; dz <= GRAVE_REACH; dz++) {
					p.set(pos.getX() + dx, pos.getY() + dy, pos.getZ() + dz);
					if (isGrave(level.getBlockState(p))) {
						return true;
					}
				}
			}
		}
		return false;
	}

	/** A grave mound of ours, or a gravestone or grave of The Graveyard mod. */
	static boolean isGrave(BlockState state) {
		if (com.jaymoskingdoms.Graves.GRAVE != null && state.is(com.jaymoskingdoms.Graves.GRAVE)) {
			return true;
		}
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		return "graveyard".equals(id.getNamespace()) && (id.getPath().contains("gravestone") || id.getPath().contains("grave"));
	}

}
