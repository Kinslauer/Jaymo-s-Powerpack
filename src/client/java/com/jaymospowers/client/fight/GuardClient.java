package com.jaymospowers.client.fight;

import com.jaymospowers.client.JaymosPowersClient;
import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.fight.FightModules;
import com.jaymospowers.fight.Guard;
import com.jaymospowers.fight.GuardStance;
import com.jaymospowers.fight.Shields;
import com.jaymospowers.fight.Style;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;

/**
 * Your side of the guard ({@link Guard}): the guard key ({@link GuardKeyClient}), in combat mode, holds up your shield or
 * your weapon, or your bare arms; the wheel, while it's held, steps through the guards it has. It always comes up on the middle guard (Andy,
 * 2026-12-17: "whenever players raise guard with F, they take the middle stance"). Right click raises nothing (Andy,
 * 2026-12-26: "shields should only be raised when you block, and our block should be F"): it is all the held item's.
 */
public final class GuardClient {
	/**
	 * The wheel's feel, as Andy tuned it on the old guard: a step holds the wheel this long (2026-12-20, "the scroll is too
	 * responsive"), and past the low and high lines into the long and hanging guards only after this long on that line
	 * (2026-12-15), or with a fresh notch after the wheel has been still this long (2026-12-17).
	 */
	static final int STEP_COOLDOWN = 6, FORM_AFTER = 10, FRESH_SCROLL = 4;

	private static boolean held, shielding;
	private static @Nullable InteractionHand shieldHand;
	private static GuardStance stance = GuardStance.MIDDLE;
	private static double wheel;
	private static int now, steppedAt = -1000, notchedAt = -1000;

	private GuardClient() {
	}

