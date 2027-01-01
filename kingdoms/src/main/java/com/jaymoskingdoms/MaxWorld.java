package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.night.undead.ZombieHordes;
import com.jaymoskingdoms.player.skills.Stats;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /maxworld}: a test switch that puts the whole world at its top world tier with nothing held back. Andy, 2026-12-23:
 * "the next time i launch i want to test what the world becomes at max world tier, i want to see everything possible so
 * that should remove every restriction".
 * <p>
 * While it's on (saved on the Overworld, so it lasts through restarts until {@code /maxworld undo}):
 * <ul>
 * <li>the world's own tier ({@link WorldTiers#floor}) is Legend, so every player stands in Legend and every foe near them
 * takes it;</li>
 * <li>every player, and anyone who joins while it's on, has Legend open and stands in it, so whatever a tier holds back
 * ({@link TierGate}, illager forts, steam towns, the Deeps and the rest) is open. Their deeds, great foes and Knowledge are
 * left as they are (Andy's pick: Knowledge is its own command, {@code /knowledge <level>});</li>
 * <li>the world counts as fully aged ({@link #aged}): zombie hordes at full strength, horde days and Doomsday omens without
 * waiting their days.</li>
 * </ul>
 * Each player's tier and opened tier from before are kept on them ({@link #BEFORE}) and put back on the undo (or when they
 * next join, if they were away); deeds and Knowledge gained meanwhile stay. The player's own unlocks (skills, powers,
 * spells) are {@code /unlockall}'s.
 * Ops, or a single player world's owner, as {@code /unlockall} is.
 */
public final class MaxWorld {
	/** On the Overworld while it's on: the world's floor tier from before. Saved. */
	static final AttachmentType<Integer> ON = AttachmentRegistry.create(JaymosKingdoms.id("max_world"),
		builder -> builder.persistent(Codec.INT));

	/** A player's world tier standing from before the switch: the tier they stood in and the highest opened to them by hand. */
	record Before(int tier, int unlocked) {
		static final Codec<Before> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("tier").forGetter(Before::tier),
			Codec.INT.fieldOf("unlocked").forGetter(Before::unlocked)
		).apply(i, Before::new));
	}

	/** On a player lifted by the switch: how they stood before it. Saved. */
	static final AttachmentType<Before> BEFORE = AttachmentRegistry.create(JaymosKingdoms.id("max_world_before"),
		builder -> builder.persistent(Before.CODEC));

	/**
	 * The day the world counts as while it's on: past the hordes' quiet days and their whole ramp
	 * ({@link ZombieHordes#GRACE_DAYS} + {@link ZombieHordes#RAMP_DAYS}), and past Doomsday's first night.
	 */
	static final long AGED_DAY = Math.max(ZombieHordes.GRACE_DAYS + ZombieHordes.RAMP_DAYS, com.jaymoskingdoms.disasters.Doomsday.MIN_DAY);

	private MaxWorld() {
	}

	static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> command(dispatcher));
	}

	/** Whether the switch is on for {@code server}'s world. */
	public static boolean on(MinecraftServer server) {
		return server != null && Factions.level(server).hasAttached(ON);
	}

	/** {@code day} as the world counts it: at least {@link #AGED_DAY} while the switch is on. */
	public static long aged(MinecraftServer server, long day) {
		return on(server) ? Math.max(day, AGED_DAY) : day;
	}

	/** Turns it on (again: anyone not yet lifted is). Returns whether it was off. */
	public static boolean start(MinecraftServer server) {
		boolean was = on(server);
		if (!was) {
			Factions.level(server).setAttached(ON, WorldTiers.floor(server));
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			lift(player);
		}
		WorldTiers.setFloor(server, WorldTiers.Tier.LEGEND.ordinal());
		return !was;
	}

	/** Turns it off: the world's floor and everyone online back as they were. Returns whether it was on. */
	public static boolean stop(MinecraftServer server) {
		Integer floor = Factions.level(server).getAttached(ON);
		if (floor == null) {
			return false;
		}
		Factions.level(server).removeAttached(ON);
		WorldTiers.setFloor(server, floor);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			putBack(player);
		}
		return true;
	}

	/**
	 * A player joining ({@code WorldTiers}' join, before the world's floor lifts them): lifted while it's on, put back if it was
	 * turned off while they were away.
	 */
	static void joined(ServerPlayer player) {
		if (on(player.level().getServer())) {
			lift(player);
		} else {
			putBack(player);
		}
	}

	/** Legend opened to {@code player} and stood in, their standing from before kept (only the first time). */
	static void lift(ServerPlayer player) {
		WorldTiers.Progress was = WorldTiers.progress(player);
		if (!player.hasAttached(BEFORE)) {
			player.setAttached(BEFORE, new Before(WorldTiers.of(player).ordinal(), was.unlocked()));
		}
		int top = WorldTiers.Tier.LEGEND.ordinal();
		if (was.unlocked() < top) {
			// (quietly: the one line is the tier's own "entered")
			player.setAttached(WorldTiers.PROGRESS, new WorldTiers.Progress(was.foes(), was.feats(), top));
			Stats.attributes(player);
		}
		if (WorldTiers.of(player).ordinal() < top) {
			WorldTiers.set(player, WorldTiers.Tier.LEGEND);
		}
	}

	/** {@code player}'s tier and opened tier as they were before the switch, if it lifted them (deeds gained meanwhile stay). */
	static void putBack(ServerPlayer player) {
		Before before = player.getAttached(BEFORE);
		if (before == null) {
			return;
		}
		player.removeAttached(BEFORE);
		WorldTiers.Progress now = WorldTiers.progress(player);
		player.setAttached(WorldTiers.PROGRESS, new WorldTiers.Progress(now.foes(), now.feats(), before.unlocked()));
		Stats.attributes(player);
		// (not below the world's own floor, as anyone)
		int tier = Math.max(before.tier(), WorldTiers.floor(player.level().getServer()));
		if (WorldTiers.of(player).ordinal() != tier) {
			WorldTiers.set(player, WorldTiers.Tier.byOrdinal(tier));
		}
	}

	private static boolean allowed(CommandSourceStack source) {
		// ops, and in single player its owner, cheats on or not (as /unlockall)
		ServerPlayer player = source.getPlayer();
		return Commands.LEVEL_GAMEMASTERS.check(source.permissions())
			|| player != null && source.getServer().isSingleplayerOwner(player.nameAndId());
	}

	private static void command(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("maxworld").requires(MaxWorld::allowed)
			.executes(MaxWorld::startCommand)
			.then(Commands.literal("undo").executes(MaxWorld::stopCommand)));
		// (Andy's pick: Knowledge on its own command) /knowledge shows yours, /knowledge <0-5> [player] sets it
		dispatcher.register(Commands.literal("knowledge").requires(MaxWorld::allowed)
			.executes(c -> {
				ServerPlayer player = c.getSource().getPlayerOrException();
				c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.knowledge.is", Knowledge.level(player)), false);
				return Knowledge.level(player);
			})
			.then(Commands.argument("level", IntegerArgumentType.integer(0, Knowledge.MAX))
				.executes(c -> knowledgeCommand(c, c.getSource().getPlayerOrException()))
				.then(Commands.argument("player", EntityArgument.player())
					.executes(c -> knowledgeCommand(c, EntityArgument.getPlayer(c, "player"))))));
	}

	private static int knowledgeCommand(CommandContext<CommandSourceStack> c, ServerPlayer player) {
		int level = IntegerArgumentType.getInteger(c, "level");
		Knowledge.set(player, level);
		c.getSource().sendSuccess(() -> Component.translatable("command.jaymoskingdoms.knowledge.set", CharacterNames.nameOf(player), level), true);
		return 1;
	}

	private static int startCommand(CommandContext<CommandSourceStack> c) {
		boolean fresh = start(c.getSource().getServer());
		c.getSource().sendSuccess(() -> Component.translatable(fresh ? "command.jaymoskingdoms.maxworld.on" : "command.jaymoskingdoms.maxworld.again")
			.withStyle(ChatFormatting.GOLD), true);
		return 1;
	}

	private static int stopCommand(CommandContext<CommandSourceStack> c) {
		boolean was = stop(c.getSource().getServer());
		c.getSource().sendSuccess(() -> Component.translatable(was ? "command.jaymoskingdoms.maxworld.off" : "command.jaymoskingdoms.maxworld.not_on")
			.withStyle(ChatFormatting.GRAY), true);
		return was ? 1 : 0;
	}
}
