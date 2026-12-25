package com.jaymospowers.client.power.nanite.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.cloud.PlayerFrame;
import com.jaymospowers.client.power.nanite.voxel.VoxelLevels;
import com.jaymospowers.client.power.nanite.voxel.VoxelRenderer;
import com.jaymospowers.client.power.nanite.look.BodyGlow;
import com.jaymospowers.client.power.nanite.look.TileTextures;
import com.jaymospowers.client.power.nanite.look.ClimbLook;
import com.jaymospowers.client.power.nanite.look.ToolLook;
import com.jaymospowers.client.power.nanite.look.SuitLook;
import com.jaymospowers.client.power.nanite.cloud.CloudDraw;
import com.jaymospowers.client.power.nanite.voxel.SuitRenderer;
import net.minecraft.world.entity.HumanoidArm;
import com.jaymospowers.client.power.nanite.voxel.VoxelSubmit;
import net.minecraft.util.Mth;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoFeatures;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.UvMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Your own arm in first person (as cubes, gone while in a form), and what other players see of your form. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {
	/** A superhero landing: the whole body sinks as it drops onto one knee. */
	@com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getRenderOffset(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)Lnet/minecraft/world/phys/Vec3;",
		at = @org.spongepowered.asm.mixin.injection.At("RETURN"))
	private net.minecraft.world.phys.Vec3 nanotech$landingSink(final net.minecraft.world.phys.Vec3 original, final AvatarRenderState state) {
		final com.jaymospowers.client.power.nanite.look.LandingLook.Pose landing = ((FabricRenderState) state).getData(CloudRegistry.LANDING);
		// (and your own body pouring up a step catches up with you over a moment, like the view does)
		final Float flow = ((FabricRenderState) state).getData(CloudRegistry.FLOW);
		final double rise = flow != null ? flow * FLOW_BODY : 0.0;
		return landing != null && landing.any() ? original.add(0.0, -com.jaymospowers.client.power.nanite.look.LandingLook.sink(landing) * state.scale + rise, 0.0)
			: rise != 0.0 ? original.add(0.0, rise, 0.0) : original;
	}

	/** Hanging from the grapple arm's strand: the whole body leans along it, from its hands (see GrappleLook.lean). */
	@Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V", at = @At("HEAD"))
	private void nanotech$hangFromStrand(final AvatarRenderState state, final PoseStack poseStack, final float bodyRot, final float scale, final CallbackInfo ci) {
		final org.joml.Vector3f lean = ((FabricRenderState) state).getData(CloudRegistry.LEAN);
		if (lean != null) {
			poseStack.translate(0.0F, (float) com.jaymospowers.power.nanite.form.GrappleRules.HANDS, 0.0F);
			poseStack.rotate(com.jaymospowers.client.power.nanite.look.GrappleLook.turn(lean));
			poseStack.translate(0.0F, (float) -com.jaymospowers.power.nanite.form.GrappleRules.HANDS, 0.0F);
		}
	}

	/** How much of the view's catching up on a step the body does too (all of it would sink its feet into the ledge). */
	@org.spongepowered.asm.mixin.Unique
	private static final double FLOW_BODY = 0.0;

	@WrapOperation(
		method = "renderHand",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/SubmitNodeCollector;submitModelPart(Lnet/minecraft/client/model/geom/ModelPart;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/rendertype/RenderType;IILnet/minecraft/client/renderer/texture/UvMapping;)V"
		)
	)
	private void nanotech$cubeArm(
		final SubmitNodeCollector collector,
		final ModelPart arm,
		final PoseStack poseStack,
		final RenderType renderType,
		final int light,
		final int overlay,
		final @Nullable UvMapping uvMapping,
		final Operation<Void> original,
		@Local(argsOnly = true) final Identifier skinTexture
	) {
		if (!NanoSettings.enabled || !NanoSettings.cubeHands) {
			original.call(collector, arm, poseStack, renderType, light, overlay, uvMapping);
			return;
		}
		final Player player = Minecraft.getInstance().player;
		if (player == null || !NanoLook.drawsCubes(player)) {
			original.call(collector, arm, poseStack, renderType, light, overlay, uvMapping);
			return;
		}
		// the nano-tool hand: your main arm's forearm becomes the tool you're using
		final ToolLook.Pose toolPose = ToolLook.update(player, Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		final com.jaymospowers.power.nanite.form.NanoForm form = NanoAttachments.get(player).form();
		if (!form.bodyShaped() && !(toolPose.any() && com.jaymospowers.power.nanite.form.NanoTools.handsFree(form))) {
			// you're a block, boat or glider right now: no arm to show (climbing, squeezed or as a mob copy, the arm
			// still shows while it's a tool, so you can see what you're digging with)
			return;
		}
		final com.jaymospowers.client.power.nanite.look.GrappleLook.Pose grapple = com.jaymospowers.client.power.nanite.look.GrappleLook.update(player,
			Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (grapple.any() && arm == ((AvatarRenderer<?>) (Object) this).getModel().getArm(grapple.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT)) {
			return; // that arm is out as the grapple's strand (drawn out in the world, see GrappleStrand)
		}
		final com.jaymospowers.client.power.nanite.look.GrabLook.Pose grab = com.jaymospowers.client.power.nanite.look.GrabLook.update(player,
			Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		if (grab.any() && arm == ((AvatarRenderer<?>) (Object) this).getModel().getArm(grab.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT)) {
			return; // that arm is out grabbing a drop (drawn out in the world, see GrabStrand)
		}
		// standing as yourself with nothing at work, the change long over: your real arm, in your real sleeve
		final float energy = NanoLook.energy(player);
		if (NanoLook.atRest(player, NanoAttachments.get(player), toolPose, grapple, grab,
				com.jaymospowers.client.power.nanite.look.KineticLook.of(player), SuitLook.update(player).any(), false)
			&& com.jaymospowers.client.power.nanite.cloud.FormClock.secondsSinceChange(player.getId()) > NanoLook.SETTLE
			&& com.jaymospowers.client.power.nanite.cloud.FormClock.secondsSinceLookChange(player.getId()) > 3.0F
			&& !BodyGlow.slipping(energy, player.tickCount, player.getId())) {
			original.call(collector, arm, poseStack, renderType, light, overlay, uvMapping);
			return;
		}
		// a wild host's suit (Andy's nanite mob pick f6): your arm in it, once it has poured that far
		final boolean wild = com.jaymospowers.power.nanite.wild.WildNanites.wild(player);
		if (wild && com.jaymospowers.client.power.nanite.look.WildSuitLook.firstPersonArm(player, arm,
			arm == ((AvatarRenderer<?>) (Object) this).getModel().rightArm || arm == ((AvatarRenderer<?>) (Object) this).getModel().rightSleeve,
			poseStack, collector, light)) {
			return;
		}
		final float time = VoxelSubmit.clockTicks();
		final TileTextures.Tiles tiles = TileTextures.of(skinTexture);
		final float halfU = tiles != null ? tiles.halfU() : 0.0F;
		final float halfV = tiles != null ? tiles.halfV() : 0.0F;
		final ModelPart mainArm = ((AvatarRenderer<?>) (Object) this).getModel().getArm(toolPose.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
		final VoxelRenderer.Tool tool = toolPose.any() && arm == mainArm ? new VoxelRenderer.Tool(arm, toolPose, true, true) : null;
		// suited up: your arm's cubes are plates too
		// (never the Rig plates on a wild host)
		final SuitRenderer.Frame suit = SuitRenderer.arm(((AvatarRenderer<?>) (Object) this).getModel(), wild ? SuitLook.Pose.OFF : SuitLook.update(player), skinTexture);
		// your decoy is out: your arm is see-through too (half its cubes away, and no dark inside)
		final float splitOff = com.jaymospowers.power.nanite.form.DecoyRules.out(player) ? 0.5F : 0.0F;
		// (chilled: frosty blue; in a lava shell: glowing hot)
		final float frost = com.jaymospowers.client.power.nanite.look.ChillLook.frost(NanoAttachments.get(player));
		final float heat = com.jaymospowers.client.power.nanite.look.LavaShellLook.heat(player.getId());
		final int armColor = com.jaymospowers.client.power.nanite.look.LavaShellLook.hot(com.jaymospowers.client.power.nanite.look.ChillLook.frosted(-1, frost), heat);
		final int armOverlay = com.jaymospowers.client.power.nanite.look.ChillLook.frostOverlay(overlay, frost);
		final int armLight = com.jaymospowers.client.power.nanite.look.LavaShellLook.light(light, heat);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(tiles != null ? tiles.id() : skinTexture), (pose, buffer) -> {
			final PoseStack armPose = new PoseStack();
			armPose.last().set(pose);
			SuitRenderer.begin(suit, pose);
			VoxelRenderer.splitOff = splitOff;
			try {
				VoxelRenderer.renderPart(arm, armPose, buffer, armLight, armOverlay, armColor, time, 1.0F, halfU, halfV, new VoxelLevels.Detail(skinTexture, 0, 1.0F), tool, 0);
			} finally {
				VoxelRenderer.splitOff = 0.0F;
			}
			SuitRenderer.end();
		});
		if (suit != null) {
			final TileTextures.Tiles plain = TileTextures.white(suit.style());
			collector.submitCustomGeometry(poseStack, RenderTypes.entityCutout(plain != null ? plain.id() : CloudDraw.WHITE), (pose, buffer) -> {
				final PoseStack armPose = new PoseStack();
				armPose.last().set(pose);
				SuitRenderer.renderPlatesPart(arm, armPose, buffer, light, overlay, suit, new VoxelLevels.Detail(skinTexture, 0, 1.0F), plain != null);
			});
			if (NanoSettings.glow) {
				collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
					final PoseStack armPose = new PoseStack();
					armPose.last().set(pose);
					SuitRenderer.renderGlowPart(arm, armPose, buffer, suit, new VoxelLevels.Detail(skinTexture, 0, 1.0F), time);
				});
			}
		}
		final net.minecraft.client.player.LocalPlayer self = Minecraft.getInstance().player;
		final BodyGlow glow = (self != null && NanoAttachments.get(self).suited()
			? BodyGlow.steady(time / 20.0F).withTint(com.jaymospowers.power.nanite.form.SuitColors.lightPaint(com.jaymospowers.power.nanite.form.SuitColors.of(self),
				com.jaymospowers.power.nanite.form.Looks.style(com.jaymospowers.power.nanite.form.Looks.of(self))))
			: BodyGlow.steady(time / 20.0F)).withEnergy(BodyGlow.energyLight(energy, time / 20.0F, player.getId())).molten(heat);
		if (glow.any()) {
			collector.submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final PoseStack armPose = new PoseStack();
				armPose.last().set(pose);
				VoxelRenderer.splitOff = splitOff;
				try {
					VoxelRenderer.glowPart(arm, armPose, buffer, glow, time, 1.0F, true, new VoxelLevels.Detail(skinTexture, 0, 1.0F), tool, false);
				} finally {
					VoxelRenderer.splitOff = 0.0F;
				}
			});
		}
	}

	/**
	 * While the game gathers what to draw for a player, copy their form onto the render state.
	 * A block disguise also loses its name tag, which would give it away (the shadow goes in LivingEntityRendererMixin).
	 */
	@Inject(
		method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
		at = @At("TAIL")
	)
	private void nanotech$copyForm(final Avatar entity, final AvatarRenderState state, final float partialTicks, final CallbackInfo ci) {
		// Hits: the hurt flash, and which way the hit came from (worked out from where the damage came from).
		float dirX = 0.0F;
		float dirZ = 0.0F;
		boolean hasDir = false;
		if (entity.hurtTime > 0) {
			final DamageSource source = entity.getLastDamageSource();
			final Vec3 from = source != null ? source.getSourcePosition() : null;
			if (from != null) {
				dirX = (float) (from.x - entity.getX());
				dirZ = (float) (from.z - entity.getZ());
				final float length = (float) Math.sqrt(dirX * dirX + dirZ * dirZ);
				if (length > 1.0E-3F) {
					dirX /= length;
					dirZ /= length;
					hasDir = true;
				}
			}
		}
		((FabricRenderState) state).setData(CloudRegistry.HIT, new PlayerFrame.Hit(entity.hurtTime, dirX, dirZ, hasDir));
		// a decoy (a mannequin wearing someone's skin) is drawn as nanite cubes, filling in from half its cubes as it sets off
		final int decoyOf = com.jaymospowers.power.nanite.form.NanoAttachments.decoyOf(entity);
		((FabricRenderState) state).setData(CloudRegistry.CUBES, entity instanceof Player p ? NanoLook.drawsCubes(p) : decoyOf != 0 || NanoSettings.cubeMannequins);

		if (!(entity instanceof Player player)) {
			if (decoyOf != 0 && Minecraft.getInstance().options.getCameraType().isFirstPerson()
				&& Minecraft.getInstance().gameRenderer.mainCamera().position().distanceToSqr(state.x, state.y + 1.5, state.z) < 1.4 * 1.4) {
				// a decoy setting off from you: not drawn around your eyes (not even faintly, like an invisible teammate)
				state.isInvisible = true;
				state.isInvisibleToPlayer = true;
				state.shadowRadius = 0.0F;
				state.nameTag = null;
			}
			((FabricRenderState) state).setData(CloudRegistry.DECOY, decoyOf != 0
				? new com.jaymospowers.client.power.nanite.cloud.PlayerFrame.DecoyLook(false, true, Math.max(0.0F, (entity.tickCount + partialTicks - 4.0F) / 20.0F))
				: com.jaymospowers.client.power.nanite.cloud.PlayerFrame.DecoyLook.NONE);
			// a decoy is a copy of you: once it has filled in, it's drawn as the real thing (the Mad Tinkerer's, made by Tock
			// with no player's skin to fill in as, stays cubes)
			((FabricRenderState) state).setData(CloudRegistry.AT_REST, decoyOf > 0);
			((FabricRenderState) state).setData(CloudRegistry.ENERGY, 1.0F);
			return;
		}
		// a suit piece just called on: the body's reaction (SuitCallPose)
		com.jaymospowers.client.power.nanite.look.SuitCallPose.extract(player, state, partialTicks);
		// your decoy is out: see-through (and your name goes with it, over its head)
		final boolean thin = com.jaymospowers.power.nanite.form.DecoyRules.out(player);
		((FabricRenderState) state).setData(CloudRegistry.DECOY, thin ? com.jaymospowers.client.power.nanite.cloud.PlayerFrame.DecoyLook.THIN
			: com.jaymospowers.client.power.nanite.cloud.PlayerFrame.DecoyLook.NONE);
		final NanoState nano = NanoAttachments.get(player);
		((FabricRenderState) state).setData(CloudRegistry.NANO, nano);
		final ToolLook.Pose tool = ToolLook.update(player, partialTicks);
		((FabricRenderState) state).setData(CloudRegistry.TOOL, tool);
		// what's inside you shows on your body, and a thing still printing in a hand isn't drawn there until it's done
		((FabricRenderState) state).setData(CloudRegistry.INSIDE, com.jaymospowers.client.power.nanite.look.InsideOnBody.of(player, tool));
		if (com.jaymospowers.client.power.nanite.look.TakeLook.hidesHeld(player, false)) {
			(player.getMainArm() == HumanoidArm.RIGHT ? state.rightHandItemState : state.leftHandItemState).clear();
		}
		if (com.jaymospowers.client.power.nanite.look.TakeLook.hidesHeld(player, true)) {
			(player.getMainArm() == HumanoidArm.RIGHT ? state.leftHandItemState : state.rightHandItemState).clear();
		}
		final SuitLook.Pose suitPose = SuitLook.update(player);
		// a copied skin: the change runs down the body when it happens
		final com.jaymospowers.client.power.nanite.look.MimicLook.Sweep sweep =
			com.jaymospowers.client.power.nanite.look.MimicLook.update(player, state.skin.body().texturePath(), partialTicks);
		((FabricRenderState) state).setData(CloudRegistry.MIMIC, sweep);
		// wild nanites wear their own suit, glossy black and veined, never the Rig plates (Andy's nanite mob pick f6, WildSuitLook)
		final boolean wild = com.jaymospowers.power.nanite.wild.WildNanites.wild(player);
		((FabricRenderState) state).setData(com.jaymospowers.client.power.nanite.look.WildSuitLook.KEY,
			wild ? com.jaymospowers.client.power.nanite.look.WildSuitLook.of(player) : null);
		final com.jaymospowers.power.nanite.wild.WildStrain strain = com.jaymospowers.power.nanite.wild.WildNanites.strain(player);
		((FabricRenderState) state).setData(CloudRegistry.WILD, strain != null ? strain.color : null);
		((FabricRenderState) state).setData(CloudRegistry.WILD_ENTRY, strain != null ? com.jaymospowers.power.nanite.wild.WildNanites.entry(player) : null);
		((FabricRenderState) state).setData(CloudRegistry.SUIT, wild ? SuitLook.Pose.OFF : suitPose);
		// suited up: a nanite piece in every armor slot left empty (also with the cube look off, as plain armor)
		((FabricRenderState) state).setData(CloudRegistry.NANITE_ARMOR,
			!wild && (suitPose.any() || nano.suited()) ? SuitLook.armor(player, suitPose) : 0);
		// the pieces with suit enchantments on them shimmer, the way enchanted armor glints
		int glint = 0;
		if (!wild && (suitPose.any() || nano.suited())) {
			for (net.minecraft.core.Holder<net.minecraft.world.item.enchantment.Enchantment> enchantment
				: com.jaymospowers.power.nanite.form.SuitEnchants.active(player, com.jaymospowers.power.nanite.form.SuitEnchants.Part.ARMOR).keySet()) {
				glint |= com.jaymospowers.power.nanite.form.SuitEnchants.pieces(enchantment);
			}
			glint &= SuitLook.armor(player, suitPose);
		}
		((FabricRenderState) state).setData(CloudRegistry.SUIT_GLINT, glint);
		((FabricRenderState) state).setData(CloudRegistry.SUIT_FLASH, com.jaymospowers.client.power.nanite.look.SoakLook.flash(player, partialTicks));
		((FabricRenderState) state).setData(CloudRegistry.SUIT_HEAT, Math.max(com.jaymospowers.power.nanite.server.SuitSeal.reentryGlow(player),
			com.jaymospowers.client.power.nanite.look.LavaShellLook.heat(player.getId())));
		((FabricRenderState) state).setData(CloudRegistry.SUIT_COLORS, com.jaymospowers.power.nanite.form.SuitColors.of(player));
		((FabricRenderState) state).setData(CloudRegistry.LOOKS, com.jaymospowers.power.nanite.form.Looks.of(player));
		// the suit's cape (it takes the place of a cape of the game's own) and its floating companion
		final com.jaymospowers.client.power.nanite.look.NaniteCape.Drawn cape = com.jaymospowers.client.power.nanite.look.NaniteCape.of(player);
		((FabricRenderState) state).setData(CloudRegistry.CAPE, cape);
		if (cape != null) {
			state.showCape = false;
		}
		((FabricRenderState) state).setData(CloudRegistry.COMPANION, com.jaymospowers.client.power.nanite.look.NaniteCompanion.of(player));
		// on thrusters: lean into the flight (the game's own flying tilt, only as far as the lean has got), legs still
		final com.jaymospowers.client.power.nanite.look.ThrustLook.Pose thrust = com.jaymospowers.client.power.nanite.look.ThrustLook.update(player, partialTicks);
		((FabricRenderState) state).setData(CloudRegistry.THRUST, thrust);
		if (thrust.posed()) {
			state.isFallFlying = true;
			state.fallFlyingTimeInTicks = 10.0F * (float) Math.sqrt(thrust.tilt());
			state.shouldApplyFlyingYRot = false;
			state.walkAnimationSpeed = 0.0F;
			state.isCrouching = false;
		}
		// the grapple arm: reaching out to the spot it grabbed
		final com.jaymospowers.client.power.nanite.look.GrappleLook.Pose grapplePose = com.jaymospowers.client.power.nanite.look.GrappleLook.update(player, partialTicks);
		((FabricRenderState) state).setData(CloudRegistry.GRAPPLE, grapplePose);
		((FabricRenderState) state).setData(CloudRegistry.LEAN, com.jaymospowers.client.power.nanite.look.GrappleLook.lean(player, partialTicks));
		// a barrage: both arms pounding out ahead
		((FabricRenderState) state).setData(CloudRegistry.BARRAGE, com.jaymospowers.power.nanite.form.PunchRules.barraging(player)
			? (float) (player.level().getGameTime() % 24000L) + partialTicks : null);
		// the nano tool's other hand: darting out for what a dug block dropped
		final com.jaymospowers.client.power.nanite.look.GrabLook.Pose grab = com.jaymospowers.client.power.nanite.look.GrabLook.update(player, partialTicks);
		// (only a body with arms reaches out: anything else has the drop fly to it, see GrabStrand)
		((FabricRenderState) state).setData(CloudRegistry.GRAB, grab.on() && NanoAttachments.get(player).form().bodyShaped()
			? com.jaymospowers.client.power.nanite.look.GrabLook.withHand(grab, player) : null);
		// a superhero landing: down on one knee for a moment (walking off cuts it short)
		((FabricRenderState) state).setData(CloudRegistry.LANDING,
			com.jaymospowers.client.power.nanite.look.LandingLook.of(player.getId(), state.walkAnimationSpeed > 0.2F));
		// meeting the world: a step the body pours over, the gaps of bars or a fence it streams through
		((FabricRenderState) state).setData(CloudRegistry.STEP, com.jaymospowers.client.power.nanite.world.FlowEvents.step(player.getId(), player.level().getGameTime()));
		((FabricRenderState) state).setData(CloudRegistry.GAPS, com.jaymospowers.client.power.nanite.world.FlowEvents.gaps(player.getId()));
		final float flow = com.jaymospowers.client.power.nanite.look.FlowLook.offset(player, partialTicks);
		((FabricRenderState) state).setData(CloudRegistry.FLOW, flow != 0.0F ? flow : null);
		// kinetic charge: the light turns violet as it fills, and flashes as it's let out
		final com.jaymospowers.client.power.nanite.look.KineticLook.Charge kinetic = com.jaymospowers.client.power.nanite.look.KineticLook.of(player);
		((FabricRenderState) state).setData(CloudRegistry.KINETIC, kinetic);
		// standing as yourself with nothing at work: your real skin (see PlayerFrame.realSkin); the energy left shows in the light
		((FabricRenderState) state).setData(CloudRegistry.AT_REST, com.jaymospowers.client.power.nanite.NanoLook.atRest(player, nano, tool, grapplePose, grab, kinetic,
			suitPose.any(), sweep != null));
		((FabricRenderState) state).setData(CloudRegistry.ENERGY, com.jaymospowers.client.power.nanite.NanoLook.energy(player));
		// a nano tool is held up a little, the way the game holds any tool
		if (tool.toolness() >= 0.5F) {
			if (tool.left() && state.leftArmPose == HumanoidModel.ArmPose.EMPTY) {
				state.leftArmPose = HumanoidModel.ArmPose.ITEM;
			} else if (!tool.left() && state.rightArmPose == HumanoidModel.ArmPose.EMPTY) {
				state.rightArmPose = HumanoidModel.ArmPose.ITEM;
			}
		}

		// (up on the nanites' six legs the body doesn't turn to the wall: the legs root round you, so you look about freely)
		((FabricRenderState) state).setData(CloudRegistry.CLIMB, ClimbLook.Pose.NONE);
		// the legs form (Andy's legs picks l2, l3): nanite legs, no leggings or boots shown (still worn and protecting)
		final int legs = com.jaymospowers.client.power.nanite.look.NaniteLegs.of(player);
		((FabricRenderState) state).setData(CloudRegistry.LEGS, legs);
		if (legs != 0) {
			state.legsEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			state.feetEquipment = net.minecraft.world.item.ItemStack.EMPTY;
		}
		// a mob copy: the mob to draw in your place (once the change is done)
		((FabricRenderState) state).setData(CloudRegistry.MOB, nano.form() == NanoForm.MOB ? com.jaymospowers.client.power.nanite.look.MobLook.extract(player, partialTicks) : null);
		if (nano.form() == NanoForm.MOB && nano.feature(NanoFeatures.COPY_NAME)) {
			// like the mob: no name over its head, or (a named mob) its name, shown when someone looks right at it
			final boolean lookedAt = Minecraft.getInstance().crosshairPickEntity == player;
			state.nameTag = lookedAt ? nano.mob().flatMap(com.jaymospowers.power.nanite.form.MobCopy::name).orElse(null) : null;
			state.scoreText = null;
		} else if (nano.form() == NanoForm.BLOCK || nano.form() == NanoForm.SWARM || nano.form() == NanoForm.WALL || nano.form() == NanoForm.BRIDGE
			|| nano.blending()) {
			state.nameTag = null;
			state.scoreText = null;
		} else if (nano.mimic().isPresent() && nano.feature(NanoFeatures.COPY_NAME) && state.nameTag != null) {
			// copying someone: their name over your head too (someone with no name, like most mannequins, shows none)
			// (the name they go by in play, as everyone sees it over their head, not their account's: Andy's nanite pick G3)
			final net.minecraft.world.item.component.ResolvableProfile copied = nano.mimic().get();
			final net.minecraft.world.entity.player.Player them = copied.partialProfile().id() == null ? null
				: player.level().getPlayerByUUID(copied.partialProfile().id());
			state.nameTag = them != null ? them.getDisplayName() : copied.name().map(name -> (Component) Component.literal(name)).orElse(null);
			state.scoreText = null;
		}
		if (thin) {
			state.nameTag = null;
			state.scoreText = null;
		}
	}
}
