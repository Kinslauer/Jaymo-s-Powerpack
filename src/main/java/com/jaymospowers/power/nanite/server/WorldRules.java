package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.Txt;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoOpening;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.WorldPowers;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * What whoever runs a world sets for everyone in it, with /nanoworld (ops only):
 * - /nanoworld lists it all;
 * - /nanoworld <power> off|on switches a power off (or back on) for everyone ("all" for every power);
 * - /nanoworld costs off|on: off makes every power free for everyone, as in creative (on: they cost energy in
 *   survival, the default; see EnergyRules);
 * The world keeps it all; everyone's game is told.
 */
public final class WorldRules {
	private WorldRules() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			final Integer saved = server.overworld().getAttached(NanoAttachments.WORLD_OFF);
			WorldPowers.off = saved != null ? saved : 0;
			final Integer flags = server.overworld().getAttached(NanoAttachments.WORLD_FLAGS);
			WorldPowers.setFlags(flags != null ? flags : 0);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WorldPowers.off = 0;
			WorldPowers.setFlags(0);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> tell(handler.player));
		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			final com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("nanoworld")
				.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.executes(WorldRules::list)
				.then(Commands.literal("costs")
					.then(Commands.literal("off").executes(context -> flag(context, WorldPowers.FREE_PLAY, true)))
					.then(Commands.literal("on").executes(context -> flag(context, WorldPowers.FREE_PLAY, false))));
			// (Andy 2026-12-10) test commands for ops: no slash commands for player features, so these are only for testing
			dispatcher.register(Commands.literal("nanites").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("max").then(Commands.argument("players", EntityArgument.players()).executes(context -> max(context, true))))
				.then(Commands.literal("reset").then(Commands.argument("players", EntityArgument.players()).executes(context -> max(context, false)))));
			// (the mod's starter switch is gone: nobody gets free nanites in the pack, the Mad Tinkerer gives them; Andy's nanite pick I5)
			dispatcher.register(root
				.then(Commands.argument("power", StringArgumentType.word())
					.suggests((context, builder) -> SharedSuggestionProvider.suggest(
						java.util.stream.Stream.concat(java.util.stream.Stream.of("all"), NanoFeatures.NAMES.stream()), builder))
					.then(Commands.literal("off").executes(context -> set(context, false)))
					.then(Commands.literal("on").executes(context -> set(context, true)))));
		});
	}

	/**
	 * {@code /nanites max <players>}: nanites put in them if they have none, every power open and switched on, energy and minerals
	 * full (see NanoOpening.openAll). {@code /nanites reset <players>}: back to a new host's starter powers.
	 */
	private static int max(final CommandContext<CommandSourceStack> context, final boolean max) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
		int n = 0;
		for (ServerPlayer player : EntityArgument.getPlayers(context, "players")) {
			NanoState state = NanoAttachments.get(player);
			if (!max && !state.absorbed()) {
				continue;
			}
			if (!state.absorbed()) {
				state = NanoOpening.fresh(player, state.withAbsorbed(true));
			}
			NanoServer.setForm(player, max ? NanoOpening.openAll(player, state) : NanoOpening.fresh(player, state));
			n++;
		}
		final int count = n;
		NaniteBody.LOG.info("[nanotech] {}: nanites {} for {} player(s)", context.getSource().getTextName(), max ? "maxed" : "reset", count);
		context.getSource().sendSuccess(() -> (max ? Txt.t("command.maxed", "Every nanite power is open and on for %s player(s), energy and minerals full.", count)
			: Txt.t("command.reset", "Nanites back to the starter powers for %s player(s).", count)).withStyle(ChatFormatting.AQUA), true);
		return count;
	}

	private static int list(final CommandContext<CommandSourceStack> context) {
		final StringBuilder names = new StringBuilder();
		if ((WorldPowers.off & NanoFeatures.MASTER) != 0) {
			names.append("all");
		}
		for (String name : NanoFeatures.NAMES) {
			if ((WorldPowers.off & NanoFeatures.byName(name)) != 0) {
				names.append(names.isEmpty() ? "" : ", ").append(name);
			}
		}
		context.getSource().sendSuccess(() -> (names.isEmpty() ? Txt.t("world.all_allowed", "Every Nanites power is allowed in this world.")
			: Txt.t("world.switched_off_list", "Switched off for everyone in this world: %s. (/nanoworld <power> on to allow one again)", names.toString()))
			.withStyle(ChatFormatting.AQUA), false);
		context.getSource().sendSuccess(() -> (WorldPowers.freePlay
			? Txt.t("world.free", "Powers are free for everyone here, as in creative. (/nanoworld costs on to make them cost energy in survival)")
			: Txt.t("world.cost", "Powers cost energy in survival here. (/nanoworld costs off to make them free for everyone)")).withStyle(ChatFormatting.AQUA), false);
		return 1;
	}

	/** Sets one of the world's flags (see WorldPowers) for everyone. */
	private static int flag(final CommandContext<CommandSourceStack> context, final int flag, final boolean set) {
		final MinecraftServer server = context.getSource().getServer();
		final int flags = set ? WorldPowers.flags() | flag : WorldPowers.flags() & ~flag;
		WorldPowers.setFlags(flags);
		server.overworld().setAttached(NanoAttachments.WORLD_FLAGS, flags);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tell(player);
		}
		final Component said = set ? Txt.t("world.now_free", "Powers are now free for everyone in this world, as in creative.")
			: Txt.t("world.now_cost", "Powers now cost energy in survival in this world.");
		NaniteBody.LOG.info("[nanotech] {}: {}", context.getSource().getTextName(), said.getString());
		context.getSource().sendSuccess(() -> said.copy().withStyle(ChatFormatting.AQUA), true);
		return 1;
	}

	private static int set(final CommandContext<CommandSourceStack> context, final boolean on) {
		final String name = StringArgumentType.getString(context, "power");
		final int bit = NanoFeatures.byName(name);
		if (bit == 0) {
			context.getSource().sendFailure(Txt.t("world.no_such_power", "No power called \"%s\" (try: all, %s)", name, String.join(", ", NanoFeatures.NAMES)));
			return 0;
		}
		final MinecraftServer server = context.getSource().getServer();
		// "all on" allows every power again (any switched off one by one too), as it says; "all off" switches powers off as a whole
		WorldPowers.off = on ? bit == NanoFeatures.MASTER ? 0 : WorldPowers.off & ~bit : WorldPowers.off | bit;
		server.overworld().setAttached(NanoAttachments.WORLD_OFF, WorldPowers.off);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			tell(player);
		}
		NaniteBody.LOG.info("[nanotech] {} switched {} {} for this world", context.getSource().getTextName(), name, on ? "on" : "off");
		context.getSource().sendSuccess(() -> (name.equals("all")
			? (on ? Txt.t("world.every_power_allowed", "Every power is now allowed in this world.")
				: Txt.t("world.every_power_off", "Every power is now switched off for everyone in this world."))
			: (on ? Txt.t("world.power_allowed", "The %s power is now allowed in this world.", name)
				: Txt.t("world.power_off", "The %s power is now switched off for everyone in this world.", name))).withStyle(ChatFormatting.AQUA), true);
		return 1;
	}

	/** Tells this player's game what this world has set (powers switched off, and its flags). */
	private static void tell(final ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, NanoPayloads.WorldOff.TYPE)) {
			ServerPlayNetworking.send(player, new NanoPayloads.WorldOff(WorldPowers.off, WorldPowers.flags()));
		}
	}
}
