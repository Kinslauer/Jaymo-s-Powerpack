package com.jaymospowers.client.gear.shield;

import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mojang.serialization.MapCodec;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.resources.model.sprite.SpriteGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The Pillared folk's bronze dished round shield (ported from Mythos &amp; Mortals, MIT: 10-cube round dish and grip),
 * painted with the bearer's realm sigil ({@link DataComponents#BASE_COLOR} and {@link DataComponents#BANNER_PATTERNS})
 * on its front face when present.
 */
public class BronzeRoundShieldRenderer implements SpecialModelRenderer<DataComponentMap> {
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/bronze_round_shield.png");

	private final SpriteGetter sprites;
	private final ShieldPart body;
	private final ShieldPart sigil;

	BronzeRoundShieldRenderer(SpriteGetter sprites) {
		this.sprites = sprites;
		this.body = new ShieldPart(buildBody().bakeRoot());
		this.sigil = new ShieldPart(buildSigil().bakeRoot());
	}

	public static void init() {
		SpecialModelRenderers.ID_MAPPER.put(JaymosPowers.id("bronze_round_shield"), Unbaked.MAP_CODEC);
	}

	@Override
	public @Nullable DataComponentMap extractArgument(ItemStack stack) {
		return stack.immutableComponents();
	}

	@Override
	public void submit(@Nullable DataComponentMap components, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay,
		boolean hasFoil, int outline) {
		BannerPatternLayers patterns = components == null ? BannerPatternLayers.EMPTY
			: components.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY);
		DyeColor base = components == null ? null : components.get(DataComponents.BASE_COLOR);
		boolean painted = !patterns.layers().isEmpty() || base != null;

		poseStack.pushPose();
		// Map entity ModelPart space (+Y down, 1/16 block) into Mythos' item-model space (0..16, +Y up, det +1)
		poseStack.translate(0.0F, 1.0F, 1.0F);
		poseStack.scale(1.0F, -1.0F, -1.0F);

		collector.submitModel(this.body, Unit.INSTANCE, poseStack,
			hasFoil ? RenderTypes.entitySolidGlint(TEXTURE) : RenderTypes.entitySolid(TEXTURE),
			light, overlay, -1, null, outline);

		if (painted) {
			poseStack.pushPose();
			// Centre on the 16x16 front face (x = 0, facing -X), nudged slightly proud to avoid z-fighting
			poseStack.translate(-0.015F, 0.5F, 0.5F);
			poseStack.rotateDegrees(Axis.YP, 90.0F);
			poseStack.scale(0.62F, 0.52F, 0.08F);
			BannerRenderer.submitPatterns(this.sprites, poseStack, collector, light, overlay, this.sigil, Unit.INSTANCE,
				false, Objects.requireNonNullElse(base, DyeColor.WHITE), patterns);
			poseStack.popPose();
		}

		poseStack.popPose();
	}

	@Override
	public void getExtents(Consumer<Vector3fc> output) {
		PoseStack pose = new PoseStack();
		pose.translate(0.0F, 1.0F, 1.0F);
		pose.scale(1.0F, -1.0F, -1.0F);
		this.body.root().getExtentsForGui(pose, output);
	}

	/** Mythos &amp; Mortals' 10-cube dished round shield (64x64 texture). */
	private static LayerDefinition buildBody() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("dish", CubeListBuilder.create()
			.texOffs(0, 0).addBox(0.0F, 0.0F, 0.0F, 1.0F, 16.0F, 16.0F)
			.texOffs(0, 57).addBox(1.0F, 7.5F, 5.0F, 6.0F, 1.0F, 6.0F)
			.texOffs(0, 32).addBox(0.0F, 16.0F, 2.0F, 1.0F, 1.0F, 12.0F)
			.texOffs(34, 0).addBox(0.0F, 17.0F, 4.0F, 1.0F, 1.0F, 8.0F)
			.texOffs(34, 18).addBox(0.0F, 2.0F, -1.0F, 1.0F, 12.0F, 1.0F)
			.texOffs(42, 18).addBox(0.0F, 4.0F, -2.0F, 1.0F, 8.0F, 1.0F)
			.texOffs(38, 18).addBox(0.0F, 2.0F, 16.0F, 1.0F, 12.0F, 1.0F)
			.texOffs(0, 45).addBox(0.0F, 4.0F, 17.0F, 1.0F, 8.0F, 1.0F)
			.texOffs(26, 32).addBox(0.0F, -1.0F, 2.0F, 1.0F, 1.0F, 12.0F)
			.texOffs(34, 9).addBox(0.0F, -2.0F, 4.0F, 1.0F, 1.0F, 8.0F),
			PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64);
	}

	/** Standard shield-pattern plate (12x22x1 at UV 0,0 on 64x64) so every vanilla and Kingdoms banner pattern maps cleanly. */
	private static LayerDefinition buildSigil() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();
		root.addOrReplaceChild("plate", CubeListBuilder.create()
			.texOffs(0, 0).addBox(-6.0F, -11.0F, -0.5F, 12.0F, 22.0F, 1.0F),
			PartPose.ZERO);
		return LayerDefinition.create(mesh, 64, 64);
	}

	private static final class ShieldPart extends Model<Unit> {
		ShieldPart(ModelPart root) {
			super(root, RenderTypes::entitySolid);
		}
	}

	public record Unbaked() implements SpecialModelRenderer.Unbaked<DataComponentMap> {
		public static final Unbaked INSTANCE = new Unbaked();
		public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(INSTANCE);

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}

		@Override
		public BronzeRoundShieldRenderer bake(SpecialModelRenderer.BakingContext context) {
			return new BronzeRoundShieldRenderer(context.sprites());
		}
	}
}
