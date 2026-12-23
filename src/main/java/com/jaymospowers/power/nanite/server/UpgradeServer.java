package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.Upgrades;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Feeding nanites what they grow on (see {@link Upgrades}; Nanotech Body's upgrades, Andy's picks u1 and u2): crouch + the
 * suit key holding it, the wheel's Growth page (taken from anywhere in your inventory), or by hand to a Nanite Chamber with
 * a swarm resting in it (see NaniteChamber). Each level needs so many at once; creative takes none. From III, a Swarm Heart
 * takes a track to IV.
 */
public final class UpgradeServer {
	private UpgradeServer() {
	}

	/** Crouch + the suit key holding something nanites grow on: fed to the swarm in you, from that stack. */
	public static void feedFromHand(final ServerPlayer player) {
		final InteractionHand hand = Upgrades.food(player.getMainHandItem()) ? InteractionHand.MAIN_HAND
			: Upgrades.food(player.getOffhandItem()) ? InteractionHand.OFF_HAND : null;
		if (hand == null || player.isSpectator() || !NanoAttachments.get(player).absorbed()) {
			return;
		}
		final Grown grown = feed(player, player.getItemInHand(hand), Upgrades.of(player));
		if (grown != null) {
			keep(player, grown);
		}
	}

	/** What a swarm had grown ({@code packed}), a level more: the track, its new level, and what it ate. */
	public record Grown(int packed, Upgrades.Track track, int level, ItemStack ate) {
	}

	/**
	 * Feeds {@code stack} (some of it) to a swarm that has grown {@code packed}: how it has grown, or null when it didn't eat
	 * ({@code player}, who's feeding it, is told why).
	 */
	public static @Nullable Grown feed(final ServerPlayer player, final ItemStack stack, final int packed) {
		final Upgrades.Track track = stack.is(NanoItems.SWARM_HEART) ? forHeart(player, packed) : Upgrades.feeds(stack);
		if (track == null) {
			return null;
		}
		final int level = Upgrades.level(packed, track);
		if (level >= Upgrades.TOP) {
			player.sendOverlayMessage(Txt.t("upgrade.best", "%s is as good as it gets", name(track)));
			return null;
		}
		if (!stack.is(track.nextFood(level))) {
			player.sendOverlayMessage(Txt.t("upgrade.needs_heart", "%s III is as far as food takes it: a Swarm Heart takes it to IV", name(track)));
			return null;
		}
		final int cost = track.nextCost(level);
		if (!player.isCreative() && stack.getCount() < cost) {
			player.sendOverlayMessage(Txt.t("upgrade.needs", "%s %s needs %s %s at once (you're holding %s)", name(track), roman(level + 1), cost,
				stack.getHoverName(), stack.getCount()));
			return null;
		}
		final ItemStack ate = stack.copyWithCount(1);
		stack.consume(cost, player);
		return new Grown(Upgrades.with(packed, track, level + 1), track, level + 1, ate);
	}

	/** The one track at III, which a Swarm Heart held takes to IV; with none, or more than one, null and the player's told. */
	private static Upgrades.@Nullable Track forHeart(final ServerPlayer player, final int packed) {
		Upgrades.Track only = null;
		for (Upgrades.Track track : Upgrades.Track.values()) {
			if (Upgrades.level(packed, track) != Upgrades.MOST) {
				continue;
			}
			if (only != null) {
				player.sendOverlayMessage(Txt.t("upgrade.heart_pick", "More than one could take it: pick which on the wheel's Growth page"));
				return null;
			}
			only = track;
		}
		if (only == null) {
			player.sendOverlayMessage(Txt.t("upgrade.heart_none", "A Swarm Heart takes one from III to IV, and none is at III yet"));
		}
		return only;
	}

