package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.cloud.CloudCapture;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.cloud.CubeCloud;
import com.jaymospowers.client.power.nanite.cloud.Layer;
import com.jaymospowers.client.power.nanite.cloud.PlayerFrame;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.client.power.nanite.voxel.VoxelLevels;
import com.jaymospowers.client.power.nanite.voxel.VoxelSubmit;
import com.jaymospowers.power.nanite.form.NanoForm;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Swaps the player's solid body for nanite cubes. Everything else the renderer does
 * (held items, name tag, shadow, cape, elytra) still runs as normal, except while the
 * player is in a form: then only the cubes (body + armor) are drawn.
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
	private static final String SUBMIT =
		"submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";

	/**
	 * A mob copy with the cube look switched off: there's no change to show, so the mob is simply drawn in the
	 * player's place (and the player isn't).
	 */
	@Inject(method = SUBMIT, at = @At("HEAD"), cancellable = true)
	private void nanotech$plainMobCopy(
		final LivingEntityRenderState state, final PoseStack poseStack, final SubmitNodeCollector collector,
		final CameraRenderState camera, final CallbackInfo ci
	) {
		if (!NanoSettings.enabled && state instanceof AvatarRenderState avatar) {
			final com.jaymospowers.client.power.nanite.look.MobLook.Drawn mob = ((FabricRenderState) avatar).getData(CloudRegistry.MOB);
			if (mob != null) {
				com.jaymospowers.client.power.nanite.look.MobLook.submit(mob, poseStack.last(), avatar.isCrouching ? 2.0F / 16.0F * avatar.scale : 0.0F,
					avatar.outlineColor, collector, camera);
				ci.cancel();
			}
		}
	}

	/** Start of a player's turn in the drawing queue: remember where they stand. */
	@Inject(method = SUBMIT, at = @At("HEAD"))
	private void nanotech$beginPlayer(
		final LivingEntityRenderState state, final PoseStack poseStack, final SubmitNodeCollector collector,
		final CameraRenderState camera, final CallbackInfo ci
	) {
		if (NanoSettings.enabled && state instanceof AvatarRenderState avatar) {
			VoxelLevels.camera(camera.projectionMatrix.m11());
			CloudRegistry.begin(avatar, poseStack.last().copy());
		}
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	@WrapOperation(
		method = SUBMIT,
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IIILnet/minecraft/client/renderer/texture/UvMapping;I)V"
		)
	)
	private void nanotech$drawBodyAsCubes(
		final SubmitNodeCollector collector,
		final Model model,
		final Object state,
		final PoseStack poseStack,
		final RenderType renderType,
		final int light,
		final int overlay,
		final int color,
		final @Nullable UvMapping uvMapping,
		final int outlineColor,
		final Operation<Void> original
	) {
		if (state instanceof AvatarRenderState noted && model instanceof net.minecraft.client.model.HumanoidModel<?> humanoid
			&& com.jaymospowers.client.power.nanite.look.NaniteTail.active(noted.id)) {
			// the legs form's tail and the six legs are made of your legs: their colours are read off the skin (see LegPalette)
			com.jaymospowers.client.power.nanite.look.LegPalette.note(noted.id, humanoid,
				((LivingEntityRenderer) (Object) this).getTextureLocation((LivingEntityRenderState) state), color);
		}
		final PlayerFrame frame = state instanceof AvatarRenderState avatar && model instanceof PlayerModel ? CloudRegistry.open(avatar.id) : null;
		if (frame == null || !frame.cubes) {
			original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			return;
		}
		final AvatarRenderState avatar = (AvatarRenderState) state;
		if (frame.realSkin && !frame.cloudMode) {
			// standing as yourself, the change long over: your real skin (and your clothes and armor on it, as their own layers)
			original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			return;
		}

		final Identifier texture = ((LivingEntityRenderer) (Object) this).getTextureLocation((LivingEntityRenderState) state);
		// Normal players: solid cubes (cutout), machined up close. Invisible-but-seen players keep vanilla's ghostly type.
		final TileTextures.Tiles tiles = avatar.isInvisible ? null : TileTextures.of(texture);
		final RenderType drawType = avatar.isInvisible ? renderType : RenderTypes.entityCutout(tiles != null ? tiles.id() : texture);

		if (frame.cloudMode) {
			// In a form (or changing): just remember the skin layer; the cloud is queued at the end.
			frame.addLayer(new Layer(
				model, state, drawType, light, overlay, color, uvMapping, 1.0F, poseStack.last().copy(), collector, outlineColor, texture, tiles
			));
			if (frame.vanillaToo) {
				original.call(collector, model, state, poseStack, renderType, light, overlay, color, uvMapping, outlineColor);
			}
			return;
		}
		final com.jaymospowers.client.power.nanite.look.MimicLook.Sweep sweep = ((FabricRenderState) avatar).getData(CloudRegistry.MIMIC);
		if (sweep != null && !avatar.isInvisible && uvMapping == null) {
			// changing skin: the new one where the change has reached, the old one below it (and the band of light between)
			VoxelSubmit.submitModel(
				collector, model, state, poseStack, renderType, drawType, light, overlay, color, uvMapping, outlineColor, avatar.ageInTicks, com.jaymospowers.client.power.nanite.NanoLook.spread(avatar.scale),
				tiles, frame.glow, true, frame.detail(texture, avatar.distanceToCameraSq), new com.jaymospowers.client.power.nanite.voxel.MimicSweep(sweep, true)
			);
			final TileTextures.Tiles oldTiles = TileTextures.of(sweep.from());
			VoxelSubmit.submitModel(
				collector, model, state, poseStack, renderType, RenderTypes.entityCutout(oldTiles != null ? oldTiles.id() : sweep.from()), light, overlay,
				color, uvMapping, 0, avatar.ageInTicks, com.jaymospowers.client.power.nanite.NanoLook.spread(avatar.scale), oldTiles, com.jaymospowers.client.power.nanite.look.BodyGlow.NONE, true,
				frame.detail(sweep.from(), avatar.distanceToCameraSq), new com.jaymospowers.client.power.nanite.voxel.MimicSweep(sweep, false)
			);
			return;
		}
		// chilled: a frosty blue; in a lava shell: glowing hot (the armor glows by its own heat, see SuitRenderer)
		final float frost = com.jaymospowers.client.power.nanite.look.ChillLook.frost(frame.nano);
		final float heat = com.jaymospowers.client.power.nanite.look.LavaShellLook.heat(frame.entityId);
		VoxelSubmit.submitModel(
			collector, model, state, poseStack, renderType, drawType, com.jaymospowers.client.power.nanite.look.LavaShellLook.light(light, heat), com.jaymospowers.client.power.nanite.look.ChillLook.frostOverlay(overlay, frost),
			com.jaymospowers.client.power.nanite.look.LavaShellLook.hot(com.jaymospowers.client.power.nanite.look.ChillLook.frosted(color, frost), heat), uvMapping, outlineColor, avatar.ageInTicks, com.jaymospowers.client.power.nanite.NanoLook.spread(avatar.scale),
			tiles, frame.glow, true, frame.detail(uvMapping == null ? texture : null, avatar.distanceToCameraSq)
		);
	}

	/** In a form (or falling apart), held items, capes, wings, heads and arrows would float in mid-air: skip everything but armor (real or nanite). */
	@SuppressWarnings("rawtypes")
	@WrapOperation(
		method = SUBMIT,
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/entity/layers/RenderLayer;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/client/renderer/entity/state/EntityRenderState;FF)V"
		)
	)
	private void nanotech$onlyArmorInForms(
		final RenderLayer layer,
		final PoseStack poseStack,
		final SubmitNodeCollector collector,
		final int light,
		final EntityRenderState state,
		final float yRot,
		final float xRot,
		final Operation<Void> original
	) {
		if (state instanceof AvatarRenderState avatar && !(layer instanceof HumanoidArmorLayer) && !(layer instanceof com.jaymospowers.client.power.nanite.look.NaniteArmor)) {
			final PlayerFrame frame = CloudRegistry.open(avatar.id);
			if (frame != null && frame.morphExtras && !nanotech$neverMorphs(layer)) {
				// (Andy 2026-12-10, "everything equipped should morph") what's worn goes into the cloud as cubes; MCA's body layers
				// too, so whatever is drawn from inside them (Jaymo's Kingdoms' 3D hair) is caught with them
				original.call(layer, poseStack, CloudCapture.wrap(collector, frame), light, state, yRot, xRot);
				return;
			}
			if (frame != null && frame.hideExtras && !nanotech$mcaBody(layer)) {
				return;
			}
		}
		original.call(layer, poseStack, collector, light, state, yRot, xRot);
	}

	/** Not worn, so never cubes: arrows and stings stuck in the body, a parrot on the shoulder, the riptide swirl. */
	@org.spongepowered.asm.mixin.Unique
	private static boolean nanotech$neverMorphs(final RenderLayer<?, ?> layer) {
		return layer instanceof net.minecraft.client.renderer.entity.layers.StuckInBodyLayer
			|| layer instanceof net.minecraft.client.renderer.entity.layers.ParrotOnShoulderLayer
			|| layer instanceof net.minecraft.client.renderer.entity.layers.SpinAttackEffectLayer;
	}

	/** MCA's villager look layers (skin, clothes, hair, face): MCA's body, which McaBodyCubesMixin turns into the cloud's cubes. */
	@org.spongepowered.asm.mixin.Unique
	private static @Nullable Class<?> nanotech$mcaLayer;
	@org.spongepowered.asm.mixin.Unique
	private static boolean nanotech$mcaLooked;

	@org.spongepowered.asm.mixin.Unique
	private static boolean nanotech$mcaBody(final RenderLayer<?, ?> layer) {
		if (!nanotech$mcaLooked) {
			nanotech$mcaLooked = true;
			try {
				nanotech$mcaLayer = Class.forName("net.conczin.mca.client.render.layer.VillagerLayer", false, layer.getClass().getClassLoader());
			} catch (ClassNotFoundException | LinkageError e) {
				nanotech$mcaLayer = null; // no MCA
			}
		}
		return nanotech$mcaLayer != null && nanotech$mcaLayer.isInstance(layer);
	}

	/**
	 * No round shadow under a block disguise (a dead giveaway) or under a body that has fallen
	 * apart into cubes. Shadows are worked out after everything else, so this hooks their size.
	 */
	@ModifyReturnValue(method = "getShadowRadius(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;)F", at = @At("RETURN"))
	private float nanotech$noShadow(final float original, @Local(argsOnly = true) final LivingEntityRenderState state) {
		if (NanoSettings.enabled && state instanceof AvatarRenderState avatar && Boolean.TRUE.equals(((FabricRenderState) avatar).getData(CloudRegistry.CUBES))
			&& (avatar.deathTime > 0.0F || CloudRegistry.nanoStateOf(avatar).form() == NanoForm.BLOCK
				|| CloudRegistry.nanoStateOf(avatar).form() == NanoForm.SWARM
				|| CloudRegistry.nanoStateOf(avatar).form() == NanoForm.WALL
				|| CloudRegistry.nanoStateOf(avatar).form() == NanoForm.BRIDGE
				|| CloudRegistry.nanoStateOf(avatar).form() == NanoForm.SAY
				|| CloudRegistry.nanoStateOf(avatar).form() == NanoForm.MOB
				|| CloudRegistry.nanoStateOf(avatar).blending())) {
			return 0.0F;
		}
		return original;
	}

	/** End of the player's turn: move the cloud on and queue it. */
	@Inject(method = SUBMIT, at = @At("TAIL"))
	private void nanotech$endPlayer(
		final LivingEntityRenderState state, final PoseStack poseStack, final SubmitNodeCollector collector,
		final CameraRenderState camera, final CallbackInfo ci
	) {
		if (!(state instanceof AvatarRenderState avatar)) {
			return;
		}
		final PlayerFrame frame = CloudRegistry.open(avatar.id);
		if (frame == null) {
			return;
		}
		frame.open = false;
		if (!frame.cloudMode) {
			frame.seen();
			return;
		}
		final CubeCloud cloud = frame.update();
		if (cloud != null) {
			final net.minecraft.world.level.block.state.BlockState block = frame.nano.block();
			final com.jaymospowers.client.power.nanite.look.MobLook.Drawn mob = ((FabricRenderState) avatar).getData(CloudRegistry.MOB);
			if (frame.nano.form() == NanoForm.MOB && mob != null && frame.nano.mob().isPresent() && cloud.settledAs(frame.nano.mob().get())
				&& !frame.dying) {
				// a finished mob copy: the real mob, nothing to give it away (it has its own shadow, and its own hurt flash)
				com.jaymospowers.client.power.nanite.look.MobLook.submit(mob, frame.rootPose, frame.crouchDrop, avatar.outlineColor, collector, camera);
			} else if (frame.nano.form() == NanoForm.BLOCK && cloud.settledAs(block) && !frame.invisible && !frame.dying) {
				// a finished block disguise: the real block, nothing to give it away
				int light = avatar.lightCoords;
				int outline = 0;
				for (int i = 0; i < frame.layers.size(); i++) {
					outline = outline != 0 ? outline : frame.layers.get(i).outlineColor;
				}
				com.jaymospowers.client.power.nanite.cloud.BlockDisguise.submit(frame, block, collector, light, outline);
			} else {
				CloudDraw.submit(frame, cloud, collector, camera);
			}
		}
	}
}
