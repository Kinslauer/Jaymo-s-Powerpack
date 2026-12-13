package com.jaymospowers.combat;

import com.jaymospowers.api.Power;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.arsenal.ArsenalBlinks;
import com.jaymospowers.power.arsenal.ArsenalPower;
import com.jaymospowers.power.arsenal.ArsenalVoid;
import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktidePower;
import com.jaymospowers.power.darktide.DarktideWeapons;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Dash attacks (stylish combat patch 3, docs/StylishCombat-Plan.md): a blow thrown straight out of a forward dash (Combo
 * Clash's lunge, {@code ComboClashCompat#lunge}: attack within a moment of an Alt dash, on the ground) carries you into the
 * foe in front, by the weapon's kind ({@link WeaponKind}):
 * <ul>
 * <li><b>Thrust</b> (daggers, rapiers, spears, polearms): the longest carry, stopping just short of the foe; a spear or
 * polearm goes furthest.</li>
 * <li><b>Cut</b> (swords, claws): a middling carry.</li>
 * <li><b>Spin</b> (axes, greatswords, maces, hammers, staves): the shortest, and as it ends everyone else within
 * {@link #SPIN_RADIUS} is cut too ({@link #SPIN_SHARE} of the blow).</li>
 * <li><b>Shoulder</b> (fists, bare hands): a charge that throws the foe back and staggers it. A Gravity user's bare
 * shoulder drives the foe to its knees instead ({@code power.gravity.GravityShoulder}).</li>
 * <li>Any shape, a Smoke user: blows and shots pass through you while you're carried ({@code power.smoke.SmokeLunge}).</li>
 * <li>In a Xenoform alien: that alien's own dash ({@code power.xenoform.XenoDash}).</li>
 * <li>Any weapon, Chrono in Overclock: a flurry of golden afterimage blows ({@code power.chrono.ChronoDashFlurry}) instead.</li>
 * </ul>
 * For everyone. Darktide and Arsenal have their own (picks {@code dt-thrust} and {@code ar-lunge}):
 * <ul>
 * <li><b>Ebb thrust</b> (Darktide, katana in hand, {@link #EBB_FLOW} Flow): you cross up to {@link #EBB_MOST} blocks
 * through the first foe and out past it, cutting everyone you pass; within {@link #CHAIN_TICKS} the next blow is
 * another, at the next foe in front, up to {@link #EBB_CHAIN} in all.</li>
 * <li><b>Rift lunge</b> (Arsenal): the carry starts through a small rift, coming out {@link #RIFT_STEP} blocks on (a rift
 * at each end), so it reaches that much further.</li>
 * </ul>
 */
public final class DashAttack {
	// ===== the knobs ================================================================================================
	/** Ticks a carry takes. */
	static final int CARRY_TICKS = 5;
	/** The most each shape carries you (blocks), and how far short of the foe it stops. */
	static final double THRUST = 5.0, LONG_THRUST = 6.5, CUT = 4.5, SPIN = 3.5, SHOULDER = 4.0;
	static final double STOP_SHORT = 1.3, LONG_STOP_SHORT = 2.0;
	/** A foe is "in front" within this cosine of where you face, and this much past the carry's reach. */
	static final double CONE = 0.82, SEEK_PAST = 2.5;
	/** The spin's sweep: everyone within this far as it ends, for this share of the weapon's damage. */
	static final double SPIN_RADIUS = 2.6;
	static final float SPIN_SHARE = 0.6F;
	/** The shoulder: how hard the foe is thrown back. */
	static final double SHOULDER_THROW = 0.9;
	/** Ebb thrust: the most it crosses, how far past the foe it comes out, its Flow, its damage share, and the chain. */
	static final double EBB_MOST = 7.0, EBB_PAST = 1.8, EBB_LEAST = 3.0;
	static final float EBB_FLOW = 8.0F, EBB_SHARE = 1.0F;
	static final int EBB_CHAIN = 3, CHAIN_TICKS = 14;
	/** Rift lunge: the step taken through the rift (blocks). */
	static final double RIFT_STEP = 2.0;
	static final int RIFT_COLOR = 0x9B5CFF;
	// ================================================================================================================

	private enum Shape {
		THRUST, CUT, SPIN, SHOULDER, EBB
	}

	private static final class Carry {
		final Shape shape;
		final Vec3 dir;
		final double speed;
		int left;
		final Set<UUID> struck = new HashSet<>();

		Carry(Shape shape, Vec3 dir, double speed, int left) {
			this.shape = shape;
			this.dir = dir;
			this.speed = speed;
			this.left = left;
		}
	}

	/** An Ebb thrust chain: thrusts made, who they cut, and until when the next blow carries on. */
	private static final class Chain {
		int thrusts;
		long until;
		final Set<UUID> cut = new HashSet<>();
	}

	private static final Map<UUID, Carry> CARRIES = new HashMap<>();
	private static final Map<UUID, Chain> CHAINS = new HashMap<>();

	private DashAttack() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(DashAttack::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			CARRIES.remove(handler.player.getUUID());
			CHAINS.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CARRIES.clear();
			CHAINS.clear();
		});
	}

	/**
	 * Whether {@code player}'s next blow carries on an Ebb thrust chain (asked once per blow, as Combo Clash starts it): it
	 * then counts as thrown out of a dash.
	 */
	public static boolean chained(ServerPlayer player) {
		Chain chain = CHAINS.get(player.getUUID());
		return chain != null && player.level().getGameTime() <= chain.until && chain.thrusts < EBB_CHAIN
			&& DarktideWeapons.isKatana(player.getMainHandItem()) && DarktidePower.has(player);
	}

	/** Whether {@code player} is being carried through a dash attack's lunge right now (a Smoke user is half smoke for it). */
	public static boolean lunging(ServerPlayer player) {
		return CARRIES.containsKey(player.getUUID());
	}

	/** Combo Clash started a lunge on {@code player} (a blow out of a forward dash): carry them into it. */
	public static void lunge(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive()) {
			return;
		}
		Power power = Powers.of(player);
		boolean darktide = power == DarktidePower.INSTANCE && DarktideWeapons.isKatana(player.getMainHandItem());
		boolean arsenal = power == ArsenalPower.INSTANCE;
		Vec3 dir = Vec3.directionFromRotation(0.0F, player.getYRot()).normalize();
		if (com.jaymospowers.power.xenoform.XenoDash.lunge(player, dir)) {
			// an alien's own dash (power.xenoform.XenoDash)
			return;
		}
		long now = level.getGameTime();
		Chain chain = CHAINS.get(player.getUUID());
		if (chain != null && now > chain.until) {
			CHAINS.remove(player.getUUID());
			chain = null;
		}
		if (darktide && (chain != null || DarktidePower.spendFlowQuietly(player, EBB_FLOW))) {
			if (chain == null) {
				chain = new Chain();
				CHAINS.put(player.getUUID(), chain);
			} else if (!DarktidePower.spendFlowQuietly(player, EBB_FLOW)) {
				CHAINS.remove(player.getUUID());
				return;
			}
			chain.thrusts++;
			chain.until = now + CARRY_TICKS + CHAIN_TICKS;
			LivingEntity foe = foe(player, dir, EBB_MOST, chain.cut);
			if (foe != null) {
				dir = flat(foe.position().subtract(player.position()), dir);
			}
			double cross = foe == null ? EBB_MOST : Math.max(EBB_LEAST, Math.min(EBB_MOST, flatDistance(player, foe) + EBB_PAST));
			start(player, Shape.EBB, dir, cross);
			Vec3 from = player.position().add(0.0, player.getBbHeight() * 0.55, 0.0);
			MagicFx.stroke(level, from, from.add(dir.scale(cross)), 0.18F, DarktideLooks.PALE);
			DarktideLooks.ink(level, player.position().add(0.0, 0.3, 0.0), 10, 0.3);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.6F, 1.5F);
			return;
		}
		WeaponKind kind = WeaponKind.of(player.getMainHandItem());
		Shape shape = shape(kind);
		// (Hellish Quart picks) out of a dodge back it's always the thrust, and it reaches further (Footwork)
		boolean leapBack = Footwork.thrusting(player) && shape != Shape.SHOULDER;
		if (leapBack) {
			shape = Shape.THRUST;
		}
		double most = switch (shape) {
			case THRUST -> kind == WeaponKind.SPEAR || kind == WeaponKind.POLEARM || kind == WeaponKind.POLEHAMMER ? LONG_THRUST : THRUST;
			case SPIN -> SPIN;
			case SHOULDER -> SHOULDER;
			default -> CUT;
		};
		double stop = most == LONG_THRUST ? LONG_STOP_SHORT : STOP_SHORT;
		if (leapBack) {
			most += Footwork.BACK_EXTRA;
		}
		if (arsenal) {
			most += riftStep(level, player, dir);
		}
		LivingEntity foe = foe(player, dir, most, Set.of());
		if (foe != null && com.jaymospowers.power.chrono.ChronoDashFlurry.start(player, foe)) {
			// Chrono in Overclock: the dash carries you in as a plain cut, and the afterimages' flurry is the blow
			shape = Shape.CUT;
		}
		double go = most;
		if (foe != null) {
			dir = flat(foe.position().subtract(player.position()), dir);
			go = Math.max(0.0, Math.min(most, flatDistance(player, foe) - stop - foe.getBbWidth() * 0.5));
		}
		if (go > 0.2) {
			start(player, shape, dir, go);
		}
	}

	/** Arsenal: steps {@code player} {@link #RIFT_STEP} on through a small rift, if there's room; how far it took them. */
	private static double riftStep(ServerLevel level, ServerPlayer player, Vec3 dir) {
		Vec3 from = player.position();
		Vec3 to = from.add(dir.scale(RIFT_STEP));
		AABB box = player.getBoundingBox().move(to.subtract(from));
		if (!level.noCollision(player, box)) {
			return 0.0;
		}
		player.teleportTo(to.x, to.y, to.z);
		ArsenalBlinks.rifts(level, player, from, to, ArsenalVoid.isVoid(player));
		level.playSound(null, to.x, to.y, to.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.4F, 1.8F);
		return RIFT_STEP;
	}

	private static Shape shape(@Nullable WeaponKind kind) {
		if (kind == null) {
			return Shape.SHOULDER;
		}
		return switch (kind) {
			case DAGGER, RAPIER, SPEAR, POLEARM, POLEHAMMER -> Shape.THRUST;
			case AXE, GREATSWORD, MACE, HAMMER, STAFF -> Shape.SPIN;
			case FIST -> Shape.SHOULDER;
			default -> Shape.CUT;
		};
	}

	private static void start(ServerPlayer player, Shape shape, Vec3 dir, double distance) {
		CARRIES.put(player.getUUID(), new Carry(shape, dir, distance / CARRY_TICKS, CARRY_TICKS));
		push(player, dir.scale(distance / CARRY_TICKS));
		// a Smoke user goes half to smoke for the lunge (power.smoke.SmokeLunge)
		com.jaymospowers.power.smoke.SmokeLunge.started(player);
	}

	private static void push(ServerPlayer player, Vec3 along) {
		Vec3 motion = new Vec3(along.x, Math.min(0.0, player.getDeltaMovement().y), along.z);
		player.setDeltaMovement(motion);
		player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), motion));
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Map.Entry<UUID, Carry>> it = CARRIES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Carry> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Carry carry = entry.getValue();
			if (player == null || !player.isAlive() || !(player.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			if (carry.shape == Shape.EBB) {
				pass(level, player, carry);
			}
			if (--carry.left > 0) {
				push(player, carry.dir.scale(carry.speed));
				continue;
			}
			it.remove();
			// (the carry is spent: keep a little of it, as a dash does)
			push(player, carry.dir.scale(carry.speed * 0.25));
			land(level, player, carry);
		}
	}

	/** Ebb thrust: cuts whoever {@code player} passes through. */
	private static void pass(ServerLevel level, ServerPlayer player, Carry carry) {
		Chain chain = CHAINS.get(player.getUUID());
		AABB box = player.getBoundingBox().inflate(0.6, 0.2, 0.6).expandTowards(carry.dir.scale(carry.speed));
		float damage = (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * EBB_SHARE;
		for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, box, e -> foe(player, e) && !carry.struck.contains(e.getUUID()))) {
			carry.struck.add(foe.getUUID());
			if (chain != null) {
				chain.cut.add(foe.getUUID());
			}
			foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
			Vec3 at = foe.position().add(0.0, foe.getBbHeight() * 0.55, 0.0);
			DarktideLooks.cut(level, player.position(), at, 1.6, 0.14F, DarktideLooks.PALE);
			DarktideLooks.ink(level, at, 8, 0.25);
		}
	}

	/** The carry's end: a spin sweeps round, a shoulder throws the foe it meets. */
	private static void land(ServerLevel level, ServerPlayer player, Carry carry) {
		switch (carry.shape) {
			case SPIN -> {
				Vec3 centre = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
				Vec3 side = new Vec3(-carry.dir.z, 0.0, carry.dir.x);
				MagicFx.swing(level, centre, carry.dir, side, SPIN_RADIUS * 0.8, 360.0, 0.16F, color(player), 8);
				float damage = (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * SPIN_SHARE;
				for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SPIN_RADIUS, 0.6, SPIN_RADIUS),
					e -> foe(player, e) && e.distanceToSqr(player) <= SPIN_RADIUS * SPIN_RADIUS)) {
					foe.hurtServer(level, player.damageSources().playerAttack(player), damage);
				}
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.8F, 0.8F);
			}
			case SHOULDER -> {
				AABB ahead = player.getBoundingBox().move(carry.dir.scale(0.8)).inflate(0.4, 0.0, 0.4);
				for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, ahead, e -> foe(player, e))) {
					if (com.jaymospowers.power.gravity.GravityShoulder.heavy(player)) {
						// a Gravity user's bare shoulder: no throw, the foe is driven to its knees
						com.jaymospowers.power.gravity.GravityShoulder.slam(level, player, foe, carry.dir);
						break;
					}
					foe.push(carry.dir.x * SHOULDER_THROW, 0.3, carry.dir.z * SHOULDER_THROW);
					WallBang.knocked(foe, player);
					foe.needsSync = true;
					Stagger.stagger(level, foe, player, player.position(), 1.0F, 0);
					level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8F, 0.9F);
					break;
				}
			}
			default -> {
			}
		}
	}

	private static int color(ServerPlayer player) {
		Power power = Powers.of(player);
		return power == DarktidePower.INSTANCE ? DarktideLooks.PALE : power == ArsenalPower.INSTANCE ? RIFT_COLOR : 0xD8DCE4;
	}

	/** The nearest foe in front of {@code player} within {@code reach} + {@link #SEEK_PAST}, leaving out {@code skip}. */
	private static @Nullable LivingEntity foe(ServerPlayer player, Vec3 dir, double reach, Set<UUID> skip) {
		double seek = reach + SEEK_PAST;
		LivingEntity best = null;
		double bestSq = Double.MAX_VALUE;
		for (LivingEntity e : player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(seek, 2.0, seek),
			e -> foe(player, e) && !skip.contains(e.getUUID()))) {
			Vec3 to = e.position().subtract(player.position());
			double flatSq = to.x * to.x + to.z * to.z;
			if (flatSq > seek * seek || flatSq < 1.0E-4) {
				continue;
			}
			if ((to.x * dir.x + to.z * dir.z) / Math.sqrt(flatSq) < CONE) {
				continue;
			}
			if (flatSq < bestSq && player.hasLineOfSight(e)) {
				best = e;
				bestSq = flatSq;
			}
		}
		return best;
	}

	/** Whether a dash attack by {@code player} may hit {@code e}: anyone but themselves, friends, their pets and stands. */
	/** Whether a dash may strike {@code e}: alive, not {@code player}'s, not an ally (also for the aliens' dashes). */
	public static boolean isFoe(ServerPlayer player, LivingEntity e) {
		return foe(player, e);
	}

	private static boolean foe(ServerPlayer player, LivingEntity e) {
		return e != player && e.isAlive() && !(e instanceof ArmorStand) && !e.isSpectator() && !player.isAlliedTo(e)
			&& !(e instanceof OwnableEntity pet && pet.getOwner() == player) && !(e instanceof ServerPlayer other && !player.canHarmPlayer(other));
	}

	private static Vec3 flat(Vec3 v, Vec3 otherwise) {
		Vec3 f = new Vec3(v.x, 0.0, v.z);
		return f.lengthSqr() < 1.0E-4 ? otherwise : f.normalize();
	}

	private static double flatDistance(ServerPlayer player, LivingEntity foe) {
		double dx = foe.getX() - player.getX(), dz = foe.getZ() - player.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}
}
