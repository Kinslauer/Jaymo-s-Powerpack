package com.jaymospowers.mortal.gravitas;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.combat.AttackTells;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.TerrainReturn;
import com.jaymospowers.core.brawl.Spectacle;
import com.jaymospowers.core.fx.AirFx;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.fight.VioletBlow;
import com.jaymospowers.power.zfighter.ZFighterImpact;
import com.jaymospowers.power.zfighter.ZFighterSenses;
import com.jaymospowers.power.zfighter.solmere.SolmereArms;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The charged punch of the Solmeri blood (Andy's picks, 2026-12-26: "especially the charged punch animation"): Sonic Punch's key held
 * down. A tap is still the quick Sonic Punch; held, the arm is drawn back, and what it is let go as goes by how you stand then:
 * <ul>
 * <li><b>Coil</b>, standing, or in the air and looking up: straight through whoever is ahead, who flies off flat and through walls.</li>
 * <li><b>Overhand</b>, in the air otherwise: over the top, and they are driven down into the ground.</li>
 * <li><b>Rising</b>, crouched: up from beside the knee, and they go up for a blow in the air.</li>
 * </ul>
 * All three land where the crosshair is (Andy, 2026-12-29: "should cause the impact where the player's crosshair is"), on the ground
 * or in flight, up, down or level: in whoever is there, or in the ground or wall there, which breaks and throws whoever stands by it
 * ({@link #BURST}). A full one of a player's goes on to {@link #FAR_REACH} blocks off (their pick, 2026-12-29), weaker the farther it
 * goes ({@link #share}); the Solmeri's own only as far as the shockwave ({@link #WAVE_REACH}).
 * <p>
 * Half drawn ({@link #TAP} ticks on) it is as hard as Sonic Punch; full ({@link #FULL}) twice that, violet (no held guard stops it; a
 * parry or a dodge does), and it lets Sonic Punch's shockwave go behind it. A full one that lands holds for a beat with the fist in
 * them, on black and white (each player's Flashes setting), and then they go. While the arm is back you walk at half speed, and a
 * hard blow ({@link #BREAKS}) knocks it loose.
 * <p>
 * Held on past full once the gold covers the whole arm ({@link #ARM}), it goes on to the <b>Seacarver</b>: your feet lock
 * ({@link #LOCKS}), the air drags everyone ahead toward the fist, and from {@link #CARVES} on, letting go tears a trench through them
 * ({@link Trench}), {@link #LONG} long, strip by strip; the ground it takes drops nothing and comes back in its own time
 * ({@link TerrainReturn}). Standing and looking about level it starts at your feet; aimed down it starts where the crosshair meets the
 * ground, and aimed at a wall, up, or through open air it goes straight along the look.
 * <p>
 * The Solmeri's warriors and their ruler throw it at whoever they fight ({@link #npc}), the ruler the Seacarver too; the arm goes back
 * in plain sight, with time to step out of the way, meet it or hit them out of it.
 * <p>
 * With the gold over the whole body ({@link WholeGold}) the arm goes back twice as fast, and what is left of that goes into one last
 * punch ({@link #last}): it draws itself, hits as hard as it is given, and loses only half of it at the far end.
 * <p>
 * It is as practised as Sonic Punch and practises it. The motions are ours ({@code tools/gen_charged_punch.py}), drawn by
 * {@code client.fight.ChargedPunchPose} from {@link #WIND}.
 */
public final class ChargedPunch {
	/** The three ways it is thrown. */
	public static final int COIL = 0, OVERHAND = 1, RISING = 2;
	/** Ticks: let go before this it's a tap; fully drawn; from letting go to the fist's landing; and to it going on through; and home. */
	public static final int TAP = 5, FULL = 30, HIT = 2, THROUGH = 7, HOME = 20;
	/** Harm (times {@link GravitasActs#BASE}): half drawn, and full. */
	static final float HALF_HARM = GravitasActs.PUNCH, FULL_HARM = 4.0F;
	/** What the shockwave behind a full one does to whoever else is in it, of its harm. */
	static final float WAVE = 0.5F;
	/** How far off the fist itself lands, half and full; the shockwave's length. */
	static final double REACH = 3.6, FULL_REACH = 4.6, WAVE_REACH = 9.0;
	/** How far off a player's full one still lands where they aim, and what is left of its harm there. */
	static final double FAR_REACH = 64.0;
	static final float FAR = 0.25F;
	/** How far round where a full one breaks the ground or a wall it throws people, at full strength, and how hard: out, and up. */
	static final double BURST = 3.0, BURST_OUT = 0.9, BURST_UP = 0.6;
	/** In the air, looking up more than this (the look's rise) it's the straight one; back over the top once it's under the second. */
	static final double UPWARD = 0.35, UPWARD_LEFT = 0.25;
	/** The throw (blocks a tick at full strength): along, up, and down, and half drawn's share of it. */
	static final double ALONG = 2.3, UP = 1.3, DOWN = 2.0, HALF_THROW = 0.5;
	/** One blow at least this hard knocks the arm loose (half hearts, after armour). */
	static final float BREAKS = 6.0F;
	static final double PACE = -0.5;
	/** Fully practised the arm goes back this much faster: a third off every wait of it. */
	static final float PRACTISED = 1.5F;
	/** The whole gold's: this many times as fast again. Its last punch draws itself in this long (ticks), breaks and throws this much wider, and keeps this share at the far end. */
	static final float GOLDEN = 2.0F, LAST_WIDE = 1.6F, LAST_FAR = 0.5F;
	static final int LAST_DRAWS = 8, NPC_LAST_DRAWS = 20;
	/** The Seacarver: how far up the arm the gold must be, the ticks at which the feet lock and it's ready, and its wait after. */
	static final int ARM = 3, LOCKS = 40, CARVES = 72, CARVE_WAIT = 200;
	/** Its harm to everyone in the trench: 30 hearts at full strength. */
	static final float CARVE_HARM = 60.0F / GravitasActs.BASE;
	/** Standing, the look may rise or fall this much and the trench still starts at the feet. */
	static final double CARVE_LEVEL = 0.45;
	/** The trench: its length, half its width, blocks torn a tick along it, how deep in the middle and at the sides. */
	static final double LONG = 12.0, CARVE_SPEED = 1.2;
	static final int WIDE = 1, DEEP = 3, SIDES = 2;
	/** The drag before it: how far ahead it reaches, its pull a tick and the most it moves anyone. */
	static final double DRAGS = 11.0, DRAG = 0.09, DRAG_MOST = 0.55;
	/** The Solmeri: one in this many fighting steps, how far off they begin and let go, what they hold on for a foe out of reach. */
	static final int NPC_EVERY = 80, NPC_PATIENCE = 40;
	static final double NPC_FROM = 9.0, NPC_LETS_GO = 3.4;
	static final float NPC_RISING = 0.3F, NPC_CARVES = 0.35F;
	private static final Identifier SLOW = JaymosPowers.id("charged_punch_slow");
	private static final int VIOLET = 0xB57BFF;

	/**
	 * One punch as everyone sees it: when the arm went back, which way ({@code before}: the way it was held until {@code turned}),
	 * when it was let go (-1: not yet) and how far it was drawn then (0 half, 1 full, 2 the Seacarver).
	 * {@code pace}: how fast it is drawn back (1; {@link #PRACTISED} once fully practised).
	 */
	public record Wind(long start, int take, int before, long turned, long let, int stage, float pace) {
		static final StreamCodec<ByteBuf, Wind> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Wind::start, ByteBufCodecs.VAR_INT, Wind::take,
			ByteBufCodecs.VAR_INT, Wind::before, ByteBufCodecs.VAR_LONG, Wind::turned, ByteBufCodecs.VAR_LONG, Wind::let, ByteBufCodecs.VAR_INT, Wind::stage,
			ByteBufCodecs.FLOAT, Wind::pace, Wind::new);

		/** How far it is drawn at {@code now}, in the ticks an unpractised arm takes. */
		int drawn(long now) {
			return (int)((now - this.start) * this.pace + 0.001F);
		}
	}

	/** The punch {@code entity} has drawn back or just thrown (not saved; everyone sees it). */
	public static final AttachmentType<Wind> WIND = AttachmentRegistry.create(JaymosPowers.id("charged_punch"),
		builder -> builder.syncWith(Wind.CODEC, AttachmentSyncPredicate.all()));

	/** One punch as the server runs it. */
	private static final class Live {
		final float strength;
		long let = -1;
		int stage, take;
		Vec3 way = Vec3.ZERO;
		/** Whom the fist is in, held for the beat after a full one lands, and where they go then. */
		final Map<LivingEntity, Vec3> held = new IdentityHashMap<>();
		boolean struck, locked;
		/** One of the Solmeri's: the way they mean to throw it (-1: as they stand), and how far they mean to draw it. */
		int as = -1, until;
		/** The whole gold's last punch: its harm (0: an ordinary one). */
		float last;

		Live(float strength) {
			this.strength = strength;
		}
	}

	/** A Seacarver's trench on its way: whose, along what, how far it has got, and whom it has struck; {@code bore}: through a wall or the air, not along the ground. */
	private static final class Trench {
		final LivingEntity by;
		final ServerLevel level;
		final Vec3 from, way, right;
		final boolean bore;
		final float strength;
		final Set<LivingEntity> struck = new HashSet<>();
		double far;

		Trench(LivingEntity by, ServerLevel level, Vec3 from, Vec3 way, boolean bore, float strength) {
			this.by = by;
			this.level = level;
			this.from = from;
			this.way = way;
			this.bore = bore;
			this.strength = strength;
			Vec3 flat = bore ? GravitasActs.forward(by) : way;
			this.right = new Vec3(-flat.z, 0.0, flat.x);
		}
	}

	private static final List<Trench> TRENCHES = new ArrayList<>();

	private static final Map<LivingEntity, Live> LIVE = new IdentityHashMap<>();

	private ChargedPunch() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> tick());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			TRENCHES.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!LIVE.isEmpty() && !blocked && taken >= BREAKS && winding(entity)) {
				loose(entity);
			}
		});
	}

	// ---- drawing it back and letting it go ---------------------------------------------------------------------------

	/** Whether {@code user} has the arm drawn back now. */
	public static boolean winding(LivingEntity user) {
		Live live = LIVE.get(user);
		return live != null && live.let < 0;
	}

	/** Whether {@code user} has a charged punch drawn back or on its way. */
	public static boolean busy(LivingEntity user) {
		return LIVE.containsKey(user);
	}

	/** How long {@code user}'s arm has been drawn back (ticks), or -1. */
	static long drawn(LivingEntity user) {
		Wind wind = winding(user) ? user.getAttached(WIND) : null;
		return wind == null ? -1L : wind.drawn(user.level().getGameTime());
	}

	/** {@code user} draws the arm back; false if they can't now, or the last one isn't over. */
	static boolean start(ServerLevel level, LivingEntity user, float strength) {
		return start(level, user, strength, FULL);
	}

	/** {@link #start}; {@code until}: how far one of the Solmeri means to draw it ({@link #FULL} or {@link #CARVES}). */
	static boolean start(ServerLevel level, LivingEntity user, float strength, int until) {
		if (LIVE.containsKey(user) || GravitasActs.holding(user) || !able(user)) {
			return false;
		}
		Live live = new Live(strength);
		live.until = until;
		LIVE.put(user, live);
		long now = level.getGameTime();
		int take = take(user);
		user.setAttached(WIND, new Wind(now, take, take, now, -1L, 0, (GravitasKit.perfected(user, GravitasMove.SONIC_PUNCH) ? PRACTISED : 1.0F) * (WholeGold.on(user) ? GOLDEN : 1.0F)));
		return true;
	}

	/** What is left of {@code user}'s whole gold in one punch as hard as {@code harm}: the arm goes back, and it lets itself go where they aim then. False if they can't now. */
	static boolean last(ServerLevel level, LivingEntity user, float harm) {
		Live had = LIVE.get(user);
		if (had != null && (had.let >= 0 || had.last > 0.0F)) {
			return false;
		}
		stop(user);
		if (!start(level, user, 1.0F)) {
			return false;
		}
		LIVE.get(user).last = harm;
		int draws = user instanceof Mob ? NPC_LAST_DRAWS : LAST_DRAWS, take = take(user);
		long drawn = level.getGameTime() - (FULL - draws);
		user.setAttached(WIND, new Wind(drawn, take, take, drawn, -1L, 0, 1.0F));
		sound(level, user.getEyePosition(), SoundEvents.WARDEN_SONIC_CHARGE, 1.2F, 1.4F);
		if (user instanceof Mob) {
			AttackTells.yellow(level, fist(user, take), draws);
		}
		return true;
	}

	/** {@code user} lets go: true if a charged punch goes, false if it was only a tap (nothing thrown). */
	static boolean release(ServerLevel level, LivingEntity user) {
		Live live = LIVE.get(user);
		Wind wind = user.getAttached(WIND);
		if (live == null || live.let >= 0 || wind == null) {
			return false;
		}
		long now = level.getGameTime(), drawn = wind.drawn(now);
		if (live.last > 0.0F && drawn < FULL) {
			// (another key let go: this one goes by itself)
			return true;
		}
		if (drawn < TAP) {
			stop(user);
			return false;
		}
		live.let = now;
		live.stage = drawn >= CARVES && carver(user) ? 2 : drawn >= FULL ? 1 : 0;
		live.take = take(user);
		slow(user, 0.0);
		user.setAttached(WIND, new Wind(wind.start(), live.take, live.take == wind.take() ? wind.before() : wind.take(), live.take == wind.take() ? wind.turned() : now, now, live.stage, wind.pace()));
		GravitasActs.spent(user, GravitasMove.SONIC_PUNCH, live.stage == 2 ? CARVE_WAIT : GravitasMove.SONIC_PUNCH.wait);
		live.way = user.getLookAngle().normalize();
		if (live.take == COIL && user.onGround()) {
			// (the step into it)
			user.push(live.way.x * 0.35, 0.0, live.way.z * 0.35);
			user.syncVelocity = true;
			user.needsSync = true;
		}
		sound(level, user.getEyePosition(), SoundEvents.PLAYER_ATTACK_SWEEP, 1.0F, live.stage == 0 ? 0.8F : 0.55F);
		return true;
	}

	/** The arm comes down with nothing thrown. */
	static void stop(LivingEntity user) {
		if (LIVE.remove(user) != null) {
			slow(user, 0.0);
			user.removeAttached(WIND);
			if (user instanceof Mob) {
				user.setShiftKeyDown(false);
			}
		}
	}

	/** A hard blow knocks it loose: gone, and the wait with it. */
	private static void loose(LivingEntity user) {
		stop(user);
		GravitasActs.spent(user, GravitasMove.SONIC_PUNCH, GravitasMove.SONIC_PUNCH.wait);
		if (user.level() instanceof ServerLevel level) {
			sound(level, user.getEyePosition(), SoundEvents.PLAYER_ATTACK_WEAK, 1.0F, 0.6F);
		}
	}

	private static boolean able(LivingEntity user) {
		return user.isAlive() && !user.isRemoved() && !user.isSpectator() && !user.isSleeping() && !Downed.isDowned(user) && !VioletBlow.reeling(user)
			&& !SolmereArms.failing(user) && !Carry.isCarrying(user) && !Carry.isCarried(user) && !Boulders.holding(user) && !NeckGrab.holding(user);
	}

	/** Which way {@code user} would throw it as they stand now. */
	static int take(LivingEntity user) {
		Live live = LIVE.get(user);
		if (live != null && live.as >= 0 && !GravitasActs.flying(user)) {
			return live.as;
		}
		boolean up = GravitasActs.flying(user) || !user.onGround() && !user.isInWater() && !user.isPassenger();
		if (up) {
			// (over the top goes down: aimed up it's thrown straight, and a look near the line between them doesn't flicker)
			Wind wind = user.getAttached(WIND);
			return user.getLookAngle().y > (wind != null && wind.take() == COIL ? UPWARD_LEFT : UPWARD) ? COIL : OVERHAND;
		}
		return user.isCrouching() || user.isShiftKeyDown() ? RISING : COIL;
	}

	/** (Game tests, which have no Kingdoms and so no gold: who may carve all the same.) */
	static final Set<LivingEntity> TEST_CARVERS = Collections.newSetFromMap(new WeakHashMap<>());

	/** Whether {@code user}'s gold covers the whole arm, as the Seacarver needs. */
	static boolean carver(LivingEntity user) {
		return !TEST_CARVERS.isEmpty() && TEST_CARVERS.contains(user) || (user instanceof Player player ? GravitasKit.reach(player) : SolmereArms.reach(user)) >= ARM;
	}

	/** Slows {@code user}'s walk by {@code by} (0 to -1; 0 takes it off); at -1 there is no jumping either. */
	private static void slow(LivingEntity user, double by) {
		modify(user.getAttribute(Attributes.MOVEMENT_SPEED), by);
		modify(user.getAttribute(Attributes.JUMP_STRENGTH), by <= -1.0 ? -1.0 : 0.0);
	}

	private static void modify(@Nullable AttributeInstance attribute, double by) {
		if (attribute == null) {
			return;
		}
		if (by < 0.0) {
			attribute.addOrUpdateTransientModifier(new AttributeModifier(SLOW, by, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else {
			attribute.removeModifier(SLOW);
		}
	}

	// ---- every tick --------------------------------------------------------------------------------------------------

	private static void tick() {
		if (!TRENCHES.isEmpty()) {
			TRENCHES.removeIf(trench -> !carve(trench));
		}
		if (LIVE.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, Live> entry : new ArrayList<>(LIVE.entrySet())) {
			LivingEntity user = entry.getKey();
			Live live = entry.getValue();
			if (!(user.level() instanceof ServerLevel level) || user.isRemoved() || !user.isAlive()) {
				go(live, user);
				stop(user);
			} else if (live.let < 0) {
				wind(level, user, live);
			} else {
				thrown(level, user, live, level.getGameTime() - live.let);
			}
		}
	}

	private static void wind(ServerLevel level, LivingEntity user, Live live) {
		Wind wind = user.getAttached(WIND);
		if (wind == null || !able(user) || user instanceof Player player && !GravitasKit.has(player)) {
			stop(user);
			return;
		}
		long now = level.getGameTime(), drawn = wind.drawn(now), was = wind.drawn(now - 1L);
		if (user instanceof Mob && drawn > live.until + NPC_PATIENCE + 20) {
			// (whoever it was meant for is gone)
			stop(user);
			return;
		}
		if (drawn >= TAP && was < TAP) {
			slow(user, PACE);
			sound(level, user.getEyePosition(), SoundEvents.BREEZE_INHALE, user instanceof Mob ? 1.0F : 0.5F, 0.7F);
			if (user instanceof Mob) {
				// (theirs shows from the start, not only once it's full)
				AttackTells.yellow(level, fist(user, take(user)), FULL - TAP);
			}
		}
		int take = take(user);
		if (take != wind.take()) {
			user.setAttached(WIND, new Wind(wind.start(), take, wind.take(), now, -1L, 0, wind.pace()));
		}
		if (drawn >= FULL && was < FULL) {
			AttackTells.yellow(level, fist(user, take), 8);
			AirFx.ring(level, fist(user, take), user.getLookAngle(), 0.8F);
			Shakes.around(level, user.position(), 5.0, 0.15F);
		} else if (drawn > FULL && drawn % 6 == 0) {
			Vec3 at = fist(user, take);
			level.sendParticles(MagicFx.mote(VIOLET, 0.8F), at.x, at.y, at.z, 2, 0.12, 0.12, 0.12, 0.01);
		}
		if (live.last > 0.0F && drawn >= FULL) {
			release(level, user);
			return;
		}
		if (drawn >= LOCKS && carver(user) && (user instanceof Player || live.until > FULL)) {
			gather(level, user, live, (int)drawn, drawn >= CARVES && was < CARVES);
		}
	}

	/** On past full, toward the Seacarver: the feet lock, and the air drags whoever is ahead in toward the fist. */
	private static void gather(ServerLevel level, LivingEntity user, Live live, int drawn, boolean ready) {
		if (!live.locked) {
			live.locked = true;
			slow(user, -1.0);
			sound(level, user.position(), SoundEvents.WARDEN_HEARTBEAT, 1.4F, 0.6F);
		}
		float grown = Mth.clamp((drawn - LOCKS) / (float)(CARVES - LOCKS), 0.0F, 1.0F);
		Vec3 eye = user.getEyePosition(), look = user.getLookAngle().normalize(), to = eye.add(look.scale(1.8));
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(DRAGS), e -> !GravitasActs.spares(user, e))) {
			Vec3 at = target.getBoundingBox().getCenter(), gap = to.subtract(at);
			double d = gap.length();
			if (d < 1.0 || d > DRAGS || at.subtract(eye).normalize().dot(look) < 0.5 || !user.hasLineOfSight(target)) {
				continue;
			}
			double pull = DRAG * (0.5 + grown) * (1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			Vec3 motion = target.getDeltaMovement().add(gap.scale(pull / d));
			if (pull > 0.0 && motion.length() <= Math.max(DRAG_MOST, target.getDeltaMovement().length())) {
				target.setDeltaMovement(motion);
				target.syncVelocity = true;
				target.needsSync = true;
			}
		}
		if (drawn % 4 == 0) {
			Vec3 side = new Vec3(-look.z, 0.0, look.x).scale((level.getRandom().nextDouble() - 0.5) * 5.0);
			Vec3 far = eye.add(look.scale(6.0 + level.getRandom().nextDouble() * 4.0)).add(side).add(0.0, level.getRandom().nextDouble() - 0.8, 0.0);
			AirFx.rush(level, far, far.lerp(to, 0.45));
		}
		if (drawn % 16 == 0) {
			sound(level, user.position(), SoundEvents.BREEZE_INHALE, 0.8F, 0.5F + 0.3F * grown);
			Shakes.around(level, user.position(), 12.0, 0.15F + 0.35F * grown);
		}
		if (ready) {
			AttackTells.yellow(level, fist(user, take(user)), 10);
			AirFx.shockwave(level, user.position(), 4.0F);
			sound(level, user.position(), SoundEvents.WARDEN_HEARTBEAT, 2.0F, 0.9F);
		}
	}

	/** One tick of a Seacarver's trench: the next stretch of ground torn out, and whoever stands over it struck and thrown aside; false when done. */
	private static boolean carve(Trench trench) {
		ServerLevel level = trench.level;
		double from = trench.far, to = Math.min(LONG, from + CARVE_SPEED);
		trench.far = to;
		Vec3 way = trench.way, right = trench.right;
		Vec3 middle = trench.from.add(way.scale((from + to) * 0.5));
		if (GravitasActs.mayBreak(level, trench.by)) {
			// (each step of ground once: walked in halves, so a slanting trench leaves no ribs)
			Set<BlockPos> done = new HashSet<>();
			for (double d = from; d < to; d += 0.5) {
				if (trench.bore) {
					BlockPos core = BlockPos.containing(trench.from.add(way.scale(d + 1.0)));
					for (BlockPos pos : BlockPos.betweenClosed(core.offset(-WIDE, -WIDE, -WIDE), core.offset(WIDE, WIDE, WIDE))) {
						// (round, not square)
						if (pos.distManhattan(core) <= WIDE + 1 && done.add(pos.immutable())) {
							tear(level, trench, pos.immutable());
						}
					}
					continue;
				}
				for (double w = -WIDE; w <= WIDE; w += 0.5) {
					Vec3 at = trench.from.add(way.scale(d + 1.0)).add(right.scale(w));
					BlockPos column = BlockPos.containing(at.x, trench.from.y - 0.5, at.z);
					if (done.add(column)) {
						int deep = Math.abs(w) < 0.75 ? DEEP : SIDES;
						for (int y = 2; y > -deep; y--) {
							tear(level, trench, column.above(y));
						}
					}
				}
			}
			BlockState ground = Spectacle.ground(level, middle.add(right.scale(WIDE + 1.0)));
			if (ground != null) {
				for (int side = -1; side <= 1; side += 2) {
					Vec3 edge = middle.add(right.scale(side * (WIDE + 0.6)));
					level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), true, false, edge.x, edge.y + 0.3, edge.z, 14, 0.4, 0.3, 0.4, 0.25);
				}
				sound(level, middle, ground.getSoundType().getBreakSound(), 1.2F, 0.6F);
			}
		}
		AABB box = new AABB(middle, middle).inflate(WIDE + 1.0, 2.5, WIDE + 1.0);
		float harm = GravitasActs.BASE * CARVE_HARM * trench.strength;
		boolean landed = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> !GravitasActs.spares(trench.by, e) && !trench.struck.contains(e))) {
			trench.struck.add(target);
			VioletBlow.Met met = VioletBlow.strike(level, trench.by, target, harm, true);
			if (met == VioletBlow.Met.LANDED) {
				landed = true;
				double side = target.position().subtract(trench.from).dot(right) >= 0.0 ? 0.5 : -0.5;
				send(trench.by, target, way.scale(1.7).add(right.scale(side)).add(0.0, 0.75, 0.0).scale(GravitasActs.reach(trench.strength)), GravitasActs.BASE * FULL_HARM * trench.strength);
			}
		}
		if (landed) {
			GravitasActs.practised(trench.by, GravitasMove.SONIC_PUNCH, true);
		}
		AirFx.shockwave(level, middle, 2.2F);
		Shakes.around(level, middle, 20.0, 0.7F);
		return to < LONG && !trench.by.isRemoved();
	}

	/** One block of a trench goes, with nothing left of it; it comes back in its own time where the server lets the ground. */
	private static void tear(ServerLevel level, Trench trench, BlockPos pos) {
		if (GravitasActs.canBreak(level, trench.by, pos, trench.strength)) {
			TerrainReturn.record(level, pos);
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		}
	}

	/**
	 * Lets a Seacarver go. Standing with the look about level, the trench starts at the feet and runs flat ahead. Otherwise it goes where
	 * the crosshair is: along the ground from there (from under whoever is in the way first), or straight along the look, through a wall,
	 * a ceiling or the open air.
	 */
	private static void carveFrom(ServerLevel level, LivingEntity user, Live live) {
		Vec3 way = live.way, flat = new Vec3(way.x, 0.0, way.z);
		flat = flat.lengthSqr() < 0.01 ? GravitasActs.forward(user) : flat.normalize();
		if (user.onGround() && !GravitasActs.flying(user) && Math.abs(way.y) <= CARVE_LEVEL) {
			TRENCHES.add(new Trench(user, level, user.position(), flat, false, live.strength));
		} else {
			Vec3 eye = user.getEyePosition();
			BlockHitResult hit = met(level, user, eye, way, LONG);
			LivingEntity seen = nearest(level, user, eye, way, LONG);
			Vec3 ground = seen != null ? seen.onGround() ? seen.position() : null
				: hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.UP ? hit.getLocation() : null;
			// (the first stretch it tears is a block on from where it starts)
			TRENCHES.add(ground != null && way.y < 0.0 ? new Trench(user, level, ground.subtract(flat), flat, false, live.strength)
				: new Trench(user, level, eye, way, true, live.strength));
		}
		Vec3 at = user.getEyePosition().add(live.way.scale(1.6));
		ZFighterSenses.impactFrame(level, at);
		AirFx.blast(level, at, 3.0F);
		AirFx.ring(level, at, live.way, 4.5F);
		sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), 1.6F, 0.7F);
		sound(level, at, SoundEvents.WARDEN_SONIC_BOOM, 0.8F, 0.8F);
		Shakes.around(level, at, 40.0, 1.8F);
	}

	/** About where the drawn-back fist is, for its glow. */
	private static Vec3 fist(LivingEntity user, int take) {
		Vec3 ahead = GravitasActs.forward(user);
		Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
		double tall = user.getBbHeight();
		return user.position().add(right.scale(0.45)).add(ahead.scale(-0.4)).add(0.0, tall * (take == OVERHAND ? 1.0 : take == RISING ? 0.35 : 0.68), 0.0);
	}

	private static void thrown(ServerLevel level, LivingEntity user, Live live, long since) {
		if (since >= HIT && !live.struck) {
			live.struck = true;
			if (user instanceof Player) {
				// (where the crosshair is as it lands, not a moment before)
				live.way = user.getLookAngle().normalize();
			}
			if (live.stage == 2) {
				carveFrom(level, user, live);
			} else {
				land(level, user, live);
			}
		}
		if (since < THROUGH) {
			for (LivingEntity target : live.held.keySet()) {
				still(target);
			}
			if (!live.held.isEmpty()) {
				still(user);
			}
		} else {
			go(live, user);
		}
		if (since >= HOME) {
			stop(user);
		}
	}

	private static void still(LivingEntity body) {
		body.setDeltaMovement(Vec3.ZERO);
		body.syncVelocity = true;
		body.needsSync = true;
		body.resetFallDistance();
	}

	// ---- landing ------------------------------------------------------------------------------------------------------

	/**
	 * The fist lands where the crosshair is: in the nearest there, and a full one's shockwave on everyone behind them. With nobody in the
	 * fist's reach a full one goes on to whatever the crosshair is on, as far as the shockwave goes: someone, or the ground or a wall,
	 * which breaks, and whoever stands by it is thrown.
	 */
	private static void land(ServerLevel level, LivingEntity user, Live live) {
		boolean full = live.stage > 0;
		boolean last = live.last > 0.0F;
		float harm = last ? live.last : GravitasActs.BASE * (full ? FULL_HARM : HALF_HARM) * live.strength;
		if (last) {
			WholeGold.spent(user);
		}
		double grown = GravitasActs.reach(live.strength), reach = full ? FULL_REACH : REACH;
		Vec3 from = user.getEyePosition(), way = live.way;
		LivingEntity first = nearest(level, user, from, way, reach);
		if (first == null && live.take == RISING) {
			// (from low it comes up through whoever is close, whatever their height)
			Vec3 low = user.position().add(0.0, user.getBbHeight() * 0.6, 0.0), ahead = GravitasActs.forward(user);
			first = nearest(level, user, low, ahead, reach);
			if (first != null) {
				from = low;
				way = ahead;
			}
		}
		LivingEntity seen = first == null && full ? nearest(level, user, from, way, WAVE_REACH) : first;
		BlockHitResult hit = null;
		if (seen == null) {
			double far = !full ? FULL_REACH : aimsFar(user) ? made(level, from, way) : WAVE_REACH;
			hit = met(level, user, from, way, far);
			if (far > WAVE_REACH) {
				// (nobody past where the look ends)
				seen = nearest(level, user, from, way, hit.getLocation().distanceTo(from) + 0.5);
			}
			if (seen != null) {
				hit = null;
			}
		}
		boolean wall = hit != null && hit.getType() == HitResult.Type.BLOCK;
		boolean landed = false;
		if (first != null) {
			VioletBlow.Met met = VioletBlow.strike(level, user, first, harm, full);
			if (met == VioletBlow.Met.PARRIED) {
				// (turned aside: nothing goes on behind it)
				return;
			}
			landed = met == VioletBlow.Met.LANDED;
			if (landed) {
				Vec3 throwing = throwing(live, way, grown);
				if (full && first.isAlive()) {
					live.held.put(first, throwing);
					still(first);
					ZFighterSenses.impactFrame(level, first.getBoundingBox().getCenter());
				} else {
					send(user, first, throwing, harm);
				}
			}
		} else {
			for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(FULL_REACH), e -> e != user)) {
				VioletBlow.slipped(user, near);
			}
		}
		Vec3 fist = from.add(way.scale(1.6)), at = seen != null ? seen.getBoundingBox().getCenter() : wall ? hit.getLocation() : fist;
		if (full) {
			double off = at.distanceTo(from);
			float share = last ? (float)Mth.clampedMap(off, FULL_REACH, FAR_REACH, 1.0F, LAST_FAR) : share(off);
			double wide = last ? LAST_WIDE : 1.0;
			if (last) {
				ZFighterSenses.impactFrame(level, at);
			}
			Set<LivingEntity> behind = new LinkedHashSet<>(GravitasActs.cone(level, user, from, way, WAVE_REACH * grown, 1.0));
			if (seen != null) {
				behind.add(seen);
			}
			behind.remove(first);
			Vec3 on = throwing(live, way, grown).scale(0.7);
			for (LivingEntity other : behind) {
				float hard = harm * (other == seen ? share : WAVE);
				if (VioletBlow.strike(level, user, other, hard, false) == VioletBlow.Met.LANDED) {
					landed = true;
					send(user, other, on, hard);
				}
			}
			if (wall) {
				landed |= burst(level, user, at.add(hit.getDirection().getUnitVec3().scale(0.3)), harm * share, grown * wide, behind);
				BlockState struck = level.getBlockState(hit.getBlockPos());
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, struck), true, false, at.x, at.y, at.z, 40, 0.6, 0.6, 0.6, 0.3);
				// (it breaks from there on in: a block back, since the first of a cone is a block on)
				GravitasActs.breakCone(level, user, at.subtract(way), way, WAVE_REACH * (0.25 + 0.5 * share) * grown * wide, live.strength);
				Spectacle.impact(level, at, 0.4F + 0.5F * live.strength);
			} else {
				GravitasActs.breakCone(level, user, from, way, WAVE_REACH * 0.5 * grown, live.strength);
				if (live.take != COIL) {
					Spectacle.impact(level, live.take == OVERHAND ? at : user.position(), 0.4F + 0.5F * live.strength);
				}
			}
			if (at.distanceToSqr(fist) > 4.0) {
				// (the air it drives there, from the fist on)
				AirFx.rush(level, at, fist);
			}
			for (double d = 8.0; d < off - 4.0; d += 10.0) {
				AirFx.ring(level, from.add(way.scale(d)), way, (float)(0.8 + grown));
			}
			if (off > WAVE_REACH) {
				sound(level, from, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, 0.5F);
			}
			AirFx.blast(level, at, (float)(1.2 + 1.4 * grown));
			AirFx.ring(level, wall ? at.subtract(way.scale(0.5)) : at.add(way.scale(1.5)), way, (float)(1.5 + 2.5 * grown));
		} else {
			AirFx.ring(level, at, way, (float)(0.8 + grown));
		}
		sound(level, at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.4F, full ? 0.5F : 0.7F);
		sound(level, at, SoundEvents.GENERIC_EXPLODE.value(), full ? 0.6F + 0.6F * (float)grown : 0.4F, full ? 1.0F : 1.5F);
		Shakes.around(level, at, full ? 24.0 : 10.0, full ? 0.6F + 1.0F * (float)grown : 0.4F);
		GravitasActs.practised(user, GravitasMove.SONIC_PUNCH, landed);
	}

	/** A full one broke the ground or a wall just by {@code at}: whoever is round there and not in {@code had} is hurt and thrown out from it. */
	private static boolean burst(ServerLevel level, LivingEntity user, Vec3 at, float harm, double grown, Set<LivingEntity> had) {
		double radius = BURST * grown;
		boolean landed = false;
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), e -> !GravitasActs.spares(user, e) && !had.contains(e))) {
			Vec3 to = target.getBoundingBox().getCenter().subtract(at);
			if (target.getBoundingBox().distanceToSqr(at) > radius * radius || met(level, user, at, to.normalize(), to.length()).getType() == HitResult.Type.BLOCK
				|| VioletBlow.strike(level, user, target, harm, false) != VioletBlow.Met.LANDED) {
				continue;
			}
			landed = true;
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			send(user, target, (flat.lengthSqr() < 0.01 ? Vec3.ZERO : flat.normalize().scale(BURST_OUT)).add(0.0, BURST_UP, 0.0).scale(grown), harm);
		}
		return landed;
	}

	/** What is left of a full one's harm {@code off} blocks away, past the fist itself: the shockwave's, then less and less to {@link #FAR}. */
	static float share(double off) {
		return (float)Mth.clampedMap(off, WAVE_REACH, FAR_REACH, WAVE, FAR);
	}

	/** {@code user}'s full punch goes as far as they can aim it: a player's does. */
	private static boolean aimsFar(LivingEntity user) {
		return user instanceof Player || TEST_CARVERS.contains(user);
	}

	/** How far along {@code way} the land is made and loaded, {@link #FAR_REACH} at most (a look across land that isn't would wait for it). */
	private static double made(ServerLevel level, Vec3 from, Vec3 way) {
		for (double d = 4.0; d < FAR_REACH + 4.0; d += 4.0) {
			Vec3 at = from.add(way.scale(Math.min(d, FAR_REACH)));
			if (!Loaded.made(level, Mth.floor(at.x), Mth.floor(at.z))) {
				return Math.max(FULL_REACH, d - 8.0);
			}
		}
		return FAR_REACH;
	}

	/** What {@code user}'s look meets first of the ground and walls, {@code reach} along {@code way} from {@code from}. */
	private static BlockHitResult met(ServerLevel level, LivingEntity user, Vec3 from, Vec3 way, double reach) {
		return level.clip(new ClipContext(from, from.add(way.scale(reach)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, user));
	}

	/** Whoever the fist meets first within {@code reach} along {@code way}: near its line, wider close in. */
	private static @Nullable LivingEntity nearest(ServerLevel level, LivingEntity user, Vec3 from, Vec3 way, double reach) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		AABB box = user.getBoundingBox().expandTowards(way.scale(reach)).inflate(1.0);
		for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, box, e -> !GravitasActs.spares(user, e))) {
			AABB body = target.getBoundingBox();
			Vec3 near = new Vec3(Mth.clamp(from.x, body.minX, body.maxX), Mth.clamp(from.y, body.minY, body.maxY), Mth.clamp(from.z, body.minZ, body.maxZ));
			double d = near.distanceTo(from);
			boolean along = body.inflate(0.6).clip(from, from.add(way.scale(reach))).isPresent() || body.inflate(0.6).contains(from);
			if (d <= reach && d < bestD && along && user.hasLineOfSight(target)) {
				best = target;
				bestD = d;
			}
		}
		return best;
	}

	/** Where someone hit goes, at full strength the whole of it. */
	private static Vec3 throwing(Live live, Vec3 way, double grown) {
		double share = grown * (live.stage > 0 ? 1.0 : HALF_THROW);
		Vec3 flat = new Vec3(way.x, 0.0, way.z);
		return switch (live.take) {
			case OVERHAND -> new Vec3(flat.x * 0.35, -DOWN, flat.z * 0.35).scale(share);
			case RISING -> new Vec3(flat.x * 0.15, UP, flat.z * 0.15).scale(share);
			default -> way.scale(ALONG).scale(share).add(0.0, 0.3, 0.0);
		};
	}

	/** The beat is over: whoever the fist was in goes. */
	private static void go(Live live, LivingEntity user) {
		if (live.held.isEmpty()) {
			return;
		}
		float harm = live.last > 0.0F ? live.last : GravitasActs.BASE * FULL_HARM * live.strength;
		live.held.forEach((target, motion) -> {
			if (target.isAlive() && !target.isRemoved()) {
				send(user, target, motion, harm);
			}
		});
		live.held.clear();
	}

	/** {@code target} is thrown at {@code motion}, limp if they can be, and slams into what they meet; into the ground at once if they stand on it. */
	static void send(LivingEntity user, LivingEntity target, Vec3 motion, float harm) {
		motion = motion.scale(1.0 - Math.min(1.0, target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
		if (motion.lengthSqr() < 1.0E-4) {
			return;
		}
		if (motion.y < -0.5 && target.onGround() && target.level() instanceof ServerLevel level) {
			// (already down there: the ground takes it, and they come up off it)
			Spectacle.impact(level, target.position(), (float)Math.min(1.0, -motion.y / DOWN));
			motion = new Vec3(motion.x, 0.45, motion.z);
		}
		boolean limp = target.isAlive() && motion.length() > 0.8 && VioletBlow.limp(target, motion);
		if (!limp) {
			target.setDeltaMovement(motion);
			target.syncVelocity = true;
			target.needsSync = true;
		}
		if (limp) {
			ZFighterImpact.flungLimp(target, user, harm * GravitasActs.SLAM);
		} else if (target.isAlive() && motion.length() > 0.8) {
			ZFighterImpact.flung(target, user, harm * GravitasActs.SLAM);
		}
	}

	// ---- the Solmeri ------------------------------------------------------------------------------------------------

	/**
	 * On a Solmeri's fighting step against {@code foe}: true while they are busy with a charged punch, and nothing else of theirs goes.
	 * Warriors and the ruler begin one now and then from a little way off, come on with the arm back, and let go once it's full and the
	 * foe is in reach, or when they have waited long enough.
	 */
	public static boolean npc(ServerLevel level, Mob mob, LivingEntity foe, int standing) {
		Live live = LIVE.get(mob);
		if (live != null) {
			mob.getLookControl().setLookAt(foe, 60.0F, 60.0F);
			if (live.let >= 0) {
				mob.getNavigation().stop();
				return true;
			}
			long drawn = drawn(mob);
			double gap = mob.distanceTo(foe), reach = live.until > FULL ? LONG * 0.7 : NPC_LETS_GO;
			if (live.locked || gap <= NPC_LETS_GO * 0.8) {
				mob.getNavigation().stop();
			} else {
				mob.getNavigation().moveTo(foe, 1.3);
			}
			if (drawn >= live.until + 2 && gap <= reach || drawn > live.until + NPC_PATIENCE) {
				mob.lookAt(foe, 180.0F, 180.0F);
				release(level, mob);
			}
			return true;
		}
		if (standing < Solmeri.WARRIOR || standing > Solmeri.RULER || mob.getRandom().nextInt(NPC_EVERY) != 0 || mob.distanceTo(foe) > NPC_FROM
			|| !mob.hasLineOfSight(foe) || GravitasActs.waiting(mob, GravitasMove.SONIC_PUNCH) > 0L) {
			return false;
		}
		mob.lookAt(foe, 180.0F, 180.0F);
		boolean carves = standing == Solmeri.RULER && carver(mob) && mob.onGround() && mob.getRandom().nextFloat() < NPC_CARVES;
		if (!start(level, mob, GravitasActs.NPC_STRENGTH[standing], carves ? CARVES : FULL)) {
			return false;
		}
		live = LIVE.get(mob);
		live.as = mob.onGround() ? !carves && mob.getRandom().nextFloat() < NPC_RISING ? RISING : COIL : -1;
		return true;
	}

	private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.PLAYERS, volume, pitch);
	}
}
