package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Debris;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Swinging into a wall. A Zip or a fast swing carries the slinger through a window: glass blocks and panes break where
 * the body goes and most of the speed is kept. Anything harder stops them and is left cracked ({@link WebCracks}).
 * <p>
 * The slinger's own client flies the body, so it does the looking ({@code WebSmashClient}): it asks about the glass ahead
 * of it while it is still on the way ({@link Ask}, {@link Leave}), and on reaching it says which blocks its body goes
 * through ({@link Through}). The server decides, and does the breaking. The rules are the ones for a body thrown in a
 * fight ({@code core/brawl/SoftBreak}): never on a kingdom's or settlement's land, never with mob griefing off; nor
 * where the slinger may not build. Glass drops nothing.
 */
public final class WebSmash {
	// ================================================================================================================
	// Tuning
	/** How fast (blocks/tick) a body has to be going to break glass, and to crack a wall. */
	public static final double GLASS_SPEED = 0.75, WALL_SPEED = 0.95;
	/** The share of the speed kept through a window. */
	public static final double KEEP = 0.9;
	/** How much wider than the body the hole is (blocks). */
	public static final double WIDER = 0.4;
	/** The most blocks one push through a window breaks. */
	public static final int MOST = 24;
	/** The hardest glass that gives (glass is 0.3; nothing reinforced is this soft). */
	static final float HARDEST = 0.6F;
	/** How near the slinger every block has to be, and how far ahead they may ask about. */
	static final double REACH = 8.0, ASK_REACH = 64.0;
	/** Within this far (blocks) of a settlement's seat, or on any claimed land, nothing breaks. */
	static final double SETTLEMENT_RADIUS = 64.0;
	/** Between two hits on a wall (ticks), and how deep the middle block cracks at the slowest and the fastest. */
	static final int WALL_REST = 8, CRACK_LEAST = 3, CRACK_MOST = 8;
	// ================================================================================================================

