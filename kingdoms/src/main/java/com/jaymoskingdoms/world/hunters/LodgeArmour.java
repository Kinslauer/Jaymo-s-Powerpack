package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Tailors;
import com.jaymoskingdoms.world.hunters.HunterLodges.Lodge;
import com.jaymoskingdoms.money.Money;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorMaterials;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * The four hunter lodges' armour (RPG classes, patch 2, row W8), each lodge's set in three grades: journeyman, adept and
 * master ({@link Grade}). The way a lodge fights sets its weight:
 * <ul>
 * <li>Glassmere's cloth (hood, robe, breeches, shoes) and Redthorn's leathers (cap, jerkin, leggings, boots) are light
 * armour, sewn: the journeyman pieces in the crafting grid, the better grades at a tailor ({@link Tailors}), who takes the
 * piece and its cloth or hide and names a fee in silver.</li>
 * <li>Greyfell's mail (coif, hauberk, chausses, boots) is medium armour and Ironbarrow's plate (helm, cuirass, greaves,
 * sabatons) heavy: the journeyman pieces are forged on Jaymo's Tinkering's Smithing Anvil from iron and steel (its forging
 * lists, reached by reflection as {@link RaidingAxes} reaches them, so Kingdoms runs without Powers), the better grades
 * hammered on there: sneak and use the anvil with the piece in hand and the metal in the other.</li>
 * </ul>
 * Only one of the lodge ({@link HunterLodges#of}) is shown how to raise its armour past journeyman. The full master set, worn
 * by one of the lodge, gives the lodge's gift ({@link HunterLodges}). An upgraded piece keeps what it had: its forging grade,
 * its gems and glyph stones, its enchantments and its wear. Pieces that aren't forged still take glyph stones and gems
 * ({@link GlyphStones}): an adept piece one, a master piece two ({@link #SOCKETS}).
 * <p>
 * Their pictures, worn layers and raised pieces (drawn by the client's {@code ArmoryLayer}) come from
 * {@code tools/rpg_art/lodges.py}.
 */
public final class LodgeArmour {
	/** A grade of lodge armour. */
	public enum Grade {
		JOURNEYMAN("journeyman"), ADEPT("adept"), MASTER("master");

		public final String id;

		Grade(String id) {
			this.id = id;
		}
	}

	/** The pieces' names, per lodge in {@link Lodge} order: head, chest, legs, feet. */
	static final String[][] PIECES = {{"hood", "robe", "breeches", "shoes"}, {"cap", "jerkin", "leggings", "boots"},
		{"helm", "cuirass", "greaves", "sabatons"}, {"coif", "hauberk", "chausses", "boots"}};
	/** Defence (boots, leggings, chest, helmet) per lodge, then grade. */
	static final int[][][] DEFENCE = {
		{{1, 2, 3, 1}, {1, 3, 4, 2}, {2, 4, 5, 2}},
		{{1, 3, 4, 1}, {2, 3, 5, 2}, {2, 4, 6, 2}},
		{{2, 5, 6, 2}, {3, 6, 7, 3}, {3, 6, 8, 3}},
		{{1, 4, 5, 2}, {2, 5, 6, 2}, {2, 5, 7, 3}}};
	/** Durability multiplier per lodge, then grade. */
	static final int[][] DURABILITY = {{7, 10, 14}, {8, 11, 15}, {15, 22, 30}, {15, 20, 26}};
	/** Enchantability per lodge (cloth takes it best, plate worst). */
	static final int[] ENCHANT = {22, 16, 9, 12};
	/** Toughness per lodge, then grade; knockback resistance a piece of Ironbarrow's master plate. */
	static final float[][] TOUGHNESS = {{0.0F, 0.0F, 0.5F}, {0.0F, 0.0F, 0.5F}, {0.0F, 1.0F, 2.5F}, {0.0F, 0.5F, 1.0F}};
	static final float IRONBARROW_KNOCKBACK = 0.05F;
	/** Sockets an unforged piece has (a forged one has its forging grade's): per grade. */
	static final int[] SOCKETS = {0, 1, 2};
	/** The anvil: ingots a forged journeyman piece takes (head, chest, legs, feet), as vanilla's armour does. */
	static final int[] INGOTS = {5, 8, 7, 4};
	/** How many of the upgrade's material go into one piece, per lodge, then step (to adept, to master). */
	static final int[][] MATERIAL_COUNT = {{4, 4}, {4, 2}, {4, 3}, {3, 2}};
	/** The tailor's cheapest fee for an upgrade in silver (to adept, to master); each tailor adds their own rate ({@link Tailors#price}). */
	static final int[] TAILOR_FEE = {4, 8};

	/** Every piece: lodge, grade, slot (head, chest, legs, feet). */
	public static final Item[][][] ITEMS = new Item[Lodge.values().length][Grade.values().length][4];
	private static final ArmorType[] TYPES = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	static final TagKey<Item> STEEL_INGOTS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "ingots/steel"));
	static final Identifier SILVER_STEEL = Identifier.fromNamespaceAndPath("jaymospowers", "silver_steel_ingot");

	private static @Nullable MethodHandle bake;
	private static boolean lookedForBake;

	private LodgeArmour() {
	}

	public static void register() {
		for (Lodge lodge : Lodge.values()) {
			for (Grade grade : Grade.values()) {
				ArmorMaterial material = material(lodge, grade);
				for (int slot = 0; slot < 4; slot++) {
					String id = lodge.id + "_" + grade.id + "_" + PIECES[lodge.ordinal()][slot];
					ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(id));
					ITEMS[lodge.ordinal()][grade.ordinal()][slot] = Registry.register(BuiltInRegistries.ITEM, key,
						new Item(new Item.Properties().setId(key).humanoidArmor(material, TYPES[slot])));
				}
			}
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.CHAINMAIL_BOOTS;
			for (Item[][] lodge : ITEMS) {
				for (Item[] grade : lodge) {
					for (Item item : grade) {
						output.insertAfter(after, item);
						after = item;
					}
				}
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(entity instanceof Villager tailor) || !Tailors.is(tailor) || !tailor.isAlive()) {
				return InteractionResult.PASS;
			}
			Piece piece = piece(player.getMainHandItem());
			if (piece == null || !piece.lodge().light || piece.grade() == Grade.MASTER || !material(piece, player.getOffhandItem())) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
				atTailor(sp, level, tailor, piece);
			}
			return InteractionResult.SUCCESS;
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isSecondaryUseActive() || player.isSpectator()
				|| !anvil(world.getBlockState(hit.getBlockPos()).getBlock())) {
				return InteractionResult.PASS;
			}
			Piece piece = piece(player.getMainHandItem());
			if (piece == null || piece.lodge().light || piece.grade() == Grade.MASTER || !material(piece, player.getOffhandItem())) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
				atAnvil(sp, level, hit.getBlockPos(), piece);
			}
			return InteractionResult.SUCCESS;
		});
		forging();
	}

	private static ArmorMaterial material(Lodge lodge, Grade grade) {
		int[] d = DEFENCE[lodge.ordinal()][grade.ordinal()];
		Holder<SoundEvent> sound = switch (lodge) {
			case GLASSMERE, REDTHORN -> SoundEvents.ARMOR_EQUIP_LEATHER;
			case GREYFELL -> SoundEvents.ARMOR_EQUIP_CHAIN;
			case IRONBARROW -> SoundEvents.ARMOR_EQUIP_IRON;
		};
		TagKey<Item> repairs = switch (lodge) {
			case GLASSMERE, REDTHORN -> ItemTags.REPAIRS_LEATHER_ARMOR;
			case GREYFELL -> ItemTags.REPAIRS_CHAIN_ARMOR;
			case IRONBARROW -> ItemTags.REPAIRS_IRON_ARMOR;
		};
		float knockback = lodge == Lodge.IRONBARROW && grade == Grade.MASTER ? IRONBARROW_KNOCKBACK : 0.0F;
		return new ArmorMaterial(DURABILITY[lodge.ordinal()][grade.ordinal()], ArmorMaterials.makeDefense(d[0], d[1], d[2], d[3], d[2]),
			ENCHANT[lodge.ordinal()], sound, TOUGHNESS[lodge.ordinal()][grade.ordinal()], knockback, repairs,
			ResourceKey.create(EquipmentAssets.ROOT_ID, JaymosKingdoms.id(lodge.id + "_" + grade.id)));
	}

	/** One lodge piece: its lodge, grade and slot (0 head to 3 feet). */
	public record Piece(Lodge lodge, Grade grade, int slot) {
	}

	/** The lodge piece {@code stack} is, or null. */
	public static @Nullable Piece piece(ItemStack stack) {
		if (stack.isEmpty() || ITEMS[0][0][0] == null) {
			return null;
		}
		for (Lodge lodge : Lodge.values()) {
			for (Grade grade : Grade.values()) {
				for (int slot = 0; slot < 4; slot++) {
					if (stack.is(ITEMS[lodge.ordinal()][grade.ordinal()][slot])) {
						return new Piece(lodge, grade, slot);
					}
				}
			}
		}
		return null;
	}

	/** Whether {@code player} wears all four of {@code lodge}'s master pieces. */
	public static boolean fullMaster(Player player, Lodge lodge) {
		if (ITEMS[0][0][0] == null) {
			return false;
		}
		for (int slot = 0; slot < 4; slot++) {
			if (!player.getItemBySlot(SLOTS[slot]).is(ITEMS[lodge.ordinal()][Grade.MASTER.ordinal()][slot])) {
				return false;
			}
		}
		return true;
	}

	/** The sockets an unforged {@code stack} has: a lodge piece by its grade ({@link #SOCKETS}); -1 when it isn't one. */
	static int sockets(ItemStack stack) {
		Piece piece = piece(stack);
		return piece == null ? -1 : SOCKETS[piece.grade().ordinal()];
	}

	// ---- upgrading --------------------------------------------------------------------------------------------------------------

	/** Whether {@code off} is what raises {@code piece} to its next grade (enough of it). */
	static boolean material(Piece piece, ItemStack off) {
		int step = piece.grade().ordinal();
		if (step >= 2 || off.isEmpty() || off.getCount() < MATERIAL_COUNT[piece.lodge().ordinal()][step]) {
			return false;
		}
		return switch (piece.lodge()) {
			case GLASSMERE -> off.is(step == 0 ? Items.LAPIS_LAZULI : Items.AMETHYST_SHARD);
			case REDTHORN -> off.is(step == 0 ? Items.RABBIT_HIDE : Items.ARMADILLO_SCUTE);
			case GREYFELL, IRONBARROW -> step == 0 ? off.is(STEEL_INGOTS) : BuiltInRegistries.ITEM.getKey(off.getItem()).equals(SILVER_STEEL);
		};
	}

	/** {@code piece} raised a grade: the next grade's item, keeping everything the old one had; a forged piece is baked again. */
	private static ItemStack raised(ItemStack held, Piece piece) {
		Item next = ITEMS[piece.lodge().ordinal()][piece.grade().ordinal() + 1][piece.slot()];
		ItemStack made = held.transmuteCopy(next, 1);
		rebake(made);
		return made;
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
					JaymosKingdoms.LOGGER.warn("LodgeArmour: couldn't reach Jaymo's Tinkering's grades; a raised piece keeps its old numbers", e);
				}
			}
		}
		if (bake != null) {
			try {
				bake.invoke(stack);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("LodgeArmour: couldn't bake a raised piece", e);
			}
		}
	}

	/** A light piece and its cloth or hide handed to a tailor: one of the lodge pays the fee and has it back a grade finer. */
	private static void atTailor(ServerPlayer player, ServerLevel level, Villager tailor, Piece piece) {
		if (HunterLodges.of(player) != piece.lodge()) {
			Speech.tell(level, tailor, player, Component.translatable("tailor.jaymoskingdoms.lodge.not_yours"), Speech.WHITE);
			return;
		}
		int fee = Tailors.price(tailor, player, TAILOR_FEE[piece.grade().ordinal()]);
		if (!Money.canPay(player, Money.worth(fee))) {
			Speech.tell(level, tailor, player, Component.translatable("tailor.jaymoskingdoms.cant_pay", fee), Speech.WHITE);
			return;
		}
		Money.chargeUpTo(player, Money.worth(fee));
		player.getOffhandItem().shrink(MATERIAL_COUNT[piece.lodge().ordinal()][piece.grade().ordinal()]);
		player.setItemInHand(InteractionHand.MAIN_HAND, raised(player.getMainHandItem(), piece));
		Speech.tell(level, tailor, player, Component.translatable("tailor.jaymoskingdoms.lodge.done", fee), Speech.WHITE);
		level.playSound(null, tailor.getX(), tailor.getY(), tailor.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 1.0F, 1.0F);
		level.playSound(null, tailor.getX(), tailor.getY(), tailor.getZ(), SoundEvents.UI_LOOM_TAKE_RESULT, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	/** A forged piece and its metal at the anvil: one of the lodge hammers it a grade finer. */
	private static void atAnvil(ServerPlayer player, ServerLevel level, net.minecraft.core.BlockPos pos, Piece piece) {
		if (HunterLodges.of(player) != piece.lodge()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.lodge.not_yours"));
			level.playSound(null, pos, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.5F, 0.7F);
			return;
		}
		if (player.getCooldowns().isOnCooldown(player.getMainHandItem())) {
			return;
		}
		player.getOffhandItem().shrink(MATERIAL_COUNT[piece.lodge().ordinal()][piece.grade().ordinal()]);
		ItemStack made = raised(player.getMainHandItem(), piece);
		player.setItemInHand(InteractionHand.MAIN_HAND, made);
		player.getCooldowns().addCooldown(made, 10);
		level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.8F, 1.1F);
		level.playSound(null, pos, SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.7F, 1.0F);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 4, 0.2, 0.05, 0.2, 0.0);
	}

	/** Whether {@code block} is one of Jaymo's Tinkering's Smithing Anvils (iron or stone). */
	private static boolean anvil(Block block) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		return id.getNamespace().equals("jaymospowers") && (id.getPath().equals("smithing_anvil") || id.getPath().equals("stone_anvil"));
	}

	// ---- the Smithing Anvil (Jaymo's Tinkering, by reflection) -------------------------------------------------------------------

	/** Greyfell's mail (iron) and Ironbarrow's plate (steel), journeyman grade, onto the anvil's forging lists. */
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
			Object iron = Enum.valueOf(molten, "IRON"), steel = Enum.valueOf(molten, "STEEL");
			Supplier<List<Object>> provider = () -> {
				List<Object> out = new ArrayList<>();
				try {
					for (Lodge lodge : List.of(Lodge.GREYFELL, Lodge.IRONBARROW)) {
						String metal = lodge == Lodge.GREYFELL ? "iron" : "steel";
						for (int slot = 0; slot < 4; slot++) {
							Item item = ITEMS[lodge.ordinal()][Grade.JOURNEYMAN.ordinal()][slot];
							String path = BuiltInRegistries.ITEM.getKey(item).getPath();
							// (the metal is the id's last part, so the blueprint's shape is "lodge/<piece>": Blueprints.shape)
							out.add(make.newInstance("lodge/" + path + "/" + metal, new ItemStack(item), lodge == Lodge.GREYFELL ? iron : steel, INGOTS[slot],
								hitsFor.invoke(null, INGOTS[slot])));
						}
					}
				} catch (ReflectiveOperationException e) {
					JaymosKingdoms.LOGGER.warn("LodgeArmour: couldn't make the anvil's lodge armour", e);
				}
				return out;
			};
			((List<Object>) forging.getField("PROVIDERS").get(null)).add(provider);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("LodgeArmour: couldn't reach Jaymo's Tinkering's forging lists; the lodges' mail and plate can't be forged", e);
		}
	}
}
