package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.web.ReefWorld;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.jaymospowers.power.zfighter.farshore.FarShore;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.galaxy.Galaxy;
import com.jaymospowers.power.zfighter.hollow.Hollow;
import com.jaymospowers.power.zfighter.outer.Outer;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.jaymospowers.power.zfighter.others.OtherSun;
import com.jaymospowers.power.zfighter.farworld.FarWorld;
import com.jaymospowers.power.zfighter.pod.PodBeacons;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.jaymospowers.power.zfighter.incursion.LostWorlds;
import com.jaymospowers.power.zfighter.parthenon.Parthenon;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import com.jaymospowers.power.zfighter.solmere.SolmereScouts;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Deep space, flown in the open (Andy: "a version where characters with flight can do it like this", "i dont like the load
 * screens"; "you should have to navigate back to earth, and then enter the atmosphere, you cant really fall in space"; the plan
 * is {@code docs/Space-Flight-Plan.md}, after the Black Panther Mod's cosmic crossing and No Mine's Sky, ideas only). Above the
 * high sky is a real place, {@link #DEEP_SPACE}: black, starry and weightless (nothing falls there; you fly or float), with the sun in the middle of it ({@link #SUN}) and home ({@link #homeCentre}, {@link #homeRadius}) and the far worlds going
 * round it on their orbits ({@link #planet}, {@link #radius}, {@link Solar#mapPlace}), all growing as you fly at them. Every crossing between
 * worlds is seamless: no loading screen ({@link Seamless}; the client keeps playing).
 * <ul>
 * <li><b>Up and out.</b> Anyone in the air (power flight, wings, an elytra, a flying mount; not a pod) who climbs to the top of the
 * high sky ({@link #gateY}) comes out in deep space just off home's face, over the place they left ({@link #homeExit}), still
 * moving.</li>
 * <li><b>To a world.</b> Fly into a far world and you come down into its sky over a landing, slowed and kept from the fall,
 * whatever your level (Andy: "remove the level required to touch down on planets"). Arriving reads its chart.</li>
 * <li><b>Back.</b> Fly up past a far world's top and you come out in deep space beside it, facing home. Fly back to home and
 * into its air, and you come down into the top of the high sky over the part of home you went in at ({@link #homeSpot}).</li>
 * <li><b>Nothing jumps.</b> Your view turns with the crossing, so what you were flying at is still ahead of you ({@link SpaceView}).</li>
 * <li><b>No air out there.</b> The Solmeri and those attuned to ki need no air ({@link #needsNoAir}). A Z Fighter breathes on ki ({@link #KI_AIR} a
 * second); anyone else, or a fighter run dry, chokes
 * ({@link #VACUUM_DAMAGE} a second) for as long as they're out there. The Sky Mask still gives breath, as in the high sky.</li>
 * <li><b>Reentry burns.</b> For {@link #REENTRY_TICKS} after coming down into a world's air (a far world's, or home's), a body
 * with no ki to shell it is set alight and burned ({@link #REENTRY_DAMAGE} a second); a Z Fighter spends {@link #KI_SHELL} ki a
 * second to come through untouched. Fire resistance keeps the flames off as it does any fire. One of the Solmeri's blood is hardy
 * to it, and only their clothes char ({@link com.jaymospowers.core.wet.Charred}); the ki attuned are shelled from it for nothing.</li>
 * <li><b>Heat and cold.</b> Neither the sun's heat nor the cold of space touches the Solmeri or the ki attuned ({@link #hardy},
 * {@link #temperate}). The sun's light still throws them back.</li>
 * <li><b>No end to it.</b> Deep space goes on up, down and every other way: nothing turns a body back or hurts it for being far out
 * ({@code DeepSpaceNoFloorMixin}). Past the edge of our own galaxy you can fly on to the lights of the others ({@link Galaxy}). Nearer, by a tear in the dark, is another galaxy ({@link FarShore}), and through the
 * black hole past the last of our orbits a third, with no star in it, where the Black Reef is ({@link Hollow}).</li>
 * </ul>
 * The pod trip ({@link ZFighterPodTrip}) still flies its own way for now, without the loading screen; nobody in a pod is taken.
 * With no high sky (a world that isn't stacked), the way up is {@link #OPEN_SKY_ABOVE} over the Overworld's build height.
 */
public final class SpaceFlight {
	// ---- tuning ----
	/** Deep space's dimension. */
	public static final ResourceKey<Level> DEEP_SPACE = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("deep_space"));
	/** Home's size in deep space (radius, blocks); its middle goes round the sun ({@link #homeCentre}). */
	public static final double HOME_RADIUS = 250.0;
	/** Once the lands have joined (Andy's Pangaea picks, 2026-12-31: "a bigger planet"), home is this much wider seen from out there. The land you walk is as big as ever. */
	public static final double JOINED_WIDER = 1.2;
	/** Whether the lands have joined: the server's from what's written down ({@code pangaea.PangaeaJoined}), the client's as it's told (in one game they share it). */
	private static volatile boolean joined;
	/**
	 * The sun, in the middle of deep space (Andy: "Sun at the middle"): its middle, how near its heat burns (blocks from its
	 * middle; {@link #SUN_BURN} a second, as fire) and how near it throws you back out. Fire resistance keeps the burn off.
	 */
	public static final Vec3 SUN = Vec3.ZERO;
	public static final double SUN_HEAT = 360.0, SUN_RADIUS = 160.0;
	static final float SUN_BURN = 3.0F;
	/**
	 * Where on home's face a place of home is: straight out over the world's middle, leaning away from it by a quarter turn for
	 * every this many blocks out (so the way out and the way back in agree). Leaning more than {@link #MOST_LEAN} comes in as that.
	 */
	public static final double HOME_SPREAD = 4000.0;
	static final double MOST_LEAN = 0.15;
	/** The way out of home is this many blocks under the top of the high sky. */
	static final int GATE_BELOW = 8;
	/** With no high sky: the way out is this many blocks over the Overworld's build height. */
	static final int OPEN_SKY_ABOVE = 64;
	/** Deep space's pull: a share of normal gravity. None: nothing falls out there. */
	public static final double GRAVITY = 0.0;
	/**
	 * The far worlds' size in deep space (radius, blocks), by destination index (the Pale Moon, Rustfall, Glacia, Cinder, the Maw,
	 * the Verdant World). Where they are is their place on the star map ({@link Solar#mapPlace}, {@link Solar#SCALE} blocks a
	 * pixel), and how high {@link #HEIGHT}.
	 */
	public static final double[] RADIUS = {60.0, 75.0, 85.0, 80.0, 70.0, 110.0};
	/**
	 * How high each far world hangs (blocks, by destination index; the Pale Moon over home, the Verdant World {@link #GIANT_RISE}
	 * under its giant), and the blue giant and Solmere. Their ways round the sun cross, so they are kept apart by
	 * height: whatever the day, no two worlds ever touch ({@code SpaceRoomTests} runs the clock on to see).
	 */
	static final double[] HEIGHT = {230.0, 490.0, 258.0, 490.0, 340.0, 620.0};
	static final double GIANT_HEIGHT = 680.0;
	public static final double SOLMERE_HEIGHT = 210.0;
	/**
	 * The one place only a pod goes: the blue giant, with the Verdant World going round it (this far out from it, the giant this
	 * much higher, this big).
	 */
	static final double GIANT_BEYOND = 420.0, GIANT_RISE = GIANT_HEIGHT - HEIGHT[ZFighterSpace.VERDANT], GIANT_RADIUS = 170.0;
	/** The places a flyer can't come down on: their air throws anyone but a pod back out. */
	static final int[] POD_ONLY = {ZFighterSpace.GIANT};
	/** Every world a flyer can come down on: the six far worlds, and Solmere. */
	private static final int[] OPEN_WORLDS = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA, ZFighterSpace.CINDER, ZFighterSpace.MAW,
		ZFighterSpace.VERDANT, ZFighterSpace.SOLMERE};
	/** The worlds that hang in home's high sky. */
	private static final int[] HOME_SKY = {ZFighterSpace.MOON, ZFighterSpace.RUSTFALL, ZFighterSpace.GLACIA};
	/** The same by the other sun. */
	private static final int[] SHORE_WORLDS = {ZFighterSpace.HALFDAY, ZFighterSpace.FATHOM, ZFighterSpace.TWAIN, ZFighterSpace.CULLET, ZFighterSpace.LONGBONE, ZFighterSpace.WORKS};
	/** And through the Hollow. */
	private static final int[] HOLLOW_WORLDS = {ZFighterSpace.REEF, ZFighterSpace.DIMMET};
	/** Ki a second a Z Fighter breathes on out there, and the choking for anyone without (a second, from the first). */
	static final float KI_AIR = 1.0F, VACUUM_DAMAGE = 2.0F;
	/** Reentry: how long it burns (ticks), the burn a second, how long the flames hang on (ticks), and the ki a second that shells you from it. */
	static final int REENTRY_TICKS = 60, REENTRY_FIRE = 80;
	static final float REENTRY_DAMAGE = 2.0F, KI_SHELL = 2.0F;
	/** After arriving on a far world: slow falling (ticks) and no fall hurt (ticks, or till it runs out). Home: no slow fall, a longer guard. */
	static final int SLOW_FALL_TICKS = 200, LANDING_TICKS = 600, HOME_LANDING_TICKS = 2400;
	/** How long after a crossing before another can happen (ticks), and how often you're told why a world threw you out. */
	static final int COOLDOWN_TICKS = 40, WARN_EVERY = 40;
	/** How high over the landing you come down: open ground, a wreck's deck in the Maw, a cave floor in Cinder. Home: this far under the way out. */
	public static final int HOME_BELOW_GATE = 24;
	static final int ARRIVE_ABOVE = 180, ARRIVE_ABOVE_WRECKS = 20, ARRIVE_ABOVE_FORGE = 3;
	/** Coming down over a far world you look no more steeply down than this (degrees): its ground is ahead of you, and its sky still in view. */
	private static final float STEEPEST = 60.0F;
	/** How wide the sun is for somebody flying at it from home (radius, blocks). */
	public static final double SUN_SEEN = 40.0;
	/** A far world with a roof (Cinder): the way out is this many blocks under the top of its caves. */
	static final int ROOF_EXIT = 10;
	/** Leaving a world: you come out this far off its face, moving away at this speed at least (blocks a tick). */
	static final double EXIT_OFF = 30.0, EXIT_SPEED = 0.8;
	/** Out of home you go the way you were looking if it's at least this much away from home (its share of straight up). */
	private static final double LEAST_OUT = 0.2;
	/** Thrown back by a world's air: this fast (blocks a tick). */
	static final double THROWN_BACK = 1.0;
	/** Where you're going is made ready this far ahead: blocks under the way out, off a world's face. */
	static final double READY_BELOW = 48.0, READY_OFF = 160.0;
	/** Chunks kept loaded where you'll come out. */
	public static final TicketType KEEP = new TicketType(80L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	static final int KEEP_RADIUS = 2;
	/** What a {@link Seamless} says of a place: home, deep space, nothing to say (a pod's landing), or a falling world. Far worlds are their index. */
	public static final int HOME = ZFighterSpace.HOME_INDEX, SPACE = -2, NONE = -3, FALLING = -4;

	/** Home's clock as last seen ({@link #clock(long)}). */
	private static volatile long clock;

	/**
	 * Server → client, just before a crossing we make: don't show the loading screen for the world change that follows (the
	 * chunks there are already loading), and name the way: from {@code from} to {@code to} (a far world's index, {@link #HOME},
	 * {@link #SPACE}, {@link #FALLING} or {@link #NONE}). They'll face ({@code yaw}, {@code pitch}) on the far side; not a number when they face as they did.
	 */
	public record Seamless(int from, int to, float yaw, float pitch) implements CustomPacketPayload {
		public static final Type<Seamless> TYPE = new Type<>(JaymosPowers.id("space_seamless"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Seamless> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.from - FALLING);
				buf.writeVarInt(p.to - FALLING);
				buf.writeFloat(p.yaw);
				buf.writeFloat(p.pitch);
			},
			buf -> new Seamless(buf.readVarInt() + FALLING, buf.readVarInt() + FALLING, buf.readFloat(), buf.readFloat()));

		@Override
		public Type<Seamless> type() {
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

	/** A far world being flown at, and its landing (found once per approach: finding it can make chunks). */
	private record Approach(int world, BlockPos ground) {
	}

	private static final Map<UUID, Reentry> REENTRY = new HashMap<>();
	private static final Map<UUID, Approach> APPROACH = new HashMap<>();
	/** Who is kept from the fall, and until when (server ticks). */
	private static final Map<UUID, Integer> LANDING = new HashMap<>();
	/** When the next crossing may happen for each player, and when they were last told why a world threw them out (server ticks). */
	private static final Map<UUID, Integer> COOLDOWN = new HashMap<>();
	private static final Map<UUID, Integer> WARNED = new HashMap<>();
	/** Who has been told, this time out, that their ki keeps them breathing, and that there's no air. */
	private static final Set<UUID> TOLD_KI = new HashSet<>();
	private static final Set<UUID> TOLD_AIR = new HashSet<>();

	private SpaceFlight() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(Seamless.TYPE, Seamless.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Heat.TYPE, Heat.CODEC);
		HomeMap.init();
		FarMap.init();
		Incursion.init();
		Parthenon.init();
		com.jaymospowers.power.zfighter.pangaea.Pangaea.init();
		com.jaymospowers.power.zfighter.farwatch.Farwatch.init();
		com.jaymospowers.power.zfighter.farshore.FarShore.init();
		Galaxy.init();
		Outer.init();
		ServerTickEvents.END_SERVER_TICK.register(SpaceFlight::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player && source.is(DamageTypeTags.IS_FALL)
			&& (LANDING.containsKey(player.getUUID()) || player.level().dimension() == DEEP_SPACE)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.getPlayer().getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			REENTRY.clear();
			APPROACH.clear();
			LANDING.clear();
			COOLDOWN.clear();
			WARNED.clear();
			TOLD_KI.clear();
			TOLD_AIR.clear();
		});
	}

	private static void forget(UUID id) {
		REENTRY.remove(id);
		APPROACH.remove(id);
		LANDING.remove(id);
		COOLDOWN.remove(id);
		WARNED.remove(id);
		TOLD_KI.remove(id);
		TOLD_AIR.remove(id);
	}

	// ---------------------------------------------------------------- where things are

	/** The middle of far world {@code world} (destination index) in deep space now (home's clock as last seen, {@link #clock(long)}). */
	public static Vec3 planet(int world) {
		return planet(world, clock);
	}

	/**
	 * The middle of far world {@code world} in deep space at home clock time {@code time}: its place on the star map ({@link
	 * Solar#mapPlace}, {@link Solar#SCALE} blocks a pixel), as high as its {@link #HEIGHT}. The Pale Moon goes round home on
	 * its month, out the way the moon is from the sun ({@link Solar#elongation}), swinging nearer and farther with the tides
	 * ({@link Solar#moonDistance}); the Verdant World goes round its blue giant ({@link #GIANT_BEYOND}) once a Verdant day.
	 */
	public static Vec3 planet(int world, long time) {
		if (world == ZFighterSpace.MOON) {
			Vec3 home = homeCentre(time);
			double ra = Solar.sunBearing(time) + Math.toRadians(Solar.elongation(time)), distance = Solar.moonDistance(time);
			return home.add(Math.sin(ra) * distance, HEIGHT[ZFighterSpace.MOON], Math.cos(ra) * distance);
		}
		if (world == ZFighterSpace.VERDANT) {
			Vec3 giant = centre(ZFighterSpace.GIANT, time);
			double[] g = Solar.mapPlace(ZFighterSpace.GIANT, time), v = Solar.mapPlace(ZFighterSpace.VERDANT, time);
			double a = Math.atan2(v[0] - g[0], v[1] - g[1]);
			return giant.add(Math.sin(a) * GIANT_BEYOND, -GIANT_RISE, Math.cos(a) * GIANT_BEYOND);
		}
		return onMap(world, time, HEIGHT[world]);
	}

	/** {@code index}'s place on the star map at {@code time}, laid out in deep space at height {@code y}. */
	private static Vec3 onMap(int index, long time, double y) {
		double[] p = Solar.mapPlace(index, time);
		return new Vec3(p[0] * Solar.SCALE, y, p[1] * Solar.SCALE);
	}

	/** How big home is in deep space now (radius, blocks). */
	public static double homeRadius() {
		return homeRadius(joined);
	}

	static double homeRadius(boolean joined) {
		return joined ? HOME_RADIUS * JOINED_WIDER : HOME_RADIUS;
	}

	/** The lands have joined, or are the old land. */
	public static void joined(boolean now) {
		joined = now;
	}

	/** Home's middle in deep space now ({@link #clock(long)}): on its orbit round the sun. */
	public static Vec3 homeCentre() {
		return homeCentre(clock);
	}

	public static Vec3 homeCentre(long time) {
		return onMap(ZFighterSpace.HOME_INDEX, time, 0.0);
	}

	/** Home's clock as deep space last saw it. */
	public static long clock() {
		return clock;
	}

	/**
	 * Home's clock, for where the Pale Moon is: set each tick by the server and by the client (in one game they share it, a tick
	 * apart at most: under a twentieth of a block of the moon's way).
	 */
	public static void clock(long time) {
		clock = time;
	}

	public static double radius(int world) {
		return RADIUS[world];
	}

	/** Where destination {@code index} (or {@link #HOME}) hangs in deep space: any of the far worlds, the giant, the Black Reef or Solmere; null for none (the future). */
	public static @Nullable Vec3 centre(int index) {
		return centre(index, clock);
	}

	/** Where destination {@code index} (or {@link #HOME}) hangs in deep space at home clock time {@code time}, as {@link #centre(int)}. */
	public static @Nullable Vec3 centre(int index, long time) {
		if (index == HOME) {
			return homeCentre(time);
		}
		OuterWorld outer = OuterWorld.of(index);
		if (outer != null) {
			return outer.centre();
		}
		if (index >= 0 && index < RADIUS.length) {
			return planet(index, time);
		}
		if (index == ZFighterSpace.GIANT) {
			return onMap(ZFighterSpace.GIANT, time, GIANT_HEIGHT);
		}
		if (index == ZFighterSpace.REEF) {
			return Hollow.REEF;
		}
		if (index == ZFighterSpace.DIMMET) {
			return Dimmet.CENTRE;
		}
		if (index == ZFighterSpace.SOLMERE) {
			return Solmere.centre();
		}
		OtherSun other = OtherSun.of(index);
		if (other != null) {
			return other.centre;
		}
		ShoreWorld shore = ShoreWorld.of(index);
		return shore == null ? null : shore.centre(time);
	}

	/** How big destination {@code index} (or {@link #HOME}) is in deep space (radius, blocks); 0 for none. */
	public static double size(int index) {
		if (index == HOME) {
			return homeRadius();
		}
		OuterWorld outer = OuterWorld.of(index);
		if (outer != null) {
			return outer.radius();
		}
		if (index >= 0 && index < RADIUS.length) {
			return RADIUS[index];
		}
		if (OtherSun.is(index)) {
			return OtherSun.RADIUS;
		}
		ShoreWorld shore = ShoreWorld.of(index);
		return shore != null ? shore.radius() : index == ZFighterSpace.GIANT ? GIANT_RADIUS : index == ZFighterSpace.REEF ? Hollow.REEF_RADIUS : index == ZFighterSpace.SOLMERE ? Solmere.RADIUS
			: index == ZFighterSpace.DIMMET ? Dimmet.RADIUS : 0.0;
	}

	/**
	 * Where a pod comes out in deep space climbing off world {@code from} (or {@link #HOME}, lifting off at {@code x}, {@code z})
	 * bound for {@code toward}: off home's face over the place it left, as a flyer would, or off a far world's face on the side toward
	 * where it's going.
	 */
	public static Vec3 podStart(int from, Vec3 toward, double x, double z) {
		Vec3 centre = centre(from);
		if (from == HOME || centre == null) {
			return homeExit(x, z);
		}
		OtherSun other = OtherSun.of(from);
		if (other != null) {
			return other.exit(x, z);
		}
		OuterWorld outer = OuterWorld.of(from);
		if (outer != null) {
			return outer.exit(x, z);
		}
		Vec3 out = FarShore.toward(centre, toward).subtract(centre);
		out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize();
		return centre.add(out.scale(size(from) + EXIT_OFF));
	}

	/** Where you come out in deep space leaving home from (x, z): just off home's face, over that place. */
	public static Vec3 homeExit(double x, double z) {
		return homeCentre().add(homeFacing(x, z).scale(homeRadius() + EXIT_OFF));
	}

	/** Which way out of home's middle the place (x, z) of home is. */
	static Vec3 homeFacing(double x, double z) {
		return new Vec3(x / HOME_SPREAD, 1.0, z / HOME_SPREAD).normalize();
	}

	/** The place of home (x, z) under the point {@code at} of deep space, coming in to home from there (the way out, backwards). */
	public static Vec3 homeSpot(Vec3 at) {
		Vec3 facing = at.subtract(homeCentre());
		facing = facing.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : facing.normalize();
		double lean = Math.max(facing.y, MOST_LEAN);
		return new Vec3(facing.x / lean * HOME_SPREAD, 0.0, facing.z / lean * HOME_SPREAD);
	}

	/** The height of the way out of home: near the top of the high sky, or high over the Overworld with no high sky. */
	public static double gateY(MinecraftServer server) {
		if (ZFighterHighSky.open(server)) {
			return com.jaymospowers.compat.Stacked.maxY(server, ZFighterHighSky.HIGH_SKY) - GATE_BELOW;
		}
		return server.overworld().getMaxY() + OPEN_SKY_ABOVE;
	}

	/** The height of the way out of a far world: past its build height, or up under the roof of a world with one (Cinder). */
	public static double exitY(ServerLevel level) {
		if (level.dimension() == com.jaymospowers.power.zfighter.wroth.Wroth.LEVEL) {
			// (our own world's double: as far up as ours)
			return com.jaymospowers.compat.Stacked.holds(level, ZFighterHighSky.HIGH_SKY) ? level.getMaxY() - GATE_BELOW : level.getMaxY() + OPEN_SKY_ABOVE;
		}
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

	/** Whether {@code player} is in or on a pod (the pod trip flies its own way), or aboard a ship that goes in and out of worlds herself. */
	public static boolean podded(ServerPlayer player) {
		return ZFighterPodTrip.flying(player) || player.getRootVehicle() instanceof PodEntity || com.jaymospowers.power.zfighter.pod.Wayfarers.aboard(player);
	}

	/** Jaymo's Kingdoms' {@code StoryStasis.holding(ServerPlayer)}, looked up once (null without Kingdoms). */
	private static java.lang.invoke.@Nullable MethodHandle stasisHolding;
	private static boolean lookedForStasis;

	/**
	 * Whether {@code player} hangs in Jaymo's Kingdoms' stasis while they make their character: high over the world, held
	 * flying, so over the stacked Overworld's top they're past the gate. Space leaves them be; taken out to it, the hold
	 * put them back over the gate and they were taken again, out and back every two seconds behind the loading screen.
	 */
	private static boolean storyHeld(ServerPlayer player) {
		if (!lookedForStasis) {
			lookedForStasis = true;
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
				try {
					stasisHolding = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("com.jaymoskingdoms.StoryStasis"), "holding",
						java.lang.invoke.MethodType.methodType(boolean.class, ServerPlayer.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosPowers.LOGGER.debug("Jaymo's Kingdoms has no StoryStasis.holding", e);
				}
			}
		}
		if (stasisHolding == null) {
			return false;
		}
		try {
			return (boolean)stasisHolding.invokeExact(player);
		} catch (Throwable e) {
			return false;
		}
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		clock(server.overworld().getOverworldClockTime());
		int now = server.getTickCount();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!player.isAlive() || player.isSpectator() || storyHeld(player) || SolmereScouts.passenger(player)) {
				// (nor one the scouts have over a shoulder: they fly their own way through)
				REENTRY.remove(id);
				continue;
			}
			reentry(player, now);
			Integer guard = LANDING.get(id);
			if (guard != null && now >= guard) {
				LANDING.remove(id);
			}
			ServerLevel level = player.level();
			boolean ready = COOLDOWN.getOrDefault(id, 0) <= now;
			if (level.dimension() == DEEP_SPACE) {
				inSpace(player, level, now, ready);
				continue;
			}
			TOLD_KI.remove(id);
			TOLD_AIR.remove(id);
			if (!ready || podded(player)) {
				continue;
			}
			if (level.dimension() == Level.OVERWORLD) {
				fromHome(player, level, now);
				continue;
			}
			if (Landing.on(level)) {
				Vec3 out = Landing.out(level, player.position());
				ServerLevel space = server.getLevel(DEEP_SPACE);
				if (space != null && player.getY() >= exitY(level) && airborne(player)) {
					keep(space, out);
					Vec3 hung = Incursion.centre(Landing.at(level, player.position()));
					Vec3 up = hung == null ? new Vec3(0.0, 1.0, 0.0) : out.subtract(hung).normalize();
					Landing.left(player);
					move(player, space, out, up.scale(EXIT_SPEED), FALLING, SPACE, lookOut(player, up), now);
				}
				continue;
			}
			OuterWorld outer = OuterWorld.of(player);
			if (outer != null) {
				ServerLevel space = server.getLevel(DEEP_SPACE);
				if (space != null && player.getY() >= exitY(level) && airborne(player)) {
					// (as you leave home: off its face, over where you were)
					Vec3 out = outer.exit(player.getX(), player.getZ()), up = outer.facing(player.getX(), player.getZ());
					keep(space, out);
					move(player, space, out, up.scale(Math.max(EXIT_SPEED, player.getRootVehicle().getDeltaMovement().length())), outer.course(), SPACE, lookOut(player, up), now);
				}
				continue;
			}
			OtherSun other = OtherSun.of(level);
			if (other != null) {
				ServerLevel space = server.getLevel(DEEP_SPACE);
				if (space != null && player.getY() >= exitY(level) && airborne(player)) {
					// (as you leave home: off its face, over where you were)
					Vec3 out = other.exit(player.getX(), player.getZ());
					keep(space, out);
					Vec3 up = other.facing(player.getX(), player.getZ());
					move(player, space, out, up.scale(Math.max(EXIT_SPEED, player.getRootVehicle().getDeltaMovement().length())), other.dest(), SPACE, lookOut(player, up), now);
				}
				continue;
			}
			FarWorld here = FarWorld.of(level);
			int world = here != null ? here.dest : level.dimension() == Solmere.LEVEL ? ZFighterSpace.SOLMERE : ReefWorld.is(level) ? ZFighterSpace.REEF
				: Dimmet.is(level) ? ZFighterSpace.DIMMET : NONE;
			if (world != NONE && player.getY() >= exitY(level) && airborne(player)) {
				fromFarWorld(player, world, now);
			}
		}
	}

	// ---------------------------------------------------------------- out of home

	/** Near the top of the high sky: deep space made ready over you; at the top, you're out in it. */
	private static void fromHome(ServerPlayer player, ServerLevel level, int now) {
		MinecraftServer server = level.getServer();
		double gate = gateY(server);
		if (player.getY() < gate - READY_BELOW) {
			return;
		}
		ServerLevel space = server.getLevel(DEEP_SPACE);
		if (space == null) {
			return;
		}
		Vec3 facing = wayOut(server, player), at = SpaceView.off(facing);
		if (now % 20 == 0) {
			keep(space, at);
		}
		if (player.getY() < gate || !airborne(player)) {
			return;
		}
		if (!PodBeacons.homeIsBeacon(player)) {
			// where they left from, so a pod's way home brings them down there
			player.setAttached(ZFighterSpace.HOME, new ZFighterSpace.Home(Level.OVERWORLD.identifier().toString(), player.blockPosition()));
		}
		double speed = Math.max(EXIT_SPEED, player.getRootVehicle().getDeltaMovement().length());
		// (on the way they were looking, unless that's back down at home)
		Vec3 way = SpaceView.out(player.getLookAngle(), SpaceView.axes(facing));
		move(player, space, at, (way.dot(facing) < LEAST_OUT ? facing : way).scale(speed), HOME, SPACE, lookOut(player, facing), now);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.6F, 0.6F);
	}

	/**
	 * Which way out of home's middle {@code player} leaves by: straight over where they are, or, flying at something in the sky that
	 * home would hide out there, as much further round as brings it into view ({@link SpaceView#facing}).
	 */
	private static Vec3 wayOut(MinecraftServer server, ServerPlayer player) {
		double x = player.getX(), z = player.getZ(), best = Double.MAX_VALUE;
		Vec3 look = player.getLookAngle(), facing = homeFacing(x, z);
		Map<Vec3, Double> sky = new HashMap<>();
		sky.put(SUN, SUN_SEEN);
		for (int world : HOME_SKY) {
			sky.put(planet(world), radius(world));
		}
		Incursion.State falling = Incursion.state(server, HOME);
		if (falling.on()) {
			sky.put(Incursion.centre(falling), falling.radius());
		}
		for (Map.Entry<Vec3, Double> each : sky.entrySet()) {
			Vec3 round = SpaceView.facing(x, z, each.getKey(), each.getValue());
			double off = SpaceView.aim(look, SpaceView.seen(x, z, each.getKey(), each.getValue()), SpaceView.halfWidth(each.getKey(), each.getValue(), SpaceView.off(round)));
			if (off < best) {
				best = off;
				facing = round;
			}
		}
		return facing;
	}

	/** Which way {@code player} faces out in deep space, leaving a world whose up there is {@code up} there. */
	private static float[] lookOut(ServerPlayer player, Vec3 up) {
		return SpaceView.lookOut(player.getYRot(), player.getXRot(), SpaceView.axes(up));
	}

	/** Which way {@code player} faces coming in out of deep space over the part of a world that's {@code out} from its middle; no more steeply down than {@code steepest}. */
	private static float[] lookIn(ServerPlayer player, Vec3 out, float steepest) {
		Vec3 up = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize();
		float[] look = SpaceView.lookIn(player.getYRot(), player.getXRot(), SpaceView.axes(up));
		look[1] = Math.min(look[1], steepest);
		return look;
	}

	/** What hangs over far world {@code world} with {@code player} flying at it in its sky (a falling world, the Parthenon): where it is in deep space; or null. */
	private static @Nullable Vec3 flownAt(ServerPlayer player, int world) {
		MinecraftServer server = player.level().getServer();
		Vec3 look = player.getLookAngle();
		Incursion.State falling = Incursion.state(server, world);
		if (falling.on() && SpaceView.aim(look, Incursion.sky(falling), Incursion.halfWidth(falling)) < Double.MAX_VALUE) {
			return Incursion.centre(falling);
		}
		Parthenon.Star star = Parthenon.at(server);
		return star.on() && star.world() == world && SpaceView.aim(look, Parthenon.sky(star), Parthenon.halfWidth(star)) < Double.MAX_VALUE ? Parthenon.centre(star) : null;
	}

	// ---------------------------------------------------------------- off a far world

	/** Up past a far world's top: out in deep space beside it, on its side facing home and moving off toward it, or toward what they were flying at in its sky. */
	private static void fromFarWorld(ServerPlayer player, int world, int now) {
		ServerLevel space = player.level().getServer().getLevel(DEEP_SPACE);
		if (space == null) {
			return;
		}
		Vec3 centre = centre(world);
		// (off one of the Far Shore's, toward the tear; off the Reef, toward the Hollow)
		Vec3 ahead = flownAt(player, world), out = (ahead == null ? FarShore.toward(centre, homeCentre()) : ahead).subtract(centre);
		out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
		Vec3 at = centre.add(out.scale(size(world) + EXIT_OFF));
		keep(space, at);
		move(player, space, at, out.scale(EXIT_SPEED), world, SPACE, ahead == null ? lookOut(player, out) : SpaceView.at(out), now);
		space.playSound(null, at.x, at.y, at.z, SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.6F, 0.6F);
	}

	// ---------------------------------------------------------------- in deep space

	/** A tick out in deep space: breath, the worlds ahead (home among them) made ready and entered. */
	private static void inSpace(ServerPlayer player, ServerLevel space, int now, boolean ready) {
		UUID id = player.getUUID();
		if (podded(player)) {
			// sealed in a pod: it breathes for you, and the trip flies its own way in and out ({@code PodSpace})
			player.resetFallDistance();
			return;
		}
		if (now % 20 == 0) {
			breathe(player);
		}
		player.resetFallDistance();
		if (!ready) {
			return;
		}
		Vec3 at = player.position();
		MinecraftServer server = space.getServer();
		if (sunHeat(player, space, at, now)) {
			return;
		}
		FarShore.ready(space, at, now);
		Vec3 going = player.getRootVehicle().getDeltaMovement(), through = FarShore.through(at, going);
		if (through != null) {
			// (the same world still: nothing to load, so nothing to say of it)
			cross(player, space, through, FarShore.onward(going), now);
			FarShore.came(player, through);
			return;
		}
		Galaxy.ready(space, at, going, now);
		Vec3 across = Galaxy.across(at, going);
		if (across != null && Galaxy.at(across).lets(player)) {
			// (halfway over the dark: the same sky from the other side of it)
			cross(player, space, across, going, now);
			Galaxy.came(player, across);
			return;
		}
		if (intoOuter(player, space, at, now)) {
			return;
		}
		if (FarShore.over(at)) {
			intoWorlds(player, space, at, now, SHORE_WORLDS);
			return;
		}
		OtherSun.ready(space, at, now);
		Vec3 torn = OtherSun.through(at, going);
		if (torn != null) {
			cross(player, space, torn, OtherSun.onward(going), now);
			OtherSun.came(player, torn);
			return;
		}
		OtherSun other = OtherSun.at(at);
		if (other != null) {
			intoOther(player, space, other, at, now);
			return;
		}
		if (hollow(player, space, at, going, now)) {
			return;
		}
		if (Hollow.over(at)) {
			intoWorlds(player, space, at, now, HOLLOW_WORLDS);
			return;
		}
		double home = at.distanceTo(homeCentre());
		if (home < homeRadius() + READY_OFF) {
			Vec3 below = homeArrival(server, at);
			if (now % 20 == 0) {
				keep(server.overworld(), below);
			}
			if (home < homeRadius()) {
				Vec3 out = at.subtract(homeCentre());
				move(player, server.overworld(), below, sinking(player, out), SPACE, HOME, lookIn(player, out, 90.0F), now);
				arrived(player, ZFighterSpace.HOME_INDEX, now);
				return;
			}
		}
		for (int only : POD_ONLY) {
			Vec3 centre = centre(only);
			if (centre != null && at.distanceTo(centre) < size(only)) {
				throwBack(player, centre, Component.translatable("message.jaymospowers.space_flight.pod_only",
					Component.translatable("space.jaymospowers.dest." + ZFighterSpace.DESTS[only].key())), now);
				return;
			}
		}
		Parthenon.Star star = Parthenon.at(server);
		Vec3 hull = Parthenon.centre(star);
		if (hull != null && at.distanceTo(hull) < star.radius()) {
			throwBack(player, hull, Component.translatable("message.jaymospowers.parthenon.hull"), now);
			return;
		}
		Incursion.State falling = Incursion.about(space, at);
		Vec3 stranger = Incursion.centre(falling);
		ServerLevel strange = stranger == null ? null : Landing.level(server, falling);
		if (strange != null && at.distanceTo(stranger) < falling.radius() + READY_OFF) {
			// a world that isn't one of ours (they come in over its edge, its city ahead of them)
			float[] look = lookIn(player, at.subtract(stranger), STEEPEST);
			Vec3 way = Vec3.directionFromRotation(0.0F, look[0]), over = Landing.arrival(server, falling, way);
			if (now % 20 == 0) {
				keep(strange, over);
			}
			if (at.distanceTo(stranger) < falling.radius()) {
				move(player, strange, over, new Vec3(way.x * 0.5, -0.3, way.z * 0.5), SPACE, FALLING, look, now);
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false, true));
				LANDING.put(id, now + (falling.what() == Incursion.Kind.WROTH ? HOME_LANDING_TICKS : LANDING_TICKS));
				return;
			}
		}
		intoWorlds(player, space, at, now, OPEN_WORLDS);
	}

	/** Near the Hollow it draws them in; in it, they come out of its other end, or it throws them back. True when either has happened. */
	private static boolean hollow(ServerPlayer player, ServerLevel space, Vec3 at, Vec3 going, int now) {
		Hollow.ready(space, at, now);
		Vec3 out = Hollow.through(at, going);
		if (out == null) {
			Vec3 pull = Hollow.pull(at);
			if (pull != Vec3.ZERO && !player.getAbilities().flying) {
				Entity body = player.getRootVehicle();
				body.setDeltaMovement(body.getDeltaMovement().add(pull));
				body.syncVelocity = true;
				player.syncVelocity = true;
			}
			return false;
		}
		if (!Hollow.lets(player, at)) {
			throwBack(player, Hollow.end(at), Hollow.refused(), now);
			return true;
		}
		Vec3 on = Hollow.onward(at, going);
		Entity body = player.getRootVehicle();
		if (body == player) {
			// (facing it, whatever way they fell in)
			player.setYRot((float) Math.toDegrees(Math.atan2(-on.x, on.z)));
			player.setXRot(0.0F);
		}
		cross(player, space, out, on, now);
		Hollow.came(player, out);
		return true;
	}

	/** Into the air of whichever of the {@link OuterWorld}s they've come to, over the part of it they came in over. True when they have. */
	private static boolean intoOuter(ServerPlayer player, ServerLevel space, Vec3 at, int now) {
		for (OuterWorld world : OuterWorld.values()) {
			double distance = at.distanceTo(world.centre());
			ServerLevel level = distance > world.radius() + READY_OFF ? null : Outer.level(space.getServer());
			if (level == null) {
				continue;
			}
			Vec3 below = Outer.arrival(level, world, at);
			if (now % 20 == 0) {
				keep(level, below);
			}
			if (distance <= world.radius()) {
				Vec3 out = at.subtract(world.centre());
				move(player, level, below, sinking(player, out), SPACE, world.course(), lookIn(player, out, STEEPEST), now);
				player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false, true));
				arrived(player, world.course(), now);
				return true;
			}
		}
		return false;
	}

	/** Into the top of {@code other}'s sky, over the part of it they came in over, as home's. */
	private static void intoOther(ServerPlayer player, ServerLevel space, OtherSun other, Vec3 at, int now) {
		double distance = at.distanceTo(other.centre);
		ServerLevel level = distance > OtherSun.RADIUS + READY_OFF ? null : space.getServer().getLevel(other.level());
		if (level == null) {
			return;
		}
		if (LostWorlds.is(space.getServer(), other.dest())) {
			if (distance <= OtherSun.RADIUS) {
				throwBack(player, other.centre, Component.translatable("message.jaymospowers.incursion.gone"), now);
			}
			return;
		}
		Vec3 below = other.arrival(level, at);
		if (now % 20 == 0) {
			keep(level, below);
		}
		if (distance <= OtherSun.RADIUS) {
			Vec3 out = at.subtract(other.centre);
			move(player, level, below, sinking(player, out), SPACE, other.dest(), lookIn(player, out, 90.0F), now);
			arrived(player, other.dest(), now);
		}
	}

	/** Into the air of whichever of {@code worlds} they've come to, its landing made ready as they near it. */
	private static void intoWorlds(ServerPlayer player, ServerLevel space, Vec3 at, int now, int[] worlds) {
		UUID id = player.getUUID();
		MinecraftServer server = space.getServer();
		for (int world : worlds) {
			Vec3 centre = centre(world);
			double distance = at.distanceTo(centre);
			if (distance > size(world) + READY_OFF) {
				continue;
			}
			ServerLevel level = server.getLevel(ZFighterSpace.DESTS[world].level());
			if (level == null) {
				continue;
			}
			if (LostWorlds.is(server, world)) {
				if (distance <= size(world)) {
					throwBack(player, centre, Component.translatable("message.jaymospowers.incursion.gone"), now);
					return;
				}
				continue;
			}
			if (world == ZFighterSpace.SOLMERE) {
				Component closed = Solmere.closed(server);
				if (closed != null) {
					if (distance <= size(world)) {
						throwBack(player, centre, closed, now);
						return;
					}
					continue;
				}
			}
			Approach approach = APPROACH.get(id);
			if (approach == null || approach.world() != world) {
				approach = new Approach(world, ZFighterPodTrip.ground(level, ZFighterSpace.DESTS[world], player));
				APPROACH.put(id, approach);
			}
			Vec3 landing = landing(level, world, approach.ground());
			if (now % 20 == 0) {
				keep(level, landing);
			}
			if (distance > size(world)) {
				continue;
			}
			Vec3 out = at.subtract(centre);
			APPROACH.remove(id);
			move(player, level, landing, sinking(player, out), SPACE, world, lookIn(player, out, STEEPEST), now);
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALL_TICKS, 0, false, false, true));
			Charts.mark(player, world);
			arrived(player, world, now);
			return;
		}
	}

	/** How {@code player} moves once they're in the air of a world they came to from {@code out} of its middle: down, and slowed. */
	private static Vec3 sinking(ServerPlayer player, Vec3 out) {
		Vec3 up = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize();
		Vec3 motion = SpaceView.in(player.getRootVehicle().getDeltaMovement(), SpaceView.axes(up));
		return new Vec3(motion.x * 0.2, -0.6, motion.z * 0.2);
	}

	/** Where you come down over home from deep space at {@code at}: the place of home under that part of its face, at the top of its air. */
	private static Vec3 homeArrival(MinecraftServer server, Vec3 at) {
		Vec3 spot = homeSpot(at);
		return new Vec3(spot.x, gateY(server) - HOME_BELOW_GATE, spot.z);
	}

	/** Where you come down over far world {@code world}'s landing {@code ground}: high over open ground, low over a deck or a cave floor. */
	private static Vec3 landing(ServerLevel level, int world, BlockPos ground) {
		if (world == ZFighterSpace.TWAIN) {
			// (between the two lands, just short of the middle)
			return new Vec3(ground.getX() + 0.5, ShoreWorld.MIDDLE - 8.0, ground.getZ() + 0.5);
		}
		int above = switch (ZFighterSpace.DESTS[world].kind()) {
			case FORGE -> ARRIVE_ABOVE_FORGE;
			case WRECKS -> ARRIVE_ABOVE_WRECKS;
			default -> ARRIVE_ABOVE;
		};
		return new Vec3(ground.getX() + 0.5, Math.min(ground.getY() + above, level.getMaxY() - 4), ground.getZ() + 0.5);
	}

	/**
	 * The sun's heat, near it: within {@link #SUN_HEAT} of its middle a body with no ki or suit to shell it burns ({@link
	 * #SUN_BURN} a second; fire resistance keeps the flames off, as any fire), and within {@link #SUN_RADIUS} its light throws
	 * anyone back out. It doesn't burn the {@link #hardy}. True when thrown back.
	 */
	private static boolean sunHeat(ServerPlayer player, ServerLevel space, Vec3 at, int now) {
		Vec3 sun = FarShore.sun(at);
		double near = at.distanceTo(sun);
		if (near < FarShore.sunRadius(at)) {
			throwBack(player, sun, Component.translatable("message.jaymospowers.space_flight.sun"), now);
			return true;
		}
		if (near >= FarShore.sunHeat(at) || now % 20 != 0 || player.isCreative() || hardy(player) || kiPays(player, KI_SHELL)
			|| com.jaymospowers.power.nanite.server.SuitSeal.takeReentry(player)) {
			return false;
		}
		if (now - WARNED.getOrDefault(player.getUUID(), Integer.MIN_VALUE / 2) >= WARN_EVERY) {
			WARNED.put(player.getUUID(), now);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.sun_heat").withStyle(ChatFormatting.GOLD));
		}
		player.setRemainingFireTicks(Math.max(player.getRemainingFireTicks(), REENTRY_FIRE));
		player.hurtServer(space, player.damageSources().onFire(), SUN_BURN);
		return false;
	}

	/** Thrown back out of a world's air, told why ({@code why}) now and then. */
	private static void throwBack(ServerPlayer player, Vec3 centre, Component why, int now) {
		Entity body = player.getRootVehicle();
		Vec3 out = body.position().subtract(centre);
		out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : out.normalize();
		body.setDeltaMovement(out.scale(THROWN_BACK));
		body.syncVelocity = true;
		player.syncVelocity = true;
		if (now - WARNED.getOrDefault(player.getUUID(), Integer.MIN_VALUE / 2) >= WARN_EVERY) {
			WARNED.put(player.getUUID(), now);
			player.sendOverlayMessage(why.copy().withStyle(ChatFormatting.GRAY));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS,
				0.8F, 0.6F);
		}
	}

	/**
	 * Whether {@code player} lives without air, out in space, in the high sky and on the worlds that have none: one born with the
	 * Solmeri's blood, or one attuned to ki in Jaymo's Kingdoms (a Z Fighter with no such attuning breathes on their ki instead).
	 */
	public static boolean needsNoAir(ServerPlayer player) {
		return hardy(player) || com.jaymospowers.power.zfighter.pangaea.PangaeaSwitch.out(player);
	}

	/**
	 * Whether space's heat and cold can't touch {@code player} (Andy: "the heat and cold shouldnt affect ki attuned or solmeri in
	 * space"): the Solmeri's blood, or one attuned to ki in Jaymo's Kingdoms.
	 */
	public static boolean hardy(Player player) {
		return KingdomsCompat.solmeriBlood(player) || KingdomsCompat.kiAttuned(player);
	}

	/**
	 * Whether {@code player} is {@link #hardy} and out in space: deep space, the high sky, or a world with no air to hold any
	 * warmth ({@link Breath#airless}). Jaymo's Kitchen's body heat is held comfortable there. The weather of a world with air
	 * (Glacia's cold, Cinder's heat) is its own.
	 */
	public static boolean temperate(Player player) {
		return (player.level().dimension() == DEEP_SPACE || ZFighterHighSky.in(player) || Breath.airless(player.level())) && hardy(player);
	}

	/** A second out in the dark: a fighter breathes on ki, the Sky Mask gives breath, anyone else chokes. */
	private static void breathe(ServerPlayer player) {
		if (player.isCreative() || needsNoAir(player)) {
			return;
		}
		// (there's air in the Farwatch's station and on a trade stop, and their token keeps some round whoever's earned it)
		if (com.jaymospowers.power.zfighter.pod.SpaceDecks.sheltered(player) || com.jaymospowers.power.zfighter.farwatch.FarwatchJoining.breathes(player)) {
			return;
		}
		if (com.jaymospowers.power.zfighter.pod.SpaceLine.on(player)) {
			// (air comes down the line)
			return;
		}
		UUID id = player.getUUID();
		if (kiPays(player, KI_AIR)) {
			if (TOLD_KI.add(id)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.ki_air").withStyle(ChatFormatting.AQUA));
			}
			return;
		}
		if (com.jaymospowers.baubles.Baubles.wearing(player, com.jaymospowers.baubles.Baubles.SKY_MASK)
			|| com.jaymospowers.power.nanite.server.SuitSeal.protectsAir(player)
			|| com.jaymospowers.wreaths.SigilWreaths.breathesInSpace(player)) {
			return;
		}
		if (TOLD_AIR.add(id)) {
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

	// ---------------------------------------------------------------- crossing

	/** Keeps the chunks round {@code at} in {@code level} loaded a while, so a crossing lands in a world that's there. */
	private static void keep(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(BlockPos.containing(at)), KEEP_RADIUS);
	}

	/** Tells {@code player}'s game not to show the loading screen for the world change about to happen ({@link Seamless}). */
	public static void seamless(ServerPlayer player, int from, int to) {
		seamless(player, from, to, Float.NaN, Float.NaN);
	}

	private static void seamless(ServerPlayer player, int from, int to, float yaw, float pitch) {
		if (ServerPlayNetworking.canSend(player, Seamless.TYPE)) {
			ServerPlayNetworking.send(player, new Seamless(from, to, yaw, pitch));
		}
	}

	/** Across to {@code level} at {@code at}, still moving ({@code motion}) and facing {@code look} (yaw, pitch), with no loading screen. A mount and its riders go together. */
	private static void move(ServerPlayer player, ServerLevel level, Vec3 at, Vec3 motion, int from, int to, float[] look, int now) {
		seamless(player, from, to, look[0], look[1]);
		Entity vehicle = player.getRootVehicle();
		if (vehicle != player) {
			for (Entity rider : vehicle.getIndirectPassengers()) {
				if (rider instanceof ServerPlayer other && other != player) {
					seamless(other, from, to);
				}
			}
		}
		cross(player, level, at, motion, look, now);
	}

	/** {@code player}, and what they ride, to {@code at} in {@code level}, facing as they do. */
	private static void cross(ServerPlayer player, ServerLevel level, Vec3 at, Vec3 motion, int now) {
		cross(player, level, at, motion, new float[] {player.getYRot(), player.getXRot()}, now);
	}

	private static void cross(ServerPlayer player, ServerLevel level, Vec3 at, Vec3 motion, float[] look, int now) {
		Entity body = player.getRootVehicle();
		if (body != player) {
			// (whoever rides it is turned as much as it is)
			body.teleport(new TeleportTransition(level, at, motion, body.getYRot() + Mth.wrapDegrees(look[0] - player.getYRot()),
				Mth.clamp(body.getXRot() + look[1] - player.getXRot(), -90.0F, 90.0F), TeleportTransition.DO_NOTHING));
		} else {
			player.teleportTo(level, at.x, at.y, at.z, Set.of(), look[0], look[1], true);
			player.setDeltaMovement(motion);
			player.syncVelocity = true;
		}
		player.resetFallDistance();
		COOLDOWN.put(player.getUUID(), now + COOLDOWN_TICKS);
	}

	/** Down into a world's air from deep space: the fall guarded, the burn begun, and the arrival told (gravity, missions, the atlas). */
	private static void arrived(ServerPlayer player, int world, int now) {
		UUID id = player.getUUID();
		boolean home = world == ZFighterSpace.HOME_INDEX;
		LANDING.put(id, now + (home ? HOME_LANDING_TICKS : LANDING_TICKS));
		REENTRY.put(id, new Reentry(now + REENTRY_TICKS, now));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.2F, 0.5F);
		OuterWorld outer = OuterWorld.of(world);
		if (outer != null) {
			Outer.arrived(player, outer);
			return;
		}
		ZFighterSpace.arrived(player, home ? null : ZFighterSpace.DESTS[world]);
	}

	/** Set down in {@code world} by someone who flew them there: its chart read and the arrival told, with no fall and no burn. */
	public static void broughtDown(ServerPlayer player, int world) {
		COOLDOWN.put(player.getUUID(), player.level().getServer().getTickCount() + COOLDOWN_TICKS);
		OuterWorld outer = OuterWorld.of(world);
		if (outer != null) {
			Outer.arrived(player, outer);
			return;
		}
		if (world != ZFighterSpace.HOME_INDEX) {
			Charts.mark(player, world);
		}
		ZFighterSpace.arrived(player, world == ZFighterSpace.HOME_INDEX ? null : ZFighterSpace.DESTS[world]);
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
		if (KingdomsCompat.solmeriBlood(player)) {
			// they fly as fast as this themselves: it does nothing to them, only to what they wear (and what they ride)
			if (now >= reentry.next) {
				reentry.next = now + 20;
				// (they still see it)
				ServerPlayNetworking.send(player, new Heat(false));
				com.jaymospowers.core.wet.Charred.singe(player, com.jaymospowers.core.wet.Charred.REENTRY);
				if (player.getRootVehicle() != player) {
					player.getRootVehicle().setRemainingFireTicks(Math.max(player.getRootVehicle().getRemainingFireTicks(), REENTRY_FIRE));
				}
			}
			return;
		}
		if (now < reentry.next) {
			if (com.jaymospowers.power.nanite.server.SuitSeal.reentryGlow(player) <= 0.0F) {
				level.sendParticles(ParticleTypes.FLAME, player.getX(), player.getY() + 0.4, player.getZ(), 3, 0.4, 0.3, 0.4, 0.04);
			}
			return;
		}
		reentry.next = now + 20;
		// (the Solmeri are done with above, so the hardy here are the ki attuned, whose shell costs them nothing)
		boolean kiShelled = player.isCreative() || hardy(player) || kiPays(player, KI_SHELL);
		boolean suitShelled = !kiShelled && com.jaymospowers.power.nanite.server.SuitSeal.takeReentry(player);
		boolean shelled = kiShelled || suitShelled;
		ServerPlayNetworking.send(player, new Heat(shelled));
		Entity body = player.getRootVehicle();
		if (shelled) {
			if (kiShelled) {
				level.sendParticles(MagicFx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 10, 0.6, 0.8, 0.6, 0.02);
				if (!reentry.told) {
					reentry.told = true;
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_flight.ki_shell").withStyle(ChatFormatting.AQUA));
				}
			} else {
				// Sealed full nanite suit absorbs reentry heat with glowing plates and no flames on the wearer.
				reentry.told = true;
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
