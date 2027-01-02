package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.HeavyBlood;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.core.brawl.SoftBreak;
import com.jaymospowers.core.brawl.Spectacle;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.wounds.Bleeding;
import com.jaymospowers.core.wounds.BodyPart;
import com.jaymospowers.fight.Seize;
import com.jaymospowers.power.gravity.GravityWeight;
import com.jaymospowers.power.nanite.server.BreakCheck;
import com.jaymospowers.power.zfighter.ZFighterImpact;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the {@link GravitasMove}s do, for a player of the Solmeri blood ({@link GravitasKit}) and for the Solmeri themselves
 * ({@link #npc}). The shapes and numbers are baranhan's Viltrumite's (ported with their leave,
 * {@code licenses/viltrumite/PERMISSION.md}) at half its strength (Andy's pick, 2026-12-24), drawn with our own effects: no
 * Viltrumite animation, model or sound comes with them.
 * <p>
 * Every move is thrown at a {@code strength}, 0.1 to 1: a player's is a tenth until the move is practised
 * ({@link GravitasKit#strength}), one of the Solmeri's is by their standing. The harm scales with it in full; how far a move
 * reaches and how hard it throws scale from 0.4 up ({@link #REACH_FLOOR}), so a new move still lands somewhere; the hardest block
 * it breaks is {@link #HARDEST} times it. Blocks only break where the thrower could break them by hand (a player:
 * {@link BreakCheck}), and for one of the Solmeri only with {@code mobGriefing} on; nothing that holds anything ever breaks.
 */
public final class GravitasActs {
	// ---- tuning: Viltrumite's numbers, halved ----
	/** A blow's base harm: Viltrumite's player base is 19. */
	static final float BASE = 9.5F;
	/** The hardest block a move at full strength breaks (iron is 5, obsidian 50), and how many it breaks at most. */
	static final float HARDEST = 10.0F;
	static final int MOST_BLOCKS = 48;
	/** A share of what slams into the next wall when thrown: the harm the throw did. */
	static final float SLAM = 0.25F;
	/** The least share of reach and throw a move has, however new. */
	static final float REACH_FLOOR = 0.4F;
	/** Sonic Punch: harm (times base) standing and at full flight speed, throw, the cone's length (Viltrumite 9, halved). */
	static final float PUNCH = 2.0F, PUNCH_FLYING = 3.0F, PUNCH_THROW = 2.25F, PUNCH_THROW_FLYING = 2.75F;
	static final double PUNCH_CONE = 4.5, PUNCH_CONE_FLYING = 1.5;
	/** Gravitas flight's fastest (blocks a tick), for how much of the flight goes into a punch. */
	static final double TOP_SPEED = 0.66;
	/** Dash: its ticks, its push in the air and on the ground, its harm (times base) and shove. */
	static final int DASH_TICKS = 5;
	static final double DASH_AIR = 2.0, DASH_GROUND = 1.0;
	static final float DASH_HARM = 0.5F, DASH_SHOVE = 0.9F;
	/** Barrage: the wind-up, a punch every so many ticks, how long it can be held, each punch's harm (times base; every one lands), its shove. */
	static final int BARRAGE_WIND = 5, BARRAGE_EVERY = 3, BARRAGE_MOST = 80;
	static final float BARRAGE_HARM = 0.35F, BARRAGE_SHOVE = 0.1F;
	/** Fully practised, the punch it ends on: its harm (times base) and how fast it sends them. */
	static final float BARRAGE_LAST = 1.0F, BARRAGE_SENDS = 1.9F;
	/** Lethal Chop: harm (times base), its sweep's radius, shove. */
	static final float CHOP = 1.75F, CHOP_SHOVE = 0.33F;
	static final double CHOP_RADIUS = 3.75;
	/** Super Speed: speed added (Viltrumite adds 1.05 to a walk of 0.1), step height added, the harm of running into someone. */
	static final double SPEED = 0.525, STEP = 0.9;
	static final float SPEED_HARM = 2.5F, SPEED_SHOVE = 0.75F, SPEED_TIRE = 0.05F;
	/** Thunderclap: ticks the wave runs, how far it goes a tick, its width at the start and end, harm (times base), throw out and up. */
	static final int CLAP_TICKS = 10;
	static final double CLAP_STEP = 3.0, CLAP_WIDE = 3.0, CLAP_WIDER = 7.0, CLAP_OUT = 1.25, CLAP_UP = 0.6;
	static final float CLAP = 1.0F, CLAP_TEARS = 0.25F;
	/** Sky Breaker: how long until it starts to build, how long it builds, the pull's reach at no build and full (halved), harm. */
	static final int SKY_START = 10, SKY_BUILD = 64;
	static final double SKY_NEAR = 4.0, SKY_FAR = 8.0, SKY_PULL = 0.6, SKY_PULL_FULL = 1.4, SKY_THROW = 3.0, SKY_THROW_FULL = 7.0;
	static final float SKY = 3.0F, SKY_FULL = 8.0F, SKY_GUARD = 2.0F;

	static final Identifier SPEED_ID = JaymosPowers.id("gravitas_super_speed"), STEP_ID = JaymosPowers.id("gravitas_super_speed_step");

	/** One who used a move: what goes on with them now. */
	private static final class Live {
		final long[] ready = new long[GravitasMove.all().length];
		@Nullable GravitasMove holding;
		int held;
		float holdStrength;
		int dash;
		float dashStrength;
		Vec3 dashWay = Vec3.ZERO;
		final Set<LivingEntity> dashHit = new HashSet<>();
		boolean speed;
		float speedStrength;
		/** Sky Breaker's catch: who, and where each hangs in the air before them. */
		final Map<LivingEntity, Vec3> caught = new LinkedHashMap<>();
	}

	/** A Thunderclap's wave running along the ground. */
	private record Clap(LivingEntity by, ServerLevel level, Vec3 from, Vec3 way, float strength, Set<LivingEntity> hit, int[] age) {
	}

	private static final Map<LivingEntity, Live> LIVE = new WeakHashMap<>();
	private static final List<Clap> CLAPS = new ArrayList<>();

	private GravitasActs() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			CLAPS.clear();
		});
	}

	// ---- starting and letting go ------------------------------------------------------------------------------------

	/** The ticks until {@code user} may throw {@code move} again; 0 if now. */
	static long waiting(LivingEntity user, GravitasMove move) {
		Live live = LIVE.get(user);
		return live == null ? 0L : Math.max(0L, live.ready[move.ordinal()] - user.level().getGameTime());
	}

	/** Whether {@code user} is holding a held move down now. */
	public static boolean holding(LivingEntity user) {
		Live live = LIVE.get(user);
		return live != null && live.holding != null;
	}

	/**
	 * {@code user} throws {@code move} at {@code strength}: true if it went (a held move has started). Its wait starts now, or once
	 * a held move is let go.
	 */
	static boolean use(ServerLevel level, LivingEntity user, GravitasMove move, float strength) {
		// (Kingdoms' scourge: the gold fails at its pulses, and is gone for good from one who died with it)
		if (SolmereArms.failing(user)) {
			return false;
		}
		Live live = LIVE.computeIfAbsent(user, u -> new Live());
		long now = level.getGameTime();
		if (now < live.ready[move.ordinal()] || live.holding != null || ChargedPunch.winding(user)) {
			return false;
		}
		if ((Boulders.holding(user) || NeckGrab.holding(user)) && move != GravitasMove.GRAB && move != GravitasMove.DASH && move != GravitasMove.SUPER_SPEED) {
			// (the hands are full)
			return false;
		}
		boolean went = switch (move) {
			case SONIC_PUNCH -> punch(level, user, strength);
			case DASH -> dash(level, user, live, strength);
			case GRAB -> grab(user, strength);
			case LETHAL_CHOP -> chop(level, user, strength);
			case SUPER_SPEED -> speed(level, user, live, strength);
			case THUNDERCLAP -> clap(level, user, strength);
			case BARRAGE, SKY_BREAKER -> {
				live.holding = move;
				live.held = 0;
				live.holdStrength = strength;
				live.caught.clear();
				yield true;
			}
		};
		if (went && !move.held) {
			live.ready[move.ordinal()] = now + move.wait;
		}
		return went;
	}

	/** {@code move} can't be thrown again for {@code wait} ticks (a charged punch is Sonic Punch's key and takes up its wait). */
	static void spent(LivingEntity user, GravitasMove move, int wait) {
		LIVE.computeIfAbsent(user, u -> new Live()).ready[move.ordinal()] = user.level().getGameTime() + wait;
	}

	/** {@code user} let go of {@code move}'s key: a held move finishes. */
	static void release(ServerLevel level, LivingEntity user, GravitasMove move) {
		Live live = LIVE.get(user);
		if (live != null && live.holding == move) {
			finish(level, user, live);
		}
	}

	private static void finish(ServerLevel level, LivingEntity user, Live live) {
		GravitasMove move = live.holding;
		if (move == null) {
			return;
		}
		if (move == GravitasMove.SKY_BREAKER) {
			skyBreak(level, user, live);
		} else if (move == GravitasMove.BARRAGE && live.held > BARRAGE_WIND + BARRAGE_EVERY * 3 && GravitasKit.perfected(user, move)) {
			lastPunch(level, user, live.holdStrength);
		}
		live.holding = null;
		live.caught.clear();
		live.ready[move.ordinal()] = level.getGameTime() + move.wait;
	}

	/** {@code user} is gone, dead or stopped: everything they had running stops, Super Speed too. */
	static void stop(LivingEntity user) {
		ChargedPunch.stop(user);
		Live live = LIVE.remove(user);
		if (live != null && live.speed) {
			unspeed(user);
		}
	}

	/** Whether {@code user} has Super Speed on. */
	static boolean fast(LivingEntity user) {
		Live live = LIVE.get(user);
		return live != null && live.speed;
	}

	// ---- the Solmeri ------------------------------------------------------------------------------------------------

	/** How many of the moves their gold has reached each standing throws: ordinary, warrior, ruler (Andy: "ordinary, warriors more, ruler all"). */
	static final int[] KNOWS = {3, 5, 8};
	/** How hard each standing throws them (a ruler's fists are the hardest of their people). */
	static final float[] NPC_STRENGTH = {0.45F, 0.65F, 1.0F};
	/** One in this many of their fighting steps, a move; and how close a foe must be for the close ones. */
	static final int NPC_EVERY = 30;
	static final double NPC_CLOSE = 4.0, NPC_FAR = 14.0;
	/** How long they hold a held move down. */
	static final int NPC_BARRAGE = 30, NPC_SKY = 40;

	/** On a Solmeri's fighting step against {@code foe}: now and then one of the moves their gold has reached, in place of a blast. */
	public static void npc(ServerLevel level, Mob mob, LivingEntity foe, int standing) {
		if (standing < 0 || standing >= KNOWS.length || !foe.isAlive()) {
			return;
		}
		Live live = LIVE.get(mob);
		if (live != null && live.holding != null) {
			// a held move: they aim it, and let go when it has built
			mob.getLookControl().setLookAt(foe, 60.0F, 60.0F);
			int hold = live.holding == GravitasMove.BARRAGE ? NPC_BARRAGE : NPC_SKY;
			if (live.held >= hold || live.holding == GravitasMove.BARRAGE && mob.distanceTo(foe) > NPC_CLOSE + 1.0) {
				finish(level, mob, live);
			}
			return;
		}
		if (mob.getRandom().nextInt(WholeGold.on(mob) ? Math.max(1, NPC_EVERY / 2) : NPC_EVERY) != 0) {
			// (twice as often with the gold over the whole of them)
			return;
		}
		int reach = SolmereArms.reach(mob);
		List<GravitasMove> known = new ArrayList<>();
		for (GravitasMove move : GravitasMove.all()) {
			if (move.npc && move.reach <= Math.max(reach, 0) && known.size() < KNOWS[standing]) {
				known.add(move);
			}
		}
		double gap = mob.distanceTo(foe);
		List<GravitasMove> fit = new ArrayList<>();
		for (GravitasMove move : known) {
			boolean close = gap <= NPC_CLOSE;
			boolean fits = switch (move) {
				case DASH -> gap > NPC_CLOSE && gap < NPC_FAR;
				case THUNDERCLAP -> gap < NPC_FAR && Math.abs(foe.getY() - mob.getY()) < 3.0;
				case SKY_BREAKER -> gap < SKY_NEAR;
				default -> close;
			};
			if (fits && waiting(mob, move) == 0L) {
				fit.add(move);
			}
		}
		if (fit.isEmpty()) {
			return;
		}
		GravitasMove move = fit.get(mob.getRandom().nextInt(fit.size()));
		mob.lookAt(foe, 180.0F, 180.0F);
		mob.getLookControl().setLookAt(foe, 180.0F, 180.0F);
		use(level, mob, move, NPC_STRENGTH[standing] * Solmeri.harder(mob));
	}

	// ---- the moves ----------------------------------------------------------------------------------------------------

	/** Sonic Punch: everyone in a cone ahead takes it and flies; blocks in its nearer half break. */
	private static boolean punch(ServerLevel level, LivingEntity user, float strength) {
		double fast = flying(user) ? Mth.clamp(user.getDeltaMovement().length() / TOP_SPEED, 0.0, 1.0) : 0.0;
		float harm = BASE * (PUNCH + PUNCH_FLYING * (float)fast) * strength;
		double reach = reach(strength);
		double length = (PUNCH_CONE + PUNCH_CONE_FLYING * fast * 3.0) * reach;
		float throwing = (float)((PUNCH_THROW + PUNCH_THROW_FLYING * fast) * reach);
		Vec3 eye = user.getEyePosition(), way = user.getLookAngle().normalize();
		swing(user, InteractionHand.MAIN_HAND);
		boolean landed = false;
		for (LivingEntity target : cone(level, user, eye, way, length, 1.0 + fast)) {
			landed |= strike(level, user, target, harm, way.scale(throwing).add(0.0, 0.25, 0.0), true);
		}
		breakCone(level, user, eye, way, length * 0.5, strength);
		Vec3 at = eye.add(way.scale(1.5));
		AirFx.ring(level, at, way, (float)(1.0 + 1.5 * reach));
		AirFx.blast(level, eye.add(way.scale(Math.min(length, 3.0))), (float)(0.8 + reach));
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.4F, 0.6F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.4F + 0.5F * (float)reach, 1.6F);
		Shakes.around(level, at, 12.0, 0.3F + 0.8F * (float)reach);
		practised(user, GravitasMove.SONIC_PUNCH, landed);
		return true;
	}

	/** Dash: a burst along the look, through whoever is in the way and the blocks it can. */
	private static boolean dash(ServerLevel level, LivingEntity user, Live live, float strength) {
		live.dash = DASH_TICKS;
		live.dashStrength = strength;
		live.dashWay = user.getLookAngle().normalize();
		live.dashHit.clear();
		AirFx.vanish(level, user.position().add(0.0, user.getBbHeight() * 0.5, 0.0));
		level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 0.9F, 0.7F);
		return true;
	}

	private static void dashTick(ServerLevel level, LivingEntity user, Live live) {
		live.dash--;
		double reach = reach(live.dashStrength);
		Vec3 way = live.dashWay;
		boolean ground = user.onGround() && !flying(user);
		user.setDeltaMovement(way.scale((ground ? DASH_GROUND : DASH_AIR) * reach));
		user.needsSync = true;
		user.syncVelocity = true;
		user.resetFallDistance();
		AABB box = user.getBoundingBox().expandTowards(way.scale(1.5)).inflate(0.2);
		if (through(level, user, box, way, live.dashStrength, live.dashHit)) {
			practised(user, GravitasMove.DASH, true);
			if (GravitasKit.perfected(user, GravitasMove.DASH)) {
				// (fully practised, one that hits somebody can be followed by another at once)
				live.ready[GravitasMove.DASH.ordinal()] = level.getGameTime();
			}
		}
		breakBox(level, user, box, live.dashStrength);
		AirFx.rush(level, user.position().add(0.0, user.getBbHeight() * 0.5, 0.0), user.position().add(way.scale(-2.0)).add(0.0, user.getBbHeight() * 0.5, 0.0));
	}

	/** Whoever is in {@code box} and not in {@code hit} yet is struck and shoved aside as {@code user} goes through along {@code way}; true if it hurt anyone. */
	static boolean through(ServerLevel level, LivingEntity user, AABB box, Vec3 way, float strength, Set<LivingEntity> hit) {
		double reach = reach(strength);
		boolean landed = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> !spares(user, e) && !hit.contains(e))) {
			hit.add(target);
			landed |= strike(level, user, target, BASE * DASH_HARM * strength, new Vec3(way.x * DASH_SHOVE * reach, 0.5 * reach, way.z * DASH_SHOVE * reach), false);
		}
		return landed;
	}

	/** Grab and Carry: whoever is in front taken up in the arms ({@link Carry}); the key again throws them. A player's only. */
	private static boolean grab(LivingEntity user, float strength) {
		if (!(user instanceof ServerPlayer player)) {
			return false;
		}
		if (Boulders.holding(player)) {
			return Boulders.hurl(player, strength);
		}
		if (NeckGrab.holding(player)) {
			return NeckGrab.hurl(player, strength);
		}
		if (Carry.isCarrying(player)) {
			return Carry.throwChosen(player);
		}
		// (Andy, 2026-12-30: "the grab should target whatever is on your cursor") what the crosshair was on as the key went down
		LivingEntity target;
		BlockHitResult ground;
		GrabAim.Aim aim = GrabAim.take(player);
		if (aim != null && aim.what() != GrabAim.NOTHING) {
			target = GrabAim.body(player, aim);
			ground = target == null ? GrabAim.block(player, aim) : null;
			if (target == null && ground == null) {
				// (on something, but out of reach or out of sight: nothing else is taken in its place)
				return false;
			}
		} else {
			// nothing under the crosshair (or an old client that doesn't say): whoever is right in front, else the one locked on
			target = aimed(player, 3.0);
			LivingEntity locked = target == null ? com.jaymospowers.core.LockOn.focus(player) : null;
			if (locked != null && locked.isPickable() && locked.getBoundingBox().distanceToSqr(player.getEyePosition()) <= 9.0 && player.hasLineOfSight(locked)) {
				target = locked;
			}
			ground = target == null && aim == null && player.pick(Boulders.NEAR, 1.0F, false) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit : null;
		}
		boolean blood = HeavyBlood.is(player);
		if (target == null) {
			// (Andy's picks, 2026-12-26) nobody there, and the ground is: a piece of that; only the golden arms can
			return ground != null && GravitasKit.has(player) && Boulders.tear(player, strength, ground);
		}
		if (!blood && !Seize.strongEnough(player, target)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.takedown.too_strong", target.getDisplayName()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!GravityWeight.liftable(target) || Carry.isCarried(target) || Seize.held(target) || target.isPassenger() || target.isVehicle()
			|| !Carry.armsFree(player)) {
			return false;
		}
		if (NeckGrab.foe(player, target)) {
			// (Andy's picks, 2026-12-26) somebody they're fighting goes by the neck; the arms are for friends and the downed
			return NeckGrab.take(player, target);
		}
		// (taken up by Grab and Carry, so held as long as the move is theirs, not only while a Gravity user's)
		Carry.takeUpGripped(player, target);
		boolean took = Carry.isCarrying(player);
		if (took) {
			player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.5F);
			practised(user, GravitasMove.GRAB, true);
		}
		return took;
	}

	/** Lethal Chop: a cut all round in front, and the cut bleeds where no armour lies over it. */
	private static boolean chop(ServerLevel level, LivingEntity user, float strength) {
		Vec3 centre = user.position().add(0.0, user.getBbHeight() * 0.75, 0.0), look = user.getLookAngle().normalize();
		double radius = CHOP_RADIUS * (0.7 + 0.3 * reach(strength));
		// (fully practised it goes all the way round)
		boolean round = GravitasKit.perfected(user, GravitasMove.LETHAL_CHOP);
		swing(user, InteractionHand.MAIN_HAND);
		boolean landed = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(radius), e -> !spares(user, e))) {
			Vec3 to = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0).subtract(centre);
			if (to.length() > radius || !round && look.dot(to.normalize()) < -0.15) {
				continue;
			}
			double level2 = centre.y + look.y * Math.sqrt(to.x * to.x + to.z * to.z);
			AABB body = target.getBoundingBox();
			if (body.minY > level2 + 1.5 || body.maxY < level2 - 1.5) {
				continue;
			}
			Vec3 push = new Vec3(to.x, 0.0, to.z).normalize().scale(CHOP_SHOVE * reach(strength)).add(0.0, 0.1, 0.0);
			if (strike(level, user, target, BASE * CHOP * strength, push, false)) {
				landed = true;
				Bleeding.openStruck(target, BodyPart.BODY, false);
				level.sendParticles(ParticleTypes.SWEEP_ATTACK, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
		for (int i = round ? -6 : -2; i <= (round ? 7 : 2); i++) {
			Vec3 side = look.yRot(i * 0.45F).scale(radius * 0.7);
			level.sendParticles(ParticleTypes.SWEEP_ATTACK, centre.x + side.x, centre.y + side.y, centre.z + side.z, 1, 0.0, 0.0, 0.0, 0.0);
		}
		level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.2F, 0.6F);
		practised(user, GravitasMove.LETHAL_CHOP, landed);
		return true;
	}

	/** Super Speed on or off. */
	private static boolean speed(ServerLevel level, LivingEntity user, Live live, float strength) {
		live.speed = !live.speed;
		live.speedStrength = strength;
		if (!live.speed) {
			unspeed(user);
		}
		level.playSound(null, user.getX(), user.getY(), user.getZ(), live.speed ? SoundEvents.BREEZE_JUMP : SoundEvents.BREEZE_LAND, SoundSource.PLAYERS, 0.8F, 1.2F);
		if (user instanceof ServerPlayer player) {
			player.sendOverlayMessage(net.minecraft.network.chat.Component.translatable(live.speed ? "message.jaymospowers.gravitas.speed_on" : "message.jaymospowers.gravitas.speed_off")
				.withStyle(net.minecraft.ChatFormatting.GOLD));
		}
		practised(user, GravitasMove.SUPER_SPEED, live.speed);
		return true;
	}

	private static void speedTick(ServerLevel level, LivingEntity user, Live live) {
		AttributeInstance walk = user.getAttribute(Attributes.MOVEMENT_SPEED), step = user.getAttribute(Attributes.STEP_HEIGHT);
		// fast on the ground, not in flight
		boolean on = !flying(user) && !user.isPassenger();
		if (walk != null) {
			if (on && !walk.hasModifier(SPEED_ID)) {
				walk.addTransientModifier(new AttributeModifier(SPEED_ID, SPEED * live.speedStrength, AttributeModifier.Operation.ADD_VALUE));
			} else if (!on && walk.hasModifier(SPEED_ID)) {
				walk.removeModifier(SPEED_ID);
			}
		}
		if (step != null && on && !step.hasModifier(STEP_ID)) {
			step.addTransientModifier(new AttributeModifier(STEP_ID, STEP, AttributeModifier.Operation.ADD_VALUE));
		}
		if (!on) {
			return;
		}
		user.resetFallDistance();
		if (user instanceof Player player && level.getGameTime() % 20L == 0L) {
			player.causeFoodExhaustion(SPEED_TIRE * 20.0F);
		}
		if (user.isSprinting() || user instanceof Mob) {
			Vec3 look = user.getLookAngle(), ahead = new Vec3(look.x, 0.0, look.z).normalize();
			AABB box = user.getBoundingBox().expandTowards(ahead.scale(1.5)).inflate(0.5);
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> !spares(user, e) && e.damageCooldownTime == 0)) {
				if (strike(level, user, target, SPEED_HARM * live.speedStrength, new Vec3(ahead.x * SPEED_SHOVE, 0.3, ahead.z * SPEED_SHOVE), false)) {
					level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 1.2F);
				}
			}
		}
	}

	/** Whether {@code player} runs over water now: sprinting at Super Speed, fully practised. Either side (the speed is on the walk both see). */
	public static boolean runsOnWater(Player player) {
		if (!player.isSprinting() || player.isShiftKeyDown() || !GravitasKit.perfected(player, GravitasMove.SUPER_SPEED)) {
			return false;
		}
		AttributeInstance walk = player.getAttribute(Attributes.MOVEMENT_SPEED);
		return walk != null && walk.hasModifier(SPEED_ID);
	}

	private static void unspeed(LivingEntity user) {
		AttributeInstance walk = user.getAttribute(Attributes.MOVEMENT_SPEED), step = user.getAttribute(Attributes.STEP_HEIGHT);
		if (walk != null) {
			walk.removeModifier(SPEED_ID);
		}
		if (step != null) {
			step.removeModifier(STEP_ID);
		}
	}

	/** Thunderclap: hands slammed together, and a wave runs off along the ground ahead. */
	private static boolean clap(ServerLevel level, LivingEntity user, float strength) {
		float yaw = user.getYRot() * Mth.DEG_TO_RAD;
		Vec3 way = new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw)).normalize();
		CLAPS.add(new Clap(user, level, user.position().add(0.0, 0.5, 0.0), way, strength, new HashSet<>(), new int[1]));
		if (GravitasKit.perfected(user, GravitasMove.THUNDERCLAP)) {
			// (fully practised it runs out behind them too)
			CLAPS.add(new Clap(user, level, user.position().add(0.0, 0.5, 0.0), way.scale(-1.0), strength, new HashSet<>(), new int[1]));
		}
		swing(user, InteractionHand.MAIN_HAND);
		swing(user, InteractionHand.OFF_HAND);
		Vec3 hands = user.getEyePosition().add(way.scale(0.8));
		AirFx.blast(level, hands, 1.2F);
		level.playSound(null, hands.x, hands.y, hands.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 1.0F, 1.4F);
		level.playSound(null, hands.x, hands.y, hands.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.5F, 0.5F);
		Shakes.around(level, hands, 20.0, 0.6F + 0.8F * strength);
		return true;
	}

	private static boolean clapTick(Clap clap) {
		int age = ++clap.age()[0];
		if (age > CLAP_TICKS || clap.by().isRemoved()) {
			return false;
		}
		ServerLevel level = clap.level();
		double reach = reach(clap.strength());
		double near = (age - 1) * CLAP_STEP * reach, far = age * CLAP_STEP * reach;
		double wide = (CLAP_WIDE + CLAP_WIDER * age / CLAP_TICKS) * reach;
		Vec3 middle = clap.from().add(clap.way().scale((near + far) * 0.5));
		AABB search = new AABB(middle, middle).inflate(wide);
		boolean landed = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, search, e -> !spares(clap.by(), e) && !clap.hit().contains(e))) {
			Vec3 to = target.getBoundingBox().getCenter().subtract(clap.from());
			double along = to.dot(clap.way());
			if (along < near || along > far || to.lengthSqr() - along * along > wide * wide) {
				continue;
			}
			clap.hit().add(target);
			Vec3 out = new Vec3(to.x, 0.0, to.z).normalize();
			if (strike(level, clap.by(), target, BASE * CLAP * clap.strength(), new Vec3(out.x * CLAP_OUT * reach, CLAP_UP * reach, out.z * CLAP_OUT * reach), true)) {
				landed = true;
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60, 2), clap.by());
				target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 1), clap.by());
			}
		}
		if (landed) {
			practised(clap.by(), GravitasMove.THUNDERCLAP, true);
		}
		returned(level, clap, middle, wide, near, far);
		// the ground along the wave tears up
		AirFx.shockwave(level, middle.add(0.0, -0.4, 0.0), (float)(wide * 0.6));
		BlockState ground = Spectacle.ground(level, middle);
		if (ground != null) {
			Spectacle.cracks(level, middle.add(0.0, -0.4, 0.0), ground, clap.strength());
		}
		if (mayBreak(level, clap.by())) {
			int broken = 0;
			int half = (int)Math.ceil(wide * 0.5);
			BlockPos centre = BlockPos.containing(middle.x, middle.y - 0.5, middle.z);
			for (int dx = -half; dx <= half && broken < MOST_BLOCKS / 2; dx++) {
				for (int dz = -half; dz <= half && broken < MOST_BLOCKS / 2; dz++) {
					if (level.getRandom().nextFloat() >= CLAP_TEARS) {
						continue;
					}
					BlockPos top = surface(level, centre.offset(dx, 0, dz));
					if (top != null && breaks(level, clap.by(), top, clap.strength())) {
						broken++;
					}
				}
			}
		}
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.5F, 0.7F);
		return true;
	}

	/** Whatever is flying in through the wave (arrows, javelins, rocks, boulders) goes back at whoever sent it, and is theirs who clapped. */
	private static void returned(ServerLevel level, Clap clap, Vec3 middle, double wide, double near, double far) {
		LivingEntity by = clap.by();
		for (Entity shot : level.getEntitiesOfClass(Entity.class, new AABB(middle, middle).inflate(wide + 1.0), e -> e instanceof Projectile || e instanceof BlockCluster chunk && chunk.flying())) {
			Entity sender = shot instanceof Projectile projectile ? projectile.getOwner() : ((BlockCluster)shot).thrower();
			Vec3 motion = shot.getDeltaMovement(), to = shot.position().subtract(clap.from());
			double along = to.dot(clap.way());
			if (sender == by || motion.lengthSqr() < 0.04 || along < near - 1.5 || along > far + 1.5 || sender instanceof LivingEntity living && spares(by, living)) {
				continue;
			}
			double speed = Math.max(1.0, motion.length() * 1.2);
			Vec3 back = sender == null || !sender.isAlive() ? motion.scale(-speed / motion.length())
				: sender.getBoundingBox().getCenter().add(0.0, sender.distanceTo(shot) * 0.02, 0.0).subtract(shot.position()).normalize().scale(speed);
			if (shot instanceof Projectile projectile) {
				projectile.setOwner(by);
			}
			shot.setDeltaMovement(back);
			shot.syncVelocity = true;
			shot.needsSync = true;
			if (shot instanceof BlockCluster chunk) {
				chunk.launch(by);
			}
			AirFx.ring(level, shot.position(), back, 0.8F);
			level.playSound(null, shot.getX(), shot.getY(), shot.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 1.3F);
			practised(by, GravitasMove.THUNDERCLAP, true);
		}
	}

	/** Barrage, held: a punch every few ticks at whoever is just ahead. */
	private static void barrageTick(ServerLevel level, LivingEntity user, Live live) {
		if (live.held >= BARRAGE_MOST) {
			finish(level, user, live);
			return;
		}
		int punch = live.held - BARRAGE_WIND;
		if (punch < 0 || punch % BARRAGE_EVERY != 0) {
			return;
		}
		boolean left = punch / BARRAGE_EVERY % 2 != 0;
		swing(user, left ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
		Vec3 at = user.getEyePosition().add(user.getLookAngle().scale(2.5));
		boolean landed = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.5), e -> !spares(user, e))) {
			Vec3 push = target.position().subtract(user.position()).normalize().scale(BARRAGE_SHOVE);
			target.damageCooldownTime = 0;
			if (strike(level, user, target, BASE * BARRAGE_HARM * live.holdStrength, push, false)) {
				landed = true;
				level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 4, 0.2, 0.2, 0.2, 0.2);
			}
		}
		if (landed) {
			practised(user, GravitasMove.BARRAGE, true);
		}
		AirFx.ring(level, at.subtract(user.getLookAngle().scale(1.2)), user.getLookAngle(), 0.6F);
		level.playSound(null, user.getX(), user.getY(), user.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.7F, 1.4F + level.getRandom().nextFloat() * 0.3F);
	}

	/** Fully practised, the Barrage ends on one that sends them flying. */
	private static void lastPunch(ServerLevel level, LivingEntity user, float strength) {
		Vec3 look = user.getLookAngle(), at = user.getEyePosition().add(look.scale(2.5));
		swing(user, InteractionHand.MAIN_HAND);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.8), e -> !spares(user, e))) {
			target.damageCooldownTime = 0;
			strike(level, user, target, BASE * BARRAGE_LAST * strength, look.scale(BARRAGE_SENDS).add(0.0, 0.3, 0.0), true);
		}
		AirFx.ring(level, at, look, 2.0F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.4F, 0.6F);
		Shakes.around(level, at, 10.0, 0.6F);
	}

	/** Sky Breaker, held: who is near is drawn up into the air before you, more and faster as it builds. */
	private static void skyTick(ServerLevel level, LivingEntity user, Live live) {
		if (live.held >= SKY_START + SKY_BUILD + 10) {
			finish(level, user, live);
			return;
		}
		float build = build(live.held);
		double reach = reach(live.holdStrength);
		Vec3 ahead = forward(user), right = ahead.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 anchor = new Vec3(user.getX(), user.getY() + user.getBbHeight() + 0.25, user.getZ()).add(ahead.scale(2.25));
		if (live.held % 4 == 0) {
			double radius = Mth.lerp(build, SKY_NEAR, SKY_FAR) * reach;
			for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(radius),
				e -> !spares(user, e) && !live.caught.containsKey(e) && e.distanceToSqr(user) <= radius * radius && !caughtElsewhere(user, e))) {
				int i = live.caught.size();
				double r = i == 0 ? 0.0 : Math.max(1.0, target.getBbWidth() + 0.35) * Math.sqrt(i) * 0.62;
				double angle = i * 2.39996;
				live.caught.put(target, new Vec3(Math.cos(angle) * r, i % 3 * 0.4, Math.sin(angle) * r));
			}
		}
		Iterator<Map.Entry<LivingEntity, Vec3>> it = live.caught.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Vec3> entry = it.next();
			LivingEntity target = entry.getKey();
			if (!target.isAlive() || target.isRemoved() || target.level() != level || Carry.isCarried(target)) {
				it.remove();
				continue;
			}
			Vec3 off = entry.getValue();
			Vec3 spot = anchor.add(right.scale(off.x)).add(0.0, off.y, 0.0).add(ahead.scale(off.z));
			Vec3 gap = spot.subtract(target.position());
			double distance = gap.length();
			Vec3 pull = distance > 1.5 ? gap.scale(Math.min(Mth.lerp(build, SKY_PULL, SKY_PULL_FULL) * reach, distance * 0.5) / distance) : gap.scale(0.4);
			target.setDeltaMovement(pull);
			target.needsSync = true;
			target.syncVelocity = true;
			target.resetFallDistance();
		}
		if (live.held % 5 == 0) {
			Gather.charge(level, user, build);
		}
	}

	/** Sky Breaker let go: an uppercut that throws everyone caught (and over you) high, through any guard. */
	private static void skyBreak(ServerLevel level, LivingEntity user, Live live) {
		float build = build(live.held);
		double reach = reach(live.holdStrength);
		float harm = BASE * Mth.lerp(build, SKY, SKY_FULL) * live.holdStrength;
		double up = Mth.lerp(build, SKY_THROW, SKY_THROW_FULL) * reach;
		Vec3 ahead = forward(user);
		Vec3 above = new Vec3(user.getX(), user.getY() + user.getBbHeight() + 0.25, user.getZ()).add(ahead.scale(2.25));
		Set<LivingEntity> victims = new HashSet<>(live.caught.keySet());
		victims.addAll(level.getEntitiesOfClass(LivingEntity.class, new AABB(above, above).inflate(2.0 + 2.0 * build, 3.0 + 3.0 * build, 2.0 + 2.0 * build),
			e -> !spares(user, e)));
		swing(user, InteractionHand.MAIN_HAND);
		boolean landed = false;
		for (LivingEntity target : victims) {
			if (!target.isAlive()) {
				continue;
			}
			landed |= strike(level, user, target, harm, new Vec3(ahead.x * 0.3, up, ahead.z * 0.3), true, true);
		}
		AirFx.ring(level, above, new Vec3(0.0, 1.0, 0.0), 1.5F + 2.5F * build);
		AirFx.blast(level, above, 1.0F + 2.0F * build);
		level.playSound(null, above.x, above.y, above.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.8F + build, 1.2F - 0.4F * build);
		level.playSound(null, above.x, above.y, above.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.5F, 0.5F);
		Shakes.around(level, above, 24.0, 0.6F + 1.0F * build);
		practised(user, GravitasMove.SKY_BREAKER, landed);
	}

	/** How far a Sky Breaker has built (0 to 1) after {@code held} ticks. */
	static float build(int held) {
		return Mth.clamp((held - SKY_START) / (float)SKY_BUILD, 0.0F, 1.0F);
	}

	/** The share of a move's reach and throw at {@code strength}. */
	static double reach(float strength) {
		return REACH_FLOOR + (1.0F - REACH_FLOOR) * Mth.clamp(strength, 0.0F, 1.0F);
	}

	// ---- every tick ---------------------------------------------------------------------------------------------------

	private static void tick() {
		Iterator<Map.Entry<LivingEntity, Live>> it = LIVE.entrySet().iterator();
		List<LivingEntity> gone = new ArrayList<>();
		while (it.hasNext()) {
			Map.Entry<LivingEntity, Live> entry = it.next();
			LivingEntity user = entry.getKey();
			Live live = entry.getValue();
			if (user.isRemoved() || !user.isAlive() || !(user.level() instanceof ServerLevel level)) {
				gone.add(user);
				continue;
			}
			if (live.dash > 0) {
				dashTick(level, user, live);
			}
			if (live.speed) {
				speedTick(level, user, live);
			}
			if (live.holding != null) {
				// (a fully practised Sky Breaker builds twice as fast)
				live.held += live.holding == GravitasMove.SKY_BREAKER && GravitasKit.perfected(user, GravitasMove.SKY_BREAKER) ? 2 : 1;
				if (live.holding == GravitasMove.BARRAGE) {
					barrageTick(level, user, live);
				} else {
					skyTick(level, user, live);
				}
			}
		}
		for (LivingEntity user : gone) {
			stop(user);
		}
		CLAPS.removeIf(clap -> !clapTick(clap));
	}

	// ---- shared -------------------------------------------------------------------------------------------------------

	/**
	 * {@code target} takes {@code harm} from {@code user} and is sent along {@code push}; {@code flies}: hard enough to slam into
	 * the next wall ({@link ZFighterImpact#flung}). A guard held up facing the blow stops the throw. True if it hurt.
	 */
	private static boolean strike(ServerLevel level, LivingEntity user, LivingEntity target, float harm, Vec3 push, boolean flies) {
		return strike(level, user, target, harm, push, flies, false);
	}

	private static boolean strike(ServerLevel level, LivingEntity user, LivingEntity target, float harm, Vec3 push, boolean flies, boolean throughGuard) {
		DamageSource source = user instanceof Player player ? level.damageSources().playerAttack(player) : level.damageSources().mobAttack(user);
		boolean guarded = !throughGuard && target.isBlocking() && target.getLookAngle().dot(user.position().subtract(target.position()).normalize()) > 0.0;
		if (!target.hurtServer(level, source, harm)) {
			return false;
		}
		Vec3 motion = guarded ? push.scale(0.25) : push;
		target.setDeltaMovement(target.getDeltaMovement().scale(0.2).add(motion));
		target.needsSync = true;
		if (flies && !guarded && motion.length() > 0.8) {
			ZFighterImpact.flung(target, user, harm * SLAM);
		}
		return true;
	}

	/** Who stands in a cone from {@code eye} along {@code way}: Viltrumite's shape, its tip a little behind the eye. */
	static List<LivingEntity> cone(ServerLevel level, LivingEntity user, Vec3 eye, Vec3 way, double length, double scale) {
		Vec3 tip = eye.subtract(way.scale(2.0));
		double inner = scale, close = Math.cos(Math.toRadians(45.0));
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(tip, tip).inflate(length + 2.0), e -> !spares(user, e))) {
			Vec3 to = target.getBoundingBox().getCenter().subtract(tip);
			double d = to.length(), along = to.dot(way), side = to.lengthSqr() - along * along;
			boolean inCone = d >= inner && d <= length + 2.0 && along / d >= close;
			boolean sure = along > 0.0 && along <= 3.5 * scale + 2.0 && side <= 2.25 * scale * scale;
			if ((inCone || sure) && user.hasLineOfSight(target)) {
				out.add(target);
			}
		}
		return out;
	}

	/** The blocks in a narrow cone ahead break, the soft ones always. */
	static void breakCone(ServerLevel level, LivingEntity user, Vec3 eye, Vec3 way, double length, float strength) {
		if (!mayBreak(level, user)) {
			return;
		}
		int broken = 0;
		for (double d = 1.0; d <= length && broken < MOST_BLOCKS; d += 0.7) {
			double wide = 0.5 + d * 0.35;
			Vec3 at = eye.add(way.scale(d));
			for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at.x - wide, at.y - wide, at.z - wide), BlockPos.containing(at.x + wide, at.y + wide, at.z + wide))) {
				if (broken >= MOST_BLOCKS) {
					break;
				}
				if (breaks(level, user, pos.immutable(), strength)) {
					broken++;
				}
			}
		}
	}

	/** The blocks in {@code box} break, as far as {@code strength} goes. */
	static void breakBox(ServerLevel level, LivingEntity user, AABB box, float strength) {
		if (!mayBreak(level, user)) {
			return;
		}
		SoftBreak.plow(level, box, user);
		int broken = 0;
		for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY + 0.1, box.minZ), BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
			if (broken >= MOST_BLOCKS / 4) {
				break;
			}
			if (breaks(level, user, pos.immutable(), strength)) {
				broken++;
			}
		}
	}

	/** Whether {@code user}'s moves break blocks at all: a player's do; one of the Solmeri's only with {@code mobGriefing} on. */
	static boolean mayBreak(ServerLevel level, LivingEntity user) {
		return user instanceof ServerPlayer || level.getGameRules().get(GameRules.MOB_GRIEFING);
	}

	/** Whether the block at {@code pos} may go: not too hard for {@code strength}, holding nothing, and where the player could dig. */
	static boolean canBreak(ServerLevel level, LivingEntity user, BlockPos pos, float strength) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity() || state.getCollisionShape(level, pos).isEmpty()) {
			return false;
		}
		float hard = state.getDestroySpeed(level, pos);
		if (hard < 0.0F || hard > HARDEST * strength && !SoftBreak.soft(state)) {
			return false;
		}
		return !(user instanceof ServerPlayer player) || BreakCheck.mayBreak(player, level, pos, state);
	}

	/** Breaks the block at {@code pos} if it may go ({@link #canBreak}). */
	static boolean breaks(ServerLevel level, LivingEntity user, BlockPos pos, float strength) {
		if (!canBreak(level, user, pos, strength)) {
			return false;
		}
		BlockState state = level.getBlockState(pos);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 6, 0.3, 0.3, 0.3, 0.1);
		return level.destroyBlock(pos, level.getRandom().nextFloat() < 0.25F, user);
	}

	/** The top solid block at or under {@code pos} (a step up or three down), with air over it. */
	static @Nullable BlockPos surface(ServerLevel level, BlockPos pos) {
		for (int dy = 1; dy >= -3; dy--) {
			BlockPos at = pos.above(dy);
			if (!level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir()) {
				return at;
			}
		}
		return null;
	}

	/** Whom {@code user}'s moves pass by: themselves, their own pets, what they carry, those who can't be touched, their own people. */
	static boolean spares(LivingEntity user, LivingEntity e) {
		if (e == user || !e.isAlive() || e.isSpectator() || e instanceof ArmorStand || Carry.isCarried(e)
			|| e instanceof Player p && p.isCreative() || e instanceof OwnableEntity pet && pet.getOwner() == user || user.isAlliedTo(e)) {
			return true;
		}
		// the Solmeri never turn the moves on one another in a fight with someone else
		return Solmeri.is(user) && Solmeri.is(e) && user instanceof Mob mob && mob.getTarget() != e;
	}

	/** Whether someone else's Sky Breaker already holds {@code target}. */
	private static boolean caughtElsewhere(LivingEntity user, LivingEntity target) {
		for (Map.Entry<LivingEntity, Live> entry : LIVE.entrySet()) {
			if (entry.getKey() != user && entry.getValue().caught.containsKey(target)) {
				return true;
			}
		}
		return false;
	}

	/** Whoever {@code player} looks at within {@code reach}. */
	private static @Nullable LivingEntity aimed(Player player, double reach) {
		Vec3 eye = player.getEyePosition(), end = eye.add(player.getLookAngle().scale(reach));
		AABB box = player.getBoundingBox().expandTowards(player.getLookAngle().scale(reach)).inflate(1.0);
		var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity living && living.isAlive() && !e.isSpectator() && e.isPickable(), reach * reach);
		return hit != null && hit.getEntity() instanceof LivingEntity living && player.hasLineOfSight(living) ? living : null;
	}

	/** Facing, flat. */
	static Vec3 forward(LivingEntity user) {
		float yaw = user.getYRot() * Mth.DEG_TO_RAD;
		return new Vec3(-Mth.sin(yaw), 0.0, Mth.cos(yaw));
	}

	/** Whether {@code user} is up in flight: a player's Gravitas flight, one of the Solmeri's own. */
	static boolean flying(LivingEntity user) {
		return user instanceof Mob mob ? Brawl.flying(mob) : SolmereArms.flying(user);
	}

	private static void swing(LivingEntity user, InteractionHand hand) {
		user.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	static void practised(LivingEntity user, GravitasMove move, boolean landed) {
		if (user instanceof ServerPlayer player) {
			GravitasKit.practised(player, move, landed);
		}
	}

	/** The air gathering about the fists while a Sky Breaker builds. */
	private static final class Gather {
		static void charge(ServerLevel level, LivingEntity user, float build) {
			Vec3 at = user.position().add(0.0, user.getBbHeight() * 0.55, 0.0).add(forward(user).scale(0.6));
			AirFx.ring(level, at, new Vec3(0.0, 1.0, 0.0), 0.6F + 1.2F * build);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.5F, 0.6F + 0.8F * build);
		}
	}
}
