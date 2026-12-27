package com.jaymoskingdoms;

import java.util.Optional;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import com.jaymoskingdoms.money.Money;

/**
 * (0.7.69) Andy: "Village tailors (the ones who already change MCA clothes) sell the table and can make a costume for you
 * for silver coins, so you don't need the materials." Two more buttons on a tailor's MCA page ({@code McaScreensMixin}):
 * <ul>
 * <li><b>Buy a Costume Table</b>: Jaymo's Powers' {@code jaymospowers:costume_table}, by id, for silver coins;</li>
 * <li><b>Sew me a costume</b>: the tailor names a price and Powers' designer opens in its paid mode, by Powers' own
 * command run as the server ({@code /costume tailor <player> <price> <tailor>}): you design it, and the price is taken
 * in silver when it's sewn (you must still be near the tailor, within 5 minutes). Powers checks the rest.</li>
 * <li><b>Mend my clothes</b> (Andy, 2026-11-29: costumes are mended "either yourself at the table or at a tailor through
 * talk", and of clothes burnt by speed: "so they can visit a tailor and repair or buy new
 * clothes"): Powers' {@code Charred} says how torn or burnt what they wear is, costume, MCA clothes and armour, and mends it, by
 * reflection; the tailor's price
 * is {@link #MEND_BASE} silver a stage, priced like the rest. Not in the middle of a fight (Powers checks).</li>
 * </ul>
 * Both are priced like the tailor's outfits ({@link Tailors#price}): the tailor's own rate, less for friends, more for
 * people they dislike, half for family. Nothing of Powers is loaded here: only its item id, its command and (to mend)
 * Charred, by reflection.
 * <p>
 * (0.7.167) Andy: "the tailor villagers should provide an option that brings you to the costume editor for up to 3
 * emeralds". Sew a Costume (the costume editor) is now {@link #costumePrice}: {@link #COSTUME_MOST} silver, one off per
 * {@link Tailors#HEARTS_PER_EMERALD} hearts with the tailor, never under one; family pays one.
 */
public final class TailorCostumes {
	/** The MCA commands (the buttons' ids, less "gui.button."). */
	public static final String TABLE_COMMAND = "costume_table", SEW_COMMAND = "costume", MEND_COMMAND = "costume_mend";
	/** The cheapest tailor's price to mend clothes, per stage they're torn or burnt. */
	static final int MEND_BASE = 1;
	/** The cheapest tailor's price for a Costume Table. */
	static final int TABLE_BASE = 10;
	/** (0.7.167) The most (and the cheapest) a tailor asks to sew a costume. */
	static final int COSTUME_MOST = 3, COSTUME_LEAST = 1;
	static final Identifier TABLE = Identifier.fromNamespaceAndPath("jaymospowers", "costume_table");

	private TailorCostumes() {
	}

	/** The Buy a Costume Table button. */
	public static void sellTable(ServerPlayer player, Villager villager) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!Tailors.is(villager)) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.not"), Speech.WHITE);
			return;
		}
		Optional<Item> table = BuiltInRegistries.ITEM.getOptional(TABLE);
		if (table.isEmpty()) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.no_costumes"), Speech.WHITE);
			return;
		}
		int price = Tailors.price(villager, player, TABLE_BASE);
		if (!player.isCreative()) {
			if (!Money.canPay(player, Money.worth(price))) {
				Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.table_cant_pay", price), Speech.WHITE);
				return;
			}
			Money.charge(player, Money.worth(price)); // (0.7.498)
		}
		player.getInventory().placeItemBackInInventory(new ItemStack(table.get()), Prediction.SERVER_ONLY);
		Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.table_sold", price), Speech.WHITE);
	}

	/** The Sew me a costume button: Powers' designer, for the tailor's price. */
	public static void sew(ServerPlayer player, Villager villager) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!Tailors.is(villager)) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.not"), Speech.WHITE);
			return;
		}
		MinecraftServer server = level.getServer();
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers") || server.getCommands().getDispatcher().getRoot().getChild("costume") == null) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.no_costumes"), Speech.WHITE);
			return;
		}
		int price = costumePrice(villager, player);
		if (!Money.canPay(player, Money.worth(price))) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.costume_cant_pay", price), Speech.WHITE);
			return;
		}
		Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.costume_fee", price), Speech.WHITE);
		// (by UUID, which the command's entity arguments take, so no name can go wrong)
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),
			"costume tailor " + player.getStringUUID() + " " + price + " " + villager.getStringUUID());
	}

	private static java.lang.invoke.MethodHandle mending, mend, renew;
	private static boolean looked;

	/** Powers' Charred.mending, mend and renew, looked up once (null without Powers). */
	private static boolean wear() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					Class<?> wear = Class.forName("com.jaymospowers.core.wet.Charred");
					java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
					mending = lookup.findStatic(wear, "mending", java.lang.invoke.MethodType.methodType(int.class, ServerPlayer.class));
					mend = lookup.findStatic(wear, "mend", java.lang.invoke.MethodType.methodType(boolean.class, ServerPlayer.class));
					renew = lookup.findStatic(wear, "renew", java.lang.invoke.MethodType.methodType(void.class, net.minecraft.world.entity.LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					mending = mend = renew = null;
				}
			}
		}
		return mending != null && mend != null && renew != null;
	}

	/** How many stages of mending what {@code player} wears needs (0 without Powers). */
	static int mending(ServerPlayer player) {
		if (!wear()) {
			return 0;
		}
		try {
			return (int)mending.invokeExact(player);
		} catch (Throwable e) {
			return 0;
		}
	}

	/** {@code player} put on new clothes: whatever speed had burnt went with the old ones. */
	static void renew(ServerPlayer player) {
		if (wear()) {
			try {
				renew.invokeExact((net.minecraft.world.entity.LivingEntity)player);
			} catch (Throwable e) {
				JaymosKingdoms.LOGGER.warn("Couldn't give {} unburnt clothes", player.getScoreboardName(), e);
			}
		}
	}

	/** The Mend my clothes button: the tailor names a price by how torn or burnt they are, takes it, and mends it. */
	public static void mend(ServerPlayer player, Villager villager) {
		ServerLevel level = (ServerLevel)villager.level();
		if (!Tailors.is(villager)) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.not"), Speech.WHITE);
			return;
		}
		if (!wear()) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.no_costumes"), Speech.WHITE);
			return;
		}
		int torn = mending(player);
		if (torn <= 0) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.mend_none"), Speech.WHITE);
			return;
		}
		int price = Tailors.price(villager, player, MEND_BASE * torn);
		if (!player.isCreative() && !Money.canPay(player, Money.worth(price))) {
			Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.mend_cant_pay", price), Speech.WHITE);
			return;
		}
		boolean mended;
		try {
			mended = (boolean)mend.invokeExact(player);
		} catch (Throwable e) {
			return;
		}
		if (!mended) {
			// (in a fight: Powers has said so)
			return;
		}
		if (!player.isCreative()) {
			Money.charge(player, Money.worth(price));
		}
		Speech.tell(level, villager, player, Component.translatable("tailor.jaymoskingdoms.mended", price), Speech.WHITE);
	}

	/** (0.7.167) What {@code tailor} asks {@code player} for Sew a Costume: 3 silver, less for friends, 1 for family. */
	static int costumePrice(Villager tailor, ServerPlayer player) {
		if (McaBridge.family(tailor, player)) {
			return COSTUME_LEAST;
		}
		int off = Math.max(0, McaBridge.heartsOf(tailor, player) / Tailors.HEARTS_PER_EMERALD);
		return Math.max(COSTUME_LEAST, COSTUME_MOST - off);
	}
}
