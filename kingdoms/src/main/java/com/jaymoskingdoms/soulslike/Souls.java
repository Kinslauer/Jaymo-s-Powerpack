package com.jaymoskingdoms.soulslike;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DropExperienceBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * What we take from Marium's Soulslike Weaponry by MariumBacchus (CC0; see {@code licenses/soulslike-weaponry/NOTICE}),
 * rewritten on 26.3. Its places, bosses and monsters live here in Kingdoms; its weapons, armour, effects and enchantments
 * go to Powers. So far:
 * <ul>
 * <li>The Decaying Kingdom ({@code worldgen/structure/decaying_kingdom}), a ruined hall of infused blackstone in the
 * Nether, and its lord the Decaying King ({@link DecayingKing}), asleep on his throne until a foe comes.</li>
 * <li>The Withered Demon ({@link WitheredDemon}), on the crimson forest's nylium.</li>
 * <li>The Champion's Graves ({@code worldgen/structure/champions_graves}), sunk in the taiga, where the Old Champion's Remains
 * ({@link OldChampion}) waits; when he falls, the Frenzied Shade ({@link FrenziedShade}) rises from him, hurling
 * {@link Moonlight}.</li>
 * <li>The Returning Knight ({@link ReturningKnight}), with the Remnants ({@link Remnant}) and Dark Sorcerers
 * ({@link DarkSorcerer}) he calls up, and the Cathedral of Resurrection ({@code worldgen/structure/cathedral_of_resurrection}) on the
 * hills where he's called: its Old Moon Altar ({@link OldMoonAltarBlock}), Soulfire Lamps that hold Lost Souls
 * ({@link SoulLampBlock}), and its moonstone, soulfire stain and deepslate verglas ore.</li>
 * <li>The Day Stalker ({@link DayStalker}), with his fire: flame pillars ({@link FlamePillar}), air combustion
 * ({@link AirCombustion}), molten metal ({@link MoltenMetal}), his fireballs and swelling sun ({@link SunFireball}), the Warmths
 * he calls ({@link Warmth}) and his sunlight blades (three more kinds of {@link Moonlight}).</li>
 * <li>The Night Prowler ({@link NightProwler}), his twin, with her darkness: edges of night ({@link NightsEdge}), blackflame
 * ({@link BlackflameExplosion}, {@link BlackflameSnake}), waves of night ({@link NightWave}), engulfing fog ({@link Fog}), night
 * skulls ({@link NightSkull}), death spirals ({@link DeathSpiral}), and the Familiar Ghosts ({@link SoulReaperGhost}) and Forlorn
 * ({@link Forlorn}) she calls up. The Chaos Orb ({@link ChaosOrb}), thrown, calls the twins down together.</li>
 * <li>The Monarch of Chaos ({@link ChaosMonarch}), called at a Blackstone Pedestal ({@link BlackstonePedestalBlock}) with the
 * Shard of Uncertainty the Wither leaves, with his chaos skulls ({@link ChaosSkull}).</li>
 * <li>The Fallen Icon ({@link FallenIcon}), called at the Old Moon Altar with Essence of Eventide, who rises again as the
 * Harbinger of Moonlight: his moonlight waves ({@link Moonveil}), holy moonlight pillars ({@link MoonlightPillar}), the shots he
 * swallows and throws back ({@link AbsorbedShots}), and the Remnants he raises.</li>
 * <li>The Rime Giant ({@link RimeGiant}, their Frost Giant) and the Rime Spectre ({@link RimeSpectre}), with their frost
 * ({@link Frost}), that guard the frost giant's holds ({@code FrostArenas#guard}).</li>
 * <li>The Invading Forlorn ({@link EvilForlorn}), glowing red as it hunts players through the Nether, and the Soulmass
 * ({@link Soulmass}), that the Soul Reaper calls up.</li>
 * <li>The Corrupt Altar ({@code worldgen/structure/corrupt_altar}), a ruined quartz court on the plains and savannas round an
 * Old Moon Altar, and the moonstone and verglas ores in the Overworld's stone.</li>
 * <li>The withered ground the Monarch of Chaos leaves ({@link Withering}): withered dirt and grass, grass, ferns, berry
 * bushes, hydrangeas and oleanders, turning back in the light.</li>
 * <li>The kingdom's stone: infused blackstone, its cracked kind, and crimson obsidian ({@link CrimsonObsidianBlock}).</li>
 * </ul>
 */
