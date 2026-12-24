package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Snowball fights in the street. {@link WeatherLife} sees children about in the snow at their play and starts one; good-natured
 * grown-ups near by ({@link #good}) and the cold-gifted join in, up to {@link #MOST}, running about and pelting each other with
 * Kitchen's own balls ({@link SnowBridge#toss}: they coat and never hurt).
 * <p>
 * A player gets in by throwing one. Outside combat mode, a child or a good-natured soul who has nothing against you takes it as
 * a game: most throw back, and there's a fight on; the rest laugh it off. Guards, the sour and anyone you've wronged stay wary
 * ({@link Splatted}). Cryokinesis' Snow mode counts as a thrown snowball too, in combat mode or not, and there the rest only
 * grumble. Between people in one fight even a big ball does no harm ({@link #together}), and a big one coming at them they may
 * meet with one of their own, to be fought out in the air (Kitchen's clash) at the pace of their own skill ({@link #pace}).
 * <p>
 * Cost: a fight steps only while it lasts, at most {@link #MOST_FIGHTS} at once. Without Kitchen the balls are a line of snow
 * puffs, as they were.
 */
public final class SnowFights {
	/** How long a fight lasts, how long a player's throw keeps it going, and its longest (ticks). */
	static final int TICKS = 20 * 40, KEPT_GOING = 20 * 20, LONGEST = 20 * 60 * 3;
	static final int MOST_FIGHTS = 2, MOST = 6;
	/** Between one's throws (ticks), about; and between their runs. */
	static final int THROW_EVERY = 36, RUN_EVERY = 45;
	static final double PAIR = 9.0, ROOM = 6.0, LOST = 18.0, REACH = 13.0, DARE = 8.0;
	/** Nobody is in another fight for this long after one (ticks); and how long before one is won over by a throw again. */
	static final long GAP = 20L * 180, WON_OVER = 20L * 180;
	/** One throw in this many goes wide. */
	static final int WIDE = 4;
	/** How often one makes up their mind whether to meet the big balls coming at them (ticks), and rests after one. */
	static final int MIND = 40, MET = 80;
	static final String KEY = WeatherLife.KEY + "snow.";

	private static final class Fight {
		final ServerLevel level;
		final List<Villager> folk = new ArrayList<>();
		final Set<UUID> players = new LinkedHashSet<>();
		final Map<UUID, Long> next = new HashMap<>(), met = new HashMap<>();
		final long ends;
		Vec3 middle;
		long until;

		Fight(ServerLevel level, Vec3 middle, long now) {
			this.level = level;
			this.middle = middle;
			this.until = now + TICKS;
			this.ends = now + LONGEST;
		}
	}

	/** Without Kitchen, a snowball in the air: from where to whom, when thrown, and how long it flies. */
	private record Flight(Vec3 from, LivingEntity to, long thrown, int ticks, @Nullable Villager by) {
	}

	private static final List<Fight> FIGHTS = new ArrayList<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();
	/** The cold-gifted, so their gift isn't asked for every tick. */
	private static final Map<Villager, Boolean> COLD = new WeakHashMap<>();

	private SnowFights() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SnowFights::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FIGHTS.clear();
			FLIGHTS.clear();
			COLD.clear();
		});
	}

	// ---- who ----------------------------------------------------------------------------------------------------------

	/** Whether {@code v} takes a snowball as a game: children, and the cheerful and the kind among the grown, no guard. */
	static boolean good(Villager v) {
		if (v.isBaby()) {
			return true;
		}
		Temperaments.Temperament t = Temperaments.of(v);
		return !StreetFolk.guard(v) && (t == Temperaments.Temperament.CHEERFUL || t == Temperaments.Temperament.KINDHEARTED);
	}

	/** Whether {@code v} is gifted with cold: they throw in Snow mode, and well. */
	static boolean coldGifted(Villager v) {
		return COLD.computeIfAbsent(v, x -> "cryo".equals(PowersCompat.gift(x)));
	}

	/** {@code player} has wronged {@code v}, or has them on edge just now: no games. */
	static boolean sore(Villager v, ServerPlayer player) {
		return Hails.foe(v, player) || Bearings.cold(v, player) || Recollections.leaning(v, player) <= Recollections.COLD || Hails.tension(v, player) >= Hails.SQUARE;
	}

	static boolean fighting(Villager v) {
		return of(v) != null;
	}

	private static @Nullable Fight of(Villager v) {
		for (Fight f : FIGHTS) {
			if (f.folk.contains(v)) {
				return f;
			}
		}
		return null;
	}

	private static boolean in(Fight f, LivingEntity who) {
		return who instanceof ServerPlayer ? f.players.contains(who.getUUID()) : who instanceof Villager v && f.folk.contains(v);
	}

	/** (Kitchen asks) Whether {@code by} and {@code target} are in one snowball fight: a big ball does no harm between them. */
	static boolean together(LivingEntity by, LivingEntity target) {
		for (Fight f : FIGHTS) {
			if (in(f, by) && in(f, target)) {
				return true;
			}
		}
		return MidwinterGames.together(by, target);
	}

	/** How good an arm and eye {@code v} has, 0 to 1: always the same for one person, less for a child, and all of it for the cold-gifted. */
	static float skill(Villager v) {
		if (coldGifted(v)) {
			return 1.0F;
		}
		float own = Math.floorMod(v.getUUID().hashCode(), 101) / 100.0F;
		return v.isBaby() ? own * 0.5F : 0.2F + own * 0.7F;
	}

	/** (Kitchen asks) How {@code body} answers in a clash: the fewest and the most ticks between presses, and the share it gets wrong. */
	static float @Nullable [] pace(LivingEntity body) {
		if (!(body instanceof Villager v)) {
			return null;
		}
		float skill = skill(v);
		int least = Math.round(14.0F - 8.0F * skill);
		return new float[] {least, least + 5, 0.32F - 0.26F * skill};
	}

	// ---- starting -----------------------------------------------------------------------------------------------------

	/** Two of {@code children}, near each other and due a game, start pelting each other; whether they did. */
	static boolean start(ServerLevel level, List<Villager> children, long now) {
		if (FIGHTS.size() >= MOST_FIGHTS) {
			return false;
		}
		for (int i = 0; i < children.size(); i++) {
			Villager a = children.get(i);
			if (fighting(a) || StreetFolk.held(a) || StreetFolk.waiting("snow", a.getUUID(), null, now)) {
				continue;
			}
			for (int j = i + 1; j < children.size(); j++) {
				Villager b = children.get(j);
				if (fighting(b) || StreetFolk.held(b) || a.distanceTo(b) > PAIR || StreetFolk.waiting("snow", b.getUUID(), null, now)) {
					continue;
				}
				Fight f = new Fight(level, a.position().add(b.position()).scale(0.5), now);
				FIGHTS.add(f);
				join(f, a, now);
				join(f, b, now);
				Chats.say(level, a, StreetFolk.line(KEY + "start", a), Chats.colour(level.getRandom()), Chats.Emote.POINT);
				return true;
			}
		}
		return false;
	}

	private static void join(Fight f, Villager v, long now) {
		StreetFolk.due("snow", v.getUUID(), null, now, GAP);
		f.folk.add(v);
		f.next.put(v.getUUID(), now + 15 + v.getRandom().nextInt(25));
		StreetFolk.hold(v, LONGEST + 40);
		StreetFolk.stop(v);
	}

	/**
	 * {@code player}'s snowball hit {@code v}: true if {@code v} takes it as a game (and most throw back: there's a fight on),
	 * false if they mind. {@code power}: it was Snow mode's, which works in combat mode only, so that isn't held against them.
	 */
	static boolean pelted(ServerPlayer player, Villager v, boolean power) {
		if (MidwinterGames.pelted(player, v)) {
			return true;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Fight f = of(v);
		if (f == null && (!good(v) && !coldGifted(v) || StreetFolk.guard(v)) || sore(v, player) || !power && PowersCompat.fightingStance(player)
			|| v.isSleeping() || Downed.isDowned(v) || Captives.bound(v)) {
			return false;
		}
		if (f != null) {
			f.players.add(player.getUUID());
			f.until = Math.min(f.ends, Math.max(f.until, now + KEPT_GOING));
			f.next.merge(v.getUUID(), now + 8, Math::min);
			if (v.getRandom().nextInt(2) == 0) {
				Chats.emote(level, v, Chats.Emote.LAUGH);
			}
			welcome(level, f, v, player, now);
			return true;
		}
		if (!StreetFolk.due("snow_pelt", v.getUUID(), player.getUUID(), now, 25)) {
			return true;
		}
		Chats.emote(level, v, Chats.Emote.LAUGH);
		boolean back = FIGHTS.size() < MOST_FIGHTS && StreetFolk.free(v, player) && v.getRandom().nextInt(4) < (v.isBaby() || coldGifted(v) ? 3 : 2);
		if (!back) {
			if (v.getRandom().nextInt(2) == 0 && StreetFolk.due("snow_said", v.getUUID(), player.getUUID(), now, 20L * 8)) {
				StreetFolk.tell(level, v, player, KEY + "hit", Speech.WHITE);
			}
			return true;
		}
		f = new Fight(level, v.position().add(player.position()).scale(0.5), now);
		FIGHTS.add(f);
		join(f, v, now);
		f.next.put(v.getUUID(), now + 12);
		f.players.add(player.getUUID());
		welcome(level, f, v, player, now);
		return true;
	}

	/** The first throw of {@code player}'s at a fight: they're one of them, and liked for it. */
	private static void welcome(ServerLevel level, Fight f, Villager v, ServerPlayer player, long now) {
		if (!StreetFolk.due("snow_joined", player.getUUID(), null, now, WON_OVER)) {
			return;
		}
		StreetFolk.tell(level, v, player, KEY + "joined", Speech.WHITE, Recollections.nameTo(player, v));
		for (Villager each : f.folk) {
			McaCompat.hearts(each, player, 1);
			Opinions.laughed(each, player);
		}
	}

	// ---- the fight ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (FIGHTS.isEmpty() && FLIGHTS.isEmpty()) {
			return;
		}
		for (Iterator<Fight> it = FIGHTS.iterator(); it.hasNext();) {
			Fight f = it.next();
			if (step(f, f.level.getGameTime())) {
				f.folk.forEach(StreetFolk::release);
				it.remove();
			}
		}
		if (!FLIGHTS.isEmpty()) {
			flights();
		}
	}

	/** One tick of {@code f}; true once it's over. */
	private static boolean step(Fight f, long now) {
		ServerLevel level = f.level;
		f.folk.removeIf(v -> {
			boolean gone = v.level() != level || !StreetFolk.aware(v, null) || v.position().distanceTo(f.middle) > LOST;
			if (gone) {
				StreetFolk.release(v);
			}
			return gone;
		});
		List<ServerPlayer> players = new ArrayList<>();
		for (Iterator<UUID> it = f.players.iterator(); it.hasNext();) {
			ServerPlayer p = level.getServer().getPlayerList().getPlayer(it.next());
			if (p == null || p.level() != level || !p.isAlive() || p.isSpectator() || p.position().distanceTo(f.middle) > LOST + 4.0) {
				it.remove();
			} else {
				players.add(p);
			}
		}
		if (now >= f.until || f.folk.isEmpty() || f.folk.size() + players.size() < 2) {
			return true;
		}
		if (now % 20L == 0L) {
			gather(f, players, now);
		}
		if (!players.isEmpty() && now % 2L == 0L) {
			meet(f, players, now);
		}
		if (!SnowBridge.present()) {
			catchVanilla(f);
		}
		for (Villager v : List.copyOf(f.folk)) {
			if (SnowBridge.frozen(v)) {
				continue;
			}
			if (now >= f.next.getOrDefault(v.getUUID(), 0L)) {
				f.next.put(v.getUUID(), now + (coldGifted(v) ? THROW_EVERY / 2 : THROW_EVERY - 12 + v.getRandom().nextInt(24)));
				turn(f, v, players, now);
			} else if ((now + v.getId()) % RUN_EVERY == 0L) {
				run(level, v, f.middle, ROOM);
			}
		}
		return false;
	}

	/** The middle moves with them, and one more who's near and of a mind to joins in. */
	private static void gather(Fight f, List<ServerPlayer> players, long now) {
		Vec3 sum = Vec3.ZERO;
		for (Villager v : f.folk) {
			sum = sum.add(v.position());
		}
		for (ServerPlayer p : players) {
			sum = sum.add(p.position());
		}
		f.middle = f.middle.lerp(sum.scale(1.0 / (f.folk.size() + players.size())), 0.3);
		if (f.folk.size() >= MOST) {
			return;
		}
		for (Villager v : StreetFolk.near(f.level, f.middle, PAIR, null, v -> !fighting(v) && (good(v) || coldGifted(v)) && !StreetFolk.guard(v))) {
			if (StreetFolk.free(v, null) && !StreetFolk.waiting("snow", v.getUUID(), null, now) && players.stream().noneMatch(p -> sore(v, p))
				&& v.getRandom().nextInt(v.isBaby() ? 2 : 6) == 0) {
				join(f, v, now);
				if (!v.isBaby()) {
					Chats.say(f.level, v, StreetFolk.line(KEY + "start", v), Chats.colour(f.level.getRandom()), Chats.Emote.LAUGH);
				}
				return;
			}
		}
	}

	/** A big ball a player in it throws at one of them may be met in the air. */
	private static void meet(Fight f, List<ServerPlayer> players, long now) {
		for (Villager v : f.folk) {
			if (now < f.met.getOrDefault(v.getUUID(), 0L) || !minded(v, now)) {
				continue;
			}
			for (ServerPlayer p : players) {
				if (v.distanceTo(p) < 20.0F && SnowBridge.meetBall(v, p, 12.0)) {
					f.met.put(v.getUUID(), now + MET);
					face(v, p.getEyePosition());
					v.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					break;
				}
			}
		}
	}

	/** Whether {@code v} is up to meeting big balls just now: the better they are, the oftener. */
	static boolean minded(Villager v, long now) {
		return Math.floorMod(v.getUUID().hashCode() * 31L + now / MIND * 7919L, 100L) < 25 + 70 * skill(v);
	}

	private static void turn(Fight f, Villager from, List<ServerPlayer> players, long now) {
		ServerLevel level = f.level;
		RandomSource random = level.getRandom();
		List<LivingEntity> others = new ArrayList<>(f.folk);
		others.remove(from);
		LivingEntity to = null;
		if (!players.isEmpty() && (others.isEmpty() || random.nextInt(3) != 0)) {
			to = players.get(random.nextInt(players.size()));
		} else if (players.isEmpty() && random.nextInt(6) == 0 && level.getNearestPlayer(from, DARE) instanceof ServerPlayer by && !by.isSpectator()
			&& !sore(from, by) && !PowersCompat.fightingStance(by) && StreetFolk.due("snow_dare", by.getUUID(), null, now, 20L * 20)) {
			// (a dare: one at somebody who's standing near and isn't one to mind)
			to = by;
			StreetFolk.tell(level, from, by, KEY + "dare", Speech.WHITE, Recollections.nameTo(by, from));
		} else if (!others.isEmpty()) {
			to = others.get(random.nextInt(others.size()));
		}
		if (to == null) {
			return;
		}
		if (from.distanceTo(to) > REACH || !from.hasLineOfSight(to)) {
			StreetFolk.walk(from, to.blockPosition(), 0.7F, 4);
			return;
		}
		toss(level, from, to, now);
	}

	/** {@code from} throws one at {@code to}: now and then wide, less often the better their arm. */
	static void toss(ServerLevel level, Villager from, LivingEntity to, long now) {
		RandomSource random = level.getRandom();
		StreetFolk.stop(from);
		face(from, to.getEyePosition());
		StreetFolk.face(from, to, 30);
		from.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		if (!SnowBridge.present()) {
			level.playSound(null, from.getX(), from.getY(), from.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.5F, 1.2F);
			Vec3 start = from.getEyePosition();
			FLIGHTS.add(new Flight(start, to, now, Math.max(4, (int)(start.distanceTo(to.getEyePosition()) / 1.1)), from));
			return;
		}
		// (at the chest, a little ahead of one who's running; a good arm goes for the face)
		double far = from.distanceTo(to);
		Vec3 at = to.position().add(0.0, to.getBbHeight() * (random.nextFloat() < skill(from) * 0.35F ? 0.88 : 0.6), 0.0)
			.add(to.position().subtract(to.oldPosition()).multiply(1.0, 0.0, 1.0).scale(Math.min(12.0, far / 0.9)));
		if (random.nextFloat() < 0.4F - 0.3F * skill(from)) {
			at = at.add((random.nextDouble() - 0.5) * 2.4, 0.7, (random.nextDouble() - 0.5) * 2.4);
		}
		SnowBridge.toss(from, at, 0.32F + random.nextFloat() * 0.14F);
	}

	private static void face(Villager v, Vec3 at) {
		v.lookAt(EntityAnchorArgument.Anchor.EYES, at);
		v.setYBodyRot(v.getYRot());
	}

	/** Off to somewhere else within {@code room} of {@code middle}, at a run. */
	static void run(ServerLevel level, Villager v, Vec3 middle, double room) {
		RandomSource random = level.getRandom();
		BlockPos at = BlockPos.containing(middle.x + (random.nextDouble() - 0.5) * 2.0 * room, middle.y, middle.z + (random.nextDouble() - 0.5) * 2.0 * room);
		if (Loaded.made(level, at)) {
			BlockPos to = Construction.standable(level, at, 2);
			if (Math.abs(to.getY() - v.getBlockY()) <= 3) {
				StreetFolk.walk(v, to, 0.7F, 0);
			}
		}
	}

	/** (Kitchen tells) A tossed ball of {@code by}'s went to pieces on {@code hit}, or on nobody. */
	static void landed(LivingEntity by, @Nullable LivingEntity hit) {
		if (!(by instanceof Villager from) || !(from.level() instanceof ServerLevel level)) {
			return;
		}
		told(level, from, hit);
	}

	private static void told(ServerLevel level, Villager from, @Nullable LivingEntity hit) {
		RandomSource random = level.getRandom();
		if (hit instanceof Villager v) {
			boolean game = fighting(v) || MidwinterGames.playing(v);
			if (!game && !good(v)) {
				// (somebody passing, who doesn't see the joke)
				Chats.emote(level, v, Chats.Emote.SHAKE);
				return;
			}
			Chats.emote(level, v, random.nextBoolean() ? Chats.Emote.LAUGH : Chats.Emote.GASP);
			if (random.nextInt(6) == 0) {
				Chats.say(level, v, StreetFolk.line(KEY + "hit", v), Chats.colour(random), null);
			}
		} else if (hit == null && random.nextInt(6) == 0) {
			Chats.say(level, from, StreetFolk.line(KEY + "miss", from), Chats.colour(random), Chats.Emote.RUB_HEAD);
		}
	}

	// ---- without Kitchen ----------------------------------------------------------------------------------------------

	/** A player's own snowball coming in at them bursts short, harmless, and they're in the game. */
	private static void catchVanilla(Fight f) {
		for (Villager v : List.copyOf(f.folk)) {
			for (Snowball ball : f.level.getEntitiesOfClass(Snowball.class, v.getBoundingBox().inflate(2.5), s -> s.isAlive() && s.getOwner() instanceof ServerPlayer)) {
				ServerPlayer thrower = (ServerPlayer)ball.getOwner();
				if (pelted(thrower, v, false)) {
					burst(f.level, v.getEyePosition());
					ball.discard();
				}
			}
		}
	}

	/** Each snowball in the air is a few puffs of snow along its arc, then a burst where it lands (most hit, some go wide). */
	private static void flights() {
		for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext();) {
			Flight f = it.next();
			if (!f.to.isAlive() || !(f.to.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			float t = (level.getGameTime() - f.thrown) / (float)f.ticks;
			Vec3 end = f.to.getEyePosition().add(0.0, -0.3, 0.0);
			if (t >= 1.0F) {
				it.remove();
				boolean wide = level.getRandom().nextInt(WIDE) == 0;
				burst(level, wide ? end.add(level.getRandom().nextDouble() - 0.5, 0.6, level.getRandom().nextDouble() - 0.5) : end);
				if (f.by != null) {
					told(level, f.by, wide ? null : f.to);
				}
				continue;
			}
			Vec3 at = f.from.lerp(end, t).add(0.0, Math.sin(t * Math.PI) * 0.6, 0.0);
			level.sendParticles(ParticleTypes.ITEM_SNOWBALL, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
	}

	private static void burst(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.ITEM_SNOWBALL, at.x, at.y, at.z, 8, 0.15, 0.15, 0.15, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SNOW_BREAK, SoundSource.NEUTRAL, 0.5F, 1.3F);
	}

	/** (Tests) How many are in {@code v}'s fight, players with them; 0 for none. */
	static int size(Villager v) {
		Fight f = of(v);
		return f == null ? 0 : f.folk.size() + f.players.size();
	}
}
