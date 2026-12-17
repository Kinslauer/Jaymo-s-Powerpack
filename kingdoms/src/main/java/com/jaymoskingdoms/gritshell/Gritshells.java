package com.jaymoskingdoms.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.beasts.Beasts;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * Everything ported from Gritshell (mod id dirtymonster, by Rofoo, Monkey_Biznec and Kerdo; MIT, see
 * licenses/gritshell-MIT.txt), on Andy's picks: the {@link Gritshell} asleep in {@link MudPit}s (about one swamp chunk in
 * {@code 100}, in swamps, mangrove swamps and our own wet country: tag {@code has_gritshell_pit}), its {@link MudBall}s and
 * what they do ({@link Mudding}), its scutes, the Morning Star Core (the Morning Star itself is forged in Jaymo's Powers),
 * the Shell worn on the back ({@link ShellHiding}), the old turtle of the Verdant World ({@link OldTurtle}), the painting
 * and the advancement. Its sounds are the mod's (Kerdo's).
 */
public final class Gritshells {
	public static EntityType<Gritshell> GRITSHELL;
	public static EntityType<OldTurtle> OLD_TURTLE;
	public static EntityType<MudBall> MUD_BALL;
	public static Item SCUTE, CORE, SHELL, TURTLE_MEAT, COOKED_TURTLE_MEAT;
	public static CoreBlock CORE_BLOCK;

