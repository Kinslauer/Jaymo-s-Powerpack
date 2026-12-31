package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Taken alive. Andy (2026-11-19): "if you find yourself downed near barbarians they should enslave you".
 * <p>
 * A player down within {@link #NEAR} of a camp's people ({@link #taker}: its raiders, its chief, its camp folk; every camp
 * kind is a barbarian faction, so goblin villages, orc war camps, pirate coves and illager camps take captives too) or of
 * a goblin anywhere (Andy: "goblins should enslave you too") is theirs to take, so long as a camp stands to take them to ({@link Captors#campOf}). From then the camp's
 * people leave them lying: they don't take them for a target and their blows don't land ({@link Downed#holdsFire}), and
 * Powers' executions pass them over ({@link #spares}). After {@link #BIND_DELAY} the nearest of them walks over, stoops and
 * binds them ({@link #BIND_TICKS}), and they're knocked out cold. (Andy, 2026-12-03) Then he slings them over his shoulder
 * and walks them to the camp for real ({@link #march}), their screen black with the march heard through it, so allies can
 * come after them: struck down or set on, he drops them, and they lie downed where they fell. At the camp they wake in its
 * chains as one left for dead by them does ({@link Captors#take}: stripped, gear worn or put away, shackled by the life
 * story's chains, kept by {@link CaptiveConduct}). A captor hauls them up as for any beaten captive. Without Powers' carry
 * they're carried off in the black ({@link #DARK_TICKS}) as before.
 * <p>
 * Not a death: no death roll, no wake used up. One who gets up before they're bound (brought round, or rising by
 * themselves) is fair game again, and one already in chains, lying left for dead, or put to death by their captors
 * ({@link CaptiveConduct#doomed}) is left to what already handles them. Outlaws, ogres and monsters still finish the downed.
 */
public final class TakenAlive {
	/** How near (blocks) a taker must be to the downed player to claim them. */
	static final double NEAR = 16.0;
	/** How far (blocks) the one who comes to bind them may be. */
	static final double BIND_RANGE = 32.0, BIND_REACH = 1.8;
	/** How long (ticks) they lie before one comes over, and how long the binding takes at their side. */
	static final int BIND_DELAY = 40, BIND_TICKS = 60;
	/** How long (ticks) they're out cold before they're carried off, and how long in all (they come to in the camp). */
	static final int DARK_TICKS = 60, OUT_TICKS = 140;
	/** How often (ticks) the downed are looked over for barbarians near by. */
	static final int LOOK_EVERY = 10;
	/** How long (ticks) a downed player with no camp to be taken to is let be before they're asked about again. */
	static final long NO_CAMP_TICKS = 200L;
	/** A goblin taker's gloat when it claims the downed and when it has them bound (lines of each), heard this far (blocks). */
	static final int CLAIM_LINES = 5, BIND_LINES = 5;
	static final double SAY_RANGE = 16.0;

	/** The march (Andy, 2026-12-03): how long it lasts at most (ticks), how near the camp's seat is there (blocks). */
	static final int MARCH_TICKS = 20 * 60 * 5;
	static final double MARCH_THERE = 10.0, MARCH_HOP = 24.0;
	/** A march that gets nowhere this long (ticks), this far (blocks), is finished in the black. */
	static final int MARCH_STUCK = 300;
	static final double MARCH_STUCK_MOVE = 1.5;
	/**
	 * How long the black lasts on the march (ticks): the line's time, then the eyes come open little by little on the
	 * captor's shoulder (Andy's picks, 2026-12-17; Powers' {@code CarriedOut}).
	 */
	static final int MARCH_OUT = 20 * 15;
	/** At most this much of the black is left once they're set down (ticks): at the camp, or dropped on the way. */
	static final int MARCH_TAIL = 60, DROPPED_TAIL = 40;
	/** How often (ticks) the footfalls of the march come through the black. */
	static final int MARCH_STEP = 11;

	/** One downed and claimed: since when (game time), who binds them, how long at it, and when the black began. */
	private static final class Claim {
		final long since;
		@Nullable Mob binder;
		int ticks;
		long darkSince = -1L;
		/** Carried off over the binder's shoulder to this camp (its id), or -1 (taken in the black as before). */
		int camp = -1;
		long stuckSince;
		@Nullable Vec3 stuckAt;

		Claim(long since) {
			this.since = since;
		}
	}

	private static final Map<UUID, Claim> CLAIMS = new HashMap<>();
	/** Downed players with no camp to be taken to → the game time to ask again. */
	private static final Map<UUID, Long> NO_CAMP = new HashMap<>();

	private TakenAlive() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TakenAlive::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			CLAIMS.clear();
			NO_CAMP.clear();
		});
	}

	/**
	 * Whether {@code mob} leaves the downed {@code body} for its camp to take: a barbarian, and a downed player a camp can take
	 * (claimed now if not yet). Asked by {@link Downed#holdsFire} (targets and blows) and Powers' executions.
	 */
	public static boolean spares(Mob mob, net.minecraft.world.entity.LivingEntity body) {
		return body instanceof ServerPlayer player && taker(mob) && claim(player, mob) != null;
	}

	/** {@code player}'s claim, made now by {@code by}'s camp (or the nearest) if they can be taken; null if they can't. */
	private static @Nullable Claim claim(ServerPlayer player, Mob by) {
		Claim claim = CLAIMS.get(player.getUUID());
		if (claim != null) {
			return claim;
		}
		if (!takeable(player)) {
			return null;
		}
		long now = player.level().getGameTime();
		Long retry = NO_CAMP.get(player.getUUID());
		if (retry != null && now < retry) {
			return null;
		}
		Faction camp = Captors.campOf(player.level().getServer(), by, player.blockPosition());
		if (camp == null || camp.fallen() || camp.seat() == null) {
			NO_CAMP.put(player.getUUID(), now + NO_CAMP_TICKS);
			return null;
		}
		NO_CAMP.remove(player.getUUID());
		claim = new Claim(now);
		CLAIMS.put(player.getUUID(), claim);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.taken_alive.claimed").withStyle(ChatFormatting.RED));
		gloat(by, "claim", CLAIM_LINES);
		return claim;
	}

	/** Down, alive and in the game, not already in chains or lying left for dead (those have their own ends). */
	private static boolean takeable(ServerPlayer player) {
		return player.isAlive() && !player.isSpectator() && !player.isCreative() && Downed.isDowned(player) && !StoryHard.shackled(player)
			&& !PowersCompat.waking(player);
	}

	/** Barbarians on their feet who could come for {@code player}: alive, thinking, not downed, on the same ground. */
	private static boolean able(Mob m, ServerPlayer player) {
		return m.isAlive() && !m.isNoAi() && !m.isBaby() && !m.isPassenger() && !Downed.isDowned(m) && m.level() == player.level()
			&& taker(m);
	}

	/**
	 * One who takes the downed alive: a camp's people ({@link Captors#barbarian}: every camp kind rides on the barbarian
	 * factions, so goblin villages, orc war camps, pirate coves and illager camps too), and (Andy, 2026-11-19: "goblins
	 * should enslave you too") any goblin, a village's scout or one run wild, who takes them to its village or the nearest camp.
	 */
	static boolean taker(Mob m) {
		return Captors.barbarian(m) || Captors.goblin(m);
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (CLAIMS.containsKey(player.getUUID()) || player.level().getGameTime() % LOOK_EVERY != 0L || !takeable(player)) {
				continue;
			}
			// (a barbarian near by, who sees them, claims them for the camp)
			Mob near = nearest(player, NEAR, m -> able(m, player) && m.hasLineOfSight(player));
			if (near != null) {
				claim(player, near);
			}
		}
		if (CLAIMS.isEmpty()) {
			NO_CAMP.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
			return;
		}
		for (Iterator<Map.Entry<UUID, Claim>> it = CLAIMS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Claim> entry = it.next();
			Claim claim = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			boolean dark = claim.darkSince >= 0L;
			if (player == null || !player.isAlive() || StoryHard.shackled(player) || (!dark && !takeable(player))) {
				// (got up, died, logged out, or already held: the claim lapses)
				it.remove();
				stand(claim);
				continue;
			}
			if (step(player, claim)) {
				it.remove();
				stand(claim);
			}
		}
	}

	/** One tick of taking {@code player}; true once it's over (taken, or it came to nothing). */
	private static boolean step(ServerPlayer player, Claim claim) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (claim.camp >= 0) {
			return march(level, player, claim, now);
		}
		if (claim.darkSince >= 0L) {
			if (now - claim.darkSince < DARK_TICKS) {
				return false;
			}
			carryOff(player, claim);
			return true;
		}
		if (now - claim.since < BIND_DELAY || player.isPassenger() || PowersCompat.isCarried(player)) {
			return false;
		}
		Mob binder = claim.binder;
		if (binder != null && (!able(binder, player) || binder.distanceToSqr(player) > BIND_RANGE * BIND_RANGE * 1.5)) {
			stand(claim);
			binder = null;
		}
		if (binder == null) {
			if (now % LOOK_EVERY != 0L) {
				return false;
			}
			binder = nearest(player, BIND_RANGE, m -> able(m, player) && CLAIMS.values().stream().noneMatch(c -> c.binder == m));
			if (binder == null) {
				return false;
			}
			claim.binder = binder;
			claim.ticks = 0;
		}
		if (binder.getTarget() == player) {
			binder.setTarget(null);
		}
		if (binder.distanceToSqr(player) > BIND_REACH * BIND_REACH) {
			binder.setShiftKeyDown(false);
			if (player.tickCount % 10 == 0) {
				binder.getNavigation().moveTo(player, 1.0);
			}
			return false;
		}
		binder.getNavigation().stop();
		binder.getLookControl().setLookAt(player.getX(), player.getY() + 0.2, player.getZ());
		binder.setShiftKeyDown(true);
		if (++claim.ticks % 20 == 0) {
			binder.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.8F, 0.7F);
		}
		if (claim.ticks < BIND_TICKS) {
			return false;
		}
		// (bound: a blow to the head, and the black)
		binder.setShiftKeyDown(false);
		gloat(binder, "bind", BIND_LINES);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.taken_alive.bound").withStyle(ChatFormatting.DARK_RED));
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.6F);
		// ((Andy, 2026-12-03) carried off for real: slung over the binder's shoulder and walked to the camp while they're out cold,
		// so allies can come after them; Powers' shoulder carry, and the black with the march heard through it)
		Faction camp = Captors.campOf(level.getServer(), binder, player.blockPosition());
		if (camp != null && !camp.fallen() && camp.seat() != null && PowersCompat.npcLift(binder, player)) {
			if (PowersCompat.sceneOut(player, "message.jaymoskingdoms.taken_alive.march", MARCH_OUT)) {
				claim.camp = camp.id();
				claim.darkSince = now;
				claim.stuckSince = now;
				claim.stuckAt = binder.position();
				hop(level, binder, camp.seat());
				return false;
			}
			PowersCompat.npcLetGo(binder);
		}
		if (!PowersCompat.knockOut(level, player, OUT_TICKS)) {
			// (without Powers' black: taken where they lie)
			carryOff(player, claim);
			return true;
		}
		claim.darkSince = now;
		return false;
	}

	/** A goblin taker crows over its catch, in its broken English ({@link Dialects#broken}); anyone else takes them in silence. */
	private static void gloat(Mob by, String when, int lines) {
		if (by.level() instanceof ServerLevel level && (Dialects.goblin(by) || Captors.goblin(by))) {
			Speech.say(level, by, Dialects.trBrood(Dialects.GOBLIN, "speech.jaymoskingdoms.taken_alive." + when + "." + level.getRandom().nextInt(lines)),
				Speech.YELLOW, SAY_RANGE);
		}
	}

	/** In the black: chained in the camp, stripped as one left for dead by them is. */
	private static void carryOff(ServerPlayer player, Claim claim) {
		Mob by = claim.binder;
		GlobalPos at = Captors.take(player, by);
		if (at == null) {
			JaymosKingdoms.LOGGER.info("{} was bound, but no camp stood to take them to", player.getScoreboardName());
			return;
		}
		ServerLevel to = player.level().getServer().getLevel(at.dimension());
		if (to == null) {
			return;
		}
		Vec3 spot = Vec3.atBottomCenterOf(at.pos());
		player.teleportTo(to, spot.x, spot.y, spot.z, Set.<net.minecraft.world.entity.Relative>of(), player.getRandom().nextFloat() * 360.0F, 0.0F, true);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
		// (Andy, 2026-12-08) wakes in the chains bandaged to their captors' standard, arrows out, two hearts and on their feet
		CaptiveCare.tendTaken(player, "captured");
		JaymosKingdoms.LOGGER.info("{} was taken alive by barbarians", player.getScoreboardName());
	}

	/**
	 * A tick of the march: the binder walks them to the camp over his shoulder, a hop at a time. There, they're chained as
	 * before ({@link #carryOff}); dropped on the way (he's struck down, set on, lets go) they lie downed where they fell,
	 * out of the black soon after, for anyone to bring round. A march that gets nowhere is finished in the black.
	 */
	private static boolean march(ServerLevel level, ServerPlayer player, Claim claim, long now) {
		Mob binder = claim.binder;
		Faction camp = Factions.get(level.getServer(), claim.camp);
		if (binder == null || PowersCompat.npcDragging(binder) != player) {
			dropped(level, player);
			return true;
		}
		if (binder.getTarget() != null || Comrades.target(binder) != null) {
			// set on: he drops them to fight
			PowersCompat.npcLetGo(binder);
			dropped(level, player);
			return true;
		}
		if (camp == null || camp.fallen() || camp.seat() == null) {
			PowersCompat.npcLetGo(binder);
			dropped(level, player);
			return true;
		}
		BlockPos seat = camp.seat();
		if (binder.blockPosition().closerThan(seat, MARCH_THERE) || now - claim.darkSince > MARCH_TICKS - 200) {
			PowersCompat.npcLetGo(binder);
			carryOff(player, claim);
			PowersCompat.setDownCarried(player, MARCH_TAIL);
			return true;
		}
		if (claim.stuckAt == null || binder.position().distanceTo(claim.stuckAt) > MARCH_STUCK_MOVE) {
			claim.stuckAt = binder.position();
			claim.stuckSince = now;
		} else if (now - claim.stuckSince > MARCH_STUCK) {
			// (stuck on the way: the rest of it happens in the black)
			PowersCompat.npcLetGo(binder);
			carryOff(player, claim);
			PowersCompat.setDownCarried(player, MARCH_TAIL);
			return true;
		}
		if (binder.getNavigation().isDone() || now % 100L == 0L) {
			hop(level, binder, seat);
		}
		if (now % MARCH_STEP == 0L) {
			// the footfalls and the breathing of the one carrying them, through the black (Powers' BlackoutHush lets these by)
			RandomSource random = player.getRandom();
			cue(player, SoundEvents.CAMEL_STEP, 0.35F, 1.3F + random.nextFloat() * 0.2F);
			if (random.nextInt(4) == 0) {
				cue(player, SoundEvents.PLAYER_BREATH, 0.5F, 0.7F);
			}
		}
		return false;
	}

	/**
	 * Dropped on the way (struck down, set on, struggled free): they lie where they fell, downed, the lids open as they were
	 * (still out cold, the black lifts soon after).
	 */
	private static void dropped(ServerLevel level, ServerPlayer player) {
		PowersCompat.setDownCarried(player, DROPPED_TAIL);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.taken_alive.dropped").withStyle(ChatFormatting.GRAY));
		JaymosKingdoms.LOGGER.info("{} was dropped on the way to the camp", player.getScoreboardName());
	}

	/** {@code m} walks a hop (at most {@link #MARCH_HOP} blocks) toward {@code to}. */
	private static void hop(ServerLevel level, Mob m, BlockPos to) {
		Vec3 way = Vec3.atBottomCenterOf(to).subtract(m.position());
		Vec3 next = way.length() <= MARCH_HOP ? Vec3.atBottomCenterOf(to) : m.position().add(way.normalize().scale(MARCH_HOP));
		if (!Loaded.made(level, BlockPos.containing(next))) {
			// (not loaded ahead: no path to plan; the stuck check finishes it in the black)
			return;
		}
		BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(next));
		m.getNavigation().moveTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 0.9);
	}

	/** {@code sound}, heard by {@code player} alone where they are, on the players' channel (through the black). */
	private static void cue(ServerPlayer player, net.minecraft.sounds.SoundEvent sound, float volume, float pitch) {
		player.connection.send(new net.minecraft.network.protocol.game.ClientboundSoundPacket(
			net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), SoundSource.PLAYERS, player.getX(), player.getY() + 1.0,
			player.getZ(), volume, pitch, player.getRandom().nextLong()));
	}

	/** The binder stands up again. */
	private static void stand(Claim claim) {
		if (claim.binder != null) {
			claim.binder.setShiftKeyDown(false);
			claim.binder = null;
		}
	}

	/** The nearest mob within {@code range} of {@code player} that {@code which} allows, or null. */
	private static @Nullable Mob nearest(ServerPlayer player, double range, java.util.function.Predicate<Mob> which) {
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(range), which)) {
			double d = m.distanceToSqr(player);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}
}
