package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.AbilityPower;
import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.core.Debris;
import com.jaymospowers.core.Powers;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Web Whip: with both swing webs stuck near each other ({@link #NEAR}) on the same creature or corpse, or on the same
 * bit of terrain, press Sneak. On a creature the whip starts at once; on terrain the webs start prying a chunk loose,
 * cracking it, for as long as Sneak is held ({@link #PRY_TICKS}): let go early and the attack's off (the cracks stay
 * a while), hold on and the chunk tears out on the webs. Then you whip it about on the lines, slamming it into the
 * ground: each slam hurts, and breaks a crater under it, bigger for
 * bigger creatures; a chunk of ground slammed down bursts into a creeper-sized crater. Every swing and every impact
 * throws dust and shakes your screen.
 * <ul>
 * <li>{@link #OVERHEAD}: hauled up over your head and brought down in front of you.</li>
 * <li>{@link #SEESAW}: over your head into the ground in front, then back over into the ground behind. Only on a
 * creature (a living enemy), so the second slam lands on something worth hitting.</li>
 * <li>{@link #LASSO}: swung round you once, then up over your head and down in front. Only in midair, and always
 * there: you hang in place while you whirl it, held up by the spin like a propeller.</li>
 * </ul>
 * The server runs it; the line (a {@link WebLine#YANK} line on that hand) shows everyone, and the arm follows it.
 */
public final class WebWhip {
	public static final int OVERHEAD = 0, SEESAW = 1, LASSO = 2, SPIN = 3;
	/**
	 * What a {@link Hold} asks for: {@code WHIRL} (Sneak, both webs on a creature) swings it round you; {@code SLAM} (the
	 * same with Jump held) is the overhead or seesaw slam instead; {@code ONE_LINE} (a punch, one web on a creature)
	 * whirls it on that single line for as long as it is held, and letting go flings it.
	 */
	public static final int WHIRL = 0, SLAM = 1, ONE_LINE = 2;
	/**
	 * Punches with both webs out: {@code SHOCK} (both on one creature) sends a shock down them ({@link WebShock}); {@code BALL}
	 * (both in the ground) gathers a wrecking ball of debris and swings it, letting go of the punch throws it ({@link WebWreck}).
	 */
	public static final int SHOCK = 3, BALL = 4;
	/** The one-line whirl: radians a tick round you, how far out and how high it swings, the longest it holds, and the fling. */
	static final double SPIN_STEP = 0.5, SPIN_RADIUS = 3.2, SPIN_UP = 1.0;
	static final int SPIN_MAX_TICKS = 100, SPIN_HIT_GAP = 8;
	static final float SPIN_DAMAGE = 4.0F, FLING_DAMAGE = 6.0F;
	static final double SPIN_PUSH = 1.0, SPIN_LIFT = 0.45, FLING_SPEED = 1.9, FLING_LIFT = 0.25;
	/** How far a whip reaches (blocks, times the symbiote's reach), and the slack the server allows the client's aim. */
	public static final double RANGE = 16.0;
	static final double RANGE_SLACK = 2.0;
	/** A block whipped tears out this many blocks around it (a small crater), none harder than {@code HARDEST}. */
	static final int PIECES = 4;
	static final float HARDEST = 3.0F;
	/** A block takes this long to pry loose (ticks) before the chunk comes away on the web, the blocks cracking meanwhile. */
	static final int PRY_TICKS = 30;
	/** Ticks before you can whip again, once one ends. */
	static final int COOLDOWN = 20;
	/**
	 * Both webs count as on the same thing within this many blocks of each other. Small things the webs reel in
	 * ({@link WebAnchors#reelable}) are reeled, not whipped; webs further apart are the slingshot.
	 */
	public static final double NEAR = 3.0;
	/** How hard the whipped thing is steered toward its path (share of the gap a tick), and its top speed (blocks/tick). */
	static final double STEER = 0.75, MAX_SPEED = 3.2;
	/** The path: this high over your head (and this far back), slammed down this far ahead (or behind); the lasso's reach and height. */
	static final double OVER_UP = 3.2, OVER_BACK = 0.6, SLAM_REACH = 4.0, CHUNK_SLAM_REACH = 5.0, LASSO_RADIUS = 3.6, LASSO_UP = 1.4;
	/** Damage per slam to the creature whipped, and to anything else caught where it lands (within {@code SPLASH}). */
	static final float DAMAGE = 9.0F, SPLASH_DAMAGE = 5.0F;
	static final double SPLASH = 2.2;
	/**
	 * The crater under a slammed creature: an impact this fast (see {@link Debris#smash}), {@code CRATER_BASE} plus
	 * {@code CRATER_PER_SIZE} per block² of its silhouette (width × height), between the min and max. A chunk of ground
	 * slams as hard as {@code CHUNK_CRATER} (a creeper's crater), and {@code CHUNK_FIRST_CRATER} on a seesaw's first slam.
	 */
	static final double CRATER_BASE = 1.2, CRATER_PER_SIZE = 0.25, CRATER_MIN = 1.25, CRATER_MAX = 2.6;
	static final double CHUNK_CRATER = 2.25, CHUNK_FIRST_CRATER = 1.6;
	/** Screen shake: yours at each swing and each slam, a whipped player's at a slam, and anyone else's close by. */
	static final float SWING_SHAKE = 0.5F, SLAM_SHAKE = 1.6F, TARGET_SHAKE = 2.0F, NEAR_SHAKE = 0.7F;
	static final double NEAR_SHAKE_RANGE = 12.0;

	/** Where the path is at each frame: where it was caught, overhead, the ground ahead or behind, or round you (lasso). */
	private static final int FROM = 0, OVER = 1, FRONT = 2, BEHIND = 3, ORBIT = 10;
	/** Each way's frames (tick, where), the ticks it slams, and when it ends. */
	private static final int[][][] FRAMES = {
		{{0, FROM}, {10, OVER}, {16, FRONT}},
		{{0, FROM}, {9, OVER}, {14, FRONT}, {22, OVER}, {28, BEHIND}},
		{{0, FROM}, {5, ORBIT}, {8, ORBIT + 1}, {11, ORBIT + 2}, {14, ORBIT + 3}, {17, ORBIT + 4}, {20, ORBIT + 5}, {23, ORBIT + 6},
			{28, OVER}, {33, FRONT}},
	};
	private static final int[][] SLAMS = {{16}, {14, 28}, {33}};
	private static final int[] ENDS = {26, 38, 43};

	/** Client → server: whip what's under the crosshair with that hand's web. */
	/** Client → server: Sneak pressed (true) or let go (false) with both swing webs near each other. */
	public record Hold(boolean down, int mode) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosPowers.id("web_whip_hold"));
		public static final StreamCodec<ByteBuf, Hold> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, Hold::down, ByteBufCodecs.VAR_INT, Hold::mode, Hold::new);

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	/** Server → client: the whip (or the pry) has taken over both swing webs, so stop swinging on them. */
	public record Taken() implements CustomPacketPayload {
		public static final Type<Taken> TYPE = new Type<>(JaymosPowers.id("web_whip_taken"));
		public static final StreamCodec<ByteBuf, Taken> CODEC = StreamCodec.unit(new Taken());

		@Override
		public Type<Taken> type() {
			return TYPE;
		}
	}

	private static final class Whip {
		final int target;
		final int hand;
		final int kind;
		final long start;
		final Vec3 from;
		final boolean hadGravity;
		/** A lasso in midair: you hang there (and whether you floated anyway before it). */
		final boolean hover;
		final boolean hadNoGravity;
		int tick;
		/** The one-line whirl: when each creature it swept was last hit (by id), so a pass hits once. */
		final Map<Integer, Integer> swept = new HashMap<>();
		/** The one-line whirl: where round you (radians) it is now. */
		double angle;

		Whip(int target, int hand, int kind, long start, Vec3 from, boolean hadGravity, boolean hover, boolean hadNoGravity) {
			this.target = target;
			this.hand = hand;
			this.kind = kind;
			this.start = start;
			this.from = from;
			this.hadGravity = hadGravity;
			this.hover = hover;
			this.hadNoGravity = hadNoGravity;
		}
	}

	/** Both webs on a block, prying a chunk loose while Sneak is held ({@link #PRY_TICKS}). */
	private record Pry(BlockHitResult hit, java.util.List<BlockPos> blocks, int hand, long since) {
	}

	private static final Map<UUID, Pry> PRIES = new HashMap<>();
	private static final Map<UUID, Whip> WHIPS = new HashMap<>();
	private static final Map<UUID, Long> READY = new HashMap<>();

	private WebWhip() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Taken.TYPE, Taken.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, ctx) -> hold(ctx.player(), payload.down(), payload.mode()));
	}

	// ---- aiming (both sides) ----------------------------------------------------------------------------------------

	/** Something a whip can catch: a creature (not a boss, not you or your mount) or a corpse light enough to lift. */
	public static boolean whippable(Player player, @Nullable Entity entity) {
		if (entity == null || entity == player || !entity.isAlive() || entity.isSpectator() || entity == player.getVehicle()
			|| player.hasPassenger(entity) || entity instanceof EnderDragon || entity instanceof WitherBoss) {
			return false;
		}
		if (com.jaymospowers.power.gravity.GravityPower.isCorpse(entity)) {
			return !KitchenCompat.isHeavy(entity) && !KitchenCompat.isCarried(entity);
		}
		return entity instanceof LivingEntity && !(entity instanceof Player other && (other.isCreative() || other.isSpectator()));
	}

	/** What a whip would catch: a whippable entity under the crosshair, else the block there (null: nothing in reach). */
	public static @Nullable HitResult aim(Player player, double range) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getViewVector(1.0F);
		Vec3 end = eye.add(look.scale(range));
		BlockHitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (block.getType() != HitResult.Type.MISS) {
			end = block.getLocation();
		}
		AABB box = player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box.inflate(0.3), e -> whippable(player, e), eye.distanceToSqr(end));
		if (hit != null) {
			return hit;
		}
		return block.getType() == HitResult.Type.MISS ? null : block;
	}

	// ---- server -----------------------------------------------------------------------------------------------------

	public static boolean active(Player player) {
		return WHIPS.containsKey(player.getUUID());
	}

	/**
	 * Sneak pressed with both swing webs out: if they're on the same creature (not one small enough to reel) or the
	 * same bit of terrain, the whip starts, or the pry. Let go: a pry not yet torn loose is off, its cracks lingering.
	 */
	private static void hold(ServerPlayer player, boolean down, int mode) {
		if (mode == SHOCK) {
			if (down) {
				WebShock.begin(player);
			}
			return;
		}
		if (mode == BALL) {
			if (down) {
				WebWreck.begin(player);
			} else {
				WebWreck.release(player);
			}
			return;
		}
		if (mode == ONE_LINE) {
			if (down) {
				beginOneLine(player);
			} else {
				Whip whip = WHIPS.get(player.getUUID());
				if (whip != null && whip.kind == SPIN) {
					fling(player, whip, player.level().getEntity(whip.target));
				}
			}
			return;
		}
		if (!down) {
			Pry pry = PRIES.get(player.getUUID());
			if (pry != null) {
				// stopped before it broke: the attack's off, but the cracks stay
				int stage = (int)Math.min(8L, (player.level().getGameTime() - pry.since()) * 9L / PRY_TICKS);
				dropPry(player);
				for (BlockPos pos : pry.blocks()) {
					WebCracks.crack(player.level(), pos, stage);
				}
			}
			return;
		}
		if (!player.isAlive() || player.isSpectator() || !Powers.has(player, WebPower.INSTANCE) || WHIPS.containsKey(player.getUUID())
			|| PRIES.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now < READY.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		WebLine main = player.getAttached(WebPower.line(WebNet.MAIN));
		WebLine off = player.getAttached(WebPower.line(WebNet.OFF));
		if (main == null || off == null || main.kind() != WebLine.SWING || off.kind() != WebLine.SWING
			|| main.anchor().distanceTo(off.anchor()) > NEAR) {
			return;
		}
		if (main.entityId() >= 0 || off.entityId() >= 0) {
			// on a creature (or a corpse): the same one, and too big to reel in
			Entity target = main.entityId() == off.entityId() ? level.getEntity(main.entityId()) : null;
			if (!whippable(player, target) || WebAnchors.reelable(target)) {
				return;
			}
			WebPower.handOverSwings(player);
			ServerPlayNetworking.send(player, new Taken());
			begin(player, WebNet.MAIN, target, now, mode == SLAM);
			return;
		}
		// on terrain: the webs start prying a chunk of it loose
		Vec3 eye = player.getEyePosition();
		Vec3 at = main.anchor().add(off.anchor()).scale(0.5);
		Vec3 past = at.add(at.subtract(eye).normalize().scale(0.6));
		BlockHitResult hit = level.clip(new net.minecraft.world.level.ClipContext(eye, past, net.minecraft.world.level.ClipContext.Block.COLLIDER,
			net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK || hit.getLocation().distanceTo(at) > NEAR) {
			BlockPos solid = WebCracks.solidAt(level, main.anchor());
			if (solid == null) {
				return;
			}
			Vec3 toward = Vec3.atCenterOf(solid).subtract(eye);
			hit = new BlockHitResult(main.anchor(), net.minecraft.core.Direction.getApproximateNearest(-toward.x, -toward.y, -toward.z), solid, false);
		}
		java.util.List<BlockPos> blocks = BlockCluster.crater(level, hit.getBlockPos(), PIECES, HARDEST, player);
		if (blocks.isEmpty()) {
			return;
		}
		WebPower.handOverSwings(player);
		ServerPlayNetworking.send(player, new Taken());
		PRIES.put(player.getUUID(), new Pry(hit, blocks, WebNet.MAIN, now));
		player.setAttached(WebPower.line(WebNet.MAIN), new WebLine(WebLine.YANK, main.anchor(), -1));
		player.setAttached(WebPower.line(WebNet.OFF), new WebLine(WebLine.YANK, off.anchor(), -1));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/**
	 * Both webs on it: the whip. A creature is whirled round you (the lasso, on the ground or, hanging in place, in
	 * midair) unless {@code slam} (Jump held, or a chunk of ground): then in midair it's still the lasso, and on the
	 * ground the seesaw (only for a creature) or the overhead.
	 */
	private static void begin(ServerPlayer player, int hand, Entity target, long now, boolean slam) {
		ServerLevel level = player.level();
		boolean midair = !player.onGround() && !player.isInWater() && !player.onClimbable();
		int kind;
		if (midair || !slam && target instanceof LivingEntity && !com.jaymospowers.power.gravity.GravityPower.isCorpse(target)) {
			kind = LASSO;
		} else if (target instanceof LivingEntity && !com.jaymospowers.power.gravity.GravityPower.isCorpse(target)) {
			kind = level.getRandom().nextBoolean() ? SEESAW : OVERHEAD;
		} else {
			kind = OVERHEAD;
		}
		Whip whip = new Whip(target.getId(), hand, kind, now, target.position(), !target.isNoGravity(), midair, player.isNoGravity());
		com.jaymospowers.core.HeldAloft.lift(target);
		if (midair) {
			com.jaymospowers.core.HeldAloft.lift(player);
			hover(player);
		}
		WHIPS.put(player.getUUID(), whip);
		// both webs on it
		player.setAttached(WebPower.line(WebNet.MAIN), new WebLine(WebLine.YANK, target.getBoundingBox().getCenter(), target.getId()));
		player.setAttached(WebPower.line(WebNet.OFF), new WebLine(WebLine.YANK, target.getBoundingBox().getCenter(), target.getId()));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8F, 1.0F);
	}

	/**
	 * A punch with a single web on a creature (the other hand's out, or empty): it's whirled round you on that one line
	 * for as long as the punch is held, knocking down whatever it sweeps; let go and it's flung ({@link #fling}).
	 */
	private static void beginOneLine(ServerPlayer player) {
		if (!player.isAlive() || player.isSpectator() || !Powers.has(player, WebPower.INSTANCE) || WHIPS.containsKey(player.getUUID())
			|| PRIES.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now < READY.getOrDefault(player.getUUID(), 0L)) {
			return;
		}
		WebLine main = player.getAttached(WebPower.line(WebNet.MAIN));
		WebLine off = player.getAttached(WebPower.line(WebNet.OFF));
		if (main != null == (off != null)) {
			return;
		}
		int hand = main != null ? WebNet.MAIN : WebNet.OFF;
		WebLine line = main != null ? main : off;
		if (line.kind() != WebLine.SWING || line.entityId() < 0) {
			return;
		}
		Entity target = level.getEntity(line.entityId());
		if (!whippable(player, target)) {
			return;
		}
		WebPower.handOverSwings(player);
		ServerPlayNetworking.send(player, new Taken());
		Whip whip = new Whip(target.getId(), hand, SPIN, now, target.position(), !target.isNoGravity(), false, player.isNoGravity());
		Vec3 away = target.position().subtract(player.position());
		whip.angle = Math.atan2(away.z, away.x);
		com.jaymospowers.core.HeldAloft.lift(target);
		WHIPS.put(player.getUUID(), whip);
		player.setAttached(WebPower.line(hand), new WebLine(WebLine.YANK, target.getBoundingBox().getCenter(), target.getId()));
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.FISHING_BOBBER_THROW, SoundSource.PLAYERS, 1.0F, 1.3F);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.PLAYERS, 0.8F, 1.0F);
	}

	/** One tick of the one-line whirl: it goes on round you, sweeping down whoever it meets. */
	private static void tickSpin(ServerPlayer player, Whip whip, Entity target) {
		ServerLevel level = player.level();
		int t = ++whip.tick;
		whip.angle += SPIN_STEP;
		Vec3 point = player.position().add(Math.cos(whip.angle) * SPIN_RADIUS, SPIN_UP + target.getBbHeight() * 0.5, Math.sin(whip.angle) * SPIN_RADIUS);
		steer(player, target, point);
		if (t % 7 == 0) {
			swing(player, target);
		}
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(0.6),
			e -> e != player && e != target && e.isAlive() && !e.isSpectator() && !(e instanceof net.minecraft.world.entity.TamableAnimal pet && pet.isOwnedBy(player)))) {
			Integer last = whip.swept.get(other.getId());
			if (last != null && t - last < SPIN_HIT_GAP) {
				continue;
			}
			whip.swept.put(other.getId(), t);
			other.hurtServer(level, level.damageSources().playerAttack(player), SPIN_DAMAGE);
			Vec3 out = other.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? Vec3.ZERO : out.normalize().scale(SPIN_PUSH);
			Vec3 push = out.add(0.0, SPIN_LIFT, 0.0);
			other.setDeltaMovement(push);
			other.needsSync = true;
			other.syncVelocity = true;
			if (other instanceof ServerPlayer struck) {
				ServerPlayNetworking.send(struck, new WebNet.Nudge(push));
			}
			level.playSound(null, other.getX(), other.getY(), other.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		if (t >= SPIN_MAX_TICKS) {
			fling(player, whip, target);
		}
	}

	/** Let go of the one-line whirl: the creature flies off along the way it was going round, and takes the fling's hurt. */
	private static void fling(ServerPlayer player, Whip whip, @Nullable Entity target) {
		if (target != null && target.isAlive()) {
			Vec3 v = new Vec3(-Math.sin(whip.angle) * FLING_SPEED, FLING_LIFT, Math.cos(whip.angle) * FLING_SPEED);
			end(player, whip, target);
			target.setDeltaMovement(v);
			target.needsSync = true;
			target.syncVelocity = true;
			if (target instanceof ServerPlayer flung) {
				ServerPlayNetworking.send(flung, new WebNet.Nudge(v));
			}
			if (target instanceof LivingEntity living) {
				living.hurtServer(player.level(), player.level().damageSources().playerAttack(player), FLING_DAMAGE);
			}
			player.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.0F, 0.7F);
			return;
		}
		end(player, whip, target);
	}

	/** Held still in the air by the spin. */
	private static void hover(ServerPlayer player) {
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		ServerPlayNetworking.send(player, new WebNet.Nudge(Vec3.ZERO));
	}

	/** A web prying at a block: it cracks, and at {@link #PRY_TICKS} the chunk tears out and is caught. */
	private static void tickPry(ServerPlayer player) {
		Pry pry = PRIES.get(player.getUUID());
		if (pry == null) {
			return;
		}
		ServerLevel level = player.level();
		WebLine line = player.getAttached(WebPower.line(pry.hand()));
		long t = level.getGameTime() - pry.since();
		if (!player.isAlive() || player.isSpectator() || line == null || line.entityId() != -1
			|| pry.hit().getLocation().distanceToSqr(player.getEyePosition()) > Mth.square(RANGE * WebSymbiote.reachScale(player) * 2.0)) {
			dropPry(player);
			return;
		}
		if (t < PRY_TICKS) {
			int stage = (int)Math.min(8L, t * 9L / PRY_TICKS);
			for (int i = 0; i < pry.blocks().size(); i++) {
				level.destroyBlockProgress(pryCrack(player, i), pry.blocks().get(i), stage);
			}
			if (t % 6 == 0) {
				BlockPos at = pry.blocks().get((int)(t / 6 % pry.blocks().size()));
				net.minecraft.world.level.block.state.BlockState state = level.getBlockState(at);
				level.playSound(null, at, state.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.9F, 0.6F);
				Debris.puff(level, at, state, 0.3F);
			}
			return;
		}
		java.util.List<BlockPos> loose = new java.util.ArrayList<>();
		for (BlockPos pos : pry.blocks()) {
			if (BlockCluster.takeable(level, pos, HARDEST, player)) {
				loose.add(pos);
			}
		}
		dropPry(player);
		BlockCluster chunk = BlockCluster.of(level, loose, pry.hit().getDirection().getUnitVec3().scale(0.9), player);
		if (chunk == null) {
			return;
		}
		chunk.script(true, false);
		// torn loose on both webs: straight into the whip
		begin(player, pry.hand(), chunk, level.getGameTime(), true);
	}

	/** The pry's off: the cracks fade (and the web stays off the wall). */
	private static void dropPry(ServerPlayer player) {
		Pry pry = PRIES.remove(player.getUUID());
		if (pry == null) {
			return;
		}
		for (int i = 0; i < pry.blocks().size(); i++) {
			player.level().destroyBlockProgress(pryCrack(player, i), pry.blocks().get(i), -1);
		}
		for (int hand : new int[] {WebNet.MAIN, WebNet.OFF}) {
			WebLine line = player.getAttached(WebPower.line(hand));
			if (line != null && line.kind() == WebLine.YANK && line.entityId() == -1) {
				player.removeAttached(WebPower.line(hand));
			}
		}
	}

	private static int pryCrack(ServerPlayer player, int i) {
		return player.getId() * 47 + 4400 + i;
	}

	/** Every tick, per web slinger. */
	static void tick(ServerPlayer player) {
		tickPry(player);
		Whip whip = WHIPS.get(player.getUUID());
		if (whip == null) {
			return;
		}
		ServerLevel level = player.level();
		Entity target = level.getEntity(whip.target);
		if (target == null || !target.isAlive() || !player.isAlive() || player.isSpectator()
			|| target.distanceToSqr(player) > Mth.square(RANGE * WebSymbiote.reachScale(player) * 2.0)) {
			end(player, whip, target);
			return;
		}
		if (whip.kind == SPIN) {
			tickSpin(player, whip, target);
			return;
		}
		int t = ++whip.tick;
		if (whip.hover) {
			hover(player);
		}
		int[][] frames = FRAMES[whip.kind];
		Vec3 point = path(player, whip, target, t);
		steer(player, target, point);
		for (int[] frame : frames) {
			if (frame[0] == t && frame[1] != FROM && !isSlam(whip.kind, t)) {
				swing(player, target);
			}
		}
		if (isSlam(whip.kind, t)) {
			int[] slams = SLAMS[whip.kind];
			slam(player, whip, target, t == slams[slams.length - 1]);
		}
		if (t >= ENDS[whip.kind]) {
			end(player, whip, target);
		}
	}

	private static boolean isSlam(int kind, int t) {
		for (int slam : SLAMS[kind]) {
			if (slam == t) {
				return true;
			}
		}
		return false;
	}

	/** Where the path has the whipped thing's middle {@code t} ticks in (eased between frames; held at the last). */
	private static Vec3 path(ServerPlayer player, Whip whip, Entity target, int t) {
		int[][] frames = FRAMES[whip.kind];
		int i = 0;
		while (i < frames.length - 1 && frames[i + 1][0] <= t) {
			i++;
		}
		if (i >= frames.length - 1) {
			return point(player, whip, target, frames[frames.length - 1][1]);
		}
		double s = (t - frames[i][0]) / (double)(frames[i + 1][0] - frames[i][0]);
		s = s * s * (3.0 - 2.0 * s);
		return point(player, whip, target, frames[i][1]).lerp(point(player, whip, target, frames[i + 1][1]), s);
	}

	private static Vec3 point(ServerPlayer player, Whip whip, Entity target, int where) {
		Vec3 look = player.getLookAngle();
		Vec3 ahead = new Vec3(look.x, 0.0, look.z);
		ahead = ahead.lengthSqr() < 1.0E-4 ? Vec3.directionFromRotation(0.0F, player.getYRot()) : ahead.normalize();
		Vec3 right = ahead.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
		Vec3 feet = player.position();
		double half = target.getBbHeight() * 0.5;
		double reach = (target instanceof BlockCluster ? CHUNK_SLAM_REACH : SLAM_REACH) + target.getBbWidth() * 0.5;
		if (where >= ORBIT) {
			double angle = (where - ORBIT) * Math.PI / 3.0;
			return feet.add(right.scale(Math.cos(angle) * LASSO_RADIUS)).add(ahead.scale(Math.sin(angle) * LASSO_RADIUS))
				.add(0.0, LASSO_UP + half, 0.0);
		}
		return switch (where) {
			case OVER -> feet.add(0.0, player.getBbHeight() + OVER_UP + half, 0.0).subtract(ahead.scale(OVER_BACK));
			case FRONT -> feet.add(ahead.scale(reach)).add(0.0, half - 0.6, 0.0);
			case BEHIND -> feet.subtract(ahead.scale(reach)).add(0.0, half - 0.6, 0.0);
			default -> whip.from.add(0.0, half, 0.0);
		};
	}

	private static void steer(ServerPlayer player, Entity target, Vec3 point) {
		Vec3 v = point.subtract(target.getBoundingBox().getCenter()).scale(STEER);
		double speed = v.length();
		if (speed > MAX_SPEED) {
			v = v.scale(MAX_SPEED / speed);
		}
		if (target instanceof BlockCluster chunk) {
			// steered by hand: it goes only where it's put
			chunk.setPos(chunk.position().add(v));
			chunk.setDeltaMovement(v);
			chunk.refreshBox();
			return;
		}
		target.setDeltaMovement(v);
		target.needsSync = true;
		target.syncVelocity = true;
		target.resetFallDistance();
		if (target instanceof Mob mob) {
			mob.getNavigation().stop();
		}
		if (target instanceof ServerPlayer other) {
			ServerPlayNetworking.send(other, new WebNet.Nudge(v));
		}
	}

	/** A swing through the air: a crack of the line, a whoosh, a trail of dust, a jolt. */
	private static void swing(ServerPlayer player, Entity target) {
		ServerLevel level = player.level();
		Vec3 at = target.getBoundingBox().getCenter();
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 0.7F, 0.8F);
		level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 8, 0.4, 0.4, 0.4, 0.02);
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y, at.z, 4, 0.3, 0.3, 0.3, 0.01);
		com.jaymospowers.core.Shakes.send(player, SWING_SHAKE, at);
	}

	/** Brought down hard: damage, a crater, dust, and every screen near it shakes. */
	private static void slam(ServerPlayer player, Whip whip, Entity target, boolean last) {
		ServerLevel level = player.level();
		com.jaymospowers.core.trials.PowerTrials.count(target instanceof net.minecraft.world.entity.LivingEntity ? player : null, "web.whip", 1);
		Vec3 ground = ground(level, target.position());
		boolean chunk = target instanceof BlockCluster;
		double force;
		if (chunk) {
			force = last ? CHUNK_CRATER : CHUNK_FIRST_CRATER;
		} else {
			force = Mth.clamp(CRATER_BASE + target.getBbWidth() * target.getBbHeight() * CRATER_PER_SIZE, CRATER_MIN, CRATER_MAX);
		}
		if (target instanceof LivingEntity living) {
			living.hurtServer(level, level.damageSources().playerAttack(player), DAMAGE);
		}
		if (target instanceof ServerPlayer struck) {
			com.jaymospowers.core.Shakes.send(struck, TARGET_SHAKE, struck.position());
		}
		// anything else where it lands is caught under it
		for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, new AABB(ground, ground).inflate(AbilityPower.size(player, SPLASH) + force * 0.5),
			e -> e != player && e != target && e.isAlive() && !e.isSpectator())) {
			other.hurtServer(level, level.damageSources().playerAttack(player), SPLASH_DAMAGE);
			Vec3 push = other.position().subtract(ground).multiply(1.0, 0.0, 1.0);
			push = push.lengthSqr() < 1.0E-4 ? Vec3.ZERO : push.normalize().scale(0.5);
			other.setDeltaMovement(other.getDeltaMovement().add(push.x, 0.35, push.z));
			other.needsSync = true;
			other.syncVelocity = true;
		}
		Debris.smash(level, ground, force, player);
		int radius = Mth.ceil(Math.min(3.5, 1.2 + Math.max(0.0, force - 1.1) * 1.6)) + 1;
		Debris.ring(level, BlockPos.containing(ground).below(), radius, 1.2F);
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, ground.x, ground.y + 0.3, ground.z, 6 + radius * 3, radius * 0.5, 0.2, radius * 0.5, 0.02);
		level.playSound(null, ground.x, ground.y, ground.z, SoundEvents.MACE_SMASH_GROUND_HEAVY, SoundSource.PLAYERS, 1.0F, chunk ? 0.7F : 0.9F);
		com.jaymospowers.core.Shakes.send(player, SLAM_SHAKE, ground);
		for (ServerPlayer near : level.players()) {
			if (near != player && near != target && near.distanceToSqr(ground) < NEAR_SHAKE_RANGE * NEAR_SHAKE_RANGE) {
				com.jaymospowers.core.Shakes.send(near, NEAR_SHAKE, ground);
			}
		}
		if (chunk && last) {
			// spent: the chunk bursts apart
			((BlockCluster)target).shatter(level);
		} else if (!chunk) {
			// a bounce off the ground
			target.setDeltaMovement(target.getDeltaMovement().multiply(0.2, 0.0, 0.2).add(0.0, 0.3, 0.0));
		}
	}

	/** The top of the ground under {@code at} (within a few blocks down; else {@code at} itself). */
	private static Vec3 ground(ServerLevel level, Vec3 at) {
		Vec3 from = at.add(0.0, 1.0, 0.0);
		BlockHitResult hit = level.clip(new ClipContext(from, at.add(0.0, -4.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY,
			net.minecraft.world.phys.shapes.CollisionContext.empty()));
		return hit.getType() == HitResult.Type.MISS ? at : hit.getLocation();
	}

	private static void end(ServerPlayer player, Whip whip, @Nullable Entity target) {
		WHIPS.remove(player.getUUID());
		READY.put(player.getUUID(), player.level().getGameTime() + COOLDOWN);
		// both webs let go
		for (int hand : new int[] {WebNet.MAIN, WebNet.OFF}) {
			WebLine line = player.getAttached(WebPower.line(hand));
			if (line != null && line.entityId() == whip.target) {
				player.removeAttached(WebPower.line(hand));
			}
		}
		if (whip.hover && !whip.hadNoGravity) {
			com.jaymospowers.core.HeldAloft.release(player);
		}
		if (target == null) {
			return;
		}
		if (target instanceof BlockCluster chunk) {
			// cut short: it falls as it is
			chunk.script(false, false);
			return;
		}
		if (whip.hadGravity) {
			com.jaymospowers.core.HeldAloft.release(target);
		}
	}

	/** Cut short: the line let go (a swing web went out instead, or the player left). */
	static void cancel(ServerPlayer player) {
		dropPry(player);
		Whip whip = WHIPS.get(player.getUUID());
		if (whip != null) {
			end(player, whip, player.level().getEntity(whip.target));
		}
	}

	static void forget(ServerPlayer player) {
		cancel(player);
		READY.remove(player.getUUID());
	}
}
