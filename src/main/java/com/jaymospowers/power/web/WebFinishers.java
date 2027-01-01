package com.jaymospowers.power.web;

import com.jaymospowers.combat.HitStreak;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.finisher.ExecutionPicks;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.finisher.Finishers.Kind;
import com.jaymospowers.core.finisher.scene.Scene;
import com.jaymospowers.core.finisher.scene.Stage;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Knockout;
import com.jaymospowers.core.wounds.Mortality;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The web slinger's own finishers, bare-handed and out of the symbiote's suit (Andy's picks, 2027-01-01): fourteen moves two
 * bodies act out together ({@link com.jaymospowers.core.finisher.scene.WebScenes}), timed and filmed as any other execution
 * ({@link Finishers}). Shift and the left button kills, the right leaves them webbed up and out cold; it's the same move.
 * <ul>
 * <li>On anyone down or with their guard broken, and, for {@link HitStreak#READY} of the hit streak, on any foe on their
 * feet who isn't a boss.</li>
 * <li>The spot picks the move ({@link #pick}): up in the air, a wall to run up, something overhead to swing from, others
 * close by, behind them; else any of them, never the same twice running.</li>
 * <li>A few are there from the start and the rest come as the power grows ({@link #AT}). Each can be switched off on the
 * Within's Executions page ({@link ExecutionPicks#WEB}).</li>
 * </ul>
 * None of them is ever named on screen.
 */
public final class WebFinishers {
	/**
	 * When each comes: 0 to 4, that many of the power's abilities learned; 5 on, that many Mastery ranks past the last of
	 * them (5 is the first).
	 */
	private static final Map<Kind, Integer> AT = Map.ofEntries(
		Map.entry(Kind.W_DOUBLE_KICK, 0), Map.entry(Kind.W_OVER_THE_TOP, 0), Map.entry(Kind.W_FLYING_KNEE, 0), Map.entry(Kind.W_LEG_CATCH, 0),
		Map.entry(Kind.W_SLIDE, 1), Map.entry(Kind.W_FLASH_KICK, 1),
		Map.entry(Kind.W_VAULT, 2), Map.entry(Kind.W_WALL_FLIP, 2),
		Map.entry(Kind.W_WHIRL, 3), Map.entry(Kind.W_SWING_KICK, 3),
		Map.entry(Kind.W_UPPERCUT, 4), Map.entry(Kind.W_AIR_CATCH, 4),
		Map.entry(Kind.W_SHOULDERS, 5), Map.entry(Kind.W_HEEL, 6));
	/** How often the spot has its say, when it offers something of its own. */
	static final float SPOT_SHARE = 0.65F;
	/** How often someone already down is simply cocooned where they lie, as they always could be. */
	static final float COCOON_SHARE = 0.08F;
	/** Another foe this near counts as a crowd (blocks), and how near the whirl's and the slide's others are. */
	static final double CROWD = 4.5, WHIRL_REACH = 3.2, SLIDE_REACH = 4.5, SLIDE_WIDE = 1.1, SECOND = 5.0;
	/** What someone the whirl or the slide catches in passing takes. */
	static final float PASSING_DAMAGE = 3.0F;
	/** The bodies these are made for (blocks): about a person's size. */
	static final float TALL_LEAST = 1.3F, TALL_MOST = 2.45F, WIDE_MOST = 1.2F;
	/** How long the webbing holds on one left out cold, and through the move (ticks). */
	static final int SPARED_WEB = 600, HELD_WEB = 60;
	/** How loud one nobody saw coming is, beside the rest. */
	static final float QUIET = 0.35F;

	/** What each player did last (never the same twice running), and who's taken with the first at a doubled streak. */
	private static final Map<UUID, Kind> LAST = new HashMap<>();
	private static final Map<UUID, LivingEntity> TWO = new HashMap<>();
	/** Who the whirl or the slide has already caught this time. */
	private static final Map<UUID, Set<UUID>> CAUGHT = new HashMap<>();

	private WebFinishers() {
	}

	public static void register() {
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			LAST.remove(id);
			TWO.remove(id);
			CAUGHT.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LAST.clear();
			TWO.clear();
			CAUGHT.clear();
		});
	}

	// ---- who, and on whom --------------------------------------------------------------------------------------------------

	/** Whether {@code player}'s empty hands finish people this way: a web slinger, with no suit on to do it its own way. Either side. */
	public static boolean applies(Player player) {
		return com.jaymospowers.fight.FightModules.POWER_FINISHERS && player.getMainHandItem().isEmpty() && Powers.has(player, WebPower.INSTANCE)
			&& !WebExecutions.applies(player) && !player.isPassenger() && !player.isInWater();
	}

	/** Whether {@code body} is one these can be done to: a person's shape and about a person's size, and nobody's mount or boss. Either side. */
	public static boolean fits(LivingEntity body) {
		return BodyPlan.of(body) == BodyPlan.HUMANOID && !body.isBaby() && !body.isPassenger() && !body.isInWater() && !Mortality.boss(body)
			&& body.getDimensions(net.minecraft.world.entity.Pose.STANDING).height() >= TALL_LEAST
			&& body.getDimensions(net.minecraft.world.entity.Pose.STANDING).height() <= TALL_MOST && body.getBbWidth() <= WIDE_MOST;
	}

	/**
	 * Whether {@code player} has the streak for it on {@code body}, up and fighting: any foe on their feet but a boss. Someone who
	 * hasn't seen them yet is a quiet takedown's, and one far below a perch is strung up, so not those. Either side.
	 */
	public static boolean streak(Player player, LivingEntity body) {
		return applies(player) && standing(player, body);
	}

	/** Whether the streak's there and {@code body} is one it can be spent on, whatever {@code player} would do it with. Either side. */
	public static boolean standing(Player player, LivingEntity body) {
		return body instanceof Mob && HitStreak.count(player) >= HitStreak.READY && fits(body) && !Finishers.helpless(body)
			&& !Finishers.targeted(body) && !(body instanceof TamableAnimal tame && tame.isTame()) && !(body instanceof AbstractHorse)
			&& (body instanceof Enemy || body.getLastHurtByMob() == player || ((Mob) body).getTarget() == player)
			&& !(player.onGround() && player.getY() - body.getY() >= WebTakedowns.PERCH_DROP);
	}

	/** Whether {@code kind} has come to {@code player} yet. Server side. */
	public static boolean has(Player player, Kind kind) {
		int at = AT.getOrDefault(kind, 0);
		return player.isCreative() || (at <= Mastery.ALL ? Mastery.unlocked(player) >= at
			: Mastery.unlocked(player) >= Mastery.ALL && Mastery.rank(player) >= at - Mastery.ALL);
	}

	/** All fourteen, in the order they come. */
	public static List<Kind> all() {
		List<Kind> kinds = new ArrayList<>();
		for (Kind kind : Kind.values()) {
			if (AT.containsKey(kind)) {
				kinds.add(kind);
			}
		}
		kinds.sort(java.util.Comparator.comparingInt(AT::get));
		return kinds;
	}

	/** Those needing nothing but the two of them: no lines, no wall and nobody in the air (for a mob to do, {@code core/wounds/MobScenes}). */
	public static List<Kind> unaided() {
		return List.of(Kind.W_OVER_THE_TOP, Kind.W_FLASH_KICK, Kind.W_UPPERCUT, Kind.W_SHOULDERS, Kind.W_HEEL, Kind.W_SLIDE);
	}

	// ---- which -------------------------------------------------------------------------------------------------------------

	/** One that can be done here: the move, and its stage. */
	public record Choice(Kind kind, Stage stage) {
	}

	/**
	 * The move for this spot: one the place offers ({@link #SPOT_SHARE} of the time), else any of those {@code player} has,
	 * hasn't switched off and has room for, not the last one again if there's another. Null if none can be done here.
	 */
	public static @Nullable Choice pick(ServerPlayer player, LivingEntity body, boolean spare) {
		List<Kind> mine = new ArrayList<>();
		for (Kind kind : ExecutionPicks.web(player)) {
			if (all().contains(kind) && has(player, kind)) {
				mine.add(kind);
			}
		}
		List<Kind> spot = new ArrayList<>(List.of(Kind.W_WALL_FLIP, Kind.W_SWING_KICK));
		if (!others(player, body, CROWD).isEmpty()) {
			spot.add(Kind.W_WHIRL);
			spot.add(Kind.W_SLIDE);
		}
		Vec3 facing = Vec3.directionFromRotation(0.0F, body.yBodyRot);
		if (!Downed.isDowned(body) && facing.dot(player.position().subtract(body.position())) < 0.0) {
			spot.add(Kind.W_VAULT);
			spot.add(Kind.W_SHOULDERS);
		}
		return pick(player, body, spare, mine, spot);
	}

	/** Out of {@code mine}, with {@code spot} what this place offers: as {@link #pick(ServerPlayer, LivingEntity, boolean)} says, for anyone's. */
	public static @Nullable Choice pick(ServerPlayer player, LivingEntity body, boolean spare, List<Kind> mine, List<Kind> spot) {
		var random = player.getRandom();
		Collections.shuffle(mine, new java.util.Random(random.nextLong()));
		List<Kind> order = new ArrayList<>();
		if (random.nextFloat() < SPOT_SHARE) {
			mine.stream().filter(spot::contains).forEach(order::add);
		}
		mine.stream().filter(k -> !order.contains(k)).forEach(order::add);
		Kind last = LAST.get(player.getUUID());
		if (order.remove(last)) {
			order.add(last);
		}
		for (Kind kind : order) {
			Scene scene = Stage.scene(kind);
			Stage stage = scene == null ? null : Stage.lay(player, body, scene, spare);
			if (stage != null) {
				return new Choice(kind, stage);
			}
		}
		return null;
	}

	/** {@code choice} begun, and remembered as the last one {@code player} did. */
	public static void play(ServerLevel level, ServerPlayer player, LivingEntity body, Choice choice) {
		HitStreak.kept(player);
		LAST.put(player.getUUID(), choice.kind());
		Finishers.beginScene(level, player, body, choice.kind(), choice.stage());
	}

	/**
	 * {@code player}'s press on {@code body}: the move begun, if these are theirs to do and there's room for one. False, and
	 * nothing has happened, if not (whatever they'd have done before goes ahead).
	 */
	public static boolean begin(ServerLevel level, ServerPlayer player, LivingEntity body, boolean spare) {
		if (!applies(player) || !fits(body) || spare && !(body instanceof Mob && Knockout.chokeable(body))) {
			return false;
		}
		boolean standing = streak(player, body);
		if (!standing && !spare && Downed.isDowned(body) && level.getRandom().nextFloat() < COCOON_SHARE) {
			return false;
		}
		Choice choice = pick(player, body, spare);
		if (choice == null) {
			return false;
		}
		if (standing) {
			int have = HitStreak.count(player);
			boolean sweeps = choice.kind() == Kind.W_WHIRL || choice.kind() == Kind.W_SLIDE;
			LivingEntity second = have >= HitStreak.DOUBLE && sweeps ? nearest(player, body) : null;
			HitStreak.spend(player, second == null ? HitStreak.READY : HitStreak.DOUBLE);
			if (second != null) {
				TWO.put(player.getUUID(), second);
			}
		}
		play(level, player, body, choice);
		return true;
	}

	/** Whoever else is near {@code body} and no friend of {@code player}'s. */
	public static List<LivingEntity> others(ServerPlayer player, LivingEntity body, double near) {
		return player.level().getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(near), e -> e != body && e != player && e.isAlive()
			&& !Downed.isDowned(e) && !Finishers.targeted(e) && !(e instanceof TamableAnimal tame && tame.isTame())
			&& (e instanceof Enemy || e instanceof Mob mob && mob.getTarget() == player));
	}

	private static @Nullable LivingEntity nearest(ServerPlayer player, LivingEntity body) {
		return others(player, body, SECOND).stream().filter(e -> !Mortality.boss(e)).min(java.util.Comparator.comparingDouble(e -> e.distanceToSqr(body))).orElse(null);
	}

	// ---- beat by beat ------------------------------------------------------------------------------------------------------

	/** It begins. */
	public static void begun(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind) {
		CAUGHT.remove(player.getUUID());
		sound(level, player.position(), SoundEvents.PHANTOM_FLAP, kind.unseen() ? QUIET * 0.6F : 0.6F, 1.5F);
	}

	/** One tick of the move, {@code t}: the lines out, the webs on, and what it sweeps up on the way. */
	public static void tick(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int t, boolean present) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || stage == null) {
			return;
		}
		player.resetFallDistance();
		body.resetFallDistance();
		float loud = kind.unseen() ? QUIET : 1.0F;
		for (Scene.Line line : scene.lines) {
			if (t == (int) line.from()) {
				sound(level, player.getEyePosition(), SoundEvents.FISHING_BOBBER_THROW, loud * 0.9F, 1.7F);
				if (!line.up() && present) {
					WebTraps.ensnare(level, body, WebBall.SLOWNESS_AMPLIFIER, HELD_WEB, false);
				}
			}
			if (t >= line.from() && t <= line.to() && (present || line.up())) {
				Vec3 end = line.up() ? stage.at(0.0, stage.lift(), 0.0) : body.getBoundingBox().getCenter();
				WebStrikeLines.hands(player, (line.hands() & 1) != 0, (line.hands() & 2) != 0, end, line.up() ? -1 : body.getId());
			}
			if (t == (int) line.to() + 1) {
				WebStrikeLines.clear(player);
			}
		}
		if (kind == Kind.W_WHIRL && t >= 14 && t <= 35) {
			if (t % 5 == 0) {
				sound(level, player.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.8F, 0.7F + 0.02F * t);
			}
			whirl(level, player, body, stage, scene, t, WHIRL_REACH);
		}
		if (kind == Kind.W_SLIDE && t >= 8 && t <= 16) {
			slide(level, player, body, stage);
		}
		if (t == scene.kill + 2 && body.isAlive() && stage.spare() && !scene.held && Powers.has(player, WebPower.INSTANCE)) {
			Webbed.wrap(body, SPARED_WEB, 2);
		}
	}

	/** Whoever the body on the end of the lines goes through is thrown the way it's going. */
	static void whirl(ServerLevel level, ServerPlayer player, LivingEntity body, Stage stage, Scene scene, int t, double reach) {
		float[] key = scene.foe.sample(t, new float[Scene.CHANNELS]);
		Vec3 mark = stage.at(0.0, 0.0, 0.0), swung = stage.spot(key);
		Vec3 out = swung.subtract(mark).multiply(1.0, 0.0, 1.0).normalize();
		for (LivingEntity other : others(player, player, reach)) {
			Vec3 to = other.position().subtract(mark).multiply(1.0, 0.0, 1.0);
			if (other == body || to.length() > reach || to.normalize().dot(out) < 0.55 || !caught(player, other)) {
				continue;
			}
			// (round to the right, as it's swung)
			Vec3 along = new Vec3(-out.z, 0.0, out.x).scale(0.55).add(out.scale(0.25));
			passing(level, player, other, along);
		}
	}

	/** Anyone in line behind the first has their legs taken too. */
	private static void slide(ServerLevel level, ServerPlayer player, LivingEntity body, Stage stage) {
		for (LivingEntity other : others(player, body, SLIDE_REACH)) {
			double[] at = stage.on(other.getX(), other.getY(), other.getZ());
			if (other == body || at[0] < 0.5 || at[0] > SLIDE_REACH || Math.abs(at[2]) > SLIDE_WIDE || Math.abs(at[1]) > 1.0 || !caught(player, other)) {
				continue;
			}
			passing(level, player, other, stage.at(-0.15, 0.0, 0.0).subtract(stage.at(0.0, 0.0, 0.0)));
		}
	}

	/** Whether {@code other} hasn't been caught in passing yet this time (and now has). */
	public static boolean caught(ServerPlayer player, LivingEntity other) {
		return CAUGHT.computeIfAbsent(player.getUUID(), k -> new HashSet<>()).add(other.getUUID());
	}

	private static void passing(ServerLevel level, ServerPlayer player, LivingEntity other, Vec3 push) {
		passing(level, player, other, push, PASSING_DAMAGE);
	}

	/** {@code other}, in the way of it: hurt, and thrown along {@code push}. */
	public static void passing(ServerLevel level, ServerPlayer player, LivingEntity other, Vec3 push, float damage) {
		other.hurtServer(level, player.damageSources().playerAttack(player), damage);
		if (!other.isAlive()) {
			return;
		}
		if (!(other instanceof Mob mob) || Mortality.boss(other) || !KitchenCompat.throwLimp(mob, push.x, 0.3, push.z)) {
			other.push(push.x, 0.3, push.z);
			other.needsSync = true;
		}
		sound(level, other.position(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.8F);
	}

	/** One of its blows. {@code last}: the body coming down for good. */
	public static void blow(ServerLevel level, ServerPlayer player, LivingEntity body, Kind kind, int beat, boolean last) {
		Scene scene = Stage.scene(kind);
		Stage stage = Stage.of(player);
		if (scene == null || stage == null) {
			return;
		}
		Vec3 at = stage.spot(scene.foe.sample(beat, new float[Scene.CHANNELS])).add(0.0, last ? 0.2 : Scene.MIDDLE + 0.2, 0.0);
		float pitch = 0.9F + level.getRandom().nextFloat() * 0.2F, loud = kind.unseen() ? QUIET : 1.0F;
		if (!last) {
			struck(level, player, at, loud, pitch);
			return;
		}
		at = stage.landing(scene);
		if (scene.held) {
			// slapped up against it, and stuck
			sound(level, at, SoundEvents.SLIME_BLOCK_PLACE, loud, pitch * 0.7F);
			sound(level, at, SoundEvents.COBWEB_PLACE, loud * 1.2F, pitch * 0.6F);
			level.sendParticles(ParticleTypes.ITEM_COBWEB, at.x, at.y + Scene.MIDDLE, at.z, 24, 0.35, 0.6, 0.35, 0.04);
			Shakes.send(player, 0.5F, at);
			return;
		}
		landed(level, at, loud, pitch);
		if (Powers.has(player, WebPower.INSTANCE)) {
			level.sendParticles(ParticleTypes.ITEM_COBWEB, at.x, at.y + 0.3, at.z, 10, 0.4, 0.15, 0.4, 0.04);
		}
		if (kind.unseen()) {
			Shakes.send(player, 0.7F, at);
		} else {
			Shakes.around(level, at, 10.0, 0.7F);
		}
		LivingEntity second = TWO.remove(player.getUUID());
		if (second != null && second.isAlive() && second.level() == level && second.distanceTo(body) < SECOND * 2.0) {
			// (a doubled streak: the other goes the same way)
			if (stage.spare()) {
				if (Knockout.chokedOut(level, second, player.position())) {
					Webbed.wrap(second, SPARED_WEB, 2);
				}
			} else {
				Downed.execute(level, second, player);
			}
		}
	}

	/** A blow landing, at {@code at}. */
	public static void struck(ServerLevel level, ServerPlayer player, Vec3 at, float loud, float pitch) {
		sound(level, at, SoundEvents.PLAYER_ATTACK_STRONG, loud, pitch * 0.9F);
		sound(level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, loud * 0.8F, pitch);
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 8, 0.15, 0.15, 0.15, 0.25);
		Shakes.send(player, 0.6F, at);
	}

	/** A body down hard at {@code at}: the floor's own dust, and a thud under it. */
	public static void landed(ServerLevel level, Vec3 at, float loud, float pitch) {
		sound(level, at, SoundEvents.PLAYER_ATTACK_CRIT, loud, pitch * 0.75F);
		sound(level, at, SoundEvents.GENERIC_BIG_FALL, loud, pitch * 0.8F);
		BlockState floor = level.getBlockState(net.minecraft.core.BlockPos.containing(at.x, at.y - 0.2, at.z));
		if (!floor.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), at.x, at.y + 0.1, at.z, 24, 0.45, 0.05, 0.45, 0.12);
		}
	}

	/** It's over, played out or stopped. */
	public static void ended(ServerPlayer player) {
		WebStrikeLines.clear(player);
		TWO.remove(player.getUUID());
		CAUGHT.remove(player.getUUID());
	}

	public static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, Mth.clamp(pitch, 0.5F, 2.0F));
	}
}
