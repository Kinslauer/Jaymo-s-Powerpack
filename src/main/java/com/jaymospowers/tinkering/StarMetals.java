package com.jaymospowers.tinkering;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.tinkering.smeltery.Melting;
import com.jaymospowers.tinkering.smeltery.Molten;
import java.util.EnumMap;
import java.util.Map;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTabOutput;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * The great crater's two metals (Black Panther port, rows D5, D2, A18). Ported in idea from the Black Panther Mod's crystal
 * spire ore and anti-magic metal (Riley, CC0 1.0, {@code licenses/black-panther-mod/}); names, looks and rules are ours.
 * <ul>
 * <li><b>Glimmer</b> (D5): its ore grows only in the crystal spires of a great crater ({@link GreatCraterFeature}) and needs a
 * diamond-tier pick. It melts one ore to one ingot, and the ingot casts and forges like any metal: diamond-tier, past star
 * metal, short of steel's lasting. The Rig Forge's second tier is paid in it.</li>
 * <li><b>Null iron</b> (A18): one heart lies in each great crater's meteor stone and needs a netherite-tier pick (a steel
 * one). It melts to {@link #HEART_INGOTS} ingots. Tools of it are netherite-tier and Nulling ({@link #nulling}); its armour
 * is forged on the Smithing Anvil and turns magic away ({@link #taken}): each piece worn takes {@link #WARD_SHARE} of magic,
 * wither and hellfire and {@link #PHYSICAL_SHARE} of any other blow, so a full set is immune to the first and cuts the second
 * by 35%. A full set also keeps the Wither off its wearer. Its greatsword is the Tinkers cleaver cast in null iron.</li>
 * </ul>
 * No grid or furnace recipe for either: the smeltery only.
 */
public final class StarMetals {
	/** Ingots a null iron heart melts to. */
	static final int HEART_INGOTS = 8;
	/** Each worn piece of null iron armour turns aside this share of what it wards (magic, wither, hellfire), and of any other blow. */
	static final float WARD_SHARE = 0.25F, PHYSICAL_SHARE = 0.0875F;
	/** Null iron armour: durability multiplier (netherite 37), points (helmet, chestplate, leggings, boots), toughness, knockback. */
	static final int NULL_IRON_DURABILITY = 40;
	static final int[] NULL_IRON_DEFENSE = {3, 8, 6, 3};
	static final float NULL_IRON_TOUGHNESS = 3.0F, NULL_IRON_KNOCKBACK = 0.15F;
	/** How often a full null iron set clears the Wither off its wearer (ticks). */
	static final int WITHER_CHECK = 10;

	/** What null iron armour wards wholly: magic, wither and hellfire (the tag, so Kingdoms' spells and the demon pact can add theirs). */
	public static final TagKey<DamageType> WARDS = TagKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("null_iron_wards"));
	public static final ResourceKey<PlacedFeature> GREAT_CRATER = ResourceKey.create(Registries.PLACED_FEATURE, JaymosPowers.id("great_crater"));

	public static Block GLIMMER_ORE, NULL_IRON_HEART;
	public static Item GLIMMER_INGOT, NULL_IRON_INGOT;
	public static final Item[] NULL_IRON_ARMOUR = new Item[4];

	private StarMetals() {
	}

	static void register() {
		GLIMMER_ORE = Tinkering.block("glimmer_ore", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(5.0F, 6.0F).sound(SoundType.AMETHYST).lightLevel(state -> 5)
			.requiresCorrectToolForDrops());
		NULL_IRON_HEART = Tinkering.block("null_iron_heart", Block::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_GRAY)
			.instrument(NoteBlockInstrument.BASEDRUM).strength(30.0F, 1200.0F).sound(SoundType.ANCIENT_DEBRIS)
			.pushReaction(PushReaction.IMMOVEABLE).requiresCorrectToolForDrops());
		GLIMMER_INGOT = Tinkering.item("glimmer_ingot", Item::new, p -> p.rarity(Rarity.UNCOMMON));
		NULL_IRON_INGOT = Tinkering.item("null_iron_ingot", Item::new, p -> p.rarity(Rarity.RARE).fireResistant());
		Tinkering.ALLOY_INGOTS.put(Molten.GLIMMER, GLIMMER_INGOT);
		Tinkering.ALLOY_INGOTS.put(Molten.NULL_IRON, NULL_IRON_INGOT);
		TinkerMaterial.own(TinkerMaterial.GLIMMER, 1, GLIMMER_INGOT);
		TinkerMaterial.own(TinkerMaterial.NULL_IRON, 1, NULL_IRON_INGOT);
		Melting.craterOres(Molten.GLIMMER, 1, GLIMMER_ORE.asItem());
		Melting.craterOres(Molten.NULL_IRON, HEART_INGOTS, NULL_IRON_HEART.asItem());
		registerArmour();
		Registry.register(BuiltInRegistries.FEATURE_TYPE, JaymosPowers.id("great_crater"), GreatCraterFeature.CODEC);
		BiomeModifications.addFeature(BiomeSelectors.foundInOverworld()
				.and(BiomeSelectors.tag(BiomeTags.IS_OCEAN).negate())
				.and(BiomeSelectors.tag(BiomeTags.IS_DEEP_OCEAN).negate())
				.and(BiomeSelectors.tag(BiomeTags.IS_RIVER).negate())
				.and(BiomeSelectors.tag(BiomeTags.IS_BEACH).negate()),
			GenerationStep.Decoration.VEGETAL_DECORATION, GREAT_CRATER);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % WITHER_CHECK != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (pieces(player) == 4 && player.hasEffect(MobEffects.WITHER)) {
					player.removeEffect(MobEffects.WITHER);
				}
			}
		});
	}

	private static void registerArmour() {
		Map<ArmorType, Integer> defense = new EnumMap<>(ArmorType.class);
		ArmorType[] types = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
		for (int i = 0; i < 4; i++) {
			defense.put(types[i], NULL_IRON_DEFENSE[i]);
		}
		defense.put(ArmorType.BODY, NULL_IRON_DEFENSE[1]);
		TagKey<Item> repairs = TagKey.create(Registries.ITEM, JaymosPowers.id("repairs_null_iron_armor"));
		ResourceKey<EquipmentAsset> asset = ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosPowers.id("null_iron"));
		ArmorMaterial material = new ArmorMaterial(NULL_IRON_DURABILITY, defense, 10, SoundEvents.ARMOR_EQUIP_NETHERITE, NULL_IRON_TOUGHNESS,
			NULL_IRON_KNOCKBACK, repairs, asset);
		String[] names = {"helmet", "chestplate", "leggings", "boots"};
		for (int i = 0; i < 4; i++) {
			ArmorType type = types[i];
			NULL_IRON_ARMOUR[i] = Tinkering.item("null_iron_" + names[i], Item::new, p -> p.humanoidArmor(material, type).fireResistant());
		}
	}

	/** Puts the crater's blocks and metals in the Tinkering tab. */
	static void creative(FabricCreativeModeTabOutput output) {
		output.accept(GLIMMER_ORE);
		output.accept(NULL_IRON_HEART);
		for (Item piece : NULL_IRON_ARMOUR) {
			output.accept(piece);
		}
	}

	/** How many pieces of null iron armour {@code wearer} has on. */
	public static int pieces(LivingEntity wearer) {
		if (NULL_IRON_ARMOUR[0] == null) {
			return 0;
		}
		int n = 0;
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (int i = 0; i < 4; i++) {
			if (wearer.getItemBySlot(slots[i]).is(NULL_IRON_ARMOUR[i])) {
				n++;
			}
		}
		return n;
	}

	/** {@code amount} of harm from {@code source} after the null iron armour {@code wearer} has on. */
	public static float taken(LivingEntity wearer, DamageSource source, float amount) {
		if (amount <= 0.0F) {
			return amount;
		}
		int n = pieces(wearer);
		if (n == 0) {
			return amount;
		}
		if (source.is(WARDS)) {
			return amount * Math.max(0.0F, 1.0F - n * WARD_SHARE);
		}
		if (source.is(DamageTypeTags.BYPASSES_ARMOR) || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_FALL)
			|| source.is(DamageTypeTags.IS_DROWNING) || source.is(DamageTypeTags.IS_FREEZING) || source.is(DamageTypeTags.IS_EXPLOSION)) {
			return amount;
		}
		return amount * (1.0F - n * PHYSICAL_SHARE);
	}

	/** Nulling: a blow takes one magic boon off what it hits (its strongest helpful effect), with a dull ring. */
	static void nulling(LivingEntity target, ServerLevel level) {
		MobEffectInstance best = null;
		for (MobEffectInstance e : target.getActiveEffects()) {
			Holder<MobEffect> effect = e.getEffect();
			if (effect.value().isBeneficial() && (best == null || e.getAmplifier() > best.getAmplifier())) {
				best = e;
			}
		}
		if (best == null) {
			return;
		}
		target.removeEffect(best.getEffect());
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.PLAYERS, 0.8F, 0.5F);
	}
}
