package com.jaymospowers.rig;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.Knockout;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Opening;
import com.jaymospowers.power.web.WebExecutions;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebTendrils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Octo Core's arms' finishers, with them out and your own hands empty (Andy's picks, 2027-01-01): whoever it is lifted
 * and hammered into the ground, three times; or once round with every arm out, and whoever's near goes with them. Acted out
 * in {@code scene/SuitScenes}, the arms drawn on them by {@code client/rig/RigOctoClient}.
 * <p>
 * On whom and when is {@link WebFinishers}'. And from a grab (Andy: "you should be able to do this from a grab, slamming them
 * repeatedly if it would kill"): with somebody in the arms, the same held click hammers them from there, over and over if that
 * would be the end of them ({@link #lethal}), once if it wouldn't ({@link RigOcto#hammer}).
 */
public final class ArmFinishers {
	public static final List<Kind> ALL = List.of(Kind.O_HAMMER, Kind.O_SPIN);
	/** How many times they go into the ground, and what one of those does on its own. */
	static final int SLAMS = 3;
	/** How far the arms reach on the way round (blocks), and what they do to whoever they meet. */
	static final double SPIN_REACH = 4.2;
	static final float SPIN_BLOW = 7.0F;
	/** The ticks the arms are going round on, out of the scene's. */
	static final int ROUND_FROM = 13, ROUND_TO = 25;
	/** With nobody else near, how often it's the turn and not the hammering. */
	static final float ALONE = 0.25F;
	static final double CROWD = 4.0;

	private ArmFinishers() {
	}

	public static boolean wears(Player player) {
		return RigOcto.wears(player);
	}

	/** Whether {@code player}'s arms finish people: out, working and theirs to use, and nothing in the hands. Either side. */
	public static boolean applies(Player player) {
		return FightModules.POWER_FINISHERS && player.getMainHandItem().isEmpty() && RigOcto.out(player) && RigOctoArms.upperWorks(player)
			&& !player.isPassenger() && !player.isInWater() && !(player instanceof ServerPlayer && RigOctoChip.disobeys(player));
	}

	/** Whether {@code kind} has come to {@code player} yet: with the skewer and the pinwheel, which they're cousins of. Either side. */
	public static boolean has(Player player, Kind kind) {
		return player.isCreative() || Rig.level(player) >= (kind == Kind.O_SPIN ? RigOcto.PINWHEEL_LEVEL : RigOcto.SKEWER_LEVEL);
	}

	private static int cost(Kind kind) {
		return kind == Kind.O_SPIN ? RigOcto.PINWHEEL_COST : RigOcto.SKEWER_COST;
	}

	/** {@code player}'s press on {@code body}, as {@link WebFinishers#begin}. */
	public static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare) {
		if (!applies(player) || !WebFinishers.fits(body) || spare && !(body instanceof Mob && Knockout.chokeable(body))) {
			return false;
		}
		List<Kind> mine = new ArrayList<>();
		for (Kind kind : ExecutionPicks.web(player)) {
			if (kind.arms() && has(player, kind) && (player.isCreative() || Rig.power(player) >= cost(kind))) {
				mine.add(kind);
			}
		}
		boolean crowd = !WebFinishers.others(player, body, CROWD).isEmpty();
		if (!crowd && mine.size() > 1 && level.getRandom().nextFloat() >= ALONE) {
			mine.remove(Kind.O_SPIN);
		}
		WebFinishers.Choice choice = WebFinishers.pick(player, body, spare, mine, crowd ? List.of(Kind.O_SPIN) : List.of());
		if (choice == null || !RigOcto.pay(player, cost(choice.kind()))) {
			return false;
		}
		if (WebFinishers.standing(player, body)) {
			HitStreak.spend(player, HitStreak.READY);
		}
		RigOcto.release(player);
		WebFinishers.play(level, player, body, choice);
		return true;
	}

	// ---- from a grab -------------------------------------------------------------------------------------------------------

	/** Whoever {@code player}'s arms have hold of in front of them, or null. Either side. */
	public static @Nullable LivingEntity inGrip(Player player) {
		if (!RigOcto.out(player)) {
			return null;
		}
		if (player.level().getEntity(RigOcto.heldId(player)) instanceof LivingEntity held) {
			return held;
		}
		WebTendrils.Grips grips = WebTendrils.machine(player) ? player.getAttached(WebTendrils.GRIPS) : null;
		if (grips == null) {
			return null;
		}
		return player.level().getEntity(grips.right()) instanceof LivingEntity right ? right : player.level().getEntity(grips.left()) instanceof LivingEntity left ? left : null;
	}

	/** Whether {@code body} is in {@code player}'s arms and could be hammered from there. Either side. */
	public static boolean offers(Player player, LivingEntity body) {
		return applies(player) && body.isAlive() && inGrip(player) == body && WebFinishers.fits(body) && !Carry.isCarried(body) && !Finishers.targeted(body)
			&& !(body instanceof TamableAnimal tame && tame.isTame());
	}

	/** Whether {@code body}, in the arms, would be left out cold by it: only one who'd otherwise be dead. Either side. */
	public static boolean offersSpare(Player player, LivingEntity body) {
		return offers(player, body) && body instanceof Mob && Knockout.chokeable(body) && lethal(player, body);
	}

	/** Whether hammering {@code body} would be the end of them: down or broken already, or with no more left in them than it does. Either side. */
	public static boolean lethal(Player player, LivingEntity body) {
		return Finishers.helpless(body) || Opening.broken(body) || body.getHealth() <= SLAMS * RigOcto.SLAM_DAMAGE * RigActives.levelDamage(player);
	}

	/** {@code body}, in {@code player}'s arms, hammered from there: till they're dead (or cold), or the once. */
	public static void fromGrip(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare) {
		Scene scene = Stage.scene(Kind.O_HAMMER);
		Stage stage = null;
		if (lethal(player, body) && scene != null) {
			// (held up off the floor as they are, the stage is laid as if they stood where they're held)
			Vec3 ahead = Vec3.directionFromRotation(0.0F, player.getYRot()).scale(Stage.GAP);
			stage = Stage.lay(player, body, player.position().add(ahead), true, scene, spare);
		}
		RigOcto.release(player);
		if (stage != null) {
			WebFinishers.play(level, player, body, new WebFinishers.Choice(Kind.O_HAMMER, stage));
		} else if (!spare) {
			RigOcto.hammer(player, body);
		}
	}

	// ---- beat by beat ------------------------------------------------------------------------------------------------------

	public static void begun(ServerLevel level, ServerPlayer player) {
		WebFinishers.ended(player);
		player.removeAttached(RigMoves.MOVE);
		WebFinishers.sound(level, player.position(), SoundEvents.PISTON_EXTEND, 0.8F, 1.1F);
	}

	public static void tick(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int t) {
		Stage stage = Stage.of(player);
		if (stage == null) {
			return;
		}
		if (kind == Kind.O_HAMMER) {
			if (t == 4) {
				WebFinishers.sound(level, body.position(), SoundEvents.IRON_DOOR_CLOSE, 0.8F, 1.5F);
			} else if (t == 7 || t == 21 || t == 35) {
				WebFinishers.sound(level, player.position(), SoundEvents.PISTON_EXTEND, 0.8F, 0.8F);
			}
			return;
		}
		if (t == ROUND_FROM) {
			WebFinishers.sound(level, player.position(), SoundEvents.PISTON_EXTEND, 1.0F, 1.3F);
		}
		if (t >= ROUND_FROM && t <= ROUND_TO) {
			if (t % 4 == 1) {
				WebFinishers.sound(level, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, 0.6F);
			}
			round(level, player, body, stage, (t - ROUND_FROM) / (double) (ROUND_TO - ROUND_FROM));
		}
	}

	/** Everyone the arms have come to by this much of the way round (0 to 1, from straight ahead, to the right) is thrown off them. */
	private static void round(ServerLevel level, ServerPlayer player, LivingEntity body, Stage stage, double share) {
		Vec3 mark = stage.at(0.0, 0.0, 0.0);
		for (LivingEntity other : WebFinishers.others(player, player, SPIN_REACH)) {
			double[] at = stage.on(other.getX(), other.getY(), other.getZ());
			double way = (Math.toDegrees(Math.atan2(at[2], at[0])) + 360.0) % 360.0;
			if (other == body || Math.hypot(at[0], at[2]) > SPIN_REACH || Math.abs(at[1]) > 2.0 || way > share * 360.0 || !WebFinishers.caught(player, other)) {
				continue;
			}
			Vec3 out = other.position().subtract(mark).multiply(1.0, 0.0, 1.0).normalize();
			WebFinishers.passing(level, player, other, out.scale(1.0).add(new Vec3(-out.z, 0.0, out.x).scale(0.4)), SPIN_BLOW * RigActives.levelDamage(player));
			WebFinishers.sound(level, other.position(), SoundEvents.ANVIL_LAND, 0.35F, 1.5F);
		}
	}

	/** One of its blows. {@code last}: the body coming down for good. */
	public static void blow(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int beat, boolean last) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || stage == null) {
			return;
		}
		float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F;
		if (kind == Kind.O_SPIN && !last) {
			Vec3 at = stage.spot(scene.foe.sample(beat, new float[Scene.CHANNELS])).add(0.0, Scene.MIDDLE, 0.0);
			WebFinishers.struck(level, player, at, 1.0F, pitch);
			WebFinishers.sound(level, at, SoundEvents.ANVIL_LAND, 0.4F, 1.4F);
			return;
		}
		Vec3 spot = stage.spot(scene.foe.sample(beat, new float[Scene.CHANNELS])), at = new Vec3(spot.x, stage.y(), spot.z);
		WebFinishers.landed(level, at, 1.0F, pitch);
		if (kind == Kind.O_HAMMER) {
			WebFinishers.sound(level, at, last ? SoundEvents.MACE_SMASH_GROUND_HEAVY : SoundEvents.MACE_SMASH_GROUND, 1.0F, pitch * 0.85F);
			WebExecutions.quake(level, player, at.x, at.y, at.z);
		}
		Shakes.around(level, at, 10.0, last ? 0.9F : 0.6F);
	}
}
