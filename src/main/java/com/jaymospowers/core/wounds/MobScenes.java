package com.jaymospowers.core.wounds;

import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.power.web.WebExecutions;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebInhabit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The web slinger's and the symbiote's own finishers, done to you (Andy's picks, 2027-01-01: "but only ever while you are at 1
 * heart or otherwise almost dead"): people a symbiote has taken use its tendrils, and people gifted with the Web their feet.
 * On a player lying downed they're instead of the mob's usual execution, and on one still standing with {@link #LAST} health
 * or less they begin the moment it's within {@link #REACH}.
 * <p>
 * {@link MobExecutions} runs them as it does its others: any blow on it breaks it off, and so does mashing your way out
 * ({@link com.jaymospowers.core.finisher.ExecutionLock}). Drawn and filmed as a player's are ({@code client/finisher/ScenePose}).
 */
final class MobScenes {
	/** One heart. */
	static final float LAST = 2.0F;
	/** How near it must come to one still on their feet (blocks). */
	static final double REACH = 2.8;
	/** Ticks before they land that the body is really put there. */
	private static final int SET_DOWN = 4;
	private static final List<Kind> SUIT = List.of(Kind.Y_WHIRL, Kind.Y_CRASH, Kind.Y_SPIKES, Kind.Y_PIN);

	/** One it has picked, and where. */
	record Choice(Kind kind, Stage stage) {
	}

	private MobScenes() {
	}

	/** Whether {@code mob} is one who does these: a person with a symbiote on them, or the Web theirs. */
	static boolean does(Mob mob) {
		boolean host = WebInhabit.isHost(mob) && WebInhabit.humanoid(mob);
		return (host || WebInhabit.webUser(mob)) && !mob.isBaby() && WebFinishers.fits(mob) && com.jaymospowers.fight.FightModules.POWER_FINISHERS;
	}

	/** Whether {@code player}, still on their feet, is as good as dead. */
	static boolean nearlyDead(ServerPlayer player) {
		return player.getHealth() <= LAST && player.onGround() && !player.isPassenger() && !player.isSleeping() && !player.isInWater()
			&& !com.jaymospowers.core.Carry.isCarried(player) && !Downed.isDowned(player) && !Finishers.busy(player) && !Finishers.targeted(player) && WebFinishers.fits(player)
			&& !com.jaymospowers.core.finisher.ExecutionLock.locked(player);
	}

	/** What {@code mob} does to {@code victim} here, or null if it does none of these or there's no room for any. */
	static @Nullable Choice pick(Mob mob, LivingEntity victim) {
		if (!(victim instanceof ServerPlayer) || !does(mob) || !WebFinishers.fits(victim)) {
			return null;
		}
		List<Kind> kinds = new ArrayList<>(WebInhabit.isHost(mob) ? SUIT : WebFinishers.unaided());
		Collections.shuffle(kinds, new Random(mob.getRandom().nextLong()));
		for (Kind kind : kinds) {
			Stage stage = Stage.lay(mob, victim, Stage.scene(kind), false);
			if (stage != null) {
				return new Choice(kind, stage);
			}
		}
		return null;
	}

	/** It begins, drawn by everyone off the two attachments a player's has. */
	static void begin(ServerLevel level, Mob mob, LivingEntity victim, Choice choice) {
		mob.setAttached(Stage.ON, choice.stage());
		mob.setAttached(Finishers.FINISHING, new Finishers.Finish(choice.kind().ordinal(), level.getGameTime(), victim.getId(), Finishers.pace(choice.kind(), true), true));
		Finishers.root(victim, true);
		victim.stopUsingItem();
		WebFinishers.sound(level, mob.position(), choice.kind().suit() ? SoundEvents.SLIME_JUMP : SoundEvents.PHANTOM_FLAP, 0.9F, choice.kind().suit() ? 0.6F : 1.4F);
	}

	/** The move's own tick now (-1: it isn't in one). */
	static int at(ServerLevel level, Mob mob) {
		Finishers.Finish finish = Finishers.of(mob);
		return finish == null ? -1 : Math.min((int) finish.at(level.getGameTime(), 0.0F), finish.type().length);
	}

	/** The tick after the kill: on its feet again and where the move leaves it. True once it's played out. */
	static boolean over(ServerLevel level, Mob mob) {
		int t = at(level, mob);
		if (t >= 0) {
			walk(mob, t);
		}
		return t < 0 || t >= Finishers.of(mob).type().length;
	}

	/** Moved along under what's drawn, at floor height, so it's standing where the move ends when it does. */
	private static void walk(Mob mob, int t) {
		Stage stage = Stage.of(mob);
		if (stage != null) {
			Vec3 at = stage.spot(stage.key(Stage.scene(Finishers.of(mob).type()).me, t));
			mob.setPos(at.x, mob.getY(), at.z);
		}
		mob.getNavigation().stop();
		mob.setDeltaMovement(0.0, Math.min(0.0, mob.getDeltaMovement().y), 0.0);
	}

	/** One of its ticks. */
	static void tick(ServerLevel level, Mob mob, LivingEntity victim, int t) {
		Finishers.Finish finish = Finishers.of(mob);
		Stage stage = Stage.of(mob);
		if (finish == null || stage == null) {
			return;
		}
		Kind kind = finish.type();
		Scene scene = Stage.scene(kind);
		victim.resetFallDistance();
		walk(mob, t);
		if (victim instanceof ServerPlayer player && t < kind.kill()) {
			player.setDeltaMovement(0.0, Math.min(0.0, player.getDeltaMovement().y), 0.0);
			if (t == kind.kill() - Math.max(2, Mth.ceil(SET_DOWN * finish.pace()))) {
				Vec3 at = stage.landing(scene);
				player.teleportTo(level, at.x, at.y, at.z, java.util.Set.of(), player.getYRot(), player.getXRot(), false);
			}
		}
		if (kind.suit() && t > 8 && t < kind.kill() && t % 7 == 0) {
			WebFinishers.sound(level, mob.position(), SoundEvents.SLIME_SQUISH, 0.8F, 0.6F);
		}
		for (int beat : kind.beats) {
			if (beat == t && beat != kind.kill()) {
				Vec3 at = stage.spot(stage.key(scene.foe, t)).add(0.0, Scene.MIDDLE, 0.0);
				WebFinishers.sound(level, at, kind == Kind.Y_SPIKES ? SoundEvents.TRIDENT_HIT : SoundEvents.PLAYER_ATTACK_STRONG, 1.0F, 0.8F);
				com.jaymospowers.core.BladeBlood.blunt(victim, 6.0F);
				level.broadcastDamageEvent(victim, level.damageSources().mobAttack(mob));
				hit(victim, mob, 1.2F);
			}
		}
	}

	/** The last of it: down hard, and that's the end of them. */
	static void kills(ServerLevel level, Mob mob, LivingEntity victim) {
		Finishers.Finish finish = Finishers.of(mob);
		Stage stage = Stage.of(mob);
		if (finish == null || stage == null) {
			return;
		}
		Scene scene = Stage.scene(finish.type());
		Vec3 at = stage.landing(scene);
		DownedLie.layAs(victim, scene.faceUp, stage.yaw() + scene.headWay);
		WebFinishers.landed(level, at, 1.0F, 0.9F);
		if (finish.type().suit()) {
			WebFinishers.sound(level, at, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0F, 0.75F);
		}
		com.jaymospowers.core.BladeBlood.blunt(victim, 12.0F);
		Shakes.around(level, at, 10.0, 0.9F);
		level.broadcastDamageEvent(victim, level.damageSources().mobAttack(mob));
		hit(victim, mob, MobExecutions.KILL_SHAKE);
		if (victim instanceof ServerPlayer player) {
			UltimateFilm.afterDeath(player, UltimateFilm.CUTS, MobExecutions.AFTER_TICKS, mob.getBoundingBox().getCenter(), mob);
		}
		Downed.execute(level, victim, mob);
	}

	private static void hit(LivingEntity victim, Mob mob, float shake) {
		if (victim instanceof ServerPlayer player) {
			Shakes.send(player, shake, mob.position());
		}
	}

	/** It's over, played out or broken off. */
	static void end(Mob mob, @Nullable LivingEntity victim) {
		if (mob.removeAttached(Stage.ON) == null) {
			return;
		}
		mob.removeAttached(Finishers.FINISHING);
		if (victim != null) {
			Finishers.root(victim, false);
			if (victim.isAlive()) {
				DownedLie.laidNoMore(victim);
			}
		}
	}
}
