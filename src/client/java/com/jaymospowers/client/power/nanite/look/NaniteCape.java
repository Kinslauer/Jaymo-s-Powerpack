package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.seed.CubeBatch;
import com.jaymospowers.power.nanite.form.BackLegs;
import com.jaymospowers.power.nanite.form.Looks;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitColors;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * The nanite cape, picked for the suit's look (Andy's nanite pick l1): a cape of the suit's own cubes down your back, short
 * (to the hips), long (to the calves), or long and split up the middle into two tails. It forms with the suit, row by row
 * from the shoulders down, and goes with it. Its cubes are the suit's plates, its edges the suit's lights, and it hangs and
 * streams the way a cape does in the game (leaning back as you move, flapping as you walk or fall, swinging to the side),
 * bending more toward its hem and rippling along it. Everyone sees it. It folds away for whatever else needs your
 * back: an elytra, a backpack, the four back legs, an Octo Core's arms.
 */
public final class NaniteCape extends RenderLayer<AvatarRenderState, PlayerModel> {
	public NaniteCape(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** What to draw for one player: which cape, its colors (RGB), how far it has formed (0 to 1), and the suit's style. */
	public record Drawn(int cape, int plate, int light, float shown, int style, boolean overArmor) {
	}

	private static final int FULL_BRIGHT = 15728880;
	/** Rows (each a pixel tall) for a short cape and a long one; a split cape splits from this row down. */
	private static final int SHORT_ROWS = 12;
	private static final int LONG_ROWS = 21;
	private static final int SPLIT_FROM = 8;

	/** Worked out as the game gets this player ready to draw: null for no cape. */
	public static @Nullable Drawn of(final Player player) {
		final int looks = Looks.of(player);
		final int cape = Looks.Part.CAPE.in(looks);
		if (cape == Looks.CAPE_NONE || player.isSpectator()) {
			return null;
		}
		final NanoState nano = NanoAttachments.get(player);
		if (!nano.absorbed() || !nano.form().bodyShaped() || !NanoLook.drawsCubes(player)) {
			return null;
		}
		if (player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA) || player.isFallFlying() || backTaken(player)) {
			return null;
		}
		final SuitLook.Pose pose = SuitLook.update(player);
		if (!pose.any()) {
			return null;
		}
		// it forms with the suit, a moment after the plating starts out from the chest, and goes before the rest
		final float shown = pose.on() ? smooth((pose.seconds() - 0.3F) / 0.7F) : 1.0F - smooth(pose.seconds() / 0.5F);
		if (shown <= 0.0F) {
			return null;
		}
		final int colors = SuitColors.of(player);
		final int style = Looks.style(looks);
		return new Drawn(cape, com.jaymospowers.client.power.nanite.voxel.SuitRenderer.capeColor(colors, style), SuitColors.lightPaint(colors, style), shown, style,
			!player.getItemBySlot(EquipmentSlot.CHEST).isEmpty());
	}

