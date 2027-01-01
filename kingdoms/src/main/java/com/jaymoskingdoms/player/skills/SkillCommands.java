package com.jaymoskingdoms.player.skills;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.59) {@code /kingdom skills}, for ops: the skill tree's pillars (Survival, Stealth, Strength) by hand.
 * <ul>
 * <li>{@code set <players> <pillar> <level>}: that pillar at that level (its experience set to the level's start). Set
 * lower than the perks already learned in it allow, that pillar's perks are refunded.</li>
 * <li>{@code add <players> <pillar> <xp>}: experience, as if earned (levels reached are announced).</li>
 * <li>{@code get <player>}: each pillar's level, experience and points left.</li>
 * <li>{@code respec <players>}: every perk refunded, experience kept (the court wizard's unmaking, free).</li>
 * <li>{@code unlockall [players] [tree]}: the whole tree, or only one pillar's or class's, for testing ({@link #unlockAll});
 * with no players named, your own.</li>
 * <li>{@code reset <players>}: back to nothing, experience and perks.</li>
 * </ul>
 */
public final class SkillCommands {
	private SkillCommands() {
	}

	public static LiteralArgumentBuilder<CommandSourceStack> command() {
		var set = Commands.literal("set");
		var add = Commands.literal("add");
		var unlock = Commands.literal("unlockall").executes(c -> unlock(c, List.of(c.getSource().getPlayerOrException()), null, null));
		var unlockPlayers = Commands.argument("players", EntityArgument.players())
			.executes(c -> unlock(c, EntityArgument.getPlayers(c, "players"), null, null));
		for (Skills.Pillar pillar : Skills.Pillar.values()) {
			unlock.then(Commands.literal(pillar.key()).executes(c -> unlock(c, List.of(c.getSource().getPlayerOrException()), pillar, null)));
			unlockPlayers.then(Commands.literal(pillar.key()).executes(c -> unlock(c, EntityArgument.getPlayers(c, "players"), pillar, null)));
		}
		for (Classes.PlayerClass cls : Classes.PlayerClass.values()) {
			unlock.then(Commands.literal(cls.key()).executes(c -> unlock(c, List.of(c.getSource().getPlayerOrException()), null, cls)));
			unlockPlayers.then(Commands.literal(cls.key()).executes(c -> unlock(c, EntityArgument.getPlayers(c, "players"), null, cls)));
		}
		unlock.then(unlockPlayers);
		for (Skills.Pillar pillar : Skills.Pillar.values()) {
			set.then(Commands.argument("players", EntityArgument.players()).then(Commands.literal(pillar.key())
				.then(Commands.argument("level", IntegerArgumentType.integer(0, pillar.maxLevel))
					.executes(c -> set(c, pillar, IntegerArgumentType.getInteger(c, "level"))))));
			add.then(Commands.argument("players", EntityArgument.players()).then(Commands.literal(pillar.key())
				.then(Commands.argument("xp", IntegerArgumentType.integer(1))
					.executes(c -> add(c, pillar, IntegerArgumentType.getInteger(c, "xp"))))));
		}
		return Commands.literal("skills").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(set)
			.then(add)
			.then(Commands.literal("get").then(Commands.argument("player", EntityArgument.player()).executes(SkillCommands::get)))
			.then(Commands.literal("respec").then(Commands.argument("players", EntityArgument.players()).executes(c -> {
				Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
				players.forEach(Skills::respec);
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.respec", players.size()), true);
				return players.size();
			})))
			.then(unlock)
			.then(Commands.literal("reset").then(Commands.argument("players", EntityArgument.players()).executes(c -> {
				Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
				for (ServerPlayer p : players) {
					p.setAttached(Skills.PROGRESS, Skills.Progress.EMPTY);
					Skills.refresh(p);
				}
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.reset", players.size()), true);
				return players.size();
			})));
	}

	private static int set(CommandContext<CommandSourceStack> c, Skills.Pillar pillar, int level) throws CommandSyntaxException {
		Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
		for (ServerPlayer p : players) {
			Skills.Progress before = Skills.of(p);
			Map<String, Integer> xp = new HashMap<>(before.xp());
			xp.put(pillar.key(), Skills.total(level));
			xp.put(Skills.PACE_KEY, Skills.PACE);
			Map<String, Integer> ranks = new HashMap<>(before.ranks());
			Skills.Progress after = new Skills.Progress(Map.copyOf(xp), Map.copyOf(ranks));
			if (after.points(pillar) < 0) {
				// fewer levels than its perks cost: that pillar's perks come back to spend again
				Skills.forget(ranks, pillar);
				after = new Skills.Progress(Map.copyOf(xp), Map.copyOf(ranks));
			}
			p.setAttached(Skills.PROGRESS, after);
			Skills.refresh(p);
		}
		c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.set", name(pillar), level, players.size()), true);
		return players.size();
	}

	/**
	 * Everything in the tree, for testing: every pillar and the player's own classes at their top level, and every perk and
	 * class-tree node (forks, other classes' nodes and locked pages too) at its top rank. The ranks are marked taught and
	 * paid from no side, so they cost no points and the levels' points are all still there to spend on attributes. Forms
	 * their perks teach are taught. {@code reset} takes it all back; a {@code respec} keeps every perk at rank 1, as it keeps what a trainer taught.
	 */
	public static void unlockAll(ServerPlayer p) {
		Skills.Progress before = Skills.of(p);
		Map<String, Integer> xp = new HashMap<>(before.xp());
		for (Skills.Pillar pillar : Skills.Pillar.values()) {
			xp.put(pillar.key(), Skills.total(pillar.maxLevel));
		}
		xp.put(Skills.PACE_KEY, Skills.PACE);
		for (Classes.PlayerClass cls : Classes.both(p)) {
			xp.put(ClassTrees.XP_PREFIX + cls.key(), ClassTrees.total(ClassTrees.MAX_LEVEL));
		}
		Map<String, Integer> ranks = new HashMap<>(before.ranks());
		for (Skills.Perk perk : Skills.Perk.values()) {
			ranks.put(perk.key(), perk.maxRank);
			if (!perk.bridge()) {
				// taught ranks cost nothing (Skills.Progress#points); a bridge's ranks only cost the side they were paid from
				ranks.put(Learnables.taughtKey(perk), perk.maxRank);
			}
		}
		for (ClassTrees.Node node : ClassTrees.all()) {
			// a node's ranks only cost the class they were paid from (ClassTrees#points), so these are free
			ranks.put(node.rankKey(), node.maxRank());
		}
		p.setAttached(Skills.PROGRESS, new Skills.Progress(Map.copyOf(xp), Map.copyOf(ranks)));
		for (Skills.Perk perk : Skills.Perk.values()) {
			Learnables.spent(p, perk);
		}
		Skills.refresh(p);
	}

	/** {@code unlockall}: one pillar's tree, one class's, or (neither named) everything. */
	private static int unlock(CommandContext<CommandSourceStack> c, Collection<ServerPlayer> players, Skills.@Nullable Pillar pillar,
		Classes.@Nullable PlayerClass cls) {
		if (pillar == null && cls == null) {
			players.forEach(SkillCommands::unlockAll);
			c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.unlockall", players.size()), true);
			return players.size();
		}
		players.forEach(p -> unlockTree(p, pillar, cls));
		Component tree = pillar != null ? name(pillar) : Component.translatable("class.jaymoskingdoms." + cls.key());
		c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.unlockall.tree", tree, players.size()), true);
		return players.size();
	}

	/**
	 * One tree, as {@link #unlockAll} unlocks them all: the pillar's perks (its bridges too, but not the pages that moved to
	 * a class) or the class's nodes at their top rank, and that tree at its top level. The other trees are left as they are.
	 */
	private static void unlockTree(ServerPlayer p, Skills.@Nullable Pillar pillar, Classes.@Nullable PlayerClass cls) {
		Skills.Progress before = Skills.of(p);
		Map<String, Integer> xp = new HashMap<>(before.xp());
		Map<String, Integer> ranks = new HashMap<>(before.ranks());
		List<Skills.Perk> learned = new ArrayList<>();
		if (pillar != null) {
			xp.put(pillar.key(), Skills.total(pillar.maxLevel));
			xp.put(Skills.PACE_KEY, Skills.PACE);
			for (Skills.Perk perk : Skills.Perk.values()) {
				if (perk.in(pillar) && ClassTrees.moved(perk) == null) {
					learned.add(perk);
				}
			}
		} else if (cls != null) {
			xp.put(ClassTrees.XP_PREFIX + cls.key(), ClassTrees.total(ClassTrees.MAX_LEVEL));
			for (ClassTrees.Node node : ClassTrees.tree(cls)) {
				ranks.put(node.rankKey(), node.maxRank());
				if (node.perk() != null) {
					learned.add(node.perk());
				}
			}
		}
		for (Skills.Perk perk : learned) {
			ranks.put(perk.key(), perk.maxRank);
			if (!perk.bridge()) {
				ranks.put(Learnables.taughtKey(perk), perk.maxRank);
			}
		}
		p.setAttached(Skills.PROGRESS, new Skills.Progress(Map.copyOf(xp), Map.copyOf(ranks)));
		learned.forEach(perk -> Learnables.spent(p, perk));
		Skills.refresh(p);
	}

	private static int add(CommandContext<CommandSourceStack> c, Skills.Pillar pillar, int xp) throws CommandSyntaxException {
		Collection<ServerPlayer> players = EntityArgument.getPlayers(c, "players");
		players.forEach(p -> Skills.grant(p, pillar, xp));
		c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.add", xp, name(pillar), players.size()), true);
		return players.size();
	}

	private static int get(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer p = EntityArgument.getPlayer(c, "player");
		Skills.Progress progress = Skills.of(p);
		c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.get", p.getDisplayName()), false);
		for (Skills.Pillar pillar : Skills.Pillar.values()) {
			c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.skills.get.pillar", name(pillar),
				progress.level(pillar), pillar.maxLevel, progress.xp(pillar), progress.points(pillar)), false);
		}
		return 1;
	}

	private static Component name(Skills.Pillar pillar) {
		return Component.translatable("skill.jaymoskingdoms." + pillar.key());
	}
}
