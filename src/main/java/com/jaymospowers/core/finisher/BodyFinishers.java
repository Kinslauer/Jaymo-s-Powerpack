package com.jaymospowers.core.finisher;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.power.web.SuitFinishers;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebPower;
import com.jaymospowers.rig.ArmFinishers;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Whose move a pair of empty hands makes, of those two bodies act out together ({@code scene/Scene}): the Octo Core's arms if
 * they're out ({@link ArmFinishers}), else the symbiote's tendrils if its suit is on ({@link SuitFinishers}), else the web
 * slinger's own ({@link WebFinishers}). Each has its own beats; this only sends them on.
 */
public final class BodyFinishers {
	/** Before anything else looks at a blow: the wounds take theirs as it's let through. */
	private static final Identifier HELD_PHASE = JaymosPowers.id("body_finisher_held");

	private BodyFinishers() {
	}

	static void register() {
		Together.register();
		ServerLivingEntityEvents.ALLOW_DAMAGE.addPhaseOrdering(HELD_PHASE, Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(HELD_PHASE, (victim, source, amount) -> !(source.getEntity() instanceof LivingEntity by)
			|| !(has(by, victim) && !Downed.finishing(victim) || has(victim, by)));
	}

	/**
	 * Whether {@code player} is doing one of these to {@code body}. Nothing else of theirs hurts it meanwhile (a symbiote's own
	 * tendrils lash at whatever's near, and would kill one who's to be spared, or set free), nor can it hurt them.
	 */
	private static boolean has(LivingEntity player, LivingEntity body) {
		Finishers.Finish finish = player instanceof ServerPlayer ? Finishers.of((Player)player) : null;
		return finish != null && finish.type().scene() && finish.target() == body.getId() && (finish.type().wild() || !Mortality.boss(body));
	}

	/** Whether {@code player} has any of these to spend a hit streak on. Either side. */
	public static boolean any(Player player) {
		return Powers.has(player, WebPower.INSTANCE) || SuitFinishers.applies(player) || ArmFinishers.applies(player);
	}

	/** Whether {@code player} has the streak for one of them on {@code body}, up and fighting ({@link WebFinishers#standing}). Either side. */
	public static boolean streak(Player player, LivingEntity body) {
		return WebFinishers.standing(player, body) && (WebFinishers.applies(player) || SuitFinishers.applies(player) || ArmFinishers.applies(player));
	}

	/** Whether what {@code player} would do to {@code body} is tear a symbiote off them: no killing, whichever click it is. */
	static boolean tears(ServerPlayer player, LivingEntity body) {
		return SuitFinishers.tears(player, body);
	}

	/** The move begun, whoever's it is; false, and nothing has happened, if none can be done here. */
	public static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare) {
		return SuitFinishers.tears(player, body) && SuitFinishers.begin(level, player, body, spare)
			|| ArmFinishers.begin(level, player, body, spare) || SuitFinishers.begin(level, player, body, spare) || WebFinishers.begin(level, player, body, spare);
	}

	// ---- the Within's Executions page ----------------------------------------------------------------------------------------

	/** All of them, the web's first. */
	static List<Kind> all() {
		List<Kind> out = new ArrayList<>(WebFinishers.all());
		out.addAll(SuitFinishers.ALL);
		out.addAll(ArmFinishers.ALL);
		return out;
	}

	/** Those {@code player}'s page shows: the web slinger's, a host's, the Octo Core's wearer's. */
	static List<Kind> listed(Player player) {
		List<Kind> out = new ArrayList<>();
		if (Powers.has(player, WebPower.INSTANCE)) {
			out.addAll(WebFinishers.all());
		}
		if (SuitFinishers.host(player)) {
			out.addAll(SuitFinishers.ALL);
		}
		if (ArmFinishers.wears(player)) {
			out.addAll(ArmFinishers.ALL);
		}
		return out;
	}

	/** What {@code kind} still waits for ({@link ExecutionPicks.Option#lock}), or empty. */
	static String lock(Player player, Kind kind) {
		return kind.suit() ? SuitFinishers.has(player, kind) ? "" : ExecutionPicks.BOND_LOCK
			: kind.arms() ? ArmFinishers.has(player, kind) ? "" : ExecutionPicks.RIG_LOCK : WebFinishers.has(player, kind) ? "" : ExecutionPicks.WEB_LOCK;
	}

	// ---- beat by beat --------------------------------------------------------------------------------------------------------

	static void begun(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		if (kind.suit()) {
			SuitFinishers.begun(level, player, kind);
		} else if (kind.arms()) {
			ArmFinishers.begun(level, player);
		} else {
			WebFinishers.begun(level, player, body, kind);
		}
	}

	static void tick(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int t, boolean present) {
		player.resetFallDistance();
		body.resetFallDistance();
		if (kind.together()) {
			Together.tick(level, player, kind, t);
		} else if (kind.wild()) {
			Wilds.tick(level, body, kind, t);
		}
		if (kind.suit()) {
			SuitFinishers.tick(level, player, body, kind, t);
		} else if (kind.arms()) {
			ArmFinishers.tick(level, player, body, kind, t);
		} else {
			WebFinishers.tick(level, player, body, kind, t, present);
		}
	}

	static void blow(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int beat, boolean last) {
		if (kind.together()) {
			Together.blow(level, player, body, kind, beat, last);
		} else if (kind.wild()) {
			Wilds.blow(level, player, body, kind, beat, last);
		} else if (kind.suit()) {
			SuitFinishers.blow(level, player, body, kind, beat, last);
		} else if (kind.arms()) {
			ArmFinishers.blow(level, player, body, kind, beat, last);
		} else {
			WebFinishers.blow(level, player, body, kind, beat, last);
		}
	}

	static void ended(ServerPlayer player, LivingEntity body) {
		WebFinishers.ended(player);
		SuitFinishers.ended(player);
		Together.ended(player);
	}
}
