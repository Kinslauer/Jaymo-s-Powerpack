package com.jaymospowers.power.zfighter.perrito;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.chrono.future.LosPerrito;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.serialization.Codec;
import java.net.URI;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Los Perrito, the city of the Maw (Andy, 2026-12-28: "los perrito should now be part of the maw since we swapped the future to
 * mosslorn"): a great city broken off and burnt out, on the wasteland east of the broken world, with the Lost Cities' ruins
 * running up to it on every side ({@link PerritoMap} brings it, {@link PerritoRuin} is what became of it).
 */
public final class Perrito {
	/** How near the Maw (blocks off its middle, in deep space) somebody has to be for the city to be fetched, and how often that is looked at (ticks). */
	private static final double WANTED_FROM = 1500.0;
	private static final int LOOK_EVERY = 100;
	/** On a player: they have been told whose map the city is. */
	private static final AttachmentType<Boolean> CREDITED = AttachmentRegistry.create(JaymosPowers.id("los_perrito_credited"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	private Perrito() {
	}

	public static void init() {
		ServerLifecycleEvents.SERVER_STARTING.register(PerritoMap::starting);
		ServerLifecycleEvents.SERVER_STARTED.register(PerritoMap::started);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> PerritoMap.stopped());
		ServerTickEvents.END_SERVER_TICK.register(Perrito::tick);
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> commands(dispatcher));
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 0) {
			return;
		}
		ServerLevel maw = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level());
		if (maw == null) {
			return;
		}
		if (PerritoMap.stage() == PerritoMap.Stage.READY) {
			for (ServerPlayer player : maw.players()) {
				if (PerritoMap.covers(player.chunkPosition()) && !player.getAttachedOrElse(CREDITED, false)) {
					credit(player);
				}
			}
		} else if (!maw.players().isEmpty() || near(server)) {
			want(server);
		}
	}

	/** The city will be needed: its map is fetched, if it hasn't been. */
	public static void want(MinecraftServer server) {
		if (!(server instanceof GameTestServer)) {
			PerritoMap.begin(server, false);
		}
	}

	private static boolean near(MinecraftServer server) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		Vec3 centre = space == null || space.players().isEmpty() ? null : SpaceFlight.centre(ZFighterSpace.MAW);
		if (centre != null) {
			for (ServerPlayer player : space.players()) {
				if (player.position().distanceToSqr(centre) < WANTED_FROM * WANTED_FROM) {
					return true;
				}
			}
		}
		return false;
	}

	/** Whose map it is, once: the map's licence asks for it. */
	public static void credit(ServerPlayer player) {
		player.setAttached(CREDITED, true);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.perrito.credit").withStyle(style -> style.withColor(ChatFormatting.GRAY)
			.withClickEvent(new ClickEvent.OpenUrl(URI.create(LosPerrito.PERRITO.creditUrl())))));
	}

	// ---- an operator's commands ---------------------------------------------------------------------------------------

	private static void commands(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("losperrito")
			.requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
			.then(Commands.literal("fetch").executes(c -> {
				PerritoMap.begin(c.getSource().getServer(), true);
				return status(c.getSource());
			}))
			.then(Commands.literal("status").executes(c -> status(c.getSource())))
			.then(Commands.literal("go").executes(c -> go(c.getSource(), c.getSource().getPlayerOrException()))));
	}

	private static int status(CommandSourceStack source) {
		PerritoMap.Place at = PerritoMap.place();
		source.sendSuccess(() -> Component.literal("Los Perrito in the Maw: " + PerritoMap.stage() + " " + PerritoMap.percent() + "%"
			+ (PerritoMap.failure().isEmpty() ? "" : " (" + PerritoMap.failure() + ")")
			+ (at == null ? "" : ", from " + at.minX() * 16 + ", " + at.minZ() * 16 + " to " + (at.maxX() * 16 + 15) + ", " + (at.maxZ() * 16 + 15))), false);
		return 1;
	}

	/** Puts {@code player} down in the thick of the city. */
	private static int go(CommandSourceStack source, ServerPlayer player) {
		PerritoMap.Place at = PerritoMap.place();
		ServerLevel maw = source.getServer().getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level());
		if (at == null || maw == null) {
			return status(source);
		}
		int x = (at.cutX() + PerritoPlan.WINDOW / 2) * 16 + 8, z = (at.cutZ() + PerritoPlan.WINDOW / 2) * 16 + 8;
		maw.getChunk(x >> 4, z >> 4);
		player.teleportTo(maw, x + 0.5, maw.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) + 1.0, z + 0.5, Set.of(), player.getYRot(), 0.0F, true);
		return 1;
	}
}
