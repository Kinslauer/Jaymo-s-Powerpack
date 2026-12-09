package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Crowds take a side (Andy's pick D8, q63, after inFAMOUS 2's crowds; on the suggested answer: "Folk who know you (Renown,
 * deeds, word) and see your power in use: good, they cheer and throw stones at your foes; bad, they throw stones at you
 * (small hurts), flee, and your likeness goes up on the bounty board"). When townsfolk see your power used
 * ({@link Oddities}) and they know you, by the town's regard ({@link Reputation}, {@value #KNOWN_REP} or more) or by word
 * of what you are (Karma past {@value #WORD}: it travels), they take a side by your name:
 * <ul>
 * <li><b>Known for good</b> (light ahead of blood and malice together, and at least {@value #LEAN}): a few cheer, and for
 * {@value #SIDE_TICKS} ticks the grown folk who can see your fight throw stones at whoever you're fighting.</li>
 * <li><b>Known for bad</b> (the other way round): a few throw stones at you for as long, the rest run, and once a day the
 * town puts your likeness on its bounty board ({@link Bounties#crime}, {@value #LIKENESS_PRICE}).</li>
 * </ul>
 * A stone is a real throw (drawn as a cobblestone) for {@value #STONE_HURT} harm where it lands; at most
 * {@value #THROWERS} throw at a time, each every {@value #THROW_EVERY} ticks or so. Guards keep to their own ways.
 */
final class CrowdSides {
	// ---- tuning ----
	static final int KNOWN_REP = 50;
	static final float WORD = 30.0F, LEAN = 20.0F;
	static final int SIDE_TICKS = 20 * 30, THROWERS = 3, THROW_EVERY = 60, CHEERS = 3, LINES = 3;
	static final double RANGE = 16.0;
	static final float STONE_HURT = 1.0F;
	static final int LIKENESS_PRICE = 3;
	/** Taken again no sooner than this after the last time (ticks). */
	static final int AGAIN = 20 * 10;

	/** A town taking a side about a player: which, until when, and who's throwing. */
	private static final class Side {
		final boolean good;
		final ServerLevel level;
		long until;
		final List<UUID> throwers = new ArrayList<>();
		final Map<UUID, Long> next = new HashMap<>();

		Side(boolean good, ServerLevel level, long until) {
			this.good = good;
			this.level = level;
			this.until = until;
		}
	}

	private static final Map<UUID, Side> SIDES = new HashMap<>();
	private static final Map<UUID, Long> LAST = new HashMap<>();
	/** The day each town last put up a likeness of each player: "faction:player". */
	private static final Map<String, Long> POSTED = new HashMap<>();

	/** A stone in the air: at whom, thrown by whom, and where it was last tick. */
	private static final class Stone {
		final Snowball ball;
		final UUID target, thrower;
		Vec3 last;

		Stone(Snowball ball, UUID target, UUID thrower) {
			this.ball = ball;
			this.target = target;
			this.thrower = thrower;
			this.last = ball.position();
		}
	}

	private static final List<Stone> STONES = new ArrayList<>();

	private CrowdSides() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SIDES.clear();
			LAST.clear();
			POSTED.clear();
			STONES.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(CrowdSides::tick);
	}

	/**
	 * (Oddities) {@code player} used their power where {@code saw} could see it. If they're known in the town, it takes a
	 * side.
	 */
	static void seen(ServerLevel level, ServerPlayer player, List<LivingEntity> saw) {
		long now = level.getGameTime();
		if (now < LAST.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		Faction f = Theft.lawAt(level, player.blockPosition());
		Karma.State k = Karma.state(player);
		float dark = k.blood() + k.malice();
		boolean known = f != null && Reputation.get(player, f.id()) >= KNOWN_REP || Math.max(k.light(), dark) >= WORD;
		if (!known) {
			return;
		}
		boolean good;
		if (k.light() >= LEAN && k.light() > dark) {
			good = true;
		} else if (dark >= LEAN && dark > k.light()) {
			good = false;
		} else {
			return;
		}
		LAST.put(player.getUUID(), now + AGAIN);
		List<Villager> folk = new ArrayList<>();
		for (LivingEntity e : saw) {
			if (e instanceof Villager v && v.isAlive() && !v.isBaby() && !Downed.isDowned(v) && !Downed.isGuard(v) && !v.isSleeping()) {
				folk.add(v);
			}
		}
		if (folk.isEmpty()) {
			return;
		}
		folk.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(player)));
		RandomSource random = level.getRandom();
		Side side = SIDES.get(player.getUUID());
		if (side == null || side.good != good) {
			side = new Side(good, level, now + SIDE_TICKS);
			SIDES.put(player.getUUID(), side);
		}
		side.until = now + SIDE_TICKS;
		if (good) {
			for (int i = 0; i < Math.min(CHEERS, folk.size()); i++) {
				Villager v = folk.get(i);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				if (v.onGround()) {
					v.setDeltaMovement(v.getDeltaMovement().add(0.0, 0.35, 0.0));
				}
				if (i == 0 || random.nextInt(3) == 0) {
					say(level, v, "cheer", Speech.GOLD, random);
				}
			}
			for (Villager v : folk) {
				if (side.throwers.size() < THROWERS && !side.throwers.contains(v.getUUID())) {
					side.throwers.add(v.getUUID());
				}
			}
			return;
		}
		for (Villager v : folk) {
			if (side.throwers.size() < THROWERS && !Frights.afraid(v.getUUID())) {
				if (!side.throwers.contains(v.getUUID())) {
					side.throwers.add(v.getUUID());
				}
			} else if (!side.throwers.contains(v.getUUID())) {
				Frights.scare(level, v, player.position());
			}
		}
		say(level, folk.get(0), "jeer", Speech.RED, random);
		if (f != null) {
			long day = Deeds.today(level.getServer());
			String key = f.id() + ":" + player.getStringUUID();
			if (POSTED.getOrDefault(key, -1L) != day) {
				POSTED.put(key, day);
				Bounties.crime(player, f.id(), LIKENESS_PRICE);
				if (folk.size() > 1) {
					say(level, folk.get(1), "likeness", Speech.RED, random);
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (!STONES.isEmpty()) {
			flying();
		}
		if (SIDES.isEmpty() || server.getTickCount() % 10 != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Side>> it = SIDES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Side> e = it.next();
			Side side = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			long now = side.level.getGameTime();
			if (player == null || player.level() != side.level || now > side.until || !player.isAlive()) {
				it.remove();
				continue;
			}
			LivingEntity at = side.good ? foe(player) : player;
			if (at == null || !side.good && Downed.isDowned(player)) {
				continue;
			}
			for (UUID id : side.throwers) {
				if (!(side.level.getEntity(id) instanceof Villager v) || !v.isAlive() || Downed.isDowned(v) || v == at
					|| v.distanceTo(at) > RANGE || !v.hasLineOfSight(at) || now < side.next.getOrDefault(id, 0L)) {
					continue;
				}
				side.next.put(id, now + THROW_EVERY + v.getRandom().nextInt(THROW_EVERY / 2));
				throwAt(side.level, v, at);
			}
		}
	}

	/** Whoever {@code player} is fighting now: struck by them, or striking them, in the last few seconds. */
	private static @Nullable LivingEntity foe(ServerPlayer player) {
		LivingEntity foe = player.getLastHurtMob();
		if (foe == null || !foe.isAlive() || player.tickCount - player.getLastHurtMobTimestamp() > 100) {
			foe = player.getLastHurtByMob();
			if (foe != null && player.tickCount - player.getLastHurtByMobTimestamp() > 100) {
				foe = null;
			}
		}
		if (foe == null || !foe.isAlive() || foe instanceof Villager v && !Hails.foe(v, player) || foe.distanceTo(player) > RANGE * 1.5) {
			return null;
		}
		return foe;
	}

	private static void throwAt(ServerLevel level, Villager v, LivingEntity at) {
		Snowball ball = new Snowball(level, v, new ItemStack(Items.COBBLESTONE));
		Vec3 to = at.position().add(0.0, at.getBbHeight() * 0.6, 0.0);
		double dx = to.x - v.getX(), dz = to.z - v.getZ();
		double dy = to.y - ball.getY();
		double flat = Math.sqrt(dx * dx + dz * dz);
		ball.shoot(dx, dy + flat * 0.2, dz, 1.1F, 6.0F);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		v.getLookControl().setLookAt(at, 30.0F, 30.0F);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.6F, 0.6F);
		level.addFreshEntity(ball);
		STONES.add(new Stone(ball, at.getUUID(), v.getUUID()));
	}

	/** Stones in the air: one gone where its mark was has hit them. */
	private static void flying() {
		for (Iterator<Stone> it = STONES.iterator(); it.hasNext();) {
			Stone s = it.next();
			if (!s.ball.isRemoved()) {
				s.last = s.ball.position();
				if (s.ball.tickCount > 100) {
					s.ball.discard();
					it.remove();
				}
				continue;
			}
			it.remove();
			if (!(s.ball.level() instanceof ServerLevel level) || !(level.getEntity(s.target) instanceof LivingEntity target) || !target.isAlive()) {
				continue;
			}
			if (target.getBoundingBox().inflate(0.8).contains(s.last)) {
				Entity thrower = level.getEntity(s.thrower);
				target.hurtServer(level, level.damageSources().thrown(s.ball, thrower), STONE_HURT);
				level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.STONE_HIT, SoundSource.NEUTRAL, 0.8F, 1.2F);
			}
		}
	}

	private static void say(ServerLevel level, Villager v, String what, int colour, RandomSource random) {
		Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.crowd_sides." + what + "." + random.nextInt(LINES)), colour, RANGE);
	}
}
