package com.jaymospowers.power.zfighter;

import com.jaymospowers.past.Cases;
import com.jaymospowers.past.PastChanges;
import com.jaymospowers.past.PastVisits;
import com.jaymospowers.power.zfighter.farwatch.FarwatchJoining;
import com.jaymospowers.power.zfighter.farwatch.hold.HoldHearing;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Patrol on days gone by (Andy's pick, 2026-12-29: "pairs patrol past days, wreck something big there and they come for you even if you're one of
 * them"). Go into one, and there may be two of them walking it, who'll have a word as you pass. Wreck {@link #BIG} blocks of what stood there and they come
 * for you, whether they were about or not. They don't kill you: beaten, you're put out of the day with nothing from it, and come to in the
 * Farwatch's hearing room to answer for it ({@link HoldHearing}).
 */
public final class PatrolDays {
	// ---- tuning ----
	/** Whether two are about, how far off they start and how near they keep (blocks), and how often they walk on (ticks). */
	private static final float ABOUT = 0.5F;
	private static final double FROM = 34.0, OFF = 28.0, COMES = 16.0, HAILS = 12.0;
	private static final int EVERY = 20, WALKS = 300, STAYS = 24000, LINES = 3;
	/** So much of what stood there wrecked, and they come. */
	static final int BIG = 150;
	/** What they stop at (health). */
	private static final float LEFT = 4.0F;

	/** One day somebody's in: who's about, whether they've had their word, how much of it may be wrecked before they come, and who they're after. */
	private static final class Beat {
		final boolean about;
		@Nullable PathfinderMob man;
		boolean hailed;
		int most = BIG, walked;
		@Nullable UUID after;

		Beat(boolean about) {
			this.about = about;
		}
	}

	private static final Map<ResourceKey<Level>, Beat> BEATS = new HashMap<>();

	private PatrolDays() {
	}

	static void forget() {
		BEATS.clear();
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % EVERY != 0 || !PastVisits.any() && BEATS.isEmpty()) {
			return;
		}
		for (ResourceKey<Level> day : PastVisits.LEVELS) {
			ServerLevel level = server.getLevel(day);
			Beat beat = BEATS.get(day);
			if (level == null || level.players().isEmpty()) {
				if (beat != null) {
					if (beat.man != null && level != null) {
						PatrolPost.goes(level, beat.man);
					}
					BEATS.remove(day);
				}
				continue;
			}
			if (beat == null) {
				BEATS.put(day, beat = new Beat(level.getRandom().nextFloat() < ABOUT));
			}
			walks(level, beat, now);
		}
	}

	private static void walks(ServerLevel level, Beat beat, int now) {
		ServerPlayer near = level.players().stream().filter(p -> p.isAlive() && !p.isSpectator() && !p.isCreative()).min(java.util.Comparator.comparingDouble(
			p -> beat.man == null ? 0.0 : p.distanceToSqr(beat.man))).orElse(null);
		if (near == null) {
			return;
		}
		if (beat.after == null && !Cases.burning(near) && PastChanges.wrecked(level) >= beat.most) {
			beat.after = near.getUUID();
			HoldHearing.ready(level.getServer());
			if (beat.man != null) {
				PatrolPost.goes(level, beat.man);
				beat.man = null;
			}
		}
		if (beat.man == null || beat.man.isRemoved()) {
			beat.man = beat.about || beat.after != null ? comes(level, near, beat.after == null ? FROM : COMES) : null;
			if (beat.man != null && beat.after != null) {
				ZFighterKingdoms.say(beat.man, Component.translatable("talk.jaymospowers.patrol.days.comes." + beat.man.getRandom().nextInt(LINES)), 0xFFFFFFFF, 48.0);
			}
			return;
		}
		if (beat.after != null) {
			if (!near.getUUID().equals(beat.after)) {
				// (whoever they came for has gone)
				beat.after = null;
				beat.most = PastChanges.wrecked(level) + BIG;
			}
			return;
		}
		if (!beat.hailed && beat.man.distanceTo(near) < HAILS && beat.man.hasLineOfSight(near)) {
			beat.hailed = true;
			boolean ours = ZFighterPatrol.member(near) || FarwatchJoining.joined(near);
			ZFighterKingdoms.say(beat.man, Component.translatable("talk.jaymospowers.patrol.days." + (ours ? "ours." : "hail.") + beat.man.getRandom().nextInt(LINES)), 0xFFFFFFFF, 24.0);
		}
		if (now - beat.walked > WALKS) {
			beat.walked = now;
			BlockPos to = spot(level, near.position(), OFF);
			if (to != null) {
				PatrolPost.moves(beat.man, to);
			}
		}
	}

	private static @Nullable PathfinderMob comes(ServerLevel level, ServerPlayer near, double off) {
		BlockPos at = spot(level, near.position(), off);
		return at == null ? null : PatrolPost.guard(level, Vec3.atBottomCenterOf(at), near.getYRot() + 180.0F, PatrolSquad.LEADS, 1, STAYS);
	}

	private static @Nullable BlockPos spot(ServerLevel level, Vec3 by, double off) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 6; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			BlockPos at = ZFighterSpace.surface(level, Mth.floor(by.x + Math.cos(a) * off), Mth.floor(by.z + Math.sin(a) * off));
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/** Whoever {@code man}, on a day gone by, has come for, or null. */
	static @Nullable ServerPlayer after(PathfinderMob man) {
		Beat beat = BEATS.isEmpty() ? null : BEATS.get(man.level().dimension());
		return beat == null || beat.man != man || beat.after == null ? null : man.level().getPlayerByUUID(beat.after) instanceof ServerPlayer player && player.isAlive() ? player : null;
	}

	/** {@code man} goes for {@code player}, and has them out of the day once they're beaten. */
	static void fights(ServerLevel level, PathfinderMob man, ServerPlayer player) {
		if (player.getHealth() - ZFighterPatrol.PUNCH <= LEFT && man.distanceTo(player) <= ZFighterPatrol.REACH) {
			ZFighterKingdoms.say(man, Component.translatable("talk.jaymospowers.patrol.days.out"), 0xFFFFFFFF, 24.0);
			BEATS.get(level.dimension()).after = null;
			BEATS.get(level.dimension()).most = PastChanges.wrecked(level) + BIG;
			// (they come to in the Farwatch's hearing room, and answer for it there: with nobody to hear it, one of theirs has it written down)
			int wrecked = PastChanges.wrecked(level);
			boolean heard = HoldHearing.sits(level.getServer());
			if (!heard && ZFighterPatrol.member(player)) {
				ZFighterPatrol.written(player);
			}
			PastVisits.back(player, true);
			if (heard) {
				HoldHearing.calls(player, wrecked);
			}
			return;
		}
		ZFighterPatrol.fight(level, man, player, ZFighterPatrol.PUNCH);
	}
}
