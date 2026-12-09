package com.jaymospowers.power.ember;

import com.jaymospowers.core.PickKit;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.fx.FireFx;
import com.jaymospowers.core.fx.MagicFx;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Flame Avatar's moves from GlitchyTurtle's Avatar Addon (GPL-3.0, see {@code licenses/avatar-addon}), Andy's picks
 * (2026-12-09). An avatar with no power of their own reaches the first three with Sneak + R, G or B; one who also has a
 * power (whose Sneak + R/G/B are already Fire Fist, Flaming Pillar and Ignition Switch) picks them on the Tab Powers wheel
 * and works them with the Use readied move key (Andy's pick, 2026-12-09 10:41 UTC).
 * <ul>
 * <li><b>Combustion Beam</b> (held, let go to fire): the heat gathers at the brow for at least {@link #BEAM_MIN} ticks
 * (fuller to {@link #BEAM_FULL}); let go, a narrow beam runs out up to {@link #BEAM_RANGE} blocks and where it meets
 * something it bursts a moment later ({@link #BEAM_DELAY}). No block is broken.</li>
 * <li><b>Magma Surge</b> (tap): a ring of molten ground runs out from the feet, a block a tick, out to
 * {@link #SURGE_RADIUS}; whoever it passes under is burnt and thrown up. No block is changed.</li>
 * <li><b>Dragon of the West</b> (held): a wide roaring cone of flame from the mouth, {@link #DRAGON_REACH} blocks, with
 * two dragon trails spiralling along it, for as long as it's held (at most {@link #DRAGON_MAX}), costing flame as it
 * goes.</li>
 * <li><b>Fire Jump</b> (Jump twice quickly): a burst of flame from the feet throws the avatar up about six blocks.</li>
 * <li><b>Fire Boosters</b> (Jump held in the air): flame from the feet carries them where they look, burning flame as it
 * goes; running into a foe at speed hurts and burns them.</li>
 * </ul>
 * The avatar's client moves them for the jump and the boosters (a player's own movement is theirs); this side pays the
 * flame, draws the fire and does the harm.
 */
public final class AvatarFire {
	/** The avatar key codes for the new moves ({@link FlameAvatar.Key}), past the four ability keys. */
	public static final int BEAM = 10, SURGE = 11, DRAGON = 12, JUMP = 20, BOOST = 21;

	/** Combustion Beam: shortest and fullest charge (ticks), reach, the burst's delay, radius and blow at full, cost, cooldown. */
	public static final int BEAM_MIN = 15, BEAM_FULL = 50, BEAM_DELAY = 8, BEAM_COOLDOWN = 200;
	public static final double BEAM_RANGE = 48.0, BEAM_RADIUS = 4.0;
	public static final float BEAM_DAMAGE = 16.0F, BEAM_COST = 6.0F;
	/** Magma Surge: how far, the blow, the burn (seconds), the throw up, cost and cooldown. */
	public static final int SURGE_RADIUS = 10, SURGE_BURN = 4, SURGE_COOLDOWN = 160;
	public static final float SURGE_DAMAGE = 6.0F, SURGE_COST = 5.0F;
	public static final double SURGE_LIFT = 0.55;
	/** Dragon of the West: reach, cone (cos), how often it bites (ticks), the blow, the burn, its flame a tick, longest hold, cooldown. */
	public static final double DRAGON_REACH = 10.0, DRAGON_COS = 0.8;
	public static final int DRAGON_EVERY = 5, DRAGON_BURN = 5, DRAGON_MAX = 80, DRAGON_COOLDOWN = 240;
	public static final float DRAGON_DAMAGE = 3.0F, DRAGON_COST = 0.1F;
	/** Fire Jump: its cost and the wait after (ticks; the client keeps the same). */
	public static final float JUMP_COST = 2.0F;
	public static final int JUMP_COOLDOWN = 30;
	/** Fire Boosters: flame a tick, a ram's least speed (blocks a tick), its blow and burn, and how often one foe can be rammed (ticks). */
	public static final float BOOST_COST = 0.1F, RAM_DAMAGE = 6.0F;
	public static final double RAM_SPEED = 0.6;
	public static final int RAM_BURN = 4, RAM_EVERY = 10;
	/** After the boosters or the jump, how long the server lets them be in the air without asking (ticks). */
	static final int AIR_GRACE = 40;

	private static final String TABLE = "avatar_fire";
	private static final int T_BEAM = 0, T_SURGE = 1, T_DRAGON = 2, T_JUMP = 3;

	/** One avatar's held moves and flight: when the beam and the dragon began (-1 not held), and the boosters. */
	private static final class State {
		long beam = -1, dragon = -1, airUntil;
		boolean boosting;
		final Map<UUID, Long> rammed = new HashMap<>();
	}

	private static final Map<UUID, State> STATES = new HashMap<>();
	/** What waits a few ticks (the beam's burst, the surge's rings): when, where, and what. */
	private record Pending(ServerLevel level, long at, Runnable run) {
	}

	private static final java.util.List<Pending> PENDING = new java.util.ArrayList<>();
	/** The plain R/G/B presses that went to one of these (Sneak, no power), so their letting go does too. */
	private static final Map<UUID, Set<Integer>> TAKEN = new HashMap<>();

	private AvatarFire() {
	}

	static void clear() {
		STATES.clear();
		TAKEN.clear();
		PENDING.clear();
	}

	private static void later(ServerLevel level, int ticks, Runnable run) {
		PENDING.add(new Pending(level, level.getGameTime() + ticks, run));
	}

	/**
	 * An avatar key pressed or let go, before the old moves hear it: true if it was one of these. R, G or B with Sneak by
	 * an avatar with no power of their own goes to the beam, the surge or the dragon; codes {@link #BEAM} to {@link #BOOST}
	 * always come here.
	 */
	static boolean key(ServerPlayer player, int key, boolean down) {
		int code = switch (key) {
			case AvatarMoves.KEY_R -> BEAM;
			case AvatarMoves.KEY_G -> SURGE;
			case AvatarMoves.KEY_B -> DRAGON;
			default -> key;
		};
		if (key <= AvatarMoves.KEY_B) {
			if (code == key) {
				return false;
			}
			Set<Integer> taken = TAKEN.computeIfAbsent(player.getUUID(), k -> new HashSet<>());
			if (down) {
				if (!player.isShiftKeyDown() || Powers.of(player) != null) {
					return false;
				}
				taken.add(key);
			} else if (!taken.remove(key)) {
				return false;
			}
		}
		State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
		switch (code) {
			case BEAM -> {
				if (down) {
					startBeam(player, s);
				} else {
					fireBeam(player, s);
				}
			}
			case SURGE -> {
				if (down) {
					surge(player);
				}
			}
			case DRAGON -> {
				if (down) {
					startDragon(player, s);
				} else {
					endDragon(player, s);
				}
			}
			case JUMP -> {
				if (down) {
					jump(player, s);
				}
			}
			case BOOST -> boost(player, s, down);
			default -> {
				return false;
			}
		}
		return true;
	}

	/** Whether {@code player} is on the boosters, or just off them or a fire jump (the server's floating check is skipped). */
	public static boolean airborne(ServerPlayer player) {
		State s = STATES.get(player.getUUID());
		return s != null && (s.boosting || player.level().getGameTime() < s.airUntil);
	}

	private static boolean pay(ServerPlayer player, float cost) {
		if (player.getAbilities().instabuild || FlameAvatar.spend(player, cost)) {
			return true;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.avatar.no_flame").withStyle(ChatFormatting.GRAY));
		return false;
	}

	private static boolean ready(ServerPlayer player, int slot) {
		if (PickKit.ready(TABLE, player, slot) || player.getAbilities().instabuild) {
			return true;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.avatar_fire.cooling").withStyle(ChatFormatting.GRAY));
		return false;
	}

	static void tick(MinecraftServer server) {
		if (!PENDING.isEmpty()) {
			java.util.List<Pending> due = new java.util.ArrayList<>();
			PENDING.removeIf(p -> p.level.getGameTime() >= p.at && due.add(p));
			for (Pending p : due) {
				p.run.run();
			}
		}
		for (Map.Entry<UUID, State> entry : STATES.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			if (player == null) {
				continue;
			}
			State s = entry.getValue();
			if (!FlameAvatar.is(player) || !player.isAlive()) {
				s.beam = -1;
				s.dragon = -1;
				s.boosting = false;
				continue;
			}
			ServerLevel level = player.level();
			long now = level.getGameTime();
			if (s.beam >= 0) {
				beamTick(player, level, now - s.beam);
			}
			if (s.dragon >= 0) {
				if (now - s.dragon >= DRAGON_MAX || !FlameAvatar.spend(player, DRAGON_COST) && !player.getAbilities().instabuild) {
					endDragon(player, s);
				} else {
					dragonTick(player, level, now - s.dragon);
				}
			}
			if (s.boosting) {
				if (player.onGround() || player.isInWater() || !FlameAvatar.spend(player, BOOST_COST) && !player.getAbilities().instabuild) {
					boost(player, s, false);
				} else {
					boostTick(player, level, s, now);
				}
			}
		}
		STATES.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
		TAKEN.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
	}

	// ---- Combustion Beam ------------------------------------------------------------------------------------------------

	private static void startBeam(ServerPlayer player, State s) {
		if (s.beam >= 0 || !ready(player, T_BEAM)) {
			return;
		}
		s.beam = player.level().getGameTime();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_AMBIENT, SoundSource.PLAYERS, 1.0F, 0.6F);
	}

	private static void beamTick(ServerPlayer player, ServerLevel level, long held) {
		Vec3 brow = player.getEyePosition().add(player.getLookAngle().scale(0.4)).add(0.0, 0.15, 0.0);
		float f = Mth.clamp(held / (float)BEAM_FULL, 0.0F, 1.0F);
		if (held % 3 == 0) {
			MagicFx.orb(level, brow, 0.12F + 0.18F * f, FireFx.HEART, 4);
			level.sendParticles(MagicFx.EMBER, brow.x, brow.y, brow.z, 2, 0.15, 0.15, 0.15, 0.02);
		}
		if (held == BEAM_MIN) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 1.6F);
		}
	}

	private static void fireBeam(ServerPlayer player, State s) {
		if (s.beam < 0) {
			return;
		}
		ServerLevel level = player.level();
		long held = level.getGameTime() - s.beam;
		s.beam = -1;
		if (held < BEAM_MIN || !pay(player, BEAM_COST)) {
			return;
		}
		PickKit.spend(TABLE, player, T_BEAM, BEAM_COOLDOWN);
		float f = Mth.clamp(held / (float)BEAM_FULL, 0.3F, 1.0F);
		Vec3 from = player.getEyePosition().add(player.getLookAngle().scale(0.4));
		Vec3 end = from.add(player.getLookAngle().scale(BEAM_RANGE));
		HitResult wall = level.clip(new ClipContext(from, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		Vec3 at = wall.getType() == HitResult.Type.MISS ? end : wall.getLocation();
		// the first creature on the line stops it short
		LivingEntity first = null;
		double best = from.distanceToSqr(at);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, at).inflate(1.0), e -> PickKit.foe(player, e))) {
			var hit = e.getBoundingBox().inflate(0.3).clip(from, at);
			if (hit.isPresent() && from.distanceToSqr(hit.get()) < best) {
				best = from.distanceToSqr(hit.get());
				first = e;
			}
		}
		if (first != null) {
			at = from.add(player.getLookAngle().scale(Math.sqrt(best)));
		}
		FireFx.beam(level, from, at, 0.12F + 0.1F * f, BEAM_DELAY + 2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.2F, 1.4F);
		Vec3 burst = at;
		double radius = BEAM_RADIUS * (0.5 + 0.5 * f);
		float damage = BEAM_DAMAGE * f;
		MagicFx.orb(level, burst, 0.4F, FireFx.HEART, BEAM_DELAY);
		later(level, BEAM_DELAY, () -> combust(player, level, burst, radius, damage));
	}

	/** The beam's burst, a moment after it lands. */
	private static void combust(ServerPlayer player, ServerLevel level, Vec3 at, double radius, float damage) {
		FireFx.blast(level, at, (float)radius);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 2.0F, 0.9F);
		Shakes.around(level, at, radius * 4.0, 3.0F);
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(radius), e -> PickKit.foe(player, e))) {
			double d = Math.sqrt(e.getBoundingBox().distanceToSqr(at));
			if (d > radius) {
				continue;
			}
			float share = (float)(1.0 - 0.5 * d / radius);
			e.hurtServer(level, level.damageSources().source(DamageTypes.IN_FIRE, player), EmberKindle.seasonal(player, damage * share));
			AvatarMoves.throwFrom(e, at, 0.9 * share, 0.4 * share);
		}
		com.jaymospowers.core.Flames.area(level, at, radius, 4, player, e -> e != player);
		AvatarMoves.setFires(level, BlockPos.containing(at), (int)Math.ceil(radius), 8);
	}

	// ---- Magma Surge ------------------------------------------------------------------------------------------------------

	private static void surge(ServerPlayer player) {
		if (!ready(player, T_SURGE) || !pay(player, SURGE_COST)) {
			return;
		}
		PickKit.spend(TABLE, player, T_SURGE, SURGE_COOLDOWN);
		ServerLevel level = player.level();
		Vec3 centre = player.position();
		Set<UUID> burnt = new HashSet<>();
		FireFx.blast(level, centre.add(0.0, 0.5, 0.0), 1.6F);
		for (int step = 1; step <= SURGE_RADIUS; step++) {
			int r = step;
			later(level, step, () -> surgeRing(player, level, centre, r, burnt));
		}
		level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.LAVA_EXTINGUISH, SoundSource.PLAYERS, 1.2F, 0.6F);
		Shakes.around(level, centre, 16.0, 2.0F);
	}

	private static void surgeRing(ServerPlayer player, ServerLevel level, Vec3 centre, int r, Set<UUID> burnt) {
		int spots = Math.max(8, r * 6);
		for (int i = 0; i < spots; i++) {
			double a = i * Math.PI * 2.0 / spots;
			int x = Mth.floor(centre.x + Math.cos(a) * r), z = Mth.floor(centre.z + Math.sin(a) * r);
			int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(top - centre.y) > 4) {
				continue;
			}
			Vec3 at = new Vec3(x + 0.5, top + 0.02, z + 0.5);
			if (i % 3 == 0) {
				FireFx.molten(level, at, 0.9F, 100);
			} else {
				level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.1, at.z, 1, 0.3, 0.1, 0.3, 0.03);
			}
		}
		double inner = r - 1.0, outer = r + 0.5;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(centre, centre).inflate(outer, 3.0, outer), e -> PickKit.foe(player, e))) {
			double d = Math.sqrt(e.distanceToSqr(centre.x, e.getY(), centre.z));
			if (d < inner || d > outer || !e.onGround() || !burnt.add(e.getUUID())) {
				continue;
			}
			e.hurtServer(level, level.damageSources().source(DamageTypes.HOT_FLOOR, player), EmberKindle.seasonal(player, SURGE_DAMAGE));
			e.igniteForSeconds(SURGE_BURN);
			AvatarMoves.throwFrom(e, centre, 0.3, SURGE_LIFT);
		}
	}

	// ---- Dragon of the West -------------------------------------------------------------------------------------------------

	private static void startDragon(ServerPlayer player, State s) {
		if (s.dragon >= 0 || !ready(player, T_DRAGON)) {
			return;
		}
		s.dragon = player.level().getGameTime();
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_DRAGON_GROWL, SoundSource.PLAYERS, 0.8F, 1.3F);
	}

	private static void endDragon(ServerPlayer player, State s) {
		if (s.dragon < 0) {
			return;
		}
		s.dragon = -1;
		PickKit.spend(TABLE, player, T_DRAGON, DRAGON_COOLDOWN);
	}

	private static void dragonTick(ServerPlayer player, ServerLevel level, long age) {
		Vec3 mouth = player.getEyePosition().add(0.0, -0.15, 0.0);
		Vec3 look = player.getLookAngle();
		Vec3 side = look.cross(new Vec3(0.0, 1.0, 0.0));
		side = side.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : side.normalize();
		Vec3 up = side.cross(look).normalize();
		// the roar: flame thrown out along the cone
		for (int i = 0; i < 6; i++) {
			Vec3 v = look.add(side.scale(level.getRandom().nextGaussian() * 0.25)).add(up.scale(level.getRandom().nextGaussian() * 0.2)).normalize();
			level.sendParticles(ParticleTypes.FLAME, mouth.x, mouth.y, mouth.z, 0, v.x, v.y, v.z, 0.6 + level.getRandom().nextDouble() * 0.4);
		}
		// two dragons winding round each other along it
		for (int d = 0; d < 2; d++) {
			double phase = age * 0.45 + d * Math.PI;
			Vec3 last = mouth;
			for (int k = 1; k <= 5; k++) {
				double t = k / 5.0, along = DRAGON_REACH * t, radius = 0.4 + 1.6 * t;
				double a = phase - t * 4.0;
				Vec3 p = mouth.add(look.scale(along)).add(side.scale(Math.cos(a) * radius)).add(up.scale(Math.sin(a) * radius));
				MagicFx.stroke(level, last, p, null, 0.25F * (1.2F - (float)t * 0.6F), d == 0 ? FireFx.FLAME : FireFx.EDGE, 3);
				last = p;
			}
		}
		if (age % 10 == 0) {
			level.playSound(null, mouth.x, mouth.y, mouth.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 0.5F);
		}
		if (age % DRAGON_EVERY != 0) {
			return;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(DRAGON_REACH), e -> PickKit.foe(player, e))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(mouth);
			double far = to.length();
			if (far > DRAGON_REACH || far > 0.5 && to.scale(1.0 / far).dot(look) < DRAGON_COS || !player.hasLineOfSight(e)) {
				continue;
			}
			e.hurtServer(level, level.damageSources().source(DamageTypes.IN_FIRE, player), EmberKindle.seasonal(player, DRAGON_DAMAGE));
			e.igniteForSeconds(DRAGON_BURN);
		}
		if (age % 20 == 0) {
			AvatarMoves.setFires(level, BlockPos.containing(mouth.add(look.scale(DRAGON_REACH * 0.7))), 2, 2);
		}
	}

	// ---- Fire Jump and Fire Boosters --------------------------------------------------------------------------------------

	private static void jump(ServerPlayer player, State s) {
		ServerLevel level = player.level();
		if (!PickKit.ready(TABLE, player, T_JUMP) && !player.getAbilities().instabuild || !pay(player, JUMP_COST)) {
			return;
		}
		PickKit.spend(TABLE, player, T_JUMP, JUMP_COOLDOWN);
		s.airUntil = level.getGameTime() + AIR_GRACE;
		player.resetFallDistance();
		Vec3 feet = player.position();
		FireFx.blast(level, feet.add(0.0, 0.2, 0.0), 1.2F);
		MagicFx.ring(level, feet.add(0.0, 0.05, 0.0), null, 1.6F, FireFx.EDGE, 10);
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	private static void boost(ServerPlayer player, State s, boolean on) {
		if (on == s.boosting) {
			return;
		}
		ServerLevel level = player.level();
		if (on && (player.onGround() || FlameAvatar.flame(player) <= 0.0F && !player.getAbilities().instabuild)) {
			return;
		}
		s.boosting = on;
		s.airUntil = level.getGameTime() + AIR_GRACE;
		if (on) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8F, 1.2F);
		}
	}

	private static void boostTick(ServerPlayer player, ServerLevel level, State s, long now) {
		player.resetFallDistance();
		s.airUntil = now + AIR_GRACE;
		Vec3 feet = player.position().add(0.0, 0.1, 0.0);
		Vec3 v = player.getDeltaMovement();
		Vec3 back = v.lengthSqr() < 1.0E-4 ? new Vec3(0.0, -1.0, 0.0) : v.normalize().scale(-1.0).add(0.0, -0.6, 0.0);
		Vec3 side = new Vec3(-Math.sin(Math.toRadians(-player.yBodyRot - 90.0F)), 0.0, Math.cos(Math.toRadians(-player.yBodyRot - 90.0F))).scale(0.15);
		FireFx.jet(level, feet.add(side), back, 1.0F);
		FireFx.jet(level, feet.subtract(side), back, 1.0F);
		if (now % 8 == 0) {
			level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.FIRE_AMBIENT, SoundSource.PLAYERS, 0.8F, 1.4F);
		}
		// a ram at speed hurts
		double speed = v.length();
		if (speed < RAM_SPEED) {
			return;
		}
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(0.6).expandTowards(v), e -> PickKit.foe(player, e))) {
			Long last = s.rammed.get(e.getUUID());
			if (last != null && now - last < RAM_EVERY) {
				continue;
			}
			s.rammed.put(e.getUUID(), now);
			e.hurtServer(level, level.damageSources().source(DamageTypes.IN_FIRE, player), EmberKindle.seasonal(player, RAM_DAMAGE * (float)Math.min(1.5, speed)));
			e.igniteForSeconds(RAM_BURN);
			AvatarMoves.throwFrom(e, player.position(), 0.8, 0.35);
			FireFx.blast(level, e.getBoundingBox().getCenter(), 1.0F);
		}
		s.rammed.values().removeIf(t -> now - t > RAM_EVERY * 4L);
	}
}
