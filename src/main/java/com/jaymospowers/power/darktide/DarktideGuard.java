package com.jaymospowers.power.darktide;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.Contact;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Fate;
import com.jaymospowers.core.Mastery;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileDeflection;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The guard (the guard key held: unarmed, a katana or a knife), its parry, the katana's riposte and the blade's reflect.
 * In combat mode the guard itself is the fight core's ({@link com.jaymospowers.fight.Guard}: what the blade or the arms meet
 * is blocked, or parried as they come up), and this is what the tide makes of it ({@link Art}): Flow pays for a block in
 * place of stamina, a parry gives Flow, and the katana's riposte is a stroke of the core's own. The shares and the front
 * below are for a blow with no line to be met on, and for the core's guard switched off.
 * <ul>
 * <li>Blocks {@link #BLOCK_SHARE} of melee and projectile damage from the front {@link #FRONT_DEGREES}° ({@link #STARTER_BLOCK_SHARE}
 * fresh); never falls, fire, magic, explosions or anything from behind. Each blocked hit costs {@link #FLOW_PER_DAMAGE} × its
 * damage in Flow; one that empties Flow breaks the guard.</li>
 * <li>A hit in the first {@link #PARRY_TICKS} of raising it is parried: nothing taken, nothing spent, +{@link #PARRY_FLOW}
 * Flow, the next R empowered. Then {@link #PARRY_COOLDOWN} before the next. (0.18.24) The timing bar under the crosshair
 * shows that window (gold), grey while the parry cools down ({@link Guard#showPower}), and flashes on a parry.</li>
 * <li>Katana parry, R unlocked: humanoids reel and are stunned, and you answer with a slash (the riposte).</li>
 * <li>Katana or knife guard: projectiles fly back at their shooter ({@link #reflectAim} / {@link #reflectSpeed} grow with
 * mastery). Fire charges, shulker bullets and magic only once ascended.</li>
 * </ul>
 * The damage itself is cut in {@code DarktideBlockMixin} (LivingEntity.applyItemBlocking, so vanilla treats it like a
 * shield block); the bounce in {@code DarktideDeflectMixin} (Entity.deflection).
 */
public final class DarktideGuard {
	public static final double FRONT_DEGREES = 150.0;
	static final float BLOCK_SHARE = 0.75F;
	static final float STARTER_BLOCK_SHARE = 0.5F;
	static final float FLOW_PER_DAMAGE = 2.0F;
	/** A reflected projectile's Flow cost (its damage isn't known before it lands). */
	static final float REFLECT_FLOW = 6.0F;
	public static final int PARRY_TICKS = 8;
	static final int PARRY_COOLDOWN = 20;
	static final float PARRY_FLOW = 8.0F;
	/** How long a parry empowers the next R. */
	static final int EMPOWER_TICKS = 80;
	/** Walk speed while guarding: unarmed or knives / with a katana. */
	static final double GUARD_SPEED = 0.35, GUARD_SPEED_KATANA = 0.75;
	/** Guard break: staggered (stunned) for this long, and no guard for this long. */
	static final int STAGGER_TICKS = 12, BREAK_LOCK_TICKS = 40;
	/** The riposte: stun on a humanoid, damage on top of the katana's, shove for anything else. */
	static final int RIPOSTE_STUN_TICKS = 24;
	static final float RIPOSTE_DAMAGE = 10.0F;
	static final double PARRY_KNOCKBACK = 0.9;
	/** Reflect at mastery level 1 and 4 (in between, evenly): aim (how tightly at the shooter's chest) and speed kept. */
	static final double REFLECT_AIM_MIN = 0.2, REFLECT_AIM_MAX = 0.7;
	static final double REFLECT_SPEED_MIN = 0.3, REFLECT_SPEED_MAX = 0.9;
	/** At the worst aim, how far off (radians) a reflection may go. */
	static final double REFLECT_MAX_SPREAD = 0.6;

	private static final Identifier GUARD_SPEED_ID = JaymosPowers.id("darktide_guard_speed");

	/** Reflections waiting for the end of the tick, when their new owner and course are set for good. */
	private record Pending(Projectile projectile, ServerPlayer by, Vec3 velocity) {
	}

	private static final List<Pending> PENDING = new ArrayList<>();

	private DarktideGuard() {
	}

	/** What the tide makes of the core's guard. */
	static final class Art implements com.jaymospowers.fight.GuardArt {
		@Override
		public boolean met(ServerPlayer player, @Nullable LivingEntity attacker, @Nullable Projectile shot, boolean parry, float power) {
			if (!DarktidePower.has(player) || !DarktideWeapons.canGuard(player)) {
				return false;
			}
			DarktideLive live = DarktidePower.live(player);
			boolean back = shot != null && blade(player) && reflectable(player, shot);
			if (parry) {
				if (player.level().getGameTime() >= live.parryReadyAt) {
					parry(player, attacker, true);
				}
			} else if (!payOrBreak(player, live, back ? REFLECT_FLOW : FLOW_PER_DAMAGE * power, power)) {
				return true;
			}
			if (back) {
				queueReflection(player, shot);
			}
			return true;
		}
	}

	/** Whether the core's guard is the one that answers for {@code player} now. */
	private static boolean core(ServerPlayer player) {
		return com.jaymospowers.fight.Guard.governs(player);
	}

	// ---- the guard ----------------------------------------------------------------------------------------------------

	static void setGuard(ServerPlayer player, boolean up) {
		if (!DarktidePower.has(player)) {
			return;
		}
		DarktideLive live = DarktidePower.live(player);
		if (!up) {
			drop(player);
			return;
		}
		long now = player.level().getGameTime();
		if (live.guarding || DarktideUnder.away(player) || !player.isAlive() || player.isSpectator() || now < live.guardLockedUntil || !DarktideWeapons.canGuard(player)
			|| DarktideStatus.stunned(player) || live.gedan != null) {
			return;
		}
		live.guarding = true;
		live.guardStart = now;
		player.setAttached(DarktideState.GUARD, now);
		speed(player);
	}

	static void drop(ServerPlayer player) {
		DarktideLive live = DarktidePower.liveIfAny(player);
		if (live != null) {
			live.guarding = false;
		}
		player.removeAttached(DarktideState.GUARD);
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(GUARD_SPEED_ID);
		}
	}

	private static void speed(ServerPlayer player) {
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null && core(player)) {
			speed.removeModifier(GUARD_SPEED_ID); // (the core's guard slows you itself)
		} else if (speed != null) {
			double factor = DarktideWeapons.kit(player) == DarktideWeapons.Kit.KATANA ? GUARD_SPEED_KATANA : GUARD_SPEED;
			speed.addOrUpdateTransientModifier(new AttributeModifier(GUARD_SPEED_ID, factor - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	static void tick(ServerPlayer player, DarktideLive live) {
		if (!live.guarding) {
			return;
		}
		if (!DarktideWeapons.canGuard(player) || DarktideStatus.stunned(player) || live.gedan != null) {
			drop(player);
			return;
		}
		if (player.tickCount % 10 == 0) {
			speed(player);
		}
	}

	public static boolean guarding(Entity entity) {
		return entity.getAttached(DarktideState.GUARD) != null;
	}

	/** Whether {@code from} is in front of {@code player}, within the guard's arc. */
	static boolean inFront(ServerPlayer player, @Nullable Vec3 from) {
		if (from == null) {
			return false;
		}
		Vec3 to = from.subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-4) {
			return true;
		}
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		double cos = to.normalize().dot(look);
		return cos >= Math.cos(Math.toRadians(FRONT_DEGREES / 2.0));
	}

	private static boolean parryWindow(ServerPlayer player, DarktideLive live) {
		long now = player.level().getGameTime();
		return now - live.guardStart <= PARRY_TICKS && now >= live.parryReadyAt;
	}

	/** {@link #parryWindow(ServerPlayer, DarktideLive)} grown or shrunk by {@code shift} ticks (guard stances: the blow's line). */
	private static boolean parryWindow(ServerPlayer player, DarktideLive live, int shift) {
		long now = player.level().getGameTime();
		return now - live.guardStart <= PARRY_TICKS + shift && now >= live.parryReadyAt;
	}

	// ---- blocking (DarktideBlockMixin) --------------------------------------------------------------------------------

	/**
	 * How much of {@code damage} the guard takes, or -1 when it has nothing to do with this hit (vanilla's own shield
	 * logic then runs as usual).
	 */
	public static float blocked(LivingEntity self, ServerLevel level, DamageSource source, float damage) {
		if (!(self instanceof ServerPlayer player) || !DarktidePower.has(player) || damage <= 0.0F) {
			return -1.0F;
		}
		DarktideLive live = DarktidePower.live(player);
		if (!live.guarding || core(player) && com.jaymospowers.fight.Guard.lined(player, source)) {
			return -1.0F; // (it came round the core's guard)
		}
		boolean projectile = source.is(DamageTypeTags.IS_PROJECTILE);
		Entity direct = source.getDirectEntity();
		boolean melee = !projectile && direct instanceof LivingEntity && direct == source.getEntity();
		if (!projectile && !melee || source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_EXPLOSION)
			|| source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypeTags.WITCH_RESISTANT_TO) || !projectile && source.is(DamageTypeTags.IS_FIRE)) {
			return -1.0F;
		}
		if (!inFront(player, source.getSourcePosition())) {
			return -1.0F;
		}
		// Andy: "darktide can block unparryable projectiles. it animates him swinging away at it whenever they impact the
		// guard": every shot the guard meets, a ball or a tagged one too, is seen swatted aside
		if (projectile) {
			swat(player, source.getSourcePosition());
		}
		// a blade turns arrows back at their shooter (those that came through the damage path, like WeaponMod's bullets)
		if (projectile && direct instanceof Projectile shot && blade(player) && reflectable(player, shot)) {
			if (parryWindow(player, live, 0)) {
				parry(player, null, false);
			} else if (!payOrBreak(player, live, REFLECT_FLOW, damage)) {
				return 0.0F;
			}
			queueReflection(player, shot);
			return damage;
		}
		if (parryWindow(player, live, 0)) {
			parry(player, melee ? (LivingEntity) direct : null, false);
			return damage;
		}
		// (guard stances) all of it on the covered line, little on the open one
		float share = Mastery.starterOnly(player) ? STARTER_BLOCK_SHARE : BLOCK_SHARE;
		float cost = FLOW_PER_DAMAGE * damage;
		if (live.flow >= cost) {
			live.flow -= cost;
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BLOCK.value(), SoundSource.PLAYERS, 0.8F, 1.2F);
			if (DarktideBlade.is(player.getMainHandItem())) {
				if (melee) {
					Contact.splash(level, player.getEyePosition().add(player.getLookAngle().scale(0.8)).add(0, -0.3, 0));
				}
			} else {
				level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.9F), player.getX(), player.getY() + 1.2, player.getZ(), 10, 0.3, 0.3, 0.3, 0.1);
			}
			return damage * share;
		}
		// this hit empties Flow: what Flow could pay for is blocked, the rest goes through, and the guard breaks
		float covered = live.flow / FLOW_PER_DAMAGE;
		live.flow = 0.0F;
		breakGuard(player);
		return Math.min(damage, covered) * share;
	}

	/** Pays a block's Flow; with too little, the guard breaks instead (returns false). */
	private static boolean payOrBreak(ServerPlayer player, DarktideLive live, float cost, float damage) {
		if (live.flow >= cost) {
			live.flow -= cost;
			return true;
		}
		live.flow = 0.0F;
		breakGuard(player);
		return false;
	}

	static void breakGuard(ServerPlayer player) {
		DarktideLive live = DarktidePower.live(player);
		drop(player);
		com.jaymospowers.fight.Guard.broken(player, BREAK_LOCK_TICKS);
		live.guardLockedUntil = player.level().getGameTime() + BREAK_LOCK_TICKS;
		DarktideStatus.stun(player, STAGGER_TICKS);
		DarktideMove.play(player, DarktideMove.STAGGER, DarktideMove.STAGGER_TICKS, 0);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHIELD_BREAK.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
		player.level().sendParticles(MagicFx.miasma(DarktideLooks.INK, 1.6F), player.getX(), player.getY() + 1.2, player.getZ(), 16, 0.3, 0.4, 0.3, 0.08);
		com.jaymospowers.core.Shakes.send(player, 0.8F);
	}

	/** A parry: nothing taken or spent, Flow gained, the next R empowered; a katana answers. {@code core}: the core's guard made it, and throws the attacker back itself. */
	private static void parry(ServerPlayer player, @Nullable LivingEntity attacker, boolean core) {
		DarktideLive live = DarktidePower.live(player);
		com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.parry", 1);
		ServerLevel level = player.level();
		long now = level.getGameTime();
		live.parryReadyAt = now + PARRY_COOLDOWN;
		if (!core) {
			com.jaymospowers.fight.Guard.cue(player, attacker, false);
		}
		DarktidePower.addFlow(player, PARRY_FLOW);
		live.empoweredUntil = now + EMPOWER_TICKS;
		// the next blow is a riposte, and a move started now keeps half its wind-up (the special cancel)
		Mastery.used(player);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.35F, 1.9F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 1.4F);
		Vec3 at = player.getEyePosition().add(player.getLookAngle().scale(0.8));
		// the blow turned: a pale ring off the guard, facing whoever swung
		MagicFx.ring(level, at.add(0.0, -0.3, 0.0), player.getLookAngle(), 0.9F, DarktideLooks.PALE, MagicFx.RING_TICKS);
		if (!DarktideBlade.is(player.getMainHandItem())) {
			level.sendParticles(MagicFx.mote(DarktideLooks.PALE, 0.6F), at.x, at.y - 0.3, at.z, 6, 0.25, 0.25, 0.25, 0.05);
		} else if (!core && attacker != null) {
			// Core contacts and projectile swats already carry their own spray.
			Contact.splash(level, at.add(0, -0.3, 0));
		}
		boolean katana = DarktideWeapons.kit(player) == DarktideWeapons.Kit.KATANA;
		// any parry is a step toward the Abyssal Tide: fists and knives too
		DarktidePower.countParry(player);
		if (attacker == null || !attacker.isAlive()) {
			DarktideNet.fx(player, player, new DarktideNet.Fx(DarktideNet.Fx.PARRY, player.getId(), -1));
			return;
		}
		if (katana && Mastery.isUnlocked(player, PowerKey.ABILITY_1)) {
			if (DarktideStatus.humanoid(attacker)) {
				DarktideStatus.stun(attacker, RIPOSTE_STUN_TICKS);
				if (!core || !com.jaymospowers.fight.Swing.answer(player, RIPOSTE_DAMAGE, struck -> riposted(player, struck))) {
					DarktideStatus.reel(attacker, player.position());
					riposte(player, attacker);
				}
			} else if (!core) {
				shove(player, attacker, PARRY_KNOCKBACK * 1.6);
				DarktideNet.fx(player, player, new DarktideNet.Fx(DarktideNet.Fx.PARRY, player.getId(), attacker.getId()));
			} else {
				DarktideNet.fx(player, player, new DarktideNet.Fx(DarktideNet.Fx.PARRY, player.getId(), attacker.getId()));
			}
		} else {
			if (!core) {
				shove(player, attacker, PARRY_KNOCKBACK);
			}
			DarktideNet.fx(player, player, new DarktideNet.Fx(DarktideNet.Fx.PARRY, player.getId(), attacker.getId()));
		}
	}

	/** The katana's answer: an instant slash from the shoulder across the body, a flash, a streak of darkness, a freeze frame. */
	private static void riposte(ServerPlayer player, LivingEntity target) {
		ServerLevel level = player.level();
		DarktideMove.play(player, DarktideMove.RIPOSTE, DarktideMove.RIPOSTE_TICKS, 0);
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		float damage = RIPOSTE_DAMAGE + (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		target.damageCooldownTime = 0;
		target.hurtServer(level, level.damageSources().playerAttack(player), damage);
		riposted(player, target);
	}

	/** The riposte has cut {@code target}: the flash, the streak and the freeze frame. */
	private static void riposted(ServerPlayer player, LivingEntity target) {
		ServerLevel level = player.level();
		com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.riposte", 1);
		DarktideStatus.legHit(player, target);
		Vec3 mid = target.position().add(0.0, target.getBbHeight() * 0.6, 0.0);
		MagicFx.blast(level, mid.x, mid.y, mid.z, MagicFx.FLASH_RADIUS, 0xFFFFFF);
		// the streak: a diagonal line of ink from the shoulder down across
		Vec3 right = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
		Vec3 half = right.scale(1.1).add(0.0, -0.9, 0.0);
		Vec3 toward = player.position().subtract(target.position()).multiply(1.0, 0.0, 1.0);
		MagicFx.stroke(level, mid.subtract(half), mid.add(half), toward.lengthSqr() < 1.0E-6 ? null : toward.normalize().scale(0.3),
			DarktideLooks.HEAVY_STROKE, DarktideLooks.INK, DarktideLooks.CUT_TICKS + 4);
		level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		DarktideNet.fx(player, player, new DarktideNet.Fx(DarktideNet.Fx.RIPOSTE, player.getId(), target.getId()));
	}

	static void shove(Entity from, LivingEntity target, double strength) {
		Vec3 away = target.position().subtract(from.position()).multiply(1.0, 0.0, 1.0);
		if (away.lengthSqr() < 1.0E-4) {
			return;
		}
		away = away.normalize().scale(strength);
		target.setDeltaMovement(target.getDeltaMovement().add(away.x, 0.25, away.z));
		target.syncVelocity = true;
	}

	// ---- reflect (DarktideDeflectMixin) -------------------------------------------------------------------------------

	/** Keep the splash at the guard even when the source position is the shooter. */
	private static void swat(ServerPlayer player, @Nullable Vec3 from) {
		if (DarktideBlade.is(player.getMainHandItem())) {
			Vec3 eye = player.getEyePosition();
			Vec3 direction = from == null ? player.getLookAngle() : from.subtract(eye).normalize();
			Contact.splash(player.level(), eye.add(direction.scale(0.8)).add(0, -0.3, 0));
		}
	}

	private static boolean blade(ServerPlayer player) {
		DarktideWeapons.Kit kit = DarktideWeapons.kit(player);
		return kit == DarktideWeapons.Kit.KATANA || kit == DarktideWeapons.Kit.KNIFE;
	}

	/** Fire charges, shulker bullets, potions and other powers' projectiles are magic: a mastered guard sends them back. */
	static boolean reflectable(ServerPlayer player, Projectile projectile) {
		if (DarktidePower.mastered(player)) {
			return true;
		}
		boolean magic = projectile instanceof AbstractHurtingProjectile || projectile instanceof ShulkerBullet
			|| projectile instanceof AbstractThrownPotion
			|| JaymosPowers.MOD_ID.equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType()).getNamespace());
		return !magic;
	}

	/**
	 * Entity.deflection for a player: a guarding Darktide blade sends {@code projectile} back (or null: the usual path,
	 * where the guard still blocks it).
	 */
	public static @Nullable ProjectileDeflection deflection(Entity self, Projectile projectile) {
		if (!(self instanceof ServerPlayer player) || !DarktidePower.has(player) || projectile.getOwner() == player) {
			return null;
		}
		DarktideLive live = DarktidePower.live(player);
		if (!live.guarding || core(player) && !com.jaymospowers.fight.Guard.guards(player) || !blade(player) || !reflectable(player, projectile) || !inFront(player, projectile.position())) {
			return null;
		}
		if (parryWindow(player, live)) {
			parry(player, null, false);
		} else if (!payOrBreak(player, live, REFLECT_FLOW, REFLECT_FLOW)) {
			return null;
		}
		swat(player, projectile.position());
		Vec3 velocity = reflectVelocity(player, projectile);
		com.jaymospowers.core.trials.PowerTrials.count(player, "darktide.reflect", 1);
		PENDING.add(new Pending(projectile, player, velocity));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.8F, 1.6F);
		return (p, entity, random, power) -> {
			p.setDeltaMovement(velocity);
			p.needsSync = true;
		};
	}

	private static void queueReflection(ServerPlayer player, Projectile projectile) {
		PENDING.add(new Pending(projectile, player, reflectVelocity(player, projectile)));
	}

	/** Mastery level (1-4) → aim and speed: {@code AIM_MIN..MAX}, {@code SPEED_MIN..MAX}. */
	static double reflectAim(ServerPlayer player) {
		int level = Math.max(1, Mastery.unlocked(player));
		return REFLECT_AIM_MIN + (REFLECT_AIM_MAX - REFLECT_AIM_MIN) * (level - 1) / 3.0;
	}

	static double reflectSpeed(ServerPlayer player) {
		int level = Math.max(1, Mastery.unlocked(player));
		return REFLECT_SPEED_MIN + (REFLECT_SPEED_MAX - REFLECT_SPEED_MIN) * (level - 1) / 3.0;
	}

	private static Vec3 reflectVelocity(ServerPlayer player, Projectile projectile) {
		Vec3 incoming = projectile.getDeltaMovement();
		double speed = Math.max(0.6, incoming.length()) * reflectSpeed(player);
		Entity shooter = projectile.getOwner();
		Vec3 dir;
		if (shooter != null && shooter != player && shooter.isAlive()) {
			Vec3 chest = shooter.position().add(0.0, shooter.getBbHeight() * 0.6, 0.0);
			dir = chest.subtract(projectile.position()).normalize();
		} else {
			dir = incoming.lengthSqr() > 1.0E-6 ? incoming.normalize().scale(-1.0) : player.getLookAngle();
		}
		double spread = (1.0 - reflectAim(player)) * REFLECT_MAX_SPREAD;
		var random = player.getRandom();
		dir = dir.add((random.nextDouble() - 0.5) * 2.0 * spread, (random.nextDouble() - 0.5) * spread, (random.nextDouble() - 0.5) * 2.0 * spread)
			.normalize();
		// a touch of lift so arrows reach a distant shooter
		return dir.scale(speed).add(0.0, 0.05, 0.0);
	}

	static void tickReflections() {
		if (PENDING.isEmpty()) {
			return;
		}
		for (Pending pending : PENDING) {
			Projectile p = pending.projectile;
			if (p.isRemoved()) {
				continue;
			}
			p.setOwner(pending.by);
			p.setDeltaMovement(pending.velocity);
			p.needsSync = true;
			p.syncVelocity = true;
		}
		PENDING.clear();
	}

	// ---- damage events ------------------------------------------------------------------------------------------------

	/** Gedan's hold parries, the sunken can't be hurt; a hit during a roll's window spoils the evasion. */
	static boolean allowDamage(LivingEntity entity, DamageSource source, float amount) {
		if (!(entity instanceof ServerPlayer player) || !DarktidePower.has(player)) {
			return true;
		}
		DarktideLive live = DarktidePower.live(player);
		if (live.gedan != null) {
			if (live.gedan.released >= 0) {
				return false;
			}
			if (source.getEntity() instanceof LivingEntity attacker && attacker != player && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
				DarktideGedan.parry(player, live, attacker);
				return false;
			}
		}
		if (live.dash != null && live.dash.target >= 0 && !com.jaymospowers.core.wounds.ValorSkill.pierces(source)) {
			// mid-flurry: untouchable, like the sunken (but not to a Valor-coated blow, 0.18.8)
			return false;
		}
		if (live.rollStart >= 0 && source.getEntity() != null) {
			live.rollHit = true;
		}
		return true;
	}

	/** A Darktide user's own melee hit can cripple (aimed at the legs); a hit on them calls their risen shadows. */
	static void afterDamage(LivingEntity entity, DamageSource source, float base, float taken, boolean blocked) {
		if (source.getEntity() instanceof ServerPlayer player && DarktidePower.has(player) && entity != player) {
			if (source.getDirectEntity() == player && taken > 0.0F) {
				DarktideStatus.legHit(player, entity);
			}
			DarktideTide.enemy(player, entity);
		}
		DarktideBells.stopped(entity, source, blocked);
		DarktideUnseen.struck(entity, source, taken);
		if (entity instanceof ServerPlayer player && taken > 0.0F) {
			DarktideCrescent.hurt(player, source, taken);
		}
		if (entity instanceof ServerPlayer player && DarktidePower.has(player) && source.getEntity() instanceof LivingEntity attacker && attacker != player) {
			DarktideTide.enemy(player, attacker);
		}
	}
}
