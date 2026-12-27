package com.jaymospowers.core.wounds;

import com.jaymospowers.armory.LeadShot;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * An old gun's lead in a body. Andy (2026-12-27): "you should still be able to see the shots embedded or rip though
 * character models". Any old gun's, whoever fired it: {@link LeadShot}, Kingdoms' early guns' ball, WeaponMod's ball and
 * shot (Kingdoms' musketeers and pirates).
 * <p>
 * What the ball strikes with is set against what's in its way ({@link #THROUGH_FROM}: a man's bare trunk; less for a head
 * or a limb, more for a bulkier body, and the armour over the part takes its share first). Enough, and it tears through: a
 * hole in, a ragged one out of the far side, and the ball flies on with half its force, into whoever is behind. Short of
 * it, it stays in: the hole has the ball in it, where it struck ({@link WoundMarks.Mark#lead}, drawn by the client's
 * {@code LeadLayer}), until the wound mends, and a corpse keeps it.
 */
public final class LeadWounds {
	/** The blow that takes a ball right through a man's bare trunk; a head or a limb takes this share of it. */
	static final float THROUGH_FROM = 12.0F, THIN = 0.6F;
	/** Armour as good as diamond over the part takes this share of the ball's force before it reaches the body. */
	static final float ARMOUR_STOPS = 0.6F;
	/** How much harder a wider body than a man's is to get through, by its width over his, kept between these. */
	static final float MAN_WIDE = 0.6F, WIDE_LEAST = 0.5F, WIDE_MOST = 4.0F;
	/** What a ball keeps of its blow and its speed coming out, and the most bodies one goes through. */
	static final float KEEPS_BLOW = 0.5F;
	static final double KEEPS_SPEED = 0.6;
	static final int MOST_BODIES = 3;
	/** A ball slower than this (blocks a tick) has nothing to fly on with. */
	static final double SLOWEST = 0.5;

	private LeadWounds() {
	}

	/** What {@code source}'s shot is, if it's an old gun's lead, else null. */
	static LeadShot.@Nullable Kind kind(DamageSource source) {
		if (source.getDirectEntity() instanceof LeadShot shot) {
			return shot.kind();
		}
		if (!(source.getDirectEntity() instanceof Projectile shot)) {
			return null;
		}
		return switch (BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType()).toString()) {
			case "jaymoskingdoms:gun_ball", "weaponmod:bullet" -> LeadShot.Kind.BALL;
			case "weaponmod:shot" -> LeadShot.Kind.PELLET;
			default -> null;
		};
	}

	/** Whether {@code source}'s shot, which took {@code loss} from {@code victim}, is an old gun's lead that stayed in them. */
	public static boolean stays(LivingEntity victim, DamageSource source, float loss) {
		BodyPlan plan = kind(source) == null ? null : BodyPlan.of(victim);
		return plan != null && !through(victim, plan, source, plan.resolve(HitRouting.landed(victim, plan, source)), loss);
	}

	/** Whether the shot goes right through {@code part}. */
	static boolean through(LivingEntity victim, BodyPlan plan, DamageSource source, BodyPart part, float loss) {
		float wide = Mth.clamp(victim.getBbWidth() / MAN_WIDE, WIDE_LEAST, WIDE_MOST);
		return force(victim, source, part, loss) >= THROUGH_FROM * wide * (part == BodyPart.BODY ? 1.0F : THIN);
	}

	/** What the ball strikes the flesh of {@code part} with, past the armour over it. */
	private static float force(LivingEntity victim, DamageSource source, BodyPart part, float loss) {
		if (!(source.getDirectEntity() instanceof LeadShot shot)) {
			// (another gun's: what it took is already short of what the armour kept)
			return loss;
		}
		float armour = Math.min(1.0F, (1.0F - HitRouting.guard(victim, source, part)) / HitRouting.ARMOUR_CUT);
		return shot.struckFor() * (1.0F - ARMOUR_STOPS * armour);
	}

	/** An old gun's lead struck {@code part} of {@code victim}: its hole, with the ball in it or the way out, and the ball flying on. */
	static void hit(LivingEntity victim, BodyPlan plan, DamageSource source, @Nullable BodyPart landed, float loss) {
		LeadShot.Kind kind = kind(source);
		if (kind == null || !(victim.level() instanceof ServerLevel level) || !(source.getDirectEntity() instanceof Projectile ball)) {
			return;
		}
		BodyPart part = landed != null && plan.index(landed) >= 0 ? landed : plan.resolve(HitRouting.landed(victim, plan, source));
		boolean through = through(victim, plan, source, part, loss);
		Vec3 way = ball.getDeltaMovement();
		Vec3 centre = victim.getBoundingBox().getCenter();
		boolean moving = way.lengthSqr() > 1.0E-4;
		Vec3 dir = moving ? way.normalize() : centre.subtract(ball.position()).normalize();
		int side = WoundMarks.side(victim, centre.subtract(dir.scale(4.0)), victim.getRandom());
		long now = level.getGameTime();
		List<WoundMarks.Mark> marks = new ArrayList<>(2);
		int[] in = spot(victim, plan, part, side, ball.position());
		WoundMarks.Mark entry = WoundMarks.make(victim, part, WoundMarks.Kind.HOLE, side, victim.getRandom(), now, CutDepth.NORMAL, -1, false, in[0], in[1]);
		marks.add(through ? entry : entry.withLead(kind));
		if (through) {
			AABB box = victim.getBoundingBox();
			Vec3 far = ball.position().add(dir.scale(box.getXsize() + box.getYsize() + 1.0));
			int[] out = spot(victim, plan, part, side + 2 & 3, box.clip(far, ball.position()).orElse(centre));
			marks.add(WoundMarks.make(victim, part, WoundMarks.Kind.HOLE, side + 2 & 3, victim.getRandom(), now, CutDepth.NORMAL, -1, true, out[0], out[1]));
		}
		WoundMarks.add(victim, marks);
		if (through && moving) {
			flyOn(level, victim, source, ball, kind, way, force(victim, source, part, loss));
		}
	}

	/** The ball out of the far side: it starts where it went in and can't strike this body again. */
	private static void flyOn(ServerLevel level, LivingEntity victim, DamageSource source, Projectile ball, LeadShot.Kind kind, Vec3 way, float force) {
		int bodies = 1 + (ball instanceof LeadShot shot ? shot.throughs() : 0);
		if (bodies > MOST_BODIES || way.lengthSqr() < SLOWEST * SLOWEST || !(source.getEntity() instanceof LivingEntity shooter)) {
			return;
		}
		float left = force * KEEPS_BLOW;
		LeadShot on = LeadShot.of(level, shooter, kind, ball.position(), way.scale(KEEPS_SPEED), at -> left).outOf(victim, bodies);
		for (String tag : ball.entityTags()) {
			on.addTag(tag);
		}
		level.addFreshEntity(on);
	}

	/**
	 * Where on {@code side} of {@code part} the point {@code at} lies: across and down it, 0 to 255, as a {@link WoundMarks.Mark}
	 * has them. On a body built like a person, by where its parts are as it stands; on any other, by its whole box. {-1, -1}
	 * (somewhere on the part) for someone lying down.
	 */
	static int[] spot(LivingEntity victim, BodyPlan plan, BodyPart part, int side, Vec3 at) {
		Vec3 rel = at.subtract(victim.position());
		double yaw = Math.toRadians(victim.yBodyRot);
		double height = victim.getBbHeight();
		// to the body's own left (a model's +x) and to its back (+z)
		double x = rel.x * Math.cos(yaw) + rel.z * Math.sin(yaw), z = rel.x * Math.sin(yaw) - rel.z * Math.cos(yaw);
		double least, wide, deep, top, tall;
		if (plan == BodyPlan.HUMANOID) {
			if (height < victim.getBbWidth() * 1.5) {
				return new int[] {-1, -1};
			}
			// (model pixels: a person 1.8 blocks tall is 32 of them at 15/256 of a block each)
			double pixel = height / 1.8 * 15.0 / 256.0;
			x /= pixel;
			z /= pixel;
			top = 24.0;
			tall = 12.0;
			wide = 4.0;
			deep = 4.0;
			switch (part) {
				case HEAD -> {
					least = -4.0; wide = 8.0; deep = 8.0; top = 32.0; tall = 8.0;
				}
				case RIGHT_ARM -> least = -8.0;
				case LEFT_ARM -> least = 4.0;
				case RIGHT_LEG -> {
					least = -4.0; top = 12.0;
				}
				case LEFT_LEG -> {
					least = 0.0; top = 12.0;
				}
				case RIGHT_FOOT -> {
					least = -4.0; top = 4.0; tall = 4.0;
				}
				case LEFT_FOOT -> {
					least = 0.0; top = 4.0; tall = 4.0;
				}
				default -> {
					least = -4.0; wide = 8.0;
				}
			}
			return at(side, (x - least) / wide, z / deep + 0.5, (top - rel.y / pixel) / tall);
		}
		double across = victim.getBbWidth();
		return at(side, x / across + 0.5, z / across + 0.5, 1.0 - rel.y / height);
	}

	/** A side's across and down from how far along the body's right to left ({@code x}), front to back ({@code z}) and top to bottom a point is (0 to 1). */
	private static int[] at(int side, double x, double z, double down) {
		double across = switch (side) {
			case WoundMarks.BACK -> 1.0 - x;
			case WoundMarks.RIGHT -> 1.0 - z;
			case WoundMarks.LEFT -> z;
			default -> x;
		};
		return new int[] {Mth.clamp((int) Math.round(across * 255.0), 24, 231), Mth.clamp((int) Math.round(down * 255.0), 16, 239)};
	}
}
