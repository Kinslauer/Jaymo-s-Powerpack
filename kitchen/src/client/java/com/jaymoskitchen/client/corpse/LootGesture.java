package com.jaymoskitchen.client.corpse;

import com.jaymoskitchen.corpse.CorpseEntity;
import com.jaymoskitchen.net.Payloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-01): "double tap right click should get you to the loot menu or shift right click. there needs to be consistency". A
 * double tap of use on a body loots it ({@code CorpseEntity#lootGesture}), with arrows in it or not and whatever is in hand.
 * Sneak and a tap opens its loot screen too, arrows still in it or not (Andy, 2026-12-09: {@code CorpseEntity#sneakTap}). It's told apart from a hold here: the server sees only use's repeats, and takes two quick taps for
 * one press. The second tap comes within {@link CorpseEntity#HOLD_GRACE}, before the first has pulled an arrow.
 */
public final class LootGesture {
	/** The press being timed: on which body, from which client tick, sneaking or not; -1 for none. */
	private static int body = -1;
	private static long at, ticks;
	/** Whether use was down at the end of the last tick: a use then is a hold's repeat, not a fresh press. */
	private static boolean sneaking, down;
	/** The last tap: on which body and when it was pressed; -1 for none. */
	private static int tapped = -1;
	/** A double tap's body, told once its click has been sent (told first, the click after would count as a fresh tap); -1 for none. */
	private static int again = -1;
	private static long tappedAt;
	/** Vanilla+: the body the last tap took hold of, and when that tap was pressed; -1 for none. */
	private static int took = -1;
	private static long tookAt;

	private LootGesture() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(LootGesture::tick);
	}

	/** From {@code MinecraftUseMixin}: use was pressed, or repeats as it's held, with the crosshair on {@code aimed}. */
	public static void use(Minecraft minecraft, @Nullable HitResult aimed) {
		if (down || minecraft.player == null || minecraft.player.isSpectator() || !(aimed instanceof EntityHitResult hit)
			|| !(hit.getEntity() instanceof CorpseEntity corpse)) {
			return;
		}
		body = corpse.getId();
		at = ticks;
		sneaking = minecraft.player.isShiftKeyDown();
		if (tapped == body && at - tappedAt < CorpseEntity.HOLD_GRACE && !sneaking && CorpseEntity.menuPresent) {
			again = body;
			body = -1;
		}
		tapped = -1;
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		down = minecraft.options.keyUse.isDown();
		if (minecraft.player == null || minecraft.gui.screen() != null) {
			body = tapped = again = -1;
			return;
		}
		if (again >= 0) {
			loot(minecraft, again);
			again = -1;
		}
		if (body < 0 || down) {
			return;
		}
		if (!sneaking && !CorpseEntity.menuPresent) {
			// Vanilla+ (Andy, 2026-12-12: "a single tap right click should drag whatever corpse"): let go before it's a hold
			// (a hold lifts it, on the server), it's taken hold of now, not a beat later
			if (ticks - at < CorpseEntity.DRAG_HOLD_TICKS && ClientPlayNetworking.canSend(Payloads.TapBody.TYPE)) {
				ClientPlayNetworking.send(new Payloads.TapBody(body, false));
				minecraft.player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
				took = body;
				tookAt = at;
			}
		} else if (ticks - at <= CorpseEntity.TAP_TICKS) {
			if (sneaking) {
				// (Andy, 2026-12-09: "shift right click tap should now always open the corpse inventory")
				if (ClientPlayNetworking.canSend(Payloads.LootBody.TYPE)) {
					ClientPlayNetworking.send(new Payloads.LootBody(body, true));
				}
			} else {
				tapped = body;
				tappedAt = at;
			}
		}
		body = -1;
	}

	/**
	 * Vanilla+, from {@code MinecraftUseMixin} on a fresh press of use: the second tap of a double tap, coming within
	 * {@link CorpseEntity#HOLD_GRACE} of the tap that took hold of a body (sent to the server, which lets it go and opens its
	 * loot screen: {@code CorpseEntity#doubleTapped}). True if it was one, so the press does nothing else.
	 */
	public static boolean secondTap() {
		if (down || took < 0 || ticks - tookAt >= CorpseEntity.HOLD_GRACE || CorpseEntity.menuPresent
			|| !ClientPlayNetworking.canSend(Payloads.TapBody.TYPE)) {
			took = -1;
			return false;
		}
		ClientPlayNetworking.send(new Payloads.TapBody(took, true));
		took = -1;
		return true;
	}

	private static void loot(Minecraft minecraft, int id) {
		// (Andy, 2026-12-09: the loot screen whatever is on it, arrows in it or not; the server says which bodies have one)
		if (minecraft.level != null && minecraft.level.getEntity(id) instanceof CorpseEntity && ClientPlayNetworking.canSend(Payloads.LootBody.TYPE)) {
			ClientPlayNetworking.send(new Payloads.LootBody(id, false));
		}
	}
}
