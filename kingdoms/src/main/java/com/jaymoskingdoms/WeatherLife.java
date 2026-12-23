package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The weather is felt (Andy, 2026-12-22: "an extensive addition to NPC actions, talk, behavior"). The routines already send
 * townsfolk indoors from the wet ({@link DayPlans#wet}, {@link SpotLife}), open umbrellas ({@link Parasols}) and give the
 * weather a line of small talk ({@link SmallTalk}); this is what the people still out of doors do about the sky as it
 * changes, where a player is near to see it:
 * <ul>
 * <li><b>First drops</b>: as rain or snow starts, those in the open look up and hold a hand out, and some say what they
 * think of it; the children are glad of snow.</li>
 * <li><b>Thunder</b>: a bolt close by makes the timid and the children start (a child may cry); the brave shrug at
 * it.</li>
 * <li><b>Rain coming</b>: the weather-wise ({@link WeatherWise}) feel it a couple of minutes before it breaks, and tell
 * whoever is beside them.</li>
 * <li><b>After the rain</b>: people step out and look at the sky, and the children jump in the puddles for a while.</li>
 * <li><b>Snowball fights</b>: with snow coming down or lying, children pair off and pelt each other; they'll dare a
 * throw at a player who's about, and one who throws back joins the game (and is liked for it).</li>
 * <li><b>Heat</b>: at midday in the hot lands people wipe their brows, and those with nothing to do sit a while in the
 * nearest shade.</li>
 * <li><b>Cold</b>: out in the snow or a freezing land their breath shows, and they fold their arms and say so.</li>
 * </ul>
 * Cost: each player is looked at every {@link #EVERY} ticks (one box query, nothing at all underground or far from
 * people); a snowball fight ticks only while it lasts, at most {@link #MOST_FIGHTS} at once; a thrown snowball is a line of
 * a few snow puffs, not an entity, so it can hurt nobody and start no brawl. Breath puffs are capped at
 * {@link #BREATHS} a look.
 */
public final class WeatherLife {
	static final String KEY = "weather_life.jaymoskingdoms.";
	static final int EVERY = 40;
	static final double NOTICE = 14.0;
	/** How long after the sky changes people still remark on it (ticks). */
	static final int FRESH = 20 * 20, AFTER = 20 * 60;
	/** One person says something about the weather no more often than this (ticks); one in this many who could, does. */
	static final long SAY_GAP = 20L * 240;
	static final int SAY_ODDS = 3;
	/** Thunder: how near a bolt is felt (blocks), and how many speak of one. */
	static final double BOLT_FELT = 64.0;
	static final int BOLT_SPEAKERS = 3;
	/** Rain is felt coming this long before it breaks (ticks). */
	static final int COMING = 20 * 120;
	/** Puddles: how long a child jumps in them, and between jumps (ticks). */
	static final int PUDDLE_TICKS = 20 * 30, PUDDLE_EVERY = 16;
	/** Snowball fights: how long, between throws, how far apart they may stand, how many fights at once. */
	static final int FIGHT_TICKS = 20 * 40, THROW_EVERY = 30, MOST_FIGHTS = 2;
	static final double FIGHT_PAIR = 9.0, FIGHT_PLAYER = 8.0;
	static final long FIGHT_GAP = 20L * 180;
	/** The heat of the day (time of day), and how long one sits in the shade. */
	static final long NOON_FROM = 5000L, NOON_TO = 8500L;
	static final int SIESTA_TICKS = 20 * 45, MOST_SIESTAS = 3;
	static final long SIESTA_GAP = 20L * 300;
	/** Breath puffs a look, at most. */
	static final int BREATHS = 4;

	/** A child jumping in puddles, till when. */
	private static final Map<Villager, Long> PUDDLERS = new WeakHashMap<>();
	/** One sat in the shade: until when, and whether they've spoken of it. */
	private static final class Siesta {
		final long until;
		boolean sat, spoke;
		final BlockPos shade;

		Siesta(long until, BlockPos shade) {
			this.until = until;
			this.shade = shade;
		}
	}

	private static final Map<Villager, Siesta> SIESTAS = new WeakHashMap<>();

	/** A snowball in the air: from where to whom, when thrown, and how long it flies. */
	private record Flight(Vec3 from, LivingEntity to, long thrown, int ticks, @Nullable Villager by) {
	}

	/** A snowball fight between two children, and a player who has joined in. */
	private static final class Fight {
		final Villager a, b;
		final long until;
		long nextThrow;
		@Nullable ServerPlayer joined;
		boolean thanked;

		Fight(Villager a, Villager b, long now) {
			this.a = a;
			this.b = b;
			this.until = now + FIGHT_TICKS;
			this.nextThrow = now + 20;
		}
	}

	private static final List<Fight> FIGHTS = new ArrayList<>();
	private static final List<Flight> FLIGHTS = new ArrayList<>();
	private static boolean wasRaining, known;
	private static long changedAt = Long.MIN_VALUE / 2;
	private static boolean toldComing;
	/** The day after the last night it thundered ({@link InnerLives}: the storm in their dreams). */
	private static long stormNight = Long.MIN_VALUE;

	private WeatherLife() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WeatherLife::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LightningBolt bolt) {
				thunder(level, bolt.position());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PUDDLERS.clear();
			SIESTAS.clear();
			FIGHTS.clear();
			FLIGHTS.clear();
			known = false;
			toldComing = false;
		});
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		boolean raining = level.isRaining();
		if (!known) {
			known = true;
			wasRaining = raining;
		} else if (raining != wasRaining) {
			wasRaining = raining;
			changedAt = now;
			toldComing = false;
		}
		int tick = server.getTickCount();
		if (tick % 200 == 0 && level.isThundering()) {
			long time = level.getOverworldClockTime();
			if (time % 24000L >= 13000L) {
				stormNight = Math.floorDiv(time, 24000L) + 1;
			}
		}
		for (ServerPlayer player : level.players()) {
			if ((tick + player.getId()) % EVERY == 0 && !player.isSpectator() && player.isAlive()) {
				look(level, player, raining, now);
			}
		}
		if (!FIGHTS.isEmpty()) {
			fights(level, now);
		}
		if (!FLIGHTS.isEmpty()) {
			flights(level, now);
		}
		if (!PUDDLERS.isEmpty() && tick % PUDDLE_EVERY == 0) {
			puddles(level, now);
		}
		if (!SIESTAS.isEmpty() && tick % 10 == 0) {
			siestas(level, now);
		}
	}

	/** Whether it thundered in the night just gone. */
	static boolean stormLastNight(ServerLevel level) {
		return stormNight == Deeds.today(level.getServer());
	}

	private static boolean open(ServerLevel level, Villager v) {
		return level.canSeeSky(v.blockPosition().above());
	}

	private static boolean snowingAt(ServerLevel level, BlockPos at) {
		return level.precipitationAt(at) == Biome.Precipitation.SNOW;
	}

	/** One look at the people round {@code player} under this sky. */
	private static void look(ServerLevel level, ServerPlayer player, boolean raining, long now) {
		if (!level.canSeeSky(player.blockPosition().above()) && player.getY() < level.getSeaLevel() - 8) {
			return;
		}
		List<Villager> near = StreetFolk.near(level, player.position(), NOTICE, player, v -> true);
		if (near.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		long since = now - changedAt;
		long time = level.getOverworldClockTime() % 24000L;
		boolean day = time < 12000L;
		boolean hot = !raining && day && time >= NOON_FROM && time <= NOON_TO && ClimateWear.hot(level, player.blockPosition());
		WeatherData data = level.getWeatherData();
		boolean coming = !raining && !toldComing && data.getClearWeatherTime() <= 0 && data.getRainTime() > 0 && data.getRainTime() <= COMING;
		int breaths = 0, siestas = SIESTAS.size();
		List<Villager> children = null;
		for (Villager v : near) {
			boolean out = open(level, v);
			BlockPos at = v.blockPosition();
			boolean snow = snowingAt(level, at);
			boolean wet = raining && out && level.precipitationAt(at) != Biome.Precipitation.NONE;
			boolean cold = out && (raining && snow || level.getBiome(at).value().coldEnoughToSnow(at, level.getSeaLevel()));
			if (cold && breaths < BREATHS && random.nextInt(2) == 0) {
				// (their breath on the cold air, in front of the face)
				breaths++;
				Vec3 mouth = v.getEyePosition().add(v.getLookAngle().multiply(0.35, 0.0, 0.35)).add(0.0, -0.12, 0.0);
				level.sendParticles(ParticleTypes.WHITE_SMOKE, mouth.x, mouth.y, mouth.z, 1, 0.02, 0.02, 0.02, 0.003);
			}
			if (coming && WeatherWise.is(v) && !v.isBaby() && v.distanceTo(player) <= 6.0 && StreetFolk.free(v, player)) {
				toldComing = true;
				Chats.emote(level, v, Chats.Emote.SKY);
				StreetFolk.tell(level, v, player, KEY + "coming", Speech.WHITE, Recollections.nameTo(player, v));
				continue;
			}
			if (!out || StreetFolk.held(v) || GroundSeats.sitting(v)) {
				continue;
			}
			boolean free = StreetFolk.free(v, player);
			if (wet && since >= 0 && since <= FRESH && StreetFolk.due("sky", v.getUUID(), null, now, FRESH * 2L)) {
				// (the first drops: a look up, a hand out)
				Chats.emote(level, v, Chats.Emote.SKY);
				StreetFolk.face(v, v.blockPosition().above(12), 40);
				if (random.nextInt(SAY_ODDS) == 0 && StreetFolk.due("weather", v.getUUID(), null, now, SAY_GAP)) {
					if (snow && v.isBaby()) {
						Chats.emote(level, v, Chats.Emote.CLAP);
					}
					StreetFolk.aloud(level, v, KEY + (snow ? "snow_starts" : "rain_starts"), StreetFolk.MILD);
				}
				continue;
			}
			if (!raining && since >= 0 && since <= AFTER && level.precipitationAt(at) == Biome.Precipitation.RAIN) {
				if (v.isBaby() && free && !PUDDLERS.containsKey(v) && PUDDLERS.size() < 4 && StreetFolk.due("puddle", v.getUUID(), null, now, AFTER * 2L)) {
					PUDDLERS.put(v, now + PUDDLE_TICKS);
					StreetFolk.hold(v, PUDDLE_TICKS);
					StreetFolk.stop(v);
					StreetFolk.aloud(level, v, KEY + "puddle", StreetFolk.MILD);
					continue;
				}
				if (!v.isBaby() && free && random.nextInt(SAY_ODDS) == 0 && StreetFolk.due("weather", v.getUUID(), null, now, SAY_GAP)) {
					Chats.emote(level, v, Chats.Emote.SKY);
					StreetFolk.aloud(level, v, KEY + "rain_ends", StreetFolk.MILD);
					continue;
				}
			}
			if (!free) {
				continue;
			}
			boolean snowy = snow && raining || level.getBlockState(at).is(Blocks.SNOW) || level.getBlockState(at.below()).is(Blocks.SNOW_BLOCK);
			if (v.isBaby() && snowy && day) {
				if (children == null) {
					children = new ArrayList<>();
				}
				children.add(v);
				continue;
			}
			if (cold && !v.isBaby() && random.nextInt(SAY_ODDS * 2) == 0 && StreetFolk.due("weather", v.getUUID(), null, now, SAY_GAP)) {
				Chats.emote(level, v, Chats.Emote.FOLD);
				StreetFolk.aloud(level, v, KEY + "cold", StreetFolk.MILD);
				continue;
			}
			if (hot && !v.isBaby() && !StreetFolk.guard(v)) {
				if (siestas < MOST_SIESTAS && Routines.free(v, time) && random.nextInt(4) == 0 && StreetFolk.due("siesta", v.getUUID(), null, now, SIESTA_GAP)) {
					BlockPos shade = shade(level, v, random);
					if (shade != null) {
						siestas++;
						SIESTAS.put(v, new Siesta(now + SIESTA_TICKS + 200, shade));
						StreetFolk.hold(v, SIESTA_TICKS + 200);
						StreetFolk.walk(v, shade, 0.5F, 0);
						continue;
					}
				}
				if (random.nextInt(SAY_ODDS * 2) == 0 && StreetFolk.due("weather", v.getUUID(), null, now, SAY_GAP)) {
					// (a hand across the brow)
					Chats.emote(level, v, Chats.Emote.RUB_HEAD);
					StreetFolk.aloud(level, v, KEY + "heat", StreetFolk.MILD);
				}
			}
		}
		if (children != null && children.size() >= 2 && FIGHTS.size() < MOST_FIGHTS) {
			startFight(level, children, now);
		}
	}

	// ---- thunder ------------------------------------------------------------------------------------------------------

	private static void thunder(ServerLevel level, Vec3 bolt) {
		long now = level.getGameTime();
		int spoke = 0;
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || player.position().distanceToSqr(bolt) > BOLT_FELT * BOLT_FELT) {
				continue;
			}
			for (Villager v : StreetFolk.near(level, player.position(), NOTICE, player, x -> true)) {
				Temperaments.Temperament t = Temperaments.of(v);
				boolean starts = v.isBaby() || t == Temperaments.Temperament.TIMID || t == Temperaments.Temperament.GLOOMY || t == Temperaments.Temperament.DEVOUT;
				boolean shrugs = !v.isBaby() && (t == Temperaments.Temperament.BRAVE || t == Temperaments.Temperament.HOTHEADED);
				if (!starts && !shrugs || !StreetFolk.due("bolt", v.getUUID(), null, now, 20L * 30)) {
					continue;
				}
				if (starts) {
					Chats.emote(level, v, v.isBaby() && v.getRandom().nextInt(3) == 0 ? Chats.Emote.CRY : Chats.Emote.GASP);
				}
				if (spoke < BOLT_SPEAKERS && StreetFolk.due("weather", v.getUUID(), null, now, 20L * 60)) {
					spoke++;
					Chats.later(level, v, StreetFolk.line(KEY + (starts ? "thunder" : "thunder.brave"), v), StreetFolk.MILD, 8 + v.getRandom().nextInt(12), null);
				}
			}
		}
	}

	// ---- puddles ------------------------------------------------------------------------------------------------------

	private static void puddles(ServerLevel level, long now) {
		for (Iterator<Map.Entry<Villager, Long>> it = PUDDLERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Long> e = it.next();
			Villager v = e.getKey();
			if (now >= e.getValue() || v.level() != level || !StreetFolk.aware(v, null) || level.isRaining()) {
				StreetFolk.release(v);
				it.remove();
				continue;
			}
			if (v.onGround()) {
				v.getJumpControl().jump();
				level.sendParticles(ParticleTypes.SPLASH, v.getX(), v.getY() + 0.1, v.getZ(), 6, 0.25, 0.02, 0.25, 0.02);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.15F, 1.6F);
				if (v.getRandom().nextInt(6) == 0) {
					Chats.emote(level, v, Chats.Emote.LAUGH);
				}
			}
		}
	}

	// ---- the shade ----------------------------------------------------------------------------------------------------

	/** Somewhere to sit out of the sun within a few blocks of {@code v}: under a tree or an eave, on ground they can stand on. */
	private static @Nullable BlockPos shade(ServerLevel level, Villager v, RandomSource random) {
		BlockPos from = v.blockPosition();
		for (int i = 0; i < 10; i++) {
			BlockPos at = Construction.standable(level, from.offset(random.nextInt(17) - 8, 0, random.nextInt(17) - 8), 2);
			if (at != null && !level.canSeeSky(at.above()) && level.getBlockState(at.above(2)).isAir() && Math.abs(at.getY() - from.getY()) <= 3
				&& level.getFluidState(at).isEmpty()) {
				return at;
			}
		}
		return null;
	}

	private static void siestas(ServerLevel level, long now) {
		for (Iterator<Map.Entry<Villager, Siesta>> it = SIESTAS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Villager, Siesta> e = it.next();
			Villager v = e.getKey();
			Siesta s = e.getValue();
			if (now >= s.until || v.level() != level || !StreetFolk.aware(v, null) || level.isRaining()) {
				if (s.sat) {
					GroundSeats.standUp(v);
				}
				StreetFolk.release(v);
				it.remove();
				continue;
			}
			if (!s.sat) {
				if (v.blockPosition().closerThan(s.shade, 1.6)) {
					StreetFolk.stop(v);
					s.sat = GroundSeats.sitDown(v, null);
					if (!s.sat) {
						StreetFolk.release(v);
						it.remove();
					}
				} else if (now % 40L < 10L) {
					StreetFolk.walk(v, s.shade, 0.5F, 0);
				}
				continue;
			}
			if (!s.spoke) {
				ServerPlayer by = level.getNearestPlayer(v, 3.5) instanceof ServerPlayer p && !p.isSpectator() ? p : null;
				if (by != null && !Hails.foe(v, by)) {
					s.spoke = true;
					StreetFolk.tell(level, v, by, KEY + "shade", Speech.WHITE, Recollections.nameTo(by, v));
				}
			}
		}
	}

	/** ({@link NpcTasks}-style asks) {@code v} is sat out of the sun. */
	static boolean resting(Villager v) {
		Siesta s = SIESTAS.get(v);
		return s != null && s.sat;
	}

	// ---- snowball fights ----------------------------------------------------------------------------------------------

	private static void startFight(ServerLevel level, List<Villager> children, long now) {
		for (int i = 0; i < children.size(); i++) {
			Villager a = children.get(i);
			if (fighting(a) || StreetFolk.waiting("snow", a.getUUID(), null, now)) {
				continue;
			}
			for (int j = i + 1; j < children.size(); j++) {
				Villager b = children.get(j);
				if (fighting(b) || a.distanceTo(b) > FIGHT_PAIR || StreetFolk.waiting("snow", b.getUUID(), null, now)) {
					continue;
				}
				StreetFolk.due("snow", a.getUUID(), null, now, FIGHT_GAP);
				StreetFolk.due("snow", b.getUUID(), null, now, FIGHT_GAP);
				FIGHTS.add(new Fight(a, b, now));
				StreetFolk.hold(a, FIGHT_TICKS);
				StreetFolk.hold(b, FIGHT_TICKS);
				StreetFolk.stop(a);
				StreetFolk.stop(b);
				Chats.say(level, a, StreetFolk.line(KEY + "snow.start", a), Chats.colour(level.getRandom()), Chats.Emote.POINT);
				return;
			}
		}
	}

	static boolean fighting(Villager v) {
		for (Fight f : FIGHTS) {
			if (f.a == v || f.b == v) {
				return true;
			}
		}
		return false;
	}

	private static void fights(ServerLevel level, long now) {
		for (Iterator<Fight> it = FIGHTS.iterator(); it.hasNext();) {
			Fight f = it.next();
			if (now >= f.until || !StreetFolk.aware(f.a, null) || !StreetFolk.aware(f.b, null) || f.a.distanceTo(f.b) > FIGHT_PAIR * 2) {
				StreetFolk.release(f.a);
				StreetFolk.release(f.b);
				it.remove();
				continue;
			}
			// (a player's own snowball coming in at them: it bursts short, harmless, and they're in the game)
			for (net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball ball : level.getEntitiesOfClass(
				net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball.class, f.a.getBoundingBox().minmax(f.b.getBoundingBox()).inflate(2.5),
				s -> s.isAlive() && s.getOwner() instanceof ServerPlayer)) {
				Villager hit = ball.distanceToSqr(f.a) <= ball.distanceToSqr(f.b) ? f.a : f.b;
				if (ball.distanceTo(hit) > 3.0) {
					continue;
				}
				ServerPlayer thrower = (ServerPlayer)ball.getOwner();
				burst(level, hit.getEyePosition());
				ball.discard();
				Chats.emote(level, hit, Chats.Emote.LAUGH);
				f.joined = thrower;
				f.nextThrow = Math.min(f.nextThrow, now + 8);
				if (!f.thanked) {
					f.thanked = true;
					StreetFolk.tell(level, hit, thrower, KEY + "snow.joined", Speech.WHITE, Recollections.nameTo(thrower, hit));
					McaCompat.hearts(f.a, thrower, 1);
					McaCompat.hearts(f.b, thrower, 1);
					Opinions.laughed(f.a, thrower);
					Opinions.laughed(f.b, thrower);
				}
			}
			if (now < f.nextThrow) {
				continue;
			}
			f.nextThrow = now + THROW_EVERY / 2 + level.getRandom().nextInt(THROW_EVERY);
			boolean first = level.getRandom().nextBoolean();
			Villager from = first ? f.a : f.b;
			LivingEntity to = first ? f.b : f.a;
			ServerPlayer joined = f.joined;
			if (joined != null && (!joined.isAlive() || joined.level() != level || joined.distanceTo(from) > FIGHT_PLAYER * 2)) {
				f.joined = joined = null;
			}
			if (joined != null && level.getRandom().nextInt(3) != 0) {
				to = joined;
			} else if (joined == null && level.getRandom().nextInt(6) == 0) {
				// (a dare: one at a grown-up who's standing near and isn't one to mind)
				ServerPlayer by = level.getNearestPlayer(from, FIGHT_PLAYER) instanceof ServerPlayer p && !p.isSpectator() && !Hails.foe(from, p)
					&& !Bearings.cold(from, p) ? p : null;
				if (by != null && StreetFolk.due("snow_dare", by.getUUID(), null, now, 20L * 20)) {
					to = by;
					StreetFolk.tell(level, from, by, KEY + "snow.dare", Speech.WHITE, Recollections.nameTo(by, from));
				}
			}
			StreetFolk.face(from, to, 30);
			from.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, from.getX(), from.getY(), from.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.5F, 1.2F);
			Vec3 start = from.getEyePosition();
			int ticks = Math.max(4, (int)(start.distanceTo(to.getEyePosition()) / 1.1));
			FLIGHTS.add(new Flight(start, to, now, ticks, from));
		}
	}

	/** Each snowball in the air is a few puffs of snow along its arc, then a burst where it lands (most hit, some go wide). */
	private static void flights(ServerLevel level, long now) {
		for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext();) {
			Flight f = it.next();
			if (!f.to.isAlive() || f.to.level() != level) {
				it.remove();
				continue;
			}
			float t = (now - f.thrown) / (float)f.ticks;
			Vec3 end = f.to.getEyePosition().add(0.0, -0.3, 0.0);
			if (t >= 1.0F) {
				it.remove();
				boolean wide = level.getRandom().nextInt(4) == 0;
				burst(level, wide ? end.add(level.getRandom().nextDouble() - 0.5, 0.6, level.getRandom().nextDouble() - 0.5) : end);
				if (!wide && f.to instanceof Villager hit) {
					Chats.emote(level, hit, level.getRandom().nextBoolean() ? Chats.Emote.LAUGH : Chats.Emote.GASP);
					if (level.getRandom().nextInt(5) == 0) {
						Chats.say(level, hit, StreetFolk.line(KEY + "snow.hit", hit), Chats.colour(level.getRandom()), null);
					}
				} else if (wide && f.by != null && level.getRandom().nextInt(4) == 0) {
					Chats.say(level, f.by, StreetFolk.line(KEY + "snow.miss", f.by), Chats.colour(level.getRandom()), Chats.Emote.RUB_HEAD);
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
}
