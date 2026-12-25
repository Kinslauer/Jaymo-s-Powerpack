package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.core.wounds.TakenCare;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.farworld.FarWorld;
import com.jaymospowers.power.zfighter.pod.PodBeacons;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Found by scouts of the {@link Solmeri} (Andy, 2026-12-25: "Solmeri have a chance to roll a wakeup, where they are found by
 * solmeri scouts, and flown back to the planet if they so choose. with a letterboxed cutscene").
 * <ul>
 * <li><b>Who.</b> A player of the blood, of any of its three kinds, left for dead in the Overworld or on a far world with nobody near
 * to carry them: one fall in {@link #ONE_IN}, asked before captors and cells, and never twice running. Not while the homeland
 * hasn't been fetched (asking sets it going, for another time).</li>
 * <li><b>The talk.</b> They wake where they fell, wounds dressed, one scout standing and one down on a knee, who speaks (Jaymo's
 * Kingdoms' {@code SolmeriScouts}, a story scene for each kind): who they are, how they found you, what Solmere is, and will you
 * come. No: they leave food and go.</li>
 * <li><b>The flight.</b> Yes: over one's shoulder and away, in the four legs of {@link ScoutFlight}, through the worlds themselves. The
 * server flies all three; {@code HomeFlightClient} films it. Nothing hurts whoever is carried. Skipped, logged out of or broken off,
 * it ends as it would have: in the city.</li>
 * <li><b>There.</b> Set on your feet in the city's square, Solmere on your star map. Nobody takes you back.</li>
 * </ul>
 */
public final class SolmereScouts {
	/** On the two of them: made for this, and not kept. */
	static final String GUEST_TAG = "jaymospowers_solmere_scout";

	// ---- tuning ----
	/** One fall in this many. */
	static final int ONE_IN = 8;
	/** Another player this near (blocks) to carry you: no scouts. Open ground is looked for this far from where you fell. */
	static final double HELP_RANGE = 64.0;
	static final int GROUND_NEAR = 24;
	/** After you come round: how long till they speak (your eyes are opening), how long they wait for an answer, and after yes (ticks). */
	static final int SPEAKS_AFTER = 36, WAITS = 1200, GOES_AFTER = 70, STAYS = 100;
	/** You have walked off from them (blocks). */
	static final double LEFT = 24.0;
	/** How high the lift goes (blocks), and how far under the top of a stacked world's sky it stops. */
	static final double LIFT = 230.0, UNDER_TOP = 8.0;
	/** Deep space: how far the way out is flown, and from how far to how near Solmere's middle the way in. */
	static final double OUT = 230.0, IN_FROM = 780.0, IN_TO = 230.0;
	/** Down over the sea: from this far out (north, and a little east), this high, and this far over the roofs. */
	static final double SEA_NORTH = 500.0, SEA_EAST = 40.0, SEA_HIGH = 232.0, OVER_ROOFS = 13.0;
	/** The city's square, and the ring round its middle where there is open ground to be set down on. */
	private static final BlockPos SQUARE = SolmereBell.SQUARE;
	private static final int SQUARE_FROM = 5, SQUARE_TO = 18;
	/** The way ahead kept loaded: every this many blocks, this far round (chunks). */
	private static final int KEEP_EVERY = 44, KEEP_ROUND = 4;
	private static final TicketType KEEP = new TicketType(80L, TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION);
	/** Someone logged back in mid-flight is set down in the city; if it can't be entered this long (ticks), back where they left from. */
	private static final int GIVES_UP = 1200;

	/** On a player: the last time they were left for dead, scouts came, so not the next. */
	static final AttachmentType<Boolean> LAST_TIME = AttachmentRegistry.create(JaymosPowers.id("solmere_scouts_last"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/** On a player being flown home, till they are set down (kept over a logout). */
	static final AttachmentType<Boolean> FLOWN = AttachmentRegistry.create(JaymosPowers.id("solmere_scouts_flown"),
		builder -> builder.persistent(Codec.BOOL));
	/** On the scouts while they fly: every client lays them along their way ({@code ScoutPose}), and whoever they carry lies still. */
	public static final AttachmentType<Boolean> ALOFT = AttachmentRegistry.create(JaymosPowers.id("solmere_scout_aloft"),
		builder -> builder.syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	private enum Phase {
		/** Out cold; asking (or waiting for an answer); about to go; in the air; seeing you stand in the square. */
		OUT, ASKS, GOES, FLIES, THERE
	}

	/** The two who came for one player. The first of each pair carries and kneels, the second leads and stands. */
	private static final class Visit {
		final PathfinderMob[] mobs = new PathfinderMob[2];
		final boolean[] female = new boolean[2];
		final String[] names = {"", ""};
		final CompoundTag[] looks = {new CompoundTag(), new CompoundTag()};
		String kind = "city";
		Phase phase = Phase.OUT;
		long since;
		boolean woke;
		// the flight
		int from, leg, at;
		Vec3 ground = Vec3.ZERO, exit = Vec3.ZERO;
		List<Vec3> way = List.of();
	}

	private static final Map<UUID, Visit> HERE = new HashMap<>();
	/** Players logged back in mid-flight: how long (ticks) the city has been shut to them. */
	private static final Map<UUID, Integer> LOST = new HashMap<>();
	private static boolean making;

	private SolmereScouts() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(ScoutFlight.Fly.TYPE, ScoutFlight.Fly.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(ScoutFlight.Down.TYPE, ScoutFlight.Down.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(ScoutFlight.Skip.TYPE, ScoutFlight.Skip.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(ScoutFlight.Skip.TYPE, (payload, context) -> skip(context.player()));
		// (ahead of every other wakeup: "rolled first")
		Mortality.WAKEUPS.add(0, SolmereScouts::wake);
		ServerTickEvents.END_SERVER_TICK.register(SolmereScouts::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !(entity instanceof ServerPlayer player
			&& (passenger(player) || HERE.containsKey(player.getUUID()) && source.getEntity() instanceof Mob)));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			LOST.remove(id);
			Visit v = HERE.remove(id);
			if (v != null) {
				discard(v);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			HERE.clear();
			LOST.clear();
		});
	}

	/** Whether {@code player} is being flown home: nothing hurts them, and the worlds they pass through leave them be. */
	public static boolean passenger(Player player) {
		return player.hasAttached(FLOWN);
	}

	// ---- who they are ----------------------------------------------------------------------------------------------------

	/** Whether {@code mob} is one of them: nothing hurts them, and they fight nobody. */
	static boolean is(Entity mob) {
		return mob.entityTags().contains(GUEST_TAG);
	}

	/** One of them left over from before the server stopped, or a player went. */
	static boolean astray(PathfinderMob mob) {
		return !making && is(mob) && whose(mob) == null;
	}

	private static @Nullable UUID whose(Entity mob) {
		for (Map.Entry<UUID, Visit> e : HERE.entrySet()) {
			if (e.getValue().mobs[0] == mob || e.getValue().mobs[1] == mob) {
				return e.getKey();
			}
		}
		return null;
	}

	/** Whether {@code mob} is here for somebody: it stands, kneels and flies by this class alone. */
	static boolean leads(PathfinderMob mob) {
		return is(mob) && whose(mob) != null;
	}

	private static @Nullable PathfinderMob guest(ServerLevel level, Vec3 at, float yaw, boolean female) {
		making = true;
		try {
			PathfinderMob mob = Solmeri.make(level, at, yaw, Solmeri.WARRIOR, female);
			if (mob != null) {
				mob.addTag(GUEST_TAG);
				mob.setNoAi(true);
			}
			return mob;
		} finally {
			making = false;
		}
	}

	private static void discard(Visit v) {
		for (PathfinderMob mob : v.mobs) {
			if (mob != null) {
				mob.discard();
			}
		}
	}

	private static void face(PathfinderMob mob, float yaw) {
		mob.setYRot(yaw);
		mob.setYHeadRot(yaw);
		mob.yBodyRot = yaw;
		mob.setXRot(0.0F);
	}

	private static float yaw(Vec3 way) {
		return (float)(Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
	}

	// ---- the wakeup ------------------------------------------------------------------------------------------------------

	/** {@link Mortality#WAKEUPS}: the scouts for {@code player}, or null (not of the blood, only knocked out, someone near, not this time). */
	static Mortality.@Nullable Taken wake(ServerPlayer player, @Nullable Entity by) {
		if (!player.entityTags().contains(SolmereVisitors.BLOOD_TAG) || !Mortality.waking(player) || player.isCreative() || player.isSpectator()
			|| Carry.bound(player) || SolmereChild.carries(player) || HERE.containsKey(player.getUUID())) {
			return null;
		}
		ServerLevel level = player.level();
		if (from(player) == SpaceFlight.NONE) {
			return null;
		}
		for (Player other : level.players()) {
			if (other != player && other.isAlive() && !other.isSpectator() && other.distanceTo(player) <= HELP_RANGE) {
				return null;
			}
		}
		if (player.hasAttached(LAST_TIME)) {
			player.removeAttached(LAST_TIME);
			return null;
		}
		// (last, for asking whether the homeland is there sets its fetch going)
		if (player.getRandom().nextInt(ONE_IN) != 0 || Solmere.closed(level.getServer()) != null) {
			return null;
		}
		BlockPos at = open(level, player.blockPosition());
		if (at == null) {
			return null;
		}
		player.setAttached(LAST_TIME, true);
		return new Mortality.Taken(GlobalPos.of(level.dimension(), at), "solmere_scouts", p -> {
			TakenCare.keptBy(p, TakenCare.VILLAGE);
			TakenCare.tendTaken(p, "sheltered");
			come(p);
		});
	}

	/** Which world {@code player} would be flown from ({@link SpaceFlight#HOME} or a far world's index); {@link SpaceFlight#NONE} where no scout comes. */
	private static int from(ServerPlayer player) {
		ServerLevel level = player.level();
		if (level.dimension() == Level.OVERWORLD) {
			return Stacked.realm(player) == Level.OVERWORLD ? SpaceFlight.HOME : SpaceFlight.NONE;
		}
		FarWorld world = FarWorld.of(level);
		return world == null ? SpaceFlight.NONE : world.dest;
	}

	/** Open ground at the column {@code at} is in, or close by it; null if there is none loaded. */
	private static @Nullable BlockPos open(ServerLevel level, BlockPos at) {
		for (int r = 0; r <= GROUND_NEAR; r += 3) {
			for (int i = 0, n = r == 0 ? 1 : 8; i < n; i++) {
				double turn = Math.PI * 2.0 * i / n;
				BlockPos feet = Mortality.ground(level, at.getX() + (int)Math.round(Math.cos(turn) * r), at.getZ() + (int)Math.round(Math.sin(turn) * r), false);
				if (feet != null) {
					return feet;
				}
			}
		}
		return null;
	}

	/** The two of them by {@code player}, one down on a knee; false without Kingdoms and MCA. */
	static boolean come(ServerPlayer player) {
		if (HERE.containsKey(player.getUUID())) {
			return false;
		}
		ServerLevel level = player.level();
		Visit v = new Visit();
		v.kind = kind(player);
		v.since = level.getGameTime();
		for (int i = 0; i < 2; i++) {
			Vec3 at = beside(level, player.position(), player.getYRot() + (i == 0 ? 55.0F : -40.0F), i == 0 ? 1.7 : 2.8);
			v.female[i] = level.getRandom().nextBoolean();
			PathfinderMob mob = guest(level, at, yaw(player.position().subtract(at)), v.female[i]);
			if (mob == null) {
				discard(v);
				return false;
			}
			v.mobs[i] = mob;
			v.names[i] = mob.getName().getString();
			v.looks[i] = Solmeri.look(mob);
		}
		v.mobs[0].setShiftKeyDown(true);
		HERE.put(player.getUUID(), v);
		return true;
	}

	/** Which of the three kinds of the blood {@code player} is, as Kingdoms has it: {@code city}, {@code isles} or {@code stayed}. */
	private static String kind(ServerPlayer player) {
		return KingdomsCompat.call("SolmeriScouts", "kind", new Class<?>[] {Player.class}, "city", player) instanceof String s ? s : "city";
	}

	/** Somewhere to stand {@code off} blocks from {@code at}, as near the way {@code yaw} from it as there is room; else at {@code at} itself. */
	private static Vec3 beside(ServerLevel level, Vec3 at, float yaw, double off) {
		for (int i = 0; i < 12; i++) {
			Vec3 way = Vec3.directionFromRotation(0.0F, yaw + (i % 2 == 0 ? 1 : -1) * (i + 1) / 2 * 30.0F);
			for (int up : new int[] {0, 1, -1}) {
				Vec3 to = at.add(way.scale(off)).add(0.0, up, 0.0);
				BlockPos feet = BlockPos.containing(to.x, to.y + 0.01, to.z);
				if (level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP) && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
					&& level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()) {
					return new Vec3(to.x, feet.getY(), to.z);
				}
			}
		}
		return at;
	}

	// ---- every tick ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (Map.Entry<UUID, Visit> e : new ArrayList<>(HERE.entrySet())) {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Visit v = e.getValue();
			if (player == null) {
				HERE.remove(e.getKey());
				discard(v);
			} else if (v.phase == Phase.FLIES) {
				fly(player, v);
			} else {
				stand(player, v);
			}
		}
		if (server.getTickCount() % 20 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (passenger(player) && !HERE.containsKey(player.getUUID())) {
					found(player);
				}
			}
		}
	}

	/** On the ground, either end of the flight. */
	private static void stand(ServerPlayer player, Visit v) {
		long now = player.level().getGameTime();
		if (v.mobs[0].isRemoved() || v.mobs[1].isRemoved()) {
			HERE.remove(player.getUUID());
			discard(v);
			return;
		}
		if (!player.isAlive() || player.level() != v.mobs[0].level() || player.distanceTo(v.mobs[0]) > LEFT) {
			leave(player, v);
			return;
		}
		boolean out = Downed.isDowned(player) || player.hasAttached(Downed.KNOCKED);
		for (int i = 0; i < 2; i++) {
			face(v.mobs[i], yaw(player.position().subtract(v.mobs[i].position())));
		}
		switch (v.phase) {
			case OUT -> {
				if (out) {
					v.woke = false;
					if (now - v.since > WAITS) {
						leave(player, v);
					}
				} else if (!v.woke) {
					v.woke = true;
					v.since = now;
				} else if (now - v.since >= SPEAKS_AFTER) {
					ask(player, v);
				}
			}
			case ASKS -> {
				if (out) {
					v.phase = Phase.OUT;
					v.woke = false;
					v.since = now;
				} else if (talking(player)) {
					v.since = now;
				} else if (now - v.since > WAITS) {
					give(player);
					leave(player, v);
				}
			}
			case GOES -> {
				if (now - v.since >= GOES_AFTER) {
					off(player, v);
				}
			}
			default -> {
				if (now - v.since >= STAYS) {
					leave(player, v);
				}
			}
		}
	}

	// ---- the talk --------------------------------------------------------------------------------------------------------

	private static boolean talking(ServerPlayer player) {
		return Boolean.TRUE.equals(KingdomsCompat.call("SolmeriScouts", "talking", new Class<?>[] {ServerPlayer.class}, false, player));
	}

	/** The one on a knee speaks: Kingdoms' scene, or the plain talk screen where it can't be played. */
	private static void ask(ServerPlayer player, Visit v) {
		v.phase = Phase.ASKS;
		v.since = player.level().getGameTime();
		if (Boolean.TRUE.equals(KingdomsCompat.call("SolmeriScouts", "talk", new Class<?>[] {ServerPlayer.class, Vec3.class}, false, player, v.mobs[0].getEyePosition()))) {
			return;
		}
		ZFighterNpcs.ask(player, v.mobs[0], words("asks"), List.of(
			Option.of("talk.jaymospowers.solmeri.ask.scouts_yes", true, () -> answered(player, true)),
			Option.of("talk.jaymospowers.solmeri.ask.scouts_no", true, () -> answered(player, false))));
	}

	private static Component words(String key) {
		return Component.translatable("talk.jaymospowers.solmeri.scouts." + key);
	}

	/** {@code npc}'s talk screen, if it is one of them: whoever left the talk may take it up again. */
	static boolean talk(ServerPlayer player, PathfinderMob npc) {
		UUID id = whose(npc);
		if (id == null) {
			return is(npc);
		}
		Visit v = HERE.get(id);
		if (id.equals(player.getUUID()) && v.phase == Phase.ASKS && !talking(player)) {
			ask(player, v);
		}
		return true;
	}

	/** Called by Kingdoms (reflection) as the scene is answered: whether {@code player} goes with them. What they were given is answered. */
	public static List<Component> answered(ServerPlayer player, boolean yes) {
		Visit v = HERE.get(player.getUUID());
		if (v == null || v.phase != Phase.ASKS) {
			return List.of();
		}
		if (yes) {
			v.phase = Phase.GOES;
			v.since = player.level().getGameTime();
			return List.of();
		}
		List<Component> given = give(player);
		// (they get up and are gone once it is said)
		v.phase = Phase.THERE;
		v.since = player.level().getGameTime();
		return given;
	}

	/** Something to eat. */
	private static List<Component> give(ServerPlayer player) {
		List<Component> given = new ArrayList<>();
		for (ItemStack stack : List.of(new ItemStack(Items.BREAD, 3), new ItemStack(Items.COOKED_MUTTON, 2))) {
			given.add(Component.translatable("talk.jaymospowers.solmeri.scouts.given", stack.getCount(), stack.getHoverName()));
			if (!player.getInventory().add(stack)) {
				player.drop(stack, false, Prediction.SERVER_ONLY);
			}
		}
		return given;
	}

	/** They go, up and out of sight. */
	private static void leave(ServerPlayer player, Visit v) {
		HERE.remove(player.getUUID());
		for (PathfinderMob mob : v.mobs) {
			if (!mob.isRemoved()) {
				mob.setNoAi(false);
				SolmereThrone.go(mob, mob.level().getGameTime());
			}
		}
	}

	// ---- the flight ------------------------------------------------------------------------------------------------------

	/** Up on a shoulder and away. */
	private static void off(ServerPlayer player, Visit v) {
		v.from = from(player);
		if (v.from == SpaceFlight.NONE || player.level().getServer().getLevel(SpaceFlight.DEEP_SPACE) == null || Solmere.closed(player.level().getServer()) != null) {
			leave(player, v);
			return;
		}
		v.phase = Phase.FLIES;
		v.ground = player.position();
		player.stopRiding();
		player.setAttached(FLOWN, true);
		if (v.from == SpaceFlight.HOME && !PodBeacons.homeIsBeacon(player)) {
			// (where a pod's way home brings them down, as for anyone who flies up out of the world)
			player.setAttached(ZFighterSpace.HOME, new ZFighterSpace.Home(Level.OVERWORLD.identifier().toString(), player.blockPosition()));
		}
		begin(player, v, ScoutFlight.LIFT);
	}

	/** {@code leg} begins: the three of them where it starts, in its world, and the film told. */
	private static void begin(ServerPlayer player, Visit v, int leg) {
		MinecraftServer server = player.level().getServer();
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE), solmere = server.getLevel(Solmere.LEVEL);
		if (space == null || solmere == null) {
			land(player, v, false);
			return;
		}
		v.leg = leg;
		v.at = 0;
		Vec3 centre = Solmere.centre(), mark;
		ServerLevel level;
		switch (leg) {
			case ScoutFlight.LIFT -> {
				level = player.level();
				Vec3 heading = Vec3.directionFromRotation(0.0F, player.getYRot());
				v.way = ScoutFlight.lift(v.ground, heading, height(level, v.ground, v.from));
				v.exit = SpaceFlight.podStart(v.from, centre, v.ground.x, v.ground.z);
				mark = v.ground;
			}
			case ScoutFlight.OUT -> {
				level = space;
				// (asked again: the worlds have moved on a little)
				v.exit = SpaceFlight.podStart(v.from, centre, v.ground.x, v.ground.z);
				v.way = ScoutFlight.straight(v.exit, v.exit.add(toward(v.exit, centre).scale(OUT)));
				Vec3 left = SpaceFlight.centre(v.from);
				mark = left == null ? v.exit : left;
			}
			case ScoutFlight.IN -> {
				level = space;
				Vec3 way = toward(v.exit, centre);
				v.way = ScoutFlight.straight(centre.subtract(way.scale(IN_FROM)), centre.subtract(way.scale(IN_TO)));
				mark = centre;
			}
			default -> {
				level = solmere;
				Vec3 to = Vec3.atBottomCenterOf(square(solmere));
				v.way = ScoutFlight.descent(sea(), to, (x, z) -> roof(solmere, x, z), OVER_ROOFS);
				mark = to;
			}
		}
		Vec3 start = v.way.get(0);
		putDown(player, v);
		if (leg != ScoutFlight.LIFT) {
			if (level != player.level()) {
				SpaceFlight.seamless(player, leg == ScoutFlight.OUT ? v.from : SpaceFlight.SPACE, leg == ScoutFlight.OUT ? SpaceFlight.SPACE : ZFighterSpace.SOLMERE);
			}
			player.teleportTo(level, start.x, start.y, start.z, Set.of(), yaw(ScoutFlight.heading(v.way)), 0.0F, true);
			discard(v);
			for (int i = 0; i < 2; i++) {
				v.mobs[i] = guest(level, i == 0 ? start : ScoutFlight.lead(v.way, 0.0, ScoutFlight.TICKS[leg]), player.getYRot(), v.female[i]);
				if (v.mobs[i] == null) {
					land(player, v, false);
					return;
				}
				Solmeri.seenBefore(v.mobs[i], v.names[i], v.looks[i]);
			}
		}
		v.mobs[0].setShiftKeyDown(false);
		for (PathfinderMob mob : v.mobs) {
			mob.setAttached(ALOFT, true);
		}
		v.mobs[0].setAttached(Carry.CARRYING, new Carry.Carrying(player.getId(), Carry.FIREMAN));
		player.setAttached(Carry.CARRIED_BY, v.mobs[0].getId());
		place(player, v, 0.0);
		if (ServerPlayNetworking.canSend(player, ScoutFlight.Fly.TYPE)) {
			ServerPlayNetworking.send(player, new ScoutFlight.Fly(leg, v.mobs[0].getId(), v.mobs[1].getId(), v.way, mark, lines(v, leg)));
		}
	}

	private static Vec3 toward(Vec3 from, Vec3 to) {
		Vec3 way = to.subtract(from);
		return way.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : way.normalize();
	}

	/** Off the shoulder, as far as anyone's game is told. */
	private static void putDown(ServerPlayer player, Visit v) {
		if (v.mobs[0] != null) {
			v.mobs[0].removeAttached(Carry.CARRYING);
		}
		player.removeAttached(Carry.CARRIED_BY);
	}

	/** How far up the lift goes from {@code ground}: into the clouds; under a stacked world's next sky, or the roof of a world with one. */
	private static double height(ServerLevel level, Vec3 ground, int from) {
		if (level.dimensionType().hasCeiling()) {
			BlockPos.MutableBlockPos at = BlockPos.containing(ground).mutable();
			int up = 2;
			while (up < LIFT && level.getBlockState(at.setY(Mth.floor(ground.y) + up)).getCollisionShape(level, at).isEmpty()) {
				up++;
			}
			return Math.max(1.0, up - 4.0);
		}
		double top = from == SpaceFlight.HOME ? Stacked.maxY(level.getServer(), Level.OVERWORLD) - UNDER_TOP : Double.MAX_VALUE;
		return Mth.clamp(top - ground.y, 16.0, LIFT);
	}

	/** What the two say on {@code leg}, to one of {@code v}'s kind: the one who carries you, then the one ahead. */
	private static List<ScoutFlight.Line> lines(Visit v, int leg) {
		return switch (leg) {
			case ScoutFlight.LIFT -> List.of(line(v, 0, "up", 74, 110));
			case ScoutFlight.OUT -> List.of(line(v, 1, "out", 14, 105));
			case ScoutFlight.IN -> List.of(line(v, 0, "in", 40, 120));
			default -> List.of(line(v, 1, "sea", 24, 125), line(v, 0, "city", 175, 130));
		};
	}

	private static ScoutFlight.Line line(Visit v, int who, String key, int at, int ticks) {
		return new ScoutFlight.Line(at, ticks, Component.literal(v.names[who]), words(v.kind + "." + key));
	}

	/** One tick of it. */
	private static void fly(ServerPlayer player, Visit v) {
		if (!player.isAlive() || player.level() != v.mobs[0].level() || v.mobs[0].isRemoved() || v.mobs[1].isRemoved()) {
			// (something else took them, or the scouts were lost: they get there all the same)
			land(player, v, false);
			return;
		}
		v.at++;
		double u = (double)(v.at - ScoutFlight.DARK[v.leg]) / ScoutFlight.TICKS[v.leg];
		place(player, v, u);
		ServerLevel level = player.level();
		if (v.leg == ScoutFlight.LIFT) {
			int up = ScoutFlight.DARK[0] + (int)(ScoutFlight.TICKS[0] * ScoutFlight.GROUNDED);
			if (v.at == up) {
				level.sendParticles(ParticleTypes.CLOUD, v.ground.x, v.ground.y + 0.1, v.ground.z, 40, 0.6, 0.1, 0.6, 0.12);
				sound(level, v.ground, "solmeri_flight.takeoff", 1.6F);
			} else if (v.at == up + 90) {
				sound(level, player.position(), "solmeri_flight.boom", 2.0F);
			}
		}
		if (v.at % 20 == 1) {
			ahead(player, v);
		}
		if (u >= 1.0) {
			if (v.leg + 1 < ScoutFlight.LEGS) {
				begin(player, v, v.leg + 1);
			} else {
				land(player, v, true);
			}
		}
	}

	/** Kingdoms' {@code name}, if it is there. */
	private static void sound(ServerLevel level, Vec3 at, String name, float volume) {
		SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getValue(Identifier.fromNamespaceAndPath("jaymoskingdoms", name));
		if (sound != null) {
			level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, 1.0F);
		}
	}

	/** All three where they are {@code u} along the leg. */
	private static void place(ServerPlayer player, Visit v, double u) {
		int ticks = ScoutFlight.TICKS[v.leg];
		Vec3 at = ScoutFlight.at(v.way, u), lead = ScoutFlight.lead(v.way, u, ticks);
		Vec3 motion = ScoutFlight.motion(v.way, u, ticks);
		float yaw = yaw(motion.horizontalDistanceSqr() < 1.0E-3 ? ScoutFlight.heading(v.way) : motion);
		for (int i = 0; i < 2; i++) {
			Vec3 to = i == 0 ? at : lead;
			v.mobs[i].setPos(to.x, to.y, to.z);
			v.mobs[i].setDeltaMovement(Vec3.ZERO);
			face(v.mobs[i], yaw);
		}
		player.setPos(at.x, at.y, at.z);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		player.connection.resetPosition();
		player.level().getChunkSource().move(player);
	}

	/** What comes next is made ready while this leg is flown. */
	private static void ahead(ServerPlayer player, Visit v) {
		MinecraftServer server = player.level().getServer();
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE), solmere = server.getLevel(Solmere.LEVEL);
		if (space != null && v.leg < ScoutFlight.IN) {
			Vec3 centre = Solmere.centre();
			keep(space, v.leg == ScoutFlight.LIFT ? v.exit : centre.subtract(toward(v.exit, centre).scale(IN_FROM)));
		}
		if (solmere != null && v.leg != ScoutFlight.LIFT) {
			Vec3 from = sea(), to = Vec3.atBottomCenterOf(SQUARE);
			int n = (int)(to.subtract(from).horizontalDistance() / KEEP_EVERY);
			for (int i = 0; i <= n; i++) {
				keep(solmere, from.lerp(to, (double)i / n));
			}
		}
	}

	private static void keep(ServerLevel level, Vec3 at) {
		level.getChunkSource().addTicketWithRadius(KEEP, ChunkPos.containing(BlockPos.containing(at)), KEEP_ROUND);
	}

	/** Out over the sea north of the city, where the last leg begins. */
	private static Vec3 sea() {
		return new Vec3(SQUARE.getX() + 0.5 + SEA_EAST, SEA_HIGH, SQUARE.getZ() + 0.5 - SEA_NORTH);
	}

	/** How high it stands about (x, z), as wide as the two of them fly; NaN where it isn't loaded. */
	private static double roof(ServerLevel level, double x, double z) {
		double top = Double.NaN;
		for (int dx = -4; dx <= 4; dx += 4) {
			for (int dz = -4; dz <= 4; dz += 4) {
				int bx = Mth.floor(x) + dx, bz = Mth.floor(z) + dz;
				if (level.getChunkSource().getChunkNow(bx >> 4, bz >> 4) != null) {
					double here = level.getHeight(Heightmap.Types.MOTION_BLOCKING, bx, bz);
					top = Double.isNaN(top) ? here : Math.max(top, here);
				}
			}
		}
		return top;
	}

	/** Level, open ground on the city's square, or failing that one of the homeland's open places. */
	private static BlockPos square(ServerLevel level) {
		for (int r = SQUARE_FROM; r <= SQUARE_TO; r += 2) {
			for (int i = 0; i < 12; i++) {
				double turn = Math.PI * 2.0 * i / 12.0;
				int x = SQUARE.getX() + (int)Math.round(Math.sin(turn) * r), z = SQUARE.getZ() - (int)Math.round(Math.cos(turn) * r);
				int y = top(level, x, z);
				boolean level3 = Math.abs(y - SQUARE.getY()) <= 2;
				for (int dx = -1; dx <= 1 && level3; dx++) {
					for (int dz = -1; dz <= 1 && level3; dz++) {
						level3 = top(level, x + dx, z + dz) == y;
					}
				}
				BlockPos feet = new BlockPos(x, y, z);
				if (level3 && level.getFluidState(feet.below()).isEmpty()) {
					return feet;
				}
			}
		}
		return Solmere.landing(level);
	}

	private static int top(ServerLevel level, int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
	}

	// ---- there -----------------------------------------------------------------------------------------------------------

	private static void skip(ServerPlayer player) {
		Visit v = HERE.get(player.getUUID());
		if (v != null && v.phase == Phase.FLIES) {
			land(player, v, false);
		}
	}

	/** Set on their feet in the city ({@code flown}: the way was flown to its end, so they are there already). */
	private static void land(ServerPlayer player, Visit v, boolean flown) {
		putDown(player, v);
		ServerLevel level = player.level().getServer().getLevel(Solmere.LEVEL);
		if (level == null || Solmere.closed(player.level().getServer()) != null) {
			// (never so once they have set off; whoever flies on without them is found by {@link #found})
			HERE.remove(player.getUUID());
			discard(v);
			tell(player, false);
			return;
		}
		Vec3 at = flown ? v.way.get(v.way.size() - 1) : Vec3.atBottomCenterOf(square(level));
		float yaw = player.level() == level ? yaw(ScoutFlight.heading(v.way)) : 180.0F;
		arrive(player, level, at, yaw);
		for (int i = 0; i < 2; i++) {
			Vec3 by = beside(level, at, yaw + (i == 0 ? -28.0F : 32.0F), i == 0 ? 2.6 : 3.2);
			if (v.mobs[i] == null || v.mobs[i].isRemoved() || v.mobs[i].level() != level) {
				if (v.mobs[i] != null) {
					v.mobs[i].discard();
				}
				v.mobs[i] = guest(level, by, yaw + 180.0F, v.female[i]);
				if (v.mobs[i] == null) {
					HERE.remove(player.getUUID());
					discard(v);
					tell(player, flown);
					return;
				}
				Solmeri.seenBefore(v.mobs[i], v.names[i], v.looks[i]);
			} else {
				v.mobs[i].setPos(by.x, by.y, by.z);
			}
			v.mobs[i].removeAttached(ALOFT);
			face(v.mobs[i], yaw + 180.0F);
		}
		tell(player, flown);
		Solmeri.say(v.mobs[0], words(v.kind + ".there"));
		v.phase = Phase.THERE;
		v.since = level.getGameTime();
	}

	private static void tell(ServerPlayer player, boolean eased) {
		if (ServerPlayNetworking.canSend(player, ScoutFlight.Down.TYPE)) {
			ServerPlayNetworking.send(player, new ScoutFlight.Down(eased));
		}
	}

	private static void arrive(ServerPlayer player, ServerLevel level, Vec3 at, float yaw) {
		if (player.level() != level) {
			SpaceFlight.seamless(player, SpaceFlight.SPACE, ZFighterSpace.SOLMERE);
		}
		player.teleportTo(level, at.x, at.y, at.z, Set.of(), yaw, 0.0F, true);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		player.removeAttached(FLOWN);
		LOST.remove(player.getUUID());
		Solmere.chart(player);
		SpaceFlight.broughtDown(player, ZFighterSpace.SOLMERE);
	}

	/** {@code player} logged out in the air (or the server stopped) and is back: to the city, as they were going. */
	private static void found(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = server.getLevel(Solmere.LEVEL);
		if (level != null && Solmere.closed(server) == null) {
			arrive(player, level, Vec3.atBottomCenterOf(square(level)), 180.0F);
			return;
		}
		int waited = LOST.merge(player.getUUID(), 20, Integer::sum);
		if (waited < GIVES_UP) {
			player.setDeltaMovement(Vec3.ZERO);
			return;
		}
		// the homeland is gone from this server: back down where they left from, or by the world's spawn
		LOST.remove(player.getUUID());
		player.removeAttached(FLOWN);
		ZFighterSpace.Home home = player.getAttached(ZFighterSpace.HOME);
		ServerLevel over = server.overworld();
		BlockPos at = home != null ? home.pos() : over.getRespawnData().pos();
		over.getChunk(at.getX() >> 4, at.getZ() >> 4);
		int y = over.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
		player.teleportTo(over, at.getX() + 0.5, y, at.getZ() + 0.5, Set.of(), player.getYRot(), 0.0F, true);
		player.resetFallDistance();
	}

	/** (For the tests.) The two who are here for {@code player}: the one who carries, then the one who leads. */
	static List<PathfinderMob> here(ServerPlayer player) {
		Visit v = HERE.get(player.getUUID());
		return v == null ? List.of() : List.of(v.mobs);
	}

	/** (For the tests.) What they are at. */
	static String phase(ServerPlayer player) {
		Visit v = HERE.get(player.getUUID());
		return v == null ? "" : v.phase.name();
	}
}
