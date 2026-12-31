package com.jaymospowers.fight;

import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.boxing.BoxingGear;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.LimbBoxes;
import com.jaymospowers.gear.WeaponKind;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Real blade hits (Andy, 2026-12-25: "the biggest emphasis i want in combat are those real hit box collisions and
 * clashes"). While a stroke's blade is live, its edge is swept {@link #STEPS} times a tick from where it was to where
 * the clip puts it, and at each step, for every swing at once:
 * <ol>
 * <li><b>Clashes</b> ({@code clashes} module): two live blades that meet. The stronger blow (weapon, stroke and
 * weight) wins and carries on harder ({@link #WIN_BONUS}); the other is thrown back into its recovery. Within
 * {@link #EVEN} of each other, both are.</li>
 * <li><b>Walls</b>: an edge that meets something solid glances off: the stroke ends there, thrown back, in sparks.</li>
 * <li><b>Guards</b> ({@code guard} module): an edge that meets a weapon held up against it stops there
 * ({@link Guard}); one that comes round it goes on to the body.</li>
 * <li><b>Bodies</b>: the edge's sweep against each body's own parts ({@link LimbBoxes}: head, torso, arms, legs), so a
 * blade that passes over a ducked head or between the legs misses, and the part it lands on is the part it cuts. A body
 * is struck once a stroke.</li>
 * </ol>
 * With {@code blade_hits} off, a stroke lands at its peak on whatever stands in a box before the fighter (Cleave's own
 * way), and walls don't stop it.
 */
final class BladeSweep {
	/** Sweeps a tick. */
	static final int STEPS = 6;
	/** Points along the edge whose paths are followed through a body. */
	static final int EDGE_POINTS = 6;
	/** Two edges closer than this (blocks) meet. */
	static final double CLASH_GAP = 0.22;
	/** A clash's winner hits this much harder for the rest of the stroke. */
	static final float WIN_BONUS = 1.3F;
	/** Blows within this share of each other are even: both are thrown back. */
	static final float EVEN = 0.1F;
	/** A blow's weight by how the weapon is carried. */
	static final float ONE_HAND = 1.0F, TWO_HAND = 1.3F, POLE = 1.15F;
	/** The box a stroke lands in with blade hits off (Cleave's): wide, high, long (blocks). */
	static final double BOX_WIDTH = 3.5, BOX_HEIGHT = 2.5, BOX_LENGTH = 3.5;

	/** One of the core's own blows is being dealt (a guard has had its say already). */
	static boolean striking;

	private BladeSweep() {
	}

	/** One live edge: a swing's, or its second blade's in a pair's stroke of both. */
	private record Edge(Swing swing, boolean second) {
	}

	static void sweep(List<Swing> swings) {
		List<Edge> striking = new java.util.ArrayList<>(swings.size());
		for (Swing swing : swings) {
			striking.add(new Edge(swing, false));
			if (swing.hands == Wield.BOTH && FightModules.BLADE_HITS) {
				striking.add(new Edge(swing, true));
			}
		}
		int n = striking.size();
		Vec3[][][] edges = new Vec3[n][STEPS + 1][];
		for (int i = 0; i < n; i++) {
			Swing swing = striking.get(i).swing;
			boolean second = striking.get(i).second;
			Vec3[] last = second ? swing.lastOff : swing.last;
			for (int k = 0; k <= STEPS; k++) {
				if (k == 0 && last != null) {
					edges[i][0] = last;
					continue;
				}
				Vec3[] edge = new Vec3[2];
				swing.edge(swing.within(k / (float) STEPS), edge, second);
				edges[i][k] = edge;
			}
		}
		for (int k = 1; k <= STEPS; k++) {
			if (FightModules.CLASHES) {
				for (int a = 0; a < n; a++) {
					for (int b = a + 1; b < n; b++) {
						if (striking.get(a).swing == striking.get(b).swing) {
							continue;
						}
						clash(striking.get(a).swing, striking.get(b).swing, edges[a][k - 1], edges[a][k], edges[b][k - 1], edges[b][k]);
					}
				}
			}
			for (int i = 0; i < n; i++) {
				Swing swing = striking.get(i).swing;
				if (swing.state != Swing.State.ATTACK || swing.bound) {
					continue;
				}
				if (!FightModules.BLADE_HITS) {
					if (k == STEPS && swing.struck.isEmpty() && swing.elapsed() >= swing.move.peak()) {
						boxHits(swing);
					}
					continue;
				}
				if (!ahead(swing.owner, edges[i][k][1])) {
					// still coming round from behind the shoulder: it isn't cutting yet
					continue;
				}
				if (wall(swing, edges[i][k]) || guarded(swing, edges[i][k - 1], edges[i][k])) {
					continue;
				}
				bodies(swing, edges[i], k, striking.get(i).second);
			}
		}
		for (int i = 0; i < n; i++) {
			Swing swing = striking.get(i).swing;
			Vec3[] now = swing.state == Swing.State.ATTACK ? edges[i][STEPS] : null;
			if (striking.get(i).second) {
				swing.lastOff = now;
			} else {
				swing.last = now;
			}
		}
	}

	// ---------------------------------------------------------------- clashes

	private static void clash(Swing a, Swing b, Vec3[] a0, Vec3[] a1, Vec3[] b0, Vec3[] b1) {
		if (a.state != Swing.State.ATTACK || b.state != Swing.State.ATTACK || a.bound || b.bound || a.owner.distanceToSqr(b.owner) > 64.0
			|| !intended(a.owner, b.owner) || !intended(b.owner, a.owner)) {
			return;
		}
		// the two edges' sweeps, followed at three moments of this step
		Vec3 at = null;
		for (int t = 0; t <= 2 && at == null; t++) {
			double f = t / 2.0;
			Vec3 pa = a0[0].lerp(a1[0], f), qa = a0[1].lerp(a1[1], f);
			Vec3 pb = b0[0].lerp(b1[0], f), qb = b0[1].lerp(b1[1], f);
			Vec3[] near = nearest(pa, qa, pb, qb);
			if (near[0].distanceToSqr(near[1]) < CLASH_GAP * CLASH_GAP) {
				at = near[0].add(near[1]).scale(0.5);
			}
		}
		if (at == null) {
			return;
		}
		float pa = power(a), pb = power(b);
		Contact.edges(a.owner, b.owner, at, false);
		if (BladeBind.begin(a, b, pa, pb, at)) {
			return;
		}
		if (Math.abs(pa - pb) <= EVEN * Math.max(pa, pb)) {
			thrownBack(a, b.owner);
			thrownBack(b, a.owner);
		} else if (pa > pb) {
			won(a);
			thrownBack(b, a.owner);
			Posture.strain(b.owner, a.owner, pa, Unparryable.heavy(a), false);
		} else {
			won(b);
			thrownBack(a, b.owner);
			Posture.strain(a.owner, b.owner, pb, Unparryable.heavy(b), false);
		}
	}

	/** How hard a stroke lands in a clash: the weapon's damage, the stroke's share and the weapon's weight. */
	static float power(Swing swing) {
		float damage = Fists.base(swing) * swing.move.damage() * swing.bonus * Hold.force(swing) * Fists.force(swing) * Wield.force(swing);
		WeaponKind.Carry carry = Fists.armedKick(swing) ? WeaponKind.Carry.ONE_HAND : Wield.carry(swing);
		float weight = carry == WeaponKind.Carry.TWO_HAND ? TWO_HAND : carry == WeaponKind.Carry.POLE ? POLE : ONE_HAND;
		return damage * weight;
	}

	static void won(Swing swing) {
		swing.bonus *= WIN_BONUS;
	}

	static void thrownBack(Swing swing, LivingEntity by) {
		swing.recover(true);
		Vec3 away = swing.owner.position().subtract(by.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-6) {
			away = away.normalize().scale(0.35);
			swing.owner.push(away.x, 0.05, away.z);
			swing.owner.needsSync = true;
			swing.owner.syncVelocity = true;
		}
	}

	/** The nearest points of segments {@code p}→{@code q} and {@code r}→{@code s}. */
	static Vec3[] nearest(Vec3 p, Vec3 q, Vec3 r, Vec3 s) {
		Vec3 d1 = q.subtract(p), d2 = s.subtract(r), w = p.subtract(r);
		double a = d1.dot(d1), e = d2.dot(d2), f = d2.dot(w);
		double sc, tc;
		if (a <= 1.0E-9 && e <= 1.0E-9) {
			return new Vec3[] {p, r};
		}
		if (a <= 1.0E-9) {
			sc = 0.0;
			tc = Mth.clamp(f / e, 0.0, 1.0);
		} else {
			double c = d1.dot(w);
			if (e <= 1.0E-9) {
				tc = 0.0;
				sc = Mth.clamp(-c / a, 0.0, 1.0);
			} else {
				double b = d1.dot(d2), denom = a * e - b * b;
				sc = denom > 1.0E-9 ? Mth.clamp((b * f - c * e) / denom, 0.0, 1.0) : 0.0;
				tc = (b * sc + f) / e;
				if (tc < 0.0) {
					tc = 0.0;
					sc = Mth.clamp(-c / a, 0.0, 1.0);
				} else if (tc > 1.0) {
					tc = 1.0;
					sc = Mth.clamp((b - c) / a, 0.0, 1.0);
				}
			}
		}
		return new Vec3[] {p.add(d1.scale(sc)), r.add(d2.scale(tc))};
	}

	// ---------------------------------------------------------------- walls

	/** Whether {@code tip} is before {@code owner}'s shoulders. */
	static boolean ahead(LivingEntity owner, Vec3 tip) {
		return tip.subtract(owner.position()).dot(Vec3.directionFromRotation(0.0F, owner.yBodyRot)) > 0.0;
	}

	/** Whether the edge meets something solid; if so the stroke glances off it. */
	private static boolean wall(Swing swing, Vec3[] edge) {
		LivingEntity owner = swing.owner;
		BlockHitResult hit = owner.level().clip(new ClipContext(edge[0], edge[1], ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
		if (hit.getType() != HitResult.Type.BLOCK) {
			return false;
		}
		BlockPos pos = hit.getBlockPos();
		BlockState state = owner.level().getBlockState(pos);
		float hardness = state.getDestroySpeed(owner.level(), pos);
		if (state.is(BlockTags.LEAVES) || hardness >= 0.0F && hardness < 0.5F) {
			// leaves, snow, cobwebs and the like: the blade goes through
			return false;
		}
		ServerLevel level = (ServerLevel) owner.level();
		Vec3 at = hit.getLocation();
		if (!FightModules.HIT_FEEL) {
			swing.recover(true);
			return true;
		}
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, 10, 0.05, 0.05, 0.05, 0.1);
		Contact.wall(owner, at);
		owner.level().playSound(null, pos, state.getSoundType().getHitSound(), net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.8F);
		if (swing.style != Style.FIST) {
			swing.sound(SoundEvents.ANVIL_HIT, 0.25F, 1.4F);
		}
		swing.recover(true);
		return true;
	}

	// ---------------------------------------------------------------- bodies

	/** Whether the edge meets a guard held up against it; if so the stroke ends there ({@link Guard}). */
	private static boolean guarded(Swing swing, Vec3[] from, Vec3[] to) {
		if (!FightModules.GUARD) {
			return false;
		}
		LivingEntity owner = swing.owner;
		AABB area = new AABB(from[0], from[1]).minmax(new AABB(to[0], to[1])).inflate(1.5);
		for (LivingEntity target : owner.level().getEntitiesOfClass(LivingEntity.class, area, e -> Guard.guards(e) && guardsAgainst(e, owner) && mayStrike(owner, e) && !swing.struck.contains(e))) {
			Guard guard = Guard.active(target);
			Vec3 at = guard == null ? null : guard.meetsBlade(from, to);
			if (at != null && guard.take(swing, at)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The edge has come to {@code target}'s body: whether it is about to meet the guard too, in what's left of this tick or
	 * the next {@link Guard#LENIENCE}. A guard is held before the body, but a blade that comes at a slant can touch an elbow
	 * first; the eye sees that as blocked.
	 */
	private static boolean aboutToMeet(Swing swing, LivingEntity target, Vec3[][] edges, int k, boolean second) {
		Guard guard = FightModules.GUARD && guardsAgainst(target, swing.owner) ? Guard.active(target) : null;
		if (guard == null) {
			return false;
		}
		Shields.Face face = guard.shield ? guard.shieldFace() : null;
		Vec3[][] lines = guard.shield ? null : guard.lines();
		if (guard.shield && face == null) {
			return false;
		}
		Vec3[] before = edges[k];
		for (int j = k + 1; j <= STEPS * (1 + Guard.LENIENCE); j++) {
			Vec3[] edge;
			if (j <= STEPS) {
				edge = edges[j];
			} else {
				float tick = swing.within(j / (float) STEPS);
				if (tick > swing.move.duration()) {
					return false;
				}
				edge = new Vec3[2];
				swing.edge(tick, edge, second);
			}
			Vec3 at = face != null ? face.meets(before, edge) : Guard.meets(lines, before, edge, guard.bladeGap());
			if (at != null && guard.take(swing, at)) {
				return true;
			}
			before = edge;
		}
		return false;
	}

	/**
	 * The guard key's kick has come to {@code target}'s body, often under the guard: one held up to the kicker answers it all the same,
	 * parrying it if it's fresh (true: the kick ends there) and knocked aside if it isn't.
	 */
	private static boolean kicked(Swing swing, LivingEntity target, Vec3 at) {
		Guard guard = FightModules.GUARD && guardsAgainst(target, swing.owner) ? Guard.active(target) : null;
		return guard != null && Vec3.directionFromRotation(0.0F, target.getYHeadRot()).dot(swing.owner.position().subtract(target.position())) > 0.0
			&& guard.take(swing, at);
	}

	private static void bodies(Swing swing, Vec3[][] edges, int k, boolean second) {
		Vec3[] from = edges[k - 1], to = edges[k];
		Dodge.wouldHave(swing, from, to);
		LivingEntity owner = swing.owner;
		AABB area = new AABB(from[0], from[1]).minmax(new AABB(to[0], to[1])).inflate(0.5);
		for (LivingEntity target : owner.level().getEntitiesOfClass(LivingEntity.class, area, e -> mayStrike(owner, e) && !swing.struck.contains(e))) {
			Hit hit = hit(LimbBoxes.of(target), target.getBoundingBox(), from, to);
			if (hit == null) {
				continue;
			}
			if (aboutToMeet(swing, target, edges, k, second)) {
				return;
			}
			if (swing.guardKick && kicked(swing, target, hit.at())) {
				return;
			}
			if (!swing.struck.add(target)) {
				continue; // (it rang on a guard that gave)
			}
			if (Evade.turned(swing, target, hit.part(), hit.at())) {
				continue;
			}
			strike(swing, target, hit.part(), hit.at());
			if (swing.state != Swing.State.ATTACK) {
				return;
			}
		}
	}

	private static boolean guardsAgainst(LivingEntity body, LivingEntity attacker) {
		return !(body instanceof net.minecraft.world.entity.Mob mob) || !ArmedHumanoids.ordered(mob) || ArmedHumanoids.permitted(mob, attacker);
	}

	private static boolean intended(LivingEntity owner, LivingEntity target) {
		if (owner instanceof net.minecraft.world.entity.Mob person && ArmedHumanoids.ordered(person)) {
			return ArmedHumanoids.permitted(person, target);
		}
		return !(owner instanceof net.minecraft.world.entity.Mob mob) || !ArmedHumanoids.supported(mob)
			|| mob.getTarget() == target && mob.canAttack(target) && !com.jaymospowers.compat.KingdomsCompat.bound(target);
	}

	static boolean mayStrike(LivingEntity owner, LivingEntity target) {
		if (!intended(owner, target)) {
			return false;
		}
		if (target == owner || !target.isAlive() || !target.isAttackable() || target.isSpectator()
			|| !ArmedHumanoids.fighter(owner) && owner.isAlliedTo(target)
			|| owner.isPassengerOfSameVehicle(target) || target instanceof OwnableEntity pet && pet.getOwner() == owner) {
			return false;
		}
		return !(owner instanceof Player player && target instanceof Player other && !player.canHarmPlayer(other));
	}

	private record Hit(int part, Vec3 at) {
	}

	/** The dodge checks the body left behind using the same sweep. */
	static @Nullable Integer struckPart(List<LimbBoxes.Box> boxes, AABB whole, Vec3[] from, Vec3[] to) {
		Hit hit = hit(boxes, whole, from, to);
		return hit == null ? null : hit.part();
	}

	private static @Nullable Hit hit(List<LimbBoxes.Box> boxes, AABB whole, Vec3[] from, Vec3[] to) {
		AABB plain = whole.inflate(0.05);
		double best = Double.MAX_VALUE;
		Hit hit = null;
		for (int j = 0; j <= EDGE_POINTS; j++) {
			double f = j / (double) EDGE_POINTS;
			Vec3 a = from[0].lerp(from[1], f), b = to[0].lerp(to[1], f);
			if (boxes.isEmpty()) {
				Vec3 at = plain.clip(a, b).orElse(plain.contains(b) ? b : null);
				if (at != null) {
					return new Hit(LimbBoxes.TORSO, at);
				}
				continue;
			}
			for (LimbBoxes.Box box : boxes) {
				double t = box.clip(a, b);
				if (t >= 0.0 && t < best) {
					best = t;
					hit = new Hit(box.part(), a.lerp(b, t));
				}
			}
		}
		if (hit == null && !boxes.isEmpty()) {
			// and the edge as it lies now
			for (LimbBoxes.Box box : boxes) {
				double t = box.clip(to[0], to[1]);
				if (t >= 0.0) {
					return new Hit(box.part(), to[0].lerp(to[1], t));
				}
			}
		}
		return hit;
	}

	/** {@code swing}'s blade lands on {@code target}'s {@code part}. */
	private static void strike(Swing swing, LivingEntity target, int part, Vec3 at) {
		if (Drill.gives(target)) {
			// (whichever way it came, and between two guards too: they're there to be struck at, and nobody's hurt)
			Guard.of(target).ring(swing, at);
			return;
		}
		LivingEntity owner = swing.owner;
		ServerLevel level = (ServerLevel) owner.level();
		boolean fist = swing.style == Style.FIST;
		boolean armedKick = Fists.armedKick(swing);
		ItemStack weapon = armedKick ? ItemStack.EMPTY : fist ? Fists.weapon(owner) : swing.striker();
		DamageSource source = owner instanceof Player player ? owner.damageSources().playerAttack(player) : owner.damageSources().mobAttack(owner);
		float damage = EnchantmentHelper.modifyDamage(level, weapon, target, source, Fists.base(swing)) * swing.move.damage() * swing.bonus * Hold.force(swing) * Fists.force(swing) * Fists.weight(swing) * Wield.force(swing);
		damage = Fists.capped(swing, damage) + swing.extra;
		if (owner instanceof net.minecraft.world.entity.Mob person && ArmedHumanoids.ordered(person)) {
			damage = com.jaymospowers.compat.KingdomsCompat.personDamage(person, target, damage);
		}
		if (!Float.isFinite(damage) || damage <= 0.0F) {
			return;
		}
		if ((fist || swing.timed) && target.getLastDamageSource() != null && target.getLastDamageSource().getEntity() == owner) {
			// the immunity your own last blow left never swallows a punch or a linked stroke
			target.damageCooldownTime = 0;
		}
		HeldBlow cleave = HeldBlow.of(swing);
		if (cleave != null) {
			cleave.striking((ServerPlayer) owner, target);
		}
		float health = target.getHealth() + target.getAbsorptionAmount();
		boolean round = Guard.up(target) != null;
		final float dealt = damage;
		Runnable blow = () -> target.hurtServer(level, source, dealt);
		striking = true;
		Coaching.part = part;
		try {
			land(owner, target, part, weapon, blow);
		} finally {
			striking = false;
			Coaching.part = -1;
		}
		if (target.getHealth() + target.getAbsorptionAmount() >= health) {
			return;
		}
		if (cleave != null && cleave.landed((ServerPlayer) owner, target, dealt)) {
			// (laid out where it fell, and its execution has begun: no shove, no stagger)
			swing.landed = true;
			return;
		}
		Coaching.landed(swing, target, round);
		owner.setLastHurtMob(target);
		if (owner instanceof net.minecraft.world.entity.Mob person && ArmedHumanoids.ordered(person)) {
			com.jaymospowers.compat.McaBladeCompat.landed(person, target);
			com.jaymospowers.compat.KingdomsCompat.personHit(person, target);
		}
		weapon.hurtEnemy(target, owner);
		if (armedKick) {
			EnchantmentHelper.doPostAttackEffectsWithItemSource(level, target, source, ItemStack.EMPTY); // (no fire off a blade that never touched them)
		} else {
			EnchantmentHelper.doPostAttackEffects(level, target, source);
		}
		ArmedHumanoids.onHit(owner, target);
		float yaw = (owner.yBodyRot + swing.move.knockbackAngle()) * Mth.DEG_TO_RAD;
		float shove = swing.counter != null && swing.counter.shove > 0.0F ? swing.counter.shove : swing.move.knockback();
		if (shove > 0.0F) {
			shove = Math.max(shove, Hold.SHOVE * swing.charge);
		}
		if (target.isAlive() && shove > 0.0F) {
			float push = 1.0F + EnchantmentHelper.modifyKnockback(level, weapon, target, source, 0.0F) + KingdomsCompat.furnaceBoost(owner);
			target.knockback((swing.finisher() ? 0.85F : Mth.lerp(swing.charge, 0.4F, 0.85F)) * shove * push, Mth.sin(yaw), -Mth.cos(yaw), source, dealt);
		}
		AirFight.onHit(swing, target);
		Stagger.hit(swing, target, part);
		if (fist && owner instanceof ServerPlayer boxer) {
			com.jaymospowers.boxing.BoxingTraining.landed(boxer, target);
		}
		if (fist) {
			Counters.landed(swing, target);
			FistArt.land(swing, target, dealt);
		}
		if (swing.answered != null) {
			swing.answered.accept(target);
		}
		if (FightModules.HIT_FEEL) {
			Contact.body(swing, target, part, at);
		}
		if (!swing.landed) {
			swing.landed = true;
			if (!weapon.isEmpty() && fist && BoxingGear.isGear(weapon)) {
				weapon.hurtAndBreak(1, owner, InteractionHand.MAIN_HAND);
			} else if (!weapon.isEmpty() && (fist || owner.getMainHandItem() == weapon || swing.hands == Wield.OFF) && !ArmedHumanoids.fighter(owner)) {
				weapon.postHurtEnemy(target, owner);
				if (swing.hands == Wield.BOTH) {
					owner.getOffhandItem().postHurtEnemy(target, owner);
				}
			}
		}
		if (FightModules.HIT_FEEL && owner instanceof ServerPlayer player) {
			ServerPlayNetworking.send(player, new Swing.Landed(swing.struck.size(), swing.move.damage() * swing.bonus * Hold.force(swing) * (fist ? Fists.KICK : 1.0F)));
		}
	}

	static void land(LivingEntity owner, LivingEntity target, int part, ItemStack weapon, Runnable blow) {
		if (!(owner instanceof com.jaymospowers.core.within.WithinShadow) && part != LimbBoxes.TORSO && Dismember.canLoseParts(target)) {
			// (a blunt blow lands on the part too, but takes nothing off; nor does a lesson's)
			Dismember.cut(owner, target, part, Dismember.blade(weapon) && !Drill.between(owner, target) ? Dismember.BLADE_CHANCE : 0.0F, blow);
		} else {
			blow.run();
		}
	}

	/** With blade hits off: everything in Cleave's box before the fighter, at the stroke's peak. */
	private static void boxHits(Swing swing) {
		LivingEntity owner = swing.owner;
		Vec3 forward = Vec3.directionFromRotation(0.0F, owner.getYRot());
		Vec3 center = owner.getEyePosition().add(forward.scale(BOX_LENGTH * 0.5)).add(0.0, -0.5, 0.0);
		Vec3 right = new Vec3(-forward.z, 0.0, forward.x);
		Vec3[] axes = {right, new Vec3(0.0, 1.0, 0.0), forward};
		double[] half = {BOX_WIDTH * 0.5, BOX_HEIGHT * 0.5, BOX_LENGTH * 0.5};
		AABB area = new AABB(center, center).inflate(BOX_LENGTH);
		Dodge.wouldHave(swing, center, axes, half);
		for (LivingEntity target : owner.level().getEntitiesOfClass(LivingEntity.class, area, e -> mayStrike(owner, e) && !swing.struck.contains(e))) {
			Vec3 offset = target.getBoundingBox().getCenter().subtract(owner.getEyePosition());
			boolean inside = LimbBoxes.applies(target) ? LimbBoxes.overlaps(target, center, axes, half)
				: boxOverlaps(target.getBoundingBox(), center, axes, half);
			if (offset.dot(forward) < 0.0 || !owner.hasLineOfSight(target) || !inside) {
				continue;
			}
			Guard guard = FightModules.GUARD && guardsAgainst(target, swing.owner) ? Guard.active(target) : null;
			if (guard != null && Vec3.directionFromRotation(0.0F, target.getYHeadRot()).dot(owner.position().subtract(target.position())) > 0.0
				&& guard.take(swing, target.getEyePosition().lerp(owner.getEyePosition(), 0.3))) {
				return;
			}
			if (!swing.struck.add(target)) {
				continue;
			}
			strike(swing, target, LimbBoxes.TORSO, target.getBoundingBox().getCenter());
		}
	}

	static boolean boxOverlaps(AABB box, Vec3 center, Vec3[] axes, double[] half) {
		LimbBoxes.Box plain = new LimbBoxes.Box(LimbBoxes.TORSO, box.getCenter(),
			new Vec3[] {new Vec3(1, 0, 0), new Vec3(0, 1, 0), new Vec3(0, 0, 1)},
			new double[] {box.getXsize() * 0.5, box.getYsize() * 0.5, box.getZsize() * 0.5});
		return plain.overlaps(center, axes, half);
	}
}
