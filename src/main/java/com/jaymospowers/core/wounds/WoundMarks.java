package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Fractures;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Cruor picks (2026-11-12, ideas only: Cruor is All Rights Reserved): a hit leaves a mark that says what made it,
 * where it landed. A blade leaves a cut, claws and teeth a raking of three, an arrow or a bolt a puncture, a blunt blow, a
 * fist, a fall or a slam a bruise, a blast a peppering of small cuts over several parts. Each mark sits on the part the
 * hit was routed to ({@link Wounds}) and on the side it came from (fire, lightning and ki leave a scorch), is synced to everyone and drawn into the skin by the
 * client's {@code WoundMarksLayer}, fades as it ages ({@link Kind#life}), and goes once the part has mended whole.
 * <p>
 * A fresh cut or puncture drips a few drops for a while ({@link #DRIP_TICKS}), more seldom as it closes; the deep cuts
 * that really bleed are {@link Bleeding}'s and already run on their own. (Andy, 2026-12-07, clip "constant bleeding, no bleed
 * after bandaging": blood kept dripping off him with nothing bleeding on his body, and on after he was bandaged.) So it's
 * only a few drops, {@link #DRIP_TICKS} is short, and once any of the body is bandaged or dressed none of its marks drip.
 */
public final class WoundMarks {
	/** The kinds of mark, and how long each lasts at most (ticks). */
	public enum Kind {
		CUT(12000), CLAW(12000), STAB(12000), BRUISE(7200), BLAST(9600), SCORCH(9600), HOLE(12000);

		public final int life;

		Kind(int life) {
			this.life = life;
		}
	}

	/** Which side of a part a mark is on: the front, the body's right, its back, its left. */
	public static final int FRONT = 0, RIGHT = 1, BACK = 2, LEFT = 3;
	/** A body keeps this many marks at most (the oldest go first). */
	public static final int MOST = 10;
	/** A hit must take at least this much (health points) to mark: every hit that lands at all (Andy: "every hit"). */
	public static final float MARK_FROM = 0.01F;
	/** Burning leaves a scorch no oftener than this on one body (ticks), so a body on fire isn't covered in a turn. */
	public static final int SCORCH_GAP = 60;
	/** Z Fighters' ki, which scorches as fire and lightning do. */
	static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> KI = net.minecraft.resources.ResourceKey.create(
		net.minecraft.core.registries.Registries.DAMAGE_TYPE, JaymosPowers.id("zfighter_ki"));
	/** A blast marks this many parts at most. */
	public static final int BLAST_PARTS = 3;
	/** A fresh cut drips for this long (ticks): at first about every {@link #DRIP_EVERY_FIRST} ticks, by the end every {@link #DRIP_EVERY_LAST}. */
	public static final int DRIP_TICKS = 200, DRIP_EVERY_FIRST = 30, DRIP_EVERY_LAST = 140;
	/** Marks on a part that has mended this whole (share) go, once they're this old (ticks). */
	public static final float MENDED = 0.995F;
	public static final int MENDED_AGE = 600;
	/** How often the server tidies marks (ticks). */
	static final int TIDY_EVERY = 20;
	/** A mark whose part has healed further than its age shows is moved on to match once it is this much of its life ahead. */
	static final float HEAL_STEP = 0.1F;
	/** A mark's part must have been hurt at least this much (share) for its healing to be measured. */
	static final float HEAL_MEASURED_FROM = 0.1F;
	/** A bullet's exit hole sits this far (of 255) from the entry across and down, at most. */
	static final int EXIT_STRAY = 40;

	/**
	 * One mark. {@code shape} packs, from the bottom: the part (its {@link BodyPart#ordinal()}, 4 bits), the kind (3), the
	 * side (2), where on that side across and down (8 and 8, 0 to 255) and its angle (8, 0 to 255 for a half turn), and 16
	 * bits of seed for its own small shape, then its depth ({@link CutDepth}, 2 bits), whether it is a bullet's exit hole
	 * (1) and how hurt its part was when it was made (4 bits, 0 whole to 15 gone: what its healing is measured against),
	 * and whether a silver or hot blade seared it ({@link com.jaymospowers.combat.SilverSear}, {@link com.jaymospowers.combat.FireSear}, 1 bit).
	 * {@code laid} is the game time it was made.
	 */
	public record Mark(long shape, long laid) {
		public static final StreamCodec<io.netty.buffer.ByteBuf, Mark> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_LONG, Mark::shape, ByteBufCodecs.VAR_LONG, Mark::laid, Mark::new);

		public static Mark of(BodyPart part, Kind kind, int side, int across, int down, int angle, int seed, long laid) {
			long s = part.ordinal() & 0xF | (long) (kind.ordinal() & 0x7) << 4 | (long) (side & 0x3) << 7 | (long) (across & 0xFF) << 9
				| (long) (down & 0xFF) << 17 | (long) (angle & 0xFF) << 25 | (long) (seed & 0xFFFF) << 33;
			return new Mark(s, laid);
		}

		/** This mark with its depth ({@link CutDepth}), whether it is an exit hole, and how hurt the part was (0 to 1). */
		public Mark with(int depth, boolean exit, float hurt) {
			long s = this.shape & ~(0x3L << 49 | 0x1L << 51 | 0xFL << 52);
			s |= (long) (depth & 0x3) << 49 | (exit ? 1L << 51 : 0L) | (long) Mth.clamp(Math.round(hurt * 15.0F), 0, 15) << 52;
			return new Mark(s, this.laid);
		}

		/** This mark, seared by silver or a hot blade (charred, glowing hot for a while, and it doesn't drip). */
		public Mark seared() {
			return new Mark(this.shape | 1L << 56, this.laid);
		}

		public boolean isSeared() {
			return (this.shape >> 56 & 0x1) != 0;
		}

		/** This mark as if it were made at {@code when}. */
		public Mark laidAt(long when) {
			return new Mark(this.shape, when);
		}

		public int depth() {
			return (int) (this.shape >> 49 & 0x3);
		}

		/** Whether it is a bullet's exit hole: bigger and ragged, on the far side. */
		public boolean exit() {
			return (this.shape >> 51 & 0x1) != 0;
		}

		/** How hurt its part was when it was made, 0 to 1. */
		public float hurt() {
			return (this.shape >> 52 & 0xF) / 15.0F;
		}

		public BodyPart part() {
			int i = (int) (this.shape & 0xF);
			BodyPart[] all = BodyPart.values();
			return i < all.length ? all[i] : BodyPart.BODY;
		}

		public Kind kind() {
			int i = (int) (this.shape >> 4 & 0x7);
			Kind[] all = Kind.values();
			return i < all.length ? all[i] : Kind.BRUISE;
		}

		public int side() {
			return (int) (this.shape >> 7 & 0x3);
		}

		/** Across and down the side, 0 to 1. */
		public float across() {
			return (this.shape >> 9 & 0xFF) / 255.0F;
		}

		public float down() {
			return (this.shape >> 17 & 0xFF) / 255.0F;
		}

		/** Its angle (radians, 0 to pi). */
		public float angle() {
			return (this.shape >> 25 & 0xFF) / 255.0F * Mth.PI;
		}

		public int seed() {
			return (int) (this.shape >> 33 & 0xFFFF);
		}

		/** How far through its life it is at {@code now} (0 fresh, 1 gone). */
		public float age(long now) {
			return Mth.clamp((now - this.laid) / (float) this.kind().life, 0.0F, 1.0F);
		}
	}

	/** A mark saved with a corpse ({@link #CORPSE_MARKS}). */
	static final com.mojang.serialization.Codec<Mark> CODEC = com.mojang.serialization.codecs.RecordCodecBuilder.create(i -> i.group(
		com.mojang.serialization.Codec.LONG.fieldOf("shape").forGetter(Mark::shape),
		com.mojang.serialization.Codec.LONG.fieldOf("laid").forGetter(Mark::laid)).apply(i, Mark::new));

	/**
	 * The marks a body died with, kept by its corpse (Jaymo's Kitchen's, handed over in {@code Bloodied.toCorpse}): the dead
	 * don't heal, so each is held as it was when it died ({@link #toCorpse}: its {@code laid} is ticks before the death, a
	 * number at or below 0, so its age at game time 0 is its age at death). Saved with the corpse and synced, so the blood
	 * on it still runs from where it was cut ({@code WoundBlood}).
	 */
	public static final AttachmentType<List<Mark>> CORPSE_MARKS = AttachmentRegistry.create(JaymosPowers.id("corpse_wound_marks"),
		builder -> builder.persistent(CODEC.listOf()).syncWith(Mark.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	/** {@code dead}'s marks go with its new body {@code corpse}, held as they were at the death (see {@link #CORPSE_MARKS}). */
	public static void toCorpse(Entity dead, Entity corpse) {
		List<Mark> marks = marks(dead);
		if (marks.isEmpty()) {
			return;
		}
		long now = dead.level().getGameTime();
		List<Mark> held = new ArrayList<>(marks.size());
		for (Mark mark : marks) {
			held.add(mark.laidAt(Math.min(0L, mark.laid() - now)));
		}
		corpse.setAttached(CORPSE_MARKS, List.copyOf(held));
	}

	/** The marks a corpse (or anything) died with, as {@link #CORPSE_MARKS} holds them; empty if none. */
	public static List<Mark> corpseMarks(Entity corpse) {
		List<Mark> marks = corpse.getAttached(CORPSE_MARKS);
		return marks == null ? List.of() : marks;
	}

	/** On every marked body, synced to everyone near it. Not saved: marks are gone after a restart, as blood coats are. */
	public static final AttachmentType<List<Mark>> MARKS = AttachmentRegistry.create(JaymosPowers.id("wound_marks"),
		builder -> builder.syncWith(Mark.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	/** The bodies carrying marks (to tidy and drip). */
	private static final Map<LivingEntity, Boolean> MARKED = Collections.synchronizedMap(new WeakHashMap<>());
	/** When each marked body next drips. */
	private static final Map<LivingEntity, Long> NEXT_DRIP = new WeakHashMap<>();

	private WoundMarks() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(WoundMarks::tick);
	}

	public static List<Mark> marks(Entity body) {
		List<Mark> marks = body.getAttached(MARKS);
		return marks == null ? List.of() : marks;
	}

	/** From {@link Wounds}: {@code victim} took {@code loss} from {@code source}, routed to {@code landed}. */
	static void onHit(LivingEntity victim, BodyPlan plan, DamageSource source, @Nullable BodyPart landed, float loss) {
		if (loss < MARK_FROM || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		Kind kind = kind(source);
		// (Andy: marks show "on everyone, mobs and players, humanoid and otherwise": a bloodless body, a skeleton or a
		// golem, takes them too, drawn as chips and cracks in place of blood, and never drips)
		if (kind == null) {
			return;
		}
		RandomSource random = victim.getRandom();
		long now = level.getGameTime();
		if (kind == Kind.SCORCH) {
			for (Mark mark : marks(victim)) {
				if (mark.kind() == Kind.SCORCH && now - mark.laid() < SCORCH_GAP) {
					return;
				}
			}
		}
		int side = side(victim, source.getSourcePosition(), random);
		// a blade's depth, and the line of the swing that made a cut
		int depth = CutDepth.NORMAL, angle = -1;
		// (a silver blade into what silver burns, or a hot blade into what fire burns: the cut is seared along the same line)
		boolean seared = kind == Kind.CUT
			&& (com.jaymospowers.combat.SilverSear.sears(victim, source) || com.jaymospowers.combat.FireSear.sears(victim, source));
		if (kind == Kind.CUT) {
			depth = CutDepth.of(level, source.getWeaponItem());
			if (source.getEntity() instanceof LivingEntity attacker) {
				angle = SwingCuts.angle(attacker, now);
			}
		}
		List<Mark> marks = new ArrayList<>(marks(victim));
		if (kind == Kind.BLAST) {
			List<BodyPart> parts = new ArrayList<>();
			for (int i = 0; i < plan.size(); i++) {
				parts.add(plan.part(i));
			}
			Collections.shuffle(parts, new java.util.Random(random.nextLong()));
			for (int i = 0; i < Math.min(BLAST_PARTS, parts.size()); i++) {
				marks.add(make(victim, parts.get(i), kind, side, random, now, depth, -1, false, -1, -1));
			}
		} else {
			BodyPart part = landed != null && plan.index(landed) >= 0 ? landed : BodyPart.BODY;
			Mark entry = make(victim, part, kind, side, random, now, depth, angle, false, -1, -1);
			if (seared) {
				entry = entry.seared();
			}
			marks.add(entry);
			if (kind == Kind.HOLE) {
				// the bullet's way out: the far side of the same part, a little off the entry
				int across = Mth.clamp(Math.round(entry.across() * 255.0F) + random.nextInt(2 * EXIT_STRAY + 1) - EXIT_STRAY, 40, 215);
				int down = Mth.clamp(Math.round(entry.down() * 255.0F) + random.nextInt(2 * EXIT_STRAY + 1) - EXIT_STRAY, 30, 225);
				marks.add(make(victim, part, kind, (side + 2) & 3, random, now, depth, -1, true, across, down));
			}
			if (kind == Kind.CUT || kind == Kind.CLAW) {
				// (cuts on one limb add up, and may tear it off)
				CutTotals.add(victim, plan, landed, loss, depth, source, now);
			}
		}
		while (marks.size() > MOST) {
			marks.remove(0);
		}
		victim.setAttached(MARKS, List.copyOf(marks));
		MARKED.put(victim, Boolean.TRUE);
	}

	/** A mark on {@code part} of {@code victim}; {@code angle}, {@code across} and {@code down} (0 to 255) are picked at random when under 0. */
	private static Mark make(LivingEntity victim, BodyPart part, Kind kind, int side, RandomSource random, long now, int depth, int angle, boolean exit,
		int across, int down) {
		// (kept off the very edges of the side, so the mark isn't cut in half by a seam)
		if (across < 0) {
			across = 40 + random.nextInt(176);
		}
		if (down < 0) {
			down = 30 + random.nextInt(196);
		}
		if (angle < 0) {
			angle = random.nextInt(256);
		}
		return Mark.of(part, kind, side, across, down, angle, random.nextInt(65536), now).with(depth, exit, 1.0F - Wounds.fraction(victim, part));
	}

	/** What a hit from {@code source} marks, or null for one that leaves none (magic, drowning, hunger). */
	static @Nullable Kind kind(DamageSource source) {
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			return Kind.BLAST;
		}
		// (Andy's pick: fire, lightning and ki leave scorch marks)
		if (source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypes.LIGHTNING_BOLT) || source.is(KI)) {
			return Kind.SCORCH;
		}
		if (source.is(DamageTypeTags.IS_PROJECTILE)) {
			// a bullet leaves a hole in and a bigger one out; an arrow or bolt a puncture
			return source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile shot && BladeBlood.bullet(shot) ? Kind.HOLE : Kind.STAB;
		}
		if (source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.FLY_INTO_WALL) || source.is(DamageTypes.FALLING_BLOCK)
			|| source.is(DamageTypes.FALLING_ANVIL)) {
			return Kind.BRUISE;
		}
		if (source.is(DamageTypes.CACTUS) || source.is(DamageTypes.SWEET_BERRY_BUSH) || source.is(DamageTypes.STALAGMITE)) {
			return Kind.STAB;
		}
		Entity by = source.getEntity();
		if (!(by instanceof LivingEntity attacker) || source.getDirectEntity() != attacker) {
			return null;
		}
		ItemStack weapon = source.getWeaponItem();
		if (weapon != null && !weapon.isEmpty()) {
			if (Dismember.blade(weapon)) {
				return Kind.CUT;
			}
			return Kind.BRUISE;
		}
		// bare: a person's fists bruise; a beast's claws and teeth rake
		return attacker instanceof Player || Fractures.blunt(attacker.getMainHandItem()) || humanoid(attacker) ? Kind.BRUISE : Kind.CLAW;
	}

	private static boolean humanoid(LivingEntity body) {
		return BodyPlan.of(body) == BodyPlan.HUMANOID;
	}

	/** Which side of {@code victim} a hit from {@code from} lands on. */
	static int side(LivingEntity victim, @Nullable Vec3 from, RandomSource random) {
		if (from == null) {
			return random.nextInt(4);
		}
		double dx = from.x - victim.getX(), dz = from.z - victim.getZ();
		if (dx * dx + dz * dz < 1.0E-4) {
			return random.nextInt(4);
		}
		// the way the hit came from, against the way the body faces
		float toward = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
		float rel = Mth.wrapDegrees(toward - victim.yBodyRot);
		if (Math.abs(rel) <= 45.0F) {
			return FRONT;
		}
		if (Math.abs(rel) >= 135.0F) {
			return BACK;
		}
		return rel > 0.0F ? LEFT : RIGHT;
	}

	private static void tick(MinecraftServer server) {
		if (MARKED.isEmpty() || server.getTickCount() % 2 != 0) {
			return;
		}
		boolean tidy = server.getTickCount() % TIDY_EVERY == 0;
		List<LivingEntity> bodies;
		synchronized (MARKED) {
			bodies = new ArrayList<>(MARKED.keySet());
		}
		for (LivingEntity body : bodies) {
			if (body.isRemoved() || !(body.level() instanceof ServerLevel level)) {
				MARKED.remove(body);
				continue;
			}
			List<Mark> marks = marks(body);
			if (marks.isEmpty()) {
				MARKED.remove(body);
				continue;
			}
			long now = level.getGameTime();
			if (tidy) {
				List<Mark> kept = new ArrayList<>(marks.size());
				boolean moved = false;
				for (Mark mark : marks) {
					// a mark closes as its part heals: moved on to where its part's healing puts it, if that is further than its age
					if (body.isAlive() && mark.hurt() >= HEAL_MEASURED_FROM && Wounds.plan(body) != null && Wounds.plan(body).index(mark.part()) >= 0) {
						float heal = Mth.clamp(1.0F - (1.0F - Wounds.fraction(body, mark.part())) / mark.hurt(), 0.0F, 1.0F);
						if (heal > mark.age(now) + HEAL_STEP) {
							mark = mark.laidAt(now - (long) (heal * mark.kind().life));
							moved = true;
						}
					}
					boolean old = now - mark.laid() >= mark.kind().life;
					boolean mended = now - mark.laid() >= MENDED_AGE && body.isAlive() && Wounds.plan(body) != null
						&& Wounds.plan(body).index(mark.part()) >= 0 && Wounds.fraction(body, mark.part()) >= MENDED;
					if (!old && !mended) {
						kept.add(mark);
					}
				}
				if (kept.size() != marks.size() || moved) {
					if (kept.isEmpty()) {
						body.removeAttached(MARKS);
						MARKED.remove(body);
						continue;
					}
					body.setAttached(MARKS, List.copyOf(kept));
					marks = kept;
				}
			}
			if (body.isAlive() && !Downed.isDowned(body)) {
				drip(level, body, marks, now);
			}
		}
	}

	/** The freshest open cut or puncture (not a seared one) not already bleeding properly drips, more seldom as it closes; a bandaged body never does. */
	private static void drip(ServerLevel level, LivingEntity body, List<Mark> marks, long now) {
		if (BladeBlood.color(body) == BladeBlood.NO_BLOOD || (Bleeding.bandaged(body) | Bleeding.wrapped(body)) != 0) {
			NEXT_DRIP.remove(body);
			return;
		}
		Long next = NEXT_DRIP.get(body);
		if (next != null && now < next) {
			return;
		}
		Mark fresh = null;
		for (Mark mark : marks) {
			Kind kind = mark.kind();
			if ((kind == Kind.CUT || kind == Kind.CLAW || kind == Kind.STAB || kind == Kind.HOLE) && !mark.isSeared() && now - mark.laid() < DRIP_TICKS
				&& ((Bleeding.bleeding(body) | Bleeding.bandaged(body) | Bleeding.wrapped(body)) & Breaks.bit(mark.part())) == 0
				&& (fresh == null || mark.laid() > fresh.laid())) {
				fresh = mark;
			}
		}
		if (fresh == null) {
			NEXT_DRIP.remove(body);
			return;
		}
		float t = (now - fresh.laid()) / (float) DRIP_TICKS;
		int every = Math.round(Mth.lerp(t, DRIP_EVERY_FIRST, DRIP_EVERY_LAST));
		NEXT_DRIP.put(body, now + every + body.getRandom().nextInt(Math.max(1, every / 2)));
		if (next == null) {
			// (the hit itself already sprayed: the first drip waits its turn)
			return;
		}
		double y = switch (fresh.part()) {
			case HEAD -> 0.85;
			case BODY, LEFT_ARM, RIGHT_ARM, WINGS -> 0.6;
			case LEFT_FOOT, RIGHT_FOOT -> 0.08;
			default -> 0.3;
		};
		BladeBlood.drip(level, body, y, false);
	}
}
