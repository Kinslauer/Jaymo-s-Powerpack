package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

/**
 * Glyph stones (RPG classes, patch 2, row W10): a new kind of stone for Jaymo's Tinkering's gem sockets (its {@code Sockets},
 * reached by reflection so Kingdoms runs without Powers). Each carries one of the Hunter's five signs and strengthens one side
 * of it ({@link #share}): a wider shove, more flame crits, a stronger ward, a longer glyph, a longer charm
 * ({@link HunterStrongSigns}' getters).
 * <ul>
 * <li><b>Carving</b>: a cut gem (any, from the lapidary wheel) in hand and the sign's token in the other ({@link #TOKENS}: a
 * feather, blaze powder, a gold nugget, a slime ball, glow berries), used on a jeweller's bench or the lapidary wheel: the
 * gem takes the glyph.</li>
 * <li><b>Two grades</b>: a glyph stone, and a deep glyph stone made from two of the same sign in the crafting grid (data
 * recipes).</li>
 * <li><b>Setting</b>: as a cut gem is set, at a Smithing Anvil (sneak, the piece in hand, the stone in the other), but only
 * into a hunter's blade (a sword), lodge armour ({@link LodgeArmour}) or the hunter's coat ({@link HunterKit#COAT}). Unforged
 * lodge pieces and the coat have sockets of their own for it ({@link #socketsOf}).</li>
 * </ul>
 * A stone counts while it is live in its socket (a forged piece's grade decides how many are), in the sword in the main hand
 * (whole) or in armour worn ({@link #ARMOUR_SHARE} of it), up to {@link #MOST} a sign. The stones only ever strengthen signs,
 * which want Mage or Warlock held ({@link HunterSigns#open}); anyone may carve and set them.
 * Their pictures come from {@code tools/rpg_art/lodges.py}.
 */
public final class GlyphStones {
	/** A sign's share from one live stone: a glyph stone and a deep one. */
	static final float LESSER = 0.15F, DEEP = 0.3F;
	/** Stones in worn armour count for this share of one in the sword. */
	static final float ARMOUR_SHARE = 0.5F;
	/** The most the stones add to a sign. */
	static final float MOST = 0.75F;
	/** Ticks between two carvings. */
	static final int CARVE_TICKS = 10;
	/** The unforged hunter's coat's sockets. */
	static final int COAT_SOCKETS = 1;
	/** The token that carves each sign's glyph, in sign order. */
	static final List<Item> TOKENS = List.of(Items.FEATHER, Items.BLAZE_POWDER, Items.GOLD_NUGGET, Items.SLIME_BALL, Items.GLOW_BERRIES);
	/** The signs' names in item ids, in sign order. */
	static final List<String> NAMES = List.of("shove", "flame", "ward", "glyph", "charm");

	/** The stones: grade (0 a glyph stone, 1 a deep one), then sign. */
	public static final Item[][] STONES = new Item[2][NAMES.size()];
	private static final Identifier CUT_GEM = Identifier.fromNamespaceAndPath("jaymospowers", "cut_gem");

	private static @Nullable MethodHandle gems, count, gemId;
	private static boolean lookedForSockets;

	private GlyphStones() {
	}

