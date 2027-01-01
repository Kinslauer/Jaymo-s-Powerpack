package com.jaymoskitchen.client.hands;

import com.jaymoskitchen.cooking.hands.Geometry;
import com.jaymoskitchen.cooking.hands.HandsOn;
import com.jaymoskitchen.cooking.hands.Pick;
import com.jaymoskitchen.delight.CookwareBlock;
import com.jaymoskitchen.net.Payloads.HandsSync;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The food you can see (Hands-On Delight's look, picked by Andy): what lies on a station, what went in the dish that's
 * cooking, and the dish once it's done, drawn on the station itself for everyone near, not only on the plate under your own
 * crosshair. In a pot it lies in the pot and turns as it's stirred; on a pan or a grill it turns over when it's flipped (and
 * goes up high when the pan or the wok is tossed); a keg's or a kettle's drinks waiting to be poured stand on top of it. Drawn from what
 * the server sends for each station ({@link HandsSync#shown}, {@link HandsSync#tap}).
 */
final class StationFood {
	/** How far off (blocks) the food is still drawn. */
	static final double RANGE = 24.0;
	/** Most things drawn on one station, how big each is, and how far round the middle they lie (blocks). */
	static final int MOST = 9;
	static final float SIZE = 0.28F, RING = 0.17F;
	/** How far down into a pot (blocks) the food sits, and how fast it turns round the pot while stirred (radians a tick). */
	static final float IN_POT = 0.12F, STIR_TURN = 0.08F;
	/** How far under the rim of a pan or a wok, which are shallow, it sits (blocks). */
	static final float IN_PAN = 0.05F;
	/** How high a flip throws the food with the tongs, and with a toss of the pan or the wok (blocks). */
	static final float FLIP_LIFT = 0.15F, TOSS_LIFT = 0.45F;
	/** Ticks a flip takes (the grill's). */
	static final float FLIP_TICKS = com.jaymoskitchen.cooking.Grill.FLIP_TICKS;
	/** Ticks the food is in the air when the wok is tossed (the wok's run counts them: {@code WokRun}'s toss). */
	static final float WOK_TOSS_TICKS = 8.0F;
	/** Most drinks shown standing on a keg or kettle. */
	static final int MOST_DRINKS = 3;

	private StationFood() {
	}

	static void render(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		Level level = minecraft.level;
		if (!HandsOn.clientOn || level == null || HandsClient.VIEWS.isEmpty()) {
			return;
		}
		CameraRenderState camera = context.levelState().cameraRenderState;
		float time = HandsClient.clock + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		PoseStack poseStack = context.poseStack();
		for (HandsClient.View view : HandsClient.VIEWS.values()) {
			HandsSync sync = view.sync();
			List<ItemStack> shown = sync.shown();
			if (shown.isEmpty() && sync.tap().isEmpty()) {
				continue;
			}
			BlockPos pos = sync.pos();
			Vec3 centre = centre(level, pos);
			Vec3 at = centre.subtract(camera.pos);
			if (at.lengthSqr() > RANGE * RANGE) {
				continue;
			}
			int light = LightCoordsUtil.getLightCoords(level, pos.above());
			boolean running = sync.phase() == HandsSync.PHASE_RUNNING;
			Pick.Kind kind = Pick.Kind.byIndex(sync.kind());
			float age = Math.max(0.0F, time - view.seen());
			// a stirred pot turns its food round; a flip throws it up and over
			float spin = running && (kind == Pick.Kind.STIR || kind == Pick.Kind.SEQUENCE || kind == Pick.Kind.WOK) ? time * STIR_TURN : 0.0F;
			float lift = 0.0F;
			float over = 0.0F;
			if (running && kind == Pick.Kind.GRILL && sync.ints().length > 1 && sync.ints()[1] >= 0) {
				float p = Mth.clamp((sync.ints()[1] + age) / FLIP_TICKS, 0.0F, 1.0F);
				boolean toss = sync.ints().length > 3 && sync.ints()[3] == 1;
				lift = Mth.sin(p * Mth.PI) * (toss ? TOSS_LIFT : FLIP_LIFT);
				over = p * 180.0F;
			} else if (running && kind == Pick.Kind.WOK && sync.ints().length > 4 && sync.ints()[4] >= 0) {
				// flicked up out of the wok, right over and back in
				float p = Mth.clamp((sync.ints()[4] + age) / WOK_TOSS_TICKS, 0.0F, 1.0F);
				lift = Mth.sin(p * Mth.PI) * TOSS_LIFT;
				over = p * 360.0F;
			}
			int count = Math.min(MOST, shown.size());
			for (int i = 0; i < count; i++) {
				float a = count == 1 ? 0.0F : i * Mth.TWO_PI / count + spin;
				float r = count == 1 ? 0.0F : RING;
				poseStack.pushPose();
				poseStack.translate((float) at.x + Mth.cos(a) * r, (float) at.y + 0.02F + i * 0.004F + lift, (float) at.z + Mth.sin(a) * r);
				poseStack.rotateDegrees(Axis.YP, -a * Mth.RAD_TO_DEG + 90.0F);
				poseStack.rotateDegrees(Axis.XP, 90.0F + over);
				poseStack.scale(SIZE, SIZE, SIZE);
				draw(minecraft, context, poseStack, shown.get(i), level, light, i);
				poseStack.popPose();
			}
			ItemStack tap = sync.tap();
			int drinks = Math.min(MOST_DRINKS, tap.getCount());
			for (int i = 0; i < drinks; i++) {
				Vec3 top = Geometry.topCenter(level, pos).subtract(camera.pos);
				float a = i * Mth.TWO_PI / Math.max(1, drinks);
				poseStack.pushPose();
				poseStack.translate((float) top.x + Mth.cos(a) * 0.18F, (float) top.y + 0.12F, (float) top.z + Mth.sin(a) * 0.18F);
				poseStack.rotateDegrees(Axis.YP, -a * Mth.RAD_TO_DEG);
				poseStack.scale(0.3F, 0.3F, 0.3F);
				draw(minecraft, context, poseStack, tap, level, light, i);
				poseStack.popPose();
			}
		}
	}

	/** Where the food lies: in a pot, a little down inside it; in a pan or a wok, just under its rim; on anything else, on its top. */
	static Vec3 centre(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof CookwareBlock cookware && !cookware.isPot()) {
			return Geometry.topCenter(level, pos).subtract(0.0, IN_PAN, 0.0);
		}
		if (state.getBlock() instanceof CookwareBlock || state.getBlock() instanceof net.blay09.mods.cookingforblockheads.block.OvenBlock) {
			return Geometry.potCenter(level, pos).subtract(0.0, IN_POT, 0.0);
		}
		return Geometry.topCenter(level, pos);
	}

	private static void draw(Minecraft minecraft, LevelRenderContext context, PoseStack poseStack, ItemStack stack, Level level, int light, int seed) {
		ItemStackRenderState state = new ItemStackRenderState();
		minecraft.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.FIXED, level, null, seed);
		state.submit(poseStack, context.submitNodeCollector(), light, OverlayTexture.NO_OVERLAY, 0);
	}
}