	public static final ResourceKey<DamageType> MUD_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, id("mud"));
	public static final TagKey<Biome> HAS_PIT = TagKey.create(Registries.BIOME, id("has_gritshell_pit"));
	static final TagKey<Biome> HAS_OLD_TURTLE = TagKey.create(Registries.BIOME, id("has_old_turtle"));
	static final TagKey<Item> SHELL_REPAIR = TagKey.create(Registries.ITEM, id("repairs_gritshell_shell"));
	/** The old turtle's spawn weight among the Verdant World's monsters: rare. */
	static final int OLD_TURTLE_WEIGHT = 2;
	/** The worn Shell (the mod's): chest armour 3, toughness 1, 100 uses, unrepairable. */
	static final int SHELL_DURABILITY = 100, SHELL_DEFENCE = 3, SHELL_ENCHANT = 12;
	static final float SHELL_TOUGHNESS = 1.0F;

	public static SoundEvent BITE, DIG, HURT, IDLE, MUD_SPLAT, ROAR, DEATH, SHELL_CRACK, SHELL_EQUIP, SHELL_HIT, SNIFF, SPIN, STEP;
	public static SimpleParticleType MUD, MUD_SHARD, SLIMY_SMOKE, DRY_DUST_SMOKE, SHELL_SHARD, MUD_SPLASH;

	private Gritshells() {
	}

	public static Identifier id(String path) {
		return JaymosKingdoms.id(path);
	}

	public static void register() {
		BITE = sound("gritshell.bite");
		DIG = sound("gritshell.dig");
		HURT = sound("gritshell.hurt");
		IDLE = sound("gritshell.idle");
		MUD_SPLAT = sound("gritshell.mud");
		ROAR = sound("gritshell.roar");
		DEATH = sound("gritshell.death");
		SHELL_CRACK = sound("gritshell.shell_crack");
		SHELL_EQUIP = sound("gritshell.shell_equip");
		SHELL_HIT = sound("gritshell.shell_hit");
		SNIFF = sound("gritshell.sniff");
		SPIN = sound("gritshell.spin");
		STEP = sound("gritshell.step");
		MUD = particle("gritshell_mud");
		MUD_SHARD = particle("gritshell_mud_shard");
		SLIMY_SMOKE = particle("gritshell_slimy_smoke");
		DRY_DUST_SMOKE = particle("gritshell_dry_dust_smoke");
		SHELL_SHARD = particle("gritshell_shell_shard");
		MUD_SPLASH = particle("gritshell_mud_splash");

		GRITSHELL = Beasts.type("gritshell", EntityType.Builder.of(Gritshell::new, MobCategory.MONSTER).sized(2.2F, 2.5F).eyeHeight(1.25F)
			.clientTrackingRange(10), Gritshell.createAttributes());
		OLD_TURTLE = Beasts.type("old_turtle", EntityType.Builder.of(OldTurtle::new, MobCategory.MONSTER).sized(2.2F, 2.5F).clientTrackingRange(10),
			OldTurtle.createAttributes());
		ResourceKey<EntityType<?>> mudKey = ResourceKey.create(Registries.ENTITY_TYPE, id("gritshell_mud"));
		MUD_BALL = Registry.register(BuiltInRegistries.ENTITY_TYPE, mudKey, EntityType.Builder.<MudBall>of(MudBall::new, MobCategory.MISC)
			.sized(0.4F, 0.4F).clientTrackingRange(6).updateInterval(10).build(mudKey));

		SCUTE = item("gritshell_scute", new Item.Properties());
		// the meat a gritshell's or old turtle's carcass is butchered for (Jaymo's Kitchen's corpses: tag jaymoskitchen:butchered); mutton's food
		TURTLE_MEAT = item("turtle_meat", new Item.Properties().food(net.minecraft.world.food.Foods.MUTTON));
		COOKED_TURTLE_MEAT = item("cooked_turtle_meat", new Item.Properties().food(net.minecraft.world.food.Foods.COOKED_MUTTON));
		CORE_BLOCK = block("morning_star_core", CoreBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BROWN).sound(SoundType.MUD)
			.strength(1.0F, 10.0F).pushReaction(PushReaction.IMMOVEABLE).noOcclusion());
		ResourceKey<Item> coreKey = ResourceKey.create(Registries.ITEM, id("morning_star_core"));
		CORE = Registry.register(BuiltInRegistries.ITEM, coreKey, new BlockItem(CORE_BLOCK, new Item.Properties().setId(coreKey).useBlockDescriptionPrefix()));
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID, id("gritshell_shell"));
		ArmorMaterial shell = new ArmorMaterial(SHELL_DURABILITY, ArmorMaterials.makeDefense(0, 0, SHELL_DEFENCE, 0, SHELL_DEFENCE), SHELL_ENCHANT,
			BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SHELL_EQUIP), SHELL_TOUGHNESS, 0.0F, SHELL_REPAIR, asset);
		SHELL = item("gritshell_shell", new Item.Properties().humanoidArmor(shell, ArmorType.CHESTPLATE).durability(SHELL_DURABILITY).stacksTo(1));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			output.accept(SCUTE);
			output.accept(CORE);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(output -> {
			output.accept(TURTLE_MEAT);
			output.accept(COOKED_TURTLE_MEAT);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> output.accept(SHELL));

		Registry.register(BuiltInRegistries.FEATURE_TYPE, id("gritshell_mud_pit"), MudPit.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.tag(HAS_PIT), GenerationStep.Decoration.SURFACE_STRUCTURES,
			ResourceKey.create(Registries.PLACED_FEATURE, id("gritshell_mud_pit")));
		SpawnPlacements.register(OLD_TURTLE, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, OldTurtle::checkSpawn);
		BiomeModifications.addSpawn(BiomeSelectors.tag(HAS_OLD_TURTLE), MobCategory.MONSTER, OLD_TURTLE, OLD_TURTLE_WEIGHT, 1, 1);

		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel server && state.is(Blocks.MUD)) {
				Gritshell.mudBroken(server, player, pos);
			}
		});
		Mudding.register();
		ShellHiding.register();
	}

	private static SoundEvent sound(String name) {
		Identifier id = id(name);
		return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
	}

	private static SimpleParticleType particle(String name) {
		return Registry.register(BuiltInRegistries.PARTICLE_TYPE, id(name), FabricParticleTypes.simple(false));
	}

	private static Item item(String name, Item.Properties properties) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
	}

	private static <B extends net.minecraft.world.level.block.Block> B block(String name, java.util.function.Function<BlockBehaviour.Properties, B> make,
		BlockBehaviour.Properties properties) {
		ResourceKey<net.minecraft.world.level.block.Block> key = ResourceKey.create(Registries.BLOCK, id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}
}
