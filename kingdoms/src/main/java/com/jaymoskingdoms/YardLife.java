package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.money.Money;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Life round the drill yard (Andy's Kingdom Come pick a2, as written: "onlookers heckle a clumsy drill and cheer a clean one,
 * a cocky recruit offers a side bet, and the archery butts host a match against a town archer (7 arrows, ring scores, a
 * bonus for finishing first)").
 * <ul>
 * <li><b>Onlookers</b> ({@link #coached}): while a coach talks you through a lesson, a spar or a drill, folk standing near
 * (within {@link #WATCH_RANGE}, not in the fight) now and then call out: a cheer for a perfect parry or a riposte, a jeer
 * for a blow you let through, a late or early guard, a whiff or running out of breath. One at most every
 * {@link #CALL_GAP} ticks, at {@link #CALL_CHANCE}.</li>
 * <li><b>The side bet</b> ({@link #drillStarted}, {@link #drillEnded}): as a veteran's drill or spar starts, a cocky recruit
 * near (a guard not yet a veteran, no better than trained) may say they bet you can't finish it. Take the bet on the hail
 * wheel ({@link Hails.Act#TAKE_BET}) and {@link #BET} is held; finish the drill and you get it back and as much again from
 * them, lose and it's theirs. Called off, it's handed back.</li>
 * <li><b>The archery match</b>: a town archer near the butts (a target block) takes a match on the hail wheel
 * ({@link Hails.Act#ARCHERY_MATCH}), {@link #STAKE} each. Seven arrows each ({@link #ARROWS}) from at least
 * {@link #LINE} away; each of yours that sticks in the butt scores its ring, 10 in the middle to 1 at the edge, and 0 off
 * it. The archer shoots at their own pace and skill. Whoever looses all seven first gets {@link #FIRST_BONUS} on top. The
 * higher total takes both stakes; a tie hands them back. The running score is on the action bar.</li>
 * </ul>
 */
public final class YardLife {
	// ---- tuning ----
	/** How near (blocks) onlookers stand to call out, and how often (ticks) and how likely any one call is. */
	static final double WATCH_RANGE = 14.0;
	static final int CALL_GAP = 160;
	static final float CALL_CHANCE = 0.4F;
	/** Lines for each call. */
	static final int LINES = 4;
	/** The side bet: the stake (emeralds' worth), how near the recruit stands, how likely one offers, how long the offer stands (ticks). */
	static final int BET = 2;
	static final double RECRUIT_RANGE = 16.0;
	static final float BET_CHANCE = 0.5F;
	static final int BET_OFFER_TICKS = 600;
	/** The archery match: the stake each (emeralds' worth), arrows each, the least distance from the butt, the finishing bonus. */
	static final int STAKE = 2, ARROWS = 7, FIRST_BONUS = 5;
	static final double LINE = 8.0;
	/** How far from the butt an archer may be to offer a match, and how far you may wander before it's called off. */
	static final double BUTT_RANGE = 24.0, LEAVE = 40.0;
	/** The archer's pace (ticks between arrows: the most, less with skill) and how long after the last arrow a match is scored anyway. */
	static final int ARCHER_GAP = 70, ARCHER_GAP_SKILL = 10, SETTLE = 100, GIVE_UP = 20 * 120;
	/** An arrow scores once it has stopped: this slow (squared). */
	static final double STUCK = 1.0E-4;

	/** What onlookers make of each coach's cue. */
	private static final Set<String> CHEERS = Set.of("perfect", "riposte", "parry", "dodge"),
		JEERS = Set.of("through", "late", "early", "whiff", "winded", "no_answer", "hammering");

	private static final Map<UUID, Long> LAST_CALL = new HashMap<>();

	/** A side bet: the recruit's, whether taken, and until when it can be. */
	private static final class Bet {
		final UUID recruit;
		final long offeredUntil;
		boolean taken;

		Bet(UUID recruit, long offeredUntil) {
			this.recruit = recruit;
			this.offeredUntil = offeredUntil;
		}
	}

	private static final Map<UUID, Bet> BETS = new HashMap<>();

	/** An archery match: whose, against whom, at which butt, and how it stands. */
	private static final class Match {
		final UUID player, archer;
		final BlockPos butt;
		final long started;
		int mine, theirs, myShots, theirShots;
		long theirNext, lastShot;
		/** Who loosed all seven first: 0 nobody yet, 1 the player, 2 the archer. */
		int first;
		final Set<UUID> seen = new HashSet<>();
		final Map<UUID, Integer> flying = new HashMap<>();
		final List<UUID> theirArrows = new ArrayList<>();

		Match(UUID player, UUID archer, BlockPos butt, long started) {
			this.player = player;
			this.archer = archer;
			this.butt = butt;
			this.started = started;
			this.theirNext = started + 60;
			this.lastShot = started;
		}
	}

	private static final Map<UUID, Match> MATCHES = new HashMap<>();

	private YardLife() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(YardLife::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			LAST_CALL.remove(id);
			Bet bet = BETS.remove(id);
			if (bet != null && bet.taken) {
				Money.pay(handler.getPlayer(), Money.worth(BET));
			}
			Match m = MATCHES.remove(id);
			if (m != null) {
				Money.pay(handler.getPlayer(), Money.worth(STAKE));
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST_CALL.clear();
			BETS.clear();
			MATCHES.clear();
		});
	}

	// ---- onlookers ------------------------------------------------------------------------------------------------------

	/** A coach told {@code player} {@code cue} ({@code forms.Coaches}): someone watching may call out. */
	public static void coached(ServerLevel level, ServerPlayer player, LivingEntity coach, String cue) {
		int dot = cue.indexOf('.');
		String base = dot < 0 ? cue : cue.substring(0, dot);
		boolean cheer = CHEERS.contains(base);
		if (!cheer && !JEERS.contains(base)) {
			return;
		}
		call(level, player, coach, cheer);
	}

	/** One watching {@code player} (not {@code busy}) cheers or jeers, now and then. */
	static void call(ServerLevel level, ServerPlayer player, @Nullable LivingEntity busy, boolean cheer) {
		long now = level.getGameTime();
		if (now - LAST_CALL.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < CALL_GAP || level.getRandom().nextFloat() >= CALL_CHANCE) {
			return;
		}
		List<PathfinderMob> crowd = level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(WATCH_RANGE),
			m -> m != busy && onlooker(m, player));
		if (crowd.isEmpty()) {
			return;
		}
		LAST_CALL.put(player.getUUID(), now);
		PathfinderMob who = crowd.get(level.getRandom().nextInt(crowd.size()));
		who.getLookControl().setLookAt(player);
		Speech.sayPlainly(level, who, player, Component.translatable("yard.jaymoskingdoms." + (cheer ? "cheer" : "jeer") + "."
			+ level.getRandom().nextInt(LINES), player.getDisplayName()), Speech.WHITE);
	}

	/** Whether {@code m} is a bystander who'd call out: a grown villager or townsfolk, up, idle, seeing {@code player}. */
	private static boolean onlooker(PathfinderMob m, ServerPlayer player) {
		if (!m.isAlive() || m.isBaby() || m.isSleeping() || m.getTarget() != null || Downed.isDowned(m) || !m.hasLineOfSight(player)) {
			return false;
		}
		return m instanceof Villager || m instanceof Worker;
	}

	// ---- the side bet ---------------------------------------------------------------------------------------------------

	/** A veteran's drill or spar began for {@code player} with {@code veteran} ({@code forms.GuardDrills}): a recruit may bet against them. */
	public static void drillStarted(ServerLevel level, ServerPlayer player, PathfinderMob veteran) {
		BETS.remove(player.getUUID());
		if (level.getRandom().nextFloat() >= BET_CHANCE) {
			return;
		}
		PathfinderMob recruit = null;
		double best = Double.MAX_VALUE;
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(RECRUIT_RANGE),
			m -> m != veteran && recruit(m))) {
			double d = m.distanceToSqr(player);
			if (d < best) {
				best = d;
				recruit = m;
			}
		}
		if (recruit == null) {
			return;
		}
		BETS.put(player.getUUID(), new Bet(recruit.getUUID(), level.getGameTime() + BET_OFFER_TICKS));
		Speech.sayPlainly(level, recruit, player, Component.translatable("yard.jaymoskingdoms.bet.offer." + level.getRandom().nextInt(LINES),
			player.getDisplayName(), Money.text(player, Money.worth(BET))), Speech.GOLD);
	}

	/** A cocky recruit: a guard, not a veteran, no better than trained, not timid, free. */
	private static boolean recruit(PathfinderMob m) {
		if (!m.isAlive() || m.isSleeping() || m.getTarget() != null || Downed.isDowned(m) || !Downed.isGuard(m)
			|| com.jaymoskingdoms.forms.GuardDrills.isVeteran(m) || FightSkill.of(m) > FightSkill.TRAINED) {
			return false;
		}
		Temperaments.Temperament t = Temperaments.of(m);
		return t != Temperaments.Temperament.TIMID && t != Temperaments.Temperament.KINDHEARTED;
	}

	/** The drill or spar ended: {@code won} true or false, null when it was called off (the stake goes back). */
	public static void drillEnded(ServerLevel level, ServerPlayer player, @Nullable Boolean won) {
		Bet bet = BETS.remove(player.getUUID());
		if (bet == null || !bet.taken) {
			return;
		}
		Mob recruit = level.getEntity(bet.recruit) instanceof Mob m && m.isAlive() ? m : null;
		if (won == null) {
			Money.pay(player, Money.worth(BET));
			return;
		}
		if (won) {
			Money.pay(player, Money.worth(BET * 2L));
		}
		if (recruit != null) {
			Speech.sayPlainly(level, recruit, player, Component.translatable("yard.jaymoskingdoms.bet." + (won ? "paid" : "kept") + "."
				+ level.getRandom().nextInt(LINES), player.getDisplayName()), Speech.GOLD);
		}
	}

	// ---- the hail wheel -------------------------------------------------------------------------------------------------

	/** The hail wheel's acts on {@code who}: take the recruit's bet, or shoot a match with an archer at the butts. */
	static long offered(ServerPlayer player, LivingEntity who) {
		long acts = 0L;
		Bet bet = BETS.get(player.getUUID());
		if (bet != null && !bet.taken && who.getUUID().equals(bet.recruit) && player.level().getGameTime() < bet.offeredUntil) {
			acts |= Hails.Act.TAKE_BET.hiBit();
		}
		if (!MATCHES.containsKey(player.getUUID()) && who instanceof PathfinderMob mob && player.level() instanceof ServerLevel level
			&& archer(mob) && butt(level, mob) != null) {
			acts |= Hails.Act.ARCHERY_MATCH.hiBit();
		}
		return acts;
	}

	/** {@code act} on {@code mob}, if it's one of ours: true if handled. */
	static boolean hailed(ServerLevel level, ServerPlayer player, Mob mob, Hails.Act act) {
		if (act == Hails.Act.TAKE_BET) {
			Bet bet = BETS.get(player.getUUID());
			if (bet == null || bet.taken || !mob.getUUID().equals(bet.recruit) || level.getGameTime() >= bet.offeredUntil) {
				return true;
			}
			if (!Money.charge(player, Money.worth(BET))) {
				Speech.sayPlainly(level, mob, player, Component.translatable("yard.jaymoskingdoms.bet.broke." + level.getRandom().nextInt(LINES),
					player.getDisplayName()), Speech.GOLD);
				BETS.remove(player.getUUID());
				return true;
			}
			bet.taken = true;
			Speech.sayPlainly(level, mob, player, Component.translatable("yard.jaymoskingdoms.bet.on." + level.getRandom().nextInt(LINES),
				player.getDisplayName()), Speech.GOLD);
			return true;
		}
		if (act == Hails.Act.ARCHERY_MATCH) {
			if (mob instanceof PathfinderMob archer) {
				startMatch(level, player, archer);
			}
			return true;
		}
		return false;
	}

	// ---- the archery match ----------------------------------------------------------------------------------------------

	/** Whether {@code mob} is a town archer free for a match. */
	private static boolean archer(PathfinderMob mob) {
		return mob instanceof Worker w && w.role() == Folk.ARCHER && mob.isAlive() && !Downed.isDowned(mob) && mob.getTarget() == null
			&& !mob.isSleeping() && !matched(mob);
	}

	/** The nearest butt (a target block) to {@code archer}, within {@link #BUTT_RANGE}. */
	private static @Nullable BlockPos butt(ServerLevel level, PathfinderMob archer) {
		BlockPos at = archer.blockPosition(), best = null;
		double bestD = BUTT_RANGE * BUTT_RANGE;
		int r = (int) BUTT_RANGE;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-r, -4, -r), at.offset(r, 6, r))) {
			if (level.getBlockState(p).is(Blocks.TARGET)) {
				double d = p.distSqr(at);
				if (d < bestD) {
					bestD = d;
					best = p.immutable();
				}
			}
		}
		return best;
	}

	/** Whether {@code mob} is shooting a match just now (ArcherPractice leaves them be). */
	public static boolean matched(LivingEntity mob) {
		for (Match m : MATCHES.values()) {
			if (m.archer.equals(mob.getUUID())) {
				return true;
			}
		}
		return false;
	}

	private static void startMatch(ServerLevel level, ServerPlayer player, PathfinderMob archer) {
		BlockPos butt = archer(archer) ? butt(level, archer) : null;
		if (butt == null || MATCHES.containsKey(player.getUUID())) {
			return;
		}
		if (!(player.getMainHandItem().getItem() instanceof BowItem || player.getMainHandItem().getItem() instanceof CrossbowItem
			|| player.getOffhandItem().getItem() instanceof BowItem || player.getOffhandItem().getItem() instanceof CrossbowItem)) {
			Speech.sayPlainly(level, archer, player, Component.translatable("yard.jaymoskingdoms.match.no_bow." + level.getRandom().nextInt(LINES),
				player.getDisplayName()), Speech.GOLD);
			return;
		}
		if (!Money.charge(player, Money.worth(STAKE))) {
			Speech.sayPlainly(level, archer, player, Component.translatable("yard.jaymoskingdoms.bet.broke." + level.getRandom().nextInt(LINES),
				player.getDisplayName()), Speech.GOLD);
			return;
		}
		MATCHES.put(player.getUUID(), new Match(player.getUUID(), archer.getUUID(), butt, level.getGameTime()));
		Speech.sayPlainly(level, archer, player, Component.translatable("yard.jaymoskingdoms.match.start." + level.getRandom().nextInt(LINES),
			player.getDisplayName(), ARROWS, (int) LINE), Speech.GOLD);
	}

	private static void tick(MinecraftServer server) {
		if (MATCHES.isEmpty()) {
			return;
		}
		for (Match m : new ArrayList<>(MATCHES.values())) {
			ServerPlayer player = server.getPlayerList().getPlayer(m.player);
			if (player == null) {
				MATCHES.remove(m.player);
				continue;
			}
			ServerLevel level = player.level();
			PathfinderMob archer = level.getEntity(m.archer) instanceof PathfinderMob a && a.isAlive() && !Downed.isDowned(a) && a.getTarget() == null ? a : null;
			long now = level.getGameTime();
			if (archer == null || !level.getBlockState(m.butt).is(Blocks.TARGET) || player.blockPosition().distSqr(m.butt) > LEAVE * LEAVE
				|| now - m.started > GIVE_UP) {
				// called off: the stake back, no blame
				MATCHES.remove(m.player);
				clearArrows(level, m);
				Money.pay(player, Money.worth(STAKE));
				player.sendOverlayMessage(Component.translatable("yard.jaymoskingdoms.match.off"));
				continue;
			}
			watchPlayer(level, player, m, now);
			archerShoots(level, archer, m, now);
			// both quivers empty and every arrow down; or the archer long done and you've stopped shooting (the rest score nothing)
			if (m.theirShots >= ARROWS && m.flying.isEmpty()
				&& (m.myShots >= ARROWS && now - m.lastShot >= SETTLE / 2 || now - m.lastShot >= SETTLE * 4L)) {
				settle(level, player, archer, m);
			}
		}
	}

	/** {@code player}'s arrows: each new one near the butt is a shot; each that stops scores its ring. */
	private static void watchPlayer(ServerLevel level, ServerPlayer player, Match m, long now) {
		AABB range = new AABB(m.butt).inflate(LEAVE);
		for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, range, a -> a.getOwner() == player)) {
			UUID id = arrow.getUUID();
			if (m.seen.add(id)) {
				if (m.myShots >= ARROWS || arrow.tickCount > 5) {
					continue;
				}
				m.myShots++;
				m.lastShot = now;
				// from the line, or it doesn't count
				m.flying.put(id, player.position().distanceTo(Vec3.atCenterOf(m.butt)) >= LINE ? 1 : 0);
				if (m.myShots == ARROWS && m.first == 0) {
					m.first = 1;
				}
			}
		}
		for (UUID id : new ArrayList<>(m.flying.keySet())) {
			AbstractArrow arrow = level.getEntity(id) instanceof AbstractArrow a ? a : null;
			if (arrow != null && arrow.isAlive() && (arrow.tickCount < 3 || arrow.getDeltaMovement().lengthSqr() > STUCK)) {
				continue;
			}
			boolean counts = m.flying.remove(id) == 1;
			int ring = counts && arrow != null && arrow.isAlive() ? ring(m.butt, arrow.position()) : 0;
			m.mine += ring;
			player.sendOverlayMessage(Component.translatable(ring > 0 ? "yard.jaymoskingdoms.match.ring" : counts
				? "yard.jaymoskingdoms.match.miss" : "yard.jaymoskingdoms.match.too_near", ring, m.mine, m.theirs, m.myShots, ARROWS));
			if (ring >= 9) {
				call(level, player, null, true);
			} else if (ring == 0) {
				call(level, player, null, false);
			}
		}
	}

	/** The ring an arrow stuck at {@code at} scores in {@code butt}: 10 in the middle of the face it's in, 1 at the edge, 0 off it. */
	static int ring(BlockPos butt, Vec3 at) {
		Vec3 c = Vec3.atCenterOf(butt);
		double dx = at.x - c.x, dy = at.y - c.y, dz = at.z - c.z;
		double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
		if (Math.max(ax, Math.max(ay, az)) > 0.65) {
			return 0;
		}
		// the face is the axis it's furthest out on; the ring is how far across that face it is
		double across = ax >= ay && ax >= az ? Math.max(ay, az) : ay >= az ? Math.max(ax, az) : Math.max(ax, ay);
		return Math.max(1, Math.min(10, 10 - (int) (across / 0.05)));
	}

	/** The archer walks to the line and looses, one arrow every while, scoring by their skill. */
	private static void archerShoots(ServerLevel level, PathfinderMob archer, Match m, long now) {
		Vec3 butt = Vec3.atCenterOf(m.butt);
		if (m.theirShots >= ARROWS) {
			archer.getNavigation().stop();
			return;
		}
		double d = archer.position().distanceTo(butt);
		if (d < LINE + 1.0 || d > LINE + 6.0) {
			// to the line, straight back from the butt on the archer's side
			Vec3 away = archer.position().subtract(butt).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() < 1.0E-4) {
				away = new Vec3(1.0, 0.0, 0.0);
			}
			Vec3 spot = butt.add(away.normalize().scale(LINE + 2.0));
			archer.getNavigation().moveTo(spot.x, archer.getY(), spot.z, 0.7);
			m.theirNext = Math.max(m.theirNext, now + 20);
			return;
		}
		archer.getNavigation().stop();
		archer.getLookControl().setLookAt(butt.x, butt.y, butt.z);
		if (now < m.theirNext) {
			return;
		}
		int skill = Math.max(0, Math.min(FightSkill.MASTER, FightSkill.of(archer)));
		m.theirNext = now + ARCHER_GAP - ARCHER_GAP_SKILL * skill;
		m.theirShots++;
		m.lastShot = now;
		if (m.theirShots == ARROWS && m.first == 0) {
			m.first = 2;
		}
		// their ring: about 5 green, 8 for a master, a little either way; now and then off the butt
		double roll = 5.0 + skill + level.getRandom().nextGaussian() * 1.8;
		int ring = level.getRandom().nextFloat() < 0.06F - 0.015F * skill ? 0 : Math.max(1, Math.min(10, (int) Math.round(roll)));
		m.theirs += ring;
		loose(level, archer, butt, m);
	}

	private static void loose(ServerLevel level, PathfinderMob archer, Vec3 aim, Match m) {
		ItemStack ammo = new ItemStack(Items.ARROW);
		Arrow arrow = new Arrow(level, archer, ammo, null);
		arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
		double dx = aim.x - archer.getX(), dy = aim.y - arrow.getY(), dz = aim.z - archer.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		archer.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Projectile.spawnProjectileUsingShoot(arrow, level, ammo, dx, dy + flat * 0.14, dz, 1.8F, 1.5F);
		level.playSound(null, archer.blockPosition(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 0.85F, 1.0F);
		m.theirArrows.add(arrow.getUUID());
	}

	private static void clearArrows(ServerLevel level, Match m) {
		for (UUID id : m.theirArrows) {
			if (level.getEntity(id) instanceof AbstractArrow arrow && arrow.isAlive()) {
				arrow.discard();
			}
		}
	}

	/** Both quivers empty: the bonus to who finished first, and the stakes to the higher total. */
	private static void settle(ServerLevel level, ServerPlayer player, PathfinderMob archer, Match m) {
		MATCHES.remove(m.player);
		clearArrows(level, m);
		if (m.first == 1) {
			m.mine += FIRST_BONUS;
		} else if (m.first == 2) {
			m.theirs += FIRST_BONUS;
		}
		String how = m.mine > m.theirs ? "won" : m.mine < m.theirs ? "lost" : "tie";
		if (m.mine > m.theirs) {
			Money.pay(player, Money.worth(STAKE * 2L));
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, player.getX(), player.getY() + 1.8, player.getZ(), 8, 0.4, 0.3, 0.4, 0.0);
		} else if (m.mine == m.theirs) {
			Money.pay(player, Money.worth(STAKE));
		}
		player.sendOverlayMessage(Component.translatable("yard.jaymoskingdoms.match.result." + how, m.mine, m.theirs));
		Post.aside(player.getUUID(), Component.translatable("tidings.jaymoskingdoms.yard.match." + how, archer.getDisplayName(), m.mine, m.theirs,
			Component.translatable(m.first == 1 ? "yard.jaymoskingdoms.match.first.you" : "yard.jaymoskingdoms.match.first.them")));
		Speech.sayPlainly(level, archer, player, Component.translatable("yard.jaymoskingdoms.match.end." + how + "." + level.getRandom().nextInt(LINES),
			player.getDisplayName()), Speech.GOLD);
		call(level, player, archer, m.mine >= m.theirs);
	}
}
