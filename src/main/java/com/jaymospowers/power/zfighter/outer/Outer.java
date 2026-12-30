package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.PodMarks;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Coming and going from the {@link OuterWorld}s, and who has found which. One is found by coming near it out in the dark ({@link #SEEN}), or by
 * standing on it; from then on it has its name on the glass and its place on the star map, to set a course for.
 */
public final class Outer {
	// ---- tuning ----
	/** How near one's face it's found (blocks). */
	private static final double SEEN = 900.0;
	private static final int EVERY = 20;
	/** How high over the ground you come into its air, and the highest that may be. */
	private static final int OVER = 190, HIGHEST = 296;

	/** On a player: the ones they've found, a bit each. Their own game is told. */
	private static final AttachmentType<Long> KNOWN = AttachmentRegistry.create(JaymosPowers.id("outer_worlds_known"),
		b -> b.persistent(Codec.LONG).copyOnDeath().syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.targetOnly()));

	private Outer() {
	}

	public static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, JaymosPowers.id("outer_worlds"), OuterGenerator.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Outer::tick);
		OuterFolks.init();
		OuterLife.init();
		OuterMinds.init();
		OuterLaw.init();
		OuterFolkTalk.init();
		OuterCrews.init();
		OuterTroubles.init();
		OuterAir.init();
		OuterWeather.init();
		OuterCommand.init();
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			OuterWorld on = OuterWorld.of(player);
			if (on != null) {
				find(player, on);
			} else if (player.level().dimension() == SpaceFlight.DEEP_SPACE) {
				Vec3 at = player.position();
				for (OuterWorld world : OuterWorld.values()) {
					if (at.distanceTo(world.centre()) - world.radius() < SEEN) {
						find(player, world);
					}
				}
			}
		}
	}

	// ---------------------------------------------------------------- who has found which

	public static boolean knows(Player player, OuterWorld world) {
		return player.isCreative() || (player.getAttachedOrElse(KNOWN, 0L) & 1L << world.ordinal()) != 0L;
	}

	/** Whether course {@code index} is to one that {@code player} has found. */
	public static boolean knows(Player player, int index) {
		OuterWorld world = OuterWorld.of(index);
		return world != null && knows(player, world);
	}

	static void find(ServerPlayer player, OuterWorld world) {
		long known = player.getAttachedOrElse(KNOWN, 0L);
		if ((known & 1L << world.ordinal()) == 0L) {
			player.setAttached(KNOWN, known | 1L << world.ordinal());
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.outer.found", world.title()).withStyle(ChatFormatting.AQUA));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.3F);
		}
	}

	// ---------------------------------------------------------------- where

	/** Which place of the star map ({@code level}, {@code x}) is on: one of these by its course, else as {@link ZFighterSpace#indexOf}. */
	public static int index(Level level, double x) {
		return OuterWorld.on(level) ? OuterWorld.at(x).course() : ZFighterSpace.indexOf(level.dimension());
	}

	public static @Nullable ServerLevel level(MinecraftServer server) {
		return server.getLevel(OuterWorld.LEVEL);
	}

	/** Where somebody comes into {@code world}'s air from {@code at}: over the part of it they're over, high above the ground. */
	public static Vec3 arrival(ServerLevel level, OuterWorld world, Vec3 at) {
		Vec3 spot = world.spot(at);
		int x = (int) Math.floor(spot.x), z = (int) Math.floor(spot.z);
		return new Vec3(x + 0.5, Math.min(HIGHEST, OuterLand.of(world, level.getSeed()).top(x, z) + OVER), z + 0.5);
	}

	/** Where {@code player}'s ship is set down on {@code world} by itself: where it last lifted off from, or open ground near its middle. */
	public static BlockPos ground(ServerLevel level, OuterWorld world, ServerPlayer player) {
		BlockPos mark = PodMarks.wantsNew(player) ? null : PodMarks.mark(player, world.course());
		if (mark != null) {
			level.getChunk(mark.getX() >> 4, mark.getZ() >> 4);
			return new BlockPos(mark.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, mark.getX(), mark.getZ()), mark.getZ());
		}
		// (somewhere new each time it's asked for)
		return down(level, world, PodMarks.wantsNew(player) ? level.getRandom().nextInt(6000) - 3000 : 0);
	}

	/** Somewhere to come down on {@code world}, {@code turn} blocks off the usual place. */
	static BlockPos down(ServerLevel level, OuterWorld world, int turn) {
		OuterTowns towns = OuterLand.of(world, level.getSeed()).towns();
		OuterTowns.Town town = towns == null || turn != 0 ? null : towns.near(world.middle(), 0);
		if (town != null) {
			// (on their pad, if somebody lives there)
			return new BlockPos(town.house(7)[0], town.y() + 1, town.house(7)[1]);
		}
		return world.landing(level.getSeed(), world.middle() + turn, turn / 2);
	}

	/** How {@code player} is pulled where they are, as a share of home; 1 on none of these. */
	public static double weight(Player player) {
		OuterWorld world = OuterWorld.of(player);
		return world == null ? 1.0 : world.gravity;
	}

	/** Down on one, by whatever way. */
	public static void arrived(ServerPlayer player, OuterWorld world) {
		find(player, world);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_landed", world.title()).withStyle(ChatFormatting.AQUA));
	}
}
