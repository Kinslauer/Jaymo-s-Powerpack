package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.fight.anim.BodyClips;
import com.jaymospowers.fight.anim.BodyRig;
import com.jaymospowers.fight.anim.BodyRig.Grip;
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
 * lost, and your next stroke lands harder. Attack with the guard up shoves (Cleave's guard bash).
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
	static final double BLADE_GAP = 0.3, BLOW_GAP = 0.45, ARROW_GAP = 0.3;
	/** Ticks past the moment a blade would reach the body that it's still met by the guard, if it is about to be. */
	static final int LENIENCE = 1;
	/** A plain mob strikes from this share of its own height. */
	static final double STRIKE_HEIGHT = 0.7;
	/** The haft behind the hands guards as well as the head before them (blocks). */
	static final float HAFT_BEHIND = 0.75F;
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

	private static final Identifier SLOWED = JaymosPowers.id("guard_pace");
	private static final Map<LivingEntity, Guard> LIVE = new IdentityHashMap<>();

	final LivingEntity owner;
	/** Held up by its owner (it comes up when the hands are free), and up now. */
	boolean held, up;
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
		Style style = Style.of(entity.getMainHandItem());
		GuardStance to = style != null && stance.fits(style) ? stance : GuardStance.MIDDLE;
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

	/** Whether {@code entity} has a guard up on the new core. */
	public static boolean guards(LivingEntity entity) {
		return up(entity) != null;
	}

	/** A click to attack with the guard up: true if it was a guard bash. Otherwise the guard gives way to the stroke. */
	static boolean attack(LivingEntity owner) {
		Guard guard = up(owner);
		if (guard == null) {
			return false;
		}
		if (Ripostes.ready(owner)) {
			guard.lower();
			return false;
		}
		int since = owner.tickCount - guard.bashed;
		if (FightModules.GUARD_BASH && (since >= BASH_COOLDOWN || since < GuardStance.BASH)) {
			if (since >= BASH_COOLDOWN) {
				guard.bashed = owner.tickCount;
				guard.send(Event.BASH);
			}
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
		boolean want = this.held && this.owner.tickCount >= this.asideUntil && !Stagger.reeling(this.owner) && !carried && this.owner.isAlive() && able(this.owner);
		Swing swing = Swing.of(this.owner);
		if (want && swing != null && swing.state != Swing.State.IDLE) {
			if (swing.state == Swing.State.RECOVERY && (swing.parried || !swing.recoil && this.owner.tickCount - swing.start >= FROM_RECOVERY)) {
				swing.stop();
			} else {
				want = false;
			}
		}
		if (want && !this.up) {
			raise();
		} else if (!want && this.up) {
			lower();
		}
		if (this.up && this.owner.tickCount - this.bashed == GuardStance.BASH_LANDS) {
			shove();
		}
	}

	private static boolean able(LivingEntity owner) {
		return owner instanceof Player player ? Swing.ready(player) : Swing.fights(owner.getMainHandItem());
	}

	private void raise() {
		int now = this.owner.tickCount;
		this.fresh = now - this.lowered >= EAGER_TICKS || this.parried;
		this.parried = false;
		this.up = true;
		this.raised = now;
		this.stepped = now - GuardStance.STEP;
		pace(true);
		sound(SoundEvents.ARMOR_EQUIP_IRON.value(), 0.4F, 1.3F);
		send(Event.NONE);
	}

	private void lower() {
		this.up = false;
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
		boolean met = false;
		for (LivingEntity target : this.owner.level().getEntitiesOfClass(LivingEntity.class, this.owner.getBoundingBox().inflate(BASH_REACH),
			e -> BladeSweep.mayStrike(this.owner, e))) {
			Vec3 to = target.position().subtract(this.owner.position()).multiply(1.0, 0.0, 1.0);
			double gap = target.getBoundingBox().distanceToSqr(eye);
			if (gap > BASH_REACH * BASH_REACH || to.lengthSqr() > 1.0E-4 && to.normalize().dot(ahead) < BASH_CONE || !this.owner.hasLineOfSight(target)) {
				continue;
			}
			double push = Math.max(BASH_FLOOR, BASH_PUSH * (1.0 - target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
			target.push(ahead.x * push, 0.12, ahead.z * push);
			target.syncVelocity = true;
			target.needsSync = true;
			met = true;
		}
		sound(SoundEvents.PLAYER_ATTACK_KNOCKBACK, 0.9F, 0.85F);
		if (met) {
			sound(SoundEvents.IRON_GOLEM_ATTACK, 0.6F, 0.8F);
		}
	}

	// ---------------------------------------------------------------- where it is, and what it meets

	/** Where the guarding weapon is now: from by the hands (or behind them, a haft) to its drawn tip. */
	Vec3[] line() {
		return line(this.before, this.stance, Math.clamp((this.owner.tickCount - this.stepped) / (float) GuardStance.STEP, 0.0F, 1.0F));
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
		float[] to = stance.pose(grip), from = before.pose(grip);
		t = t * t * (3 - 2 * t);
		for (int i = 1; i < this.pose.length; i++) {
			this.pose[i] = Mth.lerp(t, from[i], to[i]);
		}
		int hand = this.owner.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
		float headYaw = this.owner.getYHeadRot() - this.owner.yBodyRot;
		this.rig.standing().apply(this.pose, hand, headYaw, this.owner.getXRot(), 0.0F, this.owner.onGround(), this.owner.isCrouching(),
			this.owner.isPassenger(), false, grip, !this.owner.getOffhandItem().isEmpty());
		Vec3[] line = new Vec3[2];
		com.jaymospowers.compat.McaBladeCompat.blade(this.rig, this.owner, grip == Grip.HAFT ? -HAFT_BEHIND : 0.0F,
			style.drawnLength(this.owner.getMainHandItem()), line);
		return line;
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

	/** Whether {@code owner} has a parry's opening to answer with. */
	static boolean opening(LivingEntity owner) {
		Guard guard = LIVE.get(owner);
		return guard != null && owner.tickCount <= guard.riposteUntil;
	}

	/** A blow of the core's own met by this guard at {@code at}: the stroke ends there. */
	boolean take(Swing swing, Vec3 at) {
		boolean heavy = Unparryable.heavy(swing);
		boolean parry = parries(heavy);
		if (passes(swing.owner, parry)) {
			return false;
		}
		if (parry && !Ripostes.answer(this.owner, swing)) {
			return false;
		}
		swing.struck.add(this.owner);
		float power = BladeSweep.power(swing);
		met(swing.owner, at, parry, power, heavy);
		swing.recover(true, parry && FightModules.RIPOSTE_CHAINS);
		if (parry) {
			reel(swing.owner);
		}
		return true;
	}

	private boolean passes(Entity attacker, boolean parry) {
		if (FightModules.UNBLOCKABLE && !parry && attacker.entityTags().contains(Unparryable.VIOLET)) {
			this.asideUntil = this.owner.tickCount + ASIDE_TICKS;
			lower();
			return true;
		}
		return false;
	}

	/** Whether a blow now is parried rather than blocked. */
	private boolean parries(boolean heavy) {
		return FightModules.PARRY && this.fresh && this.owner.tickCount - this.raised <= (heavy ? HEAVY_PARRY_TICKS : PARRY_TICKS);
	}

	private void met(LivingEntity attacker, Vec3 at, boolean parry, float power, boolean heavy) {
		Contact.edges(attacker, this.owner, at, parry);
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
			ItemStack weapon = this.owner.getMainHandItem();
			if (weapon.isDamageableItem() && !ArmedHumanoids.fighter(this.owner) && !(attacker instanceof com.jaymospowers.core.within.WithinShadow)) {
				weapon.hurtAndBreak(1 + (int) (power / 6.0F), this.owner, InteractionHand.MAIN_HAND);
			}
		}
		send(parry ? Event.PARRY : Event.BLOCK);
		if (!parry) {
			Posture.strain(this.owner, attacker, power, heavy, true);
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
		Guard guard = up(entity);
		if (guard == null || BladeSweep.striking || amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_SHIELD)
			|| source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		Entity direct = source.getDirectEntity();
		if (entity instanceof net.minecraft.world.entity.Mob mob && ArmedHumanoids.ordered(mob)
			&& (!(source.getEntity() instanceof LivingEntity attacker) || !ArmedHumanoids.permitted(mob, attacker))) {
			return false;
		}
		Vec3 from, to;
		Vec3[][] limb = null;
		double gap;
		if (direct instanceof Projectile arrow) {
			Vec3 way = arrow.getDeltaMovement();
			if (way.lengthSqr() < 1.0E-6) {
				return false;
			}
			way = way.normalize();
			from = arrow.position().subtract(way.scale(1.5));
			to = arrow.position().add(way);
			gap = ARROW_GAP;
		} else if (direct instanceof LivingEntity foe && direct == source.getEntity() && (source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO)
			|| source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.STING) || source.is(DamageTypes.SPEAR))) {
			if (foe instanceof Player player) {
				from = player.getEyePosition();
				to = from.add(player.getViewVector(1.0F).scale(Math.sqrt(player.distanceToSqr(entity)) + 0.1));
			} else if (MonsterBlows.on(foe) && (limb = BlowLines.path(foe, entity)) != null && !Swing.fights(foe.getMainHandItem())) {
				from = foe.position();
				to = limb[1][1];
			} else {
				limb = null;
				double tall = entity.getBbHeight();
				from = foe.position().add(0.0, foe.getBbHeight() * STRIKE_HEIGHT, 0.0);
				to = new Vec3(entity.getX(), entity.getY() + Mth.clamp(from.y - entity.getY(), tall * 0.15, tall * 0.95), entity.getZ());
			}
			gap = BLOW_GAP;
		} else {
			return false;
		}
		if (to.subtract(from).multiply(1.0, 0.0, 1.0).dot(Vec3.directionFromRotation(0.0F, entity.getYHeadRot())) >= 0.0) {
			return false; // (from behind)
		}
		Vec3[] line = guard.line(), blow = {from, to};
		Vec3 at = limb == null ? meets(line, blow, blow, gap) : meetsLimb(line, limb, gap);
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
		guard.met(attacker == null ? entity : attacker, at, parry, amount, heavy);
		if (parry && attacker != null && direct == attacker) {
			guard.reel(attacker);
		}
		return true;
	}

	// ---------------------------------------------------------------- telling the clients

	private void sound(SoundEvent sound, float volume, float pitch) {
		float spread = 0.05F * (this.owner.getRandom().nextFloat() * 2.0F - 1.0F);
		this.owner.level().playSound(null, this.owner.getX(), this.owner.getY(), this.owner.getZ(), sound, SoundSource.PLAYERS, volume, pitch + spread);
	}

	static void sync(LivingEntity body, ServerPlayer viewer) {
		Guard guard = up(body);
		if (guard != null) {
			ServerPlayNetworking.send(viewer, new State(body.getId(), true, (byte) guard.stance.ordinal(), Event.NONE));
		}
	}

	private void send(Event event) {
		if (!(this.owner.level() instanceof ServerLevel)) {
			return;
		}
		State state = new State(this.owner.getId(), this.up, (byte) this.stance.ordinal(), event);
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
	public record State(int id, boolean up, byte stance, Event event) implements CustomPacketPayload {
		public static final Type<State> TYPE = new Type<>(JaymosPowers.id("guard_state"));
		public static final StreamCodec<RegistryFriendlyByteBuf, State> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.id);
			buf.writeBoolean(p.up);
			buf.writeByte(p.stance);
			buf.writeByte(p.event.ordinal());
		}, buf -> new State(buf.readVarInt(), buf.readBoolean(), buf.readByte(), Event.values()[Math.clamp(buf.readByte(), 0, Event.values().length - 1)]));

		@Override
		public Type<State> type() {
			return TYPE;
		}
	}
}
