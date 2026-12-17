package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Out of the body. Andy: "the ghost should also be how the player character appears while in limbo, so you can kind of haunt your
 * friends." A player lying left for dead ({@link Mortality#outOfBody}: the black has lifted, they haven't chosen to come
 * to) slips out of their body as a {@link PlayerGhost}: their view leaves the body and drifts where they look and steer
 * (the client moves it, {@code client/wounds/OutOfBodyClient}, and says where it is: {@link Drift}), never further than
 * {@link #LEASH} from the body, which stays where it fell to be carried, brought round or come back to (sneak, as
 * before). Everyone else sees the ghost. It can't touch, be touched or be seen by mobs. Where each ghost is can be asked
 * from any thread ({@link #ghostAt}): Kingdoms' voice chat plugin speaks and hears from there.
 * <p>One who chose {@link Limbo} after their last death is seen as the same ghost, at the place they watch from.
 */
public final class OutOfBody {
	/** How far from its body a ghost can drift (blocks), and how far over the body it rises. */
	public static final double LEASH = 48.0, RISE = 1.0;
	/** Its light, for the motes it leaves coming and going: ice blue (Andy, 2026-12-17). */
	static final int COLOR = 0xB4F0FF;

	public static EntityType<PlayerGhost> GHOST;

	/** Set on a player who is out of their body, and told to them alone: their client takes the view out with it. */
	public static final AttachmentType<Boolean> OUT = AttachmentRegistry.create(JaymosPowers.id("out_of_body"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.targetOnly()));

	/**
	 * Set on a Wind user out of their body by choice ({@link #project}): told to them alone, so their ghost drifts through
	 * walls instead of sliding along them.
	 */
	public static final AttachmentType<Boolean> THROUGH = AttachmentRegistry.create(JaymosPowers.id("out_of_body_through"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL.cast(), AttachmentSyncPredicate.targetOnly()));
	/** How far a spirit sent out by choice may go from its body before it snaps back (blocks). */
	public static final double CHOSEN_LEASH = 32.0;
	/** What happens when a spirit out by choice strays past the leash (Wind sets its own: a gust and a cooldown). */
	public static java.util.function.Consumer<ServerPlayer> snapBack = OutOfBody::endProjection;

	/** Client → server, every tick out of the body: where the ghost has drifted to and how it looks. */
	public record Drift(double x, double y, double z, float yRot, float xRot) implements CustomPacketPayload {
		public static final Type<Drift> TYPE = new Type<>(JaymosPowers.id("ghost_drift"));
		public static final StreamCodec<ByteBuf, Drift> CODEC = StreamCodec.composite(ByteBufCodecs.DOUBLE, Drift::x,
			ByteBufCodecs.DOUBLE, Drift::y, ByteBufCodecs.DOUBLE, Drift::z, ByteBufCodecs.FLOAT, Drift::yRot,
			ByteBufCodecs.FLOAT, Drift::xRot, Drift::new);

		@Override
		public Type<Drift> type() {
			return TYPE;
		}
	}

	/** Each player's ghost, while they're out. */
	private static final Map<UUID, PlayerGhost> GHOSTS = new HashMap<>();
	/** Where each ghost is, for other threads (voice chat's). */
	private static final Map<UUID, Vec3> PLACES = new ConcurrentHashMap<>();
	/** Those out of their body by choice (a Wind user's Spirit Projection), not left for dead. */
	private static final java.util.Set<UUID> CHOSEN = ConcurrentHashMap.newKeySet();

	private OutOfBody() {
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("player_ghost"));
		GHOST = Registry.register(BuiltInRegistries.ENTITY_TYPE, key,
			EntityType.Builder.<PlayerGhost>of(PlayerGhost::new, MobCategory.MISC)
				.sized(0.6F, 1.8F)
				.eyeHeight(1.62F)
				.clientTrackingRange(8)
				.noLootTable()
				.noSummon()
				.build(key));
		FabricDefaultAttributeRegistry.register(GHOST, PlayerGhost.createAttributes());
		PayloadTypeRegistry.serverboundPlay().register(Drift.TYPE, Drift.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Drift.TYPE, (payload, context) -> drift(context.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(OutOfBody::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GHOSTS.clear();
			PLACES.clear();
			CHOSEN.clear();
		});
	}

	/** Where {@code player}'s ghost is, if they're out of their body. Any thread. */
	public static @Nullable Vec3 ghostAt(UUID player) {
		return PLACES.get(player);
	}

	/** Whether {@code player} is out of their body as a ghost. Any thread. */
	public static boolean out(UUID player) {
		return PLACES.containsKey(player);
	}

	/**
	 * {@code player} leaves their body by choice (a Wind user's Spirit Projection): their ghost rises from where they stand
	 * and drifts through walls, up to {@link #CHOSEN_LEASH} away. The body stays, and can be hurt.
	 */
	public static void project(ServerPlayer player) {
		CHOSEN.add(player.getUUID());
		player.setAttached(THROUGH, true);
	}

	/** {@code player}, out by choice, comes back to their body (a no-op if they aren't). */
	public static void endProjection(ServerPlayer player) {
		CHOSEN.remove(player.getUUID());
		player.removeAttached(THROUGH);
	}

	/** Whether {@code player} is out of their body by choice (not left for dead). Any thread. */
	public static boolean projecting(UUID player) {
		return CHOSEN.contains(player);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			PlayerGhost ghost = GHOSTS.get(id);
			// one waiting in Limbo is seen the same way: the ghost is where their own view already is
			boolean limbo = Limbo.in(player) && player.isAlive() && player.isSpectator();
			if (CHOSEN.contains(id) && (!player.isAlive() || player.isSpectator() || Downed.isDowned(player))) {
				endProjection(player);
			}
			boolean out = !limbo && (Mortality.outOfBody(player) || CHOSEN.contains(id));
			if (ghost != null && (!out && !limbo || limbo == player.hasAttached(OUT) || ghost.isRemoved() || ghost.level() != player.level())) {
				back(player, ghost);
				ghost = null;
			}
			if (ghost == null) {
				if (out || limbo) {
					rise(player, limbo);
				} else if (player.hasAttached(OUT)) {
					player.removeAttached(OUT);
				}
				continue;
			}
			if (limbo) {
				ghost.setPos(player.position());
				ghost.setYRot(player.getYRot());
				ghost.setXRot(player.getXRot());
				ghost.setYHeadRot(player.getYRot());
				ghost.setYBodyRot(player.getYRot());
				PLACES.put(id, player.position());
				continue;
			}
			// (a carried body takes its ghost along at the leash's end)
			Vec3 place = leashed(player, ghost.position());
			if (!place.equals(ghost.position())) {
				ghost.setPos(place);
			}
			PLACES.put(id, place);
		}
		// the ghosts of those who've left
		for (Iterator<Map.Entry<UUID, PlayerGhost>> it = GHOSTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, PlayerGhost> entry = it.next();
			if (server.getPlayerList().getPlayer(entry.getKey()) == null) {
				entry.getValue().discard();
				CHOSEN.remove(entry.getKey());
				PLACES.remove(entry.getKey());
				it.remove();
			}
		}
	}

	/** {@code player}'s ghost appears ({@code limbo}: where they watch from in Limbo, their view staying their own). */
	private static void rise(ServerPlayer player, boolean limbo) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		PlayerGhost ghost = GHOST.create(level, EntitySpawnReason.EVENT);
		if (ghost == null) {
			return;
		}
		ghost.snapTo(player.getX(), player.getY() + (limbo ? 0.0 : RISE), player.getZ(), player.getYRot(), 0.0F);
		ghost.owner(player);
		ghost.chosen(!limbo && CHOSEN.contains(player.getUUID()));
		level.addFreshEntity(ghost);
		GHOSTS.put(player.getUUID(), ghost);
		PLACES.put(player.getUUID(), ghost.position());
		motes(level, ghost);
		if (limbo) {
			return;
		}
		player.setAttached(OUT, true);
		if (CHOSEN.contains(player.getUUID())) {
			return;
		}
		player.sendSystemMessage(Component.translatable("message.jaymospowers.out_of_body.out").withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}

	private static void back(ServerPlayer player, PlayerGhost ghost) {
		if (!ghost.isRemoved() && ghost.level() instanceof ServerLevel level) {
			motes(level, ghost);
		}
		ghost.discard();
		GHOSTS.remove(player.getUUID());
		PLACES.remove(player.getUUID());
		player.removeAttached(OUT);
	}

	/** Its motes, shown only to those who see it ({@link PlayerGhost#broadcastToPlayer}). */
	private static void motes(ServerLevel level, PlayerGhost ghost) {
		for (ServerPlayer viewer : level.players()) {
			if (ghost.broadcastToPlayer(viewer)) {
				level.sendParticles(viewer, MagicFx.mote(COLOR, 1.0F), false, false, ghost.getX(), ghost.getY() + 1.0, ghost.getZ(), 14, 0.25, 0.6, 0.25,
					0.01);
			}
		}
	}

	/** {@code player}'s client says where their ghost has drifted to: taken, inside the leash and loaded ground. */
	private static void drift(ServerPlayer player, Drift to) {
		PlayerGhost ghost = GHOSTS.get(player.getUUID());
		if (ghost == null || ghost.isRemoved() || !Double.isFinite(to.x) || !Double.isFinite(to.y) || !Double.isFinite(to.z)
			|| !Float.isFinite(to.yRot) || !Float.isFinite(to.xRot)) {
			return;
		}
		Vec3 wish = new Vec3(to.x, to.y, to.z);
		if (CHOSEN.contains(player.getUUID()) && wish.distanceToSqr(player.position().add(0.0, RISE, 0.0)) > CHOSEN_LEASH * CHOSEN_LEASH) {
			// a spirit sent out by choice that strays too far snaps back
			snapBack.accept(player);
			return;
		}
		Vec3 place = leashed(player, wish);
		if (!com.jaymospowers.core.Loaded.made(ghost.level(), BlockPos.containing(place))) {
			return;
		}
		float yRot = Mth.wrapDegrees(to.yRot), xRot = Mth.clamp(to.xRot, -90.0F, 90.0F);
		ghost.setPos(place);
		ghost.setYRot(yRot);
		ghost.setXRot(xRot);
		ghost.setYHeadRot(yRot);
		ghost.setYBodyRot(yRot);
	}

	/** {@code place}, pulled back to the end of the leash from {@code body} if it's past it. Both sides use this. */
	public static Vec3 leashed(net.minecraft.world.entity.Entity body, Vec3 place) {
		Vec3 from = body.position().add(0.0, RISE, 0.0), off = place.subtract(from);
		return off.lengthSqr() <= LEASH * LEASH ? place : from.add(off.normalize().scale(LEASH));
	}
}