	/** Something else is on their back, where the cape would hang through it. */
	private static boolean backTaken(final Player player) {
		return BackLegs.four(player) || com.jaymospowers.power.nanite.form.NanoArms.out(player) || com.jaymospowers.rig.RigOcto.wears(player)
			|| com.jaymospowers.backpack.Backpack.wearing(player);
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot,
		final float xRot) {
		final Drawn drawn = ((FabricRenderState) state).getData(CloudRegistry.CAPE);
		if (drawn == null || state.isInvisible || state.isSpectator) {
			return;
		}
		final boolean longCape = drawn.cape() != Looks.CAPE_SHORT;
		final boolean split = drawn.cape() == Looks.CAPE_SPLIT;
		final int rows = longCape ? LONG_ROWS : SHORT_ROWS;
		final float seconds = state.ageInTicks / 20.0F;
		// how the game swings a cape: back as you move, flapping as you walk or fall, to the side as you turn
		float lean = 6.0F + state.capeLean / 2.0F + state.capeFlap;
		if (state.isCrouching) {
			lean += 22.0F;
		}
		lean = Math.clamp(lean, -4.0F, 88.0F);
		final float moving = Math.min(1.0F, state.capeLean / 60.0F);
		final float ripple = 1.8F + 7.0F * moving;

		// each row: where its top edge is (y down, z back, in pixels) and its slant, built down the cape like a chain
		final float[] top = new float[rows * 2 + 2];
		final float[] slant = new float[rows];
		float y = 0.0F;
		float z = 0.0F;
		for (int r = 0; r < rows; r++) {
			final float down = r / (float) (rows - 1);
			// stiffer at the shoulders, freer toward the hem, with a ripple running down it
			final float angle = lean * (0.3F + 0.7F * (float) Math.pow(down, 1.2)) + ripple * down * Mth.sin(seconds * (5.0F + 5.0F * moving) - r * 0.55F);
			final float a = angle * Mth.DEG_TO_RAD;
			slant[r] = a;
			top[r * 2] = y;
			top[r * 2 + 1] = z;
			y += Mth.cos(a);
			z += Mth.sin(a);
		}
		// forming: row by row from the shoulders down
		final float formed = drawn.shown() * rows;
		final int plate = drawn.plate();
		final int lightRgb = drawn.light();
		// clear of the plates under it: the suit's flat ones, a real chestplate, or the layered plates' spine unit
		final float back = ((drawn.style() == Looks.HEAVY || drawn.overArmor() ? 3.4F : 2.75F)
			+ com.jaymospowers.client.rig.RigSuit.backpackClearance(state)) / 16.0F;

		poseStack.pushPose();
		final PlayerModel model = this.getParentModel();
		model.root().translateAndRotate(poseStack);
		model.body.translateAndRotate(poseStack);
		poseStack.translate(0.0F, 0.15F / 16.0F, back);
		poseStack.rotate(Axis.ZP.rotationDegrees(state.capeLean2 / 2.0F));
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE), (pose, buffer) -> {
			for (int r = 0; r < rows && r < formed; r++) {
				final float size = Math.min(1.0F, formed - r);
				final PoseStack.Pose row = rowPose(pose, top, slant, r);
				final CubeBatch batch = CubeBatch.of(row);
				final int width = width(r, rows, longCape);
				for (int c = 0; c < width; c++) {
					final float x = c - (width - 1) / 2.0F;
					if (split && r >= SPLIT_FROM && Math.abs(x) < 1.0F) {
						continue;
					}
					final float fan = split && r >= SPLIT_FROM ? Math.signum(x) * (r - SPLIT_FROM) * 0.12F : 0.0F;
					final boolean edge = edge(r, c, rows, width, split, x);
					final int color = edge ? 0xFF000000 | lightRgb : 0xFF000000 | shade(plate, (r * 7 + c * 13) * 0x9E3779B9);
					batch.cube(buffer, (x + fan) / 16.0F, 0.0F, 0.0F, 0.48F * size / 16.0F, color, edge ? FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY, false);
				}
			}
		});
		if (com.jaymospowers.client.LowEndMode.on() || !com.jaymospowers.client.power.nanite.NanoSettings.glow) {
			poseStack.popPose();
			return;
		}
		// the edges' light, softly glowing round them
		collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
			final float[] axes = new float[9];
			final org.joml.Vector3f center = new org.joml.Vector3f();
			final org.joml.Vector3f v = new org.joml.Vector3f();
			final float glow = 0.32F + 0.08F * Mth.sin(seconds * 2.2F);
			final int color = Glow.color(glow, 0.3F, 0.0F, lightRgb);
			for (int r = 0; r < rows && r < formed; r++) {
				final PoseStack.Pose row = rowPose(pose, top, slant, r);
				final int width = width(r, rows, longCape);
				for (int c = 0; c < width; c++) {
					final float x = c - (width - 1) / 2.0F;
					if (split && r >= SPLIT_FROM && Math.abs(x) < 1.0F) {
						continue;
					}
					if (!edge(r, c, rows, width, split, x)) {
						continue;
					}
					final float fan = split && r >= SPLIT_FROM ? Math.signum(x) * (r - SPLIT_FROM) * 0.12F : 0.0F;
					row.pose().transformPosition((x + fan) / 16.0F, 0.0F, 0.0F, center);
					for (int k = 0; k < 3; k++) {
						row.pose().transformDirection(k == 0 ? 0.66F / 16.0F : 0.0F, k == 1 ? 0.66F / 16.0F : 0.0F, k == 2 ? 0.66F / 16.0F : 0.0F, v);
						axes[k * 3] = v.x;
						axes[k * 3 + 1] = v.y;
						axes[k * 3 + 2] = v.z;
					}
					Glow.box(buffer, center.x, center.y, center.z, axes, color);
				}
			}
		});
		poseStack.popPose();
	}

	/** One row's pose: at the middle of its pixel, slanted its way. */
	private static PoseStack.Pose rowPose(final PoseStack.Pose pose, final float[] top, final float[] slant, final int r) {
		final PoseStack.Pose row = pose.copy();
		final float a = slant[r];
		row.translate(0.0F, (top[r * 2] + 0.5F * Mth.cos(a)) / 16.0F, (top[r * 2 + 1] + 0.5F * Mth.sin(a)) / 16.0F);
		row.rotate(Axis.XP, a);
		return row;
	}

	/** How many cubes across a row is: narrower over the shoulders, a little wider toward a long cape's hem. */
	private static int width(final int r, final int rows, final boolean longCape) {
		return r < 2 ? 8 : longCape && r > rows * 0.6F ? 12 : 10;
	}

	/** A cube of the edge (the suit's light): the hem, the sides, and the split's inner edges. */
	private static boolean edge(final int r, final int c, final int rows, final int width, final boolean split, final float x) {
		return r == rows - 1 || c == 0 || c == width - 1 || split && r >= SPLIT_FROM && Math.abs(x) < 2.0F;
	}

	/** The plates' color, each cube a touch lighter or darker so it reads as nanites. */
	private static int shade(final int rgb, final int hash) {
		final float by = 0.9F + 0.16F * ((hash >>> 24) / 255.0F);
		final int r = Math.min(255, Math.round(((rgb >> 16) & 0xFF) * by));
		final int g = Math.min(255, Math.round(((rgb >> 8) & 0xFF) * by));
		final int b = Math.min(255, Math.round((rgb & 0xFF) * by));
		return r << 16 | g << 8 | b;
	}

	private static float smooth(final float x) {
		final float t = Math.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
