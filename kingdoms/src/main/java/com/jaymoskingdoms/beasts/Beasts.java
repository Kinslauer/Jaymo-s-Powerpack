package com.jaymoskingdoms.beasts;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.ScalebaneArcher;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * (0.7.329) Creatures drawn from Andy's second batch of Blockbench Workshop models (all CC BY 4.0, credits in
 * textures/entity/bb/CREDITS.txt): the minotaur (a monster of legend), the Piglin King (a Nether boss), the redstone
 * golem (deep in the mines), the skulk golem (the deep dark's guardian) and the wild boar. The scalebane sellswords
 * are {@code ScalebaneArcher} (they serve barbarian and goblin camps). (0.7.339) And the third batch: the gorgon (jungles
 * and swamps), the haunted armour stand (deep down) and the goblins' war barrel ({@code WarBarrel}). Each with its spawn
 * egg.
 */
public final class Beasts {
	public static EntityType<Minotaur> MINOTAUR;
	/** The minotaur of the sunken halls (Mythos' arena). */
	public static EntityType<HallMinotaur> HALL_MINOTAUR;
	public static EntityType<PiglinKing> PIGLIN_KING;
	public static EntityType<RedstoneGolem> REDSTONE_GOLEM;
	public static EntityType<SkulkGolem> SKULK_GOLEM;
	public static EntityType<WildBoar> WILD_BOAR;
	public static EntityType<ScalebaneArcher> SCALEBANE;
	/** (0.7.339) The third batch. */
	public static EntityType<Gorgon> GORGON;
	public static EntityType<SandWorm> SAND_WORM;
	public static EntityType<WreckThing> WRECK_THING;
	public static EntityType<com.jaymoskingdoms.WarBarrel> WAR_BARREL;
	public static EntityType<HauntedStand> HAUNTED_STAND;
	/** The goblin villages' scouts, and the ghosts at fresh graves. */
	public static EntityType<com.jaymoskingdoms.GoblinScout> GOBLIN_SCOUT;
	public static EntityType<com.jaymoskingdoms.remnants.RuneColossus> RUNE_COLOSSUS;
	public static EntityType<com.jaymoskingdoms.wild.CrystalBeetle> CRYSTAL_BEETLE;
	public static EntityType<com.jaymoskingdoms.GraveGhost> GRAVE_GHOST;
	/** The old barrows' dead: the household knights and their lord. */
	public static EntityType<com.jaymoskingdoms.barrow.ZombieKnight> ZOMBIE_KNIGHT;
	public static EntityType<com.jaymoskingdoms.barrow.Revenant> REVENANT;
	/** The laughing bones of the knightless barrows, and the skull that runs when they fall. */
	public static EntityType<com.jaymoskingdoms.barrow.LaughingBones> LAUGHING_BONES;
	public static EntityType<com.jaymoskingdoms.barrow.RunningSkull> RUNNING_SKULL;

	/** Natural spawn weights (each also gated in its own spawn check), and the boar's herd size. */
	static final int PIGLIN_KING_WEIGHT = 2, REDSTONE_GOLEM_WEIGHT = 3, SKULK_GOLEM_WEIGHT = 10, WILD_BOAR_WEIGHT = 6, BOAR_MIN = 2, BOAR_MAX = 4;
	/** Where boars roam (its own biome tag) and the Nether biomes the Piglin King rules. */
	static final TagKey<Biome> HAS_WILD_BOAR = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_wild_boar"));
	static final TagKey<Biome> HAS_GORGON = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_gorgon"));
	static final int GORGON_WEIGHT = 6, HAUNTED_STAND_WEIGHT = 2;
	static final TagKey<Biome> HAS_PIGLIN_KING = TagKey.create(Registries.BIOME, JaymosKingdoms.id("has_piglin_king"));

	private Beasts() {
	}

	public static void register() {
		MINOTAUR = type("minotaur", EntityType.Builder.of(Minotaur::new, MobCategory.MONSTER).sized(1.4F, 3.3F).clientTrackingRange(10),
			Minotaur.createAttributes());
		Minotaur.registerSounds();
		HALL_MINOTAUR = type("hall_minotaur", EntityType.Builder.of(HallMinotaur::new, MobCategory.MONSTER).sized(1.4F, 3.2F).clientTrackingRange(10),
			HallMinotaur.createAttributes());
		// it keeps the great dungeons under the Overworld
		Labyrinths.register();
		// what the labyrinth-builders left: rune gates, the compass, bombardier beetles, living braziers, the Afterblow
		LabyrinthCraft.register();
		PIGLIN_KING = type("piglin_king", EntityType.Builder.of(PiglinKing::new, MobCategory.MONSTER).sized(1.4F, 3.5F).fireImmune().clientTrackingRange(10),
			PiglinKing.createAttributes());
		REDSTONE_GOLEM = type("redstone_golem", EntityType.Builder.of(RedstoneGolem::new, MobCategory.MONSTER).sized(2.0F, 3.6F).clientTrackingRange(10),
			RedstoneGolem.createAttributes());
		SKULK_GOLEM = type("skulk_golem", EntityType.Builder.of(SkulkGolem::new, MobCategory.MONSTER).sized(1.2F, 2.5F).clientTrackingRange(10),
			SkulkGolem.createAttributes());
		WILD_BOAR = type("wild_boar", EntityType.Builder.of(WildBoar::new, MobCategory.CREATURE).sized(1.1F, 1.3F).clientTrackingRange(10),
			WildBoar.createAttributes());
		SCALEBANE = type("scalebane", EntityType.Builder.of(ScalebaneArcher::new, MobCategory.MONSTER).sized(0.6F, 2.0F).clientTrackingRange(8),
			ScalebaneArcher.createAttributes());

		GORGON = type("gorgon", EntityType.Builder.of(Gorgon::new, MobCategory.MONSTER).sized(0.8F, 2.6F).clientTrackingRange(10),
			Gorgon.createAttributes());
		WAR_BARREL = type("war_barrel", EntityType.Builder.of(com.jaymoskingdoms.WarBarrel::new, MobCategory.MONSTER).sized(2.0F, 3.3F)
			.clientTrackingRange(10), com.jaymoskingdoms.WarBarrel.createAttributes());
		HAUNTED_STAND = type("haunted_stand", EntityType.Builder.of(HauntedStand::new, MobCategory.MONSTER).sized(0.6F, 2.0F).clientTrackingRange(10),
			HauntedStand.createAttributes());
		GOBLIN_SCOUT = type("goblin_scout", EntityType.Builder.of(com.jaymoskingdoms.GoblinScout::new, MobCategory.MONSTER).sized(0.5F, 1.2F)
			.clientTrackingRange(10), com.jaymoskingdoms.GoblinScout.createAttributes());
		RUNE_COLOSSUS = type("rune_colossus", EntityType.Builder.of(com.jaymoskingdoms.remnants.RuneColossus::new, MobCategory.MONSTER)
			.sized(1.6F, 3.4F).clientTrackingRange(10), com.jaymoskingdoms.remnants.RuneColossus.createAttributes());
		CRYSTAL_BEETLE = type("crystal_beetle", EntityType.Builder.of(com.jaymoskingdoms.wild.CrystalBeetle::new, MobCategory.CREATURE)
			.sized(0.9F, 0.7F).clientTrackingRange(8), com.jaymoskingdoms.wild.CrystalBeetle.createAttributes());
		com.jaymoskingdoms.wild.CrystalBeetle.register();
		GRAVE_GHOST = type("grave_ghost", EntityType.Builder.of(com.jaymoskingdoms.GraveGhost::new, MobCategory.MISC).sized(0.6F, 1.9F)
			.clientTrackingRange(8), com.jaymoskingdoms.GraveGhost.createAttributes());

		ZOMBIE_KNIGHT = type("zombie_knight", EntityType.Builder.of(com.jaymoskingdoms.barrow.ZombieKnight::new, MobCategory.MONSTER)
			.sized(0.6F, 2.0F).clientTrackingRange(8), com.jaymoskingdoms.barrow.ZombieKnight.createAttributes());
		REVENANT = type("revenant", EntityType.Builder.of(com.jaymoskingdoms.barrow.Revenant::new, MobCategory.MONSTER)
			.sized(0.9F, 2.7F).clientTrackingRange(10), com.jaymoskingdoms.barrow.Revenant.createAttributes());
		LAUGHING_BONES = type("laughing_bones", EntityType.Builder.of(com.jaymoskingdoms.barrow.LaughingBones::new, MobCategory.MONSTER)
			.sized(0.6F, 1.99F).eyeHeight(1.74F).clientTrackingRange(8), net.minecraft.world.entity.monster.skeleton.AbstractSkeleton.createAttributes());
		RUNNING_SKULL = type("running_skull", EntityType.Builder.of(com.jaymoskingdoms.barrow.RunningSkull::new, MobCategory.MONSTER)
			.sized(0.45F, 0.45F).clientTrackingRange(8), com.jaymoskingdoms.barrow.RunningSkull.createAttributes());
		com.jaymoskingdoms.barrow.Barrows.register();

		SpawnPlacements.register(PIGLIN_KING, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, PiglinKing::checkSpawn);
		SpawnPlacements.register(REDSTONE_GOLEM, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, RedstoneGolem::checkSpawn);
		SpawnPlacements.register(SKULK_GOLEM, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, SkulkGolem::checkSpawn);
		SpawnPlacements.register(WILD_BOAR, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Animal::checkAnimalSpawnRules);
		SAND_WORM = type("sand_worm", EntityType.Builder.of(SandWorm::new, MobCategory.MONSTER).sized(3.0F, 8.0F).fireImmune().clientTrackingRange(12),
			SandWorm.createAttributes());
		SandWorm.register();
		WRECK_THING = type("wreck_thing", EntityType.Builder.of(WreckThing::new, MobCategory.MONSTER).sized(3.2F, 3.0F).clientTrackingRange(12),
			WreckThing.createAttributes());
		SpawnPlacements.register(GORGON, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Gorgon::checkSpawn);
		SpawnPlacements.register(HAUNTED_STAND, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, HauntedStand::checkSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_GORGON), MobCategory.MONSTER, GORGON, GORGON_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), MobCategory.MONSTER, HAUNTED_STAND, HAUNTED_STAND_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_PIGLIN_KING), MobCategory.MONSTER, PIGLIN_KING, PIGLIN_KING_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.foundInOverworld(), MobCategory.MONSTER, REDSTONE_GOLEM, REDSTONE_GOLEM_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.DEEP_DARK), MobCategory.MONSTER, SKULK_GOLEM, SKULK_GOLEM_WEIGHT, 1, 1);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_WILD_BOAR), MobCategory.CREATURE, WILD_BOAR, WILD_BOAR_WEIGHT, BOAR_MIN, BOAR_MAX);
		// the cyclops of the peaks and the satyrs of the woods (Mythika's, our own make)
		Satyrs.register();
		// the gnomes of the forest huts and towers, made ours (our own model, tools/gen_gnome.py)
		Gnomes.register();
		// (medieval picks) the great goat of the high mountains, the Stoneborn's mount
		GreatGoat.register();
	}

	/** No other {@code kind} within {@code range} blocks of {@code pos}. */
	static boolean alone(ServerLevelAccessor level, BlockPos pos, Class<? extends Entity> kind, double range) {
		return level.getEntitiesOfClass(kind, new AABB(pos).inflate(range)).isEmpty();
	}

	/** Registers {@code name}, its attributes and its spawn egg. */
	public static <T extends Mob> EntityType<T> type(String name, EntityType.Builder<T> builder, AttributeSupplier.Builder attributes) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(name));
		EntityType<T> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
		FabricDefaultAttributeRegistry.register((EntityType<? extends LivingEntity>) type, attributes);
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name + "_spawn_egg"));
		Item item = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().setId(egg).spawnEgg(type)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(item));
		return type;
	}

	static boolean is(Entity e, EntityType<?> type) {
		return type != null && e.getType() == type;
	}
}
