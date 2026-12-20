package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import org.jspecify.annotations.Nullable;

/**
 * Plots: ground a lord of a faction marks for its builders (on the realm's town plan, {@link TownPlan}; with a plot
 * stake, or four stakes strung into a rectangle: {@link PlotLines}; operators also by {@code /kingdom plot mark}). The
 * builders never touch anything built outside them; on a plot they may clear whatever stands there (it goes into the
 * faction's storage) and build, even over the lord's own builds. The lord may choose what goes up on it (on the town
 * plan); otherwise it gets the next building in the growth order that fits. What a player is told goes through
 * {@link MasonTable#tell}, so the town plan shows it on its screen instead of in chat.
 */
public final class Plots {
	/** A marked rectangle's smallest and largest side; a plot stake marks a square this size (sneaking: the chunk). */
	static final int MIN_SIDE = 5, MAX_SIDE = 32, STAKE_SIDE = 11;
	/** Who may mark plots: members of this rank or above (creative players too, for testing). */
	static final Rank MARK_RANK = Rank.LORD;

	static Item PLOT_STAKE;

	private Plots() {
	}

	static void register() {
		// (batch 4) the stake is a post set in the ground now, strung to others with string (PlotLines)
		PlotLines.register();
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("plot_stake"));
		PLOT_STAKE = Registry.register(BuiltInRegistries.ITEM, key, new BlockItem(PlotLines.STAKE, new Item.Properties().setId(key).stacksTo(16)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> output.insertAfter(Items.LEAD, PLOT_STAKE));
	}

	/** {@code player} may mark plots for {@code faction}: a lord of it, the one who wears its crown, or a creative player. */
	static boolean mayMark(ServerPlayer player, Faction faction) {
		if (player.isCreative() || Crowns.rules(player.level().getServer(), faction, player.getUUID())) {
			return true;
		}
		Faction.Member member = faction.member(player.getUUID());
		return member != null && Rank.forStanding(member.standing()).ordinal() >= MARK_RANK.ordinal();
	}

