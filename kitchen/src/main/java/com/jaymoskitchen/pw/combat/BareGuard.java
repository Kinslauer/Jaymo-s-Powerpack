package com.jaymoskitchen.pw.combat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Kitchen's own bare-fisted block. In the main pack Combo Clash's block took F with nothing in hand that blocks; Vanilla+
 * has no Combo Clash, so F raised nothing at all bare-handed (Andy, Vanilla+ 2026-12-10: "I DIDNT SEE FIRST PERSON PUNCH
 * or BLOCK ANIMATIONS"). In combat mode, F with an empty main hand and nothing that blocks brings both fists up over the
 * face: a melee blow from ahead comes through at {@link #SHARE}, and one caught in the first {@link #PARRY_TICKS} of the
 * raise is knocked aside whole and staggers the one who threw it. Mid-swing or flinching the fists stay down ({@link
 * Tempo#guardLocked}), as a weapon's guard does.
 * <p>
 * Andy (Vanilla+ 2026-12-12): "middle block should defend against everything only taking from your stamina (wind) and
 * dropping your guard till it restores when empty". Raised fists are a middle guard: a blow from ahead is stopped whole
 * for wind, as on a weapon's guard ({@link Guard#BLOCK_WIND_PER_DAMAGE}); the blow that runs it out is stopped too, and
 * the fists stay down while you're winded ({@link Guard#windLocked}).
 */
public final class BareGuard {
	/** The share of a blow from ahead that still lands through raised fists (none: they pay wind for it instead). */
	public static final float SHARE = 0.0F;
	/** How long after the raise a blow is parried outright. */
	public static final int PARRY_TICKS = 4;
	/** How far round from straight ahead the fists cover, in degrees (a weapon guard's {@link Guard#GUARD_ANGLE}). */
	public static final double ANGLE = Guard.GUARD_ANGLE;
	/** When each player's fists came up (server side). */
	private static final Map<UUID, Long> RAISED = new ConcurrentHashMap<>();

	private BareGuard() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (up(player)) {
					RAISED.putIfAbsent(player.getUUID(), player.level().getGameTime());
				} else {
					RAISED.remove(player.getUUID());
				}
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RAISED.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> RAISED.clear());
	}

	/** Whether F would bring {@code player}'s bare fists up (both sides): combat mode, empty main hand, nothing that blocks. */
	public static boolean can(Player player) {
		return CombatStance.on(player) && player.getMainHandItem().isEmpty() && GuardKey.guardHand(player) == null
			&& player.isAlive() && !player.isSpectator();
	}

	/** Whether {@code player}'s bare fists are up just now (both sides). */
	public static boolean up(Player player) {
		return GuardKey.held(player) && can(player) && !Tempo.guardLocked(player) && !player.isUsingItem() && !Guard.windLocked(player);
	}

	/** The damage a blow does to {@code victim} through raised fists (from {@code BareGuardLivingMixin}). */
	public static float take(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0.0F || !(victim instanceof ServerPlayer player) || !up(player)
			|| !(source.getDirectEntity() instanceof LivingEntity attacker) || source.getEntity() != attacker || attacker == victim
			|| source.is(DamageTypeTags.BYPASSES_SHIELD) || !ahead(player, attacker)) {
			return damage;
		}
		Long raised = RAISED.get(player.getUUID());
		long now = player.level().getGameTime();
		if (raised != null && now - raised <= PARRY_TICKS) {
			// caught on the raise: knocked aside whole, and the one who threw it reels
			Stagger.stagger((ServerLevel) player.level(), attacker, player, player.position(), 1.0F, 0);
			FieryCombat.feedback(player, "blunt_medium", damage);
			// (the parry's burst and black-and-white frame, as a weapon's parry shows: FieryFeedback)
			FieryCombat.feedback(player, "parry", 1.0F);
			return 0.0F;
		}
		FieryCombat.feedback(player, "blunt_soft", damage);
		// (stopped for wind; the blow that runs it out is stopped too, and the fists stay down while winded: up())
		com.jaymoskitchen.climate.Stamina.guard(player,
			Math.max(Guard.BLOCK_WIND_MIN, damage * (PassiveBlocks.ironGuard(player) ? Guard.IRON_GUARD_WIND : Guard.BLOCK_WIND_PER_DAMAGE)));
		return damage * SHARE;
	}

	private static boolean ahead(Player player, LivingEntity attacker) {
		Vec3 look = player.getViewVector(1.0F).multiply(1.0, 0.0, 1.0);
		Vec3 to = attacker.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-6 || to.lengthSqr() < 1.0E-6) {
			return true;
		}
		return look.normalize().dot(to.normalize()) >= Math.cos(Math.toRadians(ANGLE));
	}
}
