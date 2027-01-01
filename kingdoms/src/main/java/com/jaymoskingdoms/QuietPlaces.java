package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.gear.Relics;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * Two of Silveran666's builds on Mohknee, by Andy's picks of 2026-12-24.
 * <ul>
 * <li><b>The great tree</b>: "the hermit trades rare herbs, tells old stories, and gives a real gift to someone who comes back
 * three times". A visit is a talk on a new day; the gift is given on the third after the first, once to each player.</li>
 * <li><b>The bathhouse</b>: "a paid bath and bed; you leave clean and rested with a small lift to health for a day; guests of
 * every people stay there". The keeper takes {@link #BATH} emeralds' worth: the bath itself is Powers' ({@link PowersCompat#bathe}),
 * whatever ails you is soaked out, and you have {@link #LIFT} more health till this time tomorrow. The bed is yours for the night
 * ({@link Lodging}).</li>
 * </ul>
 */
final class QuietPlaces {
	static final String TREE = "great_tree", BATHS = "bathhouse";
	private static final String HERMIT = "tree_hermit", KEEPER = "bath_keeper", HAND = "bath_hand", GUEST = "bath_guest";
	/** Talks on this many different days, and the gift is given. */
	static final int VISITS = 4;
	/** What a bath and a bed cost (emeralds' worth), the health it adds (half hearts), for how long. */
	static final int BATH = 6;
	static final double LIFT = 4.0;
	static final long LIFT_TICKS = 24000L;
	private static final int HANDS = 2, STORIES = 8, LINES = 3;
	/** The peoples who come to the baths, one of each. */
	private static final List<Heritage.Kind> GUESTS = List.of(Heritage.Kind.HEARTLANDER, Heritage.Kind.EARTHLING, Heritage.Kind.SYLVAN, Heritage.Kind.STONEBORN,
		Heritage.Kind.TIDEBORN, Heritage.Kind.EMBERBORN, Heritage.Kind.FROSTBORN, Heritage.Kind.NIGHTBORN, Heritage.Kind.WARRIORBORN, Heritage.Kind.DAWNBORN,
		Heritage.Kind.RUBBERFOLK);
	/** The hermit's herbs (Powers' wild ones): what a bunch of three costs. */
	private static final Map<String, Integer> HERBS = Map.of("mandrake_root", 6, "valerian", 4, "earthball", 5, "honey_fungus", 5, "comfrey", 3, "bloodroot", 6,
		"cardinal_flower", 4, "cave_ivy", 4);

	/** On a player: each hermit's tree they have come to: visits, and the last one's day ({@code -1}: the gift is given). */
	static final AttachmentType<Map<String, List<Long>>> VISITED = AttachmentRegistry.create(JaymosKingdoms.id("great_tree_visits"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf())).copyOnDeath());
	/** On a player: until when a bath's good does them (game time). */
	static final AttachmentType<Long> BATHED = AttachmentRegistry.create(JaymosKingdoms.id("far_bathed"), builder -> builder.persistent(Codec.LONG));
	private static final Identifier BATHED_HEALTH = JaymosKingdoms.id("far_bathed");

	private QuietPlaces() {
	}

	static void register() {
		FarSites.keep(TREE, QuietPlaces::tree);
		FarSites.keep(BATHS, QuietPlaces::baths);
		FarFolk.role(HERMIT, QuietPlaces::hermit);
		FarFolk.role(KEEPER, QuietPlaces::keeper);
		FarFolk.role(HAND, (level, p, who, role) -> FarFolk.say(level, who, p, "baths.hand", LINES));
		FarFolk.role(GUEST, (level, p, who, role) -> FarFolk.say(level, who, p, "baths.guest", LINES * 2));
		ServerTickEvents.END_SERVER_TICK.register(QuietPlaces::tick);
	}

	// ---- the great tree ------------------------------------------------------------------------------------------------

	private static FarSites.Site tree(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
		Villager v = FarSites.lodge(level, FarSites.beds(level, site, site.middle()), 0, site.middle(), HERMIT, null, null);
		if (v != null) {
			VillagerHeritage.born(v, Heritage.Kind.SYLVAN, null);
		}
		return site;
	}

	/** Counts today's visit; the visits so far, or -1 once the gift has been given. */
	static int visit(ServerPlayer p, String tree, long day) {
		Map<String, List<Long>> all = p.getAttachedOrElse(VISITED, Map.of());
		List<Long> had = all.getOrDefault(tree, List.of(0L, -1L));
		if (had.getFirst() < 0L || had.getLast() == day) {
			return (int)(long)had.getFirst();
		}
		note(p, tree, had.getFirst() + 1L, day);
		return (int)(had.getFirst() + 1L);
	}

	private static void note(ServerPlayer p, String tree, long visits, long day) {
		Map<String, List<Long>> next = new HashMap<>(p.getAttachedOrElse(VISITED, Map.of()));
		next.put(tree, List.of(visits, day));
		p.setAttached(VISITED, Map.copyOf(next));
	}

	static void hermit(ServerLevel level, ServerPlayer p, Villager who, String role) {
		Map.Entry<String, FarSites.Site> tree = FarSites.at(level.getServer(), who, TREE);
		int visits = tree == null ? 0 : visit(p, tree.getKey(), Production.day(level.getServer()));
		if (visits >= VISITS) {
			note(p, tree.getKey(), -1L, Production.day(level.getServer()));
			FarFolk.say(level, who, p, "tree.gift", LINES);
			Money.give(p, gift(level, who));
			return;
		}
		String line = visits < 0 ? "tree.friend." : visits <= 1 ? "tree.first." : "tree.back.";
		FarFolk.ask(p, who, Component.translatable("talk.jaymoskingdoms." + line + level.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.tree.herbs"), q -> {
				FarFolk.stock(who, herbs());
				FarFolk.trade(q, who);
			}),
			Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.tree.story"), q -> FarFolk.say(level, who, q, "tree.story", STORIES))));
	}

	/** What the hermit parts with: a piece of royal make with a virtue in it. */
	static ItemStack gift(ServerLevel level, Villager giver) {
		return Relics.make(level, Relics.roll(level.getRandom(), false, true), giver.getName().getString());
	}

	private static List<MerchantOffer> herbs() {
		List<MerchantOffer> out = new ArrayList<>();
		HERBS.forEach((herb, price) -> {
			Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", herb));
			item.ifPresent(i -> out.add(FarFolk.sale(price, new ItemStack(i, 3))));
		});
		for (String ours : List.of("sylvan_herbs", "twilvewyrm_herb")) {
			BuiltInRegistries.ITEM.getOptional(JaymosKingdoms.id(ours)).ifPresent(i -> out.add(FarFolk.sale(8, new ItemStack(i, 2))));
		}
		return out;
	}

	// ---- the bathhouse -------------------------------------------------------------------------------------------------

	private static FarSites.Site baths(ServerLevel level, StructureStart start, String key, FarSites.Site site) {
		List<BlockPos> beds = FarSites.beds(level, site, site.middle());
		for (int i = 0; i < 1 + HANDS + GUESTS.size(); i++) {
			// (a bed between each two, so there is one for whoever pays)
			Villager v = FarSites.lodge(level, beds, i, site.middle(), i == 0 ? KEEPER : i <= HANDS ? HAND : GUEST, i == 0 ? VillagerProfession.CLERIC : null, i == 0 ? Boolean.TRUE : null);
			if (v == null) {
				continue;
			}
			if (i == 0) {
				v.addTag(WaysideInns.TAG);
			} else if (i > HANDS) {
				VillagerHeritage.born(v, GUESTS.get(i - 1 - HANDS), null);
			}
		}
		return site;
	}

	private static void keeper(ServerLevel level, ServerPlayer p, Villager who, String role) {
		long price = Money.worth(BATH);
		FarFolk.ask(p, who, Component.translatable("talk.jaymoskingdoms.baths.keeper." + level.getRandom().nextInt(LINES)), List.of(
			Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.baths.stay", Money.text(p, price)), Money.canPay(p, price), q -> stay(level, q, who))));
	}

	/** {@code p} pays for the bath and the bed; false if they can't. */
	static boolean stay(ServerLevel level, ServerPlayer p, Villager keeper) {
		if (!Money.charge(p, Money.worth(BATH))) {
			return false;
		}
		PowersCompat.bathe(p);
		for (MobEffectInstance e : List.copyOf(p.getActiveEffects())) {
			if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				p.removeEffect(e.getEffect());
			}
		}
		p.clearFire();
		p.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
		p.setAttached(BATHED, level.getGameTime() + LIFT_TICKS);
		lift(p, true);
		p.setHealth(p.getMaxHealth());
		Lodging.guest(level, p, keeper);
		FarFolk.say(level, keeper, p, "baths.rested", LINES);
		return true;
	}

	private static void lift(ServerPlayer p, boolean on) {
		AttributeInstance health = p.getAttribute(Attributes.MAX_HEALTH);
		if (health == null || on == health.hasModifier(BATHED_HEALTH)) {
			return;
		}
		if (on) {
			health.addTransientModifier(new AttributeModifier(BATHED_HEALTH, LIFT, AttributeModifier.Operation.ADD_VALUE));
		} else {
			health.removeModifier(BATHED_HEALTH);
			p.setHealth(Math.min(p.getHealth(), p.getMaxHealth()));
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 40 != 13) {
			return;
		}
		long now = server.overworld().getGameTime();
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			@Nullable Long until = p.getAttached(BATHED);
			if (until != null) {
				lift(p, until > now);
				if (until <= now) {
					p.removeAttached(BATHED);
				}
			}
		}
	}
}
