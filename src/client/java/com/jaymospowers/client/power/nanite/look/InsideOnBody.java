package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.client.BodyFit;
import com.jaymospowers.client.Dismembered;
import com.jaymospowers.client.backpack.BackpackClient;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.power.nanite.form.InsideKind;
import com.jaymospowers.power.nanite.form.InsideLook;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * What's inside you, shown on your body: weapons crossed on your back under the shield (a sword and a mace hang at your hips when
 * the back is full), the pocket's box at your waist, a tool along each forearm. Everyone sees it (what's inside is sent to everyone: InsideLook). A thing that's out (formed in your
 * hand, or thrown) leaves its place, and a forearm's tool steps aside while the forearm itself becomes a tool (ToolLook).
 */
public final class InsideOnBody extends RenderLayer<AvatarRenderState, PlayerModel> {
	public InsideOnBody(final RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	/** One thing to show, and what it is. */
	public record Shown(InsideKind kind, ItemStackRenderState item) {
	}

	/**
	 * What to draw for one player: the things, whether each forearm is busy being a tool, and how far out from the body they sit
	 * (pixels): over armour or the suit's plates, and over whatever they carry on their back and at their hips for real.
	 */
	public record Drawn(List<Shown> items, boolean rightArmBusy, boolean leftArmBusy, float out, float overBack, float overHips) {
	}

	/** How far out over armour or plates, over things carried in the same places, and over a backpack (pixels). */
	private static final float OVER_PLATES = 1.0F;
	private static final float OVER_CARRIED = 2.6F;
	private static final float OVER_BACKPACK = 5.0F;

	/** Weapons, worn on the back in this order, and tools, worn on the forearms. */
	private static final InsideKind[] WEAPONS = {InsideKind.SWORD, InsideKind.MACE, InsideKind.SPEAR, InsideKind.TRIDENT, InsideKind.BOW,
		InsideKind.CROSSBOW, InsideKind.LIGHTNING_ROD};
	private static final InsideKind[] RIGHT_TOOLS = {InsideKind.PICKAXE, InsideKind.SHOVEL, InsideKind.HOE};
	private static final InsideKind[] LEFT_TOOLS = {InsideKind.AXE, InsideKind.SHEARS, InsideKind.HOE};

	/** Worked out as the game gets this player ready to draw: null for nothing to show. */
	public static @Nullable Drawn of(final Player player, final ToolLook.Pose tool) {
		final NanoState nano = NanoAttachments.get(player);
		if (!nano.absorbed() || !nano.form().bodyShaped() || player.isSpectator()) {
			return null;
		}
		final InsideLook look = InsideLook.of(player);
		final Minecraft minecraft = Minecraft.getInstance();
		final List<Shown> items = new ArrayList<>();
		for (InsideKind kind : InsideKind.values()) {
			final ItemStack stack = look.get(kind);
			if (stack.isEmpty() || look.out(kind) || kind == InsideKind.ELYTRA) {
				continue; // (an elytra shows as its wings when you glide)
			}
			if (TakeLook.arriving(player, kind)) {
				continue; // (just taken in: still on its way up your arm)
			}
			final ItemStackRenderState item = new ItemStackRenderState();
			minecraft.getItemModelResolver().updateForTopItem(item, stack, ItemDisplayContext.FIXED, player.level(), player, player.getId() * 31 + kind.ordinal());
			if (!item.isEmpty()) {
				items.add(new Shown(kind, item));
			}
		}
		if (items.isEmpty()) {
			return null;
		}
		final boolean busy = tool.toolness() > 0.05F;
		final boolean plated = nano.suited() || !player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty();
		return new Drawn(items, busy && !tool.left(), busy && tool.left(), plated ? OVER_PLATES : 0.0F,
			carries(player, BodyWeapons.Home.BACK_LEFT, BodyWeapons.Home.BACK_RIGHT, BodyWeapons.Home.BACK_SHIELD, BodyWeapons.Home.BACK_TOOL,
				BodyWeapons.Home.TWIN_OUTER, BodyWeapons.Home.TWIN_INNER) ? OVER_CARRIED : 0.0F,
			carries(player, BodyWeapons.Home.HIP_LEFT, BodyWeapons.Home.HIP_RIGHT) ? OVER_CARRIED : 0.0F);
	}

	/** Do they carry something in one of these places on their body? */
	private static boolean carries(final Player player, final BodyWeapons.Home... homes) {
		final List<ItemStack> shown = BodyWeapons.shown(player);
		for (BodyWeapons.Home home : homes) {
			if (home.ordinal() < shown.size() && !shown.get(home.ordinal()).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final float yRot,
		final float xRot) {
		final Drawn drawn = ((FabricRenderState) state).getData(CloudRegistry.INSIDE);
		if (drawn == null || state.isInvisible || state.isSpectator || ((FabricRenderState) state).getData(Dismembered.ONLY) != null) {
			return;
		}
		this.sheathed(poseStack, collector, light, state, drawn);
	}

	/** The shield flat on the back, and the pocket's box at the waist. True if there's a shield. */
	private boolean shieldAndPocket(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state,
		final Drawn drawn, final float out) {
		final PlayerModel model = this.getParentModel();
		final Shown shield = find(drawn, InsideKind.SHIELD);
		if (shield != null) {
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.body.translateAndRotate(poseStack);
			poseStack.translate(0.0F, 5.5F / 16.0F, (2.3F + out) / 16.0F);
			draw(poseStack, collector, light, state, shield, 0.6F, 0.0F, 0.025F);
			poseStack.popPose();
		}
		final Shown box = find(drawn, InsideKind.SHULKER_BOX);
		if (box != null) {
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.body.translateAndRotate(poseStack);
			poseStack.translate(3.2F / 16.0F, 10.8F / 16.0F, (2.9F + out) / 16.0F);
			draw(poseStack, collector, light, state, box, 0.2F, 0.0F, 0.0F);
			poseStack.popPose();
		}
		return shield != null;
	}

	/** Weapons crossed on the back behind the shield, the pocket at the waist, a tool along each forearm. */
	private void sheathed(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state, final Drawn drawn) {
		final PlayerModel model = this.getParentModel();
		final List<Shown> weapons = pick(drawn, WEAPONS);
		final float out = drawn.out() + drawn.overBack() + (BackpackClient.worn(state) ? OVER_BACKPACK : 0.0F);
		final boolean shielded = this.shieldAndPocket(poseStack, collector, light, state, drawn, out);
		// more than two: the sword hangs at the left hip, the mace at the right, heads up by the belt
		for (int side = 0; side < 2 && weapons.size() > 2; side++) {
			final Shown hung = find(drawn, side == 0 ? InsideKind.SWORD : InsideKind.MACE);
			if (hung == null) {
				continue;
			}
			weapons.remove(hung);
			final float sign = side == 0 ? 1.0F : -1.0F;
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.body.translateAndRotate(poseStack);
			poseStack.translate(sign * (4.5F + drawn.out() + drawn.overHips()) / 16.0F, 13.0F / 16.0F, 1.0F / 16.0F);
			poseStack.rotate(Axis.YP.rotationDegrees(-sign * 90.0F));
			// a sword's hilt is the bottom left of its picture and a mace's head the top right: each that end up, the other trailing back
			draw(poseStack, collector, light, state, hung, 0.66F, side == 0 ? 155.0F : -20.0F, 0.0F);
			poseStack.popPose();
		}
		// weapons, crossed (one each way, the next ones in between), tips up over the shoulders
		for (int i = 0; i < weapons.size() && i < 4; i++) {
			final float angle = switch (i) {
				case 0 -> weapons.size() == 1 ? 20.0F : 32.0F;
				case 1 -> -32.0F;
				case 2 -> 8.0F;
				default -> -8.0F;
			};
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.body.translateAndRotate(poseStack);
			poseStack.translate(0.0F, 6.6F / 16.0F, ((shielded ? 3.0F : 2.3F) + out) / 16.0F + i * 0.004F);
			poseStack.rotate(Axis.ZP.rotationDegrees(angle));
			draw(poseStack, collector, light, state, weapons.get(i), 0.66F, -45.0F, 0.0F);
			poseStack.popPose();
		}
		// (an arm reaches 3 pixels out from its joint, a slim one 2, and its sleeve a quarter more)
		final float arm = (BodyFit.slim(model, state) ? 2.55F : 3.55F) + drawn.out();
		// a tool along the outside of each forearm, its head at the elbow (stepping aside while the forearm is a tool itself)
		final Shown right = first(drawn, RIGHT_TOOLS, null);
		final Shown left = first(drawn, LEFT_TOOLS, right != null ? right.kind() : null);
		if (right != null && !drawn.rightArmBusy() && model.rightArm.visible) {
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.rightArm.translateAndRotate(poseStack);
			poseStack.translate(-arm / 16.0F, 6.5F / 16.0F, 0.0F);
			poseStack.rotate(Axis.YP.rotationDegrees(90.0F));
			draw(poseStack, collector, light, state, right, 0.42F, 135.0F, 0.0F);
			poseStack.popPose();
		}
		if (left != null && !drawn.leftArmBusy() && model.leftArm.visible) {
			poseStack.pushPose();
			model.root().translateAndRotate(poseStack);
			model.leftArm.translateAndRotate(poseStack);
			poseStack.translate(arm / 16.0F, 6.5F / 16.0F, 0.0F);
			poseStack.rotate(Axis.YP.rotationDegrees(-90.0F));
			draw(poseStack, collector, light, state, left, 0.42F, -135.0F, 0.0F);
			poseStack.popPose();
		}
	}

	// ------------------------------------------------------------------ helpers

	/**
	 * Draws a thing centered where the pose stands, its longest side {@code size} blocks, turned in its own plane by
	 * {@code turn} degrees (the game's pictures hold a tool corner to corner) and stood {@code out} blocks out from the
	 * surface.
	 */
	private static void draw(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state,
		final Shown shown, final float size, final float turn, final float out) {
		final ItemStackRenderState item = shown.item();
		final AABB box = item.getModelBoundingBox();
		final double longest = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
		// (anything solid, the pocket's box, kept small: it's as big as it looks every way round)
		final boolean solid = Math.min(box.getXsize(), Math.min(box.getYsize(), box.getZsize())) > longest * 0.5;
		final float scale = (longest > 1.0E-4 ? (float) (size / longest) : size) * (solid ? Math.min(1.0F, 0.18F / size) : 1.0F);
		poseStack.pushPose();
		poseStack.translate(0.0F, 0.0F, out);
		// (the model's frame is upside down: the right way up first)
		poseStack.rotate(Axis.ZP.rotationDegrees(180.0F + turn));
		// facing out from the back (the model's +z is behind you)
		poseStack.rotate(Axis.YP.rotationDegrees(180.0F));
		poseStack.scale(scale, scale, scale);
		poseStack.translate(-box.getCenter().x, -box.getCenter().y, -box.getCenter().z);
		item.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
	}

	private static List<Shown> pick(final Drawn drawn, final InsideKind[] kinds) {
		final List<Shown> out = new ArrayList<>();
		for (InsideKind kind : kinds) {
			final Shown shown = find(drawn, kind);
			if (shown != null) {
				out.add(shown);
			}
		}
		return out;
	}

	private static @Nullable Shown find(final Drawn drawn, final InsideKind kind) {
		for (Shown shown : drawn.items()) {
			if (shown.kind() == kind) {
				return shown;
			}
		}
		return null;
	}

	private static @Nullable Shown first(final Drawn drawn, final InsideKind[] kinds, final @Nullable InsideKind not) {
		for (InsideKind kind : kinds) {
			if (kind != not) {
				final Shown shown = find(drawn, kind);
				if (shown != null) {
					return shown;
				}
			}
		}
		return null;
	}
}
