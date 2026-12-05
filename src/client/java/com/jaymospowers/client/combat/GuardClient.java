package com.jaymospowers.client.combat;

import com.jaymospowers.client.hud.HudStyle;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.LockOnClient;
import com.jaymospowers.combat.Guard;
import com.jaymospowers.power.darktide.DarktideGuard;
import com.jaymospowers.power.zfighter.ZFighterGuard;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * (0.17.67) The guard on this side (see {@link Guard}): the timing bar under the crosshair while a guard is up (white
 * the perfect parry, gold the parry, grey the plain block; a notch runs along it), its flash when a parry lands, and the
 * lock-on lunge: locked onto a foe a little past your reach, a swing with a weapon steps you in so the blow connects
 * (Epic Fight's attack step, our own).
 * <p>
 * (0.18.24) One bar for every guard: a weapon's, a shield's, a Z Fighter's crossed arms and Darktide's guard. A weapon or
 * shield shows Guard's windows, grey only when the raise is too eager to parry; a power's guard shows its own single
 * window in gold, grey while its parry cools down (both from the server's {@link Guard#SHOWN}).
 */
public final class GuardClient {
	/** The bar: half its width and its height (pixels). (HUD rework) Where it goes is the BELOW zone's. */
	static final int BAR_HALF = 13, BAR_HEIGHT = 2;
	/** The bar stays this many ticks past the parry window, then goes. */
	static final int BAR_LINGER = 6;
	/** A landed parry's flash (ticks). */
	static final int FLASH_TICKS = 10;
	static final int PERFECT_COLOR = 0xFFFFFFFF, PARRY_COLOR = 0xFFFFC940, BLOCK_COLOR = 0xFF7A7A7A, NOTCH_COLOR = 0xFFE03A2A, SLIVER_COLOR = 0xFFD01818;
	/** The lunge: a foe at most this far past your reach (blocks), this close inside it still counts as out. */
	static final double LUNGE_RANGE = 3.0, LUNGE_SLACK = 0.4;
	/** Its speed (blocks a tick): this much per block of gap plus one, between these. */
	static final double LUNGE_PER_BLOCK = 0.3, LUNGE_MIN = 0.35, LUNGE_MAX = 0.9;
	static final int LUNGE_COOLDOWN = 12;

	private static boolean attackWasDown;
	private static int lungeWait;
	private static int flash;
	private static boolean flashPerfect;

	private GuardClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(Guard.Parried.TYPE, (payload, context) -> {
			flash = FLASH_TICKS;
			flashPerfect = payload.perfect();
		});
		ClientTickEvents.END_CLIENT_TICK.register(GuardClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosPowers.id("guard_timing"), GuardClient::bar);
	}

	private static void tick(Minecraft minecraft) {
		if (flash > 0) {
			flash--;
		}
		if (lungeWait > 0) {
			lungeWait--;
		}
		LocalPlayer player = minecraft.player;
		boolean down = minecraft.options.keyAttack.isDown();
		boolean pressed = down && !attackWasDown;
		attackWasDown = down;
		if (pressed && player != null && minecraft.gui.screen() == null && lungeWait <= 0) {
			lunge(player);
		}
	}

	private static void lunge(LocalPlayer player) {
		LivingEntity target = LockOnClient.locked();
		if (target == null || !player.onGround() || player.isUsingItem() || player.isShiftKeyDown() || player.isPassenger()
			|| !player.getMainHandItem().has(DataComponents.WEAPON)) {
			return;
		}
		Vec3 eye = player.getEyePosition();
		double gap = Math.sqrt(target.getBoundingBox().distanceToSqr(eye));
		double reach = player.entityInteractionRange();
		if (gap < reach - LUNGE_SLACK || gap > reach + LUNGE_RANGE) {
			return;
		}
		Vec3 to = target.position().subtract(player.position());
		Vec3 flat = new Vec3(to.x, 0.0, to.z);
		if (flat.lengthSqr() < 1.0E-4) {
			return;
		}
		double speed = Mth.clamp((gap - reach + 1.0) * LUNGE_PER_BLOCK, LUNGE_MIN, LUNGE_MAX);
		Vec3 dir = flat.normalize();
		player.setDeltaMovement(dir.x * speed, player.getDeltaMovement().y, dir.z * speed);
		lungeWait = LUNGE_COOLDOWN;
	}

	/**
	 * (HUD rework) The bar's box: first under the crosshair (and under vanilla's attack indicator while that shows), above the
	 * finisher bars, roll pips, horse tag and smithing bar.
	 */
	private static int @org.jspecify.annotations.Nullable [] slot() {
		return com.jaymospowers.client.hud.HudZones.place(com.jaymospowers.client.hud.HudZones.BELOW, "jaymospowers:guard", 10,
			BAR_HALF * 2 + 2, BAR_HEIGHT + 4);
	}

	private static void bar(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		int cx = graphics.guiWidth() / 2, y;
		if (flash > 0) {
			int[] at = slot();
			if (at == null) {
				return;
			}
			y = at[1] + 2;
			int alpha = Math.round(255.0F * flash / FLASH_TICKS);
			int color = (alpha << 24) | ((flashPerfect ? PERFECT_COLOR : PARRY_COLOR) & 0xFFFFFF);
			int grow = FLASH_TICKS - flash;
			graphics.fill(cx - BAR_HALF - grow, y - 1, cx + BAR_HALF + grow + 1, y + BAR_HEIGHT + 1, color);
			return;
		}
		Guard.Shown shown = player.getAttached(Guard.SHOWN);
		float partial = delta.getGameTimeDeltaPartialTick(false);
		float held;
		// the coloured stretch of the bar: [0, perfect) white, [from, parry) gold, the rest grey (ticks from the raise)
		int perfect, from, parry, span, sliver = 0;
		if (Guard.raised(player)) {
			held = player.getTicksUsingItem() + partial;
			boolean eager = shown != null && shown.eager();
			boolean locked = LockOnClient.locked() != null;
			int keen = shown != null ? shown.keen() : 0;
			perfect = eager ? 0 : Guard.PERFECT_TICKS[keen] + (locked ? Guard.LOCK_PERFECT_BONUS[keen] : 0);
			from = perfect;
			parry = eager ? 0 : Guard.PARRY_TICKS[keen] + (locked ? Guard.LOCK_PARRY_BONUS[keen] : 0);
			span = Guard.PARRY_TICKS[keen] + (locked ? Guard.LOCK_PARRY_BONUS[keen] : 0) + BAR_LINGER;
		} else if (shown != null && shown.window() > 0 && com.jaymospowers.power.arsenal.ArsenalGuard.guarding(player)) {
			// the Arsenal's rift arms: the red sliver, then the perfect parry, then the parry, all closed while the parry cools
			held = player.level().getGameTime() - shown.start() + partial;
			boolean ready = shown.readyAt() <= shown.start();
			sliver = ready ? com.jaymospowers.power.arsenal.ArsenalGuard.SLIVER_TICKS : 0;
			perfect = ready ? com.jaymospowers.power.arsenal.ArsenalGuard.PERFECT_TICKS : 0;
			from = perfect;
			parry = ready ? shown.window() : 0;
			span = shown.window() + BAR_LINGER;
		} else if (shown != null && shown.window() > 0 && (ZFighterGuard.guarding(player) || DarktideGuard.guarding(player))) {
			// a power's own guard: one window, closed until its parry is ready again
			held = player.level().getGameTime() - shown.start() + partial;
			perfect = 0;
			parry = shown.window();
			from = (int) Mth.clamp(shown.readyAt() - shown.start(), 0L, parry);
			span = parry + BAR_LINGER;
		} else {
			return;
		}
		if (held < 0.0F || (held > span && !player.isBlocking())) {
			return;
		}
		int[] at = slot();
		if (at == null) {
			return;
		}
		y = at[1] + 2;
		int left = cx - BAR_HALF, width = BAR_HALF * 2;
		if (held > span) {
			// The parry window has closed, but the item is still blocking.
			graphics.fill(left - 1, y - 1, left + width + 1, y + BAR_HEIGHT + 1, HudStyle.PLATE);
			graphics.fill(left, y, left + width, y + BAR_HEIGHT, BLOCK_COLOR);
			return;
		}
		int perfectX = left + width * perfect / span, fromX = left + width * from / span, parryX = left + width * Math.max(from, parry) / span;
		graphics.fill(left - 1, y - 1, left + width + 1, y + BAR_HEIGHT + 1, HudStyle.PLATE);
		graphics.fill(left, y, perfectX, y + BAR_HEIGHT, PERFECT_COLOR);
		if (sliver > 0) {
			// (the Arsenal's Guard stance) the red sliver at the very start
			graphics.fill(left, y, left + Math.max(1, width * sliver / span), y + BAR_HEIGHT, SLIVER_COLOR);
		}
		graphics.fill(perfectX, y, fromX, y + BAR_HEIGHT, BLOCK_COLOR);
		graphics.fill(fromX, y, parryX, y + BAR_HEIGHT, PARRY_COLOR);
		graphics.fill(parryX, y, left + width, y + BAR_HEIGHT, BLOCK_COLOR);
		int notch = left + Math.round(width * Math.min(held, span) / span);
		graphics.fill(notch, y - 2, notch + 1, y + BAR_HEIGHT + 2, NOTCH_COLOR);
	}
}
