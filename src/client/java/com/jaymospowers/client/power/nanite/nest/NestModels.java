package com.jaymospowers.client.power.nanite.nest;

import com.jaymospowers.power.nanite.NaniteBody;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.Identifier;

/**
 * A nanite nest's creatures as blocky models, the game's own way: boxes on a pixel texture (Nanotech Body's, whose
 * tools/v124/mobs.py made them together with their textures, recoloured to amethyst here).
 */
@SuppressWarnings("unused")
public final class NestModels {
	private NestModels() {
	}

	public static final ModelLayerLocation TUMBLER = layer("tumbler");
	public static final ModelLayerLocation GLIMMER = layer("glimmer");
	public static final ModelLayerLocation SHARDLING = layer("shardling");
	public static final ModelLayerLocation SENTRY = layer("sentry");
	public static final ModelLayerLocation LURKER = layer("lurker");
	/** A Storm Sentry's crackling aura: the Sentry's boxes, a little bigger (by hand, not by mobs.py). */
	public static final ModelLayerLocation SENTRY_STORM = layer("sentry_storm");

	private static ModelLayerLocation layer(final String name) {
		return new ModelLayerLocation(Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name), "main");
	}

	public static void init() {
		ModelLayerRegistry.registerModelLayer(TUMBLER, NestModels::tumbler);
		ModelLayerRegistry.registerModelLayer(GLIMMER, NestModels::glimmer);
		ModelLayerRegistry.registerModelLayer(SHARDLING, NestModels::shardling);
		ModelLayerRegistry.registerModelLayer(SENTRY, NestModels::sentry);
		ModelLayerRegistry.registerModelLayer(LURKER, NestModels::lurker);
		ModelLayerRegistry.registerModelLayer(SENTRY_STORM, NestModels::sentryStorm);
	}

	/** A texture of theirs. */
	public static Identifier texture(final String name) {
		return Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "textures/entity/nanite/nest/" + name + ".png");
	}

	/** tumbler: its boxes (made with its texture by tools/v124/mobs.py). */
	public static LayerDefinition tumbler() {
		final MeshDefinition mesh = new MeshDefinition();
		final PartDefinition root = mesh.getRoot();
		final PartDefinition frame = root.addOrReplaceChild("frame", CubeListBuilder.create().texOffs(0, 0).addBox(-6.0F, -6.0F, -6.0F, 12.0F, 12.0F, 12.0F), PartPose.offset(0.0F, 18.0F, 0.0F));
		final PartDefinition core = root.addOrReplaceChild("core", CubeListBuilder.create().texOffs(0, 24).addBox(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F), PartPose.offset(0.0F, 18.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 48);
	}

	/** glimmer: its boxes (made with its texture by tools/v124/mobs.py). */
	public static LayerDefinition glimmer() {
		final MeshDefinition mesh = new MeshDefinition();
		final PartDefinition root = mesh.getRoot();
		final PartDefinition body = root.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -1.5F, -1.5F, 3.0F, 3.0F, 3.0F), PartPose.offset(0.0F, 21.5F, 0.0F));
		final PartDefinition wing_left = body.addOrReplaceChild("wing_left", CubeListBuilder.create().texOffs(0, 8).addBox(0.0F, 0.0F, -1.0F, 3.0F, 0.0F, 2.0F), PartPose.offset(0.5F, -1.5F, 0.0F));
		final PartDefinition wing_right = body.addOrReplaceChild("wing_right", CubeListBuilder.create().texOffs(12, 8).addBox(-3.0F, 0.0F, -1.0F, 3.0F, 0.0F, 2.0F), PartPose.offset(-0.5F, -1.5F, 0.0F));
		final PartDefinition motes = root.addOrReplaceChild("motes", CubeListBuilder.create().texOffs(16, 0).addBox(2.5F, -0.5F, -0.5F, 1.0F, 1.0F, 1.0F).texOffs(16, 4).addBox(-3.5F, 0.5F, -0.5F, 1.0F, 1.0F, 1.0F), PartPose.offset(0.0F, 21.5F, 0.0F));
		return LayerDefinition.create(mesh, 32, 16);
	}

	/** shardling: its boxes (made with its texture by tools/v124/mobs.py). */
	public static LayerDefinition shardling() {
		final MeshDefinition mesh = new MeshDefinition();
		final PartDefinition root = mesh.getRoot();
		final PartDefinition core = root.addOrReplaceChild("core", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -3.0F, -3.0F, 6.0F, 6.0F, 6.0F), PartPose.offset(0.0F, 17.6F, 0.0F));
		final PartDefinition shard0 = core.addOrReplaceChild("shard0", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard1 = core.addOrReplaceChild("shard1", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard2 = core.addOrReplaceChild("shard2", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard3 = core.addOrReplaceChild("shard3", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard4 = core.addOrReplaceChild("shard4", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard5 = core.addOrReplaceChild("shard5", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard6 = core.addOrReplaceChild("shard6", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition shard7 = core.addOrReplaceChild("shard7", CubeListBuilder.create().texOffs(0, 12).addBox(-1.0F, -1.0F, -10.0F, 2.0F, 2.0F, 7.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 32);
	}

	/** sentry: its boxes (made with its texture by tools/v124/mobs.py). */
	public static LayerDefinition sentry() {
		final MeshDefinition mesh = new MeshDefinition();
		final PartDefinition root = mesh.getRoot();
		final PartDefinition column = root.addOrReplaceChild("column", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -7.0F, -3.0F, 6.0F, 14.0F, 6.0F), PartPose.offset(0.0F, 15.2F, 0.0F));
		final PartDefinition plate0 = root.addOrReplaceChild("plate0", CubeListBuilder.create().texOffs(0, 20).addBox(-6.0F, -1.5F, -6.0F, 12.0F, 3.0F, 12.0F), PartPose.offset(0.0F, 10.7F, 0.0F));
		final PartDefinition plate1 = root.addOrReplaceChild("plate1", CubeListBuilder.create().texOffs(0, 20).addBox(-6.0F, -1.5F, -6.0F, 12.0F, 3.0F, 12.0F), PartPose.offset(0.0F, 15.2F, 0.0F));
		final PartDefinition plate2 = root.addOrReplaceChild("plate2", CubeListBuilder.create().texOffs(0, 20).addBox(-6.0F, -1.5F, -6.0F, 12.0F, 3.0F, 12.0F), PartPose.offset(0.0F, 19.7F, 0.0F));
		final PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, 15.2F, 0.0F));
		final PartDefinition lens = head.addOrReplaceChild("lens", CubeListBuilder.create().texOffs(0, 36).addBox(-2.0F, -2.0F, -6.0F, 4.0F, 4.0F, 3.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	/** sentry_storm: the Sentry's boxes puffed out by 1 for its storm aura (by hand). */
	public static LayerDefinition sentryStorm() {
		final MeshDefinition mesh = new MeshDefinition();
		final net.minecraft.client.model.geom.builders.CubeDeformation puff = new net.minecraft.client.model.geom.builders.CubeDeformation(1.0F);
		final PartDefinition root = mesh.getRoot();
		final PartDefinition column = root.addOrReplaceChild("column", CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -7.0F, -3.0F, 6.0F, 14.0F, 6.0F, puff), PartPose.offset(0.0F, 15.2F, 0.0F));
		final PartDefinition plate0 = root.addOrReplaceChild("plate0", CubeListBuilder.create().texOffs(0, 20).addBox(-6.0F, -1.5F, -6.0F, 12.0F, 3.0F, 12.0F, puff), PartPose.offset(0.0F, 10.7F, 0.0F));
		final PartDefinition plate1 = root.addOrReplaceChild("plate1", CubeListBuilder.create().texOffs(0, 20).addBox(-6.0F, -1.5F, -6.0F, 12.0F, 3.0F, 12.0F, puff), PartPose.offset(0.0F, 15.2F, 0.0F));
		final PartDefinition plate2 = root.addOrReplaceChild("plate2", CubeListBuilder.create().texOffs(0, 20).addBox(-6.0F, -1.5F, -6.0F, 12.0F, 3.0F, 12.0F, puff), PartPose.offset(0.0F, 19.7F, 0.0F));
		final PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.offset(0.0F, 15.2F, 0.0F));
		final PartDefinition lens = head.addOrReplaceChild("lens", CubeListBuilder.create().texOffs(0, 36).addBox(-2.0F, -2.0F, -6.0F, 4.0F, 4.0F, 3.0F, puff), PartPose.offset(0.0F, 0.0F, 0.0F));
		return LayerDefinition.create(mesh, 64, 64);
	}

	/** lurker: its boxes (made with its texture by tools/v124/mobs.py). */
	public static LayerDefinition lurker() {
		final MeshDefinition mesh = new MeshDefinition();
		final PartDefinition root = mesh.getRoot();
		final PartDefinition base = root.addOrReplaceChild("base", CubeListBuilder.create().texOffs(0, 0).addBox(-8.0F, -8.0F, -8.0F, 16.0F, 8.0F, 16.0F), PartPose.offset(0.0F, 24.0F, 0.0F));
		final PartDefinition lid = base.addOrReplaceChild("lid", CubeListBuilder.create().texOffs(0, 24).addBox(-8.0F, -8.0F, -16.0F, 16.0F, 8.0F, 16.0F), PartPose.offset(0.0F, -8.0F, 8.0F));
		final PartDefinition teeth_top = lid.addOrReplaceChild("teeth_top", CubeListBuilder.create().texOffs(0, 48).addBox(-7.0F, 0.0F, -15.5F, 14.0F, 2.0F, 1.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition teeth_bottom = base.addOrReplaceChild("teeth_bottom", CubeListBuilder.create().texOffs(0, 48).addBox(-7.0F, -10.0F, -7.5F, 14.0F, 2.0F, 1.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition eyes = base.addOrReplaceChild("eyes", CubeListBuilder.create().texOffs(30, 48).addBox(-5.0F, -11.0F, 4.0F, 10.0F, 2.0F, 1.0F), PartPose.offset(0.0F, 0.0F, 0.0F));
		final PartDefinition leg_front_right = root.addOrReplaceChild("leg_front_right", CubeListBuilder.create().texOffs(52, 48).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F), PartPose.offset(-5.5F, 18.0F, -5.5F));
		final PartDefinition leg_front_left = root.addOrReplaceChild("leg_front_left", CubeListBuilder.create().texOffs(52, 48).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F), PartPose.offset(5.5F, 18.0F, -5.5F));
		final PartDefinition leg_back_right = root.addOrReplaceChild("leg_back_right", CubeListBuilder.create().texOffs(52, 48).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F), PartPose.offset(-5.5F, 18.0F, 5.5F));
		final PartDefinition leg_back_left = root.addOrReplaceChild("leg_back_left", CubeListBuilder.create().texOffs(52, 48).addBox(-1.5F, 0.0F, -1.5F, 3.0F, 6.0F, 3.0F), PartPose.offset(5.5F, 18.0F, 5.5F));
		return LayerDefinition.create(mesh, 64, 64);
	}
}
