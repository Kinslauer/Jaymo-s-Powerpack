package com.jaymospowers.power.web.reef;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * The Black Reef eats what's left on it (Andy's pick, 2026-12-29): a block anybody puts down there sinks into it within a day, and a
 * thing lying on the ground goes in a few minutes, so nobody lives there. What a chest held is spat out when it goes. Ships, pods and
 * the dead are too much for it.
 */
public final class ReefHunger {
	// ---- tuning ----
	/** How long a block put down there lasts (ticks, by chance between them), and a dropped thing. */
	private static final int LEAST = 12_000, MOST = 24_000, DROPPED = 4_200;
	/** How often it looks (ticks), how many blocks it takes a look at the most, and how near a player it takes dropped things. */
	private static final int LOOKS = 40, GULPS = 6;
	private static final double NEAR = 48.0;
	/** How near a lamp has to be to count towards the light somebody is making (blocks). */
	private static final int LIT = 24;
	private static final int VIOLET = 0x3A2A58;

	/** A block put down there, and when it goes (the game's time). */
	public record Morsel(BlockPos at, long due) {
		static final Codec<Morsel> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("at").forGetter(Morsel::at), Codec.LONG.fieldOf("due").forGetter(Morsel::due)).apply(i, Morsel::new));
	}

	/** On a chunk of the Reef: what's been put down in it. */
	public static final AttachmentType<List<Morsel>> LAID = AttachmentRegistry.create(JaymosPowers.id("black_reef_laid"), b -> b.persistent(Morsel.CODEC.listOf()));

	private static final Set<Long> CHUNKS = new HashSet<>();

	private ReefHunger() {
	}

	static void register() {
		ServerChunkEvents.CHUNK_LOAD.register((level, chunk, fresh) -> {
			if (!fresh && ReefWorld.is(level) && chunk.hasAttached(LAID)) {
				CHUNKS.add(chunk.getPos().pack());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CHUNKS.clear());
		ServerTickEvents.END_SERVER_TICK.register(ReefHunger::tick);
	}

	/** Somebody put a block down at {@code at}. */
	public static void laid(ServerLevel level, BlockPos at) {
		if (!ReefWorld.is(level) || level.getBlockState(at).isAir()) {
			return;
		}
		LevelChunk chunk = level.getChunkAt(at);
		List<Morsel> laid = new ArrayList<>(chunk.getAttachedOrElse(LAID, List.of()));
		laid.removeIf(morsel -> morsel.at.equals(at));
		laid.add(new Morsel(at.immutable(), level.getGameTime() + LEAST + level.getRandom().nextInt(MOST - LEAST)));
		chunk.setAttached(LAID, List.copyOf(laid));
		CHUNKS.add(chunk.getPos().pack());
	}

	/** Whether somebody put down what stands at {@code at}. */
	public static boolean laidAt(ServerLevel level, BlockPos at) {
		LevelChunk chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
		if (chunk == null) {
			return false;
		}
		for (Morsel morsel : chunk.getAttachedOrElse(LAID, List.<Morsel>of())) {
			if (morsel.at.equals(at)) {
				return true;
			}
		}
		return false;
	}

	/** How much light has been laid out near {@code at}: what every lamp within {@link #LIT} blocks gives, together. */
	public static int glare(ServerLevel level, BlockPos at) {
		int glare = 0;
		for (int x = at.getX() - LIT >> 4; x <= at.getX() + LIT >> 4; x++) {
			for (int z = at.getZ() - LIT >> 4; z <= at.getZ() + LIT >> 4; z++) {
				LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
				if (chunk == null) {
					continue;
				}
				for (Morsel morsel : chunk.getAttachedOrElse(LAID, List.<Morsel>of())) {
					if (morsel.at.closerThan(at, LIT)) {
						glare += level.getBlockState(morsel.at).getLightEmission();
					}
				}
			}
		}
		return glare;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOKS != 0) {
			return;
		}
		ServerLevel level = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.REEF].level());
		if (level == null || level.players().isEmpty()) {
			return;
		}
		int left = GULPS;
		for (Long key : List.copyOf(CHUNKS)) {
			if (left <= 0) {
				break;
			}
			LevelChunk chunk = level.getChunkSource().getChunkNow(ChunkPos.getX(key), ChunkPos.getZ(key));
			List<Morsel> laid = chunk == null ? null : chunk.getAttached(LAID);
			if (laid == null) {
				CHUNKS.remove(key);
				continue;
			}
			left -= eat(level, chunk, laid, level.getGameTime(), left);
		}
		for (ServerPlayer player : level.players()) {
			for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(NEAR), item -> item.onGround() && item.getAge() > DROPPED)) {
				gulp(level, item.position());
				item.discard();
			}
		}
	}

	/** Takes what's due in {@code chunk}, {@code most} blocks at the most; how many it took. */
	static int eat(ServerLevel level, LevelChunk chunk, List<Morsel> laid, long now, int most) {
		List<Morsel> kept = new ArrayList<>(laid);
		int took = 0;
		for (Morsel morsel : laid) {
			if (took >= most) {
				break;
			}
			if (morsel.due <= now) {
				kept.remove(morsel);
				if (!level.getBlockState(morsel.at).isAir()) {
					level.destroyBlock(morsel.at, false);
					gulp(level, Vec3.atCenterOf(morsel.at));
					took++;
				}
			}
		}
		if (kept.size() == laid.size()) {
			return took;
		}
		if (kept.isEmpty()) {
			chunk.removeAttached(LAID);
			CHUNKS.remove(chunk.getPos().pack());
		} else {
			chunk.setAttached(LAID, List.copyOf(kept));
		}
		return took;
	}

	/** Something goes under at {@code at}. */
	static void gulp(ServerLevel level, Vec3 at) {
		MagicFx.pool(level, at, 1.1F, VIOLET, 20);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.BLOCKS, 0.7F, 0.5F);
	}
}
