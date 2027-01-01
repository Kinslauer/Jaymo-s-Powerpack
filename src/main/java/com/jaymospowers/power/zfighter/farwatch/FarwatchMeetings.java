package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.incursion.Blows;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.jaymospowers.power.zfighter.incursion.Upfall;
import com.jaymospowers.wreaths.WreathKeepers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where the {@link Farwatch} turn up (Andy's picks).
 * <ul>
 * <li><b>Out flying.</b> About one flight in twenty into deep space, one of them falls in beside you for a minute or so.</li>
 * <li><b>At a falling world.</b> Half the time, one to three of them are there from when it closes in: off its face in deep
 * space, hitting it, or, once you've come down on it, beside you in the streets. Some of them do more than hit it: Dunna, Halla
 * and Sissel each slow it, Oskar winds it back once, and Ondric can stop it dead, which he has the strength for twice more.</li>
 * <li><b>Holding a street down.</b> On the last day of a fall on our own world, Dunna may stand in a town with someone, and
 * everything round them keeps its weight ({@link #steadies}).</li>
 * </ul>
 * Whoever dies there is dead, and some of them die whether you see it or not.
 */
public final class FarwatchMeetings {
	// ---- tuning ----
	/** A flight has one of them in it this often, this long after you set out (ticks, least and spread), for this long. */
	private static final float A_FLIGHT = 1.0F / 20.0F;
	private static final int SETS_OUT = 200, SPREAD = 500, STAYS = 1500, LEAVES = 60;
	/** They hold this far off your side (blocks), and come in from this far. */
	private static final double BESIDE = 5.0, FROM = 40.0;
	/** They're at a falling world this often, and this many at most. */
	private static final float AT_A_FALL = 0.5F;
	private static final int MOST = 3;
	/** Out in space they're seen from this far off its face, this far off it themselves. */
	private static final double SEEN = 420.0, OFF = 18.0, HAILS = 14.0;
	private static final int STRIKES_EVERY = 40;
	/** What each of their strikes does ({@link Blows}). */
	private static final float STRIKE = 2.0F;
	/** How each of those who can slows it, how near it is when Oskar winds it back and how far (shares of its way), when Ondric
	 * stops it and for how long (ticks), and how often he can before it kills him. */
	private static final double SLOWS = 0.85, OSKAR_AT = 0.75, OSKAR_BACK = 0.2, ONDRIC_AT = 0.9;
	private static final int ONDRIC_HOLDS = 12000, ONDRIC_CAN = 2;
	/** What each of them there adds to the empowered's chance of stopping it by themselves. */
	private static final float EACH = 0.12F;
	/** Whether each who was there dies of it: if it's lost, or won with no help from any player. */
	private static final float DIES_LOST = 0.3F, DIES_ALONE = 0.1F;
	/** On the ground: how far they look for a foe, how near they keep to you, and past where they catch you up at once. */
	private static final double LOOKS = 28.0, KEEPS = 9.0, LOST = 48.0;

	/** How often Dunna comes for the last day, if they weren't there already; how far they keep things down round them, how near
	 * somebody has to stay, and how often a town is looked for (blocks; ticks). */
	private static final float DUNNA_COMES = 1.0F / 3.0F;
	private static final double STEADIES = 24.0, STANDS = 72.0;
	private static final int TOWN_EVERY = 100;

	/** Those at a falling world, how much longer Ondric is holding it (ticks), and which it is (the world it's falling on). With two falling they're at the one or the other. */
	record Fall(List<String> there, int held, boolean wound, int world) {
		static final Codec<Fall> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.listOf().optionalFieldOf("there", List.of()).forGetter(Fall::there),
			Codec.INT.optionalFieldOf("held", 0).forGetter(Fall::held),
			Codec.BOOL.optionalFieldOf("wound", false).forGetter(Fall::wound),
			// (an older save's are at the only one there was)
			Codec.INT.optionalFieldOf("world", Incursion.NONE).forGetter(Fall::world)).apply(i, Fall::new));

		boolean has(Farwatch.Who who) {
			return this.there.contains(who.key());
		}
	}

	public static final AttachmentType<Fall> FALL = AttachmentRegistry.create(JaymosPowers.id("farwatch_at_fall"), b -> b.persistent(Fall.CODEC));

	/** One of them flying with {@code player}. */
	private record Beside(UUID player, Farwatch.Who who, int until, int side) {
	}

	private static final Set<UUID> OUT = new HashSet<>();
	private static final Map<UUID, Integer> DUE = new HashMap<>();
	private static final List<Beside> BESIDES = new ArrayList<>();
	private static final List<Entity> STALE = new ArrayList<>();
	/** Who has been hailed at this fall already ("player|who"). */
	private static final Set<String> HAILED = new HashSet<>();

	private FarwatchMeetings() {
	}

	static void forget() {
		OUT.clear();
		DUE.clear();
		BESIDES.clear();
		STALE.clear();
		HAILED.clear();
		FarwatchJoining.forget();
		FarwatchRecovers.forget();
		FarwatchTrial.forget();
		FarwatchStation.forget();
		ShoreWatch.forget();
	}

	static void stale(Entity entity) {
		STALE.add(entity);
	}

	static void tick(MinecraftServer server) {
		List.copyOf(STALE).forEach(Entity::discard);
		STALE.clear();
		int now = server.getTickCount();
		if (now % 20 == 0) {
			flights(server, now);
		}
		besides(server, now);
		FarwatchJoining.tick(server);
		FarwatchRecovers.tick(server);
		FarwatchTrial.tick(server);
		FarwatchStation.tick(server);
		ShoreWatch.tick(server);
		StarIronToken.tick(server);
		if (now % 5 == 0) {
			fall(server, now);
		}
	}

	// ---------------------------------------------------------------- out flying

	private static void flights(MinecraftServer server, int now) {
		ServerLevel space = server.getLevel(SpaceFlight.DEEP_SPACE);
		if (space == null) {
			return;
		}
		OUT.removeIf(id -> !(server.getPlayerList().getPlayer(id) instanceof ServerPlayer p) || p.level() != space);
		DUE.keySet().retainAll(OUT);
		RandomSource random = space.getRandom();
		for (ServerPlayer player : List.copyOf(space.players())) {
			if (player.isSpectator()) {
				continue;
			}
			if (OUT.add(player.getUUID()) && random.nextFloat() < A_FLIGHT) {
				DUE.put(player.getUUID(), now + SETS_OUT + random.nextInt(SPREAD));
			}
			Integer due = DUE.get(player.getUUID());
			if (due != null && now >= due) {
				DUE.remove(player.getUUID());
				if (!Incursion.falling(server)) {
					join(player, null);
				}
			}
		}
	}

	/** One of them ({@code who}, or anyone) falls in beside {@code player}, out in deep space. False if nobody can. */
	public static boolean join(ServerPlayer player, Farwatch.@Nullable Who who) {
		ServerLevel level = player.level();
		MinecraftServer server = level.getServer();
		List<Farwatch.Who> free = Farwatch.free(server);
		if ((who != null ? !free.contains(who) : free.isEmpty()) || com.jaymospowers.power.zfighter.wroth.WrothHunted.shunned(player)) {
			return false;
		}
		Farwatch.Who comes = who != null ? who : free.get(level.getRandom().nextInt(free.size()));
		int side = level.getRandom().nextBoolean() ? 1 : -1;
		Vec3 look = player.getLookAngle(), from = player.position().add(look.scale(-FROM)).add(0.0, 8.0, 0.0);
		PathfinderMob mob = Farwatch.come(level, comes, from, player.getYRot());
		if (mob == null) {
			return false;
		}
		mob.setNoGravity(true);
		BESIDES.add(new Beside(player.getUUID(), comes, server.getTickCount() + STAYS, side));
		return true;
	}

	private static void besides(MinecraftServer server, int now) {
		for (Beside b : List.copyOf(BESIDES)) {
			PathfinderMob mob = Farwatch.ABOUT.get(b.who());
			ServerPlayer player = server.getPlayerList().getPlayer(b.player());
			if (mob == null || mob.isRemoved()) {
				BESIDES.remove(b);
				continue;
			}
			boolean here = player != null && player.isAlive() && player.level() == mob.level();
			if (!here || now > b.until()) {
				// off into the dark
				Vec3 way = here ? player.getLookAngle().add(0.0, 0.6, 0.0).normalize() : new Vec3(0.0, 1.0, 0.0);
				fly(mob, way.scale(2.4));
				if (now > b.until() + LEAVES || !here) {
					BESIDES.remove(b);
					mob.discard();
				}
				continue;
			}
			Vec3 look = new Vec3(player.getLookAngle().x, 0.0, player.getLookAngle().z), right = look.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : look.normalize().cross(new Vec3(0.0, 1.0, 0.0));
			Vec3 to = player.position().add(right.scale(BESIDE * b.side())).subtract(mob.position());
			fly(mob, to.scale(0.12).add(player.getDeltaMovement().scale(0.6)));
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (to.length() < 3.0 && mob.addTag("jaymospowers_farwatch_hailed")) {
				FarwatchTalk.hail(mob, b.who());
				Farwatch.meet(player, b.who());
			}
		}
	}

	/** {@code mob} through the dark at {@code motion} a tick, a little light behind them. */
	private static void fly(PathfinderMob mob, Vec3 motion) {
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setPos(mob.position().add(motion));
		if (motion.length() > 0.5 && mob.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.END_ROD, true, false, mob.getX(), mob.getY() + 1.0, mob.getZ(), 1, 0.1, 0.1, 0.1, 0.0);
		}
	}

	// ---------------------------------------------------------------- at a falling world

	private static Fall at(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(FALL, new Fall(List.of(), 0, false, Incursion.NONE));
	}

	/** The same, as it is for the one falling on {@code world}: nobody, if it's the other they're at. */
	private static Fall at(MinecraftServer server, int world) {
		Fall fall = at(server);
		return fall.world() == world || fall.world() == Incursion.NONE ? fall : new Fall(List.of(), 0, false, world);
	}

	/** Whether any of them has come for the one falling on {@code world}. */
	public static boolean came(MinecraftServer server, int world) {
		return !at(server, world).there().isEmpty();
	}

	/** Whether they're at another than the one falling on {@code world}. */
	private static boolean elsewhere(MinecraftServer server, int world) {
		Fall fall = at(server);
		return fall.world() != world && fall.world() != Incursion.NONE && (!fall.there().isEmpty() || fall.held() > 0);
	}

	/** The one falling on {@code world} is closing in: whether any of them have come. */
	public static void closing(MinecraftServer server, int world) {
		RandomSource random = server.overworld().getRandom();
		if (elsewhere(server, world) || random.nextFloat() >= AT_A_FALL) {
			return;
		}
		FarwatchStation.empty();
		Set<String> there = new HashSet<>();
		List<Farwatch.Who> free = Farwatch.free(server);
		int many = 1 + random.nextInt(MOST);
		for (int i = 0; i < 24 && there.size() < many && !free.isEmpty(); i++) {
			Farwatch.Who one = free.get(random.nextInt(free.size()));
			if (PassTheBread.together(server, one, there)) {
				there.add(one.key());
			}
		}
		come(server, world, List.copyOf(there));
	}

	/** Those of them called {@code there} are at the one falling on {@code world} (operators' {@code /farwatch fall} too). */
	static void come(MinecraftServer server, int world, List<String> there) {
		server.overworld().setAttached(FALL, new Fall(there, 0, false, world));
		HAILED.clear();
	}

	/** The last day of the one falling on {@code world} begins: Dunna may come, for all that they hate an open sky. */
	public static void lastDay(MinecraftServer server, int world) {
		Fall fall = at(server, world);
		if (world != SpaceFlight.HOME || elsewhere(server, world) || fall.has(Farwatch.Who.DUNNA) || !Farwatch.free(server).contains(Farwatch.Who.DUNNA)
			|| server.overworld().getRandom().nextFloat() >= DUNNA_COMES) {
			return;
		}
		List<String> there = new ArrayList<>(fall.there());
		there.add(Farwatch.Who.DUNNA.key());
		server.overworld().setAttached(FALL, new Fall(List.copyOf(there), fall.held(), fall.wound(), world));
	}

	/** Whether Dunna is near enough to {@code at} to keep everything there on the ground. */
	public static boolean steadies(ServerLevel level, Vec3 at) {
		PathfinderMob dunna = Farwatch.ABOUT.get(Farwatch.Who.DUNNA);
		return dunna != null && dunna.isAlive() && dunna.level() == level && dunna.distanceToSqr(at) < STEADIES * STEADIES;
	}

	/** Dunna in a town of ours with somebody, the last day of a fall. False when they've no call to be there. */
	private static boolean stand(ServerLevel home, Incursion.State state, @Nullable PathfinderMob mob, int now) {
		if (state.target() != SpaceFlight.HOME || state.near() < Upfall.Stage.FOLK.from()) {
			return false;
		}
		if (mob != null && mob.level() == home) {
			if (now % 20 == 0) {
				home.sendParticles(MagicFx.wisp(0x8A6CFF, 1.3F), true, false, mob.getX(), mob.getY() + 0.2, mob.getZ(), 16, STEADIES * 0.3, 0.1, STEADIES * 0.3, 0.0);
			}
			return home.players().stream().anyMatch(p -> p.isAlive() && p.distanceTo(mob) < STANDS);
		}
		if (now % TOWN_EVERY == 0) {
			for (ServerPlayer player : home.players()) {
				if (player.isAlive() && !player.isSpectator() && player.onGround() && Upfall.reaches(home, player.getY())
					&& ZFighterKingdoms.protectedLand(home, player.blockPosition(), 0.0)) {
					street(home, player, Farwatch.Who.DUNNA, null, now);
					return true;
				}
			}
		}
		return false;
	}

	/** How fast the one on {@code world} falls with them there (1 its own pace, 0 held), over the next {@code ticks}. */
	public static double pace(MinecraftServer server, int world, float near, int ticks) {
		Fall fall = at(server, world);
		if (fall.held() > 0) {
			int left = fall.held() - ticks;
			server.overworld().setAttached(FALL, new Fall(fall.there(), Math.max(0, left), fall.wound(), world));
			if (left <= 0 && Farwatch.roll(server).spent().getOrDefault(Farwatch.Who.ONDRIC.key(), 0) >= ONDRIC_CAN) {
				// the end of the rope
				PathfinderMob ondric = Farwatch.ABOUT.get(Farwatch.Who.ONDRIC);
				if (ondric != null && ondric.level() instanceof ServerLevel level) {
					ondric.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
				}
				Farwatch.died(server, Farwatch.Who.ONDRIC);
			}
			return 0.0;
		}
		if (near >= ONDRIC_AT && fall.has(Farwatch.Who.ONDRIC) && !Farwatch.roll(server).gone(Farwatch.Who.ONDRIC)
			&& Farwatch.roll(server).holder(Farwatch.Who.ONDRIC) == 0) {
			Farwatch.set(server, Farwatch.roll(server).spend(Farwatch.Who.ONDRIC));
			List<String> left = new ArrayList<>(fall.there());
			left.remove(Farwatch.Who.ONDRIC.key());
			server.overworld().setAttached(FALL, new Fall(List.copyOf(left), ONDRIC_HOLDS, fall.wound(), world));
			return 0.0;
		}
		double pace = 1.0;
		for (Farwatch.Who who : new Farwatch.Who[] {Farwatch.Who.DUNNA, Farwatch.Who.HALLA, Farwatch.Who.SISSEL}) {
			pace *= fall.has(who) ? SLOWS : 1.0;
		}
		return pace;
	}

	/** How far Oskar winds it back now (a share of its whole way), the once he does. */
	public static double woundBack(MinecraftServer server, int world, float near) {
		Fall fall = at(server, world);
		if (near < OSKAR_AT || fall.wound() || !fall.has(Farwatch.Who.OSKAR) || Farwatch.roll(server).holder(Farwatch.Who.OSKAR) != 0) {
			return 0.0;
		}
		server.overworld().setAttached(FALL, new Fall(fall.there(), fall.held(), true, world));
		return OSKAR_BACK;
	}

	/** What they add to the chance of its being stopped with nobody's help. */
	public static float chance(MinecraftServer server, int world) {
		return EACH * at(server, world).there().size();
	}

	/** The one that was falling on {@code world} is over, lost or won, with help from a player or not. */
	public static void over(MinecraftServer server, int world, boolean lost, boolean helped, boolean whole) {
		List<Farwatch.Who> lived = new ArrayList<>();
		RandomSource random = server.overworld().getRandom();
		float dies = lost ? DIES_LOST : helped ? 0.0F : DIES_ALONE;
		for (String key : at(server, world).there()) {
			Farwatch.Who who = Farwatch.Who.byKey(key);
			PathfinderMob mob = who == null ? null : Farwatch.ABOUT.get(who);
			if (mob != null) {
				mob.discard();
			}
			if (who != null && random.nextFloat() < dies) {
				Farwatch.died(server, who);
			}
			if (who != null && !Farwatch.roll(server).gone(who)) {
				lived.add(who);
			}
		}
		if (at(server).world() == world || at(server).world() == Incursion.NONE) {
			server.overworld().removeAttached(FALL);
		}
		FarwatchJoining.over(server, world, lived, lost, whole);
	}

	private static void fall(MinecraftServer server, int now) {
		Fall fall = at(server);
		if (fall.there().isEmpty()) {
			return;
		}
		Incursion.State state = fall.world() == Incursion.NONE ? Incursion.state(server) : Incursion.state(server, fall.world());
		if (!state.on()) {
			// (stopped by an operator)
			over(server, fall.world(), true, true, false);
			return;
		}
		ServerLevel city = Landing.level(server, state), space = server.getLevel(SpaceFlight.DEEP_SPACE);
		Vec3 centre = Incursion.centre(state);
		ServerPlayer landed = city == null ? null : Landing.there(city, state).stream().filter(p -> p.isAlive() && !p.isSpectator()).findFirst().orElse(null);
		boolean seen = landed == null && space != null && centre != null
			&& space.players().stream().anyMatch(p -> p.position().distanceTo(centre) < state.radius() + SEEN);
		int i = 0;
		for (String key : fall.there()) {
			Farwatch.Who who = Farwatch.Who.byKey(key);
			if (who == null || Farwatch.roll(server).gone(who)) {
				continue;
			}
			PathfinderMob mob = Farwatch.ABOUT.get(who);
			if (who == Farwatch.Who.DUNNA && landed == null && !seen && stand(server.overworld(), state, mob, now)) {
				i++;
				continue;
			}
			ServerLevel wanted = landed != null ? city : seen ? space : null;
			if (mob != null && mob.level() != wanted) {
				mob.discard();
				Farwatch.ABOUT.remove(who);
				mob = null;
			}
			if (landed != null) {
				street(city, landed, who, mob, now);
			} else if (seen) {
				face(space, state, centre, who, mob, i, fall.there().size(), now);
			}
			i++;
		}
	}

	/** One of them off its face, hitting it. */
	private static void face(ServerLevel space, Incursion.State state, Vec3 centre, Farwatch.Who who, @Nullable PathfinderMob mob, int index, int many, int now) {
		Vec3 target = SpaceFlight.centre(state.target());
		if (target == null) {
			return;
		}
		// over the pods' heads, a little way round from each other
		Vec3 way = target.subtract(centre).normalize(), side = way.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		double turn = (index - (many - 1) / 2.0) * 0.4;
		Vec3 at = centre.add(way.scale(Math.cos(turn)).add(side.scale(Math.sin(turn))).add(0.0, 0.35, 0.0).normalize().scale(state.radius() + OFF));
		if (mob == null) {
			mob = Farwatch.come(space, who, at, 0.0F);
			if (mob == null) {
				return;
			}
			mob.setNoGravity(true);
		}
		mob.setDeltaMovement(Vec3.ZERO);
		mob.setPos(at);
		mob.getLookControl().setLookAt(centre);
		for (ServerPlayer player : space.players()) {
			if (player.distanceTo(mob) < HAILS && HAILED.add(player.getUUID() + "|" + who.key())) {
				FarwatchTalk.hail(mob, who);
				Farwatch.meet(player, who);
			}
		}
		if (who.fights() && now % STRIKES_EVERY == 0) {
			WreathKeepers.fights(mob);
			Vec3 eye = mob.getEyePosition(), face = centre.add(at.subtract(centre).normalize().scale(state.radius())), step = face.subtract(eye);
			for (int n = 1; n <= 16; n++) {
				Vec3 p = eye.add(step.scale(n / 16.0));
				space.sendParticles(ParticleTypes.END_ROD, true, false, p.x, p.y, p.z, 1, 0.08, 0.08, 0.08, 0.0);
			}
			space.sendParticles(ParticleTypes.EXPLOSION, true, false, face.x, face.y, face.z, 3, 1.5, 1.5, 1.5, 0.0);
			space.playSound(null, at.x, at.y, at.z, SoundEvents.WARDEN_SONIC_BOOM, SoundSource.NEUTRAL, 2.0F, 1.4F);
			Blows.lend(space.getServer(), state.target(), STRIKE);
			if (space.getRandom().nextInt(12) == 0) {
				FarwatchTalk.bark(mob, who);
			}
		}
	}

	/** One of them in the streets with {@code player}. */
	private static void street(ServerLevel city, ServerPlayer player, Farwatch.Who who, @Nullable PathfinderMob mob, int now) {
		if (mob == null || mob.distanceTo(player) > LOST) {
			if (!player.onGround()) {
				return;
			}
			double a = city.getRandom().nextDouble() * Math.PI * 2.0;
			int x = (int)Math.floor(player.getX() + Math.cos(a) * KEEPS), z = (int)Math.floor(player.getZ() + Math.sin(a) * KEEPS);
			Vec3 at = new Vec3(x + 0.5, city.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z + 0.5);
			if (mob != null) {
				mob.teleportTo(at.x, at.y, at.z);
				return;
			}
			mob = Farwatch.come(city, who, at, player.getYRot());
			if (mob == null) {
				return;
			}
			city.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 20, 0.6, 0.1, 0.6, 0.05);
			if (HAILED.add(player.getUUID() + "|" + who.key())) {
				FarwatchTalk.hail(mob, who);
				Farwatch.meet(player, who);
			}
		}
		Mob foe = null;
		if (who.fights()) {
			for (Mob other : city.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(LOOKS), e -> e.isAlive() && Landing.foe(e))) {
				if (foe == null || other.distanceToSqr(mob) < foe.distanceToSqr(mob)) {
					foe = other;
				}
			}
		}
		FarwatchJoining.beside(city, player, who, mob, foe, KEEPS, LOST);
		if (foe != null ? now % 200 == 0 && city.getRandom().nextInt(3) == 0 : who == Farwatch.Who.VESNA && now % 600 == 0) {
			FarwatchTalk.bark(mob, who);
		}
	}
}
