package com.jaymospowers.combat;

import com.jaymospowers.stamina.Feathers;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Bare hands' block in combat mode: with nothing in hand that blocks, the guard key brings both fists up over the face
 * (the {@code gauntlet} guard pose, {@link FieryCombat#GUARDING}). It was bare hands' block; Andy's pick (2026-12-16):
 * "bare-hand block = our bare guard with our parry as the perfect block; shields and weapons stay on our guard". The same
 * guard as Vanilla+'s (Kitchen's {@code pw.combat.BareGuard}), paid for in feathers as a weapon's guard is here.
 * <ul>
 * <li>A melee blow from ahead ({@link Guard#GUARD_ANGLE}) is stopped whole, for feathers
 * ({@link Guard#BLOCK_COST_PER_DAMAGE}, at least {@link Guard#BLOCK_COST_MIN}); it fills the posture bar. Short of
 * feathers, the guard breaks ({@link Guard#breakBare}) and the blow lands.</li>
 * <li>One caught in the first {@link Guard#PERFECT_TICKS} of the raise (Andy's KingdomCome pick d2), on the side the
 * blow comes from (d3, {@link Guard#facesBlow}), is parried: our parry ({@link Guard#parried}), its riposte
 * readied and Fiery's opening on the one who threw it.</li>
 * <li>A yellow blow ({@link Guard#UNBLOCKABLE_TAG}) only a parry stops; a red one ({@link Guard#UNPARRYABLE_TAG}) nothing.</li>
 * </ul>
 * Mid-swing or flinching the fists stay down ({@link Tempo#guardLocked}), as a weapon's guard does. The client says when
 * the key is held for this ({@code Fighting.Block}): only it knows when a power's own guard or counter takes the key.
 */
public final class BareGuard {
	/** Knocked down (a kick, a bash), the fists stay down this long (ticks). */
	public static final int KNOCKED_TICKS = 10;
	/** Who holds the key for it (server), when each one's fists came up, and until when they're knocked down. */
	private static final Set<UUID> ASKING = ConcurrentHashMap.newKeySet();
	private static final Map<UUID, Long> RAISED = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> DOWN_UNTIL = new ConcurrentHashMap<>();

	private BareGuard() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				boolean up = up(player);
				if (up) {
					RAISED.putIfAbsent(player.getUUID(), player.level().getGameTime());
				} else {
					RAISED.remove(player.getUUID());
				}
				// (Andy, 2026-12-17: the Arrow Slit, the Long Guard and the Bastion are "the guard poses for their respective
				// lines") everyone who sees them is told the fists are up, so the line's guard is drawn (BoxingPoses); taken off
				// again when they drop, never left false, which would hide a weapon's raised guard (FieryCombatClient.guarding)
				if (up) {
					FieryCombat.guarding(player, true);
				} else if (player.hasAttached(FieryCombat.GUARDING)) {
					player.removeAttached(FieryCombat.GUARDING);
				}
			}
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(BareGuard::allowDamage);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			ASKING.remove(id);
			RAISED.remove(id);
			DOWN_UNTIL.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ASKING.clear();
			RAISED.clear();
			DOWN_UNTIL.clear();
		});
	}

	/** The client's word: the guard key is held for bare hands' block, or let go. */
	public static void held(ServerPlayer player, boolean up) {
		if (up) {
			ASKING.add(player.getUUID());
		} else {
			ASKING.remove(player.getUUID());
		}
	}

	/** Whether the guard key would bring {@code player}'s bare fists up: combat mode, empty main hand, nothing that blocks. */
	public static boolean can(Player player) {
		return CombatStance.on(player) && player.getMainHandItem().isEmpty() && GuardKey.guardHand(player) == null
			&& player.isAlive() && !player.isSpectator();
	}

	/** Whether {@code player}'s bare fists are up just now (server). */
	public static boolean up(Player player) {
		if (!(player instanceof ServerPlayer) || !ASKING.contains(player.getUUID()) || !can(player) || Tempo.guardLocked(player)
			|| player.isUsingItem() || Fighting.cantFight(player)) {
			return false;
		}
		Long down = DOWN_UNTIL.get(player.getUUID());
		return down == null || player.level().getGameTime() >= down;
	}

	/** Whether {@code player}'s client says the guard key is held for bare hands' block (server). */
	public static boolean asking(Player player) {
		return ASKING.contains(player.getUUID());
	}

	/** Whether {@code player}'s fists are knocked or beaten down just now (a kick, a bash, a broken guard). */
	public static boolean knocked(Player player) {
		Long down = DOWN_UNTIL.get(player.getUUID());
		return down != null && player.level().getGameTime() < down;
	}

	/** Whether {@code player}'s fists came up so lately that a blow meeting them now is parried. */
	public static boolean parryWindow(Player player) {
		Long raised = RAISED.get(player.getUUID());
		// (Andy's KingdomCome pick d2) the perfect window everyone has, by Keen Timing's rank
		return raised != null && up(player) && player.level().getGameTime() - raised <= Guard.PERFECT_TICKS[player instanceof ServerPlayer server ? PassiveBlocks.keenTiming(server) : 0];
	}

	/** Whether {@code attacker} is in front of {@code player}, where raised fists cover. */
	public static boolean ahead(Player player, LivingEntity attacker) {
		Vec3 look = player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
		Vec3 to = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-6 || to.lengthSqr() < 1.0E-6) {
			return true;
		}
		return look.normalize().dot(to.normalize()) >= Math.cos(Math.toRadians(Guard.GUARD_ANGLE));
	}

	/** Knocks {@code player}'s raised fists down for a moment ({@code combat.Bash}'s kick). True if they were up. */
	public static boolean knockDown(ServerPlayer player) {
		boolean was = up(player);
		if (was) {
			DOWN_UNTIL.put(player.getUUID(), player.level().getGameTime() + KNOCKED_TICKS);
			RAISED.remove(player.getUUID());
		}
		return was;
	}

	/** Any blow but the string's (which asks {@link #meet} itself): stopped by raised fists, or not. */
	private static boolean allowDamage(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0.0F || !(victim instanceof ServerPlayer player) || !up(player)
			|| !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker || attacker == victim
			|| source.is(DamageTypeTags.BYPASSES_SHIELD) || source.is(DamageTypeTags.IS_PROJECTILE) || !ahead(player, attacker)) {
			return true;
		}
		// (Andy's KingdomCome pick d3) fists not facing the blow's side only block it
		boolean parry = parryWindow(player) && Guard.facesBlow(player, attacker, ItemStack.EMPTY);
		if (Guard.unblockable(source) && !parry) {
			return true;
		}
		if (parry && attacker.entityTags().contains(Guard.UNPARRYABLE_TAG)) {
			return true;
		}
		return !meet(player, attacker, damage, parry, source.getSourcePosition());
	}

	/**
	 * {@code attacker}'s blow of {@code damage} meets {@code player}'s raised fists: parried ({@code parry}), or blocked for
	 * feathers. True if it was stopped; false if it broke the guard and lands.
	 */
	public static boolean meet(ServerPlayer player, LivingEntity attacker, float damage, boolean parry, @org.jspecify.annotations.Nullable Vec3 from) {
		if (parry && !RiposteChains.pay(player, attacker)) {
			// (Andy's riposte chains c2) a parry deep in a chain costs feathers: with none left the fists are beaten down
			DOWN_UNTIL.put(player.getUUID(), player.level().getGameTime() + Guard.BREAK_STAGGER);
			RAISED.remove(player.getUUID());
			Guard.breakBare(player);
			// (Andy's pick b-part) the block is heard, then the blow that got past it
			BlockSounds.fists(player, damage);
			IncomingBlows.met(player, attacker, IncomingBlows.PAST);
			return false;
		}
		if (parry) {
			Guard.parried(player, attacker, from, false);
			Tempo.riposteReady(player, Guard.PARRY_RIPOSTE_TICKS);
			FieryCombat.parried(player, attacker, false);
			com.jaymospowers.core.HitStop.hit(player, attacker, 2);
			return true;
		}
		// (Andy's KingdomCome pick d5) by the blow's weight and how little bare arms take of it
		int cost = Guard.blockCost(player, attacker, ItemStack.EMPTY, damage);
		if (!Feathers.spend(player, cost)) {
			// (run out: the fists are beaten down and the blow comes through)
			DOWN_UNTIL.put(player.getUUID(), player.level().getGameTime() + Guard.BREAK_STAGGER);
			RAISED.remove(player.getUUID());
			Guard.breakBare(player);
			// (Andy's pick b-part) the block is heard, then the blow that got past it
			BlockSounds.fists(player, damage);
			// (the cue on the crosshair shows it got past)
			IncomingBlows.met(player, attacker, IncomingBlows.PAST);
			// (Andy's KingdomCome pick d5) and a share of it through the broken guard, not the whole
			return Guard.dryThrough(player, attacker, damage);
		}
		Fighting.clashFeel("BLOCK", attacker, player, Fighting.LIGHT_STOP);
		// (Andy, 2026-12-17: "there should feedback on blocked or parried hits", then "im still hearing hit impacts instead of
		// blocks") a block on the forearms is a dull leathery thud, never a punch landing; the cue on the crosshair and the
		// trainer's word say it was blocked, as a weapon's block does (IncomingBlows.blocked)
		BlockSounds.fists(player, damage);
		IncomingBlows.met(player, attacker, IncomingBlows.BLOCKED);
		Learning.guarded(player, attacker);
		return true;
	}
}
