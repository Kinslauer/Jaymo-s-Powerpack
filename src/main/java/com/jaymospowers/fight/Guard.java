package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The guard on the new core (Andy's pick h3, 2026-12-25): "A block happens only if the blade really hits the raised weapon
 * or shield. A blow that comes round the guard, or under the shield, lands. A perfect parry is a clash at the start of
 * your guard".
 *
 * <p>A raised guard is a pose ({@link GuardStance}); the server lays it on the body and keeps the weapon's own line. A
 * blow of the core's is stopped where its edge's sweep meets that line ({@link BladeSweep}); a plain mob's, which has no
 * blade drawn, comes as a straight blow from its striking height at the same height on you, and an arrow along its flight
 * ({@link #plain}). Inside {@link #PARRY_TICKS} of the raise it's a parry: the attacker is thrown back as from a clash
 * lost, and your next stroke lands harder. With nothing in hand both forearms guard, as a boxer's do. Attack with the guard up shoves (Cleave's guard bash).
 *
 * <p>Modules: {@code guard}, {@code parry}, {@code guard_bash}.
 */
public final class Guard {
	/** Ticks from the raise a blow is parried in; a raise this soon after an unused one can't parry (no mashing). */
	static final int PARRY_TICKS = 8, EAGER_TICKS = 12;
	static final int HEAVY_PARRY_TICKS = 2, ASIDE_TICKS = 30;
	/** How many steps a monster's limb is followed in. */
	private static final int LIMB_STEPS = 4;
	/** How near (blocks) the guarding weapon a blade, a plain blow or an arrow has to pass to be met. */
	static final double BLADE_GAP = 0.36, BLOW_GAP = 0.54, ARROW_GAP = 0.36;
	/** The same for a bare forearm: little more than its own thickness and the blade's, so there's a way round it ({@link Footing#cover} more for a Solmeri's). */
	static final double ARM_GAP = 0.13;
	/** Ticks past the moment a blade would reach the body that it's still met by the guard, if it is about to be. */
	static final int LENIENCE = 1;
	/** A plain mob strikes from this share of its own height. */
	static final double STRIKE_HEIGHT = 0.7;
	/** The haft behind the hands guards as well as the head before them (blocks). */
	static final float HAFT_BEHIND = 0.75F;
	/** How far past a fist's middle its knuckles still guard (pixels). */
	private static final float KNUCKLES = 2.0F;
	/** How much of its speed a guarding fighter keeps. */
	static final double PACE = 0.65;
	/** A recovery this many ticks old gives way to a held guard. */
	static final int FROM_RECOVERY = 5;
	/** A parry's shove, how long a mob reels, and how long your next stroke is the harder for it (ticks). */
	static final double PARRY_SHOVE = 0.55;
	static final int REEL_TICKS = 25, RIPOSTE_TICKS = 30;
	/** The guard bash (Cleave's): reach, half its cone (cosine), push and its floor against knockback resistance, ticks between two. */
	static final double BASH_REACH = 2.5, BASH_CONE = Math.cos(Math.toRadians(45.0)), BASH_PUSH = 0.8, BASH_FLOOR = 0.35;
	static final int BASH_COOLDOWN = 40;

	/** Hears of a parry: who parried, whose blow (null for an arrow, or a blow with nobody behind it), and whether it was a perfect one. */
	@FunctionalInterface
	public interface Parry {
		void parried(ServerPlayer player, @Nullable LivingEntity attacker, boolean perfect);
	}

	/**
	 * Every parry a player makes, on the server, whatever made it: a weapon, a shield, bare arms, or a power's own guard
	 * ({@link #cue}). Jaymo's Kingdoms listens by name ({@code PowersCompat.onParry}).
	 */
	public static final net.fabricmc.fabric.api.event.Event<Parry> PARRIED = net.fabricmc.fabric.api.event.EventFactory.createArrayBacked(Parry.class,
		listeners -> (player, attacker, perfect) -> {
			for (Parry listener : listeners) {
				listener.parried(player, attacker, perfect);
			}
		});

	/** A power's own guard parried a blow this one had no part in: {@link #PARRIED} tells of it. */
	public static void cue(ServerPlayer player, @Nullable LivingEntity attacker, boolean perfect) {
		PARRIED.invoker().parried(player, attacker, perfect);
	}

	private static final Identifier SLOWED = JaymosPowers.id("guard_pace");
	private static final Map<LivingEntity, Guard> LIVE = new IdentityHashMap<>();

	final LivingEntity owner;
	/** Held up by its owner (it comes up when the hands are free), and up now. */
	boolean held, up;
	/** Whether this guard is held with a shield (rather than a weapon), and which hand holds it. */
	boolean shield;
	@Nullable InteractionHand shieldHand;
	GuardStance stance = GuardStance.MIDDLE, before = GuardStance.MIDDLE;
	/** The owner's ticks when it was raised, last stepped, let down and last bashed. */
	int asideUntil, raised, stepped, lowered = -1000, bashed = -1000, riposteUntil = -1000;
	/** Whether this raise can parry, and whether it did. */
	boolean fresh, parried;
	private final BodyRig rig = new BodyRig();
	private final float[] pose = new float[BodyClips.CHANNELS];

	private Guard(LivingEntity owner) {
		this.owner = owner;
	}

	static void init() {
		if (!FightModules.GUARD) {
			if (FightModules.SWINGS) {
				ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !MonsterBlows.met(entity, source, amount));
			}
			return;
		}
		PayloadTypeRegistry.serverboundPlay().register(Hold.TYPE, Hold.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(State.TYPE, State.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Hold.TYPE, (payload, context) -> hold(context.player(), payload.up(), stance(payload.stance())));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> LIVE.clear());
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !MonsterBlows.met(entity, source, amount) && !plain(entity, source, amount));
	}

	private static GuardStance stance(int index) {
		GuardStance[] all = GuardStance.values();
		return index >= 0 && index < all.length ? all[index] : GuardStance.MIDDLE;
	}

	/** Holds {@code entity}'s guard up on {@code stance}, or lets it down. It comes up once its hands are free. For players and folk alike. */
	public static void hold(LivingEntity entity, boolean up, GuardStance stance) {
		if (!FightModules.GUARD) {
			return;
		}
		Guard guard = up ? LIVE.computeIfAbsent(entity, Guard::new) : LIVE.get(entity);
		if (guard == null) {
			return;
		}
		guard.held = up;
		boolean shielding = FightModules.shieldsOn() && Shields.hand(entity) != null;
		GuardStance to;
		if (shielding) {
			to = Shields.clampStance(stance);
		} else {
			Style style = Fists.style(entity);
			to = style != null && stance.fits(style) ? stance : GuardStance.MIDDLE;
		}
		if (up && to != guard.stance) {
			guard.before = guard.stance;
			guard.stance = to;
			guard.stepped = entity.tickCount;
			if (guard.up) {
				guard.send(Event.NONE);
			}
		}
	}

	/** {@code entity}'s guard, if it's up. */
	static @Nullable Guard up(LivingEntity entity) {
		Guard guard = LIVE.get(entity);
		return guard != null && guard.up ? guard : null;
	}

	/** {@code entity}'s guard, if it's up and finished raising (shields take {@link Shields.Kind#raiseTicks}). */
	static @Nullable Guard active(LivingEntity entity) {
		Guard guard = up(entity);
		return guard != null && guard.ready() ? guard : null;
	}

	/** Whether this guard has finished raising and can stop blows. */
	boolean ready() {
		if (!this.up) {
			return false;
		}
		if (!this.shield) {
			return true;
		}
		Shields.Kind kind = shieldKind();
		return kind != null && this.owner.tickCount - this.raised >= kind.raiseTicks;
	}

	/** The shield kind currently held up, or null if not shielding. */
	Shields.@Nullable Kind shieldKind() {
		if (!this.shield || this.shieldHand == null) {
			return null;
		}
		return Shields.kind(this.owner.getItemInHand(this.shieldHand));
	}

	/** Whether {@code entity} has a guard up on the new core. */
	public static boolean guards(LivingEntity entity) {
		return up(entity) != null;
	}

	/** Whether {@code entity} is holding a shield up on the new core. */
	public static boolean shielding(LivingEntity entity) {
		Guard guard = up(entity);
		return guard != null && guard.shield;
	}

	/** A click to attack with the guard up: true if it was a guard or shield bash. Otherwise the guard gives way to the stroke. */
	static boolean attack(LivingEntity owner) {
		Guard guard = up(owner);
		if (guard == null || Stagger.reeling(owner) || !owner.isAlive() || owner.isSpectator()) {
			return false;
		}
		if (Ripostes.ready(owner) && Fists.style(owner) != null) {
			guard.lower();
			return false;
		}
		int since = owner.tickCount - guard.bashed;
		boolean canBash = guard.shield ? FightModules.shieldBashOn() : FightModules.GUARD_BASH;
		if (canBash && (since >= BASH_COOLDOWN || since < GuardStance.BASH)) {
			if (since >= BASH_COOLDOWN) {
				guard.bashed = owner.tickCount;
				guard.send(Event.BASH);
			}
			return true;
		}
		if (guard.shield && !Swing.fights(owner.getMainHandItem())) {
			return true;
		}
		guard.lower();
		return false;
	}

	/** How much harder {@code owner}'s next stroke lands for a parry just made (and uses it up). */
	static float riposte(LivingEntity owner) {
		Guard guard = LIVE.get(owner);
		if (guard == null || owner.tickCount > guard.riposteUntil) {
			return 1.0F;
		}
		guard.riposteUntil = -1000;
		return BladeSweep.WIN_BONUS;
	}

	static void tickAll() {
		if (LIVE.isEmpty()) {
			return;
		}
		for (Guard guard : new ArrayList<>(LIVE.values())) {
			if (guard.held && guard.owner instanceof net.minecraft.world.entity.Mob mob && (ArmedHumanoids.ordered(mob)
				? mob.isUsingItem() || ArmedHumanoids.interrupted(mob, true)
				: ArmedHumanoids.supported(mob) && (ArmedHumanoids.disabled(mob) || mob.isUsingItem() || mob.getTarget() == null
					|| !ArmedHumanoids.close(mob, mob.getTarget()) || !ArmedHumanoids.nearby(mob)))) {
				guard.held = false;
			}
			guard.tick();
			int now = guard.owner.tickCount;
			if (guard.owner.isRemoved() || !guard.owner.isAlive() || !guard.held && !guard.up && now - guard.lowered > EAGER_TICKS
				&& now >= guard.asideUntil && now - guard.bashed > BASH_COOLDOWN && now > guard.riposteUntil) {
				LIVE.remove(guard.owner);
			}
		}
	}

	/** Whether {@code player} guards with the core's guard, up or not, with what is in hand now: a power's own then only answers what it met ({@link GuardArt}). */
	public static boolean governs(Player player) {
		return FightModules.GUARD && FightMode.on(player) && (Fists.style(player) != null || FightModules.shieldsOn() && Shields.hand(player) != null);
	}

	/** Whether a blow has a line the core's guard could have met, so one that hurts {@code entity} came round it. */
	public static boolean lined(LivingEntity entity, DamageSource source) {
		return BladeSweep.striking || Way.of(entity, source) != null;
	}

	/** {@link #broken}, for one whose guard may never have been up. */
	static void aside(LivingEntity owner, int ticks) {
		LIVE.computeIfAbsent(owner, Guard::new);
		broken(owner, ticks);
	}

	/** {@link #aside} for at least {@code ticks}: a longer one already holding stays. */
	static void lock(LivingEntity owner, int ticks) {
		broken(owner, Math.max(ticks, LIVE.computeIfAbsent(owner, Guard::new).asideUntil - owner.tickCount));
	}

	/** {@code owner}'s guard is beaten down and can't come back up for {@code ticks}. */
	public static void broken(LivingEntity owner, int ticks) {
		Guard guard = LIVE.get(owner);
		if (guard != null) {
			guard.asideUntil = owner.tickCount + ticks;
			if (guard.up) {
				guard.lower();
			}
		}
	}

	/** {@code owner} fell for a feint: this raise can't parry any more. */
	public static void spoil(LivingEntity owner) {
		Guard guard = up(owner);
		if (guard != null) {
			guard.fresh = false;
		}
	}

	/** A dodge: {@code owner}'s guard comes down, and stays down while the body is carried along ({@link Dodge#moving}). */
	static void drop(LivingEntity owner) {
		Guard guard = up(owner);
		if (guard != null) {
			guard.lower();
		}
	}

	private void tick() {
		boolean carried = Dodge.moving(this.owner);
		if (carried && this.held) {
			// (held through a dodge it comes back up, but it's no fresh raise: that can't parry)
			this.lowered = this.owner.tickCount;
			this.parried = false;
		}
		boolean want = this.held && this.owner.tickCount >= this.asideUntil && !Stagger.reeling(this.owner) && !carried && this.owner.isAlive() && able(this.owner) && !KatanaSheath.shut(this.owner);
		Swing swing = Swing.of(this.owner);
		if (want && swing != null && swing.state != Swing.State.IDLE) {
			if (swing.freeRecovery() || swing.state == Swing.State.RECOVERY && (swing.parried || !swing.recoil && this.owner.tickCount - swing.start >= FROM_RECOVERY)) {
				swing.stop();
			} else {
				want = false;
			}
		}
		if (want && !this.up) {
			raise();
		} else if (!want && this.up) {
			lower();
		} else if (this.up) {
			InteractionHand handNow = FightModules.shieldsOn() ? Shields.hand(this.owner) : null;
			boolean shieldNow = handNow != null;
			if (shieldNow != this.shield || shieldNow && handNow != this.shieldHand) {
				lower();
				if (want) {
					raise();
				}
			}
		}
		if (this.up && this.owner.tickCount - this.bashed == GuardStance.BASH_LANDS) {
			shove();
		}
	}

	private static boolean able(LivingEntity owner) {
		if (FightModules.shieldsOn() && Shields.hand(owner) != null && !(owner instanceof Player player && !FightMode.on(player)) && owner.isAlive() && !owner.isSpectator() && !owner.isSleeping() && !owner.isUsingItem()) {
			return true;
		}
		return Fists.style(owner) != null && (!(owner instanceof Player player) || Swing.ready(player));
	}

	private void raise() {
		KatanaSheath.out(this.owner);
		int now = this.owner.tickCount;
		this.fresh = now - this.lowered >= EAGER_TICKS || this.parried;
		this.parried = false;
		this.shieldHand = FightModules.shieldsOn() ? Shields.hand(this.owner) : null;
		this.shield = this.shieldHand != null;
		if (this.shield) {
			this.stance = Shields.clampStance(this.stance);
			this.before = this.stance;
		}
		this.up = true;
		com.jaymospowers.core.Lessons.did(this.owner, "fight.guard");
		Coaching.raised(this.owner);
		this.raised = now;
		this.stepped = now - GuardStance.STEP;
		pace(true);
		if (!GuardArt.raise(this.owner)) {
			sound(this.shield ? SoundEvents.SHIELD_BLOCK.value() : bare() ? SoundEvents.ARMOR_EQUIP_LEATHER.value() : SoundEvents.ARMOR_EQUIP_IRON.value(), this.shield ? 0.25F : 0.4F, this.shield ? 1.4F : 1.3F);
		}
		send(Event.NONE);
	}

	private void lower() {
		this.up = false;
		this.shield = false;
		this.shieldHand = null;
		this.lowered = this.owner.tickCount;
		pace(false);
		send(Event.NONE);
	}

	private void pace(boolean slowed) {
		AttributeInstance speed = this.owner.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			if (slowed) {
				speed.addOrUpdateTransientModifier(new AttributeModifier(SLOWED, PACE - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			} else {
				speed.removeModifier(SLOWED);
			}
		}
	}

	private void shove() {
		Vec3 ahead = Vec3.directionFromRotation(0.0F, this.owner.getYHeadRot());
		Vec3 eye = this.owner.getEyePosition();
		Shields.Kind kind = shieldKind();
		double basePush = kind != null ? kind.bashPush : BASH_PUSH;
		LivingEntity met = null;
		for (LivingEntity target : this.owner.level().getEntitiesOfClass(LivingEntity.class, this.owner.getBoundingBox().inflate(BASH_REACH),
			e -> BladeSweep.mayStrike(this.owner, e))) {
			Vec3 to = target.position().subtract(this.owner.position()).multiply(1.0, 0.0, 1.0);
			double gap = target.getBoundingBox().distanceToSqr(eye);
			if (gap > BASH_REACH * BASH_REACH || to.lengthSqr() > 1.0E-4 && to.normalize().dot(ahead) < BASH_CONE || !this.owner.hasLineOfSight(target)) {
				continue;
			}
			double push = Math.max(BASH_FLOOR, basePush * (1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
			target.push(ahead.x * push, 0.12, ahead.z * push);
			KitchenCompat.offBalance(target, ahead.x * push, 0.12, ahead.z * push, 0.6, 0.0F, 0);
			target.syncVelocity = true;
			target.needsSync = true;
			met = target;
		}
		sound(kind != null ? SoundEvents.SHIELD_BLOCK.value() : SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9F, kind != null ? 0.75F : 0.85F);
		if (met != null) {
			sound(SoundEvents.IRON_GOLEM_ATTACK, 0.6F, 0.8F);
			if (kind != null && this.owner instanceof ServerPlayer player) {
				StandDown.shieldBlow(player, met);
			}
		}
	}

	// ---------------------------------------------------------------- where it is, and what it meets

	/** Whether this is the guard of bare arms. */
	private boolean bare() {
		return !this.shield && Fists.style(this.owner) == Style.FIST;
	}

	/** Whether {@code entity} has its bare arms up in a guard. */
	static boolean bare(LivingEntity entity) {
		Guard guard = up(entity);
		return guard != null && guard.bare();
	}

	/** What guards now: the weapon's line, or both forearms. */
	Vec3[][] lines() {
		if (bare()) {
			return arms();
		}
		Vec3[] line = line();
		if (this.rig.second == null) {
			return new Vec3[][] {line};
		}
		// (a weapon in each hand guards on both sides)
		Vec3[] other = new Vec3[2];
		this.rig.strikeWithOther();
		Style style = Style.of(this.owner.getMainHandItem());
		com.jaymospowers.compat.McaBladeCompat.blade(this.rig, this.owner, 0.0F, (style == null ? Style.SWORD : style).drawnLength(this.owner.getOffhandItem()), other);
		return new Vec3[][] {line, other};
	}

	/** How near what guards a blade has to pass to be met. */
	double bladeGap() {
		return bare() ? ARM_GAP + cover() : BLADE_GAP;
	}

	/** How much further the arms meet a blow for the plates on them. */
	private double cover() {
		return bare() ? Footing.cover(Footing.reach(this.owner)) : 0.0;
	}

	/** Both forearms as they are held now, elbow to knuckles; one cut off, with nothing fitted for it, guards nothing. */
	private Vec3[][] arms() {
		lay(this.before, this.stance, stepped(), Grip.FISTS);
		Vec3[][] arms = this.rig.forearms(this.owner.position(), this.owner.yBodyRot, this.owner.getScale(), KNUCKLES);
		int lost = Dismember.missing(this.owner);
		lost = lost == 0 ? 0 : lost & ~Dismember.standIn(this.owner) & Dismember.ARMS;
		if (lost == 0) {
			return arms;
		}
		boolean right = (lost & Dismember.RIGHT_ARM) != 0, left = (lost & Dismember.LEFT_ARM) != 0;
		if (right && left) {
			return new Vec3[0][];
		}
		return new Vec3[][] {arms[left == (this.owner.getMainArm() == HumanoidArm.RIGHT) ? 0 : 1]};
	}

	private float stepped() {
		return Math.clamp((this.owner.tickCount - this.stepped) / (float) GuardStance.STEP, 0.0F, 1.0F);
	}

	/** Where the guarding weapon is now: from by the hands (or behind them, a haft) to its drawn tip. */
	Vec3[] line() {
		return line(this.before, this.stance, stepped());
	}

	/** Where it would be, settled on {@code stance}. */
	Vec3[] line(GuardStance stance) {
		return line(stance, stance, 1.0F);
	}

	/** The guard {@code owner} has, up or not (one that has never guarded gets one to try stances with). */
	static Guard of(LivingEntity owner) {
		Guard guard = LIVE.get(owner);
		return guard == null ? new Guard(owner) : guard;
	}

	/** The guard is met with a beat of its own just as a blow comes in: from now it parries as a fresh raise does. */
	static void beat(LivingEntity owner) {
		Guard guard = up(owner);
		if (guard != null) {
			guard.raised = owner.tickCount;
			guard.fresh = true;
		}
	}

	private Vec3[] line(GuardStance before, GuardStance stance, float t) {
		Style style = Style.of(this.owner.getMainHandItem());
		if (style == null) {
			style = Style.SWORD;
		}
		Grip grip = School.grip(this.owner, style);
		lay(before, stance, t, grip);
		Vec3[] line = new Vec3[2];
		com.jaymospowers.compat.McaBladeCompat.blade(this.rig, this.owner, grip == Grip.HAFT ? -HAFT_BEHIND : 0.0F,
			style.drawnLength(this.owner.getMainHandItem()), line);
		return line;
	}

	/** Lays the guard {@code t} of the way from {@code before} to {@code stance} on the body. */
	private void lay(GuardStance before, GuardStance stance, float t, Grip grip) {
		float[] to = stance.pose(grip), from = before.pose(grip);
		t = t * t * (3 - 2 * t);
		for (int i = 1; i < this.pose.length; i++) {
			this.pose[i] = Mth.lerp(t, from[i], to[i]);
		}
		this.rig.second = grip == Grip.ONE && Wield.pair(this.owner) ? this.pose : null;
		int hand = this.owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		float headYaw = this.owner.getYHeadRot() - this.owner.yBodyRot;
		this.rig.standing().apply(this.pose, hand, headYaw, this.owner.getXRot(), 0.0F, this.owner.onGround(), this.owner.isCrouching(),
			this.owner.isPassenger(), false, grip, !this.owner.getOffhandItem().isEmpty());
	}

	/** {@link #meets(Vec3[], Vec3[], Vec3[], double)} for whichever of {@code lines} is met first. */
	static @Nullable Vec3 meets(Vec3[][] lines, Vec3[] from, Vec3[] to, double gap) {
		for (Vec3[] line : lines) {
			Vec3 at = meets(line, from, to, gap);
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/** {@link #meetsLimb(Vec3[], Vec3[][], double)} for whichever of {@code lines} is met first. */
	private static @Nullable Vec3 anyMeetsLimb(Vec3[][] lines, Vec3[][] limb, double gap) {
		for (Vec3[] line : lines) {
			Vec3 at = meetsLimb(line, limb, gap);
			if (at != null) {
				return at;
			}
		}
		return null;
	}

	/** Where a line's sweep from {@code from} to {@code to} comes within {@code gap} of the guarding weapon {@code line}, or null. */
	static @Nullable Vec3 meets(Vec3[] line, Vec3[] from, Vec3[] to, double gap) {
		for (int t = 0; t <= 2; t++) {
			double f = t / 2.0;
			Vec3[] near = BladeSweep.nearest(line[0], line[1], from[0].lerp(to[0], f), from[1].lerp(to[1], f));
			if (near[0].distanceToSqr(near[1]) < gap * gap) {
				return near[0];
			}
		}
		return null;
	}

	/** {@link #meets} for a limb's whole way in ({@link BlowLines#path}): that's a long sweep, so it's followed closer. */
	static @Nullable Vec3 meetsLimb(Vec3[] line, Vec3[][] limb, double gap) {
		Vec3[] before = limb[0];
		for (int i = 1; i <= LIMB_STEPS; i++) {
			double f = i / (double) LIMB_STEPS;
			Vec3[] now = {limb[0][0].lerp(limb[1][0], f), limb[0][1].lerp(limb[1][1], f)};
			Vec3 at = meets(line, before, now, gap);
			if (at != null) {
				return at;
			}
			before = now;
		}
		return null;
	}

	/** Whether {@code owner} parried a blow this very tick. */
	static boolean justParried(LivingEntity owner) {
		Guard guard = LIVE.get(owner);
		return guard != null && guard.parried && guard.riposteUntil == owner.tickCount + RIPOSTE_TICKS;
	}

	/** {@code owner} beat a blade aside: their next stroke lands as an answered parry's. */
	static void won(LivingEntity owner) {
		LIVE.computeIfAbsent(owner, Guard::new).riposteUntil = owner.tickCount + RIPOSTE_TICKS;
	}

	/** Whether {@code owner} would have their guard up if their hands were free. */
	static boolean wanted(LivingEntity owner) {
		Guard guard = LIVE.get(owner);
		return guard != null && guard.held;
	}

	/** Whether {@code owner} has a parry's opening to answer with. */
	static boolean opening(LivingEntity owner) {
		Guard guard = LIVE.get(owner);
		return guard != null && owner.tickCount <= guard.riposteUntil;
	}

	/** {@code swing} rings on this guard, which gives: it did what it came for, and carries on. */
	void ring(Swing swing, Vec3 at) {
		Contact.edges(swing.owner, this.owner, at, false, true);
		send(Event.BLOCK);
		swing.landed = true;
		Coaching.landed(swing, this.owner, false);
	}

	/** A blow of the core's own met by this guard at {@code at}: the stroke ends there, unless the guard is one that gives. */
	boolean take(Swing swing, Vec3 at) {
		if (Drill.gives(this.owner)) {
			if (swing.struck.add(this.owner)) {
				ring(swing, at);
			}
			return false;
		}
		boolean heavy = Unparryable.heavy(swing);
		boolean parry = parries(heavy);
		if (!parry && (HeldBlow.of(swing) != null || swing.guardKick)) {
			// (the Killing Cleave and the kick go through a held guard, and break it as they land)
			this.asideUntil = this.owner.tickCount + ASIDE_TICKS;
			lower();
			return false;
		}
		if (passes(swing.owner, parry)) {
			return false;
		}
		if (parry && !Ripostes.answer(this.owner, swing)) {
			return false;
		}
		swing.struck.add(this.owner);
		float power = BladeSweep.power(swing);
		met(swing.owner, null, at, parry, power, heavy);
		swing.recover(true, parry && FightModules.RIPOSTE_CHAINS);
		if (parry) {
			reel(swing.owner);
			Drill.parried(this.owner, swing);
		} else {
			Coaching.covered(swing, this.owner);
		}
		return true;
	}

	private boolean passes(Entity attacker, boolean parry) {
		if (GuardArt.opened(this.owner)) {
			return true;
		}
		if (FightModules.UNBLOCKABLE && !parry && Unparryable.violet(attacker)) {
			this.asideUntil = this.owner.tickCount + ASIDE_TICKS;
			lower();
			return true;
		}
		return false;
	}

	/** Where the raised shield's real face sits in space now, or null if this isn't a shield guard. */
	Shields.@Nullable Face shieldFace() {
		Shields.Kind kind = shieldKind();
		if (kind == null || this.shieldHand == null) {
			return null;
		}
		float t = Math.clamp((this.owner.tickCount - this.stepped) / (float) GuardStance.STEP, 0.0F, 1.0F);
		return Shields.Face.of(this.owner, this.shieldHand, kind, this.before, this.stance, t);
	}

	/** Whether a blade sweeping {@code from}→{@code to} meets this guard (shield face or weapon line). */
	@Nullable Vec3 meetsBlade(Vec3[] from, Vec3[] to) {
		if (this.shield) {
			Shields.Face face = shieldFace();
			return face == null ? null : face.meets(from, to);
		}
		return meets(lines(), from, to, bladeGap());
	}

	/** Whether a blow now is parried rather than blocked. */
	private boolean parries(boolean heavy) {
		if (Drill.passive(this.owner)) {
			return false;
		}
		if (this.shield) {
			Shields.Kind kind = shieldKind();
			if (kind == null || !FightModules.shieldParryOn() || !this.fresh) {
				return false;
			}
			int activeAge = this.owner.tickCount - this.raised - kind.raiseTicks;
			return activeAge >= 0 && activeAge <= (heavy ? HEAVY_PARRY_TICKS : kind.parryTicks);
		}
		return FightModules.PARRY && this.fresh && this.owner.tickCount - this.raised <= (heavy ? HEAVY_PARRY_TICKS : PARRY_TICKS);
	}

	private void met(LivingEntity attacker, @Nullable Projectile shot, Vec3 at, boolean parry, float power, boolean heavy) {
		Contact.edges(attacker, this.owner, at, parry, true);
		Shields.Kind kind = shieldKind();
		if (kind != null) {
			sound(SoundEvents.SHIELD_BLOCK.value(), parry ? 1.0F : 0.85F, parry ? 1.35F : 0.95F);
			if (this.owner.level() instanceof ServerLevel level) {
				level.broadcastEntityEvent(this.owner, com.jaymospowers.body.ShieldJolt.EVENT);
			}
			if (this.owner instanceof ServerPlayer player) {
				com.jaymospowers.compat.KingdomsCompat.shieldTurned(player, attacker);
			}
		}
		if (parry) {
			this.parried = true;
			this.riposteUntil = this.owner.tickCount + RIPOSTE_TICKS;
		} else {
			Vec3 away = this.owner.position().subtract(attacker.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() > 1.0E-6) {
				away = away.normalize().scale(Math.min(0.5, 0.08 + power * 0.015));
				this.owner.push(away.x, 0.0, away.z);
				this.owner.syncVelocity = true;
			}
			if (bare() && this.owner instanceof Player player) {
				com.jaymospowers.boxing.BoxingGear.blocked(player, 1 + (int) (power / 6.0F));
			}
			InteractionHand hand = kind != null && this.shieldHand != null ? this.shieldHand : InteractionHand.MAIN_HAND;
			ItemStack item = this.owner.getItemInHand(hand);
			if (item.isDamageableItem() && !ArmedHumanoids.fighter(this.owner) && !(attacker instanceof com.jaymospowers.core.within.WithinShadow)) {
				item.hurtAndBreak(1 + (int) (power / 6.0F), this.owner, hand);
			}
		}
		send(parry ? Event.PARRY : Event.BLOCK);
		com.jaymospowers.core.Lessons.did(this.owner, parry ? "fight.parry" : "fight.block");
		Coaching.met(this.owner, attacker, parry, this.owner.tickCount - this.raised <= HEAVY_PARRY_TICKS, this.stance);
		boolean paid = GuardArt.tell(this.owner, attacker == this.owner ? null : attacker, shot, at, parry, power);
		if (parry && this.owner instanceof ServerPlayer player) {
			// (a perfect one is quick enough to have parried a heavy blow)
			cue(player, shot != null || attacker == this.owner ? null : attacker, parries(true));
		}
		if (!parry) {
			Posture.strain(this.owner, attacker, kind != null ? power * kind.postureShare
				: bare() && this.owner instanceof Player player ? power * com.jaymospowers.boxing.BoxingGear.wornBlockCostShare(player) : power, heavy, !paid);
		}
	}

	/** {@code attacker}, parried, is thrown back; one without strokes of its own to lose reels. */
	private void reel(LivingEntity attacker) {
		Vec3 away = attacker.position().subtract(this.owner.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() > 1.0E-6) {
			double push = PARRY_SHOVE * (1.0 - attacker.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
			away = away.normalize().scale(push);
			attacker.push(away.x, 0.08, away.z);
			attacker.syncVelocity = true;
			attacker.needsSync = true;
		}
		if (!(attacker instanceof Player)) {
			attacker.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, REEL_TICKS, 5, false, false));
		}
	}

	/**
	 * A blow that isn't the core's (vanilla's mobs until they fight on it, a player's bare hand, an arrow): true if
	 * {@code entity}'s guard met it.
	 */
	private static boolean plain(LivingEntity entity, DamageSource source, float amount) {
		Guard guard = active(entity);
		if (guard == null || BladeSweep.striking || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_SHIELD)
			|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		Entity direct = source.getDirectEntity();
		if (entity instanceof net.minecraft.world.entity.Mob mob && ArmedHumanoids.ordered(mob)
			&& (!(source.getEntity() instanceof LivingEntity attacker) || !ArmedHumanoids.permitted(mob, attacker))) {
			return false;
		}
		if (guard.shield && source.is(DamageTypeTags.IS_EXPLOSION)) {
			return false; // (a blast has no line: vanilla's front half takes it, vanillaMayBlock)
		}
		Way way = Way.of(entity, source);
		if (way == null || way.behind(entity)) {
			return false;
		}
		Vec3[][] limb = way.limb;
		Vec3 at;
		if (guard.shield) {
			Shields.Face face = guard.shieldFace();
			at = face == null ? null : way.meets(face);
		} else {
			Vec3[][] lines = guard.lines();
			Vec3[] blow = {way.from, way.to};
			double gap = way.gap + guard.cover();
			at = limb == null ? meets(lines, blow, blow, gap) : anyMeetsLimb(lines, limb, gap);
		}
		if (at == null) {
			return false;
		}
		boolean heavy = FightModules.HEAVIES && (direct.entityTags().contains(Unparryable.TAG)
			|| source.getEntity() instanceof LivingEntity foe && foe.entityTags().contains(Unparryable.TAG) || limb != null && MonsterBlows.red((LivingEntity) direct, amount));
		boolean parry = guard.parries(heavy) && !(heavy && direct instanceof Projectile);
		if (guard.passes(direct, parry)) {
			return false;
		}
		LivingEntity attacker = source.getEntity() instanceof LivingEntity living ? living : null;
		guard.met(attacker == null ? entity : attacker, direct instanceof Projectile shot ? shot : null, at, parry, amount, heavy);
		if (parry && attacker != null && direct == attacker) {
			guard.reel(attacker);
		}
		return true;
	}

	/**
	 * What's left of a blast's {@code amount} for {@code entity}: a guard raised towards it, with no shield (vanilla judges
	 * those), takes a share ({@link Footing#blast}), and what it takes strains the stance as a block does. A ki blast or beam
	 * counts as one. Anything else, from behind, or with no place it came from, is left as it was.
	 */
	public static float againstBlast(LivingEntity entity, DamageSource source, float amount) {
		if (LIVE.isEmpty() || amount <= 0.0F || entity.level().isClientSide()
			|| !source.is(DamageTypeTags.IS_EXPLOSION) && !source.is(com.jaymospowers.core.Vaporize.ENERGY)
			|| source.is(DamageTypeTags.IS_LIGHTNING) || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		Guard guard = active(entity);
		Vec3 from = source.getSourcePosition();
		if (guard == null || guard.shield || from == null || GuardArt.opened(entity) || guard.bare() && guard.lines().length == 0) {
			return amount;
		}
		Vec3 way = from.subtract(entity.position()).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() > 1.0E-4 && way.dot(Vec3.directionFromRotation(0.0F, entity.getYHeadRot())) <= 0.0) {
			return amount;
		}
		float taken = amount * Footing.blast(Footing.reach(entity));
		if (Way.of(entity, source) == null && !entity.isInvulnerable() && !(entity instanceof Player player && player.getAbilities().invulnerable)) {
			Posture.strain(entity, source.getEntity() instanceof LivingEntity attacker ? attacker : entity, taken, false, true);
		}
		return amount - taken;
	}

	/** Whether a blow is struck by hand, claw or weapon, and so has a line of its own. */
	static boolean melee(DamageSource source) {
		return source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO) || source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.STING)
			|| source.is(DamageTypes.SPEAR);
	}

	/** The line a blow that isn't the core's comes in along: a mob's limb, a fist from the eyes, an arrow's flight. */
	private record Way(Vec3 from, Vec3 to, Vec3[] @Nullable [] limb, double gap) {
		/** {@code source}'s way to {@code entity}, or null for one with no line of its own (a blast, a breath, a power's blow). */
		static @Nullable Way of(LivingEntity entity, DamageSource source) {
			Entity direct = source.getDirectEntity();
			if (direct instanceof Projectile arrow) {
				Vec3 way = arrow.getDeltaMovement();
				if (way.lengthSqr() < 1.0E-6) {
					return null;
				}
				way = way.normalize();
				return new Way(arrow.position().subtract(way.scale(1.5)), arrow.position().add(way), null, ARROW_GAP);
			}
			if (!(direct instanceof LivingEntity foe) || direct != source.getEntity() || !melee(source)) {
				return null;
			}
			if (foe instanceof Player player) {
				Vec3 eye = player.getEyePosition();
				return new Way(eye, eye.add(player.getViewVector(1.0F).scale(Math.sqrt(player.distanceToSqr(entity)) + 0.1)), null, BLOW_GAP);
			}
			Vec3[][] limb = MonsterBlows.on(foe) ? BlowLines.path(foe, entity) : null;
			if (limb != null && !Swing.fights(foe.getMainHandItem())) {
				return new Way(foe.position(), limb[1][1], limb, BLOW_GAP);
			}
			double tall = entity.getBbHeight();
			Vec3 from = foe.position().add(0.0, foe.getBbHeight() * STRIKE_HEIGHT, 0.0);
			return new Way(from, new Vec3(entity.getX(), entity.getY() + Mth.clamp(from.y - entity.getY(), tall * 0.15, tall * 0.95), entity.getZ()), null, BLOW_GAP);
		}

		boolean behind(LivingEntity entity) {
			return this.to.subtract(this.from).multiply(1.0, 0.0, 1.0).dot(Vec3.directionFromRotation(0.0F, entity.getYHeadRot())) >= 0.0;
		}

		@Nullable Vec3 meets(Shields.Face face) {
			return this.limb == null ? face.clip(this.from, this.to) : face.meetsLimb(this.limb);
		}
	}

	// ---------------------------------------------------------------- shields, as the rest of the game sees them

	/** The hand whose shield {@code entity}'s guard holds up and ready, or null. The game is told it blocks with it (ShieldRaisedMixin). */
	public static @Nullable InteractionHand shieldUp(LivingEntity entity) {
		Guard guard = LIVE.isEmpty() || entity.level().isClientSide() ? null : active(entity);
		return guard != null && guard.shieldKind() != null ? guard.shieldHand : null;
	}

	/** How long {@code entity}'s guard has been up (ticks), or 0. */
	public static int upFor(LivingEntity entity) {
		Guard guard = up(entity);
		return guard == null ? 0 : entity.tickCount - guard.raised;
	}

	/** Something beat {@code entity}'s raised shield down (the game's own word for it: stop using the item). */
	public static void beatenDown(LivingEntity entity) {
		Guard guard = LIVE.isEmpty() || entity.level().isClientSide() ? null : up(entity);
		if (guard != null && guard.shield) {
			guard.lower();
		}
	}

	/**
	 * Whether vanilla's own block may have a blow that has got as far as {@code entity}'s raised shield. One with a line must
	 * meet the shield's face: the guard has already met those it could ({@link #plain}), so any left went round it, and a
	 * mob's shield, held up by use, is asked here. One with no line (a blast) is vanilla's to judge.
	 */
	public static boolean vanillaMayBlock(LivingEntity entity, DamageSource source) {
		boolean guarded = shieldUp(entity) != null;
		Shields.Face face = guarded ? null : Shields.used(entity);
		if (!guarded && face == null) {
			return true; // (not a shield in the hand: a suit's wall, a weapon's own block)
		}
		if (source.is(DamageTypeTags.IS_EXPLOSION)) {
			return true;
		}
		if (FightModules.UNBLOCKABLE && !guarded && source.getDirectEntity() instanceof LivingEntity clubber && source.getEntity() == clubber
			&& clubber.getMainHandItem().is(Unparryable.THROUGH_GUARD)) {
			// (a studded club beats a raised shield aside, as it beats down a held guard: the blow lands)
			knockShieldAside(entity);
			return false;
		}
		Swing swing = BladeSweep.striking && source.getEntity() instanceof LivingEntity attacker ? Swing.of(attacker) : null;
		if (swing != null && swing.move != null) {
			if (guarded) {
				return false;
			}
			Vec3[] from = new Vec3[2], to = new Vec3[2];
			swing.edge(Math.max(0.0F, swing.within(0.0F)), from);
			swing.edge(swing.within(1.0F), to);
			return face.meets(from, to) != null;
		}
		Way way = Way.of(entity, source);
		return way == null || !guarded && !way.behind(entity) && way.meets(face) != null;
	}

	/** How long (seconds) a raised shield stays down after a studded club beats it aside. */
	static final float SHIELD_ASIDE_SECONDS = 1.5F;

	/** {@code entity}'s raised shield is beaten aside: lowered, and no use for {@link #SHIELD_ASIDE_SECONDS}. */
	private static void knockShieldAside(LivingEntity entity) {
		net.minecraft.world.item.ItemStack shield = entity.getUseItem();
		net.minecraft.world.item.component.BlocksAttacks blocks = shield.get(net.minecraft.core.component.DataComponents.BLOCKS_ATTACKS);
		if (blocks != null && entity.level() instanceof net.minecraft.server.level.ServerLevel level) {
			blocks.disable(level, entity, SHIELD_ASIDE_SECONDS, shield);
		}
		entity.stopUsingItem();
	}

	// ---------------------------------------------------------------- telling the clients

	private void sound(SoundEvent sound, float volume, float pitch) {
		float spread = 0.05F * (this.owner.getRandom().nextFloat() * 2.0F - 1.0F);
		this.owner.level().playSound(null, this.owner.getX(), this.owner.getY(), this.owner.getZ(), sound, SoundSource.PLAYERS, volume, pitch + spread);
	}

	static void sync(LivingEntity body, ServerPlayer viewer) {
		Guard guard = up(body);
		if (guard != null) {
			ServerPlayNetworking.send(viewer, new State(body.getId(), true, (byte) guard.stance.ordinal(), Event.NONE, guard.shield));
		}
	}

	private void send(Event event) {
		if (!(this.owner.level() instanceof ServerLevel)) {
			return;
		}
		State state = new State(this.owner.getId(), this.up, (byte) this.stance.ordinal(), event, this.shield);
		for (ServerPlayer viewer : PlayerLookup.tracking(this.owner)) {
			ServerPlayNetworking.send(viewer, state);
		}
		if (this.owner instanceof ServerPlayer self) {
			ServerPlayNetworking.send(self, state);
		}
	}

	/** What just happened to a guard: nothing but its place, a blow blocked, one parried, or a bash begun. */
	public enum Event {
		NONE, BLOCK, PARRY, BASH
	}

	/** The guard key went down or up, or the guard stepped to another stance (client to server). */
	public record Hold(boolean up, byte stance) implements CustomPacketPayload {
		public static final Type<Hold> TYPE = new Type<>(JaymosPowers.id("guard_hold"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Hold> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeBoolean(p.up);
			buf.writeByte(p.stance);
		}, buf -> new Hold(buf.readBoolean(), buf.readByte()));

		@Override
		public Type<Hold> type() {
			return TYPE;
		}
	}

	/** Where a fighter's guard is, and what just happened to it. */
	public record State(int id, boolean up, byte stance, Event event, boolean shield) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(JaymosPowers.id("guard_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.id);
			buf.writeBoolean(p.up);
			buf.writeByte(p.stance);
			buf.writeByte(p.event.ordinal());
			buf.writeBoolean(p.shield);
		}, buf -> new State(buf.readVarInt(), buf.readBoolean(), buf.readByte(),
			Event.values()[Math.clamp(buf.readByte(), 0, Event.values().length - 1)], buf.readBoolean()));

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}
}
