package com.jaymoskingdoms.client.forms;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.forms.Forms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * Weapon Forms on the client: the chain counter beside the crosshair, and Wheel Cut on a held attack. The forms themselves are on the skill bar ({@link SkillBar}).
 */
public final class FormsClient {
	/** The chain counter: shown from this many links, graded at these, fading over the last ticks of the chain's window. */
	static final int COUNTER_FROM = 2, GOOD = 3, FIERCE = 6, RELENTLESS = 10, FADE_TICKS = 10;
	static final int GOOD_COLOR = 0xFFE8E8E8, FIERCE_COLOR = HudStyle.GOLD, RELENTLESS_COLOR = HudStyle.WARN;
	/** The counter's gap right of the crosshair (pixels). */
	static final int COUNTER_GAP = 14;

	private static int chainLinks;
	private static long chainAt = Long.MIN_VALUE / 2;

	private FormsClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Forms.Chain.TYPE, (payload, context) -> {
			chainLinks = payload.links();
			chainAt = context.client().level == null ? 0L : context.client().level.getGameTime();
		});
		ClientPlayNetworking.registerGlobalReceiver(Forms.OpenBelt.TYPE, (payload, context) -> context.client().gui.setScreen(new BeltScreen()));
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("forms_chain"), FormsClient::chain);
		ClientTickEvents.END_CLIENT_TICK.register(FormsClient::holdAttack);
		if (SpellList.LOADED) {
			// keys put on the skill bar, worked as their own keys (picks page "Rebind and takedowns windows")
			BarKeyDrive.register();
			// (Andy, 2026-12-17) the bar's first nine on 1-9 in combat mode, and the power keys put on it
			CombatBar.register();
		}
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			chainLinks = 0;
			if (SpellList.LOADED) {
				SkillBar.reset();
			}
		});
	}

	/** How long the attack button is held with a sword (ticks) before a Wheel Cut begins. */
	static final int WHEEL_HOLD_TICKS = 10;
	private static int attackHeld;

	/** Wheel Cut on a held attack: once per press, after {@link #WHEEL_HOLD_TICKS}, if you know it and hold a sword. */
	private static void holdAttack(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.screen() != null || !minecraft.options.keyAttack.isDown()) {
			attackHeld = 0;
			return;
		}
		if (attackHeld < 0) {
			// sent for this press already
			return;
		}
		if (!Forms.book(player).knows("wheel_cut") || !Forms.Family.BLADE.holds(player.getMainHandItem())) {
			attackHeld = 0;
			return;
		}
		if (++attackHeld >= WHEEL_HOLD_TICKS) {
			attackHeld = -1;
			if (ClientPlayNetworking.canSend(Forms.HoldAttack.TYPE)) {
				ClientPlayNetworking.send(new Forms.HoldAttack());
			}
		}
	}

	// ---- the HUD -------------------------------------------------------------------------------------------------------

	/** The chain counter right of the crosshair: links and a grade, fading as the chain's window runs out. */
	private static void chain(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || chainLinks < COUNTER_FROM) {
			return;
		}
		float age = minecraft.level.getGameTime() - chainAt + delta.getGameTimeDeltaPartialTick(false);
		float left = CombatArts.CHAIN_TICKS - age;
		if (left <= 0.0F) {
			return;
		}
		int alpha = Math.max(8, (int)(255.0F * Mth.clamp(left / FADE_TICKS, 0.0F, 1.0F)));
		int links = chainLinks;
		String grade = links >= RELENTLESS ? "relentless" : links >= FIERCE ? "fierce" : links >= GOOD ? "good" : null;
		int color = links >= RELENTLESS ? RELENTLESS_COLOR : links >= FIERCE ? FIERCE_COLOR : GOOD_COLOR;
		Component text = grade == null ? Component.translatable("hud.jaymoskingdoms.chain", links)
			: Component.translatable("hud.jaymoskingdoms.chain.graded", links, Component.translatable("hud.jaymoskingdoms.chain." + grade));
		// (HUD rework) right of the crosshair, INSPECT row 10
		int[] at = HudZones.place(HudZones.INSPECT, "jaymoskingdoms:chain", 10, minecraft.font.width(text), 9);
		if (at == null) {
			return;
		}
		graphics.text(minecraft.font, text, at[0], at[1], alpha << 24 | color & 0xFFFFFF);
	}
}
