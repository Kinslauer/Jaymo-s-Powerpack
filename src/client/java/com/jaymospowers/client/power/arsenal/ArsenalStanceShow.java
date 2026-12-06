package com.jaymospowers.client.power.arsenal;

import com.jaymospowers.client.hud.PowerDock;
import com.jaymospowers.power.arsenal.ArsenalLeaning;
import com.jaymospowers.power.arsenal.ArsenalVoid;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * An Arsenal's stance switch, drawn ({@link ArsenalLeaning.Show}; the server's half bursts the motes, plays the sounds and
 * shouts the name over the head):
 * <ul>
 * <li><b>The pose</b>: each stance has three, taken in turn (Andy's picks, "all 3"): Close's blade out low, blade on the
 * shoulder, blade pointed with the off hand beckoning; Far's weapon raised beside the head, arms wide aiming both ways,
 * the weapon twirled then levelled; Footwork's lean on the toes, a tucked hop, a sidestep with the arms swept back;
 * Guard's crossed forearms, a raised open palm with the weapon low behind, a planted wide stance with the weapon across
 * the body. The arms, body and head take it; the legs only while standing (so running never stops). Any swing, shot or
 * use cuts it off at once, and a new switch replaces it, so it never holds anything up.</li>
 * <li><b>The flash</b>: the body tinted the rifts' purple for {@link ArsenalLeaning#FLASH_TICKS}, fading (dark violet
 * for a corrupted Arsenal).</li>
 * <li><b>The name</b>: big, in the rifts' colour, just over the ability block of the switcher's own HUD, fading out over
 * {@link #NAME_TICKS}.</li>
 * </ul>
 */
public final class ArsenalStanceShow {
	public static final RenderStateDataKey<Pose> KEY = RenderStateDataKey.create(() -> "jaymospowers:arsenal_stance_show");

	/** The pose's length, and its easing in and out (ticks). */
	static final float POSE_TICKS = 16.0F, EASE_IN = 2.0F, EASE_OUT = 5.0F;
	/** The name's time on the HUD and its fade (ticks), and its size. */
	static final float NAME_TICKS = 30.0F, NAME_FADE = 12.0F, NAME_SCALE = 2.0F;
	/** The flash's tint at its height (RGB): the rifts' lavender, or the void's dark violet. */
	private static final int PORTAL_TINT = 0xC9A2FF, VOID_TINT = 0x6A3AA8;
	/** The void's name on the HUD (lighter than its motes, so it reads). */
	private static final int VOID_NAME = 0xA77BE0;
	private static final String[] NAMES = {"close", "far", "footwork", "guard"};

	/** {@code t}: ticks since the switch; {@code k}: the pose's blend now; {@code flash}: 0-1. */
	public record Pose(int stance, int variant, float t, float k, float flash, boolean legs, boolean voidRift) {
	}

	private record Shown(int stance, int variant, long start) {
	}

	private static final Map<Integer, Shown> SHOWN = new HashMap<>();
	/** The local player's last switch, for the name on the HUD. */
	private static Shown mine;

	private ArsenalStanceShow() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ArsenalLeaning.Show.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			if (minecraft.level == null) {
				return;
			}
			Shown shown = new Shown(payload.stance(), payload.variant(), minecraft.level.getGameTime());
			if (SHOWN.size() > 256) {
				SHOWN.clear();
			}
			SHOWN.put(payload.entity(), shown);
			if (minecraft.player != null && payload.entity() == minecraft.player.getId()) {
				mine = shown;
			}
		});
	}

	public static void extract(Entity entity, AvatarRenderState state, float partialTicks) {
		Shown shown = entity instanceof Player ? SHOWN.get(entity.getId()) : null;
		Minecraft minecraft = Minecraft.getInstance();
		if (shown == null || minecraft.level == null) {
			state.setData(KEY, null);
			return;
		}
		Player player = (Player) entity;
		float t = minecraft.level.getGameTime() - shown.start() + partialTicks;
		// any swing, shot, use, or walking movement ends the stance pose at once (animation-cancellable)
		boolean moved = t > 2.0F && state.walkAnimationSpeed > 0.15F;
		boolean cut = t > 1.0F && (player.isSwinging() || player.isUsingItem() || moved);
		if (t > Math.max(POSE_TICKS, ArsenalLeaning.FLASH_TICKS) || cut) {
			SHOWN.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		float k = t >= POSE_TICKS ? 0.0F : Mth.clamp(Math.min(t / EASE_IN, (POSE_TICKS - t) / EASE_OUT), 0.0F, 1.0F);
		k = k * k * (3.0F - 2.0F * k);
		float flash = Mth.clamp(1.0F - t / ArsenalLeaning.FLASH_TICKS, 0.0F, 1.0F);
		boolean legs = player.onGround() && state.walkAnimationSpeed < 0.1F;
		state.setData(KEY, new Pose(shown.stance(), shown.variant(), t, k, flash, legs, ArsenalVoid.isVoid(player)));
	}

	/** The body's tint during the flash (getModelTint), or {@code tint} as it was. */
	public static int tint(LivingEntityRenderState state, int tint) {
		Pose pose = state.getData(KEY);
		if (pose == null || pose.flash() <= 0.0F) {
			return tint;
		}
		int to = pose.voidRift() ? VOID_TINT : PORTAL_TINT;
		float f = pose.flash();
		int r = Math.round(Mth.lerp(f, tint >> 16 & 0xFF, (tint >> 16 & 0xFF) * (to >> 16 & 0xFF) / 255.0F));
		int g = Math.round(Mth.lerp(f, tint >> 8 & 0xFF, (tint >> 8 & 0xFF) * (to >> 8 & 0xFF) / 255.0F));
		int b = Math.round(Mth.lerp(f, tint & 0xFF, (tint & 0xFF) * (to & 0xFF) / 255.0F));
		return tint & 0xFF000000 | r << 16 | g << 8 | b;
	}

	/** The pose on the model (laid on after it animates, for the body and for the held-item layers alike). */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		Pose pose = state.getData(KEY);
		if (pose == null || pose.k() <= 0.0F) {
			return;
		}
		boolean right = state.mainArm == HumanoidArm.RIGHT;
		ModelPart main = right ? h.rightArm : h.leftArm, off = right ? h.leftArm : h.rightArm;
		float out = right ? 1.0F : -1.0F;
		float k = pose.k(), t = pose.t();
		switch (pose.stance() * ArsenalLeaning.POSES + pose.variant()) {
			// Close: blade out low to the side, off hand open at the chest
			case 0 -> {
				arm(main, k, -0.25F, 0.0F, out * 0.85F);
				arm(off, k, -1.2F, out * 0.5F, 0.0F);
			}
			// Close: blade spun up and rested on the shoulder
			case 1 -> {
				arm(main, k, -2.5F, -out * 0.65F, 0.0F);
				arm(off, k, 0.1F, 0.0F, -out * 0.15F);
				h.head.zRot = Mth.lerp(k, h.head.zRot, -out * 0.12F);
			}
			// Close: blade pointed at the foe, off hand beckoning
			case 2 -> {
				float curl = Math.max(0.0F, Mth.sin(t * 0.6F)) * 0.6F;
				arm(main, k, -1.55F, -out * 0.1F, 0.0F);
				arm(off, k, -1.3F + curl, out * 0.3F, 0.0F);
			}
			// Far: weapon raised beside the head, off hand on the hip
			case 3 -> {
				arm(main, k, -2.4F, -out * 0.35F, out * 0.1F);
				arm(off, k, 0.25F, 0.0F, -out * 0.6F);
			}
			// Far: both arms out wide, aiming either way
			case 4 -> {
				arm(main, k, -1.5F, out * 0.9F, 0.0F);
				arm(off, k, -1.5F, -out * 0.9F, 0.0F);
			}
			// Far: the weapon twirled once, then levelled straight ahead
			case 5 -> {
				float twirl = Mth.clamp(t / 6.0F, 0.0F, 1.0F);
				float spin = (1.0F - twirl) * Mth.sin(twirl * Mth.TWO_PI) * 0.8F;
				arm(main, k, Mth.lerp(twirl, -0.9F, -1.55F), -out * 0.1F, out * spin);
				arm(off, k, 0.0F, 0.0F, -out * 0.1F);
			}
			// Footwork: a light forward lean on the toes, arms loose
			case 6 -> {
				h.body.xRot = Mth.lerp(k, h.body.xRot, 0.25F);
				arm(main, k, 0.3F, 0.0F, out * 0.2F);
				arm(off, k, -0.35F, 0.0F, -out * 0.2F);
				if (pose.legs()) {
					leg(h.rightLeg, k, -0.15F, 0.0F);
					leg(h.leftLeg, k, 0.2F, 0.0F);
				}
			}
			// Footwork: a quick hop, knees tucked
			case 7 -> {
				float hop = Mth.sin(Mth.clamp(t / 8.0F, 0.0F, 1.0F) * Mth.PI);
				arm(main, k, -0.6F * hop, 0.0F, out * (0.3F + 0.4F * hop));
				arm(off, k, -0.6F * hop, 0.0F, -out * (0.3F + 0.4F * hop));
				if (pose.legs()) {
					leg(h.rightLeg, k, -0.9F * hop, 0.0F);
					leg(h.leftLeg, k, -0.6F * hop, 0.0F);
				}
			}
			// Footwork: a sidestep, arms swept back
			case 8 -> {
				h.body.yRot = Mth.lerp(k, h.body.yRot, out * 0.3F);
				arm(main, k, 0.6F, 0.0F, out * 0.5F);
				arm(off, k, 0.6F, 0.0F, -out * 0.5F);
				if (pose.legs()) {
					leg(h.rightLeg, k, 0.0F, 0.3F);
					leg(h.leftLeg, k, 0.0F, -0.3F);
				}
			}
			// Guard: forearms crossed in front of the chest
			case 9 -> {
				arm(main, k, -1.35F, -out * 0.6F, 0.0F);
				arm(off, k, -1.45F, out * 0.6F, 0.0F);
			}
			// Guard: off hand raised palm out, the weapon held low behind
			case 10 -> {
				arm(off, k, -1.6F, out * 0.15F, 0.0F);
				arm(main, k, 0.45F, 0.0F, out * 0.15F);
			}
			// Guard: planted wide, the weapon level across the body
			default -> {
				arm(main, k, -1.2F, -out * 0.8F, 0.0F);
				arm(off, k, -1.0F, out * 0.3F, 0.0F);
				if (pose.legs()) {
					leg(h.rightLeg, k, 0.0F, 0.3F);
					leg(h.leftLeg, k, 0.0F, -0.3F);
				}
			}
		}
	}

	/** Set, not added: the pose may be laid twice on one model (for the layers and for the draw). */
	private static void arm(ModelPart arm, float k, float x, float y, float z) {
		arm.xRot = Mth.lerp(k, arm.xRot, x);
		arm.yRot = Mth.lerp(k, arm.yRot, y);
		arm.zRot = Mth.lerp(k, arm.zRot, z);
	}

	private static void leg(ModelPart leg, float k, float x, float z) {
		leg.xRot = Mth.lerp(k, leg.xRot, x);
		leg.zRot = Mth.lerp(k, leg.zRot, z);
	}

	/** The stance's name, big, just over the ability block (ArsenalPowerClient#renderHud), fading out. */
	public static void renderName(GuiGraphicsExtractor graphics, Font font, Player player, int blockTop) {
		Minecraft minecraft = Minecraft.getInstance();
		if (mine == null || minecraft.level == null) {
			return;
		}
		float t = minecraft.level.getGameTime() - mine.start();
		if (t > NAME_TICKS) {
			mine = null;
			return;
		}
		float fade = Mth.clamp((NAME_TICKS - t) / NAME_FADE, 0.0F, 1.0F);
		int alpha = Math.max(8, Math.round(fade * 255.0F));
		int color = ArsenalVoid.isVoid(player) ? VOID_NAME : ArsenalLeaning.PORTAL_COLOR;
		Component name = Component.translatable("message.jaymospowers.arsenal.hail",
			Component.translatable("arsenal.jaymospowers.leaning." + NAMES[Math.floorMod(mine.stance(), NAMES.length)])).withStyle(ChatFormatting.BOLD);
		float rise = (1.0F - Mth.clamp(t / 4.0F, 0.0F, 1.0F)) * 6.0F;
		graphics.pose().pushMatrix();
		graphics.pose().translate(PowerDock.left() + 2, blockTop - font.lineHeight * NAME_SCALE - 4 + rise);
		graphics.pose().scale(NAME_SCALE, NAME_SCALE);
		graphics.text(font, name, 0, 0, alpha << 24 | color, true);
		graphics.pose().popMatrix();
	}
}
