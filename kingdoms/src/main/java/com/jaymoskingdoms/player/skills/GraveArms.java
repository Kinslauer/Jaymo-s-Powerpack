package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.forms.Forms;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The grave knight's things (RPG classes patch 6): the grave altar ({@link GraveAltarBlock}, K0), the carving stone
 * ({@link CarvingStoneBlock}) and what it does, and the grave plate (K11).
 * <ul>
 * <li><b>Rune-carved blades</b> (K2): at the carving stone, a grave knight fuses {@link #BLADE_RUNES} of their path's runes from
 * the Runes mod ({@link #RUNES}: a healing rune for blood, a frost rune for frost, a soul rune for plague) into the sword or axe in
 * their hand. The blade stays the item it was, with its own name, enchantments and wear: the carving is a component on the stack
 * ({@link #CARVED}, shown in its tooltip, with a glint). A blade carved for the knight's own path is the path's focus: the path's
 * harm through it is {@link #FOCUS_POWER} times as great ({@link #power}). Carving it again with another path's runes changes
 * it.</li>
 * <li><b>Grave plate</b> (K11): heavy armour (helm, cuirass, greaves, sabatons), forged from steel on Jaymo's Tinkering's
 * Smithing Anvil (its forging lists, by reflection as {@link LodgeArmour} reaches them), never in the grid; graded like the
 * other steel plate ({@code Armory.STEEL_PLATE}). At the carving stone {@link #PLATE_RUNES} of a path's runes finish a piece in
 * that path's look (sanguine, rimed or blighted), keeping its forging grade, gems, enchantments and wear. All four pieces in the
 * knight's own finish make the path's harm {@link #SET_POWER} times as great. The pictures, worn layers and
 * raised pieces (drawn by the client's {@code ArmoryLayer}) come from {@code tools/rpg_art/grave.py}.</li>
 * </ul>
 */
public final class GraveArms {
	/** The runes a blade's carving takes, and a plate piece's finish. */
	static final int BLADE_RUNES = 4, PLATE_RUNES = 2;
	/** A blade carved for the knight's path, held: its path's harm this many times as great. All four pieces of the path's finish worn: this many. */
	static final float FOCUS_POWER = 1.25F, SET_POWER = 1.15F;
	/** The Runes mod's rune for each path (by id: Kingdoms runs without the mod, and then nothing can be carved). */
	static final Map<String, Identifier> RUNES = Map.of(
		GraveKnight.BLOOD, Identifier.fromNamespaceAndPath("runes", "healing_stone"),
		GraveKnight.FROST, Identifier.fromNamespaceAndPath("runes", "frost_stone"),
		GraveKnight.PLAGUE, Identifier.fromNamespaceAndPath("runes", "soul_stone"));
	/** The plate's pieces (head, chest, legs, feet) and its three finishes (the paths, in {@link GraveKnight#PATHS} order). */
	static final String[] PIECES = {"helm", "cuirass", "greaves", "sabatons"};
	/** The plate's numbers, as steel plate's: durability, defence (boots, leggings, chest, helmet), enchantability, toughness, knockback resistance. */
	static final int DURABILITY = 30, ENCHANT = 10;
	static final int[] DEFENCE = {3, 6, 7, 3};
	static final float TOUGHNESS = 2.5F, KNOCKBACK = 0.05F;
	/** The anvil: steel ingots each piece takes (head, chest, legs, feet), as vanilla's armour does. */
	static final int[] INGOTS = {5, 8, 7, 4};
	static final TagKey<net.minecraft.world.item.Item> STEEL_INGOTS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel"));

	/** The carving on a blade: the path whose runes are in it. */
	public static DataComponentType<String> CARVED;
	public static Block ALTAR, CARVING_STONE;
	public static Item ALTAR_ITEM, CARVING_STONE_ITEM;
	/** The plate: unfinished, then by finish ({@link GraveKnight#PATHS} order); each head, chest, legs, feet. */
	public static final Item[] PLATE = new Item[4];
	public static final Item[][] FINISHED = new Item[3][4];
	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

	private static @Nullable MethodHandle bake;
	private static boolean lookedForBake;

	private GraveArms() {
	}

	public static void register() {
		CARVED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKingdoms.id("grave_carving"),
			DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
		ALTAR = block("grave_altar", GraveAltarBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(4.0F, 1200.0F)
			.sound(SoundType.POLISHED_DEEPSLATE).requiresCorrectToolForDrops().lightLevel(s -> 3));
		CARVING_STONE = block("carving_stone", CarvingStoneBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(2.5F, 6.0F)
			.sound(SoundType.STONE).requiresCorrectToolForDrops());
		ALTAR_ITEM = item("grave_altar", p -> new BlockItem(ALTAR, p.useBlockDescriptionPrefix().rarity(Rarity.UNCOMMON)));
		CARVING_STONE_ITEM = item("carving_stone", p -> new BlockItem(CARVING_STONE, p.useBlockDescriptionPrefix()));
		ArmorMaterial plain = material("grave_plate");
		for (int slot = 0; slot < 4; slot++) {
			int s = slot;
			PLATE[slot] = item("grave_" + PIECES[slot], p -> new Item(p.humanoidArmor(plain, TYPES[s])));
		}
		for (int f = 0; f < 3; f++) {
			String path = GraveKnight.PATHS.get(f);
			ArmorMaterial finish = material("grave_" + path);
			for (int slot = 0; slot < 4; slot++) {
				int s = slot;
				FINISHED[f][slot] = item("grave_" + path + "_" + PIECES[slot], p -> new Item(p.humanoidArmor(finish, TYPES[s]).rarity(Rarity.UNCOMMON)));
			}
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			output.accept(ALTAR_ITEM);
			output.accept(CARVING_STONE_ITEM);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			for (Item item : PLATE) {
				output.accept(item);
			}
			for (Item[] finish : FINISHED) {
				for (Item item : finish) {
					output.accept(item);
				}
			}
		});
		forging();
	}

	private static ArmorMaterial material(String asset) {
		return new ArmorMaterial(DURABILITY, ArmorMaterials.makeDefense(DEFENCE[0], DEFENCE[1], DEFENCE[2], DEFENCE[3], DEFENCE[2]), ENCHANT,
			SoundEvents.ARMOR_EQUIP_IRON, TOUGHNESS, KNOCKBACK, STEEL_INGOTS, ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(asset)));
	}

	private static Item item(String name, Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key)));
	}

	private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
	}

	// ---- reading (both sides) ---------------------------------------------------------------------------------------------------

	/** Whether {@code stack} is a sword or an axe (what a grave knight fights with and carves). */
	public static boolean blade(ItemStack stack) {
		return !stack.isEmpty() && (stack.is(Forms.BLADES) || stack.is(Forms.AXES)) && !stack.is(Forms.BLUNT_WEAPONS);
	}

	/** The path whose runes are carved into {@code stack}, or null. */
	public static @Nullable String carved(ItemStack stack) {
		return CARVED == null || stack.isEmpty() ? null : stack.get(CARVED);
	}

	/** The path {@code stack}'s runes belong to (one of {@link #RUNES}), or null. */
	public static @Nullable String runePath(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		for (Map.Entry<String, Identifier> e : RUNES.entrySet()) {
			if (e.getValue().equals(id)) {
				return e.getKey();
			}
		}
		return null;
	}

	/** A plate piece: its slot (0 head to 3 feet) and finish (a path, or null unfinished). */
	public record Piece(int slot, @Nullable String finish) {
	}

	/** The grave plate piece {@code stack} is, or null. */
	public static @Nullable Piece piece(ItemStack stack) {
		if (stack.isEmpty() || PLATE[0] == null) {
			return null;
		}
		for (int slot = 0; slot < 4; slot++) {
			if (stack.is(PLATE[slot])) {
				return new Piece(slot, null);
			}
			for (int f = 0; f < 3; f++) {
				if (stack.is(FINISHED[f][slot])) {
					return new Piece(slot, GraveKnight.PATHS.get(f));
				}
			}
		}
		return null;
	}

	/** Whether the carving stone takes {@code stack}: a sword, an axe or a piece of grave plate. */
	static boolean carvable(ItemStack stack) {
		return blade(stack) || piece(stack) != null;
	}

	/** Whether {@code player} wears all four pieces of {@code path}'s finish. */
	static boolean fullSet(Player player, String path) {
		for (int slot = 0; slot < 4; slot++) {
			Piece piece = piece(player.getItemBySlot(SLOTS[slot]));
			if (piece == null || !path.equals(piece.finish())) {
				return false;
			}
		}
		return true;
	}

	/** How strong {@code player}'s path harm is: their path's carved blade in hand, and its full finish worn. */
	static float power(Player player) {
		String path = GraveKnight.path(player);
		if (path == null) {
			return 1.0F;
		}
		float power = path.equals(carved(player.getMainHandItem())) ? FOCUS_POWER : 1.0F;
		return fullSet(player, path) ? power * SET_POWER : power;
	}

	// ---- the carving stone ------------------------------------------------------------------------------------------------------

	/** {@code knight} uses the carving stone at {@code pos} with a blade or a plate piece in hand and runes in the other. */
	static void carve(ServerPlayer knight, ServerLevel level, BlockPos pos) {
		ItemStack held = knight.getMainHandItem();
		ItemStack runes = knight.getOffhandItem();
		String rune = runePath(runes);
		if (rune == null || knight.getCooldowns().isOnCooldown(held)) {
			return;
		}
		if (!GraveKnight.sworn(knight)) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.grave.carve_not_knight");
			return;
		}
		String path = GraveKnight.path(knight);
		if (path == null) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.grave.carve_no_path");
			return;
		}
		if (!path.equals(rune)) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.grave.carve_wrong_rune");
			return;
		}
		Piece piece = piece(held);
		int need = piece != null ? PLATE_RUNES : BLADE_RUNES;
		if (piece != null ? path.equals(piece.finish()) : path.equals(carved(held))) {
			GraveKnight.tell(knight, "message.jaymoskingdoms.grave.carve_done_already");
			return;
		}
		if (runes.getCount() < need && !knight.isCreative()) {
			knight.sendOverlayMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.grave.carve_runes", need));
			return;
		}
		ItemStack made;
		if (piece != null) {
			// the next piece is a new item: everything the old one had comes with it, and a forged piece is baked again
			made = held.transmuteCopy(FINISHED[GraveKnight.PATHS.indexOf(path)][piece.slot()], 1);
			rebake(made);
		} else {
			made = held.copy();
			made.set(CARVED, path);
			made.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		}
		if (!knight.isCreative()) {
			runes.shrink(need);
		}
		knight.setItemInHand(InteractionHand.MAIN_HAND, made);
		knight.getCooldowns().addCooldown(made, 10);
		int colour = GraveKnight.colour(path);
		Vec3 top = Vec3.atCenterOf(pos).add(0.0, 0.6, 0.0);
		Fx.sigil(level, top, 0.9F, colour, 30);
		level.sendParticles(Fx.rune(colour, 0.8F), top.x, top.y + 0.2, top.z, 10, 0.25, 0.15, 0.25, 0.02);
		level.playSound(null, pos, SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.8F, 0.8F);
		level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.8F, 0.6F);
	}

	/** Jaymo's Tinkering's {@code Grades.bake} on {@code stack} (its grade's numbers and its gems' on the new item), when Powers is here. */
	private static void rebake(ItemStack stack) {
		if (!lookedForBake) {
			lookedForBake = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					bake = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.tinkering.smithing.Grades"), "bake",
						MethodType.methodType(void.class, ItemStack.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("GraveArms: couldn't reach Jaymo's Tinkering's grades; a finished piece keeps its old numbers", e);
				}
			}
		}
		if (bake != null) {
			try {
				bake.invoke(stack);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("GraveArms: couldn't bake a finished piece", e);
			}
		}
	}

	// ---- the Smithing Anvil (Jaymo's Tinkering, by reflection) ------------------------------------------------------------------

	/** The four unfinished pieces, in steel, onto the anvil's forging lists. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private static void forging() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> forging = Class.forName("com.jaymospowers.tinkering.smithing.Forging");
			Class<?> option = Class.forName("com.jaymospowers.tinkering.smithing.Forging$Option");
			Class<? extends Enum> molten = (Class<? extends Enum>) Class.forName("com.jaymospowers.tinkering.smeltery.Molten");
			var make = option.getConstructor(String.class, ItemStack.class, molten, int.class, int.class);
			var hitsFor = forging.getMethod("hitsFor", int.class);
			Object steel = Enum.valueOf(molten, "STEEL");
			Supplier<List<Object>> provider = () -> {
				List<Object> out = new ArrayList<>();
				try {
					for (int slot = 0; slot < 4; slot++) {
						String path = BuiltInRegistries.ITEM.getKey(PLATE[slot]).getPath();
						// (the metal is the id's last part, so the blueprint's shape is "grave/<piece>": Blueprints.shape)
						out.add(make.newInstance("grave/" + path + "/steel", new ItemStack(PLATE[slot]), steel, INGOTS[slot], hitsFor.invoke(null, INGOTS[slot])));
					}
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("GraveArms: couldn't make the anvil's grave plate", e);
				}
				return out;
			};
			((List<Object>) forging.getField("PROVIDERS").get(null)).add(provider);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("GraveArms: couldn't reach Jaymo's Tinkering's forging lists; grave plate can't be forged", e);
		}
	}
}