	/** Client → server: glass ahead at {@code pos}, may it break? */
	public record Ask(BlockPos pos) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosPowers.id("web_smash_ask"));
		public static final StreamCodec<ByteBuf, Ask> CODEC = BlockPos.STREAM_CODEC.map(Ask::new, Ask::pos);

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Server → client: the answer about the glass at {@code pos}. */
	public record Leave(BlockPos pos, boolean may) implements CustomPacketPayload {
		public static final Type<Leave> TYPE = new Type<>(JaymosPowers.id("web_smash_leave"));
		public static final StreamCodec<ByteBuf, Leave> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Leave::pos, ByteBufCodecs.BOOL, Leave::may, Leave::new);

		@Override
		public Type<Leave> type() {
			return TYPE;
		}
	}

	/** Client → server: the body goes through these, at {@code velocity}. */
	public record Through(List<BlockPos> blocks, Vec3 velocity) implements CustomPacketPayload {
		public static final Type<Through> TYPE = new Type<>(JaymosPowers.id("web_smash_through"));
		public static final StreamCodec<ByteBuf, Through> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC.apply(ByteBufCodecs.list(MOST)), Through::blocks, Vec3.STREAM_CODEC, Through::velocity, Through::new);

		@Override
		public Type<Through> type() {
			return TYPE;
		}
	}

	/** Client → server: the body ran into something hard, going at {@code velocity}. */
	public record Wall(Vec3 velocity) implements CustomPacketPayload {
		public static final Type<Wall> TYPE = new Type<>(JaymosPowers.id("web_smash_wall"));
		public static final StreamCodec<ByteBuf, Wall> CODEC = Vec3.STREAM_CODEC.map(Wall::new, Wall::velocity);

		@Override
		public Type<Wall> type() {
			return TYPE;
		}
	}

	/** When each slinger last cracked a wall. */
	private static final java.util.Map<java.util.UUID, Long> LAST_WALL = new java.util.HashMap<>();

	private WebSmash() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Through.TYPE, Through.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Wall.TYPE, Wall.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Leave.TYPE, Leave.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, ctx) -> {
			ServerPlayer player = ctx.player();
			boolean may = able(player) && payload.pos().closerToCenterThan(player.position(), ASK_REACH)
				&& player.level().isLoaded(payload.pos()) && may(player, payload.pos());
			ServerPlayNetworking.send(player, new Leave(payload.pos(), may));
		});
		ServerPlayNetworking.registerGlobalReceiver(Through.TYPE, (payload, ctx) -> through(ctx.player(), payload.blocks(), payload.velocity()));
		ServerPlayNetworking.registerGlobalReceiver(Wall.TYPE, (payload, ctx) -> wall(ctx.player(), payload.velocity()));
	}

	/** (From {@code WebPower}'s disconnect.) */
	static void forget(ServerPlayer player) {
		LAST_WALL.remove(player.getUUID());
	}

	/** Someone who swings: a web slinger, or any host on their tendrils. */
	private static boolean able(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator()
			&& (com.jaymospowers.core.Powers.has(player, WebPower.INSTANCE) || WebSymbiote.isBonded(player));
	}

	/** Glass that gives: a glass block or pane with nothing in it, no harder than plain glass. Both sides. */
	public static boolean glass(BlockGetter level, BlockPos pos, BlockState state) {
		if (state.isAir() || state.hasBlockEntity() || !state.is(ConventionalBlockTags.GLASS_BLOCKS) && !state.is(ConventionalBlockTags.GLASS_PANES)) {
			return false;
		}
		float hardness = state.getDestroySpeed(level, pos);
		return hardness >= 0.0F && hardness <= HARDEST;
	}

	/** Whether {@code player} may break the glass at {@code pos}. */
	static boolean may(ServerPlayer player, BlockPos pos) {
		ServerLevel level = player.level();
		return glass(level, pos, level.getBlockState(pos)) && player.mayBuild() && level.mayInteract(player, pos)
			&& level.getGameRules().get(GameRules.MOB_GRIEFING) && !ZFighterKingdoms.protectedLand(level, pos, SETTLEMENT_RADIUS);
	}

	/** Through a window: every block of it that may break does. The rest are sent back as they are. Returns how many broke. */
	static int through(ServerPlayer player, List<BlockPos> blocks, Vec3 velocity) {
		ServerLevel level = player.level();
		boolean able = able(player);
		Vec3 way = finite(velocity) ? velocity : Vec3.ZERO;
		int broken = 0;
		BlockPos middle = null;
		for (BlockPos pos : blocks) {
			if (!level.isLoaded(pos)) {
				continue;
			}
			BlockState state = level.getBlockState(pos);
			if (!able || broken >= MOST || !pos.closerToCenterThan(player.position(), REACH) || !may(player, pos)) {
				// (its own game has already let the body through: put the glass back there)
				player.connection.send(new ClientboundBlockUpdatePacket(pos, state));
				continue;
			}
			level.destroyBlock(pos, false, player);
			Debris.puff(level, pos, state, 0.5F);
			broken++;
			middle = pos;
		}
		if (middle != null) {
			Vec3 at = Vec3.atCenterOf(middle);
			// the pieces go on the way the body was going
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK,
				net.minecraft.world.level.block.Blocks.GLASS.defaultBlockState()), at.x + way.x, at.y + way.y, at.z + way.z, 24, 0.5, 0.6, 0.5, 0.2);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 1.2F, 0.7F);
			Shakes.around(level, at, 8.0, 0.35F);
		}
		return broken;
	}

	/** Into a wall that doesn't give: it cracks where the body hit, deeper the faster it came. Returns whether it did. */
	static boolean wall(ServerPlayer player, Vec3 velocity) {
		if (!able(player) || !finite(velocity) || velocity.length() < WALL_SPEED) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Long last = LAST_WALL.get(player.getUUID());
		if (last != null && now - last < WALL_REST && now >= last) {
			return false;
		}
		Vec3 from = player.getBoundingBox().getCenter();
		Vec3 dir = new Vec3(velocity.x, 0.0, velocity.z);
		if (dir.lengthSqr() < 0.25) {
			// down onto the floor or up into a ceiling is a landing's business
			return false;
		}
		dir = dir.normalize();
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(dir.scale(player.getBbWidth() + 1.2)), ClipContext.Block.COLLIDER,
			ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		LAST_WALL.put(player.getUUID(), now);
		double hard = Mth.clamp((velocity.length() - WALL_SPEED) / (WebPower.ZIP_SPEED - WALL_SPEED), 0.0, 1.0);
		int stage = Mth.lerpInt((float)hard, CRACK_LEAST, CRACK_MOST);
		Direction face = hit.getDirection();
		BlockPos middle = hit.getBlockPos();
		WebCracks.crack(level, middle, stage);
		for (Direction side : Direction.values()) {
			if (side.getAxis() != face.getAxis()) {
				WebCracks.crack(level, middle.relative(side), stage - 2 - level.getRandom().nextInt(2));
			}
		}
		Vec3 at = hit.getLocation();
		BlockState state = level.getBlockState(middle);
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, state),
			at.x + face.getStepX() * 0.2, at.y, at.z + face.getStepZ() * 0.2, 12 + (int)(24 * hard), 0.4, 0.4, 0.4, 0.15);
		level.playSound(null, at.x, at.y, at.z, state.getSoundType().getBreakSound(), SoundSource.PLAYERS, 0.8F, 0.6F);
		Shakes.around(level, at, 6.0, 0.25F + 0.35F * (float)hard);
		return true;
	}

	private static boolean finite(Vec3 v) {
		return Double.isFinite(v.x) && Double.isFinite(v.y) && Double.isFinite(v.z);
	}
}
