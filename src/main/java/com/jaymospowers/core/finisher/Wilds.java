package com.jaymospowers.core.finisher;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.finisher.scene.WildScenes;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.SuitFinishers;
import com.jaymospowers.power.web.WebExecutions;
import com.jaymospowers.power.web.WebFinishers;
import com.jaymospowers.power.web.WebMuzzle;
import java.util.Set;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ambient.Bat;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A web slinger's bare-handed finishers on what isn't a person's shape or size (Andy's picks, 2027-01-01), suit on or not:
 * <ul>
 * <li>something flying is yanked out of the air on both lines and smashed on the ground;</li>
 * <li>a wolf (or anything like one) is ridden down and pinned, and its jaws webbed shut: spared, it lies there so muzzled,
 * and can't bite till the web gives ({@link WebMuzzle});</li>
 * <li>a ravager, a giant or a boss is climbed: on to its back, beaten from there, and off it as it falls. A boss takes the
 * heavy blow any finisher is to it, and reels; the last of those brings it down.</li>
 * </ul>
 * When: as on anyone, on one down or with its guard broken, or for {@link HitStreak#READY} of the hit streak (never a boss).
 * Fliers and beasts have no guard worth breaking, so those are also there for the taking once they're {@link #WEAK}; a bat
 * always is. Asked with the rest of what a spot offers ({@link Ambushes#plan}), acted out in {@link WildScenes}.
 */
public final class Wilds {
	/** At this share of its health or less a flier or a beast can simply be taken. */
	static final float WEAK = 0.5F;
	/** How far off a flier can be caught, and how high over your feet it must be (blocks). */
	static final double YANK_REACH = 12.0, YANK_LOW = 0.9;
	/** The widest and tallest a flier is hauled down, and a beast ridden (blocks). */
	static final float FLIER_WIDE = 1.6F, FLIER_TALL = 1.5F, BEAST_WIDE = 1.45F, BEAST_TALL = 1.6F;
	/** How big a big one is: this tall and at least so wide, or this wide and at least so tall (blocks); and the tallest it's climbed. */
	static final float TALL = 2.5F, TALL_WIDE = 0.8F, WIDE = 1.3F, WIDE_TALL = 1.8F, TOO_TALL = 9.0F;
	/** How high its shoulders are, standing like a man or on all fours (shares of its height). */
	static final float SHOULDERS = 0.8F, BACK = 0.72F;
	/** A big one this far off the ground (blocks) is out of reach, and how much further than an arm it can be. */
	static final double HOVER = 1.2, LEAP = 1.5;
	/** How many of the power's abilities each needs learned first. */
	static final int YANK_AT = 1, RIDE_AT = 2, CLIMB_AT = 3;
	/** What's ridden down besides a wolf, by a word of its name. */
	private static final Set<String> BEASTS = Set.of("wolf", "warg", "worg", "hound", "hyena", "jackal", "coyote", "dingo");

	private Wilds() {
	}

	/** The one of these there is to do to {@code body} here, or null. Either side; cheapest looks first. */
	static Ambushes.@Nullable Plan plan(Player player, Mob body, boolean spare) {
		if (!FightModules.EXECUTIONS || !player.getMainHandItem().isEmpty() || !player.onGround() || body.isPassenger() || body.isVehicle() && !big(body)
			|| body instanceof TamableAnimal tame && tame.isTame() || body instanceof AbstractHorse horse && horse.isTamed() || body.isInWater()
			|| Carry.isCarried(body) || Finishers.targeted(body) || !(WebFinishers.applies(player) || SuitFinishers.applies(player))) {
			return null;
		}
		boolean boss = Mortality.boss(body);
		if (!boss && flier(body)) {
			return learned(player, YANK_AT) && ready(player, body, true) ? of(Kind.F_YANK, yank(player, body, spare)) : null;
		}
		if (!boss && beast(body)) {
			return learned(player, RIDE_AT) && player.isWithinEntityInteractionRange(body, Finishers.SLACK) && ready(player, body, true)
				? of(Kind.F_RIDE, Stage.lay(player, body, WildScenes.of(Kind.F_RIDE.name()), spare)) : null;
		}
		if (!(boss && spare) && big(body) && learned(player, CLIMB_AT) && player.isWithinEntityInteractionRange(body, LEAP) && ready(player, body, false)) {
			boolean reels = boss && body.getHealth() > body.getMaxHealth() * Finishers.BOSS_SHARE + 0.5F;
			Kind kind = BodyPlan.of(body) == BodyPlan.HUMANOID || body.getBbHeight() > body.getBbWidth() * 1.6F ? reels ? Kind.F_CLIMB_REEL : Kind.F_CLIMB
				: reels ? Kind.F_MOUNT_REEL : Kind.F_MOUNT;
			return of(kind, climb(player, body, kind, spare));
		}
		return null;
	}

	private static Ambushes.@Nullable Plan of(Kind kind, @Nullable Stage stage) {
		return stage == null ? null : new Ambushes.Plan(kind, stage, null);
	}

	private static boolean learned(Player player, int abilities) {
		return player.isCreative() || Mastery.unlocked(player) >= abilities;
	}

	/** Whether it can be finished now: down, broken, paid for with a streak, or ({@code weak} counts) hurt enough. */
	private static boolean ready(Player player, Mob body, boolean weak) {
		if (Finishers.finishable(player, body)) {
			// (one lying there already isn't climbed)
			return weak || !Finishers.incapacitated(body);
		}
		return foe(player, body) && (streak(player, body) || weak && (body instanceof Bat || body.getHealth() <= body.getMaxHealth() * WEAK));
	}

	private static boolean streak(Player player, Mob body) {
		return HitStreak.count(player) >= HitStreak.READY && !Mortality.boss(body);
	}

	private static boolean foe(Player player, Mob body) {
		return body instanceof Enemy || body instanceof Bat || body.getTarget() == player || body.getLastHurtByMob() == player;
	}

	private static boolean flier(Mob body) {
		return (body instanceof Phantom || body instanceof Bat || body instanceof Vex || BodyPlan.of(body) == BodyPlan.FLYER) && !body.onGround()
			&& body.getBbWidth() <= FLIER_WIDE && body.getBbHeight() <= FLIER_TALL;
	}

	private static boolean beast(Mob body) {
		if (body.isBaby() || body.getBbWidth() > BEAST_WIDE || body.getBbHeight() > BEAST_TALL) {
			return false;
		}
		if (body instanceof Wolf) {
			return true;
		}
		if (BodyPlan.of(body) != BodyPlan.QUADRUPED) {
			return false;
		}
		for (String word : BuiltInRegistries.ENTITY_TYPE.getKey(body.getType()).getPath().split("_")) {
			if (BEASTS.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** A ravager, a giant, a big boss: bigger than any man, with something to hold on to. */
	private static boolean big(Mob body) {
		float wide = body.getBbWidth(), tall = body.getBbHeight();
		return (tall >= TALL && wide >= TALL_WIDE || wide >= WIDE && tall >= WIDE_TALL) && tall <= TOO_TALL && !(body instanceof EnderDragon) && !(body instanceof Slime);
	}

	// ---- the stages ------------------------------------------------------------------------------------------------------------

	/** From where you stand to where it hangs in the air, and room to bring it down in front of you. */
	private static @Nullable Stage yank(Player player, Mob body, boolean spare) {
		Scene scene = WildScenes.of(Kind.F_YANK.name());
		double dx = body.getX() - player.getX(), dz = body.getZ() - player.getZ(), flat = Math.sqrt(dx * dx + dz * dz), up = body.getY() - player.getY();
		if (up < YANK_LOW || body.distanceTo(player) > YANK_REACH || !player.hasLineOfSight(body)) {
			return null;
		}
		float yaw = flat < 0.2 ? player.getYRot() : (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		Stage stage = new Stage(player.getX(), player.getY(), player.getZ(), yaw, (float) up, 0.0F, (float) (flat - Stage.GAP), false, 0.0F, 0.0F, spare);
		return stage.roomFor(player.level(), player, scene.me, 4.0F, scene.length, true) && stage.roomFor(player.level(), body, scene.foe, scene.kill - 3.0F, scene.kill, true)
			? stage : null;
	}

	/** Its own size is the stage's ({@link WildScenes}): it stays where it stands, and there must be room to get up on it and off behind. */
	private static @Nullable Stage climb(Player player, Mob body, Kind kind, boolean spare) {
		Scene scene = WildScenes.of(kind.name());
		double floor = Stage.floor(player.level(), body, body.position(), HOVER);
		if (Double.isNaN(floor)) {
			return null;
		}
		boolean stands = kind == Kind.F_CLIMB || kind == Kind.F_CLIMB_REEL;
		double dx = body.getX() - player.getX(), dz = body.getZ() - player.getZ();
		float yaw = dx * dx + dz * dz < 1.0E-4 ? player.getYRot() : (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		float half = body.getBbWidth() * 0.5F, shoulders = body.getBbHeight() * (stands ? SHOULDERS : BACK);
		Vec3 mark = body.position().subtract(Vec3.directionFromRotation(0.0F, yaw).scale(Stage.GAP + half));
		Stage stage = new Stage(mark.x, floor, mark.z, yaw, shoulders, 0.0F, half, false, 0.0F, 0.0F, spare);
		return stage.roomFor(player.level(), player, scene.me, 8.0F, scene.length, true) ? stage : null;
	}

	// ---- beat by beat ----------------------------------------------------------------------------------------------------------

	/** About to begin: the streak spent, if that's what it's for. */
	static void begins(ServerPlayer player, Mob body) {
		boolean weak = (flier(body) || beast(body)) && (body instanceof Bat || body.getHealth() <= body.getMaxHealth() * WEAK);
		if (!Finishers.finishable(player, body) && !weak) {
			HitStreak.spend(player, HitStreak.READY);
		}
	}

	/** One tick of it, {@code t}: whatever it is does nothing else meanwhile. */
	static void tick(ServerLevel level, LivingEntity body, Kind kind, int t) {
		if (t % 5 == 1 && body.isAlive()) {
			DarktideStatus.stun(body, 12);
		}
		if (body instanceof Mob mob) {
			mob.getNavigation().stop();
			mob.setDeltaMovement(Vec3.ZERO);
		}
		if (kind == Kind.F_RIDE) {
			if (t == 22 || t == 26 || t == 30) {
				WebFinishers.sound(level, body.position(), SoundEvents.COBWEB_PLACE, 0.9F, 1.1F);
			}
			if (t == 24) {
				WebMuzzle.put(body);
			} else if (t == 19 && body instanceof Mob mob) {
				mob.playAmbientSound();
			}
		} else if (kind != Kind.F_YANK && (t == 22 || t == 34) && body instanceof Mob mob) {
			mob.playAmbientSound();
		}
	}

	/** One of its blows. {@code last}: it comes down. */
	static void blow(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int beat, boolean last) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || stage == null) {
			return;
		}
		float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F;
		Vec3 me = stage.spot(stage.key(scene.me, beat)), foe = stage.spot(stage.key(scene.foe, beat)), floor = new Vec3(foe.x, stage.y(), foe.z);
		switch (kind) {
			case F_YANK -> {
				WebFinishers.landed(level, floor, 1.0F, pitch);
				WebFinishers.sound(level, floor, SoundEvents.MACE_SMASH_GROUND, 0.8F, pitch);
				BladeBlood.blunt(body, 8.0F);
				Shakes.around(level, floor, 10.0, 0.8F);
			}
			case F_RIDE -> {
				if (!last) {
					WebFinishers.landed(level, floor, 0.8F, pitch);
					Shakes.send(player, 0.6F, floor);
				} else {
					WebFinishers.sound(level, floor, stage.spare() ? SoundEvents.COBWEB_PLACE : SoundEvents.SKELETON_HURT, 1.0F, 0.6F * pitch);
					Shakes.send(player, 0.4F, floor);
				}
			}
			default -> {
				if (!last) {
					WebFinishers.struck(level, player, me.add(stage.at(-0.5, 0.6, 0.0).subtract(stage.at(0.0, 0.0, 0.0))), 1.0F, pitch * 0.9F);
					BladeBlood.blunt(body, 5.0F);
					level.broadcastDamageEvent(body, player.damageSources().playerAttack(player));
				} else if (kind == Kind.F_MOUNT || kind == Kind.F_CLIMB) {
					// (down it comes: a tall one's whole length ahead of where it stood)
					Vec3 down = kind == Kind.F_CLIMB ? floor.subtract(stage.at(body.getBbHeight() * 0.5, 0.0, 0.0).subtract(stage.at(0.0, 0.0, 0.0))) : floor;
					WebFinishers.landed(level, down, 1.2F, 0.7F * pitch);
					WebFinishers.sound(level, down, SoundEvents.MACE_SMASH_GROUND_HEAVY, 1.0F, 0.7F * pitch);
					WebExecutions.quake(level, player, down.x, down.y, down.z);
					Shakes.around(level, down, 14.0, 1.2F);
				} else {
					WebFinishers.sound(level, floor, SoundEvents.RAVAGER_STUNNED, 1.0F, 0.7F * pitch);
					Shakes.around(level, floor, 12.0, 0.8F);
				}
			}
		}
	}
}
