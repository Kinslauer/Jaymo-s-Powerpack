package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** Talking to the ten peoples ({@link OuterFolk}): who they are, what their world is like, where else there is to go, what they sell and what they'll pay for, and mending. */
public final class OuterFolkTalk {
	static final String KEY = "talk.jaymospowers.outer.";
	private static final int LINES = 3;
	/** What mending something costs, and how many of a thing they'll buy from one player in a day. */
	private static final int MENDS = 14, BUYS = 6;
	private static final long DAY = 24000L;

	/** Something for sale, or wanted: what, how many, for how much (emeralds' worth). */
	public record Sold(String item, int many, int costs) {
		public ItemStack stack() {
			return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(this.item)), this.many);
		}
	}

	private static Sold of(String item, int many, int costs) {
		return new Sold(item, many, costs);
	}

	/** What each people sells. */
	public static List<Sold> sells(OuterPeople people) {
		return switch (people) {
			case VELARI -> List.of(of("nautilus_shell", 1, 10), of("sea_lantern", 4, 8), of("tropical_fish_bucket", 1, 6), of("prismarine_crystals", 8, 8), of("heart_of_the_sea", 1, 60));
			case KORRUN -> List.of(of("raw_iron", 16, 12), of("raw_gold", 12, 16), of("redstone", 32, 10), of("cut_red_sandstone", 64, 6), of("diamond", 2, 30));
			case IXI -> List.of(of("honey_bottle", 6, 6), of("honeycomb", 12, 6), of("golden_apple", 2, 22), of("candle", 16, 5), of("crafter", 1, 14));
			case LUMENID -> List.of(of("amethyst_shard", 16, 8), of("experience_bottle", 8, 24), of("glowstone_dust", 24, 8), of("ender_pearl", 4, 18), of("spyglass", 1, 10));
			case SENNITH -> List.of(of("cherry_sapling", 4, 4), of("cherry_planks", 64, 6), of("pink_petals", 32, 4), of("glistering_melon_slice", 6, 14), of("name_tag", 1, 12));
			case CORUNDI -> List.of(of("magma_cream", 6, 12), of("blaze_rod", 4, 18), of("netherite_scrap", 1, 48), of("fire_charge", 12, 8), of("blast_furnace", 1, 8));
			case THALLOI -> List.of(of("bone_meal", 48, 6), of("glow_berries", 24, 6), of("jungle_log", 32, 8), of("spore_blossom", 2, 8), of("shroomlight", 6, 8));
			case KAAVI -> List.of(of("feather", 24, 5), of("wind_charge", 12, 14), of("arrow", 48, 8), of("lead", 3, 6), of("phantom_membrane", 4, 14));
			case MURREL -> List.of(of("cooked_salmon", 12, 6), of("leather", 12, 9), of("blue_ice", 8, 6), of("lantern", 8, 6), of("diamond", 2, 28));
			case FERRIK -> List.of(of("copper_ingot", 32, 10), of("iron_block", 2, 14), of("piston", 6, 8), of("hopper", 3, 14), of("lightning_rod", 3, 8));
		};
	}

	/** What each will pay for: things their own world hasn't got. */
	public static List<Sold> wants(OuterPeople people) {
		return switch (people) {
			case VELARI -> List.of(of("oak_log", 16, 5), of("paper", 24, 6), of("wheat", 24, 5));
			case KORRUN -> List.of(of("sweet_berries", 16, 5), of("moss_block", 16, 5), of("water_bucket", 1, 5));
			case IXI -> List.of(of("gunpowder", 12, 8), of("sunflower", 8, 6), of("glass_bottle", 16, 5));
			case LUMENID -> List.of(of("coal", 24, 6), of("book", 6, 8), of("ink_sac", 12, 6));
			case SENNITH -> List.of(of("apple", 12, 6), of("bamboo", 32, 5), of("clay_ball", 32, 5));
			case CORUNDI -> List.of(of("snowball", 16, 6), of("cod", 12, 6), of("dried_kelp", 32, 5));
			case THALLOI -> List.of(of("rotten_flesh", 24, 5), of("bone", 16, 6), of("potion", 1, 3));
			case KAAVI -> List.of(of("wheat_seeds", 48, 5), of("string", 16, 6), of("pumpkin_pie", 6, 8));
			case MURREL -> List.of(of("white_wool", 12, 7), of("honey_bottle", 4, 7), of("bread", 12, 6));
			case FERRIK -> List.of(of("charcoal", 24, 7), of("slime_ball", 12, 8), of("baked_potato", 16, 6));
		};
	}

	/** On a player: the day each people last told them of a world, and how many of each thing they've sold them today ("ferrik.charcoal": day * 100 + many). */
	private static final AttachmentType<Map<String, Long>> TOLD = AttachmentRegistry.create(JaymosPowers.id("outer_folk_told"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());

	private OuterFolkTalk() {
	}

	static void init() {
		// (loads the class, so its attachment is there before any world is)
	}

	private static Component line(LivingEntity npc, String what) {
		return Component.translatable(KEY + what + "." + npc.getRandom().nextInt(LINES));
	}

	static void talk(ServerPlayer player, OuterFolk npc) {
		if (OuterTroubles.talk(player, npc)) {
			return;
		}
		OuterShips.Ship ship = OuterCrews.ship(npc);
		if (ship != null && OuterCrews.thanks(ship, player)) {
			// (they had outlaws aboard till a moment ago)
			OuterFolks.forgiven(player, npc.people());
			for (int i = 0; i < 3; i++) {
				OuterTroubles.gift(player, npc.people(), ship.number() + i);
			}
			KingdomsMoney.pay(player, KingdomsMoney.worth(OuterTroubles.FREED));
			menu(player, npc, Component.translatable(KEY + "freed"));
			return;
		}
		if (OuterFolks.cross(player, npc.people())) {
			ZFighterNpcs.ask(player, npc, line(npc, "cross"), List.of());
			return;
		}
		if (OuterLaw.wants(player) && !npc.does().equals("speaker")) {
			// (they've heard)
			ZFighterNpcs.ask(player, npc, Component.translatable("talk.jaymospowers.law.heard"), List.of());
			return;
		}
		menu(player, npc, npc.does().equals("folk") ? line(npc, npc.people().key() + ".first") : Component.translatable(KEY + npc.people().key() + "." + npc.does()));
	}

	private static void menu(ServerPlayer player, OuterFolk npc, Component words) {
		if (!npc.isAlive()) {
			return;
		}
		String people = KEY + npc.people().key();
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		OuterShips.Ship ship = OuterCrews.ship(npc);
		if (ship != null) {
			OuterCrews.talked(ship, player.level().getGameTime());
			OuterShips.Where where = OuterCrews.where(player.level(), ship);
			OuterPeople last = OuterShips.at(where.from());
			options.add(ZFighterNpcs.Option.of(KEY + "opt.buy", true, () -> sells(player, npc, npc.people(), Component.translatable(KEY + "sells"))));
			if (last != null && last != npc.people()) {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.buy.last", true, () -> sells(player, npc, last, Component.translatable(KEY + "sells.last", last.title())), OuterShips.place(where.from())));
			}
			if (ship.kind() == OuterShips.Kind.FREIGHTER) {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.sell", true, () -> buys(player, npc, Component.translatable(KEY + "buys"))));
			} else {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.else", true, () -> elsewhere(player, npc)));
			}
			options.add(ZFighterNpcs.Option.of(KEY + "opt.bound", true, () -> menu(player, npc, Component.translatable(KEY + (where.lying() ? "bound.lying" : "bound"), OuterShips.place(where.from()), OuterShips.place(where.to())))));
		}
		switch (npc.does()) {
			case "trader" -> {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.buy", true, () -> sells(player, npc, npc.people(), Component.translatable(KEY + "sells"))));
				options.add(ZFighterNpcs.Option.of(KEY + "opt.sell", true, () -> buys(player, npc, Component.translatable(KEY + "buys"))));
			}
			case "smith" -> options.add(ZFighterNpcs.Option.of(KEY + "opt.mend", true, () -> mends(player, npc)));
			case "speaker" -> {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.else", true, () -> elsewhere(player, npc)));
				OuterLaw.option(player, npc, options, () -> menu(player, npc, Component.translatable(KEY + "done")));
			}
			default -> {
			}
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.who", true, () -> menu(player, npc, Component.translatable(people + ".who"))));
		if (ship == null) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.here", true, () -> menu(player, npc, Component.translatable(people + ".here"))));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.others", true, () -> menu(player, npc, Component.translatable(people + ".others"))));
		ZFighterNpcs.ask(player, npc, words, options);
	}

	// ---------------------------------------------------------------- somewhere else to go

	/** Once a day whoever speaks for a town says where another world is, and it goes on the star map. */
	private static void elsewhere(ServerPlayer player, OuterFolk npc) {
		String key = (OuterCrews.ship(npc) == null ? "world." : "ship.") + npc.people().key();
		long today = player.level().getGameTime() / DAY;
		Map<String, Long> told = player.getAttachedOrElse(TOLD, Map.of());
		@Nullable OuterWorld next = told.getOrDefault(key, -1L) == today ? null : unknown(player, npc.people().home);
		if (next == null) {
			menu(player, npc, Component.translatable(KEY + (told.getOrDefault(key, -1L) == today ? "else.tomorrow" : "else.none")));
			return;
		}
		Map<String, Long> more = new HashMap<>(told);
		more.put(key, today);
		player.setAttached(TOLD, Map.copyOf(more));
		OuterPeople whose = OuterPeople.of(next);
		Outer.find(player, next);
		menu(player, npc, whose == null ? Component.translatable(KEY + "else", next.title(), next.galaxy.title()) : Component.translatable(KEY + "else.people", next.title(), next.galaxy.title(), whose.title()));
	}

	/** The nearest world to {@code from} that {@code player} hasn't found: the same galaxy's first, those with people on them before the rest. */
	private static @Nullable OuterWorld unknown(ServerPlayer player, OuterWorld from) {
		OuterWorld best = null;
		double least = Double.MAX_VALUE;
		for (OuterWorld world : OuterWorld.values()) {
			double far = (world.galaxy == from.galaxy ? world.centre().distanceTo(from.centre()) : 50000.0 + world.ordinal()) - (OuterPeople.of(world) == null ? 0.0 : 9000.0);
			if (!Outer.knows(player, world) && far < least) {
				least = far;
				best = world;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- trade

	/** What bringing it to you adds: their own people's goods, others', and what they'll give you more for not having to come for it. */
	private static final double BROUGHT = 1.1, CARRIED = 1.25, FETCHED = 1.1;

	private static void sells(ServerPlayer player, OuterFolk npc, OuterPeople whose, Component words) {
		double times = OuterCrews.ship(npc) == null ? 1.0 : whose == npc.people() ? BROUGHT : CARRIED;
		ZFighterNpcs.ask(player, npc, words, selling(player, npc, whose, times, () -> sells(player, npc, whose, Component.translatable(KEY + "sold")), () -> menu(player, npc, Component.translatable(KEY + "done"))));
	}

	/** What {@code people} have for sale at {@code times} their price, as options: {@code again} once something's bought, {@code back} for the way out. Traders' ships sell so too. */
	public static List<ZFighterNpcs.Option> selling(ServerPlayer player, @Nullable LivingEntity npc, OuterPeople people, double times, Runnable again, Runnable back) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (Sold one : sells(people)) {
			long price = Math.round(KingdomsMoney.worth(one.costs) * times);
			ItemStack goods = one.stack();
			options.add(new ZFighterNpcs.Option(Component.translatable(KEY + "opt.one", one.many, goods.getHoverName(), KingdomsMoney.text(player, price)), KingdomsMoney.canPay(player, price), () -> {
				if (npc != null && !npc.isAlive() || !KingdomsMoney.charge(player, price)) {
					return;
				}
				player.getInventory().placeItemBackInInventory(goods.copy(), Prediction.SERVER_ONLY);
				player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_TRADE, SoundSource.NEUTRAL, 0.7F, 1.1F);
				again.run();
			}));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.back", true, back));
		return options;
	}

	private static void buys(ServerPlayer player, OuterFolk npc, Component words) {
		ZFighterNpcs.ask(player, npc, words, buying(player, npc, npc.people(), OuterCrews.ship(npc) == null ? 1.0 : FETCHED, () -> buys(player, npc, Component.translatable(KEY + "bought")), () -> menu(player, npc, Component.translatable(KEY + "done"))));
	}

	/** What {@code people} will pay for, as {@link #selling}; so many of each a day. */
	public static List<ZFighterNpcs.Option> buying(ServerPlayer player, @Nullable LivingEntity npc, OuterPeople people, double times, Runnable again, Runnable back) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		long today = player.level().getGameTime() / DAY;
		for (Sold one : wants(people)) {
			String key = people.key() + "." + one.item;
			long had = player.getAttachedOrElse(TOLD, Map.of()).getOrDefault(key, 0L), sold = had / 100 == today ? had % 100 : 0;
			long price = Math.round(KingdomsMoney.worth(one.costs) * times);
			ItemStack goods = one.stack();
			boolean has = player.getInventory().countItem(goods.getItem()) >= one.many;
			options.add(new ZFighterNpcs.Option(Component.translatable(KEY + (sold >= BUYS ? "opt.enough" : "opt.wants"), one.many, goods.getHoverName(), KingdomsMoney.text(player, price)), has && sold < BUYS, () -> {
				if (npc != null && !npc.isAlive() || player.getInventory().countItem(goods.getItem()) < one.many) {
					return;
				}
				takes(player, goods.getItem(), one.many);
				Map<String, Long> all = new HashMap<>(player.getAttachedOrElse(TOLD, Map.of()));
				all.put(key, today * 100 + sold + 1);
				player.setAttached(TOLD, Map.copyOf(all));
				KingdomsMoney.pay(player, price);
				player.level().playSound(null, player.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.7F, 1.1F);
				again.run();
			}));
		}
		options.add(ZFighterNpcs.Option.of(KEY + "opt.back", true, back));
		return options;
	}

	/** Takes {@code many} of {@code item} out of {@code player}'s pack; false, and nothing taken, if they haven't them. */
	static boolean takes(ServerPlayer player, net.minecraft.world.item.Item item, int many) {
		if (player.getInventory().countItem(item) < many) {
			return false;
		}
		int left = many;
		for (int slot = 0; slot < player.getInventory().getContainerSize() && left > 0; slot++) {
			ItemStack held = player.getInventory().getItem(slot);
			if (held.is(item)) {
				int takes = Math.min(left, held.getCount());
				held.shrink(takes);
				left -= takes;
			}
		}
		return true;
	}

	private static void mends(ServerPlayer player, OuterFolk npc) {
		ItemStack held = player.getMainHandItem();
		if (!held.isDamaged()) {
			menu(player, npc, Component.translatable(KEY + "mend.whole"));
			return;
		}
		long price = KingdomsMoney.worth(MENDS);
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "mend", held.getHoverName(), KingdomsMoney.text(player, price)), List.of(
			ZFighterNpcs.Option.of(KEY + "opt.mend.do", KingdomsMoney.canPay(player, price), () -> {
				if (npc.isAlive() && player.getMainHandItem() == held && held.isDamaged() && KingdomsMoney.charge(player, price)) {
					held.setDamageValue(0);
					player.level().playSound(null, npc.blockPosition(), SoundEvents.ANVIL_USE, SoundSource.NEUTRAL, 0.7F, 1.0F);
					menu(player, npc, Component.translatable(KEY + "mended"));
				}
			}), ZFighterNpcs.Option.of(KEY + "opt.back", true, () -> menu(player, npc, Component.translatable(KEY + "done")))));
	}
}