	/**
	 * Marks a plot round {@code ground} (the block stood on): {@code w} x {@code d}, or the whole chunk. Tells the
	 * player how it went; true if marked.
	 */
	static boolean mark(ServerPlayer player, BlockPos ground, int w, int d, boolean chunk) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = player.level();
		Faction f = Factions.at(server, level, ground);
		if (f == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.not_land").withStyle(ChatFormatting.RED));
			return false;
		}
		if (!mayMark(player, f)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.lords_only", f.name()).withStyle(ChatFormatting.RED));
			return false;
		}
		BlockPos min, max;
		if (chunk) {
			ChunkPos c = ChunkPos.containing(ground);
			min = new BlockPos(c.getMinBlockX(), ground.getY(), c.getMinBlockZ());
			max = new BlockPos(c.getMinBlockX() + 15, ground.getY(), c.getMinBlockZ() + 15);
		} else {
			min = new BlockPos(ground.getX() - (w - 1) / 2, ground.getY(), ground.getZ() - (d - 1) / 2);
			max = min.offset(w - 1, 0, d - 1);
		}
		return mark(player, f, min, max, ground);
	}

	/**
	 * (0.7.116) Marks the plot with corners {@code a} and {@code b} (the {@link Surveyor}'s rod), its floor the lower
	 * one's height. Tells the player how it went; true if marked.
	 */
	static boolean markBox(ServerPlayer player, BlockPos a, BlockPos b) {
		MinecraftServer server = player.level().getServer();
		BlockPos lo = Surveyor.min(a, b), hi = Surveyor.max(a, b);
		BlockPos min = lo, max = new BlockPos(hi.getX(), lo.getY(), hi.getZ());
		int w = max.getX() - min.getX() + 1, d = max.getZ() - min.getZ() + 1;
		if (w < MIN_SIDE || d < MIN_SIDE || w > MAX_SIDE || d > MAX_SIDE) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.size", w, d, MIN_SIDE, MAX_SIDE).withStyle(ChatFormatting.RED));
			return false;
		}
		Faction f = Factions.at(server, player.level(), min);
		if (f == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.not_land").withStyle(ChatFormatting.RED));
			return false;
		}
		if (!mayMark(player, f)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.lords_only", f.name()).withStyle(ChatFormatting.RED));
			return false;
		}
		return mark(player, f, min, max, b);
	}

	/**
	 * Marks the plot {@code min}..{@code max} (its floor {@code min}'s height) for {@code f}, from its town plan
	 * ({@link TownPlan}): the same sizes and rules as any other way of marking one. Tells the player how it went; true if marked.
	 */
	static boolean markFromMap(ServerPlayer player, Faction f, BlockPos min, BlockPos max) {
		int w = max.getX() - min.getX() + 1, d = max.getZ() - min.getZ() + 1;
		if (w < MIN_SIDE || d < MIN_SIDE || w > MAX_SIDE || d > MAX_SIDE) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.size", w, d, MIN_SIDE, MAX_SIDE).withStyle(ChatFormatting.RED));
			return false;
		}
		if (!mayMark(player, f)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.lords_only", f.name()).withStyle(ChatFormatting.RED));
			return false;
		}
		return mark(player, f, min, max, new BlockPos((min.getX() + max.getX()) / 2, min.getY(), (min.getZ() + max.getZ()) / 2));
	}

	private static boolean mark(ServerPlayer player, Faction f, BlockPos min, BlockPos max, BlockPos ground) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = player.level();
		for (BlockPos corner : new BlockPos[] {min, max, new BlockPos(min.getX(), 0, max.getZ()), new BlockPos(max.getX(), 0, min.getZ())}) {
			if (!f.claims(ChunkPos.containing(corner))) {
				MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.outside", f.name()).withStyle(ChatFormatting.RED));
				return false;
			}
		}
		for (var e : Works.all(server).entrySet()) {
			for (Works.Plot other : e.getValue().plots()) {
				if (min.getX() <= other.max().getX() && max.getX() >= other.min().getX() && min.getZ() <= other.max().getZ() && max.getZ() >= other.min().getZ()) {
					MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.overlap", other.id()).withStyle(ChatFormatting.RED));
					return false;
				}
			}
		}
		int id = Works.of(server, f.id()).plots().stream().mapToInt(Works.Plot::id).max().orElse(0) + 1;
		Works.Plot plot = new Works.Plot(id, min, max, player.getUUID(), Optional.empty(), false);
		Works.update(server, f.id(), s -> {
			List<Works.Plot> plots = new ArrayList<>(s.plots());
			plots.add(plot);
			return s.withPlots(plots);
		});
		outline(level, plot);
		Construction.stopWaiting(f);
		level.playSound(null, ground, SoundEvents.WOOD_PLACE, SoundSource.PLAYERS, 1.0F, 0.9F);
		MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.marked", id, plot.width(), plot.depth(), f.name())
			.withStyle(ChatFormatting.GREEN));
		return true;
	}

	/** Shows a plot's edge with a line of sparks. */
	static void outline(ServerLevel level, Works.Plot plot) {
		double y = plot.min().getY() + 1.2;
		for (int x = plot.min().getX(); x <= plot.max().getX(); x++) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x + 0.5, y, plot.min().getZ() + 0.5, 1, 0, 0, 0, 0);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x + 0.5, y, plot.max().getZ() + 0.5, 1, 0, 0, 0, 0);
		}
		for (int z = plot.min().getZ(); z <= plot.max().getZ(); z++) {
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, plot.min().getX() + 0.5, y, z + 0.5, 1, 0, 0, 0, 0);
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, plot.max().getX() + 0.5, y, z + 0.5, 1, 0, 0, 0, 0);
		}
	}

	/** The plot {@code player} stands on, with its faction, if they may manage it (else tells them why, and null). */
	static Map.@Nullable Entry<Faction, Works.Plot> managed(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		var here = Works.plotAt(server, player.blockPosition());
		if (here == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.none_here").withStyle(ChatFormatting.RED));
			return null;
		}
		Faction f = Factions.get(server, here.getKey());
		if (f == null) {
			return null;
		}
		if (!mayMark(player, f)) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.lords_only", f.name()).withStyle(ChatFormatting.RED));
			return null;
		}
		return Map.entry(f, here.getValue());
	}

	/** Unmarks the plot {@code player} stands on (its project, if any, stops where it is). */
	static boolean clear(ServerPlayer player) {
		var managed = managed(player);
		if (managed == null) {
			return false;
		}
		return clear(player, managed.getKey(), managed.getValue());
	}

	/** Unmarks {@code plot} of {@code f} (its project, if any, stops where it is). The caller has checked the player may. */
	static boolean clear(ServerPlayer player, Faction f, Works.Plot plot) {
		ServerLevel level = Factions.level(player.level().getServer());
		for (Works.Project p : Works.of(level.getServer(), f.id()).projects()) {
			if (p.plot() == plot.id()) {
				Construction.cancel(level, f, p);
			}
		}
		Works.update(level.getServer(), f.id(), s -> {
			List<Works.Plot> plots = new ArrayList<>(s.plots());
			plots.removeIf(x -> x.id() == plot.id());
			return s.withPlots(plots);
		});
		MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.cleared", plot.id()).withStyle(ChatFormatting.YELLOW));
		return true;
	}

	/** Chooses what goes up on the plot {@code player} stands on. */
	static boolean choose(ServerPlayer player, String building) {
		var managed = managed(player);
		if (managed == null) {
			return false;
		}
		return choose(player, managed.getKey(), managed.getValue(), building);
	}

	/**
	 * Chooses what goes up on {@code plot} of {@code f}; null leaves it to the builders (the next building in the growth
	 * order that fits). The caller has checked the player may.
	 */
	static boolean choose(ServerPlayer player, Faction f, Works.Plot plot, @Nullable String building) {
		MinecraftServer server = player.level().getServer();
		if (building == null) {
			if (Works.of(server, f.id()).projects().stream().anyMatch(p -> p.plot() == plot.id())) {
				MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.busy", plot.id()).withStyle(ChatFormatting.RED));
				return false;
			}
			Works.update(server, f.id(), s -> {
				List<Works.Plot> plots = new ArrayList<>(s.plots());
				plots.replaceAll(x -> x.id() == plot.id() ? x.withBuilding(Optional.empty(), false) : x);
				return s.withPlots(plots);
			});
			Construction.stopWaiting(f);
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.town_plan.any", plot.id()).withStyle(ChatFormatting.GREEN));
			return true;
		}
		boolean known = Blueprint.catalogue(f.type()).stream().anyMatch(e -> e.id().equals(building)) || Designs.entry(building) != null;
		if (!known) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.unknown", building).withStyle(ChatFormatting.RED));
			return false;
		}
		if (Works.of(server, f.id()).projects().stream().anyMatch(p -> p.plot() == plot.id())) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.busy", plot.id()).withStyle(ChatFormatting.RED));
			return false;
		}
		Blueprint.Entry entry = Planner.entry(f, building);
		if (entry != null && Planner.onPlot(f, plot, entry.maker().make(Factions.level(server), f, 0L)) == null) {
			MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.too_small", plot.id()).withStyle(ChatFormatting.RED));
			return false;
		}
		Works.update(server, f.id(), s -> {
			List<Works.Plot> plots = new ArrayList<>(s.plots());
			plots.replaceAll(x -> x.id() == plot.id() ? x.withBuilding(Optional.of(building), false) : x);
			return s.withPlots(plots);
		});
		Construction.stopWaiting(f);
		MasonTable.tell(player, Component.translatable("message.jaymoskingdoms.plot.chosen", plot.id(),
			Component.translatableWithFallback("building.jaymoskingdoms." + building, building)).withStyle(ChatFormatting.GREEN));
		return true;
	}
}
