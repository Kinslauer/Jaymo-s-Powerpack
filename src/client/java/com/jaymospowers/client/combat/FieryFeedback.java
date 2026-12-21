package com.jaymospowers.client.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.zfighter.ZFighterImpactFramesClient;
import com.jaymospowers.combat.FieryCombat;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fiery Combat's non-magical feedback: fieryabyss's metal, hit and swing recordings and textured spark/ring flipbooks,
 * plus our optional monochrome impact frame and unguarded-damage edge flash. There is deliberately no combat text.
 */
public final class FieryFeedback {
	private static final Identifier IMPACT_EFFECT = JaymosPowers.id("fiery_impact");
	private static final int IMPACT_TICKS = 3, HURT_TICKS = 6;
	private static final double IMPACT_RANGE = 24.0;
	private static final ArrayDeque<FieryCombat.FeedbackEvent> EVENTS = new ArrayDeque<>();
	private static final Map<String, SoundEvent> SOUNDS = new HashMap<>();
	private static long ticks, impactAt = Long.MIN_VALUE, hurtAt = Long.MIN_VALUE;
	private static float hurtStrength;

	private FieryFeedback() {
	}

	static void init() {
		ClientPlayNetworking.registerGlobalReceiver(FieryCombat.FeedbackEvent.TYPE,
			(packet, context) -> context.client().execute(() -> EVENTS.add(packet)));
		ClientTickEvents.END_CLIENT_TICK.register(FieryFeedback::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			EVENTS.clear();
			impactAt = hurtAt = Long.MIN_VALUE;
		});
		HudElementRegistry.attachElementAfter(VanillaHudElements.MISC_OVERLAYS, JaymosPowers.id("fiery_feedback"), FieryFeedback::draw);
	}

	/** The high-contrast world effect requested by {@code HurtGreyGameRendererMixin}, or null. */
	public static @Nullable Identifier effect() {
		if (impactAt == Long.MIN_VALUE || !ZFighterImpactFramesClient.enabled()) {
			return null;
		}
		long elapsed = ticks - impactAt;
		return elapsed >= 0L && elapsed < IMPACT_TICKS ? IMPACT_EFFECT : null;
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		if (minecraft.level == null) {
			EVENTS.clear();
			return;
		}
		FieryCombat.FeedbackEvent event;
		while ((event = EVENTS.poll()) != null) {
			if (minecraft.level.getEntity(event.entity()) instanceof LivingEntity living) {
				feedback(minecraft, living, event.feedback());
			}
		}
	}

	private static void pose(LivingEntity entity, String action) {
		Vec3 at = contact(entity);
		switch (action) {
			case "parry", "perfect_parry" -> {
				sound(entity, "metal_clash", 0.9F, 1.0F + entity.getRandom().nextFloat() * 0.3F);
				ClashFxClient.fierySparks(entity, at, false);
				ClashFxClient.fieryRing(entity, at);
			}
			case "clash_win", "clash_draw" -> {
				sound(entity, "metal_clash", 1.0F, 0.95F + entity.getRandom().nextFloat() * 0.25F);
				ClashFxClient.fierySparks(entity, at, true);
				ClashFxClient.fieryRing(entity, at);
			}
			default -> {
			}
		}
		if (action.equals("perfect_parry") || action.equals("clash_win") || action.equals("finisher")) {
			Minecraft minecraft = Minecraft.getInstance();
			if (minecraft.player != null && minecraft.player.distanceTo(entity) <= IMPACT_RANGE && ZFighterImpactFramesClient.enabled()) {
				impactAt = ticks;
			}
		}
	}

	private static void feedback(Minecraft minecraft, LivingEntity entity, FieryCombat.Feedback feedback) {
		String action = feedback.action();
		float strength = Math.max(0.0F, feedback.strength());
		switch (action) {
			case "parry", "perfect_parry", "clash_win", "clash_draw", "finisher" -> pose(entity, action);
			default -> {
			}
		}
		if (action.equals("hurt")) {
			// (Fiery beasts) a beast flinches harder, whole body, on a big hit (Andy: "Flinch only")
			BeastMomentsClient.hurt(entity, strength);
			if (entity == minecraft.player) {
				// A guarded hit arrives as "guard", never as "hurt".
				hurtAt = ticks;
				hurtStrength = Mth.clamp(strength / 12.0F, 0.2F, 1.0F);
			}
			return;
		}
		switch (action) {
			case "rebound" -> {
				if (entity == minecraft.player) {
					BlockJolt.rebound();
				}
			}
			case "guard" -> {
				if (entity == minecraft.player) {
					BlockJolt.guard(strength);
				}
				// (the block's sound is the server's, by what the guard is made of: combat.BlockSounds; a shield keeps its own knock)
				ClashFxClient.fierySparks(entity, contact(entity), false, 5);
			}
			case "slam" -> sound(entity, "slam_impact", 0.9F, 0.95F + strength * 0.01F);
			case "swing" -> {
				String weapon = FieryCombatClient.weapon(entity);
				sound(entity, "weapon_" + ("greatsword".equals(weapon) ? "heavy" : "gauntlet".equals(weapon) || "rapier".equals(weapon) ? "light" : "medium"),
					0.65F, 0.95F + entity.getRandom().nextFloat() * 0.1F);
			}
			default -> {
				if (action.startsWith("slash_") || action.startsWith("blunt_")) {
					String material = action.substring(0, action.indexOf('_'));
					String weight = action.substring(action.indexOf('_') + 1);
					int variants = material.equals("slash") ? 3 : weight.equals("hard") ? 4 : 3;
					int variant = 1 + entity.getRandom().nextInt(variants);
					// (a muffled one got partly past a guard: heard under the block, softer, Andy's pick b-part)
					boolean muffled = weight.equals("muffled");
					sound(entity, material + "_" + variant, muffled ? 0.3F + Math.min(0.15F, strength * 0.01F) : 0.65F + Math.min(0.25F, strength * 0.015F),
						(weight.equals("soft") || muffled ? 1.08F : weight.equals("hard") ? 0.92F : 1.0F) + entity.getRandom().nextFloat() * 0.08F);
				}
			}
		}
	}

	private static Vec3 contact(LivingEntity entity) {
		Vec3 look = entity.getLookAngle();
		return entity.getEyePosition().add(look.scale(0.55)).add(0.0, -0.25, 0.0);
	}

	private static void sound(LivingEntity entity, String name, float volume, float pitch) {
		SoundEvent event = SOUNDS.computeIfAbsent(name, key -> SoundEvent.createVariableRangeEvent(JaymosPowers.id("fiery." + key)));
		entity.level().playLocalSound(entity.getX(), entity.getY(), entity.getZ(), event, SoundSource.PLAYERS, volume,
			Mth.clamp(pitch, 0.5F, 2.0F), false);
	}

	private static void draw(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float partial = delta.getGameTimeDeltaPartialTick(false);
		var player = Minecraft.getInstance().player;
		if (player != null) {
			Long start = player.getAttached(com.jaymospowers.mortal.AirCombo.PLUNGE);
			Long hit = player.getAttached(com.jaymospowers.mortal.AirCombo.IMPACT);
			long now = player.level().getGameTime();
			if (start != null || hit != null && now - hit < com.jaymospowers.mortal.AirCombo.RECOVERY) {
				float t = start != null ? (now - start + partial) / com.jaymospowers.mortal.AirCombo.WINDUP
					: (now - hit + partial) / com.jaymospowers.mortal.AirCombo.RECOVERY;
				int x = graphics.guiWidth() / 2 - 16, y = graphics.guiHeight() / 2 + 17;
				graphics.fill(x, y, x + 32, y + 2, 0xAB171413);
				graphics.fill(x, y, x + Math.round(32 * Mth.clamp(t, 0, 1)), y + 2, start != null ? 0xFFFFBA63 : 0xFFE7DBB6);
			}
		}
		float impact = ticks - impactAt + partial;
		if (impact >= 0.0F && impact < IMPACT_TICKS && ZFighterImpactFramesClient.enabled()) {
			ring(graphics, impact / IMPACT_TICKS);
		}
		float hurt = ticks - hurtAt + partial;
		if (hurt >= 0.0F && hurt < HURT_TICKS) {
			redEdges(graphics, 1.0F - hurt / HURT_TICKS);
		}
	}

	/** Our own orange crosshair burst, deliberately separate from the monochrome world shader. */
	private static void ring(GuiGraphicsExtractor graphics, float t) {
		int cx = graphics.guiWidth() / 2, cy = graphics.guiHeight() / 2;
		float radius = Mth.lerp(Mth.clamp(t, 0.0F, 1.0F), 8.0F, 42.0F);
		int alpha = Math.round(255.0F * (1.0F - t) * (1.0F - t));
		int colour = alpha << 24 | 0xFF7A18;
		int segments = 40;
		for (int i = 0; i < segments; i++) {
			float angle = i * Mth.TWO_PI / segments;
			int x = Math.round(cx + Mth.cos(angle) * radius), y = Math.round(cy + Mth.sin(angle) * radius);
			graphics.fill(x - 1, y - 1, x + 2, y + 2, colour);
		}
	}

	private static void redEdges(GuiGraphicsExtractor graphics, float fade) {
		int w = graphics.guiWidth(), h = graphics.guiHeight(), edge = Math.max(12, h / 7);
		int alpha = Math.round(150.0F * hurtStrength * fade);
		int solid = alpha << 24 | 0xB51518, clear = 0x00B51518;
		graphics.fillGradient(0, 0, w, edge, solid, clear);
		graphics.fillGradient(0, h - edge, w, h, clear, solid);
		for (int i = 0; i < edge; i++) {
			int side = Math.round(alpha * (1.0F - i / (float) edge)) << 24 | 0xB51518;
			graphics.fill(i, 0, i + 1, h, side);
			graphics.fill(w - i - 1, 0, w - i, h, side);
		}
	}
}