	static void init() {
		if (!FightModules.GUARD) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(GuardClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			held = shielding = false;
			shieldHand = null;
			MobSwingPose.clear();
		});
		ClientPlayNetworking.registerGlobalReceiver(Guard.State.TYPE, (payload, context) -> {
			if (context.client().level != null && context.client().level.getEntity(payload.id()) instanceof net.minecraft.world.entity.Mob body) {
				MobSwingPose.guard(body, payload);
				return;
			}
			SwingAnim.guard(payload);
			LocalPlayer player = context.client().player;
			if (FightModules.HIT_FEEL && player != null && payload.id() == player.getId()) {
				if (payload.event() == Guard.Event.PARRY) {
					ScreenShake.add(1.1F, 5, null);
				} else if (payload.event() == Guard.Event.BLOCK) {
					ScreenShake.add(0.7F, 4, null);
				}
			}
		});
	}

	/** Whether your guard is held (for what else reads the keys). */
	public static boolean held() {
		return held;
	}

	/** Whether you are holding up a shield on the new core. */
	public static boolean shielding() {
		return held && shielding;
	}

	/** Which hand holds the raised shield, or null. */
	public static @Nullable InteractionHand shieldHand() {
		return held && shielding ? shieldHand : null;
	}

	/** Whether you are raising a vanilla or tower shield that keeps its vanilla first-person look. */
	public static boolean vanillaShieldUp() {
		if (!held || !shielding || shieldHand == null) {
			return false;
		}
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && Shields.vanillaLook(player.getItemInHand(shieldHand));
	}

	/** Whether a left click now should send a shield bash. */
	static boolean bashClaim(Minecraft client) {
		return held && shielding && FightModules.shieldBashOn() && client.player != null && client.gui.screen() == null && !client.player.isSpectator();
	}

	private static @Nullable InteractionHand shield(Minecraft client) {
		if (!FightModules.shieldsOn()) {
			return null;
		}
		LocalPlayer player = client.player;
		return player != null && player.isAlive() && client.gui.screen() == null && FightModeClient.active() && !player.isSpectator() && !player.isUsingItem()
			? Shields.hand(player) : null;
	}

	private static @Nullable Style style(Minecraft client) {
		LocalPlayer player = client.player;
		return player != null && player.isAlive() && client.gui.screen() == null && FightModeClient.active() && !player.isSpectator() && !player.isUsingItem()
			? bare(player, com.jaymospowers.fight.Fists.style(player)) : null;
	}

	/** {@code style}, unless it is bare hands whose guard key is a power's own: Arsenal's stances, a web shield, time flow's counter. */
	private static @Nullable Style bare(LocalPlayer player, @Nullable Style style) {
		return style == Style.FIST && (com.jaymospowers.power.arsenal.ArsenalLeaning.ownsGuardKey(player)
			|| player.getAttachedOrElse(com.jaymospowers.power.web.WebStrength.FISTS, false) || com.jaymospowers.power.web.WebCounter.ready(player)
			|| com.jaymospowers.power.chrono.ChronoFlow.on(player)) ? null : style;
	}

	private static void tick(Minecraft client) {
		now++;
		InteractionHand sh = shield(client);
		Style style = sh == null ? style(client) : null;
		// (hands on somebody hold nothing up)
		boolean want = (sh != null || style != null) && GuardKeyClient.down() && !com.jaymospowers.fight.Seize.grappling(client.player)
			&& !client.player.hasAttached(com.jaymospowers.mortal.gravitas.NeckGrab.HELD)
			// (with a mana spirit out the key is its guard, not your hands')
			&& !GuardKeyClient.spirits(client.player);
		boolean wantShield = want && sh != null;
		if (want == held && wantShield == shielding && (!wantShield || sh == shieldHand)
			&& (!held || (wantShield ? Shields.fits(stance) : style != null && stance.fits(style)))) {
			return;
		}
		held = want;
		shielding = wantShield;
		shieldHand = wantShield ? sh : null;
		stance = GuardStance.MIDDLE;
		wheel = 0.0;
		steppedAt = now - STEP_COOLDOWN;
		send(client);
	}

	private static void send(Minecraft client) {
		if (client.player == null || !ClientPlayNetworking.canSend(Guard.Hold.TYPE)) {
			return;
		}
		ClientPlayNetworking.send(new Guard.Hold(held, (byte) stance.ordinal()));
		// drawn at once, not a round trip later; the server's word on it follows
		SwingAnim.predictGuard(client.player, held ? stance : null, shielding);
	}

	/** The wheel turned: true if your raised guard took it. */
	public static boolean scroll(double amount) {
		Minecraft client = Minecraft.getInstance();
		if (!held || amount == 0.0 || JaymosPowersClient.modeKey().isDown()) {
			return false;
		}
		boolean shieldUp = shielding && shield(client) != null;
		Style style = shieldUp ? null : style(client);
		if (!shieldUp && style == null) {
			return false;
		}
		boolean fresh = now - notchedAt > FRESH_SCROLL;
		notchedAt = now;
		wheel = Math.signum(amount) == Math.signum(wheel) ? wheel + amount : amount;
		if (Math.abs(wheel) < 1.0 || now - steppedAt < STEP_COOLDOWN) {
			return true;
		}
		GuardStance next = shieldUp ? nextShield(stance, wheel > 0.0 ? 1 : -1) : next(style, stance, wheel > 0.0 ? 1 : -1);
		wheel = 0.0;
		if (next == null || (next == GuardStance.LONG || next == GuardStance.HANGING) && !fresh && now - steppedAt < FORM_AFTER) {
			return true;
		}
		stance = next;
		steppedAt = now;
		send(client);
		client.gui.hud.setOverlayMessage(Component.translatable("message.jaymospowers.guard_stance." + (style == Style.FIST ? "bare." : "") + stance.id()).withStyle(ChatFormatting.GOLD), false);
		return true;
	}

	private static @Nullable GuardStance nextShield(GuardStance from, int way) {
		int i = from.ordinal() + way;
		GuardStance[] all = GuardStance.values();
		return i >= 0 && i < all.length && Shields.fits(all[i]) ? all[i] : null;
	}

	private static @Nullable GuardStance next(Style style, GuardStance from, int way) {
		int i = from.ordinal() + way;
		GuardStance[] all = GuardStance.values();
		return i >= 0 && i < all.length && all[i].fits(style) ? all[i] : null;
	}
}
