package com.jaymospowers.power.chrono.future;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Clashes on the rooftops (Andy, 2026-12-18: "the intelligent and armed will clash on rooftops"; his picks: raids across
 * the bridges near the player, with gunfire, shouts and flares, which you can join on either side or watch; about one a
 * day within {@link #NEAR} of you, more on a blood moon; camps change hands).
 * <p>
 * Each player has a raid due ({@link #due}): about once a day ({@link #EVERY}, twice as often under a blood moon). When it
 * comes, a held camp within {@link #NEAR} of them that some crew raids ({@link FutureCrews#raids}) is hit: a party of
 * {@link #PARTY_MIN}-{@link #PARTY_MAX} of that crew comes over one of its bridges from the next roof (the troopers drop
 * in on their thrusters if it has none), a flare in their colour going up over them and their shout ahead of them. The
 * camp's people shout the alarm, and one of them may cut the bridge the raid is coming over ({@link #CUT_CHANCE}).
 * <p>
 * It ends ({@link #step}) when the raiders are all down (the camp holds) or the camp's people are (the raiders take it,
 * {@link FutureRoofs#takeOver}, and stay as its people), or after {@link #LONGEST} (the raiders fall back: those out of
 * sight go). Either way it's news ({@link FutureCampLife#news}), and a player who held the camp for its crew is owed for it
 * ({@link FutureCampLife#held}).
 */
public final class FutureRaids {
	/** How near a player a raided camp is (blocks), how often each player sees one (ticks), and the first one's wait. */
	static final double NEAR = 150.0;
	static final long EVERY = 24000L, EVERY_SPREAD = 8000L, FIRST_MIN = 3000L, FIRST_SPREAD = 6000L;
	/** The party's size; its people's reach toward the camp (they're tied to its fire). */
	static final int PARTY_MIN = 3, PARTY_MAX = 5;
	/** The chance a defender cuts the bridge the raid is on, and when (ticks after it starts). */
	static final float CUT_CHANCE = 0.5F;
	static final int CUT_AFTER = 160;
	/** The longest a raid goes on (ticks). */
	static final long LONGEST = 4800L;

	/** A raid going on: the camp's key, the raiders' crew, who they are, when it began, the bridge they came by, and whether it's been cut. */
	static final class Raid {
		final long key;
		final FutureCrews.Crew crew;
		final List<UUID> party = new ArrayList<>();
		final long began;
		final FutureRoofs.@Nullable Bridge by;
		boolean cut;

		Raid(long key, FutureCrews.Crew crew, long began, FutureRoofs.@Nullable Bridge by) {
			this.key = key;
			this.crew = crew;
			this.began = began;
			this.by = by;
		}
	}

	private static final Map<Long, Raid> RAIDS = new HashMap<>();
	private static final Map<UUID, Long> DUE = new HashMap<>();
	/** A camp a job wants raided soon (a "hold off a raid" job), and when. */
	private static final Map<Long, Long> CALLED = new HashMap<>();

	private FutureRaids() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RAIDS.clear();
			DUE.clear();
			CALLED.clear();
		});
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> DUE.remove(handler.getPlayer().getUUID()));
	}

	/** A raid is going on at camp {@code key}. */
	static boolean raiding(long key) {
		return RAIDS.containsKey(key);
	}

	/** Has camp {@code key} raided {@code after} ticks from now (a job's raid to hold off). */
	static void call(ServerLevel level, long key, long after) {
		CALLED.put(key, level.getGameTime() + after);
	}

	/** With the hordes' check: the raids near {@code player} go on, and theirs comes when it's due. */
	static void check(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		for (Raid raid : new ArrayList<>(RAIDS.values())) {
			step(level, raid, now);
		}
		for (Map.Entry<Long, Long> e : new ArrayList<>(CALLED.entrySet())) {
			FutureRoofs.Roof roof = FutureRoofs.get(e.getKey());
			if (roof == null || now < e.getValue()) {
				continue;
			}
			if (player.distanceToSqr(Vec3.atCenterOf(roof.fire())) < NEAR * NEAR) {
				CALLED.remove(e.getKey());
				FutureCrews.Crew by = raider(roof.crewOf(), level.getRandom());
				if (by != null && roof.state() == FutureRoofs.HELD && !raiding(e.getKey())) {
					begin(level, e.getKey(), roof, by);
				}
			}
		}
		if (player.isCreative()) {
			return;
		}
		Long due = DUE.get(player.getUUID());
		if (due == null) {
			DUE.put(player.getUUID(), now + FIRST_MIN + level.getRandom().nextInt((int)FIRST_SPREAD));
			return;
		}
		if (now < due) {
			return;
		}
		long every = FutureStreets.blood(level) ? EVERY / 2 : EVERY;
		DUE.put(player.getUUID(), now + every - EVERY_SPREAD / 2 + level.getRandom().nextInt((int)EVERY_SPREAD));
		List<Map.Entry<Long, FutureRoofs.Roof>> camps = new ArrayList<>();
		for (Map.Entry<Long, FutureRoofs.Roof> e : FutureRoofs.loaded()) {
			FutureRoofs.Roof roof = e.getValue();
			if (roof.state() == FutureRoofs.HELD && !raiding(e.getKey()) && player.distanceToSqr(Vec3.atCenterOf(roof.fire())) < NEAR * NEAR) {
				camps.add(e);
			}
		}
		java.util.Collections.shuffle(camps, new java.util.Random(level.getRandom().nextLong()));
		for (Map.Entry<Long, FutureRoofs.Roof> e : camps) {
			FutureCrews.Crew by = raider(e.getValue().crewOf(), level.getRandom());
			if (by != null) {
				begin(level, e.getKey(), e.getValue(), by);
				return;
			}
		}
	}

	/** A crew that raids {@code crew}'s camps, by chance; null if none does. */
	static FutureCrews.@Nullable Crew raider(FutureCrews.Crew crew, RandomSource random) {
		List<FutureCrews.Crew> by = new ArrayList<>();
		for (FutureCrews.Crew c : FutureCrews.Crew.values()) {
			if (FutureCrews.raids(c, crew)) {
				by.add(c);
			}
		}
		return by.isEmpty() ? null : by.get(random.nextInt(by.size()));
	}

	/** {@code crew} raids camp {@code key}. */
	static void begin(ServerLevel level, long key, FutureRoofs.Roof roof, FutureCrews.Crew crew) {
		RandomSource random = level.getRandom();
		List<FutureRoofs.Bridge> bridges = new ArrayList<>(roof.bridges());
		FutureRoofs.Bridge by = bridges.isEmpty() ? null : bridges.get(random.nextInt(bridges.size()));
		if (by == null && crew != FutureCrews.Crew.TROOPERS) {
			// no way across for those without thrusters
			return;
		}
		Raid raid = new Raid(key, crew, level.getGameTime(), by);
		BlockPos fire = roof.fire();
		int size = PARTY_MIN + random.nextInt(PARTY_MAX - PARTY_MIN + 1);
		Vec3 from;
		if (by != null) {
			// on the far roof, a step or two back from the bridge's end
			BlockPos far = by.far().relative(by.way(), 1 + random.nextInt(2));
			from = Vec3.atBottomCenterOf(far.atY(FutureRoofs.top(level, far.getX(), far.getZ())));
		} else {
			// the troopers come down on their thrusters, out of the sky beside the roof
			from = Vec3.atBottomCenterOf(fire).add(random.nextInt(9) - 4, 12.0, random.nextInt(9) - 4);
		}
		Mob first = null;
		for (int i = 0; i < size; i++) {
			Vec3 at = from.add(random.nextDouble() - 0.5, 0.0, random.nextDouble() - 0.5);
			Mob man;
			if (crew == FutureCrews.Crew.TROOPERS) {
				man = FutureTroopers.make(level, at, random.nextFloat() * 360.0F);
				if (man != null) {
					man.setPersistenceRequired();
					man.setHomeTo(fire, (int)FutureSurvivors.LEASH);
				}
			} else {
				man = FutureSurvivors.make(level, at, random.nextFloat() * 360.0F, fire, crew);
			}
			if (man == null) {
				continue;
			}
			raid.party.add(man.getUUID());
			Mob defender = FutureRoofs.nearestPerson(level, roof, man.position());
			if (defender != null) {
				man.setTarget(defender);
			}
			man.getNavigation().moveTo(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, 1.0);
			if (first == null) {
				first = man;
			}
		}
		if (raid.party.isEmpty()) {
			return;
		}
		RAIDS.put(key, raid);
		flare(level, from.add(0.0, 1.0, 0.0), crew);
		if (first != null) {
			shout(level, first, crew, "go");
		}
		Mob defender = FutureRoofs.nearestPerson(level, roof, from);
		if (defender != null) {
			shout(level, defender, roof.crewOf(), "alarm");
		}
		FutureCampLife.news(level, "raid", roof, crew);
	}

	/** A raid goes on: the bridge cut maybe, and its end. */
	private static void step(ServerLevel level, Raid raid, long now) {
		FutureRoofs.Roof roof = FutureRoofs.get(raid.key);
		if (roof == null) {
			// its chunk went: the raid is over unseen
			RAIDS.remove(raid.key);
			return;
		}
		List<Mob> party = new ArrayList<>();
		for (UUID id : raid.party) {
			Entity e = level.getEntity(id);
			if (e instanceof Mob m && m.isAlive()) {
				party.add(m);
			}
		}
		List<Mob> defenders = FutureRoofs.people(level, roof);
		defenders.removeIf(m -> raid.party.contains(m.getUUID()));
		if (!raid.cut && raid.by != null && now - raid.began >= CUT_AFTER) {
			raid.cut = true;
			if (!defenders.isEmpty() && level.getRandom().nextFloat() < CUT_CHANCE && FutureRoofs.cut(level, raid.by)) {
				shout(level, defenders.get(0), roof.crewOf(), "cut");
				List<FutureRoofs.Bridge> left = new ArrayList<>(roof.bridges());
				left.remove(raid.by);
				FutureRoofs.save(level, raid.key, roof.cut(left));
				roof = FutureRoofs.get(raid.key);
			}
		}
		if (party.isEmpty()) {
			RAIDS.remove(raid.key);
			if (!defenders.isEmpty()) {
				shout(level, defenders.get(0), roof.crewOf(), "held");
			}
			FutureCampLife.news(level, "held", roof, raid.crew);
			FutureCampLife.held(level, raid.key, roof);
			return;
		}
		if (defenders.isEmpty()) {
			boolean in = false;
			for (Mob m : party) {
				if (roof.over(m.getX(), m.getZ()) && m.getY() >= roof.top() - 1.5) {
					in = true;
					break;
				}
			}
			if (in) {
				RAIDS.remove(raid.key);
				shout(level, party.get(0), raid.crew, "won");
				FutureCrews.Crew lost = roof.crewOf();
				FutureRoofs.takeOver(level, raid.key, roof, raid.crew);
				FutureCampLife.news(level, "taken", FutureRoofs.get(raid.key), lost);
				return;
			}
		}
		if (now - raid.began > LONGEST) {
			RAIDS.remove(raid.key);
			for (Mob m : party) {
				if (level.getNearestPlayer(m, 24.0) == null) {
					m.discard();
				} else {
					m.clearHome();
				}
			}
			FutureCampLife.news(level, "held", roof, raid.crew);
		}
	}

	/** A flare in {@code crew}'s colour, fired up from {@code at}. */
	static void flare(ServerLevel level, Vec3 at, FutureCrews.Crew crew) {
		ItemStack rocket = new ItemStack(Items.FIREWORK_ROCKET);
		rocket.set(DataComponents.FIREWORKS, new Fireworks(2, List.of(new FireworkExplosion(FireworkExplosion.Shape.SMALL_BALL,
			it.unimi.dsi.fastutil.ints.IntList.of(crew.colour.getFireworkColor()), it.unimi.dsi.fastutil.ints.IntList.of(), true, false))));
		FireworkRocketEntity flare = new FireworkRocketEntity(level, at.x, at.y, at.z, rocket);
		level.addFreshEntity(flare);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.FIREWORK_ROCKET_LAUNCH, SoundSource.HOSTILE, 3.0F, 0.8F);
	}

	/** {@code who} shouts {@code crew}'s {@code key} line of the raid, in a bubble heard far. */
	static void shout(ServerLevel level, LivingEntity who, FutureCrews.Crew crew, String key) {
		Component words = Component.translatable("talk.jaymospowers.raid." + crew.id + "." + key + "." + (1 + level.getRandom().nextInt(2)));
		com.jaymospowers.core.InWorld.say(who, words, 0xFFD0A0, 48.0, Component.translatable("talk.jaymospowers.zfighter.says", who.getDisplayName(), words));
	}
}