	/** Picked on the wheel's Growth page: fed from anywhere in the inventory. */
	public static void feedFromInventory(final ServerPlayer player, final Upgrades.Track track) {
		if (!NanoAttachments.get(player).absorbed() || player.isSpectator()) {
			return;
		}
		final int packed = Upgrades.of(player);
		final int level = Upgrades.level(packed, track);
		final Item food = track.nextFood(level);
		if (food == null) {
			player.sendOverlayMessage(Txt.t("upgrade.best", "%s is as good as it gets", name(track)));
			return;
		}
		final int cost = track.nextCost(level);
		if (!player.isCreative()) {
			final Inventory inventory = player.getInventory();
			final int have = inventory.countItem(food);
			if (have < cost) {
				player.sendOverlayMessage(Txt.t("upgrade.needs_inventory", "%s %s needs %s %s (you have %s)", name(track), roman(level + 1), cost,
					new ItemStack(food).getHoverName(), have));
				return;
			}
			inventory.clearOrCountMatchingItems(stack -> stack.is(food), false, cost, player.inventoryMenu.getCraftSlots());
			inventory.setChanged();
		}
		keep(player, new Grown(Upgrades.with(packed, track, level + 1), track, level + 1, new ItemStack(food)));
	}

	/** The swarm in {@code player} grew: kept, told, and seen by everyone near. */
	private static void keep(final ServerPlayer player, final Grown grown) {
		player.setAttached(NanoAttachments.UPGRADES, grown.packed());
		tell(player, grown);
	}

	/** Tells {@code player} what grew (in them, or in the chamber they fed), and shows it over them. */
	public static void tell(final ServerPlayer player, final Grown grown) {
		NaniteDeeds.grew(player, grown.level());
		player.sendOverlayMessage(Txt.t("upgrade.grew", "The nanites grew: %s %s (%s)", name(grown.track()), roman(grown.level()),
			effect(grown.track(), grown.level())));
		final NanoPayloads.UpgradeFx fx = new NanoPayloads.UpgradeFx(player.getId(), grown.ate(), grown.level());
		final Set<ServerPlayer> watchers = new HashSet<>(PlayerLookup.tracking(player));
		watchers.add(player);
		for (ServerPlayer watcher : watchers) {
			if (watcher.connection != null && ServerPlayNetworking.canSend(watcher, NanoPayloads.UpgradeFx.TYPE)) {
				ServerPlayNetworking.send(watcher, fx);
			}
		}
		NaniteBody.event("[nanotech] {} fed nanites: {} {}", player.getScoreboardName(), grown.track().id, grown.level());
	}

	public static Component name(final Upgrades.Track track) {
		return switch (track) {
			case CAPACITY -> Txt.t("upgrade.capacity", "Capacity");
			case REFILL -> Txt.t("upgrade.refill", "Refill");
			case SCAN -> Txt.t("upgrade.scan", "Scan");
			case THRUST -> Txt.t("upgrade.thrust", "Thrust");
			case TOUGHNESS -> Txt.t("upgrade.toughness", "Toughness");
		};
	}

	/** What a track does at a level, in a few words ("150 energy", "28 energy a second"...). */
	public static Component effect(final Upgrades.Track track, final int level) {
		return switch (track) {
			case CAPACITY -> Txt.t("upgrade.capacity.effect", "holds %s energy", (int) Upgrades.ceiling(level));
			case REFILL -> Txt.t("upgrade.refill.effect", "refills %s energy a second", (int) Upgrades.refill(level));
			case SCAN -> Txt.t("upgrade.scan.effect", "ores %s blocks out, rare ores %s, creatures %s", (int) Upgrades.scanOres(level),
				(int) Upgrades.scanRareOres(level), (int) Upgrades.scanCreatures(level));
			case THRUST -> Txt.t("upgrade.thrust.effect", "the thrusters' boost costs %s energy a second", decimal(Upgrades.boost(level)));
			case TOUGHNESS -> Txt.t("upgrade.toughness.effect", "a hard landing costs %s energy for each point of damage", decimal(Upgrades.perDamage(level)));
		};
	}

	static String decimal(final float value) {
		final String text = String.format(java.util.Locale.ROOT, "%.2f", value);
		return text.replaceAll("0+$", "").replaceAll("\\.$", "");
	}

	public static String roman(final int level) {
		return switch (level) {
			case 1 -> "I";
			case 2 -> "II";
			case 3 -> "III";
			case 4 -> "IV";
			default -> "0";
		};
	}
}
