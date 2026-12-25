package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Scourge;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * The scourge as its sick one sees it ({@link Scourge}): the view turns green and stutters. After baranhan's Viltrumite (its
 * scourge view, a post shader; used with the author's written leave, licenses/viltrumite/PERMISSION.md), drawn here without a
 * shader: a green wash that eases in, stronger for a stronger dose and fading as it ends, a sickly green at the edges, and every
 * so often a stutter, a frame or two where the green jumps.
 */
public final class ScourgeClient {
	/** How strong the wash is at a plain dose, and the most (a strong dose); it eases toward that each tick by this much. */
	static final float WASH = 0.16F, WASH_MOST = 0.26F, EASE = 0.08F;
	/** How much the edges are taken of red and blue, at the plain dose. */
	static final float EDGE = 0.55F;
	/** The last ticks of a dose fade it out. */
	static final int FADE = 40;
	/** Chance each tick of a stutter, how long one lasts (ticks), and how much stronger the wash is in one. */
	static final float STUTTER = 0.05F, STUTTER_JUMP = 1.8F;
	static final int STUTTER_TICKS = 3;

	private static final Identifier VIGNETTE = Identifier.withDefaultNamespace("textures/misc/vignette.png");

	private static float sick, lastSick;
	private static int stutter;

	private ScourgeClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(ScourgeClient::tick);
		HudElementRegistry.attachElementBefore(VanillaHudElements.MISC_OVERLAYS, JaymosKingdoms.id("scourge"), ScourgeClient::draw);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer self = minecraft.player;
		lastSick = sick;
		if (self == null || Scourge.SCOURGE == null) {
			sick = lastSick = 0.0F;
			stutter = 0;
			return;
		}
		float target = 0.0F;
		MobEffectInstance dose = self.getEffect(Scourge.SCOURGE);
		if (dose != null) {
			target = Math.min(1.0F + dose.getAmplifier() * 0.35F, 1.5F);
			if (!dose.isInfiniteDuration() && dose.getDuration() < FADE) {
				target *= dose.getDuration() / (float)FADE;
			}
		}
		sick = Mth.lerp(EASE, sick, target);
		if (sick < 0.005F && target == 0.0F) {
			sick = 0.0F;
		}
		if (stutter > 0) {
			stutter--;
		} else if (sick > 0.05F && !minecraft.isPaused() && self.getRandom().nextFloat() < STUTTER * sick) {
			stutter = STUTTER_TICKS;
		}
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float s = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), lastSick, sick);
		if (s <= 0.0F) {
			return;
		}
		if (stutter > 0) {
			s *= STUTTER_JUMP;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		float wash = Math.min(WASH_MOST, WASH * s);
		graphics.fill(0, 0, width, height, ARGB.colorFromFloat(wash, 0.30F, 0.87F, 0.30F));
		// the vignette pipeline takes away as much of each colour as given: red and blue out of the edges leaves them green
		float k = Math.min(1.0F, EDGE * s);
		graphics.blit(RenderPipelines.VIGNETTE, VIGNETTE, 0, 0, 0.0F, 0.0F, width, height, width, height, ARGB.colorFromFloat(1.0F, k, k * 0.2F, k));
	}
}
