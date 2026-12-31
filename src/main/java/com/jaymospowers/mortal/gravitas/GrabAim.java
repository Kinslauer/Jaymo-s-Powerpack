package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import io.netty.buffer.ByteBuf;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What was under the crosshair when Grab and Carry's key went down (Andy, 2026-12-30: "I'd also like the grab to target whatever is
 * on your cursor"). The client sends it just before the key ({@link Aim}), as its own pick saw it, so the grab takes what the
 * player saw marked, also with the over-the-shoulder camera, whose crosshair isn't on the eye's line. The server checks it is
 * near enough and in sight, and {@link GravitasActs} grabs that body or tears that block, and nothing else.
 */
public final class GrabAim {
	/** Nothing under the crosshair, a body, a block. */
	public static final int NOTHING = 0, BODY = 1, BLOCK = 2;
	/** How long a sent aim stands for a key that comes after it (ticks): a press waiting out a blow goes up to 12 later. */
	static final int FRESH = 20;
	/** The farthest a body (to its box) or a block (to its middle) can be from the eyes and still be taken, a little past the pick's own reach. */
	static final double BODY_REACH = 4.5, BLOCK_REACH = 6.0;

	/**
	 * Client to server: what the crosshair is on. {@code what}: {@link #NOTHING}, {@link #BODY} ({@code entity}: its id) or
	 * {@link #BLOCK} ({@code pos} and {@code face}: the block and the side looked at).
	 */
	public record Aim(int what, int entity, BlockPos pos, int face) implements CustomPacketPayload {
		public static final Type<Aim> TYPE = new Type<>(JaymosPowers.id("grab_aim"));
		public static final StreamCodec<ByteBuf, Aim> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Aim::what, ByteBufCodecs.VAR_INT, Aim::entity,
			BlockPos.STREAM_CODEC, Aim::pos, ByteBufCodecs.VAR_INT, Aim::face, Aim::new);

		@Override
		public Type<Aim> type() {
			return TYPE;
		}
	}

	private record Sent(Aim aim, long at) {
	}

	private static final Map<ServerPlayer, Sent> SENT = new IdentityHashMap<>();

	private GrabAim() {
	}

	static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Aim.TYPE, Aim.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Aim.TYPE, (payload, ctx) -> sent(ctx.player(), payload));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> server.execute(() -> SENT.remove(handler.player)));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SENT.clear());
	}

	/** {@code player}'s client says what their crosshair is on (also the gametests, as if it had). */
	public static void sent(ServerPlayer player, Aim aim) {
		SENT.put(player, new Sent(aim, player.level().getGameTime()));
	}

	/** What {@code player}'s crosshair was on at their last press, if they sent it lately; used up by asking. */
	static @Nullable Aim take(ServerPlayer player) {
		Sent sent = SENT.remove(player);
		return sent != null && player.level().getGameTime() - sent.at() <= FRESH ? sent.aim() : null;
	}

	/** The body {@code aim} is on, if it is one that can be grabbed from where {@code player} stands. */
	static @Nullable LivingEntity body(ServerPlayer player, Aim aim) {
		if (aim.what() != BODY || !(player.level().getEntity(aim.entity()) instanceof LivingEntity living) || living == player || !living.isAlive()
			|| living.isSpectator() || !living.isPickable()) {
			return null;
		}
		return near(player, living.getBoundingBox(), BODY_REACH) && sees(player, living) ? living : null;
	}

	/** The block {@code aim} is on, as a hit on it, if it is near enough to {@code player}'s eyes. */
	static @Nullable BlockHitResult block(ServerPlayer player, Aim aim) {
		if (aim.what() != BLOCK || !(player.level() instanceof ServerLevel level) || !level.isLoaded(aim.pos()) || level.getBlockState(aim.pos()).isAir()) {
			return null;
		}
		Vec3 middle = Vec3.atCenterOf(aim.pos());
		if (middle.distanceToSqr(player.getEyePosition()) > BLOCK_REACH * BLOCK_REACH) {
			return null;
		}
		Direction face = Direction.from3DDataValue(aim.face());
		return new BlockHitResult(middle.add(face.getUnitVec3().scale(0.5)), face, aim.pos(), false);
	}

	private static boolean near(ServerPlayer player, AABB box, double reach) {
		return box.distanceToSqr(player.getEyePosition()) <= reach * reach;
	}

	/** In sight: to the eyes, or to the middle of the body (a short body in tall grass). */
	private static boolean sees(ServerPlayer player, Entity body) {
		return player.hasLineOfSight(body) || player.level().clip(new net.minecraft.world.level.ClipContext(player.getEyePosition(), body.getBoundingBox().getCenter(),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player)).getType() == net.minecraft.world.phys.HitResult.Type.MISS;
	}
}
