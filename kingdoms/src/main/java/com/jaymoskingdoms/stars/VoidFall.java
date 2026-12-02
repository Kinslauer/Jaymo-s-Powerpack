package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.bosses.BossConstellations;
import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The way down to the Void Sovereign: one who has slain the Sun Herald, on a world played at Legend, falling through the
 * bottom of the sky realm (Jaymo's Powers' Aether, under its lowest islands) does not land back home but drops onto the
 * nearest abyssal island over the End's void ({@code worldgen/structure/void_island}). Anyone else falls home as before.
 * The islands can also be reached through the End itself. Celestial Ascent dropped its worthy into its Abyss the same way
 * (by lonitys, GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 * <p>
 * Only the Aether that is a world of its own: in a One Dimension world the Aether's underside opens on the Cloud Sea and
 * the Overworld, the way down everyone takes, so it is left alone.
 */
public final class VoidFall {
	static final ResourceKey<Level> AETHER = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "aether"));
	static final ResourceKey<Structure> ISLAND = ResourceKey.create(Registries.STRUCTURE, JaymosKingdoms.id("void_island"));
	/** Under this height in the Aether the void takes you (Powers sends you home below y -8). */
	static final double FALL_Y = 0.0;
	/** How far (chunks) to look for an island, how far round it for its abyssal stone, and how long before trying again. */
	static final int SEARCH_CHUNKS = 100, STONE_REACH = 32, RETRY_TICKS = 100;
	private static final Map<UUID, Long> TRIED = new HashMap<>();

	private VoidFall() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(VoidFall::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> TRIED.clear());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel aether = server.getLevel(AETHER);
		if (aether == null) {
			return;
		}
		for (ServerPlayer player : new ArrayList<>(aether.players())) {
			if (player.isAlive() && !player.isSpectator() && player.getY() < FALL_Y && worthy(player)) {
				long now = server.getTickCount();
				Long last = TRIED.get(player.getUUID());
				if (last == null || now - last > RETRY_TICKS) {
					TRIED.put(player.getUUID(), now);
					drop(server, player);
				}
			}
		}
	}

	static boolean worthy(ServerPlayer player) {
		return WorldTiers.of(player) == WorldTiers.Tier.LEGEND && BossConstellations.has(player, "jaymoskingdoms:sun_herald");
	}

	private static void drop(MinecraftServer server, ServerPlayer player) {
		ServerLevel end = server.getLevel(Level.END);
		if (end == null) {
			return;
		}
		Optional<Holder.Reference<Structure>> island = server.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ISLAND);
		if (island.isEmpty()) {
			return;
		}
		BlockPos from = BlockPos.containing(player.getX(), 30, player.getZ());
		Pair<BlockPos, Holder<Structure>> found = end.getChunkSource().getGenerator().findNearestMapStructure(end, HolderSet.direct(island.get()),
			from, SEARCH_CHUNKS, false);
		if (found == null) {
			return;
		}
		BlockPos stand = stone(end, found.getFirst());
		if (stand == null) {
			return;
		}
		player.resetFallDistance();
		player.teleport(new TeleportTransition(end, Vec3.atBottomCenterOf(stand), Vec3.ZERO, player.getYRot(), player.getXRot(), TeleportTransition.DO_NOTHING));
		player.sendOverlayMessage(Component.translatable("gui.jaymoskingdoms.void_fall").withColor(VoidSovereign.COLOR));
		end.playSound(null, stand, SoundEvents.WARDEN_EMERGE, SoundSource.AMBIENT, 1.5F, 0.4F);
	}

	/** The top of the island's abyssal stone nearest {@code at}: the block over it, or null if none was found. */
	static @Nullable BlockPos stone(ServerLevel end, BlockPos at) {
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (int dx = -STONE_REACH; dx <= STONE_REACH; dx += 4) {
			for (int dz = -STONE_REACH; dz <= STONE_REACH; dz += 4) {
				int x = at.getX() + dx, z = at.getZ() + dz;
				for (int y = 64; y > end.getMinY(); y--) {
					BlockPos p = new BlockPos(x, y, z);
					var block = end.getBlockState(p).getBlock();
					if (block instanceof AbyssalStoneBlock || block == Stars.VOID_ESSENCE_ORE) {
						double d = dx * dx + dz * dz;
						if (d < bestDist && end.getBlockState(p.above()).isAir() && end.getBlockState(p.above(2)).isAir()) {
							bestDist = d;
							best = p.above();
						}
						break;
					}
				}
			}
		}
		return best;
	}
}
