package com.jaymospowers.power.arsenal;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.stamina.Feathers;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * The Close stance's moves, on the guard key's clicks (Andy, 2026-12-12: "change close so that F is always guard, and your
 * kick and shove change, you should spin the sword or any non relic blade like dante's prop shredder, and you should throw
 * the weapon with f+m1, summoning pinned or relic weapons back"). F itself is the plain guard in Close
 * ({@link ArsenalLeaning#ownsGuardKey}); what were the kick and the shove there are now:
 * <ul>
 * <li><b>F + left click</b> (a tap, {@link #tap}): the weapon in the main hand is thrown, as the Q throw throws it
 * ({@link WeaponThrow#hurl}); Sunfang goes spinning, its own throw ({@link RelicWeapons#throwSunfang}). A relic or your
 * pinned weapon ({@link ArsenalArmory#pinned}) comes back through a rift once it has struck or stuck
 * ({@link ThrownWeapon#riftHome}); anything else lies where it fell, or stays in what it struck, as any thrown weapon. With
 * nothing in hand to throw it summons home every relic and pinned weapon of yours still out ({@link #callHome}). With
 * nothing to throw and nothing out, it's the shove, as anywhere.</li>
 * <li><b>F + right click</b> ({@link #kick}): a blade in the main hand that isn't a relic (a sword, an axe, anything that
 * cuts: {@link Dismember#blade}) spins in front of you like Dante's Prop Shredder ({@link #spin}): it cuts everything in
 * front over and over, draws them onto the blade and holds them up off the ground, and the last turn throws them off. A
 * relic with an art (main hand first, then the off hand) uses its art ({@link RelicWeapons#art}). Anything else (bare
 * hands, a mace, a shield) is the kick, as anywhere.</li>
 * </ul>
 * The held press and Sneak + held press (the grab, the charged bash) are left as they are everywhere ({@code Bash}).
 */
public final class ArsenalClose {
	// ===== the knobs ================================================================================================
	/** The throw: how far wound up it counts as (0-1, of the Q throw's wind-up). */
	static final float THROW_CHARGE = 0.5F;
	/** How far away (blocks) relics and the pinned weapon you threw hear a call home. */
	static final double CALL_RANGE = 128.0;

	/** The spin (its length is {@link Bash#PROP_TICKS}): how often it cuts (ticks), and each cut's share of the blade's own blow. */
	static final int SPIN_EVERY = 4;
	static final float SPIN_SHARE = 0.25F;
	/** How far in front it reaches (blocks), and how wide round the front (degrees each side). */
	static final double SPIN_REACH = 3.0, SPIN_ANGLE = 55.0;
	/**
	 * What it catches is held this far in front (blocks) at this height over your feet, drawn there this hard (share of the
	 * gap a tick, at most {@link #SPIN_DRAW_MOST} blocks a tick), lifted this much when first caught and kept up this much after.
	 */
	static final double SPIN_HOLD = 1.9, SPIN_HOLD_HEIGHT = 0.7, SPIN_DRAW = 0.35, SPIN_DRAW_MOST = 0.45, SPIN_FIRST_LIFT = 0.42, SPIN_KEEP_UP = 0.08;
	/** The last turn throws them off the blade: out (blocks a tick) and up. */
	static final double SPIN_FLING = 0.9, SPIN_FLING_UP = 0.35;
	/** Anything bulkier than this (width x width x height, blocks; a person is about 0.65, an iron golem 5.3) is cut but not lifted or drawn in. */
	static final double SPIN_TOO_HEAVY = 2.5;
	/** Feathers it costs, the wait after it ends before the next (ticks), and your speed while it spins (taken off, a share). */
	static final int SPIN_FEATHERS = 3, SPIN_COOLDOWN = 30;
	static final double SPIN_SLOW = -0.55;
	// ================================================================================================================

	private static final Identifier SLOW_ID = JaymosPowers.id("arsenal_close_spin");

	/** A spin under way: when it began (game time), the blade spun, and everyone it has caught. */
	private record Spin(long start, Item blade, Set<Integer> caught) {
	}

	private static final Map<ServerPlayer, Spin> SPINS = new WeakHashMap<>();
	/** When each may spin again (game time). */
	private static final Map<ServerPlayer, Long> NEXT = new WeakHashMap<>();

	private ArsenalClose() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ArsenalClose::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SPINS.clear();
			NEXT.clear();
		});
	}

	// ---- F + left click ---------------------------------------------------------------------------------------------

	/** Whether {@code player}'s F + left click is the throw just now (an Arsenal in Close with something to throw): no lunge with it. */
	public static boolean throwsOnTap(Player player) {
		return ArsenalLeaning.close(player) && (ArsenalCloseMoves.hasRoundTrip(player) || Dismember.blade(player.getMainHandItem()));
	}

	/** A tap of F + left click (from {@code GrabPick}): true when Close took it (a throw or a call home), false for the grab. */
	public static boolean tap(ServerPlayer player) {
		if (!ArsenalLeaning.close(player) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		ItemStack main = player.getMainHandItem();
		if (RelicWeapons.sunfang(main)) {
			stopGuard(player);
			RelicWeapons.throwSunfang(player);
			return true;
		}
		if (ArsenalCloseMoves.tryRoundTrip(player)) {
			stopGuard(player);
			return true;
		}
		return callHome(player) > 0;
	}

	/** Whether {@code stack}, thrown by {@code player}, comes back to the hand: a relic, or their pinned weapon. */
	static boolean comesHome(Player player, ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		Item pinned = ArsenalArmory.pinned(player);
		return ArsenalRelics.is(stack) || stack.getItem() instanceof RelicWeapons.Relic || stack.getItem() instanceof RelicWeapons.Shield
			|| pinned != null && stack.is(pinned);
	}

	/** Every relic and pinned weapon {@code player} threw that is still out (in this world, within {@link #CALL_RANGE}) is summoned home. How many came. */
	static int callHome(ServerPlayer player) {
		ServerLevel level = player.level();
		List<ThrownWeapon> out = level.getEntitiesOfClass(ThrownWeapon.class, player.getBoundingBox().inflate(CALL_RANGE),
			w -> w.isAlive() && w.getOwner() == player && comesHome(player, w.getPickupItemStackOrigin()));
		for (ThrownWeapon weapon : out) {
			weapon.summonHome(player);
		}
		if (!out.isEmpty()) {
			player.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.6F, 1.4F);
		}
		return out.size();
	}

	/** A raised guard comes down for a move (it's in F's hold). */
	private static void stopGuard(ServerPlayer player) {
		if (player.isBlocking()) {
			player.stopUsingItem();
		}
	}

	// ---- F + right click --------------------------------------------------------------------------------------------

	/** Whether {@code stack} is spun by F + right click in Close: a blade that is a weapon and no relic. */
	public static boolean spins(ItemStack stack) {
		return !stack.isEmpty() && com.jaymospowers.gear.WeaponKind.carry(stack) != null && Dismember.blade(stack) && !ArsenalRelics.is(stack)
			&& !(stack.getItem() instanceof RelicWeapons.Relic);
	}

	/** F + right click (from {@code Bash}): true when Close took it (the spin or a relic's art), false for the kick. */
	public static boolean kick(ServerPlayer player) {
		if (!ArsenalLeaning.close(player) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		ItemStack main = player.getMainHandItem();
		if (main.getItem() instanceof RelicWeapons.Relic) {
			stopGuard(player);
			RelicWeapons.art(player);
			return true;
		}
		if (spins(main)) {
			spin(player);
			return true;
		}
		if (RelicWeapons.artHand(player) != null) {
			stopGuard(player);
			RelicWeapons.art(player);
			return true;
		}
		return false;
	}

	/** Whether {@code player} is spinning a blade just now (server). */
	public static boolean spinning(Player player) {
		return player instanceof ServerPlayer server && SPINS.containsKey(server);
	}

	/** The blade spin starts, if it's ready and paid for. */
	static void spin(ServerPlayer player) {
		long now = player.level().getGameTime();
		Long next = NEXT.get(player);
		if (SPINS.containsKey(player) || next != null && now < next || !Feathers.spend(player, SPIN_FEATHERS)) {
			return;
		}
		stopGuard(player);
		SPINS.put(player, new Spin(now, player.getMainHandItem().getItem(), new HashSet<>()));
		player.setAttached(ArsenalCloseMoves.POSE, ArsenalCloseMoves.POSE_SPIN);
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SLOW_ID);
			speed.addTransientModifier(new AttributeModifier(SLOW_ID, SPIN_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.6F, 1.6F);
	}

	private static void tick(MinecraftServer server) {
		for (Map.Entry<ServerPlayer, Spin> entry : new ArrayList<>(SPINS.entrySet())) {
			ServerPlayer player = entry.getKey();
			Spin spin = entry.getValue();
			long age = player.level().getGameTime() - spin.start();
			if (player.isRemoved() || !player.isAlive() || player.isSpectator() || !ArsenalLeaning.close(player)
				|| !player.getMainHandItem().is(spin.blade()) || age >= SPIN_TICKS) {
				end(player, age < SPIN_TICKS);
				continue;
			}
			if (age % SPIN_EVERY == 0) {
				cut(player, spin, age + SPIN_EVERY >= SPIN_TICKS);
			}
		}
	}

	/** One turn of the blade: everyone in front is cut, drawn onto it and kept up; on the {@code last} turn thrown off it. */
	private static void cut(ServerPlayer player, Spin spin, boolean last) {
		ServerLevel level = player.level();
		Vec3 look = Vec3.directionFromRotation(0.0F, player.getYRot());
		Vec3 hold = player.position().add(look.scale(SPIN_HOLD)).add(0.0, SPIN_HOLD_HEIGHT, 0.0);
		float damage = (float) Math.max(1.0, player.getAttributeValue(Attributes.ATTACK_DAMAGE)) * SPIN_SHARE;
		for (LivingEntity target : inFront(player, SPIN_REACH, SPIN_ANGLE)) {
			boolean first = spin.caught().add(target.getId());
						target.damageCooldownTime = 0;
			if (!target.hurtServer(level, player.damageSources().playerAttack(player), damage) || !target.isAlive()) {
				continue;
			}
			if (target.getBbWidth() * target.getBbWidth() * target.getBbHeight() > SPIN_TOO_HEAVY) {
				continue;
			}
			Vec3 v;
			if (last) {
				Vec3 away = target.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				away = away.lengthSqr() < 1.0E-4 ? look : away.normalize();
				v = new Vec3(away.x * SPIN_FLING, SPIN_FLING_UP, away.z * SPIN_FLING);
			} else {
				Vec3 gap = hold.subtract(target.position());
				Vec3 draw = new Vec3(gap.x, 0.0, gap.z).scale(SPIN_DRAW);
				if (draw.length() > SPIN_DRAW_MOST) {
					draw = draw.normalize().scale(SPIN_DRAW_MOST);
				}
				double up = first ? SPIN_FIRST_LIFT : gap.y > 0.0 ? SPIN_KEEP_UP + Math.min(gap.y, 1.0) * 0.2 : SPIN_KEEP_UP * 0.5;
				v = new Vec3(draw.x, up, draw.z);
			}
			target.setDeltaMovement(v);
			target.resetFallDistance();
			target.needsSync = true;
		}
		// Knock arrows and small projectiles away while spinning
		for (var proj : level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class, player.getBoundingBox().inflate(SPIN_REACH),
			p -> p.isAlive() && p.getOwner() != player)) {
			Vec3 away = proj.position().subtract(player.position()).normalize();
			proj.setDeltaMovement(away.scale(1.1));
			proj.syncVelocity = true;
		}
		Vec3 at = player.getEyePosition().add(look.scale(1.4)).add(0.0, -0.4, 0.0);
		level.sendParticles(ParticleTypes.SWEEP_ATTACK, at.x, at.y, at.z, 1, 0.0, 0.0, 0.0, 0.0);
		int color = ArsenalVoid.isVoid(player) ? ArsenalLeaning.VOID_COLOR : ArsenalLeaning.PORTAL_COLOR;
		level.sendParticles(MagicFx.mote(color, 0.6F), at.x, at.y, at.z, 4, 0.4, 0.4, 0.4, 0.05);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F,
			1.3F + level.getRandom().nextFloat() * 0.4F);
		if (last) {
			level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1.0F, 0.8F);
		}
	}

	/** The spin is over ({@code cut} short: its pose comes off now too). */
	private static void end(ServerPlayer player, boolean cut) {
		SPINS.remove(player);
		if (ArsenalCloseMoves.pose(player) == ArsenalCloseMoves.POSE_SPIN) {
			player.removeAttached(ArsenalCloseMoves.POSE);
		}
		NEXT.put(player, player.level().getGameTime() + SPIN_COOLDOWN);
		AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
		if (speed != null) {
			speed.removeModifier(SLOW_ID);
		}
		if (cut) {
		}
	}

	/** How long a spin lasts, in ticks. */
	private static final int SPIN_TICKS = 30;

	/** The living things within {@code reach} of {@code user} and {@code angle} degrees of where it faces, that it can see. */
	private static List<LivingEntity> inFront(LivingEntity user, double reach, double angle) {
		Vec3 eye = user.getEyePosition();
		Vec3 look = Vec3.directionFromRotation(0.0F, user.getYRot());
		return user.level().getEntitiesOfClass(LivingEntity.class, user.getBoundingBox().inflate(reach), e -> {
			if (e == user || !e.isAlive() || e.isSpectator() || user.isAlliedTo(e) || e.getRootVehicle() == user.getRootVehicle()
				|| e instanceof net.minecraft.world.entity.TamableAnimal pet && user instanceof Player player && pet.isOwnedBy(player)) {
				return false;
			}
			Vec3 to = e.getBoundingBox().getCenter().subtract(user.position());
			Vec3 flat = new Vec3(to.x, 0.0, to.z);
			return Math.sqrt(e.getBoundingBox().distanceToSqr(eye)) <= reach && flat.lengthSqr() >= 1.0E-4
				&& flat.normalize().dot(look) >= Math.cos(Math.toRadians(angle)) && user.hasLineOfSight(e);
		});
	}
}