public final class Souls {
	/** How often the Withered Demon spawns among the crimson forest's monsters, and how many come. */
	static final int DEMON_WEIGHT = 5, DEMON_MIN = 1, DEMON_MAX = 1;

	public static EntityType<DecayingKing> DECAYING_KING;
	public static EntityType<WitheredDemon> WITHERED_DEMON;
	public static EntityType<ShadowOrb> SHADOW_ORB;
	public static EntityType<OldChampion> OLD_CHAMPION;
	public static EntityType<FrenziedShade> FRENZIED_SHADE;
	public static EntityType<Moonlight> MOONLIGHT, MOONLIGHT_WAVE, MOONLIGHT_SMALL;
	public static EntityType<ReturningKnight> RETURNING_KNIGHT;
	public static EntityType<Remnant> REMNANT;
	public static EntityType<DarkSorcerer> DARK_SORCERER;
	public static EntityType<DayStalker> DAY_STALKER;
	public static EntityType<Warmth> WARMTH;
	public static EntityType<FlamePillar> FLAME_PILLAR;
	public static EntityType<AirCombustion> AIR_COMBUSTION;
	public static EntityType<MoltenMetal> MOLTEN_METAL;
	public static EntityType<SunFireball> SUN_FIREBALL;
	public static EntityType<Moonlight> SUNLIGHT, SUNLIGHT_BIG, SUNLIGHT_WAVE;
	public static EntityType<NightProwler> NIGHT_PROWLER;
	public static EntityType<SoulReaperGhost> SOUL_REAPER_GHOST;
	public static EntityType<Forlorn> FORLORN;
	public static EntityType<NightsEdge> NIGHTS_EDGE;
	public static EntityType<BlackflameExplosion> BLACKFLAME_EXPLOSION;
	public static EntityType<NightWave> NIGHT_WAVE;
	public static EntityType<Fog> FOG;
	public static EntityType<BlackflameSnake> BLACKFLAME_SNAKE;
	public static EntityType<NightSkull> NIGHT_SKULL;
	public static EntityType<DeathSpiral> DEATH_SPIRAL;
	public static EntityType<ChaosOrb> CHAOS_ORB;
	public static EntityType<ChaosMonarch> CHAOS_MONARCH;
	public static EntityType<FallenIcon> FALLEN_ICON;
	public static EntityType<Moonveil> MOONVEIL;
	public static EntityType<MoonlightPillar> MOONLIGHT_PILLAR;
	public static EntityType<AbsorbedShots> ABSORBED_SHOTS;
	public static EntityType<RimeGiant> RIME_GIANT;
	public static EntityType<RimeSpectre> RIME_SPECTRE;
	public static EntityType<EvilForlorn> EVIL_FORLORN;
	public static EntityType<Soulmass> SOULMASS;
	public static Block INFUSED_BLACKSTONE, CRACKED_INFUSED_BLACKSTONE, CRIMSON_OBSIDIAN;
	public static Block MOONSTONE_BLOCK, OLD_MOON_ALTAR, SOULFIRE_LAMP, SOULFIRE_STAIN, DEEPSLATE_VERGLAS_ORE, BLACKSTONE_PEDESTAL;
	public static Block MOONSTONE_ORE, DEEPSLATE_MOONSTONE_ORE, VERGLAS_ORE;
	public static Block WITHERED_DIRT, WITHERED_GRASS_BLOCK, WITHERED_GRASS, WITHERED_FERN, WITHERED_BERRY_BUSH, HYDRANGEA, WITHERED_TALL_GRASS,
		WITHERED_LARGE_FERN, OLEANDER;
	public static Item LOST_SOUL, CHAOS_ORB_ITEM, SHARD_OF_UNCERTAINTY;
	public static SoundEvent KING_IDLE, KING_HURT, KING_DEATH, DAWNBREAKER, DEMON_IDLE, DEMON_WALK, DEMON_HURT, DEMON_DEATH;
	public static SoundEvent SWORD_HIT_SHIELD, POSTURE_BREAK, NIGHTFALL_SPAWN, MOONLIGHT_BIG, MOONLIGHT_SMALL_SOUND, SHADE_IDLE, SHADE_HURT, SHADE_DEATH;
	public static SoundEvent DEATH_SCREAMS, KNIGHT_HIT, KNIGHT_DEATH, KNIGHT_SWIPE, KNIGHT_SHIELD, NIGHTFALL_BONK;
	public static SoundEvent CHAOS_STORM, DAY_STALKER_DECIMATE, DAY_STALKER_PULL, DAY_STALKER_RADIANCE, DAY_STALKER_SPIN, DAY_STALKER_SPIN_EMPOWERED;
	public static SoundEvent DAY_STALKER_WINDUP, HARD_BOSS_DEATH_LONG, HARD_BOSS_DEATH_SHORT, HARD_BOSS_SPAWN, NIGHT_PROWLER_SCREAM, OVERHEAT_CHARGE;
	public static SoundEvent WARMTH_BUFF, WARMTH_DIE;
	public static SoundEvent SCYTHE_SWIPE, NIGHT_SKULL_DIE, PARTNER_DIES, DARKNESS_RISE, TRINITY, ENGULF, CRIT_HIT;
	public static SoundEvent KNIGHT_DEATH_LAUGH, BLINDING_LIGHT_EXPLOSION, KNIGHT_CORE_BEAM, KNIGHT_THRUST_SWORD, KNIGHT_SWORD_SMASH,
		KNIGHT_CHARGE_SWORD, MOONVEIL_HORIZONTAL, SOULMASS_IDLE;

