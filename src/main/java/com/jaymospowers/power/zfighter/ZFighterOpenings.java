package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The off-world starts' openings (Andy's Z Fighter beat sheet wave 6, q2 and q3, on his Z5 note: "i love the blending of
 * cinematics and gameplay"). A start's opening is a short film of camera moves ({@link Cut}s) that ends by flying back into
 * the player's own eyes: the bars fade as it comes home, and they're in control at once, looking where the film left
 * them, with no cut to black. While it plays they can't act (no walking, no blows, no use: the client lets go of every key,
 * the server refuses the rest) and nothing can hurt them. Their FOV is their plain setting (no sprint widening), as in every
 * film of ours.
 * <p>
 * Openings wait for Begin Journey ({@link #afterBegin}): Kingdoms' {@code StoryBegin} holds a newcomer behind the loading
 * screen until they press it, and a scene played before then plays to no one.
 */
public final class ZFighterOpenings {
	/** How far a held player may drift sideways from where the film found them before they're put back (blocks). */
	static final double DRIFT = 0.6;

	/**
	 * One camera move: from {@code from} to {@code to} (eased in and out) over {@code ticks}, looking at {@code entity} if it's
	 * there ({@code -1}: none), else at {@code look}.
	 */
	public record Cut(Vec3 from, Vec3 to, Vec3 look, int entity, int ticks) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Cut> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, Cut::from,
			Vec3.STREAM_CODEC, Cut::to,
			Vec3.STREAM_CODEC, Cut::look,
			ByteBufCodecs.VAR_INT, Cut::entity,
			ByteBufCodecs.VAR_INT, Cut::ticks,
			Cut::new);
	}

	/**
	 * Server → one player: an opening. Its {@code cuts} in order, then {@code back} ticks flying back into their eyes; their
	 * view is held at ({@code yaw}, {@code pitch}) meanwhile, so that is where they look when it lets go.
	 */
	public record Film(List<Cut> cuts, int back, float yaw, float pitch) implements CustomPacketPayload {
		public static final Type<Film> TYPE = new Type<>(JaymosPowers.id("zfighter_opening"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Film> CODEC = StreamCodec.composite(
			Cut.CODEC.apply(ByteBufCodecs.list()), Film::cuts,
			ByteBufCodecs.VAR_INT, Film::back,
			ByteBufCodecs.FLOAT, Film::yaw,
			ByteBufCodecs.FLOAT, Film::pitch,
			Film::new);

		@Override
		public Type<Film> type() {
			return TYPE;
		}
	}

	/**
	 * A player in an opening: where they stand, and the server tick it ends; while they're walked ({@link #walk}), the way
	 * from and to and the ticks it starts and ends.
	 */
	private record Hold(Vec3 spot, long until, @Nullable Vec3 from, @Nullable Vec3 to, long start, long end) {
		Hold(Vec3 spot, long until) {
			this(spot, until, null, null, 0L, 0L);
		}
	}

	/** How far a walked player may fall behind or run ahead of their way before they're put back on it (blocks). */
	static final double WALK_SLACK = 1.6;

	private static final Map<UUID, Hold> HELD = new HashMap<>();
	private static long now;

	private ZFighterOpenings() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Film.TYPE, Film.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(ZFighterOpenings::tick);
		// (Andy: no one can be hurt in a cutscene)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> !(victim instanceof ServerPlayer p && playing(p)));
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> held(player));
		AttackBlockCallback.EVENT.register((player, level, hand, pos, direction) -> held(player));
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> held(player));
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> held(player));
		UseItemCallback.EVENT.register((player, level, hand) -> held(player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> HELD.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HELD.clear());
	}

	private static InteractionResult held(Player player) {
		return !player.level().isClientSide() && HELD.containsKey(player.getUUID()) ? InteractionResult.FAIL : InteractionResult.PASS;
	}

	/** Whether {@code player} is in an opening just now. */
	public static boolean playing(Player player) {
		return HELD.containsKey(player.getUUID());
	}

	/**
	 * Plays an opening to {@code player}: {@code cuts}, then {@code back} ticks home into their eyes, their view held at
	 * ({@code yaw}, {@code pitch}). They're held and unhurt till it ends. How long it runs in all (ticks); 0 if their game
	 * can't show it (then it's skipped and they're free).
	 */
	public static int play(ServerPlayer player, List<Cut> cuts, int back, float yaw, float pitch) {
		if (!ServerPlayNetworking.canSend(player, Film.TYPE) || cuts.isEmpty()) {
			return 0;
		}
		int total = back;
		for (Cut cut : cuts) {
			total += Math.max(1, cut.ticks());
		}
		player.setYRot(yaw);
		player.setYHeadRot(yaw);
		player.setXRot(pitch);
		HELD.put(player.getUUID(), new Hold(player.position(), now + total));
		ServerPlayNetworking.send(player, new Film(List.copyOf(cuts), back, yaw, pitch));
		return total;
	}

	/**
	 * Moves {@code player}, in an opening, to {@code at} facing {@code yaw} (while the camera is elsewhere: they've walked
	 * there), and holds them there for the rest of it.
	 */
	public static void place(ServerPlayer player, Vec3 at, float yaw) {
		Hold hold = HELD.get(player.getUUID());
		if (hold == null) {
			return;
		}
		HELD.put(player.getUUID(), new Hold(at, hold.until()));
		player.teleportTo(player.level(), at.x, at.y, at.z, java.util.Set.of(), yaw, player.getXRot(), false);
		player.setYHeadRot(yaw);
	}

	/**
	 * {@code player}, in an opening, walks in a straight line to {@code to} over {@code ticks} (their own feet, the steps
	 * their game takes: pushed along the way each tick, as a shove would), and is held there for the rest of it.
	 */
	public static void walk(ServerPlayer player, Vec3 to, int ticks) {
		Hold hold = HELD.get(player.getUUID());
		if (hold == null) {
			return;
		}
		HELD.put(player.getUUID(), new Hold(to, hold.until(), player.position(), to, now, now + Math.max(1, ticks)));
	}

	/** A move from {@code from} to {@code to} over {@code ticks}, looking at {@code look}. */
	public static Cut cut(Vec3 from, Vec3 to, Vec3 look, int ticks) {
		return new Cut(from, to, look, -1, ticks);
	}

	/** A move from {@code from} to {@code to} over {@code ticks}, following {@code who} (at {@code look} once it's gone). */
	public static Cut follow(Vec3 from, Vec3 to, @Nullable Entity who, Vec3 look, int ticks) {
		return new Cut(from, to, look, who == null ? -1 : who.getId(), ticks);
	}

	/** The yaw that looks from {@code from} toward {@code to}. */
	public static float yaw(Vec3 from, Vec3 to) {
		return (float)(Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x))) - 90.0F;
	}

	/** The pitch that looks from {@code from} toward {@code to}. */
	public static float pitch(Vec3 from, Vec3 to) {
		Vec3 d = to.subtract(from);
		return (float)-Math.toDegrees(Math.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)));
	}

	/**
	 * {@code run} once {@code player} has pressed Begin Journey (Kingdoms' {@code StoryBegin}): at once if they aren't
	 * waiting on it, or without Kingdoms.
	 */
	public static void afterBegin(ServerPlayer player, Runnable run) {
		Object done = KingdomsCompat.call("StoryBegin", "later", new Class<?>[] {ServerPlayer.class, Runnable.class}, Boolean.FALSE, player, run);
		if (Boolean.FALSE.equals(done)) {
			run.run();
		}
	}

	private static void tick(MinecraftServer server) {
		now++;
		if (HELD.isEmpty()) {
			return;
		}
		HELD.entrySet().removeIf(e -> {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Hold hold = e.getValue();
			if (player == null || now >= hold.until() || !player.isAlive()) {
				return true;
			}
			if (hold.from() != null && hold.to() != null && now < hold.end()) {
				// walked: a step along the way each tick, and put back on it if they've strayed far from where they should be
				double span = hold.end() - hold.start();
				Vec3 step = hold.to().subtract(hold.from()).scale(1.0 / span);
				Vec3 should = hold.from().add(step.scale(now - hold.start()));
				double ox = player.getX() - should.x, oz = player.getZ() - should.z;
				if (ox * ox + oz * oz > WALK_SLACK * WALK_SLACK) {
					player.teleportTo(should.x, player.getY(), should.z);
				}
				Vec3 motion = new Vec3(step.x, player.getDeltaMovement().y, step.z);
				player.setDeltaMovement(motion);
				player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player.getId(), motion));
				player.setSprinting(false);
				return false;
			}
			// held where the film found them (a fall still falls)
			double dx = player.getX() - hold.spot().x, dz = player.getZ() - hold.spot().z;
			if (dx * dx + dz * dz > DRIFT * DRIFT) {
				player.teleportTo(hold.spot().x, player.getY(), hold.spot().z);
			}
			player.setSprinting(false);
			return false;
		});
	}
}
