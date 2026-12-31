package com.jaymoskingdoms.starlight.boss;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Gatekeeper's spells from the time he steps out himself (step 5 of docs/Gatekeeper-Plan.md; Andy's picks): Four Images, Kneel, Shackles, Force
 * Cage, Vortex, Levitation, Life Siphon, Hellfire, Gatekeeper Storm and Domination. He has five of the ten in any one fight ({@link #has}), so no two
 * are alike. Each shows where it'll land first, and what it leaves behind him goes on by itself ({@link #tick}).
 *
 * <p>Four of them hold whoever they catch, and so do his tendrils. A hold lasts {@link #HELD} ticks, there's never a second while one's on, and none
 * for {@link #HOLD_REST} after it ({@link #mayHold}). Held, they can still strike, guard and eat.
 *
 * <p>The seven he keeps for his last stages are in {@link GatekeeperLastSpells}: they're drawn, and hold somebody, by the same rules.
 */
public final class GatekeeperSpells {
	static final int IMAGES = TheGatekeeper.IMAGES, KNEEL = TheGatekeeper.KNEEL, SHACKLES = TheGatekeeper.SHACKLES, CAGE = TheGatekeeper.CAGE, VORTEX = TheGatekeeper.VORTEX,
		LEVITATE = TheGatekeeper.LEVITATE, SIPHON = TheGatekeeper.SIPHON, HELLFIRE = TheGatekeeper.HELLFIRE, TEMPEST = TheGatekeeper.TEMPEST, DOMINATE = TheGatekeeper.DOMINATE;
	/** Those that hold somebody, of which he has two, and the rest, of which he has three. */
	static final List<Integer> HOLDS = List.of(KNEEL, SHACKLES, CAGE, LEVITATE), OTHERS = List.of(IMAGES, VORTEX, SIPHON, HELLFIRE, TEMPEST, DOMINATE);
	private static final int HOLDS_DRAWN = 2, OTHERS_DRAWN = 3;
	/** From the black wreath's suit on: one of the three that stop somebody, and these two. As the Kingslayer, two more. */
	static final List<Integer> STOPS = List.of(TheGatekeeper.STASIS, TheGatekeeper.EDICT, TheGatekeeper.PETRIFY), LASTS = List.of(TheGatekeeper.RAY, TheGatekeeper.UNMAKE),
		KINGS = List.of(TheGatekeeper.GODSUN, TheGatekeeper.ASCEND);
	/** How long after one of those seven till there can be another (ticks). */
	static final int LAST_REST = 140;
	/** How long anything holds somebody, and how long after it till something may again (ticks). */
	static final int HELD = 30, HOLD_REST = 200;
	private static final Identifier HOLD_ID = JaymosKingdoms.id("gatekeeper_hold"), GROWN_ID = JaymosKingdoms.id("gatekeeper_ascension");
	static final TagKey<EntityType<?>> BOSSES = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("c", "bosses"));
	private static final int GOLD = 0xE8C76A, IRON = 0x8A90A8, CAGED = 0x7FB4FF, LIFTS = 0xC9A8FF, WHIRLS = 0x5A3FB8, BLOOD = 0xD8324A, SOULFIRE = 0x4FE0E8, TEMPESTS = 0xC47BFF;

	private final TheGatekeeper g;
	/** Which he has in this fight (a bit for each, from {@link #IMAGES} up; 0: not drawn yet). */
	int drawn;
	/** Whom something holds, and how long till something may again. */
	final List<Hold> held = new ArrayList<>();
	int holdRest;
	/** What he's left lying about: places something will come down on, and what burns or whirls there. */
	final List<Mark> marks = new ArrayList<>();
	final List<Ground> grounds = new ArrayList<>();
	/** How many more times his own storm is still to choose places. */
	int tempestLeft;
	/** His three images, and the monsters he's turned on his foe (till when, his age then). */
	final List<GatekeeperImage> images = new ArrayList<>();
	final List<Mob> turned = new ArrayList<>();
	private int turnedUntil;
	/** Whether a blow has reached him since he began to siphon. */
	boolean struck;
	/** How long till he may cast another of his last seven. */
	int lastRest;
	/** Since when he's been grown (his age then; negative: he isn't), and how far he is just now (0 to 1). */
	private int grownAt = -1;
	private double grown;

	GatekeeperSpells(TheGatekeeper g) {
		this.g = g;
	}

	/** Somebody held: till when (his age then), and what's done as it lets them go. */
	record Hold(LivingEntity who, int kind, int until) {
	}

	/** A place something comes down on at {@code when} (his age then), taking whoever's within {@code radius} of it. */
	record Mark(Vec3 at, double radius, int when, BiConsumer<ServerLevel, Mark> comes) {
	}

	/** Ground that goes on burning, or whirling, till {@code until} (his age then). */
	record Ground(Vec3 at, int kind, int until) {
	}

	static List<TheGatekeeper.Move> moves() {
		return List.of(new Images(), new Kneel(), new Shackles(), new Cage(), new Vortex(), new Levitate(), new Siphon(), new Hellfire(), new Tempest(), new Dominate());
	}

	// ---- which he has ----

	void draws(RandomSource random) {
		this.drawn = 0;
		this.draws(random, HOLDS, HOLDS_DRAWN);
		this.draws(random, OTHERS, OTHERS_DRAWN);
		this.drawsLast(random);
	}

	private void drawsLast(RandomSource random) {
		this.draws(random, STOPS, 1);
		LASTS.forEach(spell -> this.drawn |= bit(spell));
		KINGS.forEach(spell -> this.drawn |= bit(spell));
	}

	private void draws(RandomSource random, List<Integer> from, int count) {
		List<Integer> left = new ArrayList<>(from);
		for (int i = 0; i < count; i++) {
			this.drawn |= bit(left.remove(random.nextInt(left.size())));
		}
	}

	static int bit(int spell) {
		return 1 << spell - IMAGES;
	}

	/** Whether he can cast {@code spell} at all in this fight: only in earnest, and once it's himself. */
	boolean has(int spell) {
		int from = KINGS.contains(spell) ? TheGatekeeper.KING : spell >= TheGatekeeper.RAY ? TheGatekeeper.THIRD : TheGatekeeper.SECOND;
		if (!this.g.earnest() || !this.g.unmasked || this.g.stage() < from) {
			return false;
		}
		if (this.drawn == 0) {
			this.draws(this.g.getRandom());
		} else if ((this.drawn & bit(TheGatekeeper.RAY)) == 0) {
			// (a fight begun before he had these)
			this.drawsLast(this.g.getRandom());
		}
		return (this.drawn & bit(spell)) != 0;
	}

	// ---- holding somebody ----

	boolean mayHold() {
		return this.holdRest <= 0 && this.held.isEmpty();
	}

	/** His tendrils have somebody for {@code ticks}: that's a hold like the others. */
	void holds(int ticks) {
		this.holdRest = Math.max(this.holdRest, ticks + HOLD_REST);
	}

	void hold(LivingEntity who, int kind) {
		if (!who.isAlive() || this.held.stream().anyMatch(h -> h.who() == who)) {
			return;
		}
		this.held.add(new Hold(who, kind, this.g.tickCount + HELD));
		this.holds(HELD);
		pins(who, true);
		who.stopRiding();
		who.setDeltaMovement(kind == LEVITATE ? new Vec3(0.0, 0.42, 0.0) : Vec3.ZERO);
		who.syncVelocity = true;
		if (kind == LEVITATE) {
			who.addEffect(new MobEffectInstance(MobEffects.LEVITATION, HELD - 4, 2, false, false, true), this.g);
		}
	}

	private static void pins(LivingEntity who, boolean on) {
		for (Holder<Attribute> attribute : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH)) {
			AttributeInstance instance = who.getAttribute(attribute);
			if (instance != null) {
				instance.removeModifier(HOLD_ID);
				if (on) {
					instance.addTransientModifier(new AttributeModifier(HOLD_ID, -1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
				}
			}
		}
	}

	/** Whether something of his holds {@code who}. */
	static boolean pinned(LivingEntity who) {
		AttributeInstance speed = who.getAttribute(Attributes.MOVEMENT_SPEED);
		return speed != null && speed.getModifier(HOLD_ID) != null;
	}

	private void lets(ServerLevel level, Hold hold, boolean ends) {
		LivingEntity who = hold.who();
		pins(who, false);
		who.removeEffect(MobEffects.LEVITATION);
		if (!ends || !who.isAlive() || who.level() != level) {
			return;
		}
		if (hold.kind() == LEVITATE) {
			// thrown down, and hurt by that and not by the fall as well
			who.setDeltaMovement(0.0, -1.5, 0.0);
			who.syncVelocity = true;
			who.resetFallDistance();
			who.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 8, 0, false, false, false), this.g);
			this.hurts(level, who, 6.0F);
			Fx.ring(level, who.position().add(0.0, 0.1, 0.0), 2.0F, LIFTS);
			sound(level, who.position(), SoundEvents.MACE_SMASH_GROUND, 1.0F, 0.7F);
		} else if (hold.kind() == CAGE) {
			Fx.blast(level, who.getBoundingBox().getCenter(), 1.6F, CAGED);
			this.hurts(level, who, 6.0F);
			sound(level, who.position(), SoundEvents.GLASS_BREAK, 1.2F, 0.7F);
		} else {
			GatekeeperLastSpells.lets(this, level, who, hold.kind());
		}
	}

	private void held(ServerLevel level) {
		if (this.holdRest > 0) {
			this.holdRest--;
		}
		for (Hold hold : List.copyOf(this.held)) {
			LivingEntity who = hold.who();
			if (this.g.tickCount >= hold.until() || !who.isAlive() || who.level() != level) {
				this.held.remove(hold);
				this.lets(level, hold, true);
				continue;
			}
			who.resetFallDistance();
			int left = hold.until() - this.g.tickCount;
			if (hold.kind() != LEVITATE && left % 5 == 0) {
				// (whatever they were doing when it took them)
				who.setDeltaMovement(0.0, Math.min(0.0, who.getDeltaMovement().y), 0.0);
				who.syncVelocity = true;
			}
			if (left % 10 == 0) {
				Vec3 at = who.position();
				if (hold.kind() == SHACKLES) {
					chains(level, at, 11);
				} else if (hold.kind() == CAGE) {
					cage(level, at, 12);
				} else if (hold.kind() >= TheGatekeeper.RAY) {
					GatekeeperLastSpells.held(level, who, hold.kind());
				} else {
					Fx.ring(level, who.getBoundingBox().getCenter(), 1.1F, hold.kind() == KNEEL ? GOLD : LIFTS);
				}
			}
		}
	}

	/** Four chains from the ground up to who stands there. */
	private static void chains(ServerLevel level, Vec3 at, int ticks) {
		for (int i = 0; i < 4; i++) {
			double turn = (45.0 + i * 90.0) * Mth.DEG_TO_RAD;
			Fx.beam(level, at.add(Math.cos(turn) * 1.7, 0.05, Math.sin(turn) * 1.7), at.add(Math.cos(turn) * 0.25, 1.1, Math.sin(turn) * 0.25), 0.05F, IRON, ticks);
		}
	}

	/** Eight bars round {@code at}, and a ring at top and bottom. */
	private static void cage(ServerLevel level, Vec3 at, int ticks) {
		for (int i = 0; i < 8; i++) {
			double turn = i * 45.0 * Mth.DEG_TO_RAD;
			Vec3 foot = at.add(Math.cos(turn) * 1.1, 0.0, Math.sin(turn) * 1.1);
			Fx.beam(level, foot, foot.add(0.0, 2.4, 0.0), 0.04F, CAGED, ticks);
		}
		Fx.sigil(level, at.add(0.0, 0.05, 0.0), 1.2F, CAGED, ticks);
	}

	// ---- what goes on by itself ----

	/** (Server) each tick of a fight. */
	void tick(ServerLevel level) {
		int move = this.g.behaviorState();
		if (move == TheGatekeeper.UNMASK || move == TheGatekeeper.WREATHE || move == TheGatekeeper.CROWN) {
			this.calms(level);
			return;
		}
		if (this.lastRest > 0) {
			this.lastRest--;
		}
		this.grows();
		this.held(level);
		if (this.tempestLeft > 0 && this.g.tickCount % Tempest.EVERY == 0) {
			this.tempestLeft--;
			for (int i = 0; i < 2; i++) {
				this.rains(level);
			}
		}
		for (Mark mark : List.copyOf(this.marks)) {
			// (a blow of theirs in answer can end it all half way through)
			if (this.g.tickCount >= mark.when() && this.marks.remove(mark)) {
				mark.comes().accept(level, mark);
			}
		}
		for (Ground ground : List.copyOf(this.grounds)) {
			if (!this.grounds.contains(ground)) {
				continue;
			}
			if (this.g.tickCount >= ground.until()) {
				this.grounds.remove(ground);
			}
			if (ground.kind() == HELLFIRE) {
				this.burns(level, ground);
			} else if (ground.kind() == VORTEX) {
				this.whirls(level, ground);
			} else {
				GatekeeperLastSpells.goesOn(this.g, level, ground);
			}
		}
		this.images.removeIf(i -> i.isRemoved() || !i.isAlive());
		this.commands(level);
	}

	/** It's all over, at once. */
	void calms(@Nullable ServerLevel level) {
		this.looses();
		this.marks.clear();
		this.grounds.clear();
		this.tempestLeft = 0;
		this.images.forEach(i -> i.shatters(level));
		this.images.clear();
		this.frees();
		this.shrinks();
	}

	/** Everybody he holds goes free, and no worse for it. */
	void looses() {
		for (Hold hold : List.copyOf(this.held)) {
			pins(hold.who(), false);
			hold.who().removeEffect(MobEffects.LEVITATION);
		}
		this.held.clear();
	}

	/** The fight's done: next time he has others. */
	void ends(@Nullable ServerLevel level) {
		this.calms(level);
		this.drawn = 0;
		this.holdRest = 0;
		this.lastRest = 0;
	}

	// ---- grown ----

	/** Whether his Ascension is on him: then he can't turn a blow aside. */
	boolean ascended() {
		return this.grownAt >= 0;
	}

	void ascends() {
		this.grownAt = this.g.tickCount;
	}

	/** Up to his height, and back down as it ends. */
	private void grows() {
		if (this.grownAt < 0) {
			return;
		}
		int been = this.g.tickCount - this.grownAt, left = GatekeeperLastSpells.GROWN - been;
		if (left <= 0) {
			this.shrinks();
			return;
		}
		double to = Math.min(1.0, Math.min((been + 1) / (double) GatekeeperLastSpells.GROWS, left / (double) GatekeeperLastSpells.GROWS));
		if (to != this.grown) {
			this.grown = to;
			this.sizes(Attributes.SCALE, GatekeeperLastSpells.TALLER * to);
			this.sizes(Attributes.ATTACK_DAMAGE, GatekeeperLastSpells.HARDER * to);
		}
	}

	private void shrinks() {
		if (this.grownAt >= 0) {
			this.grownAt = -1;
			this.grown = 0.0;
			this.sizes(Attributes.SCALE, 0.0);
			this.sizes(Attributes.ATTACK_DAMAGE, 0.0);
		}
	}

	private void sizes(Holder<Attribute> attribute, double by) {
		AttributeInstance instance = this.g.getAttribute(attribute);
		if (instance != null) {
			instance.removeModifier(GROWN_ID);
			if (by > 0.0) {
				instance.addTransientModifier(new AttributeModifier(GROWN_ID, by, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
	}

	boolean hurts(ServerLevel level, LivingEntity who, float amount) {
		return who.hurtServer(level, level.damageSources().mobAttack(this.g), amount);
	}

	List<LivingEntity> within(ServerLevel level, Vec3 at, double radius) {
		return this.g.foes(level, new AABB(at, at).inflate(radius, 2.6, radius)).stream().filter(e -> e.position().subtract(at).horizontalDistance() <= radius).toList();
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, sound, SoundSource.HOSTILE, volume, pitch);
	}

	/** The ground at {@code x}, {@code z} near his own height (null: none, or a wall). */
	private @Nullable Vec3 ground(ServerLevel level, double x, double z) {
		Vec3 from = new Vec3(x, this.g.getY() + 3.5, z);
		BlockHitResult hit = level.clip(new ClipContext(from, from.subtract(0.0, 10.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this.g));
		return hit.getType() == HitResult.Type.MISS || hit.isInside() ? null : hit.getLocation();
	}

	/** One stroke of his own storm, anywhere round him. */
	void rains(ServerLevel level) {
		double turn = this.g.getRandom().nextDouble() * Math.PI * 2.0, far = 2.5 + Math.sqrt(this.g.getRandom().nextDouble()) * (Tempest.RANGE - 2.5);
		Vec3 at = this.ground(level, this.g.getX() + Math.cos(turn) * far, this.g.getZ() + Math.sin(turn) * far);
		if (at != null) {
			this.g.marksStrike(level, at, TEMPESTS);
		}
	}

	private void burns(ServerLevel level, Ground ground) {
		int left = ground.until() - this.g.tickCount;
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, ground.at().x, ground.at().y + 0.15, ground.at().z, 3, Hellfire.RADIUS * 0.45, 0.1, Hellfire.RADIUS * 0.45, 0.01);
		if (left % 10 == 0) {
			for (LivingEntity e : this.within(level, ground.at(), Hellfire.RADIUS)) {
				if (e.hurtServer(level, level.damageSources().inFire(), Hellfire.BURNS)) {
					e.igniteForSeconds(2.0F);
				}
			}
		}
	}

	private void whirls(ServerLevel level, Ground ground) {
		int left = ground.until() - this.g.tickCount;
		Vec3 at = ground.at();
		if (left <= 0) {
			Fx.blast(level, at.add(0.0, 0.8, 0.0), (float) Vortex.BURSTS, WHIRLS);
			Fx.ring(level, at.add(0.0, 0.1, 0.0), (float) Vortex.BURSTS, WHIRLS);
			sound(level, at, SoundEvents.WARDEN_SONIC_BOOM, 1.0F, 0.8F);
			for (LivingEntity e : this.within(level, at, Vortex.BURSTS)) {
				if (this.hurts(level, e, Vortex.HURTS)) {
					StarlightBoss.shove(e, new Vec3(0.0, 0.5, 0.0));
					e.syncVelocity = true;
				}
			}
			return;
		}
		if (left % 4 == 0) {
			for (LivingEntity e : this.within(level, at, Vortex.REACH)) {
				Vec3 to = at.subtract(e.position()), flat = new Vec3(to.x, 0.0, to.z);
				if (flat.length() > 0.6) {
					// (on top of how they're going themselves: a run still gets them out)
					Vec3 going = e.getKnownMovement();
					e.setDeltaMovement(going.x * 0.9 + flat.normalize().x * Vortex.PULLS, Math.min(0.1, going.y), going.z * 0.9 + flat.normalize().z * Vortex.PULLS);
					e.syncVelocity = true;
				}
			}
		}
		double turn = this.g.tickCount * 0.6;
		for (int i = 0; i < 2; i++) {
			double a = turn + i * Math.PI, far = Vortex.REACH * (0.35 + 0.6 * (left % 12) / 12.0);
			level.sendParticles(Fx.mote(WHIRLS, 1.1F), at.x + Math.cos(a) * far, at.y + 0.3, at.z + Math.sin(a) * far, 1, 0.05, 0.1, 0.05, 0.0);
		}
	}

	// ---- monsters he's turned ----

	/** Whether his Domination can reach {@code m}: a wild monster. Never a pet, a guard, a villager, one that fights on anybody's side, or a great foe. */
	static boolean reaches(Mob m) {
		if (!m.isAlive() || !(m instanceof Enemy) || m instanceof StarlightBoss || m.is(BOSSES) || m.isNoAi() || m.hasCustomName() || m instanceof OwnableEntity o && o.getOwnerReference() != null) {
			return false;
		}
		String side = Comrades.side(m);
		return side.startsWith("t:") || side.equals("illager");
	}

	private List<Mob> near(ServerLevel level) {
		return level.getEntitiesOfClass(Mob.class, this.g.getBoundingBox().inflate(Dominate.RANGE), m -> reaches(m) && m.distanceTo(this.g) <= Dominate.RANGE).stream()
			.sorted(Comparator.comparingDouble(m -> m.distanceToSqr(this.g))).limit(Dominate.MOST).toList();
	}

	/** Every monster a Gatekeeper has turned just now, and which one's it is. */
	private static final Map<Mob, TheGatekeeper> TURNED = new WeakHashMap<>();

	/** (From {@code ThrallTargetMixin}) One he's turned goes for nobody but his foe, whoever else it would pick by itself. */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		TheGatekeeper his = TURNED.isEmpty() || !(attacker instanceof Mob) ? null : TURNED.get(attacker);
		return his != null && !his.isRemoved() && his.getTarget() != null && his.getTarget() != target;
	}

	/** Those he's turned keep at his foe. */
	private void commands(ServerLevel level) {
		if (this.turned.isEmpty() || this.g.tickCount % 10 != 0) {
			return;
		}
		if (this.g.tickCount >= this.turnedUntil) {
			this.frees();
			return;
		}
		this.turned.removeIf(m -> {
			boolean gone = !m.isAlive() || m.level() != level;
			if (gone) {
				TURNED.remove(m);
			}
			return gone;
		});
		LivingEntity foe = this.g.getTarget();
		for (Mob m : this.turned) {
			if (foe != null && m.getTarget() != foe) {
				m.setTarget(foe);
			}
			level.sendParticles(Fx.mote(LIFTS, 0.9F), m.getX(), m.getY() + m.getBbHeight() + 0.3, m.getZ(), 2, 0.15, 0.05, 0.15, 0.0);
		}
	}

	private void frees() {
		this.turned.forEach(m -> {
			TURNED.remove(m);
			m.setTarget(null);
			m.removeEffect(MobEffects.GLOWING);
		});
		this.turned.clear();
	}

	// ---- the spells ----

	/** One of his spells: only in a fight he has it for, with his hands empty and its name told. His last seven come before anything else he could do, but never close together. */
	abstract static class Spell extends TheGatekeeper.Move {
		private final String name;

		Spell(int id, String name, int duration, int cooldown) {
			super(id, id >= TheGatekeeper.RAY ? 0 : 1, duration, cooldown);
			this.name = name;
		}

		@Override
		public final boolean canStart(TheGatekeeper g, boolean rested) {
			LivingEntity target = g.getTarget();
			return rested && target != null && g.spells.has(this.id) && (this.id < TheGatekeeper.RAY || g.spells.lastRest <= 0) && this.may(g, target);
		}

		abstract boolean may(TheGatekeeper g, LivingEntity target);

		@Override
		public void onStart(TheGatekeeper g) {
			g.hold(ItemStack.EMPTY, ItemStack.EMPTY);
			g.names(this.name);
			if (this.id >= TheGatekeeper.RAY) {
				g.spells.lastRest = this.duration + LAST_REST;
			}
			if (g.level() instanceof ServerLevel level) {
				this.begins(g, level);
			}
		}

		void begins(TheGatekeeper g, ServerLevel level) {
		}

		@Override
		public final void tick(TheGatekeeper g) {
			if (this.follows(g.behaviorTicks())) {
				face(g);
			}
			if (g.level() instanceof ServerLevel level) {
				this.casts(g, level, g.behaviorTicks());
			}
		}

		/** Whether he still turns to his foe, {@code t} ticks into it. */
		boolean follows(int t) {
			return true;
		}

		abstract void casts(TheGatekeeper g, ServerLevel level, int t);
	}

	/** Three images of him step out round his foe, and he's any one of the four. Whichever is struck breaks; only his spells are real. */
	private static final class Images extends Spell {
		static final int OUT = 18;

		Images() {
			super(IMAGES, "four_images", 34, 900);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.spells.images.isEmpty() && !g.spells.ascended() && g.onGround() && g.reaches(16) && g.hasLineOfSight(target);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.ILLUSIONER_PREPARE_MIRROR, 1.4F, 0.7F);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			LivingEntity target = g.getTarget();
			if (t != OUT || target == null) {
				return;
			}
			Vec3 from = g.position().subtract(target.position());
			double far = Mth.clamp(from.horizontalDistance(), 3.5, 7.0), facing = Math.atan2(from.z, from.x);
			List<Vec3> places = new ArrayList<>();
			for (int i = 0; i < 4; i++) {
				Vec3 at = room(g, level, target.position(), facing + i * Math.PI / 2.0, far);
				if (at != null) {
					places.add(at);
				}
			}
			if (places.size() < 2) {
				return;
			}
			Vec3 own = places.remove(g.getRandom().nextInt(places.size()));
			TheGatekeeper.steps(level, g.position());
			g.teleportTo(own.x, own.y, own.z);
			TheGatekeeper.steps(level, own);
			for (Vec3 at : places) {
				GatekeeperImage image = StarlightBosses.GATEKEEPER_IMAGE.create(level, EntitySpawnReason.EVENT);
				if (image != null) {
					image.of(g, at);
					level.addFreshEntity(image);
					g.spells.images.add(image);
					TheGatekeeper.steps(level, at);
				}
			}
		}

		private static @Nullable Vec3 room(TheGatekeeper g, ServerLevel level, Vec3 middle, double turn, double far) {
			for (int up : new int[] {0, 1, -1, 2, -2, 3, -3}) {
				Vec3 at = middle.add(Math.cos(turn) * far, up, Math.sin(turn) * far);
				AABB box = g.getBoundingBox().move(at.subtract(g.position())).deflate(0.01);
				if (level.noCollision(g, box) && !level.noCollision(g, box.move(0.0, -1.0, 0.0))) {
					return at;
				}
			}
			return null;
		}
	}

	/** He tells them to kneel. Out of his ring, or out of his sight, it isn't said to them. */
	private static final class Kneel extends Spell {
		static final int SAID = 26;
		static final double RANGE = 9.0;

		Kneel() {
			super(KNEEL, "kneel", SAID + 16, 520);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.spells.mayHold() && g.reaches(RANGE - 2.0) && g.hasLineOfSight(target);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.ELDER_GUARDIAN_CURSE, 0.55F, 0.7F);
			Fx.sigil(level, g.position().add(0.0, 0.06, 0.0), (float) RANGE, GOLD, SAID);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (t != SAID) {
				return;
			}
			Fx.ring(level, g.position().add(0.0, 0.1, 0.0), (float) RANGE, GOLD);
			g.playSound(SoundEvents.RAVAGER_ROAR, 0.8F, 0.6F);
			g.playSound(SoundEvents.ANVIL_LAND, 0.6F, 0.5F);
			for (LivingEntity e : g.foes(level, g.getBoundingBox().inflate(RANGE))) {
				if (g.distanceTo(e) <= RANGE && g.hasLineOfSight(e) && g.spells.hurts(level, e, 4.0F)) {
					g.spells.hold(e, KNEEL);
					if (e instanceof ServerPlayer player) {
						player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gatekeeper.kneel"));
					}
				}
			}
		}
	}

	/** A spell that marks where somebody stands, and a moment later takes whoever is still there. */
	abstract static class Snare extends Spell {
		static final int OUT = 14, WARNS = 16;
		private final double radius;
		private final int color, warns;

		Snare(int id, String name, int cooldown, double radius, int color) {
			this(id, name, cooldown, radius, color, WARNS);
		}

		/** One that's shown for {@code warns} ticks. */
		Snare(int id, String name, int cooldown, double radius, int color, int warns) {
			super(id, name, OUT + warns + 6, cooldown);
			this.radius = radius;
			this.color = color;
			this.warns = warns;
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.spells.mayHold() && g.reaches(12) && g.hasLineOfSight(target);
		}

		/** Whom it's for. */
		List<LivingEntity> under(TheGatekeeper g, ServerLevel level) {
			LivingEntity target = g.getTarget();
			return target == null ? List.of() : List.of(target);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (t != OUT) {
				return;
			}
			for (LivingEntity e : this.under(g, level)) {
				Vec3 at = TheGatekeeper.under(level, e);
				Fx.sigil(level, at.add(0.0, 0.06, 0.0), (float) this.radius, this.color, this.warns);
				sound(level, at, SoundEvents.EVOKER_PREPARE_ATTACK, 1.0F, 1.2F);
				g.spells.marks.add(new Mark(at, this.radius, g.tickCount + this.warns, (l, mark) -> this.comes(g, l, mark)));
			}
		}

		void comes(TheGatekeeper g, ServerLevel level, Mark mark) {
			this.shows(level, mark.at());
			for (LivingEntity e : g.spells.within(level, mark.at(), mark.radius())) {
				this.takes(g, level, e);
			}
		}

		abstract void shows(ServerLevel level, Vec3 at);

		abstract void takes(TheGatekeeper g, ServerLevel level, LivingEntity e);
	}

	/** Chains come up under his foe, and under anybody else near him. */
	private static final class Shackles extends Snare {
		/** Whether they hold, or only bite: his tendrils had somebody a moment ago, and that was hold enough. */
		private boolean grips;

		Shackles() {
			super(SHACKLES, "shackles", 440, 1.6, IRON);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			this.grips = g.spells.mayHold();
		}

		@Override
		List<LivingEntity> under(TheGatekeeper g, ServerLevel level) {
			return g.foes(level, g.getBoundingBox().inflate(12.0)).stream().filter(e -> e == g.getTarget() || g.distanceTo(e) <= 8.0F).limit(8).toList();
		}

		@Override
		void shows(ServerLevel level, Vec3 at) {
			chains(level, at, 8);
			sound(level, at, SoundEvents.CHAIN_PLACE, 1.6F, 0.5F);
		}

		@Override
		void takes(TheGatekeeper g, ServerLevel level, LivingEntity e) {
			if (g.spells.hurts(level, e, 5.0F) && this.grips) {
				g.spells.hold(e, SHACKLES);
			}
		}
	}

	/** Bars close round his foe, and break on them as they go. */
	private static final class Cage extends Snare {
		Cage() {
			super(CAGE, "force_cage", 440, 1.8, CAGED);
		}

		@Override
		void shows(ServerLevel level, Vec3 at) {
			cage(level, at, 10);
			sound(level, at, SoundEvents.IRON_DOOR_CLOSE, 1.4F, 0.5F);
		}

		@Override
		void takes(TheGatekeeper g, ServerLevel level, LivingEntity e) {
			g.spells.hold(e, CAGE);
		}
	}

	/** Whoever is still on the mark goes up, and is thrown down. */
	private static final class Levitate extends Snare {
		Levitate() {
			super(LEVITATE, "levitation", 480, 2.0, LIFTS);
		}

		@Override
		void shows(ServerLevel level, Vec3 at) {
			Fx.beam(level, at, at.add(0.0, 6.0, 0.0), 0.5F, LIFTS, 10);
			sound(level, at, SoundEvents.SHULKER_SHOOT, 1.4F, 0.5F);
		}

		@Override
		void takes(TheGatekeeper g, ServerLevel level, LivingEntity e) {
			g.spells.hold(e, LEVITATE);
		}
	}

	/** A whirl in the ground where his foe stood that draws everybody in, and bursts. A run gets them out of it. */
	private static final class Vortex extends Spell {
		static final int OUT = 16, TICKS = 70;
		static final double REACH = 7.0, BURSTS = 3.0, PULLS = 0.2;
		static final float HURTS = 10.0F;

		Vortex() {
			super(VORTEX, "vortex", OUT + 18, 540);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.reaches(18) && g.hasLineOfSight(target);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			LivingEntity target = g.getTarget();
			if (t != OUT || target == null) {
				return;
			}
			Vec3 at = TheGatekeeper.under(level, target);
			g.spells.grounds.add(new Ground(at, VORTEX, g.tickCount + TICKS));
			Fx.pool(level, at.add(0.0, 0.05, 0.0), (float) REACH, WHIRLS, TICKS);
			Fx.sigil(level, at.add(0.0, 0.07, 0.0), (float) BURSTS, WHIRLS, TICKS);
			sound(level, at, SoundEvents.PORTAL_TRIGGER, 0.6F, 0.6F);
		}
	}

	/** He draws his foe's life out along a red line, till they get away from him, out of his sight, or strike him. */
	private static final class Siphon extends Spell {
		static final int FROM = 12, TICKS = 60, EVERY = 10;
		static final double RANGE = 11.0;
		static final float TAKES = 2.0F, GIVES = 6.0F;

		Siphon() {
			super(SIPHON, "life_siphon", FROM + TICKS, 500);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.reaches(RANGE - 3.0) && g.hasLineOfSight(target);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.spells.struck = false;
			g.playSound(SoundEvents.SOUL_ESCAPE.value(), 1.6F, 0.6F);
		}

		@Override
		public boolean canContinue(TheGatekeeper g) {
			LivingEntity target = g.getTarget();
			return target != null && !g.spells.struck && g.distanceTo(target) <= RANGE && g.hasLineOfSight(target);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			LivingEntity target = g.getTarget();
			if (t < FROM || t % EVERY != FROM % EVERY || target == null) {
				return;
			}
			Vec3 chest = target.getBoundingBox().getCenter();
			Fx.beam(level, chest, g.chest(), 0.07F, BLOOD, EVERY + 1);
			level.sendParticles(Fx.mote(BLOOD, 1.0F), chest.x, chest.y, chest.z, 5, 0.2, 0.3, 0.2, 0.02);
			if (t > FROM && g.spells.hurts(level, target, TAKES)) {
				g.mends(GIVES);
			}
		}
	}

	/** A ball of soul fire lobbed to where his foe stands. It bursts there, and the ground burns a while. It sets no block alight. */
	private static final class Hellfire extends Spell {
		static final int OUT = 14, FLIES = 18, TICKS = 100;
		static final double RADIUS = 2.6;
		static final float HURTS = 9.0F, BURNS = 2.0F;
		private @Nullable Vec3 from, to;

		Hellfire() {
			super(HELLFIRE, "hellfire", OUT + FLIES + 4, 320);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.reaches(26) && !g.reaches(4) && g.hasLineOfSight(target);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			this.to = null;
			g.playSound(SoundEvents.BLAZE_AMBIENT, 1.2F, 0.6F);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			LivingEntity target = g.getTarget();
			if (t == OUT && target != null) {
				this.from = g.chest().add(0.0, 0.6, 0.0);
				this.to = TheGatekeeper.under(level, target);
				Fx.sigil(level, this.to.add(0.0, 0.06, 0.0), (float) RADIUS, SOULFIRE, FLIES);
				g.playSound(SoundEvents.BLAZE_SHOOT, 1.4F, 0.6F);
				g.spells.marks.add(new Mark(this.to, RADIUS, g.tickCount + FLIES, (l, mark) -> lands(g, l, mark)));
			}
			if (this.to != null && this.from != null && t >= OUT && t < OUT + FLIES) {
				double p = (t - OUT) / (double) FLIES;
				Vec3 at = this.from.lerp(this.to, p).add(0.0, Math.sin(p * Math.PI) * 2.5, 0.0);
				Fx.orb(level, at, 0.35F, SOULFIRE, 3);
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, at.x, at.y, at.z, 3, 0.08, 0.08, 0.08, 0.01);
			}
		}

		private static void lands(TheGatekeeper g, ServerLevel level, Mark mark) {
			Fx.blast(level, mark.at().add(0.0, 0.4, 0.0), (float) RADIUS, SOULFIRE);
			Fx.pool(level, mark.at().add(0.0, 0.05, 0.0), (float) RADIUS, SOULFIRE, TICKS);
			sound(level, mark.at(), SoundEvents.GENERIC_EXPLODE.value(), 1.0F, 1.2F);
			for (LivingEntity e : g.spells.within(level, mark.at(), RADIUS)) {
				g.spells.hurts(level, e, HURTS);
			}
			g.spells.grounds.add(new Ground(mark.at(), HELLFIRE, g.tickCount + TICKS));
		}
	}

	/** Lightning all round him, two places at a time, each marked first. It isn't aimed: watch the ground. */
	private static final class Tempest extends Spell {
		static final int OUT = 20, EVERY = 7, TIMES = 14;
		static final double RANGE = 14.0;

		Tempest() {
			super(TEMPEST, "gatekeeper_storm", OUT + 18, 680);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.stormLeft <= 0 && g.strikes.isEmpty() && g.reaches(RANGE);
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.TRIDENT_THUNDER.value(), 1.2F, 0.6F);
			Fx.sigil(level, g.position().add(0.0, 0.06, 0.0), (float) RANGE, TEMPESTS, OUT);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (t == OUT) {
				g.spells.tempestLeft = TIMES;
			}
		}
	}

	/** Wild monsters near are turned on his foe for a while. */
	private static final class Dominate extends Spell {
		static final int OUT = 20, TICKS = 300, MOST = 5;
		static final double RANGE = 17.0;

		Dominate() {
			super(DOMINATE, "domination", OUT + 16, 720);
		}

		@Override
		boolean may(TheGatekeeper g, LivingEntity target) {
			return g.spells.turned.isEmpty() && g.level() instanceof ServerLevel level && !g.spells.near(level).isEmpty();
		}

		@Override
		void begins(TheGatekeeper g, ServerLevel level) {
			g.playSound(SoundEvents.EVOKER_PREPARE_WOLOLO, 1.6F, 0.5F);
		}

		@Override
		void casts(TheGatekeeper g, ServerLevel level, int t) {
			if (t != OUT) {
				return;
			}
			Fx.ring(level, g.position().add(0.0, 0.1, 0.0), (float) RANGE, LIFTS);
			g.playSound(SoundEvents.BELL_BLOCK, 1.2F, 0.5F);
			g.spells.turned.addAll(g.spells.near(level));
			g.spells.turnedUntil = g.tickCount + TICKS;
			for (Mob m : g.spells.turned) {
				TURNED.put(m, g);
				m.addEffect(new MobEffectInstance(MobEffects.GLOWING, TICKS, 0, false, false, false), g);
				m.setTarget(g.getTarget());
			}
		}
	}
}
