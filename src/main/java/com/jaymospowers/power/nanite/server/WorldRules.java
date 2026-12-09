package com.jaymospowers.power.nanite.server;

import com.jaymospowers.power.nanite.Txt;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * What whoever runs a world sets for everyone in it, with /nanoworld (ops only):
 * - /nanoworld lists it all;
 * - /nanoworld <power> off|on switches a power off (or back on) for everyone ("all" for every power);
 * - /nanoworld costs off|on: off makes every power free for everyone, as in creative (on: they cost energy in
 *   survival, the default; see EnergyRules);
 * - /nanoworld starter off|on: off means new players don't get a free Nanites item the first time they join (they
 *   craft them instead);
 * - /nanoworld skindeep open|locked (only with Skin Deep installed too): open lets everyone use all of Skin Deep's
 *   powers; locked (the default) keeps its big ones waiting for nanites (see compat.SkinDeep).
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
					.then(Commands.literal("on").executes(context -> flag(context, WorldPowers.FREE_PLAY, false))))
				.then(Commands.literal("starter")
					.then(Commands.literal("off").executes(context -> flag(context, WorldPowers.NO_STARTER, true)))
					.then(Commands.literal("on").executes(context -> flag(context, WorldPowers.NO_STARTER, false))));
			if (com.jaymospowers.power.nanite.compat.SkinDeep.LOADED) {
				// with Skin Deep installed too: are its big powers locked until you have nanites (the default), or open to everyone?
				root.then(Commands.literal("skindeep")
					.then(Commands.literal("open").executes(context -> flag(context, WorldPowers.SKIN_DEEP_OPEN, true)))
					.then(Commands.literal("locked").executes(context -> flag(context, WorldPowers.SKIN_DEEP_OPEN, false))));
			}
			dispatcher.register(root
				.then(Commands.argument("power", StringArgumentType.word())
					.suggests((context, builder) -> SharedSuggestionProvider.suggest(
						java.util.stream.Stream.concat(java.util.stream.Stream.of("all"), NanoFeatures.NAMES.stream()), builder))
					.then(Commands.literal("off").executes(context -> set(context, false)))
					.then(Commands.literal("on").executes(context -> set(context, true)))));
		});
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
		context.getSource().sendSuccess(() -> (WorldPowers.noStarter
			? Txt.t("world.no_starter", "New players have to craft their nanites. (/nanoworld starter on to give them a free Nanites item on their first join)")
			: Txt.t("world.starter", "New players get a free Nanites item on their first join. (/nanoworld starter off to make them craft their own)"))
			.withStyle(ChatFormatting.AQUA), false);
		if (com.jaymospowers.power.nanite.compat.SkinDeep.LOADED) {
			context.getSource().sendSuccess(() -> (WorldPowers.skinDeepOpen
				? Txt.t("world.skindeep_open", "Skin Deep's powers are open to everyone here, nanites or not. (/nanoworld skindeep locked to make its big powers wait for nanites)")
				: Txt.t("world.skindeep_locked", "Skin Deep's big powers wait for nanites here: without them, only its swarm, cube, squeezing through and soft landings. (/nanoworld skindeep open to open them all)"))
				.withStyle(ChatFormatting.AQUA), false);
		}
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
		final Component said = flag == WorldPowers.FREE_PLAY
			? (set ? Txt.t("world.now_free", "Powers are now free for everyone in this world, as in creative.")
				: Txt.t("world.now_cost", "Powers now cost energy in survival in this world."))
			: flag == WorldPowers.SKIN_DEEP_OPEN
			? (set ? Txt.t("world.now_skindeep_open", "Skin Deep's powers are now open to everyone in this world, nanites or not.")
				: Txt.t("world.now_skindeep_locked", "Skin Deep's big powers now wait for nanites in this world."))
			: (set ? Txt.t("world.now_no_starter", "New players now have to craft their nanites in this world.")
				: Txt.t("world.now_starter", "New players now get a free Nanites item on their first join."));
		if (flag == WorldPowers.SKIN_DEEP_OPEN) {
			com.jaymospowers.power.nanite.compat.SkinDeep.changedForEveryone(server);
		}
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
