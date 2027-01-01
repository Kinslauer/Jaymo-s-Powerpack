package com.jaymospowers.power.zfighter;

import com.jaymospowers.past.Cases;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * What one of the Patrol says when they're asked about work. Andy (2026-12-31): "When i landed to do a warrant with a patrolman, I asked him about
 * work, and the lines were not accurate." It went by nothing but your pin, so the partner who'd flown you down offered you anything you needed
 * "before I head off". Now it goes by why they're here and where the job stands:
 * <ul>
 * <li>your partner, or one of your two, speaks of the case you're on: the flight still to come, which way whoever it is went to ground, that they're
 * close, that it's come to blows, that they've given up, or that there's nothing on;</li>
 * <li>somebody else's partner or squad says whose they are; one on post, on guard, at a bout, or down with a warrant or a question says that;</li>
 * <li>one after a band or a tyrant says so while it's still going, and is only on the way home once it's done.</li>
 * </ul>
 */
final class PatrolWork {
	// ---- tuning ----
	/** Ways to say each thing. */
	static final int LINES = 3;
	private static final String KEY = "talk.jaymospowers.patrol.work.";

	private PatrolWork() {
	}

	/** Whether {@code man} came along with {@code player}: their partner, or one of their two. */
	static boolean with(ServerPlayer player, LivingEntity man) {
		return ZFighterPatrolBeats.partnerOf(player) == man || PatrolSquad.with(player, man);
	}

	/** What {@code man} says of his work to {@code player}; null when he's on his way home, or came for them, and his old greetings are right. */
	static @Nullable Component line(ServerPlayer player, LivingEntity man) {
		if (with(player, man)) {
			return ours(player, man);
		}
		ZFighterPatrol.Visit visit = man.getAttached(ZFighterPatrol.VISIT);
		ZFighterPatrol.Cause cause = visit == null ? ZFighterPatrol.Cause.NONE : visit.cause();
		UUID target = visit == null ? null : visit.target().orElse(null);
		boolean you = player.getUUID().equals(target);
		if (cause == ZFighterPatrol.Cause.ARREST) {
			return say(man, you ? "warrant" : "serving");
		}
		if (ZFighterPatrol.wanted(player)) {
			return say(man, "wanted");
		}
		return switch (cause) {
			case PARTNER -> {
				ServerPlayer officer = target == null ? null : player.level().getServer().getPlayerList().getPlayer(target);
				yield officer == null || you ? say(man, "waits") : say(man, "partnered", officer.getDisplayName());
			}
			case SQUAD -> say(man, "squad");
			case POST -> say(man, PatrolPost.desk(man) && ZFighterPatrol.member(player) ? "desk" : "post");
			case GUARD -> say(man, "guard");
			case SPAR -> say(man, "spar");
			case CALLED -> say(man, "called");
			case ASK, ENLIST -> say(man, "calling");
			case RECRUIT -> you ? null : say(man, "calling");
			// (an officer's asked to lend a hand; anybody else gets his old word on the band)
			case PURSUIT -> chasing(man) && ZFighterPatrol.member(player) ? say(man, "pursuit") : null;
			case SHOWDOWN -> target != null && man.level().getEntity(target) instanceof LivingEntity tyrant && tyrant.isAlive() ? say(man, "showdown") : null;
			// (ARREST has had its say above)
			case NONE, ARREST -> null;
		};
	}

	/** Whether {@code man} came after a band that's still about; once it's beaten his job's done, and he says so. */
	static boolean chasing(LivingEntity man) {
		ZFighterPatrol.Visit visit = man.getAttached(ZFighterPatrol.VISIT);
		UUID band = visit == null || visit.cause() != ZFighterPatrol.Cause.PURSUIT ? null : visit.target().orElse(null);
		return band != null && !ZFighterRaiders.raiders(band).isEmpty();
	}

	/** Whether {@code player} has a warrant or a case open, to be asked how it's going. */
	static boolean working(ServerPlayer player) {
		return PatrolCases.of(player) != null || Cases.stands(player) != null;
	}

	/** The one who's with {@code player}, on the job the two of them are on. */
	private static Component ours(ServerPlayer player, LivingEntity man) {
		if (PatrolStart.waiting(player)) {
			return say(man, "ready");
		}
		Cases.Stand stand = Cases.stands(player);
		PatrolCases.Case warrant = PatrolCases.of(player);
		if (warrant != null && (stand == null || player.level().dimension() == warrant.level)) {
			// a warrant out on the far worlds, while they're on that world or have no other
			return say(man, player.level().dimension() != warrant.level ? "elsewhere" : warrant.confronted ? "face" : warrant.tracked ? "tracks" : warrant.lead ? "lead" : "ask",
				warrant.wanted());
		}
		if (stand == null) {
			return say(man, "quiet");
		}
		return stand.names() == null ? say(man, stand.at()) : say(man, stand.at(), stand.names());
	}

	/** What {@code man} says as {@code player} turns to them, if they came along together; null for anyone else. */
	static @Nullable Component opening(ServerPlayer player, LivingEntity man) {
		if (ZFighterPatrolBeats.partnerOf(player) == man) {
			return ZFighterPatrolBeats.partnerGreets(player, man);
		}
		return PatrolSquad.with(player, man) ? say(man, "squad_open") : null;
	}

	private static Component say(LivingEntity man, String what, Object... args) {
		return Component.translatable(KEY + what + "." + man.getRandom().nextInt(LINES), args);
	}
}
