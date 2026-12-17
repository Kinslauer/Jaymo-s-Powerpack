package com.jaymospowers.client.combat;

import com.jaymospowers.combat.CombatStance;
import com.jaymospowers.combat.Longswords;
import com.jaymospowers.combat.WeaponShow;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import org.jspecify.annotations.Nullable;

/**
 * The draw and the inspect, drawn ({@code combat.WeaponShow}; Andy's weapon animation picks, 2026-12-17). Only the stances
 * with clips for them ({@link #SHOWN}: the longsword's, both grips).
 * <ul>
 * <li><b>Draw:</b> taking such a weapon in hand, anyone in sight brings it out from the left hip and up into the rest
 * ({@code fiery_<stance>_draw}). Each client sees the hand change, so nothing is sent.</li>
 * <li><b>Inspect:</b> from the ] wheel's Inspect, or by itself after standing still {@link #STILL_TICKS} out of a fight
 * with the weapon in hand, once each time you stand ({@code fiery_<stance>_inspect}).</li>
 * </ul>
 * In first person the body view shows them, as it shows a swing ({@code FirstPersonCombatStance#bodyMelee}).
 */
public final class WeaponShowClient {
	/** The stances with a draw and an inspect ({@code tools/gen_weapon_stances.py} SHOWS). */
	static final Set<String> SHOWN = Set.of("longsword", "longsword_one", "iai_drawn", "kendo_chudan");
	/** The draw's length (ticks: its clip's 0.8 seconds). */
	static final int DRAW_TICKS = 16;
	/** Standing still this long out of a fight (ticks: 20 seconds) looks the weapon over by itself. */
	static final int STILL_TICKS = 400;
	/** Moving less than this a tick (blocks, squared) counts as standing still. */
	static final double STILL_SPEED = 1.0E-4;

	/** What each body last held in its main hand, and when its draw began. */
	private static final class Hand {
		@Nullable Item held;
		long drawn = Long.MIN_VALUE / 2;
	}

	private static final Map<LivingEntity, Hand> HANDS = new WeakHashMap<>();
	private static int still;
	private static boolean shownThisStand;

	private WeaponShowClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(WeaponShowClient::tick);
	}

	/** Whether a draw or an inspect is being drawn on {@code entity} just now. */
	public static boolean showing(LivingEntity entity) {
		Hand hand = HANDS.get(entity);
		long now = entity.level().getGameTime();
		return hand != null && now - hand.drawn >= 0 && now - hand.drawn < DRAW_TICKS || WeaponShow.inspecting(entity) >= 0
			&& (Longswords.is(entity.getMainHandItem()) || com.jaymospowers.combat.KatanaForms.isKatana(entity.getMainHandItem()));
	}

	/**
	 * The draw or the inspect for {@code entity} in {@code stance} (its stance clips' name), or null. Called as its clip is
	 * picked: notes the hand changing, so a draw starts when a weapon with one is taken in hand.
	 */
	static FieryCombatClient.@Nullable Clip clip(LivingEntity entity, @Nullable String stance) {
		Item now = entity.getMainHandItem().isEmpty() ? null : entity.getMainHandItem().getItem();
		long time = entity.level().getGameTime();
		Hand hand = HANDS.get(entity);
		if (hand == null) {
			// (first seen: what it already holds was drawn before we looked)
			hand = new Hand();
			hand.held = now;
			HANDS.put(entity, hand);
		} else if (now != hand.held) {
			hand.held = now;
			if ((Longswords.is(entity.getMainHandItem()) || com.jaymospowers.combat.KatanaForms.isKatana(entity.getMainHandItem()))) {
				hand.drawn = time;
			}
		}
		if (stance == null || !SHOWN.contains(stance)) {
			return null;
		}
		boolean left = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT;
		if (time - hand.drawn >= 0 && time - hand.drawn < DRAW_TICKS) {
			return new FieryCombatClient.Clip("jaymospowers:fiery_" + stance + "_draw", "show", hand.drawn, 1.0F, 2, left);
		}
		long inspect = WeaponShow.inspecting(entity);
		if (inspect >= 0 && !CombatStance.fighting(entity)) {
			return new FieryCombatClient.Clip("jaymospowers:fiery_" + stance + "_inspect", "show", inspect, 1.0F, 3, left);
		}
		return null;
	}

	/** Your own standing still: once long enough, out of a fight and with such a weapon in hand, the inspect. */
	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused()) {
			still = 0;
			return;
		}
		boolean standing = player.onGround() && player.getDeltaMovement().horizontalDistanceSqr() < STILL_SPEED && !player.isUsingItem()
			&& !player.isShiftKeyDown() && !player.isSwinging() && (Longswords.is(player.getMainHandItem()) || com.jaymospowers.combat.KatanaForms.isKatana(player.getMainHandItem())) && !CombatStance.fighting(player)
			&& !player.isPassenger();
		if (!standing) {
			still = 0;
			shownThisStand = false;
			return;
		}
		if (++still >= STILL_TICKS && !shownThisStand && minecraft.gui.screen() == null) {
			shownThisStand = true;
			if (ClientPlayNetworking.canSend(WeaponShow.Inspect.TYPE)) {
				ClientPlayNetworking.send(new WeaponShow.Inspect());
			}
		}
	}
}
