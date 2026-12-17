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
	/**
	 * A spirit out by choice slashes (Andy's pick, 2026-12-17: Wind's Spirit Projection gets a light crystal blade slash): the
	 * client's attack press while out. The server finds what is ahead of the ghost ({@link #slash}).
	 */
	public record Slash() implements CustomPacketPayload {
		public static final Type<Slash> TYPE = new Type<>(JaymosPowers.id("ghost_slash"));
		public static final StreamCodec<ByteBuf, Slash> CODEC = StreamCodec.unit(new Slash());

		@Override
		public Type<Slash> type() {
			return TYPE;
		}
	}

	/** The slash: its damage, its rest (ticks), its reach ahead of the ghost (blocks), and the hits after which the spirit goes back. */
	public static final float SLASH_DAMAGE = 4.0F;
	public static final int SLASH_REST = 20, SLASH_HITS = 3;
	static final double SLASH_REACH = 3.0;
	/** Its light: the ghosts' ice blue. */
	static final int SLASH_COLOR = 0xB4F0FF;
	/** When each spirit out by choice last slashed (game time), and how many times its slash has landed. */
	private static final Map<UUID, Long> SLASHED = new HashMap<>();
	private static final Map<UUID, Integer> SLASH_HITS_LANDED = new HashMap<>();

	/** The chill (Andy's pick, 2026-12-17): ghosts passing through the living give them a shiver (frost, ticks) and cold breath. */
	static final int CHILL_FROST = 100, CHILL_REST = 40, CHILL_CHECK = 5;
	/** When each living thing was last chilled (game time), so a ghost hanging inside it doesn't keep at it. */
	private static final Map<net.minecraft.world.entity.LivingEntity, Long> CHILLED = new java.util.WeakHashMap<>();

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
		PayloadTypeRegistry.serverboundPlay().register(Slash.TYPE, Slash.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Slash.TYPE, (payload, context) -> slash(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(OutOfBody::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GHOSTS.clear();
			PLACES.clear();
			CHOSEN.clear();
			SLASHED.clear();
			SLASH_HITS_LANDED.clear();
			CHILLED.clear();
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
		SLASH_HITS_LANDED.remove(player.getUUID());
		CHOSEN.add(player.getUUID());
		player.setAttached(THROUGH, true);
	}

	/** {@code player}, out by choice, comes back to their body (a no-op if they aren't). */
	public static void endProjection(ServerPlayer player) {
		SLASH_HITS_LANDED.remove(player.getUUID());
		SLASHED.remove(player.getUUID());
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
		if (server.getTickCount() % CHILL_CHECK == 0) {
			for (Map.Entry<UUID, PlayerGhost> entry : GHOSTS.entrySet()) {
				chill(entry.getValue(), entry.getKey());
			}
		}
		// the ghosts of those who've left
		for (Iterator<Map.Entry<UUID, PlayerGhost>> it = GHOSTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, PlayerGhost> entry = it.next();
			if (server.getPlayerList().getPlayer(entry.getKey()) == null) {
				entry.getValue().discard();
				CHOSEN.remove(entry.getKey());
				PLACES.remove(entry.getKey());
				SLASHED.remove(entry.getKey());
				SLASH_HITS_LANDED.remove(entry.getKey());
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

	/**
	 * {@code player}'s spirit, out by choice, slashes ahead of its ghost: the nearest living thing within {@link #SLASH_REACH}
	 * in front of it takes {@link #SLASH_DAMAGE}, once each {@link #SLASH_REST} ticks; after {@link #SLASH_HITS} landed slashes
	 * the spirit goes back to its body ({@link #snapBack}). Its cut shows to everyone as an ice-blue stroke.
	 */
	private static void slash(ServerPlayer player) {
		PlayerGhost ghost = GHOSTS.get(player.getUUID());
		if (!CHOSEN.contains(player.getUUID()) || ghost == null || ghost.isRemoved() || !(ghost.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		Long last = SLASHED.get(player.getUUID());
		if (last != null && now - last < SLASH_REST) {
			return;
		}
		SLASHED.put(player.getUUID(), now);
		Vec3 eye = ghost.position().add(0.0, ghost.getEyeHeight(), 0.0);
		Vec3 look = Vec3.directionFromRotation(player.getXRot(), player.getYRot());
		Vec3 side = new Vec3(-look.z, 0.0, look.x);
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		Vec3 mid = eye.add(look.scale(SLASH_REACH * 0.6));
		// a cut from high right to low left, the way the spirits' blades go
		MagicFx.stroke(level, mid.add(side.scale(1.1)).add(0.0, 0.5, 0.0), mid.subtract(side.scale(1.1)).subtract(0.0, 0.5, 0.0), 0.08F, SLASH_COLOR);
		level.playSound(null, mid.x, mid.y, mid.z, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_RESONATE, net.minecraft.sounds.SoundSource.PLAYERS,
			0.7F, 1.9F);
		level.playSound(null, mid.x, mid.y, mid.z, net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_SWEEP, net.minecraft.sounds.SoundSource.PLAYERS,
			0.5F, 1.6F);
		net.minecraft.world.entity.LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			new net.minecraft.world.phys.AABB(eye, eye).inflate(SLASH_REACH))) {
			if (e == player || e instanceof PlayerGhost || !e.isAlive() || e.isSpectator()) {
				continue;
			}
			Vec3 to = e.position().add(0.0, e.getBbHeight() * 0.5, 0.0).subtract(eye);
			double distance = to.length();
			if (distance > SLASH_REACH + e.getBbWidth() * 0.5 || distance > 1.0E-3 && to.normalize().dot(look) < 0.5) {
				continue;
			}
			if (distance < bestDistance) {
				bestDistance = distance;
				best = e;
			}
		}
		if (best == null || !best.hurtServer(level, level.damageSources().indirectMagic(player, player), SLASH_DAMAGE)) {
			return;
		}
		int hits = SLASH_HITS_LANDED.merge(player.getUUID(), 1, Integer::sum);
		if (hits >= SLASH_HITS) {
			SLASH_HITS_LANDED.remove(player.getUUID());
			snapBack.accept(player);
		}
	}

	/**
	 * {@code ghost} (whose owner is {@code owner}) passes through the living: each one inside it, not its own body, shivers
	 * (frost for {@link #CHILL_FROST} ticks, its overlay on a player's screen) and breathes out cold, once each {@link #CHILL_REST}.
	 */
	private static void chill(PlayerGhost ghost, UUID owner) {
		if (ghost.isRemoved() || !(ghost.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		for (net.minecraft.world.entity.LivingEntity e : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
			ghost.getBoundingBox())) {
			if (e == ghost || e instanceof PlayerGhost || e.getUUID().equals(owner) || !e.isAlive() || e.isSpectator()
				|| e instanceof net.minecraft.world.entity.decoration.ArmorStand) {
				continue;
			}
			Long last = CHILLED.get(e);
			if (last != null && now - last < CHILL_REST) {
				continue;
			}
			CHILLED.put(e, now);
			chillOne(level, e);
		}
	}

	/** One shiver and cold breath, for {@code e}. */
	public static void chillOne(ServerLevel level, net.minecraft.world.entity.LivingEntity e) {
		if (e.canFreeze()) {
			e.setTicksFrozen(Math.max(e.getTicksFrozen(), CHILL_FROST));
		}
		Vec3 mouth = e.getEyePosition().add(e.getLookAngle().scale(0.35)).subtract(0.0, 0.1, 0.0);
		Vec3 out = e.getLookAngle().scale(0.04);
		for (int i = 0; i < 4; i++) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.CLOUD, mouth.x, mouth.y, mouth.z, 0, out.x, 0.005, out.z, 1.0);
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.SNOWFLAKE, mouth.x, mouth.y, mouth.z, 3, 0.15, 0.1, 0.15, 0.0);
		level.playSound(null, e.getX(), e.getY(), e.getZ(), net.minecraft.sounds.SoundEvents.POWDER_SNOW_STEP, net.minecraft.sounds.SoundSource.NEUTRAL,
			0.5F, 0.6F);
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
