package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import java.util.function.Consumer;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.equipment.ShieldModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/** The red iron shield in hand: the shield's own shape, drawn with its own texture (a red iron rim). No banner or trim. */
public class RedIronShieldRenderer implements SpecialModelRenderer<Unit> {
	static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/red_iron_shield.png");

	private final ShieldModel model;

	RedIronShieldRenderer(ShieldModel model) {
		this.model = model;
	}

	public static void init() {
		SpecialModelRenderers.ID_MAPPER.put(JaymosKingdoms.id("red_iron_shield"), Unbaked.MAP_CODEC);
	}

	@Override
	public @Nullable Unit extractArgument(ItemStack stack) {
		return Unit.INSTANCE;
	}

	@Override
	public void submit(@Nullable Unit argument, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, boolean hasFoil,
		int outline) {
		collector.submitModel(model, Unit.INSTANCE, poseStack, hasFoil ? RenderTypes.entitySolidGlint(TEXTURE) : RenderTypes.entitySolid(TEXTURE),
			light, overlay, -1, null, outline);
	}

	@Override
	public void getExtents(Consumer<Vector3fc> output) {
		model.root().getExtentsForGui(new PoseStack(), output);
	}

	public record Unbaked() implements SpecialModelRenderer.Unbaked<Unit> {
		public static final Unbaked INSTANCE = new Unbaked();
		public static final MapCodec<Unbaked> MAP_CODEC = MapCodec.unit(INSTANCE);

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}

		@Override
		public RedIronShieldRenderer bake(SpecialModelRenderer.BakingContext context) {
			return new RedIronShieldRenderer(new ShieldModel(context.entityModelSet().bakeLayer(ModelLayers.SHIELD)));
		}
	}
}
