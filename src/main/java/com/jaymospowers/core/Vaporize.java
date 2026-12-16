package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Gore task 6, vaporization (Andy, 2026-11-29: "that ash effect should be a vaporization ability, caused by all 4 of
 * those attacks and anytime an energy based attack would overkill an enemy"). The parts of a body the blow hit are unmade into
 * ash, and its corpse is left without them ({@link #takes}). Its trunk burnt, or all of it, it's unmade where it stands: drawn crumbling over its death (the client's {@code Vaporized}: hands and feet first, then the
 * limbs, the trunk, the head last, each giving off grey ash that drifts and settles), and it leaves no corpse (its items
 * still drop). What vaporizes:
 * <ul>
 * <li>the four attacks, whatever the blow left over ({@link #strike} around their damage, and {@link #takes}): the Z Fighter
 * ki beams (the Ki Wave and the lineages' charged beams), the Void Arsenal's hits and the Sword of Damocles (a corrupted
 * Arsenal), Nadir's blows, and Smoke's Pyroclasm and Ash Storm lightning;</li>
 * <li>any energy attack ({@link #ENERGY}: ki, fire and sun magic, Darktide's Dawn, lightning) that overkills: its blow past
 * the health the body had left by {@link #OVERKILL_SHARE} of its whole health, at least {@link #OVERKILL_LEAST}.</li>
 * </ul>
 * A person (anything built like one with flesh on its bones, {@link #singes}) isn't unmade any more: the parts the blow hit
 * are singed down to bare, charred bone ({@link #SINGED}) and the rest stays flesh; its body falls and is left as any other
 * (one singed all through leaves Jaymo's Kitchen's charred skeleton). Beasts still crumble away as below.
 * It's a gib: the body is dead and never downed. Never Stoneborn; bosses only with {@code gore_bosses=true}
 * ({@link Dismember#gibsBoss}); anyone and any mob, animals too (one not built
 * like a person has its legs, then whatever its body is made of, crumble). A realm's ruler leaves their ashes in an urn where they fell (Andy: "Ash in an urn"), which
 * their people fetch home and bury as they would the body (Jaymo's Kingdoms' {@code AshUrns}).
 */
public final class Vaporize {
	/** Attacks of energy: ki, fire and sun magic, Darktide's Dawn, lightning ({@code data/jaymospowers/tags/damage_type/energy.json}). */
	public static final TagKey<DamageType> ENERGY = TagKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("energy"));
	/** An energy blow vaporizes when it goes past the health left by this share of the body's whole health, and at least this much. */
	public static final float OVERKILL_SHARE = 0.5F, OVERKILL_LEAST = 4.0F;
	/** How long the unmaking takes on screen (ticks): the body's death, as the game draws it. */
	public static final int TICKS = 20;
	/** On a body being unmade: the game time it began (synced to everyone, for the crumbling). */
	public static final AttachmentType<Long> VAPOR = AttachmentRegistry.create(JaymosPowers.id("vaporized"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** On a body being unmade, for Jaymo's Kitchen: no corpse is left ({@code Corpses#addNoCorpseZone}). */
	public static final String TAG = "jaymospowers_vaporized";
	/**
	 * Dege (2026-12-13): vaporizing a person "should singe off the flesh where hit, if per say, the waist up is all that is
	 * hit, the bottom half stays flesh and the area affected, is bare singed bone". On a person a killing blow vaporized: the
	 * parts it singed down to the bone ({@link Dismember}'s part bits, and {@link #SINGED_TRUNK}), synced to everyone for
	 * the client's {@code Bones}.
	 */
	public static final AttachmentType<Integer> SINGED = AttachmentRegistry.create(JaymosPowers.id("singed_parts"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** The trunk's bit in {@link #SINGED}. */
	public static final int SINGED_TRUNK = 32;
	/**
	 * The same, as a tag on the body ({@code jaymospowers_singed_<parts>}), so Jaymo's Kitchen's corpse keeps it in its look;
	 * a body singed all through carries {@link #SINGED_ALL_TAG} too, and Kitchen leaves its charred skeleton
	 * ({@code CharredBones}) in place of a corpse.
	 */
	public static final String SINGED_TAG = "jaymospowers_singed_", SINGED_ALL_TAG = "jaymospowers_singed_all";

	/** One of the four attacks is dealing its damage: who struck (nested strikes keep the outer one). */
	private static @Nullable LivingEntity striking;
	/** Each body's health as its latest blow began, and when (game time), for the overkill. */
	private static final Map<LivingEntity, float[]> HEALTH = new WeakHashMap<>();
	/** Bodies marked to be unmade, and when: one still alive a tick later (a totem saved it) is unmarked. */
	private static final Map<LivingEntity, Long> MARKED = new WeakHashMap<>();

	private Vaporize() {
	}

	public static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			HEALTH.put(entity, new float[] {entity.getHealth(), entity.level().getGameTime()});
			return true;
		});
		ServerTickEvents.END_SERVER_TICK.register(Vaporize::tick);
		// (a new life isn't being unmade, whatever the last one's tags said)
		net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> {
			newPlayer.removeTag(TAG);
			newPlayer.removeAttached(VAPOR);
			unsinge(newPlayer);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			HEALTH.clear();
			MARKED.clear();
			BEFORE.clear();
			zone = null;
			striking = null;
		});
		com.jaymospowers.power.web.KitchenCompat.noCorpseWhere(entity -> !(entity instanceof Mob) && entity.entityTags().contains(TAG));
	}

	/** Where a blow burns: everything within {@code radius} of the line {@code from} to {@code to} (a point: a ball). */
	public record Zone(Vec3 from, Vec3 to, double radius) {
		boolean covers(Vec3 point) {
			Vec3 along = this.to.subtract(this.from);
			double length = along.lengthSqr();
			double t = length < 1.0E-6 ? 0.0 : Mth.clamp(point.subtract(this.from).dot(along) / length, 0.0, 1.0);
			return point.distanceToSqr(this.from.add(along.scale(t))) <= this.radius * this.radius;
		}

		/** Whether its own line runs through {@code box} (a ball has none). */
		boolean through(LimbBoxes.Box box) {
			return this.from.distanceToSqr(this.to) > 1.0E-6 && box.clip(this.from, this.to) >= 0.0;
		}

		/** The share of {@code box} (a grid of points in it) it covers. */
		double share(LimbBoxes.Box box) {
			int in = 0;
			for (int x = -GRID; x <= GRID; x++) {
				for (int y = -GRID; y <= GRID; y++) {
					for (int z = -GRID; z <= GRID; z++) {
						// (the box without its slack: the flesh itself)
						Vec3 at = box.center();
						int[] step = {x, y, z};
						for (int i = 0; i < 3; i++) {
							at = at.add(box.axes()[i].scale(step[i] / (double) GRID * Math.max(0.02, box.half()[i] - LimbBoxes.SLACK)));
						}
						if (this.covers(at)) {
							in++;
						}
					}
				}
			}
			int side = GRID * 2 + 1;
			return in / (double) (side * side * side);
		}
	}

	private static final int GRID = 2;
	/**
	 * A part burns away when this share of it is in the blast (or the beam runs straight through it, save the trunk); a
	 * body in one piece (a slime, a bird) only when this share of it is.
	 */
	static final double PART_SHARE = 0.5, WHOLE_SHARE = 0.9;
	/** An energy blast or a bolt of lightning nobody said the size of burns this far (blocks). */
	static final double BLAST_REACH = 2.0, BOLT_REACH = 1.0;
	/** The trunk's bit in what a blow burns ({@link #touched}), beside {@link Dismember}'s parts. */
	private static final int TRUNK = SINGED_TRUNK;
	private static @Nullable Zone zone;
	/** What each body marked had lost before, in case it lives. */
	private static final Map<LivingEntity, Integer> BEFORE = new WeakHashMap<>();

	/** Deals {@code blow}, one of the four attacks', by {@code by}: whatever it kills is vaporized where it hit ({@link #takes}). */
	public static void strike(@Nullable LivingEntity by, Runnable blow) {
		strike(by, null, blow);
	}

	/** As {@link #strike(LivingEntity, Runnable)}, burning what's in {@code where}. */
	public static void strike(@Nullable LivingEntity by, @Nullable Zone where, Runnable blow) {
		LivingEntity outer = striking;
		Zone outerZone = zone;
		if (outer == null) {
			striking = by;
			zone = where;
		}
		try {
			blow.run();
		} finally {
			striking = outer;
			zone = outerZone;
		}
	}

	/**
	 * Whether the blow killing {@code target} ({@code source}, {@code amount} taken, {@code landed} on that part) vaporizes
	 * any of it. Called as the death is about to go through ({@code Downed}). Andy (2026-11-30): "I'd like the vaporization
	 * to only effect the limbs that it hits, I dont like the fact that nothing is left, If the blast were to engulf the
	 * entire body then so be it, it entirely gone". So the parts it hit go to ash and the corpse is left without them; with
	 * the trunk gone, the parts it missed fall where they were; with everything in it, nothing's left.
	 */
	public static boolean takes(LivingEntity target, DamageSource source, float amount, com.jaymospowers.core.wounds.@Nullable BodyPart landed) {
		if (!(target.level() instanceof ServerLevel level) || !(target instanceof Player || target instanceof Mob) || BlastGore.stone(target)
			|| !Dismember.gibsBoss(target) || target instanceof Player p && (p.isCreative() || p.isSpectator())) {
			return false;
		}
		if (!(striking != null || fourAttacks(source) || energyOverkill(target, source, amount))) {
			return false;
		}
		List<LimbBoxes.Box> boxes = boxes(target);
		int hit = touched(target, source, landed, boxes);
		if (hit == 0) {
			return false;
		}
		BEFORE.put(target, Dismember.missing(target));
		MARKED.put(target, level.getGameTime());
		for (LimbBoxes.Box box : boxes) {
			if ((hit & bit(box)) != 0) {
				ash(level, box);
			}
		}
		if (singes(target)) {
			// a person: the parts it hit are singed down to the bone, the rest left as they were, and the body falls
			int had = 0;
			for (LimbBoxes.Box box : boxes) {
				had |= bit(box);
			}
			target.setAttached(SINGED, hit);
			target.addTag(SINGED_TAG + hit);
			if ((had & ~hit) == 0) {
				target.addTag(SINGED_ALL_TAG);
			}
			if ((hit & TRUNK) != 0) {
				rulerAshes(target);
			}
			level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
			level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 1.0F, 0.7F);
			return true;
		}
		if ((hit & TRUNK) != 0) {
			// the trunk is gone, so there's no body: what the blast missed of it falls
			target.setAttached(VAPOR, level.getGameTime());
			target.addTag(TAG);
			// a realm's ruler leaves their ashes in an urn, for their people to bring home and bury (Jaymo's Kingdoms)
			rulerAshes(target);
			int left = 0;
			for (LimbBoxes.Box box : boxes) {
				left |= bit(box) & ~hit;
			}
			Dismember.burnAway(level, target, left, true);
		} else {
			Dismember.burnAway(level, target, hit, false);
		}
		level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
		level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.SOUL_ESCAPE.value(), SoundSource.HOSTILE, 1.0F, 0.7F);
		return true;
	}

	/**
	 * Who is singed to the bone rather than unmade: people and anything built like them with flesh on their bones (not a
	 * skeleton, which is bone already). Beasts still crumble away where they're hit.
	 */
	static boolean singes(LivingEntity target) {
		return Dismember.canLoseParts(target) && !LimbBoxes.of(target).isEmpty()
			&& !(target instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton);
	}

	/** {@code body} isn't singed any more (it lived, or it's a new life). */
	static void unsinge(LivingEntity body) {
		body.removeAttached(SINGED);
		for (String tag : List.copyOf(body.entityTags())) {
			if (tag.startsWith(SINGED_TAG)) {
				body.removeTag(tag);
			}
		}
	}

	private static int bit(LimbBoxes.Box box) {
		return box.part() == LimbBoxes.TORSO ? TRUNK : box.part();
	}

	/** The parts ({@link #TRUNK} too) the killing blow burns away. */
	private static int touched(LivingEntity target, DamageSource source, com.jaymospowers.core.wounds.@Nullable BodyPart landed,
		List<LimbBoxes.Box> boxes) {
		Zone where = zone;
		Vec3 from = source.getSourcePosition();
		if (where == null && source.is(DamageTypeTags.IS_LIGHTNING)) {
			where = new Zone(target.position(), target.position().add(0.0, target.getBbHeight(), 0.0), Math.max(BOLT_REACH, target.getBbWidth()));
		} else if (where == null && source.is(DamageTypeTags.IS_EXPLOSION) && from != null) {
			where = new Zone(from, from, BLAST_REACH);
		}
		int hit = 0, have = 0;
		for (LimbBoxes.Box box : boxes) {
			boolean trunk = box.part() == LimbBoxes.TORSO;
			have |= trunk ? 0 : box.part();
			if (where != null && (where.share(box) >= (boxes.size() == 1 ? WHOLE_SHARE : PART_SHARE) || !trunk && where.through(box))) {
				hit |= bit(box);
			}
		}
		if (where != null) {
			return hit;
		}
		// a blow (a void blade, Nadir's claws, a bolt): the one part it landed on, for the trunk the nearest that can come off
		int part = landed == null ? 0 : com.jaymospowers.core.wounds.Breaks.limb(landed);
		if (landed == com.jaymospowers.core.wounds.BodyPart.FRONT_LEGS) {
			part = target.getRandom().nextBoolean() ? Dismember.RIGHT_ARM : Dismember.LEFT_ARM;
		} else if (landed == com.jaymospowers.core.wounds.BodyPart.HIND_LEGS) {
			part = target.getRandom().nextBoolean() ? Dismember.RIGHT_LEG : Dismember.LEFT_LEG;
		} else if (part == 0 && source.getEntity() instanceof LivingEntity by) {
			Integer aimed = LimbBoxes.aimedPart(target, by.getEyePosition(), by.getLookAngle());
			part = aimed == null ? 0 : aimed;
		}
		return part & have;
	}

	/** {@code target}'s parts: a person's, a four-legged beast's, or else the one box it is. */
	private static List<LimbBoxes.Box> boxes(LivingEntity target) {
		List<LimbBoxes.Box> boxes = LimbBoxes.of(target);
		if (!boxes.isEmpty()) {
			return boxes;
		}
		boxes = new ArrayList<>();
		Vec3 right = Vec3.directionFromRotation(0.0F, target.yBodyRot + 90.0F), forward = Vec3.directionFromRotation(0.0F, target.yBodyRot);
		Vec3[] axes = {right, new Vec3(0.0, 1.0, 0.0), forward};
		Vec3 feet = target.position();
		double w = target.getBbWidth(), h = target.getBbHeight();
		if (Dismember.canLoseParts(target)
			|| com.jaymospowers.core.wounds.BodyPlan.of(target) != com.jaymospowers.core.wounds.BodyPlan.QUADRUPED) {
			boxes.add(box(LimbBoxes.TORSO, feet.add(0.0, h * 0.5, 0.0), axes, w * 0.5, h * 0.5, w * 0.5));
			return boxes;
		}
		int missing = Dismember.missing(target);
		boxes.add(box(LimbBoxes.TORSO, feet.add(0.0, h * 0.55, 0.0), axes, w * 0.33, h * 0.22, w * 0.6));
		if ((missing & Dismember.HEAD) == 0) {
			boxes.add(box(Dismember.HEAD, feet.add(forward.scale(w * 0.75)).add(0.0, h * 0.82, 0.0), axes, w * 0.2, h * 0.18, w * 0.25));
		}
		for (int part : new int[] {Dismember.RIGHT_ARM, Dismember.LEFT_ARM, Dismember.RIGHT_LEG, Dismember.LEFT_LEG}) {
			if ((missing & part) == 0) {
				double side = part == Dismember.RIGHT_ARM || part == Dismember.RIGHT_LEG ? 0.22 : -0.22;
				double along = (part & Dismember.ARMS) != 0 ? 0.42 : -0.42;
				boxes.add(box(part, feet.add(right.scale(w * side)).add(forward.scale(w * along)).add(0.0, h * 0.17, 0.0), axes,
					w * 0.11, h * 0.17, w * 0.11));
			}
		}
		return boxes;
	}

	private static LimbBoxes.Box box(int part, Vec3 at, Vec3[] axes, double x, double y, double z) {
		return new LimbBoxes.Box(part, at, axes, new double[] {x + LimbBoxes.SLACK, y + LimbBoxes.SLACK, z + LimbBoxes.SLACK});
	}

	/** A part going to ash: grey flakes where it was, drifting down, and a little smoke. */
	private static void ash(ServerLevel level, LimbBoxes.Box box) {
		double up = box.half()[1] * 0.6, out = Math.max(box.half()[0], box.half()[2]) * 0.6;
		Vec3 at = box.center();
		level.sendParticles(ParticleTypes.ASH, at.x, at.y, at.z, 40, out, up, out, 0.02);
		level.sendParticles(ParticleTypes.WHITE_ASH, at.x, at.y, at.z, 24, out, up, out, 0.02);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 10, out, up, out, 0.01);
	}

	/** Whether any of {@code entity} was vaporized by the blow that's killing it. */
	static boolean burnt(LivingEntity entity) {
		return MARKED.containsKey(entity);
	}

	/** Whether {@code entity} is being unmade (marked as it died). */
	public static boolean vaporizing(Entity entity) {
		return entity.hasAttached(VAPOR);
	}

	/**
	 * The four attacks known by their blow alone, without {@link #strike}: a Void Arsenal weapon in corrupted hands
	 * ({@code ArsenalVoid#voidWeaponHit}), and Nadir's own blows (struck by hand in Nadir's body).
	 */
	private static boolean fourAttacks(DamageSource source) {
		if (com.jaymospowers.power.arsenal.ArsenalVoid.voidWeaponHit(source)) {
			return true;
		}
		return source.getEntity() instanceof Player player && source.getDirectEntity() == player
			&& com.jaymospowers.power.xenoform.XenoformState.form(player) instanceof com.jaymospowers.power.xenoform.forms.Nadir;
	}

	/** An energy attack's killing blow, gone far past the health {@code target} had left as it began. */
	private static boolean energyOverkill(LivingEntity target, DamageSource source, float amount) {
		if (!source.is(ENERGY)) {
			return false;
		}
		float[] before = HEALTH.get(target);
		float left = before != null && (long) before[1] == target.level().getGameTime() ? before[0] : 0.0F;
		return amount - left >= Math.max(OVERKILL_LEAST, target.getMaxHealth() * OVERKILL_SHARE);
	}

	/** A realm's ruler (Jaymo's Kingdoms, by name): an urn of their ashes stands where they fell ({@code AshUrns#fell}). */
	private static void rulerAshes(LivingEntity target) {
		com.jaymospowers.compat.KingdomsCompat.call("AshUrns", "fell", new Class<?>[] {Entity.class}, Boolean.FALSE, target);
	}

	/** As {@link #strike}, for a blow whose answer (whether it landed) the caller needs. */
	public static boolean strikes(@Nullable LivingEntity by, java.util.function.BooleanSupplier blow) {
		boolean[] landed = new boolean[1];
		strike(by, () -> landed[0] = blow.getAsBoolean());
		return landed[0];
	}

	/** A body marked but still alive a tick on (a totem, or another mod's save) isn't being unmade after all. */
	private static void tick(MinecraftServer server) {
		if (MARKED.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<LivingEntity, Long>> it = MARKED.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<LivingEntity, Long> e = it.next();
			LivingEntity body = e.getKey();
			if (body.isRemoved() || body.level().getGameTime() - e.getValue() < 1) {
				if (body.isRemoved()) {
					it.remove();
				}
				continue;
			}
			if (body.isAlive()) {
				body.removeAttached(VAPOR);
				body.removeTag(TAG);
				unsinge(body);
				Dismember.unburn(body, BEFORE.getOrDefault(body, 0));
			}
			BEFORE.remove(body);
			it.remove();
		}
	}
}
