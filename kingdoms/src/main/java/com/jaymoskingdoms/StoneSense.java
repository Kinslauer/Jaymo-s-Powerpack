package com.jaymoskingdoms;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The Stoneborn's Seismic Sense and Earth Search (after the Avatar Addon's SeismicSense and EarthSearch, GlitchyTurtle,
 * GPL-3.0: the ideas only; Andy's pick, 2026-12-09: "Creatures, plus ore search"):
 * <ul>
 * <li><b>Seismic Sense</b>: a Stoneborn who stands sneaking on stone or earth for {@link #STILL_TICKS} sends a pulse through
 * the ground, and again every {@link #AGAIN_TICKS} while they keep still. The {@link #MOST} nearest creatures within
 * {@link #RANGE} blocks are felt: a coloured line runs to each and it is outlined through the walls (red the hostile, green
 * the rest, orange players), on their own screen alone, for {@link #SHOW_TICKS}.</li>
 * <li><b>Earth Search</b>: Sneak + heritage key pings the ground straight below (a 3x3 column, {@link #DEPTH} blocks down) for
 * ore; the first found is named with how far down it lies, and a line runs to it.</li>
 * </ul>
 */
public final class StoneSense {
	// ---- tuning ----
	static final int STILL_TICKS = 20, AGAIN_TICKS = 60, SHOW_TICKS = 100, SEARCH_SHOW = 160, SEARCH_WAIT = 200;
	static final double RANGE = 48.0;
	static final int MOST = 5, DEPTH = 64;
	public static final int HOSTILE = 0xFF4040, NEUTRAL = 0x50E060, PLAYER = 0xFF9A2A, ORE = 0xFFD84A;
	static final int STONE = 0x8F867A;

	/** Server → a Stoneborn's client: what the pulse found (creatures by id and colour, ore by place), shown {@code ticks}. */
	public record Felt(List<Integer> ids, List<Integer> colours, List<BlockPos> ores, int ticks) implements CustomPacketPayload {
		public static final Type<Felt> TYPE = new Type<>(JaymosKingdoms.id("stone_sense"));
		public static final StreamCodec<ByteBuf, Felt> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(16)), Felt::ids, ByteBufCodecs.INT.apply(ByteBufCodecs.list(16)), Felt::colours,
			BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(4)), Felt::ores, ByteBufCodecs.VAR_INT, Felt::ticks, Felt::new);

		@Override
		public Type<Felt> type() {
			return TYPE;
		}
	}

	/** When each sneaking Stoneborn went still (and when the last pulse went). */
	private static final Map<UUID, long[]> STILL = new HashMap<>();

	private StoneSense() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Felt.TYPE, Felt.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(StoneSense::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> STILL.clear());
	}

	/** Stone or earth underfoot: stone, deepslate, the dirts, gravel, sand, clay, terracotta. */
	static boolean earthen(BlockState state) {
		return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(BlockTags.DIRT)
			|| state.is(BlockTags.SAND) || state.is(BlockTags.TERRACOTTA) || state.is(net.minecraft.world.level.block.Blocks.GRAVEL)
			|| state.is(net.minecraft.world.level.block.Blocks.CLAY) || state.is(net.minecraft.world.level.block.Blocks.COBBLESTONE);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!player.isShiftKeyDown() || !player.onGround() || player.isSpectator() || !player.isAlive() || !Heritage.is(player, Heritage.Kind.STONEBORN)
				|| player.getDeltaMovement().horizontalDistanceSqr() > 0.003 || !earthen(player.level().getBlockState(player.blockPosition().below()))) {
				STILL.remove(id);
				continue;
			}
			long now = player.level().getGameTime();
			long[] still = STILL.computeIfAbsent(id, k -> new long[] {now, Long.MIN_VALUE});
			if (now - still[0] >= STILL_TICKS && now - still[1] >= AGAIN_TICKS) {
				still[1] = now;
				pulse(player);
			}
		}
	}

	/** The pulse through the ground: the nearest creatures felt, outlined and lined on this player's screen. */
	private static void pulse(ServerPlayer player) {
		ServerLevel level = player.level();
		List<LivingEntity> near = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE),
			e -> e != player && e.isAlive() && !e.isSpectator() && !(e instanceof ArmorStand) && e.distanceToSqr(player) <= RANGE * RANGE));
		near.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		List<Integer> ids = new ArrayList<>(), colours = new ArrayList<>();
		for (LivingEntity e : near.subList(0, Math.min(MOST, near.size()))) {
			ids.add(e.getId());
			colours.add(e instanceof Player ? PLAYER : e instanceof Enemy ? HOSTILE : NEUTRAL);
		}
		ServerPlayNetworking.send(player, new Felt(ids, colours, List.of(), SHOW_TICKS));
		Vec3 at = player.position().add(0.0, 0.05, 0.0);
		// the pulse is felt by the one who sent it; others see a faint ring run out over the ground
		Fx.ring(level, at, 6.0F, STONE);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DEEPSLATE_STEP, SoundSource.PLAYERS, 0.7F, 0.5F);
	}

	/** Earth Search (Sneak + heritage key): ore straight below, named and lined. */
	static void search(ServerPlayer player) {
		if (ArtKeys.cooling(player, "stone_search", SEARCH_WAIT)) {
			return;
		}
		ServerLevel level = player.level();
		BlockPos foot = player.blockPosition().below();
		BlockPos found = null;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int dy = 0; dy < DEPTH && found == null && foot.getY() - dy >= level.getMinY(); dy++) {
			for (int dx = -1; dx <= 1 && found == null; dx++) {
				for (int dz = -1; dz <= 1 && found == null; dz++) {
					at.set(foot.getX() + dx, foot.getY() - dy, foot.getZ() + dz);
					if (HeritagePaths.ore(level.getBlockState(at))) {
						found = at.immutable();
					}
				}
			}
		}
		Fx.ring(level, player.position().add(0.0, 0.05, 0.0), 2.5F, STONE);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.DEEPSLATE_HIT, SoundSource.PLAYERS, 1.0F, 0.5F);
		if (found == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stone_search.none", DEPTH).withStyle(ChatFormatting.GRAY));
			return;
		}
		ServerPlayNetworking.send(player, new Felt(List.of(), List.of(), List.of(found), SEARCH_SHOW));
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.stone_search.found", level.getBlockState(found).getBlock().getName(),
			foot.getY() + 1 - found.getY()).withStyle(ChatFormatting.GOLD));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 0.6F);
	}
}