	private Souls() {
	}

	public static void register() {
		KING_IDLE = sound("decaying_king_idle");
		KING_HURT = sound("decaying_king_hurt");
		KING_DEATH = sound("decaying_king_death");
		DAWNBREAKER = sound("dawnbreaker");
		DEMON_IDLE = sound("withered_demon_idle");
		DEMON_WALK = sound("withered_demon_walk");
		DEMON_HURT = sound("withered_demon_hurt");
		DEMON_DEATH = sound("withered_demon_death");
		SWORD_HIT_SHIELD = sound("sword_hit_shield");
		POSTURE_BREAK = sound("posture_break");
		NIGHTFALL_SPAWN = sound("nightfall_spawn");
		MOONLIGHT_BIG = sound("moonlight_big");
		MOONLIGHT_SMALL_SOUND = sound("moonlight_small");
		SHADE_IDLE = sound("frenzied_shade_idle");
		SHADE_HURT = sound("frenzied_shade_hurt");
		SHADE_DEATH = sound("frenzied_shade_death");
		DEATH_SCREAMS = sound("returning_knight_idle");
		KNIGHT_HIT = sound("returning_knight_hurt");
		KNIGHT_DEATH = sound("returning_knight_death");
		KNIGHT_SWIPE = sound("returning_knight_swipe");
		KNIGHT_SHIELD = sound("returning_knight_unbreakable");
		NIGHTFALL_BONK = sound("nightfall_bonk");
		CHAOS_STORM = sound("day_stalker_chaos_storm");
		DAY_STALKER_DECIMATE = sound("day_stalker_decimate");
		DAY_STALKER_PULL = sound("day_stalker_pull");
		DAY_STALKER_RADIANCE = sound("day_stalker_radiance");
		DAY_STALKER_SPIN = sound("day_stalker_spin");
		DAY_STALKER_SPIN_EMPOWERED = sound("day_stalker_spin_empowered");
		DAY_STALKER_WINDUP = sound("day_stalker_windup");
		HARD_BOSS_DEATH_LONG = sound("hard_boss_death_long");
		HARD_BOSS_DEATH_SHORT = sound("hard_boss_death_short");
		HARD_BOSS_SPAWN = sound("hard_boss_spawn");
		NIGHT_PROWLER_SCREAM = sound("night_prowler_scream");
		OVERHEAT_CHARGE = sound("overheat_charge");
		WARMTH_BUFF = sound("warmth_buff");
		WARMTH_DIE = sound("warmth_die");
		SCYTHE_SWIPE = sound("scythe_swipe");
		NIGHT_SKULL_DIE = sound("night_skull_die");
		PARTNER_DIES = sound("partner_dies");
		DARKNESS_RISE = sound("darkness_rise");
		TRINITY = sound("trinity");
		ENGULF = sound("engulf");
		CRIT_HIT = sound("crit_hit");
		KNIGHT_DEATH_LAUGH = sound("knight_death_laugh");
		BLINDING_LIGHT_EXPLOSION = sound("blinding_light_explosion");
		KNIGHT_CORE_BEAM = sound("knight_core_beam");
		KNIGHT_THRUST_SWORD = sound("knight_thrust_sword");
		KNIGHT_SWORD_SMASH = sound("knight_sword_smash");
		SOULMASS_IDLE = sound("soulmass_idle");
		KNIGHT_CHARGE_SWORD = sound("knight_charge_sword");
		MOONVEIL_HORIZONTAL = sound("moonveil_horizontal");

		DECAYING_KING = Beasts.type("decaying_king", EntityType.Builder.of(DecayingKing::new, MobCategory.MONSTER).sized(3.0F, 6.0F).fireImmune()
			.clientTrackingRange(10), DecayingKing.createAttributes());
		WITHERED_DEMON = Beasts.type("withered_demon", EntityType.Builder.of(WitheredDemon::new, MobCategory.MONSTER).sized(0.9F, 2.0F).fireImmune()
			.clientTrackingRange(8), WitheredDemon.createAttributes());
		SHADOW_ORB = type("shadow_orb", EntityType.Builder.<ShadowOrb>of(ShadowOrb::new, MobCategory.MISC).sized(0.5F, 0.5F).clientTrackingRange(4)
			.updateInterval(2));
		OLD_CHAMPION = Beasts.type("old_champion", EntityType.Builder.of(OldChampion::new, MobCategory.MONSTER).sized(1.5F, 3.0F)
			.clientTrackingRange(10), OldChampion.createAttributes());
		FRENZIED_SHADE = Beasts.type("frenzied_shade", EntityType.Builder.of(FrenziedShade::new, MobCategory.MONSTER).sized(1.5F, 3.5F).fireImmune()
			.clientTrackingRange(10), FrenziedShade.createAttributes());
		MOONLIGHT = type("moonlight", EntityType.Builder.<Moonlight>of(Moonlight::new, MobCategory.MISC).sized(2.0F, 1.0F).clientTrackingRange(4)
			.updateInterval(2));
		MOONLIGHT_WAVE = type("moonlight_wave", EntityType.Builder.<Moonlight>of(Moonlight::new, MobCategory.MISC).sized(1.0F, 3.0F).clientTrackingRange(4)
			.updateInterval(2));
		// the small blade the moonlight swords loose (Powers' Soulslike arms, through SoulsShots)
		MOONLIGHT_SMALL = type("moonlight_small", EntityType.Builder.<Moonlight>of(Moonlight::new, MobCategory.MISC).sized(1.0F, 1.0F).clientTrackingRange(4)
			.updateInterval(2));
		RETURNING_KNIGHT = Beasts.type("returning_knight", EntityType.Builder.of(ReturningKnight::new, MobCategory.MONSTER).sized(3.0F, 8.0F).fireImmune()
			.clientTrackingRange(10), ReturningKnight.createAttributes());
		REMNANT = Beasts.type("remnant", EntityType.Builder.of(Remnant::new, MobCategory.MONSTER).sized(0.7F, 1.95F).clientTrackingRange(8),
			Remnant.createAttributes());
		DARK_SORCERER = Beasts.type("dark_sorcerer", EntityType.Builder.of(DarkSorcerer::new, MobCategory.MONSTER).sized(0.7F, 1.95F)
			.clientTrackingRange(8), DarkSorcerer.createAttributes());
		DAY_STALKER = Beasts.type("day_stalker", EntityType.Builder.of(DayStalker::new, MobCategory.MONSTER).sized(3.5F, 5.5F).fireImmune()
			.clientTrackingRange(10), DayStalker.createAttributes());
		WARMTH = Beasts.type("warmth", EntityType.Builder.of(Warmth::new, MobCategory.MONSTER).sized(1.0F, 1.0F).fireImmune().clientTrackingRange(8),
			Warmth.createAttributes());
		FLAME_PILLAR = type("flame_pillar", EntityType.Builder.<FlamePillar>of(FlamePillar::new, MobCategory.MISC).sized(1.5F, 1.5F).fireImmune()
			.clientTrackingRange(4).updateInterval(Integer.MAX_VALUE));
		AIR_COMBUSTION = type("air_combustion", EntityType.Builder.<AirCombustion>of(AirCombustion::new, MobCategory.MISC).sized(1.0F, 1.0F).fireImmune()
			.clientTrackingRange(16).updateInterval(20));
		MOLTEN_METAL = type("molten_metal", EntityType.Builder.<MoltenMetal>of(MoltenMetal::new, MobCategory.MISC).sized(1.0F, 0.3F).fireImmune()
			.clientTrackingRange(16).updateInterval(20));
		SUN_FIREBALL = type("sun_fireball", EntityType.Builder.<SunFireball>of(SunFireball::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
			.clientTrackingRange(10).updateInterval(2));
		SUNLIGHT = type("sunlight", EntityType.Builder.<Moonlight>of(Moonlight::new, MobCategory.MISC).sized(1.0F, 1.0F).clientTrackingRange(4)
			.updateInterval(2));
		SUNLIGHT_BIG = type("sunlight_big", EntityType.Builder.<Moonlight>of(Moonlight::new, MobCategory.MISC).sized(2.0F, 1.0F).clientTrackingRange(4)
			.updateInterval(2));
		SUNLIGHT_WAVE = type("sunlight_wave", EntityType.Builder.<Moonlight>of(Moonlight::new, MobCategory.MISC).sized(1.0F, 3.0F).clientTrackingRange(4)
			.updateInterval(2));
		NIGHT_PROWLER = Beasts.type("night_prowler", EntityType.Builder.of(NightProwler::new, MobCategory.MONSTER).sized(3.5F, 5.5F).fireImmune()
			.clientTrackingRange(10), NightProwler.createAttributes());
		SOUL_REAPER_GHOST = Beasts.type("soul_reaper_ghost", EntityType.Builder.of(SoulReaperGhost::new, MobCategory.MONSTER).sized(0.7F, 1.95F)
			.clientTrackingRange(8), SoulReaperGhost.createGhostAttributes());
		FORLORN = Beasts.type("forlorn", EntityType.Builder.of(Forlorn::new, MobCategory.MONSTER).sized(0.7F, 1.95F).clientTrackingRange(8),
			Forlorn.createForlornAttributes());
		NIGHTS_EDGE = type("nights_edge", EntityType.Builder.<NightsEdge>of(NightsEdge::new, MobCategory.MISC).sized(0.75F, 0.75F).fireImmune()
			.clientTrackingRange(6).updateInterval(Integer.MAX_VALUE));
		BLACKFLAME_EXPLOSION = type("blackflame_explosion", EntityType.Builder.<BlackflameExplosion>of(BlackflameExplosion::new, MobCategory.MISC)
			.sized(1.0F, 1.0F).fireImmune().clientTrackingRange(6).updateInterval(Integer.MAX_VALUE));
		NIGHT_WAVE = type("night_wave", EntityType.Builder.<NightWave>of(NightWave::new, MobCategory.MISC).sized(3.5F, 1.0F).fireImmune()
			.clientTrackingRange(6).updateInterval(4));
		FOG = type("fog", EntityType.Builder.<Fog>of(Fog::new, MobCategory.MISC).sized(8.0F, 3.0F).fireImmune().clientTrackingRange(6)
			.updateInterval(4));
		BLACKFLAME_SNAKE = type("blackflame_snake", EntityType.Builder.<BlackflameSnake>of(BlackflameSnake::new, MobCategory.MISC).sized(2.0F, 2.0F)
			.fireImmune().clientTrackingRange(6).updateInterval(2));
		NIGHT_SKULL = type("night_skull", EntityType.Builder.<NightSkull>of(NightSkull::new, MobCategory.MISC).sized(0.5F, 0.75F).fireImmune()
			.clientTrackingRange(8).updateInterval(2));
		DEATH_SPIRAL = type("death_spiral", EntityType.Builder.<DeathSpiral>of(DeathSpiral::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
			.clientTrackingRange(8).updateInterval(Integer.MAX_VALUE));
		CHAOS_ORB = type("chaos_orb", EntityType.Builder.<ChaosOrb>of(ChaosOrb::new, MobCategory.MISC).sized(0.5F, 0.5F).fireImmune()
			.clientTrackingRange(10).updateInterval(4));
		CHAOS_MONARCH = Beasts.type("chaos_monarch", EntityType.Builder.of(ChaosMonarch::new, MobCategory.MONSTER).sized(2.5F, 6.0F).fireImmune()
			.clientTrackingRange(10), ChaosMonarch.createAttributes());
		FALLEN_ICON = Beasts.type("fallen_icon", EntityType.Builder.of(FallenIcon::new, MobCategory.MONSTER).sized(3.0F, 8.0F).fireImmune()
			.clientTrackingRange(10), FallenIcon.createAttributes());
		MOONVEIL = type("moonveil", EntityType.Builder.<Moonveil>of(Moonveil::new, MobCategory.MISC).sized(Moonveil.WIDTH, Moonveil.HEIGHT).fireImmune()
			.clientTrackingRange(6).updateInterval(2));
		MOONLIGHT_PILLAR = type("moonlight_pillar", EntityType.Builder.<MoonlightPillar>of(MoonlightPillar::new, MobCategory.MISC).sized(1.85F, 1.85F)
			.fireImmune().clientTrackingRange(6).updateInterval(Integer.MAX_VALUE));
		ABSORBED_SHOTS = type("absorbed_shots", EntityType.Builder.<AbsorbedShots>of(AbsorbedShots::new, MobCategory.MISC).sized(1.0F, 1.0F)
			.fireImmune().clientTrackingRange(8).updateInterval(4));
		RIME_GIANT = Beasts.type("rime_giant", EntityType.Builder.of(RimeGiant::new, MobCategory.MONSTER).sized(1.25F, 2.6F).clientTrackingRange(8),
			RimeGiant.createAttributes());
		RIME_SPECTRE = Beasts.type("rime_spectre", EntityType.Builder.of(RimeSpectre::new, MobCategory.MONSTER).sized(1.0F, 2.0F).fireImmune()
			.clientTrackingRange(8), RimeSpectre.createAttributes());
		EVIL_FORLORN = Beasts.type("evil_forlorn", EntityType.Builder.of(EvilForlorn::new, MobCategory.MONSTER).sized(0.7F, 1.95F).fireImmune()
			.clientTrackingRange(8), EvilForlorn.createEvilForlornAttributes());
		SOULMASS = Beasts.type("soulmass", EntityType.Builder.of(Soulmass::new, MobCategory.MONSTER).sized(2.7F, 3.5F).clientTrackingRange(10),
			Soulmass.createSoulmassAttributes());

		SpawnPlacements.register(WITHERED_DEMON, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, WitheredDemon::canSpawn);
		SpawnPlacements.register(DARK_SORCERER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, DarkSorcerer::canSpawn);
		SpawnPlacements.register(EVIL_FORLORN, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, EvilForlorn::canSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.foundInTheNether(), MobCategory.MONSTER, EVIL_FORLORN, EvilForlorn.WEIGHT, EvilForlorn.MIN,
			EvilForlorn.MAX);
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.CRIMSON_FOREST), MobCategory.MONSTER, WITHERED_DEMON, DEMON_WEIGHT, DEMON_MIN,
			DEMON_MAX);

		INFUSED_BLACKSTONE = block("infused_blackstone", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(1.8F, 7.0F).sound(SoundType.STONE).requiresCorrectToolForDrops());
		CRACKED_INFUSED_BLACKSTONE = block("cracked_infused_blackstone", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(1.8F, 7.0F).sound(SoundType.STONE).requiresCorrectToolForDrops());
		CRIMSON_OBSIDIAN = block("crimson_obsidian", CrimsonObsidianBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_RED)
			.strength(50.0F, 1200.0F).sound(SoundType.STONE).lightLevel(state -> 10).requiresCorrectToolForDrops());
		MOONSTONE_BLOCK = block("moonstone_block", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_BLUE).strength(5.0F, 6.0F)
			.sound(SoundType.AMETHYST).requiresCorrectToolForDrops());
		OLD_MOON_ALTAR = block("old_moon_altar", OldMoonAltarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(30.0F, 800.0F)
			.sound(SoundType.STONE).noOcclusion().requiresCorrectToolForDrops());
		SOULFIRE_LAMP = block("soulfire_lamp", SoulLampBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN).strength(0.3F)
			.sound(SoundType.GLASS).lightLevel(state -> state.getValue(SoulLampBlock.LIT) ? 15 : 0));
		SOULFIRE_STAIN = block("soulfire_stain", MagmaBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN).strength(0.5F)
			.lightLevel(state -> 3).randomTicks().requiresCorrectToolForDrops().isValidSpawn((state, level, pos, type) -> type.fireImmune()));
		// (its verglas, a Powers weapon metal, is what it drops, with 4 to 8 experience; with Silk Touch the ore itself)
		DEEPSLATE_VERGLAS_ORE = block("deepslate_verglas_ore", Souls::ore, BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE).strength(4.5F, 3.0F)
			.sound(SoundType.DEEPSLATE).requiresCorrectToolForDrops());
		// (the same for its moonstone and the stone's verglas, Powers' metals; moonstone glows)
		MOONSTONE_ORE = block("moonstone_ore", Souls::ore, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM)
			.strength(3.0F, 3.0F).sound(SoundType.STONE).lightLevel(state -> 9).requiresCorrectToolForDrops());
		DEEPSLATE_MOONSTONE_ORE = block("deepslate_moonstone_ore", Souls::ore, BlockBehaviour.Properties.of().mapColor(MapColor.DEEPSLATE)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(4.5F, 3.0F).sound(SoundType.DEEPSLATE).lightLevel(state -> 9).requiresCorrectToolForDrops());
		VERGLAS_ORE = block("verglas_ore", Souls::ore, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).instrument(NoteBlockInstrument.BASEDRUM)
			.strength(3.0F, 3.0F).sound(SoundType.STONE).requiresCorrectToolForDrops());
		BLACKSTONE_PEDESTAL = block("blackstone_pedestal", BlackstonePedestalBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(20.0F, 400.0F).sound(SoundType.STONE).noOcclusion().requiresCorrectToolForDrops());
		WITHERED_DIRT = block("withered_dirt", p -> new WitheredGroundBlock(p, Blocks.DIRT), BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
			.strength(0.3F).sound(SoundType.GRAVEL).randomTicks());
		WITHERED_GRASS_BLOCK = block("withered_grass_block", p -> new WitheredGroundBlock(p, Blocks.GRASS_BLOCK), BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_BLACK).strength(0.5F).sound(SoundType.GRAVEL).randomTicks());
		WITHERED_GRASS = block("withered_grass", p -> new WitheredSmallPlantBlock(p, Blocks.SHORT_GRASS), plant(BlockBehaviour.OffsetType.XYZ));
		WITHERED_FERN = block("withered_fern", p -> new WitheredSmallPlantBlock(p, Blocks.FERN), plant(BlockBehaviour.OffsetType.XYZ));
		WITHERED_BERRY_BUSH = block("withered_berry_bush", p -> new WitheredSmallPlantBlock(p, Blocks.SWEET_BERRY_BUSH), plant(BlockBehaviour.OffsetType.NONE));
		HYDRANGEA = block("hydrangea", p -> new WitheredSmallPlantBlock(p, null), plant(BlockBehaviour.OffsetType.XZ));
		WITHERED_TALL_GRASS = block("withered_tall_grass", p -> new WitheredTallPlantBlock(p, Blocks.TALL_GRASS), plant(BlockBehaviour.OffsetType.XZ));
		WITHERED_LARGE_FERN = block("withered_large_fern", p -> new WitheredTallPlantBlock(p, Blocks.LARGE_FERN), plant(BlockBehaviour.OffsetType.XZ));
		OLEANDER = block("oleander", p -> new WitheredTallPlantBlock(p, null), plant(BlockBehaviour.OffsetType.XZ));
		Item[] withered = {item(WITHERED_DIRT), item(WITHERED_GRASS_BLOCK), item(WITHERED_GRASS), item(WITHERED_FERN), item(WITHERED_BERRY_BUSH),
			item(HYDRANGEA), item(WITHERED_TALL_GRASS), item(WITHERED_LARGE_FERN), item(OLEANDER)};
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			for (Item i : withered) {
				output.accept(i);
			}
		});
		Item infused = item(INFUSED_BLACKSTONE), cracked = item(CRACKED_INFUSED_BLACKSTONE), obsidian = item(CRIMSON_OBSIDIAN);
		Item moonstone = item(MOONSTONE_BLOCK), altar = item(OLD_MOON_ALTAR), lamp = item(SOULFIRE_LAMP), stain = item(SOULFIRE_STAIN),
			verglas = item(DEEPSLATE_VERGLAS_ORE), pedestal = item(BLACKSTONE_PEDESTAL);
		Item[] ores = {item(MOONSTONE_ORE), item(DEEPSLATE_MOONSTONE_ORE), item(VERGLAS_ORE)};
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(output -> {
			for (Item i : ores) {
				output.accept(i);
			}
		});
		// their veins through the Overworld's stone and deepslate (worldgen/placed_feature/moonstone_ore and verglas_ore)
		for (String ore : new String[] {"moonstone_ore", "verglas_ore"}) {
			BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.UNDERGROUND_ORES,
				ResourceKey.create(Registries.PLACED_FEATURE, JaymosKingdoms.id(ore)));
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.BUILDING_BLOCKS).register(output -> {
			output.accept(infused);
			output.accept(cracked);
			output.accept(obsidian);
			output.accept(moonstone);
			output.accept(stain);
			output.accept(verglas);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(altar);
			output.accept(lamp);
			output.accept(pedestal);
		});
		ResourceKey<Item> soul = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("lost_soul"));
		LOST_SOUL = Registry.register(BuiltInRegistries.ITEM, soul, new LostSoul(new Item.Properties().setId(soul).rarity(Rarity.RARE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(LOST_SOUL));
		ResourceKey<Item> orb = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("chaos_orb"));
		CHAOS_ORB_ITEM = Registry.register(BuiltInRegistries.ITEM, orb, new ChaosOrb.Thrown(new Item.Properties().setId(orb).rarity(Rarity.EPIC)
			.stacksTo(16)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> output.accept(CHAOS_ORB_ITEM));
		ResourceKey<Item> shard = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("shard_of_uncertainty"));
		SHARD_OF_UNCERTAINTY = Registry.register(BuiltInRegistries.ITEM, shard, new Hinted(new Item.Properties().setId(shard).rarity(Rarity.RARE)
			.fireResistant(), "shard_of_uncertainty"));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.accept(SHARD_OF_UNCERTAINTY));
		// the Wither leaves a Shard of Uncertainty, the Blackstone Pedestal's call for the Monarch of Chaos
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.getType() == EntityTypes.WITHER && entity.level() instanceof ServerLevel level) {
				entity.spawnAtLocation(level, new ItemStack(SHARD_OF_UNCERTAINTY));
			}
		});
	}

	/** An item with one grey tooltip line ({@code tooltip.jaymoskingdoms.<name>}). */
	static final class Hinted extends Item {
		private final String name;

		Hinted(Item.Properties properties, String name) {
			super(properties);
			this.name = name;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
			tooltip.accept(Component.translatable("tooltip.jaymoskingdoms." + this.name).withStyle(ChatFormatting.GRAY));
		}
	}

	/** A Lost Soul, taken from a lit Soulfire Lamp: the Old Moon Altar's call for the Returning Knight. */
	static final class LostSoul extends Item {
		/** Its tooltip's lines. */
		static final int LINES = 5;

		LostSoul(Item.Properties properties) {
			super(properties);
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
			for (int i = 1; i <= LINES; i++) {
				tooltip.accept(Component.translatable("tooltip.jaymoskingdoms.lost_soul." + i).withStyle(ChatFormatting.GRAY));
			}
		}
	}

	private static SoundEvent sound(String name) {
		Identifier id = JaymosKingdoms.id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	private static <T extends Entity> EntityType<T> type(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	/** A moonstone or verglas ore: 4 to 8 experience when it's mined for its metal, as the old mod's did. */
	private static Block ore(BlockBehaviour.Properties properties) {
		return new DropExperienceBlock(UniformInt.of(4, 8), properties);
	}

	/** A withered plant's properties: no collision, broken at a touch, set off its block's middle as given. */
	private static BlockBehaviour.Properties plant(BlockBehaviour.OffsetType offset) {
		return BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).noCollision().instabreak().sound(SoundType.GRASS).offsetType(offset)
			.pushReaction(PushReaction.POPPED);
	}

	private static Item item(Block block) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, BuiltInRegistries.BLOCK.getKey(block));
		return Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
	}
}
