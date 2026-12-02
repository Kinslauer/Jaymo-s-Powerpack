package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.farworld.FarWorld;
import com.jaymospowers.power.zfighter.pod.PodBeacons;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.jaymospowers.power.zfighter.sky.PodScope;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Flying out to the far worlds yourself, no pod (Andy: "a version where characters with flight can do it"; the plan is
 * {@code docs/Space-Flight-Plan.md}, after the Black Panther Mod's cosmic crossing, ideas only). Anyone in the air (power
 * flight, wings, an elytra, a flying mount) who climbs to the top of the high sky ({@link #gateY}) with a far world's light in
 * front of them ({@link #aimed}) and the vanilla experience level that world asks ({@link #LEVELS}) pushes off into the dark:
 * {@link #CROSSING_TICKS} of open space, then down into that world's sky over a landing, slowed and kept from the fall
 * ({@link #LANDING_TICKS}). Arriving reads the world's chart. Flying up past a far world's top ({@link #exitY}) crosses back
 * and drops you into the high sky over where you left from. Anyone short of the level is held under the top and told why.
 * <ul>
 * <li><b>No air out there.</b> A Z Fighter breathes on ki ({@link #KI_AIR} a second); anyone else, or a fighter run dry, chokes
 * ({@link #VACUUM_DAMAGE} a second) the whole crossing. The Sky Mask still gives breath, as it does in the high sky.</li>
 * <li><b>Reentry burns.</b> For {@link #REENTRY_TICKS} after coming down into a sky (a far world's, or home's), a body with no ki
 * to shell it in is set alight and burned ({@link #REENTRY_DAMAGE} a second); a Z Fighter spends {@link #KI_SHELL} ki a second
 * to come through untouched. Fire resistance keeps the flames off as it does any fire.</li>
 * </ul>
 * The pod trip ({@link ZFighterPodTrip}) is unchanged and runs beside this; nobody sat in a pod is taken.
 * With no high sky (a world that isn't stacked), the top of the Overworld's air, {@link #OPEN_SKY_ABOVE} over its build height,
 * is the way out.
 */
public final class SpaceFlight {
	// ---- tuning ----
	/** The way out is this many blocks under the top of the high sky. */
	static final int GATE_BELOW = 8;
	/** With no high sky: the way out is this many blocks over the Overworld's build height. */
	static final int OPEN_SKY_ABOVE = 64;
	/** Within this many blocks under the way out, the far worlds are marked on the sky for you (and the one you face named). */
	static final int APPROACH = 64;
	/** How near the middle of your view (degrees) a world's light must be to be the one you fly to, and how low under level it may be. */
	static final double AIM_DEGREES = 20.0, HORIZON = -0.25;
	/** Vanilla experience levels each far world asks, by destination index (the Pale Moon, Rustfall, Glacia, Cinder, the Maw, the Verdant World). */
	public static final int[] LEVELS = {15, 25, 25, 35, 40, 30};
	/** The crossing: how long (ticks), and how fast you are carried (blocks a tick). */
	static final int CROSSING_TICKS = 60;
	static final double CROSSING_SPEED = 1.2;
	/** Ki a second a Z Fighter breathes on out there, and the choking for anyone without (a second, from the first). */
	static final float KI_AIR = 1.0F, VACUUM_DAMAGE = 2.0F;
	/** Reentry: how long it burns (ticks), the burn a second, how long the flames hang on (ticks), and the ki a second that shells you from it. */
	static final int REENTRY_TICKS = 60, REENTRY_FIRE = 80;
	static final float REENTRY_DAMAGE = 2.0F, KI_SHELL = 2.0F;
	/** After arriving on a far world: slow falling (ticks) and no fall hurt (ticks, or till you're down). Home has no slow fall, a longer guard. */
	static final int SLOW_FALL_TICKS = 200, LANDING_TICKS = 600, HOME_LANDING_TICKS = 2400;
	/** How long after arriving before the way out works again (ticks), and how often you're told why you're held (ticks). */
	static final int COOLDOWN_TICKS = 200, WARN_EVERY = 40;
	/** How high over the landing you come down: open ground, a wreck's deck in the Maw, a cave floor in Cinder. Home: this far under the way out. */
	static final int ARRIVE_ABOVE = 96, ARRIVE_ABOVE_WRECKS = 20, ARRIVE_ABOVE_FORGE = 3, HOME_BELOW_GATE = 24;
	/** A far world with a roof (Cinder): the way out is this many blocks under the top of its caves. */
	static final int ROOF_EXIT = 10;
	/** How often (ticks) the worlds' marks are sent to someone near the way out. */
	static final int AIM_EVERY = 5;
	/** The landing's chunks are kept loaded through the crossing. */
	static final TicketType KEEP = new TicketType(CROSSING_TICKS + 60L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	static final int KEEP_RADIUS = 2;

	/** Server → client: the far world you face ({@code world}, -1 none), the level it asks, and whether you have it. Sent near the way out. */
	public record Aim(int world, int need, boolean ready) implements CustomPacketPayload {
		public static final Type<Aim> TYPE = new Type<>(JaymosPowers.id("space_flight_aim"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Aim> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.world + 1);
				buf.writeVarInt(p.need);
				buf.writeBoolean(p.ready);
			},
			buf -> new Aim(buf.readVarInt() - 1, buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<Aim> type() {
			return TYPE;
		}
	}

	/** Server → client: a crossing has begun, from {@code from} to {@code to} (destination indices, or Home), lasting {@code ticks}. */
	public record Cross(int from, int to, int ticks) implements CustomPacketPayload {
		public static final Type<Cross> TYPE = new Type<>(JaymosPowers.id("space_flight_cross"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Cross> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.from + 1);
				buf.writeVarInt(p.to + 1);
				buf.writeVarInt(p.ticks);
			},
			buf -> new Cross(buf.readVarInt() - 1, buf.readVarInt() - 1, buf.readVarInt()));

		@Override
		public Type<Cross> type() {
			return TYPE;
		}
	}

	/** Server → client: a second of reentry, burning or shelled in ki. */
	public record Heat(boolean shelled) implements CustomPacketPayload {
		public static final Type<Heat> TYPE = new Type<>(JaymosPowers.id("space_flight_heat"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Heat> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.shelled), buf -> new Heat(buf.readBoolean()));

		@Override
		public Type<Heat> type() {
			return TYPE;
		}
	}

	/** A crossing under way: where to, where from, how far along, which way you're carried, and where you come down. */
	private static final class Crossing {
		final int to, from;
		final Vec3 heading;
		final ServerLevel level;
		final Vec3 arrival;
		/** The ground under the arrival (a far world's landing), or the column of it (home): where you wake if you leave the game mid-crossing. */
		final BlockPos below;
		int ticks;
		boolean toldAir;

		Crossing(int to, int from, Vec3 heading, ServerLevel level, Vec3 arrival, BlockPos below) {
			this.to = to;
			this.from = from;
			this.heading = heading;
			this.level = level;
			this.arrival = arrival;
			this.below = below;
		}
	}

	/** Reentry under way: when it ends, the next second's burn, whether it's been said. All in server ticks. */
	private static final class Reentry {
		final int until;
		int next;
		boolean told;

		Reentry(int until, int next) {
			this.until = until;
			this.next = next;
		}
	}

	private static final Map<UUID, Crossing> CROSSING = new HashMap<>();
	private static final Map<UUID, Reentry> REENTRY = new HashMap<>();
	/** Who is kept from the fall, and until when (server ticks). */
	private static final Map<UUID, Integer> LANDING = new HashMap<>();
	/** When the way out works again for each player, and when they were last told why they're held (server ticks). */
	private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();
	private static final Map<UUID, Integer> WARNED = new HashMap<>();
	/** Who has been told their ki is keeping them breathing out there, this crossing. */
	private static final Set<UUID> TOLD_KI = new HashSet<>();

	private SpaceFlight() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Aim.TYPE, Aim.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Cross.TYPE, Cross.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Heat.TYPE, Heat.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(SpaceFlight::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) ->
			!(entity instanceof ServerPlayer player && source.is(DamageTypeTags.IS_FALL) && LANDING.containsKey(player.getUUID())));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> leave(handler.getPlayer()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CROSSING.clear();
			REENTRY.clear();
			LANDING.clear();
			COOLDOWN.clear();
			WARNED.clear();
			TOLD_KI.clear();
		});
	}

	/** Whether {@code player} is out in the dark between worlds now (the high sky's thin air leaves them to this). */
	public static boolean crossing(ServerPlayer player) {
		return CROSSING.containsKey(player.getUUID());
	}

	/** Left the game mid-crossing: they wake on the ground on the far side (as from a pod trip, {@link ZFighterPodTrip#PENDING}). */
	private static void leave(ServerPlayer player) {
		Crossing crossing = CROSSING.get(player.getUUID());
		if (crossing != null) {
			BlockPos stand = crossing.to == ZFighterSpace.HOME_INDEX ? ZFighterPodTrip.groundAt(crossing.level, crossing.below) : crossing.below;
			player.setAttached(ZFighterPodTrip.PENDING, new ZFighterPodTrip.Pending(crossing.level.dimension().identifier().toString(), stand));
		}
		forget(player.getUUID());
	}

	private static void forget(UUID id) {
		CROSSING.remove(id);
		REENTRY.remove(id);
		LANDING.remove(id);
		COOLDOWN.remove(id);
		WARNED.remove(id);
		TOLD_KI.remove(id);
	}

	// ---------------------------------------------------------------- where the way out is

	/** The height of the way out of home: near the top of the high sky, or high over the Overworld with no high sky. */
	public static double gateY(MinecraftServer server) {
		if (ZFighterHighSky.open(server)) {
			return com.jaymospowers.compat.Stacked.maxY(server, ZFighterHighSky.HIGH_SKY) - GATE_BELOW;
		}
		return server.overworld().getMaxY() + OPEN_SKY_ABOVE;
	}

	/** The height of the way out of a far world: past its build height, or up under the roof of a world with one (Cinder). */
	static double exitY(ServerLevel level) {
		if (level.dimensionType().hasCeiling()) {
			return level.getMinY() + level.dimensionType().logicalHeight() - ROOF_EXIT;
		}
		return level.getMaxY();
	}

	/** Whether {@code player} (or what they ride) is up in the air, not stood on anything or swimming. */
	static boolean airborne(ServerPlayer player) {
		Entity body = player.getRootVehicle();
		return !body.onGround() && !body.isInWater() && !player.onGround();
	}

	/** The far world whose light is nearest the middle of {@code player}'s view (within {@link #AIM_DEGREES}), or -1. */
	static int aimed(ServerPlayer player) {
		Vec3 look = player.getLookAngle();
		double turn = PodScope.turn(player.level().getOverworldClockTime(), 0.0F);
		double best = Math.cos(Math.toRadians(AIM_DEGREES));
		int found = -1;
		for (FarWorld world : FarWorld.values()) {
			Vec3 dir = PodScope.direction(world.dest, turn);
			if (dir.y < HORIZON) {
				continue;
			}
			double dot = dir.dot(look);
			if (dot > best) {
				best = dot;
				found = world.dest;
			}
		}
		return found;
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!player.isAlive() || player.isSpectator()) {
				CROSSING.remove(id);
				REENTRY.remove(id);
				continue;
			}
			Crossing crossing = CROSSING.get(id);
			if (crossing != null) {
				cross(player, crossing, now);
				continue;
			}
			reentry(player, now);
			Integer guard = LANDING.get(id);
			if (guard != null && now >= guard) {
				LANDING.remove(id);
			}
			if (COOLDOWN.getOrDefault(id, 0) > now) {
				continue;
			}
			gate(player, now);
		}
	}

	/** Up at a way out: across if everything's met, else held under it and told why. */
	private static void gate(ServerPlayer player, int now) {
		if (ZFighterPodTrip.flying(player) || player.getRootVehicle() instanceof PodEntity) {
			return;
		}
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		if (level.dimension() == Level.OVERWORLD) {
			double gate = gateY(server);
			if (player.getY() < gate - APPROACH) {
				return;
			}
			int world = aimed(player);
			boolean ready = world >= 0 && (player.isCreative() || player.experienceLevel >= LEVELS[world]);
			if (now % AIM_EVERY == 0) {
				ServerPlayNetworking.send(player, new Aim(world, world >= 0 ? LEVELS[world] : 0, ready));
			}
			if (player.getY() < gate || !airborne(player)) {
				return;
			}
			if (!ready) {
				hold(player, gate);
				warn(player, now, world < 0
					? Component.translatable("message.jaymospowers.space_flight.no_world")
					: Component.translatable("message.jaymospowers.space_flight.too_green", LEVELS[world],
						Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[world].key())));
				return;
			}
			start(player, world, ZFighterSpace.HOME_INDEX, now);
			return;
		}
		FarWorld here = FarWorld.of(level);
		if (here != null && player.getY() >= exitY(level) && airborne(player)) {
			start(player, ZFighterSpace.HOME_INDEX, here.dest, now);
		}
	}

	/** Kept under the way out: pushed back down, and put back under it if well past. */
	private static void hold(ServerPlayer player, double gate) {
		Entity body = player.getRootVehicle();
		Vec3 motion = body.getDeltaMovement();
		body.setDeltaMovement(motion.x, Math.min(motion.y, -0.35), motion.z);
		body.syncVelocity = true;
		player.syncVelocity = true;
		if (body.getY() > gate + 1.0) {
			body.teleportTo(body.getX(), gate - 0.5, body.getZ());
		}
		player.resetFallDistance();
	}

	private static void warn(ServerPlayer player, int now, Component why) {
		if (now - WARNED.getOrDefault(player.getUUID(), Integer.MIN_VALUE / 2) >= WARN_EVERY) {
			WARNED.put(player.getUUID(), now);
			player.sendOverlayMessage(why.copy().withStyle(ChatFormatting.GRAY));
		}
	}

	// ---------------------------------------------------------------- the crossing

	/** Off into the dark toward {@code to} (a far world, or Home) from {@code from}. */
	private static void start(ServerPlayer player, int to, int from, int now) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level;
		Vec3 arrival;
		BlockPos below;
		if (to == ZFighterSpace.HOME_INDEX) {
			level = server.overworld();
			BlockPos over = homeSpot(player, level);
			below = over;
			arrival = new Vec3(over.getX() + 0.5, gateY(server) - HOME_BELOW_GATE, over.getZ() + 0.5);
		} else {
			ZFighterSpace.Dest dest = ZFighterSpace.DESTS[to];
			level = server.getLevel(dest.level());
			if (level == null) {
				return;
			}
			BlockPos ground = ZFighterPodTrip.ground(level, dest, player);
			below = ground;
			int above = switch (dest.kind()) {
				case FORGE -> ARRIVE_ABOVE_FORGE;
				case WRECKS -> ARRIVE_ABOVE_WRECKS;
				default -> ARRIVE_ABOVE;
			};
			arrival = new Vec3(ground.getX() + 0.5, Math.min(ground.getY() + above, level.getMaxY() - 4), ground.getZ() + 0.5);
			if (player.level().dimension() == Level.OVERWORLD && !PodBeacons.homeIsBeacon(player)) {
				// where they left from, so the way back (flown or by pod) brings them down there
				player.setAttached(ZFighterSpace.HOME, new ZFighterSpace.Home(Level.OVERWORLD.identifier().toString(), player.blockPosition()));
			}
		}
		// the landing's chunks load while the crossing shows, so you come down into a world that's there
		level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(BlockPos.containing(arrival)), KEEP_RADIUS);
		Vec3 heading = to == ZFighterSpace.HOME_INDEX ? new Vec3(0.0, 1.0, 0.0) : upward(player.getLookAngle());
		CROSSING.put(player.getUUID(), new Crossing(to, from, heading, level, arrival, below));
		TOLD_KI.remove(player.getUUID());
		ServerPlayNetworking.send(player, new Cross(from, to, CROSSING_TICKS));
		ServerLevel here = player.level();
		here.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.4F, 0.6F);
		here.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.8F, 0.7F);
	}

	/** Where home is under the way back: where they flew out from (or the pod's home), else the world's spawn. */
	private static BlockPos homeSpot(ServerPlayer player, ServerLevel overworld) {
		ZFighterSpace.Home home = player.getAttached(ZFighterSpace.HOME);
		if (home != null && Level.OVERWORLD.identifier().equals(Identifier.tryParse(home.dimension()))) {
			return home.pos();
		}
		return overworld.getRespawnData().pos();
	}

	/** The look, turned so it always climbs a little (a crossing never dives back into the world). */
	private static Vec3 upward(Vec3 look) {
		Vec3 dir = new Vec3(look.x, Math.max(look.y, 0.35), look.z);
		return dir.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : dir.normalize();
	}

	/** A tick of the crossing: carried on through the dark, choking without ki, and out the other side when it's done. */
	private static void cross(ServerPlayer player, Crossing crossing, int now) {
		crossing.ticks++;
		Entity body = player.getRootVehicle();
		body.setDeltaMovement(crossing.heading.scale(CROSSING_SPEED));
		body.syncVelocity = true;
		player.syncVelocity = true;
		body.resetFallDistance();
		player.resetFallDistance();
		ServerLevel level = player.level();
		RandomSource random = level.getRandom();
		if (crossing.ticks % 2 == 0) {
			// stars streaming past the other way
			for (int i = 0; i < 4; i++) {
				double ox = (random.nextDouble() - 0.5) * 6.0, oy = (random.nextDouble() - 0.5) * 6.0, oz = (random.nextDouble() - 0.5) * 6.0;
				level.sendParticles(ParticleTypes.END_ROD, player.getX() + ox + crossing.heading.x * 6.0, player.getY() + 1.0 + oy + crossing.heading.y * 6.0,
					player.getZ() + oz + crossing.heading.z * 6.0, 0, -crossing.heading.x, -crossing.heading.y, -crossing.heading.z, 1.6);
			}
		}
		if (crossing.ticks % 20 == 0) {
			breathe(player, crossing);
		}
		if (crossing.ticks >= CROSSING_TICKS && player.isAlive()) {
			arrive(player, crossing, now);
		}
	}

	/** A second out in the dark: a fighter breathes on ki, the Sky Mask gives breath, anyone else chokes. */
	private static void breathe(ServerPlayer player, Crossing crossing) {
		if (player.isCreative()) {
			return;
		}
		if (kiPays(player, KI_AIR)) {
			if (TOLD_KI.add(player.getUUID())) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.ki_air").withStyle(ChatFormatting.AQUA));
			}
			return;
		}
		if (com.jaymospowers.baubles.Baubles.wearing(player, com.jaymospowers.baubles.Baubles.SKY_MASK)) {
			return;
		}
		if (!crossing.toldAir) {
			crossing.toldAir = true;
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.no_air").withStyle(ChatFormatting.RED));
		}
		ServerLevel level = player.level();
		player.hurtServer(level, player.damageSources().drown(), VACUUM_DAMAGE);
		level.sendParticles(ParticleTypes.BUBBLE_POP, player.getX(), player.getEyeY(), player.getZ(), 4, 0.2, 0.1, 0.2, 0.01);
	}

	/** Whether {@code player} is a Z Fighter with {@code cost} ki to spend now (spent), or in a rage (free). */
	private static boolean kiPays(ServerPlayer player, float cost) {
		if (!Powers.has(player, ZFighterPower.INSTANCE)) {
			return false;
		}
		ZFighterPower.Live live = ZFighterPower.live(player);
		if (live.raging()) {
			return true;
		}
		if (live.ki >= cost) {
			live.ki -= cost;
			return true;
		}
		return false;
	}

	/** Out the other side: down into the sky over the landing, heading down, still carrying your way across; the burn starts. */
	private static void arrive(ServerPlayer player, Crossing crossing, int now) {
		UUID id = player.getUUID();
		CROSSING.remove(id);
		ServerLevel to = crossing.level;
		Vec3 at = crossing.arrival;
		Vec3 motion = new Vec3(crossing.heading.x * 0.4, -0.6, crossing.heading.z * 0.4);
		Entity body = player.getRootVehicle();
		if (body != player) {
			// a mount and everyone on it go together
			body.teleport(new TeleportTransition(to, at, motion, body.getYRot(), 20.0F, TeleportTransition.DO_NOTHING));
		} else {
			player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), 20.0F, true);
			player.setDeltaMovement(motion);
			player.syncVelocity = true;
		}
		player.resetFallDistance();
		boolean home = crossing.to == ZFighterSpace.HOME_INDEX;
		LANDING.put(id, now + (home ? HOME_LANDING_TICKS : LANDING_TICKS));
		REENTRY.put(id, new Reentry(now + REENTRY_TICKS, now));
		COOLDOWN.put(id, now + COOLDOWN_TICKS);
		if (!home) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false, true));
			Charts.mark(player, crossing.to);
		}
		to.playSound(null, at.x, at.y, at.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.5F);
		ZFighterSpace.arrived(player, home ? null : ZFighterSpace.DESTS[crossing.to]);
	}

	// ---------------------------------------------------------------- reentry

	/** A tick of coming down through a world's air: the burn (or a ki shell) each second, flames streaming off you. */
	private static void reentry(ServerPlayer player, int now) {
		Reentry reentry = REENTRY.get(player.getUUID());
		if (reentry == null) {
			return;
		}
		if (now >= reentry.until) {
			REENTRY.remove(player.getUUID());
			return;
		}
		ServerLevel level = player.level();
		if (now < reentry.next) {
			level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 0.4, player.getZ(), 3, 0.4, 0.3, 0.4, 0.04);
			return;
		}
		reentry.next = now + 20;
		boolean shelled = player.isCreative() || kiPays(player, KI_SHELL);
		ServerPlayNetworking.send(player, new Heat(shelled));
		Entity body = player.getRootVehicle();
		if (shelled) {
			level.sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.6, 0.8, 0.6, 0.02);
			if (!reentry.told) {
				reentry.told = true;
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.ki_shell").withStyle(ChatFormatting.AQUA));
			}
			return;
		}
		if (!reentry.told) {
			reentry.told = true;
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.burning").withStyle(ChatFormatting.GOLD));
		}
		player.setRemainingFireTicks(Math.max(player.getRemainingFireTicks(), REENTRY_FIRE));
		player.hurtServer(level, player.damageSources().onFire(), REENTRY_DAMAGE);
		if (body != player) {
			body.setRemainingFireTicks(Math.max(body.getRemainingFireTicks(), REENTRY_FIRE));
		}
		level.sendParticles(ParticleTypes.LARGE_SMOKE, player.getX(), player.getY() + 1.0, player.getZ(), 6, 0.5, 0.6, 0.5, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_BURN, SoundSource.PLAYERS, 0.8F, Mth.nextFloat(level.getRandom(), 0.6F, 0.8F));
	}
}