	public static void register() {
		for (int sign = 0; sign < NAMES.size(); sign++) {
			STONES[0][sign] = item("glyph_stone_" + NAMES.get(sign), sign, false);
			STONES[1][sign] = item("deep_glyph_stone_" + NAMES.get(sign), sign, true);
		}
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> {
			Item after = Items.AMETHYST_SHARD;
			for (Item[] grade : STONES) {
				for (Item stone : grade) {
					output.insertAfter(after, stone);
					after = stone;
				}
			}
		});
		UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !station(world.getBlockState(hit.getBlockPos()).getBlock())) {
				return InteractionResult.PASS;
			}
			int sign = TOKENS.indexOf(player.getOffhandItem().getItem());
			if (sign < 0 || !BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).equals(CUT_GEM)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
				carve(sp, level, hit.getBlockPos(), sign);
			}
			return InteractionResult.SUCCESS;
		});
		sockets();
	}

	private static Item item(String name, int sign, boolean deep) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Stone(sign, deep, new Item.Properties().setId(key).stacksTo(16)
			.rarity(deep ? Rarity.RARE : Rarity.UNCOMMON)));
	}

	/** A glyph stone: which sign it carries, and whether it is deep. */
	public static final class Stone extends Item {
		final int sign;
		final boolean deep;

		Stone(int sign, boolean deep, Item.Properties properties) {
			super(properties);
			this.sign = sign;
			this.deep = deep;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.glyph_stone." + NAMES.get(this.sign)).withStyle(ChatFormatting.BLUE));
			builder.accept(Component.translatable("tooltip.jaymoskingdoms.glyph_stone.set").withStyle(ChatFormatting.DARK_GRAY));
		}
	}

	/** Whether {@code block} carves gems: Jaymo's jeweller's bench or lapidary wheel. */
	private static boolean station(Block block) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(block);
		return id.getNamespace().equals("jaymospowers") && (id.getPath().equals("jewellers_bench") || id.getPath().equals("lapidary_wheel"));
	}

	/** A cut gem and a sign's token: the gem takes the glyph. */
	private static void carve(ServerPlayer player, ServerLevel level, BlockPos at, int sign) {
		if (player.getCooldowns().isOnCooldown(player.getMainHandItem())) {
			return;
		}
		// (a held use key repeats: one carving at a time)
		player.getCooldowns().addCooldown(player.getMainHandItem(), CARVE_TICKS);
		player.getMainHandItem().shrink(1);
		player.getOffhandItem().shrink(1);
		ItemStack stone = new ItemStack(STONES[0][sign]);
		player.getInventory().placeItemBackInInventory(stone, net.minecraft.util.Prediction.SERVER_ONLY);
		level.playSound(null, at, SoundEvents.AMETHYST_BLOCK_HIT, SoundSource.BLOCKS, 0.9F, 1.3F);
		level.playSound(null, at, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 0.7F, 1.2F);
		Fx.burst(level, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, HunterSigns.COLOUR[sign], 0.6F, 8, 0.2, 0.1, 0.2);
	}

	/** The sign (0 to 4) and grade (0, 1) of a glyph stone's saved id, or null for any other. */
	private static int @Nullable [] parse(String id) {
		for (int grade = 0; grade < 2; grade++) {
			for (int sign = 0; sign < NAMES.size(); sign++) {
				if (STONES[grade][sign] != null && id.equals(BuiltInRegistries.ITEM.getKey(STONES[grade][sign]).toString())) {
					return new int[] {sign, grade};
				}
			}
		}
		return null;
	}

	/** Whether a glyph stone may go in {@code piece}: a hunter's blade, lodge armour, or the hunter's coat. */
	static boolean takes(ItemStack piece) {
		return HunterBlades.sword(piece) || LodgeArmour.piece(piece) != null || HunterKit.COAT != null && piece.is(HunterKit.COAT);
	}

	/** The sockets an unforged piece has for gems and glyph stones: lodge armour by its grade, the coat one; -1 for any other. */
	static int socketsOf(ItemStack piece) {
		if (HunterKit.COAT != null && piece.is(HunterKit.COAT)) {
			return COAT_SOCKETS;
		}
		return LodgeArmour.sockets(piece);
	}

	// ---- Jaymo's Tinkering's sockets (by reflection) ------------------------------------------------------------------------------

	/** Our stones and pieces onto Powers' socket hooks, and the readers of what a piece holds. */
	@SuppressWarnings("unchecked")
	private static void sockets() {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> sockets = Class.forName("com.jaymospowers.jewellery.sockets.Sockets");
			BiFunction<ItemStack, ItemStack, String> stone = (held, piece) -> held.getItem() instanceof Stone && takes(piece)
				? BuiltInRegistries.ITEM.getKey(held.getItem()).toString() : null;
			Function<String, ItemStack> back = id -> parse(id) == null ? ItemStack.EMPTY
				: new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
			ToIntFunction<ItemStack> socketed = GlyphStones::socketsOf;
			((List<Object>) sockets.getField("STONES").get(null)).add(stone);
			((List<Object>) sockets.getField("STONE_ITEMS").get(null)).add(back);
			((List<Object>) sockets.getField("SOCKETED").get(null)).add(socketed);
		} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
			JaymosKingdoms.LOGGER.warn("GlyphStones: couldn't reach Jaymo's Tinkering's sockets; glyph stones can't be set", e);
		}
	}

	private static void lookForSockets() {
		lookedForSockets = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			Class<?> sockets = Class.forName("com.jaymospowers.jewellery.sockets.Sockets");
			Class<?> cut = Class.forName("com.jaymospowers.jewellery.CutGem");
			gems = lookup.findStatic(sockets, "gems", MethodType.methodType(List.class, ItemStack.class));
			count = lookup.findStatic(sockets, "count", MethodType.methodType(int.class, ItemStack.class));
			gemId = lookup.findVirtual(cut, "gem", MethodType.methodType(String.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("GlyphStones: couldn't read Jaymo's Tinkering's sockets", e);
		}
	}

	/** What the live glyph stones of sign {@code sign} in {@code piece} add, times {@code weight}. */
	private static float in(ItemStack piece, int sign, float weight) {
		if (piece.isEmpty() || gems == null || count == null || gemId == null) {
			return 0.0F;
		}
		try {
			List<?> set = (List<?>) gems.invoke(piece);
			int live = Math.min((int) count.invoke(piece), set.size());
			float sum = 0.0F;
			for (int i = 0; i < live; i++) {
				int[] stone = parse((String) gemId.invoke(set.get(i)));
				if (stone != null && stone[0] == sign) {
					sum += (stone[1] == 1 ? DEEP : LESSER) * weight;
				}
			}
			return sum;
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/**
	 * What {@code player}'s glyph stones of sign {@code sign} (0 shove to 4 charm) add to it, as a share: the sword in the main
	 * hand's whole, worn armour's at {@link #ARMOUR_SHARE}, at most {@link #MOST}.
	 */
	public static float share(Player player, int sign) {
		if (!lookedForSockets) {
			lookForSockets();
		}
		if (gems == null) {
			return 0.0F;
		}
		float sum = HunterBlades.sword(player.getMainHandItem()) ? in(player.getMainHandItem(), sign, 1.0F) : 0.0F;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			sum += in(player.getItemBySlot(slot), sign, ARMOUR_SHARE);
		}
		return Math.min(MOST, sum);
	}
}
