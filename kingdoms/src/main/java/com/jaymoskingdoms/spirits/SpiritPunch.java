package com.jaymoskingdoms.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.PowersCompat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.467) The strong strike every spirit has. Andy: "each spirit should have a strong strike attack that whips the fist
 * straight forward within your view, and when one of these punches clashes with another you get a barrage style clash". The
 * spirit's fist shoots straight out along your aim ({@link Poses#PUNCH}: the arm stretches the whole way, as a far hand
 * does) and hits the first thing in line within its reach, each spirit in its own way ({@link #DAMAGE}...): Grimsby a quick
 * hard jab, Varro a slow heavy blow that throws, Ambrose even, Thessaly a long light flick, the Quiet One by its size this
 * summon. A punch into the air still goes out (and costs its mana).
 * <p>
 * Two punches meeting: a punch at another keeper whose spirit is out lands {@link #TRAVEL} ticks late; if they punch back at
 * you within {@link SpiritBarrage#MEET_WINDOW} ticks, the fists meet and neither lands, and a barrage clash begins
 * ({@link SpiritBarrage}). A folk keeper (court wizard, hermit) punched with its spirit out answers in kind one time in two
 * ({@link #FOLK_ANSWER}).
 */
public final class SpiritPunch implements Move {
	public static final SpiritPunch MOVE = new SpiritPunch();

	/** Per kind (Grimsby, Varro, Ambrose, Thessaly, the Quiet One): the blow's hurt, its cooldown (ticks), reach (blocks), knockback. */
	static final float[] DAMAGE = {6.5F, 9.0F, 6.0F, 4.5F, 6.0F};
	static final int[] COOLDOWN = {16, 26, 18, 10, 16};
	static final double[] REACH = {7.0, 6.0, 7.0, 10.0, 7.0};
	static final double[] KNOCK = {0.9, 1.6, 1.0, 0.6, 1.0};
	/** Mana a punch costs; the screen shake on a hit. */
	static final float COST = 5.0F, SHAKE = 0.25F;
	/** Ticks a punch at a keeper with their spirit out takes to land (theirs may meet it first). */
	static final int TRAVEL = 3;
	/** The chance a folk keeper answers a punch with its own (a barrage), and how well it keeps the beat (0-1, by its level). */
	static final float FOLK_ANSWER = 0.5F, FOLK_SKILL = 0.3F, FOLK_SKILL_PER_LEVEL = 0.03F, FOLK_SKILL_MAX = 0.85F;

	/**
	 * The barrage (Andy: "a barrage attack activated by holding the strong strike"): hold the key {@link #RUSH_HOLD} ticks or
	 * more and let go, and the spirit's fists pound ahead for {@link #RUSH_TICKS}, a blow every {@link #RUSH_EVERY} at whatever
	 * is first in line along your aim, each for {@link #RUSH_SHARE} of a punch's hurt and a little push; {@link #RUSH_COST} more
	 * mana, and the punch then rests {@link #RUSH_REST} ticks.
	 */
	static final int RUSH_HOLD = 14, RUSH_TICKS = 32, RUSH_EVERY = 3, RUSH_REST = 120;
	static final float RUSH_SHARE = 0.35F, RUSH_COST = 14.0F;
	static final double RUSH_KNOCK = 0.15;
	/**
	 * (spirit-stands a3) Ambrose's barrage is a rush of open palms: each is {@link #PALM_SHARE} of another's barrage blow, pushes
	 * {@link #PALM_PUSH} and staggers {@link #PALM_STAGGER} ticks; the end throws ({@link #PALM_THROW} times the knock, lifted
	 * {@link #PALM_LIFT}) and leaves it down {@link #PALM_DOWN} ticks.
	 */
	static final float PALM_SHARE = 0.4F;
	static final double PALM_PUSH = 0.45, PALM_THROW = 1.8, PALM_LIFT = 0.55;
	static final int PALM_STAGGER = 8, PALM_DOWN = 30;
static final float RING_RADIUS = 1.5F;
static final int RING_COLOR = 0xFFFFFF;
static final double WAVE_DISTANCE = 5.0;
static final float WAVE_WIDTH = 1.5F;
static final int WAVE_COLOR = 0xD0D0D0;
static final int WAVE_TICKS = 10;

	/**
	 * The jab (spirit-stands pick b5): in the command stance with the main hand empty, a left click is the spirit's quick jab,
	 * {@link #JAB_SHARE} of its strong strike, reaching {@link #JAB_REACH}, no mana, a little back on a hit (as every landed
	 * blow gives, {@link SpiritStance#REFUND}); a jab every {@link #JAB_GAP} ticks at most.
	 */
	static final float JAB_SHARE = 0.5F;
	static final double JAB_REACH = 4.5, JAB_KNOCK = 0.35;
	static final int JAB_GAP = 8;
	/** A barrage roots what it pounds (b10): the most speed left to it each tick. */
	static final double ROOT_KEEP = 0.0;

	/** Barrages under way: by thrower, the game time it ends. */
	private static final Map<UUID, Long> RUSHES = new HashMap<>();
	/** The hurt each barrage has stored, by thrower: by the pounded thing's id (b10: it all lands at the end). */
	private static final Map<UUID, Map<Integer, Float>> STORED = new HashMap<>();
	/** Game time each keeper may jab again. */
	private static final Map<UUID, Long> JABS = new HashMap<>();

	/** A punch on its way: who threw it, at whom, when it was thrown, when it lands, and how hard. */
	private record Pending(UUID from, LivingEntity target, long thrown, long lands, float damage, double knock, Vec3 look) {
	}

	/** Punches thrown at keepers, by thrower: the last one each. */
	private static final Map<UUID, Pending> PENDING = new HashMap<>();

	private SpiritPunch() {
	}

	@Override
	public String id() {
		return "punch";
	}

	@Override
	public float cost() {
		return COST;
	}

	@Override
	public int cooldown() {
		return COOLDOWN[0];
	}

	@Override
	public int level() {
		return 1;
	}

	@Override
	public int pose() {
		return Poses.PUNCH;
	}

	private static int kind(SpiritState state) {
		return Math.clamp(state.kind(), 0, DAMAGE.length - 1);
	}

	/** The Quiet One's size this summon (1 for the others). */
	private static float size(SpiritState state) {
		return state.kind() == Spirits.QUIET ? Math.max(0.5F, state.scale() / 100.0F) : 1.0F;
	}

	@Override
	public boolean charges() {
		return true;
	}

	@Override
	public boolean cast(ServerPlayer player, SpiritState state, int charge) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (charge >= RUSH_HOLD && !RUSHES.containsKey(player.getUUID())) {
			if (!Mana.canPay(player, COST + RUSH_COST)) {
				return false;
			}
			Mana.pay(player, RUSH_COST, intent());
			RUSHES.put(player.getUUID(), level.getServer().overworld().getGameTime() + RUSH_TICKS);
			CastHints.setCooldown(player, RUSH_REST);
			CastHints.setReach(player, REACH[kind(state)] * 0.6);
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.WARDEN_SONIC_CHARGE, SoundSource.PLAYERS, 0.6F, 1.6F);
			return true;
		}
		int kind = kind(state);
		float size = size(state);
		double reach = REACH[kind] * Math.min(1.5F, size);
		CastHints.setCooldown(player, COOLDOWN[kind]);
		// (t1) Thessaly's flick starts where she stands off, at what you aim at
		Vec3 eye = ThessalyStand.origin(player);
		Vec3 look = ThessalyStand.aim(player, eye, reach);
		Vec3 end = eye.add(look.scale(reach));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		AABB box = new AABB(eye, end).inflate(1.0);
		EntityHitResult found = ProjectileUtil.getEntityHitResult(level, player, eye, end, box,
			e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !HandMoves.ally(player, l), 0.3F);
		LivingEntity target = found != null && found.getEntity() instanceof LivingEntity l ? l : null;
		Vec3 at = target != null ? found.getLocation() : end;
		if (target == null) {
			// (b8) a spirit's fist can strike another's stepped-out figure: what it takes, its keeper takes
			LivingEntity keeper = figureIn(level, player, eye, end);
			if (keeper != null) {
				target = keeper;
				at = keeper.position();
			}
		}
		CastHints.setReach(player, Math.max(1.0, at.distanceTo(eye)));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F,
			1.5F - 0.1F * kind);
		if (target == null) {
			return true;
		}
		float damage = DAMAGE[kind] * Spirits.damageScale(state) * size;
		double knock = KNOCK[kind] * Math.min(1.5F, size);
		if (!meets(level, player, target, damage, knock, look)) {
			land(level, player, target, damage, knock, look);
		}
		return true;
	}

	/**
	 * A strong strike of {@code player}'s (a spirit's punch, the Reaper's cut) thrown at {@code target}: if they fight too (a
	 * spirit out, a Reaper from its Reach), it lands {@link #TRAVEL} ticks late, or meets theirs and a barrage clash begins; a
	 * folk keeper may answer in kind. True when it was taken so (the caller lands nothing now).
	 */
	static boolean meets(ServerLevel level, ServerPlayer player, LivingEntity target, float damage, double knock, Vec3 look) {
		if (!SpiritStance.fights(target) || SpiritBarrage.busy(target) || SpiritClash.inClash(player)) {
			return false;
		}
		long now = level.getGameTime();
		if (target instanceof ServerPlayer other) {
			// theirs at you, still on its way or just landed: the fists (or the scythes) meet
			Pending theirs = PENDING.get(other.getUUID());
			if (theirs != null && theirs.target() == player && now - theirs.thrown() <= SpiritBarrage.MEET_WINDOW
				&& SpiritBarrage.meet(other, player)) {
				PENDING.remove(other.getUUID());
				return true;
			}
			PENDING.put(player.getUUID(), new Pending(player.getUUID(), other, now, now + TRAVEL, damage, knock, look));
			return true;
		}
		if (FolkSpirits.keeper(target) && !com.jaymoskingdoms.RoadKeepers.offering(target) && target.getRandom().nextFloat() < FOLK_ANSWER) {
			LivingEntity folk = target;
			SpiritState theirs = Spirits.state(folk);
			float skill = Math.min(FOLK_SKILL_MAX, FOLK_SKILL + FOLK_SKILL_PER_LEVEL * (theirs == null ? 1 : theirs.level()));
			return SpiritBarrage.start(player, folk, skill, null);
		}
		return false;
	}

	/** The keeper whose stepped-out figure the line from {@code from} to {@code to} crosses first, or null. */
	static @org.jspecify.annotations.Nullable LivingEntity figureIn(ServerLevel level, LivingEntity self, Vec3 from, Vec3 to) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		AABB around = new AABB(from, to).inflate(2.0);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, around, e -> e != self && e.isAlive() && SpiritStance.fights(e))) {
			AABB box = SpiritStance.figureBox(e);
			if (box == null || SpiritFoes.ally(self, e)) {
				continue;
			}
			java.util.Optional<Vec3> hit = box.clip(from, to);
			if (hit.isPresent() && hit.get().distanceToSqr(from) < bestD) {
				bestD = hit.get().distanceToSqr(from);
				best = e;
			}
		}
		return best;
	}

	/**
	 * A strong strike thrown by the spirit itself at {@code target} (the guard stance's own blows): {@code share} of the punch,
	 * no barrage, no clash.
	 */
	static void strikeAt(ServerPlayer player, SpiritState state, LivingEntity target, float share) {
		if (!(player.level() instanceof ServerLevel level) || !target.isAlive()) {
			return;
		}
		int kind = kind(state);
		float size = size(state);
		Vec3 eye = ThessalyStand.origin(player);
		Vec3 look = target.getBoundingBox().getCenter().subtract(eye);
		Spirits.show(player, Poses.PUNCH, Math.max(1.0, look.length()));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.6F, 1.5F - 0.1F * kind);
		land(level, player, target, DAMAGE[kind] * Spirits.damageScale(state) * size * share, KNOCK[kind] * Math.min(1.5F, size) * share,
			look.lengthSqr() < 1.0E-4 ? player.getLookAngle() : look.normalize());
	}

	/** b5: the spirit's quick jab at what the keeper looks at (no mana; a little back on a hit). */
	static void jab(ServerPlayer player, SpiritState state) {
		if (!(player.level() instanceof ServerLevel level) || SpiritBarrage.busy(player) || SpiritClash.inClash(player)
			|| !player.getMainHandItem().isEmpty() || SpiritStance.effective(player, state) != SpiritStance.COMMAND || Grue.born(state)) {
			return;
		}
		long now = level.getGameTime();
		if (now < JABS.getOrDefault(player.getUUID(), Long.MIN_VALUE)) {
			return;
		}
		JABS.put(player.getUUID(), now + JAB_GAP);
		int kind = kind(state);
		float size = size(state);
		double reach = JAB_REACH + (SpiritStance.stepped(player) ? SpiritStance.STEP_AHEAD : 0.0);
		Vec3 eye = ThessalyStand.origin(player), look = ThessalyStand.aim(player, eye, reach), end = eye.add(look.scale(reach));
		HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() != HitResult.Type.MISS) {
			end = wall.getLocation();
		}
		AABB box = new AABB(eye, end).inflate(1.0);
		EntityHitResult found = ProjectileUtil.getEntityHitResult(level, player, eye, end, box,
			e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !HandMoves.ally(player, l), 0.3F);
		LivingEntity target = found != null && found.getEntity() instanceof LivingEntity l ? l : figureIn(level, player, eye, end);
		Spirits.show(player, Poses.PUNCH, target == null ? reach : Math.max(1.0, target.distanceTo(player)));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.6F,
			1.6F - 0.1F * kind);
		if (target == null) {
			return;
		}
		// (its mana back on a hit is every landed blow's: SpiritFoes.landed)
		land(level, player, target, DAMAGE[kind] * Spirits.damageScale(state) * size * JAB_SHARE, JAB_KNOCK, look);
	}

	/** The blow lands on {@code target}: the hurt, the throw along {@code look}, the burst, the shake. */
	static void land(ServerLevel level, ServerPlayer player, LivingEntity target, float damage, double knock, Vec3 look) {
		if (!target.isAlive()) {
			return;
		}
		SpiritState mine = Spirits.state(player);
		if (mine == null && ReaperStand.out(player)) {
			// (the Reaper's scythe: its own cut, smoke not mana)
			ReaperStand.landed(level, player, target, damage, knock, look);
			return;
		}
		if (mine != null && mine.kind() == Spirits.THESSALY) {
			// (p7) Thessaly's long flick: the opportunist and the long shot
			damage = SpiritInstincts.far(player, target, damage);
		}
		if (SpiritFoes.strike(level, player, target, damage)) {
			target.knockback(knock, -look.x, -look.z, SpiritFoes.source(level, player), 0.0F);
			target.syncVelocity = true;
		}
		Vec3 hit = target.getBoundingBox().getCenter();
		Vec3 feet = target.position().add(0.0, 0.1, 0.0);
		Mana.sendSeen(level, Mana.MOTE, hit.x, hit.y, hit.z, 12, 0.3, 0.3, 0.3, 0.12);
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, hit.x, hit.y, hit.z, 6, 0.2, 0.2, 0.2, 0.3);
		Fx.ring(level, feet, RING_RADIUS, RING_COLOR);
		Fx.wave(level, feet, look, WAVE_DISTANCE, WAVE_WIDTH, WAVE_COLOR, WAVE_TICKS);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.8F);
		PowersCompat.shake(player, SHAKE);
		if (target instanceof ServerPlayer struck) {
			PowersCompat.shake(struck, SHAKE * 2.0F);
		}
	}

	/**
	 * The Reaper's barrage (r1, the whirling scythe), from its keeper's held left click: as a spirit's, {@link #RUSH_TICKS} of
	 * blows along their aim, rooting and storing. False if they can't pay.
	 */
	static boolean rush(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || RUSHES.containsKey(player.getUUID()) || !Mana.canPay(player, COST + RUSH_COST)) {
			return false;
		}
		Mana.pay(player, RUSH_COST, Mana.HARM);
		RUSHES.put(player.getUUID(), level.getServer().overworld().getGameTime() + RUSH_TICKS);
		return true;
	}

	/** Every tick: each barrage's next blow, at whatever is first along its thrower's aim. */
	private static void rushes(MinecraftServer server, long now) {
		RUSHES.entrySet().removeIf(e -> {
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			SpiritState state = player == null ? null : Spirits.state(player);
			boolean reaper = player != null && state == null && ReaperStand.out(player);
			if (player == null || !reaper && (state == null || !state.out()) || !player.isAlive() || SpiritBarrage.busy(player) || now >= e.getValue()) {
				release(server, e.getKey(), player);
				return true;
			}
			if ((now - e.getValue()) % RUSH_EVERY != 0L || !(player.level() instanceof ServerLevel level)) {
				return false;
			}
			double reach = reaper ? ReaperStand.REACH * 0.6 : REACH[kind(state)] * 0.6;
			Vec3 eye = ThessalyStand.origin(player), look = ThessalyStand.aim(player, eye, reach), end = eye.add(look.scale(reach));
			HitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
			if (wall.getType() != HitResult.Type.MISS) {
				end = wall.getLocation();
			}
			AABB box = new AABB(eye, end).inflate(1.2);
			boolean palms = !reaper && state.kind() == Spirits.AMBROSE;
			EntityHitResult found = ProjectileUtil.getEntityHitResult(level, player, eye, end, box,
				t -> t instanceof LivingEntity l && l.isAlive() && !l.isSpectator() && !HandMoves.ally(player, l), 0.6F);
			// the fists stay a blur in front of you (the scythe whirls)
			if (reaper) {
				ReaperStand.whirl(level, player, reach);
			} else {
				// (a3) Ambrose's rush is of open palms, pushing
				Spirits.show(player, palms ? Poses.SHOVE : Poses.BARRAGE, reach);
			}
			if (found != null && found.getEntity() instanceof LivingEntity target) {
				// (b10) the barrage roots what it pounds and stores the hurt: it all lands in one blow at the end
				float blow = reaper ? ReaperStand.damage(player) : DAMAGE[kind(state)] * Spirits.damageScale(state) * size(state);
				if (palms) {
					palm(level, player, target, blow * RUSH_SHARE * PALM_SHARE, look);
					return false;
				}
				pound(level, player, target, blow * RUSH_SHARE, look);
			} else {
				level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.PLAYERS, 0.4F, 1.6F);
			}
			return false;
		});
	}

	/** One barrage blow on {@code target}: it is held where it stands, the blow shows, and its hurt is stored. */
	private static void pound(ServerLevel level, ServerPlayer player, LivingEntity target, float damage, Vec3 look) {
		if (!target.isAlive()) {
			return;
		}
		STORED.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).merge(target.getId(), damage, Float::sum);
		Vec3 v = target.getDeltaMovement();
		target.setDeltaMovement(v.x * ROOT_KEEP, Math.min(v.y, 0.0), v.z * ROOT_KEEP);
		target.syncVelocity = true;
		if (target instanceof net.minecraft.world.entity.Mob mob) {
			mob.getNavigation().stop();
		}
		Vec3 hit = target.getBoundingBox().getCenter();
		if (Spirits.state(player) == null) {
			level.sendParticles(Fx.miasma(com.jaymoskingdoms.night.undead.Reaper.SMOKE, 1.2F), hit.x, hit.y, hit.z, 4, 0.3, 0.3, 0.3, 0.02);
		} else {
			Mana.sendSeen(level, Mana.MOTE, hit.x, hit.y, hit.z, 6, 0.3, 0.3, 0.3, 0.1);
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT, hit.x, hit.y, hit.z, 3, 0.2, 0.2, 0.2, 0.2);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.7F, 1.2F + level.getRandom().nextFloat() * 0.3F);
	}

	/**
	 * (a3) One of Ambrose's palms on {@code target}: a little hurt stored, a hard push back along {@code look}, and it staggers
	 * (it isn't rooted like the others' barrages hold what they pound).
	 */
	private static void palm(ServerLevel level, ServerPlayer player, LivingEntity target, float damage, Vec3 look) {
		if (!target.isAlive()) {
			return;
		}
		STORED.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).merge(target.getId(), damage, Float::sum);
		target.knockback(PALM_PUSH, -look.x, -look.z, SpiritFoes.source(level, player), 0.0F);
		target.syncVelocity = true;
		Staggered.stagger(player, target, PALM_STAGGER);
		Vec3 hit = target.getBoundingBox().getCenter();
		Mana.sendSeen(level, Mana.MOTE, hit.x, hit.y, hit.z, 6, 0.3, 0.3, 0.3, 0.1);
		level.sendParticles(Fx.wisp(0x9BE08F, 0.8F), hit.x, hit.y, hit.z, 3, 0.2, 0.2, 0.2, 0.02);
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6F, 0.9F + level.getRandom().nextFloat() * 0.2F);
	}

	/** The barrage ended: the stored hurt lands on each thing it pounded, in one big blow with the impact frame. */
	private static void release(MinecraftServer server, UUID id, @org.jspecify.annotations.Nullable ServerPlayer player) {
		Map<Integer, Float> stored = STORED.remove(id);
		if (stored == null || player == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 look = player.getLookAngle();
		SpiritState state = Spirits.state(player);
		boolean palms = state != null && state.kind() == Spirits.AMBROSE;
		for (Map.Entry<Integer, Float> e : stored.entrySet()) {
			if (level.getEntity(e.getKey()) instanceof LivingEntity target && target.isAlive() && target.distanceTo(player) <= REACH[3] + 4.0) {
				target.damageCooldownTime = 0;
				land(level, player, target, e.getValue(), palms ? KNOCK[1] * PALM_THROW : KNOCK[1], look);
				if (palms && target.isAlive()) {
					// (a3) the palms end in a throw: up and away, and down for a moment
					target.push(0.0, PALM_LIFT, 0.0);
					target.syncVelocity = true;
					Staggered.stagger(player, target, PALM_DOWN);
				}
				PowersCompat.impactFrame(level, target.getBoundingBox().getCenter());
			}
		}
	}

	/** Every tick ({@link SpiritBarrage}'s): the punches thrown at keepers that are due land, unless a barrage took them. */
	static void tick(MinecraftServer server, long now) {
		if (!RUSHES.isEmpty()) {
			rushes(server, now);
		}
		if (PENDING.isEmpty()) {
			return;
		}
		List<UUID> due = new ArrayList<>();
		for (Map.Entry<UUID, Pending> e : PENDING.entrySet()) {
			if (now >= e.getValue().lands()) {
				due.add(e.getKey());
			}
		}
		for (UUID id : due) {
			Pending p = PENDING.get(id);
			if (now - p.thrown() > SpiritBarrage.MEET_WINDOW) {
				PENDING.remove(id);
			}
			if (now != p.lands()) {
				continue;
			}
			LivingEntity target = p.target();
			if (!(target.level() instanceof ServerLevel level) || !(level.getEntity(id) instanceof ServerPlayer player)) {
				continue;
			}
			if (!SpiritBarrage.busy(player) && !SpiritBarrage.busy(target) && player.distanceTo(target) <= REACH[3] + 2.0) {
				land(level, player, target, p.damage(), p.knock(), p.look());
			}
		}
	}

	/** Whether {@code id}'s spirit (or Reaper) is in a barrage's rush now. */
	static boolean rushing(UUID id) {
		return RUSHES.containsKey(id);
	}

	/** {@code id} left the game. */
	static void forget(UUID id) {
		PENDING.remove(id);
		RUSHES.remove(id);
		STORED.remove(id);
		JABS.remove(id);
	}

	static void clear() {
		PENDING.clear();
		STORED.clear();
		JABS.clear();
	}
}
