package com.jaymospowers.power.zfighter.pod;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterPodTrip;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farwatch.hold.Fold;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.jaymospowers.power.zfighter.outer.Outer;
import com.jaymospowers.power.zfighter.outer.OuterWorld;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ships you walk about in, out in deep space (Andy's pick, the Wayfarer: "a ship you walk around in… One of you flies while the
 * other walks the deck"). They are Jaymo's Kingdoms' ships of blocks with one of the Tinkerer's star engines in them
 * ({@code sailing.StarShips}); in a world's air Kingdoms flies them, and out here each has a {@link PodSpace} of her own, so she
 * flies, fights, jumps and is marked on the glass just as a pod is, only heavier. This moves her by it, everyone aboard with
 * her, and takes her up out of a world and down into the next.
 * <p>
 * Whoever was last at the wheel is her captain while they're aboard: they can set the autopilot going and walk off to the galley.
 * With nobody at the wheel and no autopilot she brakes and hangs there; with nobody aboard she waits where she was left.
 */
public final class Wayfarers {
	// ---- tuning ----
	/** Where she comes out is made ready with a world this near ahead (blocks from its air), this often (ticks). */
	static final double READY_OFF = 420.0;
	static final int READY_EVERY = 20;
	/** She comes into a world's air this far under its top (blocks), sinking so fast and keeping so much of her way (blocks a tick). */
	static final double UNDER_TOP = 12.0, SINKS = 0.35, KEEPS = 0.9;
	/** In the Maw she comes in this far over a wreck's deck. */
	static final int OVER_WRECKS = 60;
	/** Told no more often than this why she can't leave (ticks). */
	static final int TELL_EVERY = 100;
	/** With her hull gone, this long to reach an escape hatch before she falls to the nearest world (ticks), and how fast she drifts (blocks a tick). */
	static final int BREAKS_UP = 20 * 40;
	static final double DRIFTS = 0.35;
	/** With nobody left aboard but raiders, she's theirs after this long (ticks). */
	static final int TAKES = 160;
	/** A pod out of an escape hatch goes for a raiders' ship hanging dead within this of her (blocks), and what is in its tank then. */
	static final double BREACHES = 240.0;
	static final int ESCAPE_FUEL = 6;

	/** What her hull has left (0 to 1), kept on her. */
	private static final AttachmentType<Double> HULL = AttachmentRegistry.create(JaymosPowers.id("wayfarer_hull"), b -> b.persistent(Codec.DOUBLE));

	/** One of them out there. */
	private static final class Voyage {
		int from;
		int seen;
		@Nullable UUID captain;
		@Nullable PodSpace sim;
		/** What her engine's tank showed last, so fuel put in it under way is taken up. */
		int tank;
		/** The world ahead, and where she'd come into its air. */
		int near = Integer.MIN_VALUE;
		@Nullable BlockPos ground;
		/** Her hull is gone: she breaks up at this tick (0: she's sound), drifting this way meanwhile. */
		int breaksUp;
		/** How long raiders have had her to themselves (ticks). */
		int raiders;
		Vec3 drift = Vec3.ZERO;

		Voyage(int from) {
			this.from = from;
		}
	}

	private static final Map<UUID, Voyage> OUT = new HashMap<>();

	private Wayfarers() {
	}

	static void init() {
		if (!KingdomsCompat.loaded()) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(Wayfarers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OUT.clear());
	}

	// ---------------------------------------------------------------- Kingdoms' side

	private static @Nullable Object ask(String method, Class<?>[] types, @Nullable Object otherwise, Object... args) {
		return KingdomsCompat.call("sailing.StarShips", method, types, otherwise, args);
	}

	private static final Class<?>[] SHIP = {Entity.class};

	/** Whether {@code who} is aboard one of them, in any world: there is air and weight on her decks, and she goes in and out of worlds herself. */
	public static boolean aboard(Entity who) {
		return Boolean.TRUE.equals(ask("sheltered", SHIP, false, who));
	}

	/** Whether {@code entity} is one of Kingdoms' ships of blocks (with a star engine or not). */
	public static boolean ship(Entity entity) {
		return KingdomsCompat.loaded() && net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().equals("jaymoskingdoms:ship");
	}

	/** How {@code ship}'s star engine burns, on either side ({@code PodEntity.PARKED} to {@code BOOSTING}; parked for a ship under sail). */
	public static int burn(Entity ship) {
		return ask("burn", SHIP, 0, ship) instanceof Integer n ? n : 0;
	}

	/** The ship of blocks {@code who} is aboard, or null. */
	static @Nullable Entity shipOf(Entity who) {
		return ask("on", new Class<?>[] {Entity.class}, null, who) instanceof Entity ship ? ship : null;
	}

	/** Whether {@code who} stands on {@code ship}, on either side. */
	public static boolean on(Entity who, Entity ship) {
		return ask("on", new Class<?>[] {Entity.class}, null, who) == ship;
	}

	@SuppressWarnings("unchecked")
	private static List<ServerPlayer> people(Entity ship) {
		return ask("people", SHIP, List.of(), ship) instanceof List<?> all ? (List<ServerPlayer>) all : List.of();
	}

	private static @Nullable ServerPlayer pilot(Entity ship) {
		return ask("pilot", SHIP, null, ship) instanceof ServerPlayer player ? player : null;
	}

	private static int fuel(Entity ship) {
		return ask("fuel", SHIP, 0, ship) instanceof Integer n ? n : 0;
	}

	private static Vec3 size(Entity ship) {
		return ask("size", SHIP, null, ship) instanceof Vec3 size ? size : new Vec3(9.0, 8.0, 27.0);
	}

	/** {@code gunner} fires one of {@code ship}'s deck guns out in deep space (called from Kingdoms). */
	public static void gunned(ServerPlayer gunner, Entity ship, Vec3 muzzle, Vec3 way) {
		Voyage voyage = OUT.get(ship.getUUID());
		if (voyage != null && voyage.sim != null && ship.level() instanceof ServerLevel space) {
			voyage.sim.gun(gunner, space, muzzle, way);
		}
	}

	/** {@code player} leaves {@code ship} by an escape hatch, out in deep space (called from Kingdoms). */
	public static boolean bail(ServerPlayer player, Entity ship) {
		Voyage voyage = OUT.get(ship.getUUID());
		Vec3 size = size(ship), mid = ship.position().add(0.0, size.y * 0.5, 0.0);
		SpaceBody hulk = voyage == null || voyage.breaksUp > 0 ? null : SpaceField.FIELD.raidShips.hanging(mid, BREACHES);
		if (hulk != null && hulk.built != null && player.level() instanceof ServerLevel space) {
			// a raiders' ship hangs dead near by: across to her, and in through her side
			Vec3 left = RaidShips.breach(space, hulk.built, mid, List.of(player));
			if (left != null) {
				com.jaymospowers.core.fx.MagicFx.beam(space, mid, left, 0.6F, 0xFFC070, 14);
				PodEntity.spawn(space, left, true, ESCAPE_FUEL).setHovering(true);
				ServerPlayNetworking.send(player, PodSpace.end());
				PodFlight.forget(player);
				return true;
			}
		}
		int to = ZFighterSpace.HOME_INDEX;
		double best = Double.MAX_VALUE;
		for (int index : PodSpace.WORLDS) {
			Vec3 centre = SpaceFlight.centre(index);
			double off = centre == null ? Double.MAX_VALUE : mid.distanceTo(centre);
			if (off < best && index != ZFighterSpace.MAW && ZFighterPodTrip.refused(player, index, 1) == null) {
				best = off;
				to = index;
			}
		}
		ServerPlayNetworking.send(player, PodSpace.end());
		PodFlight.forget(player);
		Vec3 side = player.position().subtract(mid).multiply(1.0, 0.0, 1.0);
		side = side.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		if (!ZFighterPodTrip.bail(player, mid.add(side.scale(Math.max(size.x, size.z) * 0.5 + 8.0)), to)) {
			return false;
		}
		player.level().playSound(null, player.blockPosition(), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 1.6F, 0.6F);
		if (voyage != null && player.getUUID().equals(voyage.captain) && voyage.breaksUp == 0) {
			voyage.captain = null;
		}
		return true;
	}

	/** Has {@code ship}'s hull be {@code share} of whole. */
	static void hull(Entity ship, double share) {
		ship.setAttached(HULL, share);
	}

	/** One of these that is nobody else's, hanging or going slowly, with her side within {@code range} of {@code at}: somewhere for a pod to come aboard. */
	static @Nullable Entity alongside(MinecraftServer server, Vec3 at, double range) {
		Entity found = null;
		double best = range;
		if (!KingdomsCompat.loaded() || !(ask("all", new Class<?>[] {MinecraftServer.class}, List.of(), server) instanceof List<?> ships)) {
			return null;
		}
		for (Object each : ships) {
			if (each instanceof Entity ship && ship.level().dimension() == SpaceFlight.DEEP_SPACE && RaidShips.locked(ship) == 0) {
				Vec3 size = size(ship);
				double d = ship.position().add(0.0, size.y * 0.5, 0.0).distanceTo(at) - size.z * 0.5;
				Voyage voyage = OUT.get(ship.getUUID());
				if (d < best && (voyage == null || voyage.sim == null || voyage.sim.velocity().length() < PodSpace.DOCK_SPEED * 1.5)) {
					best = d;
					found = ship;
				}
			}
		}
		return found;
	}

	/** {@code who} come aboard {@code ship} out of {@code pod}; true when the pod has been put away in her, false when it's left by her side. */
	public static boolean comeAboard(ServerLevel space, Entity ship, PodEntity pod, List<ServerPlayer> who) {
		List<Entity> all = new ArrayList<>(who);
		if (RaidShips.locked(ship) != 0) {
			Vec3 left = RaidShips.breach(space, ship, pod.position(), who);
			if (left != null) {
				pod.setPos(left);
				return false;
			}
		}
		KingdomsCompat.call("sailing.StarCrews", "board", new Class<?>[] {Entity.class, Vec3.class, List.class}, false, ship, pod.position(), all);
		return Boolean.TRUE.equals(KingdomsCompat.call("sailing.StarCrews", "stow", SHIP, false, ship));
	}

	/** {@code who}, in her world by her, is back on {@code ship}'s deck. */
	public static boolean back(Entity ship, ServerPlayer who) {
		return Boolean.TRUE.equals(KingdomsCompat.call("sailing.StarCrews", "board", new Class<?>[] {Entity.class, Vec3.class, List.class}, false, ship, ship.position(), List.of(who)));
	}

	/** Her hull is gone: alarms, and the time that's left to reach a hatch; then she falls to the nearest world with whoever is still aboard. */
	private static void breaking(MinecraftServer server, ServerLevel space, Entity ship, Voyage voyage, List<ServerPlayer> people, int now) {
		int left = voyage.breaksUp - now;
		Vec3 size = size(ship), up = new Vec3(0.0, size.y * 0.5, 0.0), mid = ship.position().add(up);
		voyage.seen = now;
		if (now % READY_EVERY == 0) {
			// (she isn't lost sight of when the last of them has gone)
			ready(space, mid);
			for (ServerPlayer player : people) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.wayfarer.breaking", Math.max(0, left / 20)).withStyle(ChatFormatting.RED));
			}
			space.playSound(null, mid.x, mid.y, mid.z, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 2.5F, now % (READY_EVERY * 2) == 0 ? 1.2F : 0.8F);
		}
		if (left > 0) {
			ask("put", new Class<?>[] {Entity.class, Vec3.class, float.class, int.class}, null, ship, ship.position().add(voyage.drift), ship.getYRot() + 0.12F, 1);
			if (space.getRandom().nextInt(Math.max(4, left / 24)) == 0) {
				Vec3 at = mid.add((space.getRandom().nextDouble() - 0.5) * size.x, (space.getRandom().nextDouble() - 0.5) * size.y, (space.getRandom().nextDouble() - 0.5) * size.x);
				com.jaymospowers.core.fx.MagicFx.blast(space, at, 2.0F, 0xFF9A50);
				for (ServerPlayer player : people) {
					com.jaymospowers.core.Shakes.send(player, 0.5F, at);
				}
			}
			return;
		}
		ServerPlayer whose = !people.isEmpty() ? people.get(0) : voyage.captain == null ? null : server.getPlayerList().getPlayer(voyage.captain);
		if (whose == null) {
			// (nobody left to fall with her, or to find her: she hangs there)
			return;
		}
		voyage.breaksUp = 0;
		for (ServerPlayer player : people) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wayfarer.lost").withStyle(ChatFormatting.RED));
		}
		ship.setAttached(HULL, 1.0);
		int down = ZFighterSpace.HOME_INDEX;
		double best = Double.MAX_VALUE;
		for (int index : PodSpace.WORLDS) {
			Vec3 centre = SpaceFlight.centre(index);
			double off = centre == null ? Double.MAX_VALUE : mid.distanceTo(centre) - SpaceFlight.size(index);
			if (off < best && refused(whose, index) == null) {
				best = off;
				down = index;
			}
		}
		arrive(server, ship, voyage, down, mid, voyage.drift, people, whose, true);
	}

	// ---------------------------------------------------------------- as a craft

	/** One of them, as {@link PodSpace} flies her. */
	private record Craft(Entity ship, @Nullable ServerPlayer pilot, Vec3 blocks) implements SpaceCraft {
		@Override
		public ShipHull hull() {
			return ShipHull.WAYFARER;
		}

		@Override
		public ServerLevel level() {
			return (ServerLevel) this.ship.level();
		}

		@Override
		public boolean fitted(PodModules.Kind kind) {
			// (her engine throws a shield round her, and the one at the wheel fires what guns she has ahead)
			if (kind == PodModules.Kind.WAYDIAL_DRIVE) {
				// (built into her star engine)
				return Boolean.TRUE.equals(ask("dial", SHIP, false, this.ship));
			}
			return kind == PodModules.Kind.SHIELD || kind == PodModules.Kind.KI_CANNON && ask("guns", SHIP, 0, this.ship) instanceof Integer n && n > 0;
		}

		@Override
		public int grade() {
			return 0;
		}

		@Override
		public double tank() {
			return 15.0;
		}

		@Override
		public double size() {
			return Mth.clamp((this.blocks.x + this.blocks.z) * 0.28, 6.0, 30.0);
		}

		@Override
		public boolean walked() {
			return true;
		}

		@Override
		public Entity built() {
			return this.ship;
		}

		@Override
		public boolean steered(ServerPlayer player) {
			return player == this.pilot;
		}
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		if (!(ask("all", new Class<?>[] {MinecraftServer.class}, List.of(), server) instanceof List<?> ships) || ships.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		for (Object each : new ArrayList<>(ships)) {
			if (!(each instanceof Entity ship) || !(ship.level() instanceof ServerLevel level) || !Boolean.TRUE.equals(ask("flying", SHIP, false, ship))) {
				continue;
			}
			if (RaidShips.locked(ship) != 0) {
				if (level.dimension() == SpaceFlight.DEEP_SPACE) {
					SpaceField.FIELD.raidShips.hulk(level, ship, now);
				}
			} else if (level.dimension() == SpaceFlight.DEEP_SPACE) {
				out(server, level, ship, now);
			} else {
				gate(server, level, ship, now);
			}
		}
		if (now % 200 == 0) {
			OUT.values().removeIf(v -> now - v.seen > 200);
		}
	}

	// ---------------------------------------------------------------- up and out

	/** At the top of a world's sky she goes out into deep space, as a flyer or a pod does. */
	private static void gate(MinecraftServer server, ServerLevel level, Entity ship, int now) {
		boolean falling = Landing.on(level), home = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
		int world = Outer.index(level, ship.getX());
		if (!home && !falling && world == ZFighterSpace.HOME_INDEX) {
			// (no way out to space from here)
			return;
		}
		double top = home ? SpaceFlight.gateY(server) : SpaceFlight.exitY(level);
		if (ship.getY() < top - 64.0) {
			return;
		}
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return;
		}
		Vec3 toward = SpaceFlight.centre(home ? ZFighterSpace.MOON : ZFighterSpace.HOME_INDEX);
		Vec3 at = falling ? Landing.out(level, ship.position()) : SpaceFlight.podStart(home ? SpaceFlight.HOME : world, toward, ship.getX(), ship.getZ());
		if (now % READY_EVERY == 0) {
			ready(space, at);
		}
		if (ship.getY() < top) {
			return;
		}
		List<ServerPlayer> people = people(ship);
		if (people.isEmpty()) {
			return;
		}
		int from = falling ? SpacePlaces.falling(Landing.at(level, ship.position()).target()) : home ? SpaceFlight.HOME : world;
		for (ServerPlayer player : people) {
			SpaceFlight.seamless(player, home ? SpaceFlight.HOME : falling ? SpaceFlight.NONE : world, SpaceFlight.SPACE);
		}
		Vec3 size = size(ship);
		// (clear of its air, big as she is)
		Vec3 centre = SpacePlaces.centre(from), out = centre == null ? new Vec3(0.0, 1.0, 0.0) : at.subtract(centre).normalize();
		at = at.add(out.scale(Math.max(size.x, size.z)));
		Vec3 way = toward.subtract(at).normalize();
		Voyage voyage = new Voyage(falling ? SpaceFlight.HOME : from);
		ServerPlayer pilot = pilot(ship);
		voyage.captain = pilot == null ? people.get(0).getUUID() : pilot.getUUID();
		Entity there = cross(ship, space, at.subtract(0.0, size.y * 0.5, 0.0), yaw(way), Vec3.ZERO);
		if (there != null) {
			voyage.seen = now;
			OUT.put(there.getUUID(), voyage);
			space.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.BLOCKS, 2.0F, 0.4F);
		}
	}

	private static @Nullable Entity cross(Entity ship, ServerLevel to, Vec3 at, float yaw, Vec3 way) {
		Double hull = ship.getAttached(HULL);
		Entity there = ask("cross", new Class<?>[] {Entity.class, ServerLevel.class, Vec3.class, float.class, Vec3.class}, null, ship, to, at, yaw, way) instanceof Entity e ? e : null;
		if (there != null && hull != null) {
			there.setAttached(HULL, hull);
		}
		return there;
	}

	private static float yaw(Vec3 way) {
		return (float) Math.toDegrees(Math.atan2(-way.x, way.z));
	}

	private static void ready(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(SpaceFlight.KEEP, ChunkPos.containing(BlockPos.containing(at)), 3);
	}

	// ---------------------------------------------------------------- out in the dark

	private static void out(MinecraftServer server, ServerLevel space, Entity ship, int now) {
		List<ServerPlayer> people = people(ship);
		Voyage voyage = OUT.get(ship.getUUID());
		if (voyage != null && voyage.breaksUp > 0) {
			breaking(server, space, ship, voyage, people, now);
			return;
		}
		if (people.isEmpty()) {
			if (RaidShips.crewed(ship)) {
				if (voyage == null) {
					voyage = new Voyage(SpaceFlight.HOME);
					OUT.put(ship.getUUID(), voyage);
				}
				voyage.seen = now;
				if (now % READY_EVERY == 0) {
					ready(space, ship.position());
				}
				if (++voyage.raiders > TAKES) {
					// they have her, and off they go
					RaidShips.take(space, ship);
					ServerPlayer was = voyage.captain == null ? null : server.getPlayerList().getPlayer(voyage.captain);
					if (was != null) {
						was.sendOverlayMessage(Component.translatable("message.jaymospowers.wayfarer.taken").withStyle(ChatFormatting.RED));
					}
					OUT.remove(ship.getUUID());
				}
				if (voyage.sim != null) {
					voyage.sim = null;
				}
				return;
			}
			if (voyage != null) {
				voyage.sim = null;
			}
			return;
		}
		if (voyage == null) {
			voyage = new Voyage(SpaceFlight.HOME);
			OUT.put(ship.getUUID(), voyage);
		}
		voyage.seen = now;
		voyage.raiders = 0;
		ServerPlayer pilot = pilot(ship), captain = pilot;
		for (ServerPlayer player : people) {
			captain = captain == null && player.getUUID().equals(voyage.captain) ? player : captain;
		}
		captain = captain == null ? people.get(0) : captain;
		if (!captain.getUUID().equals(voyage.captain) || voyage.sim == null) {
			// a new hand has her: the same way on, as they see it
			voyage.captain = captain.getUUID();
		}
		Vec3 size = size(ship), up = new Vec3(0.0, size.y * 0.5, 0.0);
		Craft craft = new Craft(ship, pilot, size);
		PodSpace sim = voyage.sim;
		if (sim == null) {
			int to = voyage.from == SpaceFlight.HOME ? ZFighterSpace.MOON : ZFighterSpace.HOME_INDEX;
			ServerPlayer whose = captain;
			sim = new PodSpace(captain, craft, voyage.from, to, false, ZFighterSpace.readCharts(captain), false, 1.0F, ship.position().add(up), fuel(ship), 1.0,
				index -> refused(whose, index));
			sim.hullShare(ship.getAttachedOrElse(HULL, 1.0));
			voyage.sim = sim;
			voyage.tank = fuel(ship);
			if (pilot != null) {
				pilot.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.space").withStyle(ChatFormatting.GOLD));
			}
		}
		int tank = fuel(ship);
		if (tank > voyage.tank) {
			// somebody has been at the engine with fuel
			sim.fill(tank - voyage.tank);
		}
		List<ServerPlayer> others = new ArrayList<>(people);
		others.remove(captain);
		for (ServerPlayer player : people) {
			player.resetFallDistance();
		}
		PodSpace.Result result = sim.tick(captain, craft, others);
		if (sim.folds()) {
			Vec3 waits = sim.podAt().subtract(up);
			ask("put", new Class<?>[] {Entity.class, Vec3.class, float.class, int.class}, null, ship, waits, ship.getYRot(), 1);
			for (ServerPlayer player : people) {
				ServerPlayNetworking.send(player, PodSpace.end());
				PodFlight.forget(player);
			}
			if (Fold.cross(server, ship, waits, new ArrayList<>(people))) {
				voyage.sim = null;
				return;
			}
		}
		Vec3 at = sim.podAt(), nose = sim.nose();
		int left = (int) Math.floor(sim.fuel() + 1.0E-6);
		if (left != tank) {
			ask("fuel", new Class<?>[] {Entity.class, int.class}, null, ship, left);
		}
		voyage.tank = left;
		double hull = Math.round(sim.hullShare() * 50.0) / 50.0;
		if (ship.getAttachedOrElse(HULL, 1.0) != hull) {
			ship.setAttached(HULL, hull);
		}
		switch (result) {
			case ARRIVED -> arrive(server, ship, voyage, sim.entered(), at, nose, people, captain, false);
			case CRASHED -> {
				if (!sim.caught()) {
					// her hull is gone: a while to reach a hatch before she goes
					voyage.sim = null;
					voyage.breaksUp = now + BREAKS_UP;
					voyage.drift = nose.scale(DRIFTS);
					for (ServerPlayer player : people) {
						ServerPlayNetworking.send(player, PodSpace.end());
						PodFlight.forget(player);
					}
					breaking(server, space, ship, voyage, people, now);
					return;
				}
				for (ServerPlayer player : people) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.wayfarer.maw").withStyle(ChatFormatting.RED));
				}
				ship.setAttached(HULL, 1.0);
				arrive(server, ship, voyage, ZFighterSpace.MAW, at, nose, people, captain, true);
			}
			default -> {
				float yaw = nose.horizontalDistanceSqr() < 1.0E-6 ? ship.getYRot() : yaw(nose);
				ask("put", new Class<?>[] {Entity.class, Vec3.class, float.class, int.class}, null, ship, at.subtract(up), yaw, sim.boosting() ? 3 : sim.burning() ? 2 : 1);
				if (now % READY_EVERY == 0) {
					ahead(server, voyage, at, nose, size, captain);
				}
			}
		}
	}

	/** Why world {@code index} won't have her, or null when it will: as for a pod with the best fuel, and none with a roof over it. */
	private static @Nullable Component refused(ServerPlayer player, int index) {
		if (index != ZFighterSpace.HOME_INDEX && index < ZFighterSpace.DESTS.length) {
			ServerLevel level = player.level().getServer().getLevel(ZFighterSpace.DESTS[index].level());
			if (level != null && level.dimensionType().hasCeiling()) {
				return Component.translatable("message.jaymospowers.wayfarer.no_sky");
			}
		}
		return ZFighterPodTrip.refused(player, index, com.jaymospowers.power.zfighter.fuel.PodFuel.MAX_GRADE);
	}

	/** The world she is coming up on, if any: where she'll come into its sky is found and made ready. */
	private static void ahead(MinecraftServer server, Voyage voyage, Vec3 at, Vec3 nose, Vec3 size, ServerPlayer captain) {
		int near = Integer.MIN_VALUE;
		double best = READY_OFF;
		for (int index : PodSpace.WORLDS) {
			Vec3 centre = SpaceFlight.centre(index);
			double off = centre == null ? Double.MAX_VALUE : at.distanceTo(centre) - SpaceFlight.size(index);
			if (off < best) {
				best = off;
				near = index;
			}
		}
		if (near == Integer.MIN_VALUE || refused(captain, near) != null) {
			voyage.near = Integer.MIN_VALUE;
			return;
		}
		Sky sky = sky(server, voyage, near, at, nose, size, captain);
		if (sky != null) {
			ready(sky.level, sky.at);
		}
	}

	private record Sky(ServerLevel level, Vec3 at) {
	}

	/** Where she comes into world {@code index}'s sky from {@code at}, heading {@code nose}. */
	private static @Nullable Sky sky(MinecraftServer server, Voyage voyage, int index, Vec3 at, Vec3 nose, Vec3 size, ServerPlayer captain) {
		if (SpacePlaces.falls(index)) {
			Incursion.State state = Incursion.state(server, SpacePlaces.under(index));
			ServerLevel level = state.on() ? Landing.level(server, state) : null;
			if (level == null) {
				return null;
			}
			Vec3 in = Landing.arrival(server, state, nose);
			return new Sky(level, new Vec3(in.x, Math.min(in.y, SpaceFlight.exitY(level) - UNDER_TOP - size.y), in.z));
		}
		if (index == ZFighterSpace.HOME_INDEX) {
			ServerLevel level = server.overworld();
			Vec3 spot = SpaceFlight.homeSpot(at);
			return new Sky(level, new Vec3(spot.x, Math.min(SpaceFlight.gateY(server), level.getMaxY()) - UNDER_TOP - size.y, spot.z));
		}
		OuterWorld outer = OuterWorld.of(index);
		if (outer != null) {
			ServerLevel level = Outer.level(server);
			Vec3 in = level == null ? null : Outer.arrival(level, outer, at);
			return in == null ? null : new Sky(level, new Vec3(in.x, Math.min(in.y, SpaceFlight.exitY(level) - UNDER_TOP - size.y), in.z));
		}
		ServerLevel level = server.getLevel(ZFighterSpace.DESTS[index].level());
		if (level == null) {
			return null;
		}
		if (voyage.near != index || voyage.ground == null) {
			voyage.near = index;
			voyage.ground = ZFighterPodTrip.ground(level, ZFighterSpace.DESTS[index], captain);
		}
		BlockPos ground = voyage.ground;
		double top = level.getMaxY() - UNDER_TOP - size.y;
		return new Sky(level, new Vec3(ground.getX() + 0.5, index == ZFighterSpace.MAW ? Math.min(top, ground.getY() + OVER_WRECKS) : top, ground.getZ() + 0.5));
	}

	/** Down into world {@code index}'s air, everyone aboard with her: flown down by hand from there, or ({@code lost}) falling out of its sky. */
	private static void arrive(MinecraftServer server, Entity ship, Voyage voyage, int index, Vec3 at, Vec3 nose, List<ServerPlayer> people, ServerPlayer whose, boolean lost) {
		Vec3 size = size(ship);
		Sky sky = sky(server, voyage, index, at, nose, size, whose);
		if (sky == null) {
			return;
		}
		ready(sky.level, sky.at);
		// (she can't move in ground that isn't there yet)
		sky.level.getChunk(BlockPos.containing(sky.at));
		for (ServerPlayer player : people) {
			ServerPlayNetworking.send(player, PodSpace.end());
			PodFlight.forget(player);
			SpaceFlight.seamless(player, SpaceFlight.SPACE, SpacePlaces.falls(index) ? SpaceFlight.NONE : index == ZFighterSpace.HOME_INDEX ? SpaceFlight.HOME : index);
		}
		Vec3 flat = new Vec3(nose.x, 0.0, nose.z);
		Vec3 way = flat.lengthSqr() < 1.0E-4 ? Vec3.ZERO : flat.normalize().scale(KEEPS);
		Entity there = cross(ship, sky.level, sky.at, flat.lengthSqr() < 1.0E-4 ? ship.getYRot() : yaw(nose), way.add(0.0, -SINKS, 0.0));
		OUT.remove(ship.getUUID());
		if (there == null) {
			return;
		}
		if (lost) {
			ask("falls", SHIP, null, there);
		}
		if (!SpacePlaces.falls(index)) {
			for (ServerPlayer player : people) {
				SpaceFlight.broughtDown(player, index);
			}
		}
		sky.level.playSound(null, sky.at.x, sky.at.y, sky.at.z, ShipSounds.LIGHT, SoundSource.BLOCKS, 2.4F, 0.6F);
	}
}
