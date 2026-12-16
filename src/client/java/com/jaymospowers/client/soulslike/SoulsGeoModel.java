package com.jaymospowers.client.soulslike;

import com.geckolib.animatable.GeoAnimatable;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.state.AnimationTest;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoObjectRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.JaymosPowers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.item.ItemModel;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemModels;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.ModelRenderProperties;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvedModel;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ItemOwner;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4fc;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Item model type {@code jaymospowers:souls_geo}: a Soulslike weapon drawn by GeckoLib in every view, as the old mod drew
 * its animated weapons (the Ruinblade, the Daybringers, the scythes and others), looping its animation if it has one.
 * <pre>
 * {"type": "jaymospowers:souls_geo",
 *  "geo": "ruinblade",                          the model: geckolib/models/entity/souls_ruinblade.geo.json, its
 *                                               animations/entity/souls_ruinblade.animation.json and textures/entity/souls_ruinblade.png
 *  "base": "jaymospowers:item/ruinblade",       whose placements in each view (the old mod's) and particle it keeps
 *  "transformation": {...},                     where the model lies in the item (the old renderer's half-block offset)
 *  "animation": "heartbeat"}                    optional: the animation it loops
 * </pre>
 */
public final class SoulsGeoModel implements ItemModel {
	public static final Identifier ID = JaymosPowers.id("souls_geo");

	record State(Renderer renderer, long instance, String animation) {
	}

	private static final SpecialModelRenderer<State> RENDERER = new SpecialModelRenderer<>() {
		@Override
		public void submit(@Nullable State state, PoseStack poseStack, SubmitNodeCollector collector, int light, int overlay, boolean foil,
			int outline) {
			if (state != null) {
				state.renderer().submit(state, poseStack, collector, light);
			}
		}

		@Override
		public void getExtents(Consumer<Vector3fc> output) {
		}

		@Override
		public @Nullable State extractArgument(ItemStack stack) {
			return null;
		}
	};

	private final Renderer renderer;
	private final ModelRenderProperties properties;
	private final Matrix4fc transformation;
	private final String animation;

	private SoulsGeoModel(Renderer renderer, ModelRenderProperties properties, Matrix4fc transformation, String animation) {
		this.renderer = renderer;
		this.properties = properties;
		this.transformation = transformation;
		this.animation = animation;
	}

	public static void init() {
		ItemModels.ID_MAPPER.put(ID, Unbaked.MAP_CODEC);
	}

	@Override
	public void update(ItemStackRenderState output, ItemStack item, ItemModelResolver resolver, ItemDisplayContext displayContext,
		@Nullable ClientLevel level, @Nullable ItemOwner owner, int seed) {
		output.appendModelIdentityElement(this);
		output.setAnimated();
		ItemStackRenderState.LayerRenderState layer = output.newLayer();
		if (item.hasFoil()) {
			layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
			output.appendModelIdentityElement(ItemStackRenderState.FoilType.STANDARD);
		}
		layer.setLocalTransform(this.transformation);
		this.properties.applyToLayer(layer, displayContext);
		long instance = owner == null || owner.asLivingEntity() == null ? 0L : owner.asLivingEntity().getId() + 1L;
		layer.setupSpecialModel(RENDERER, new State(this.renderer, instance, this.animation));
	}

	public record Unbaked(String geo, Identifier base, Optional<Transformation> transformation, Optional<String> animation)
		implements ItemModel.Unbaked {
		public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				Codec.STRING.fieldOf("geo").forGetter(Unbaked::geo),
				Identifier.CODEC.fieldOf("base").forGetter(Unbaked::base),
				Transformation.EXTENDED_CODEC.optionalFieldOf("transformation").forGetter(Unbaked::transformation),
				Codec.STRING.optionalFieldOf("animation").forGetter(Unbaked::animation))
			.apply(i, Unbaked::new));

		@Override
		public void resolveDependencies(Resolver resolver) {
			resolver.markDependency(this.base);
		}

		@Override
		public ItemModel bake(BakingContext context, Matrix4fc transformation) {
			ModelBaker baker = context.blockModelBaker();
			ResolvedModel model = baker.getModel(this.base);
			ModelRenderProperties properties = ModelRenderProperties.fromResolvedModel(baker, model, model.getTopTextureSlots());
			return new SoulsGeoModel(Renderer.of(this.geo), properties, Transformation.compose(transformation, this.transformation),
				this.animation.orElse(""));
		}

		@Override
		public MapCodec<Unbaked> type() {
			return MAP_CODEC;
		}
	}

	/** Draws one weapon's GeckoLib model where the item model lays it. */
	static final class Renderer extends GeoObjectRenderer<Animatable, State, GeoRenderState> {
		static final DataTicket<String> ANIMATION = DataTicket.create("jaymospowers_souls_animation", String.class);
		private static final CameraRenderState CAMERA = new CameraRenderState();
		private static final Map<String, Renderer> BY_NAME = new ConcurrentHashMap<>();

		final Animatable animatable;

		static Renderer of(String name) {
			return BY_NAME.computeIfAbsent(name, Renderer::new);
		}

		private Renderer(String name) {
			super(new DefaultedEntityGeoModel<Animatable>(JaymosPowers.id("souls_" + name)));
			this.animatable = new Animatable();
		}

		void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, int light) {
			performRenderPass(this.animatable, state, poseStack, collector, CAMERA, light,
				Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false));
		}

		@Override
		public long getInstanceId(Animatable animatable, @Nullable State state) {
			return state == null ? 0L : state.instance();
		}

		@Override
		public void addRenderData(Animatable animatable, @Nullable State state, GeoRenderState renderState, float partialTick) {
			if (state != null) {
				renderState.addGeckolibData(ANIMATION, state.animation());
			}
		}

		@Override
		public void adjustRenderPose(RenderPassInfo<GeoRenderState> info) {
			// the item model's transformation already lays the model in the item
		}
	}

	/** Loops the weapon's animation, if it names one. */
	static final class Animatable implements GeoAnimatable {
		private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

		@Override
		public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
			controllers.add(new AnimationController<Animatable>("loop", 0, this::loop));
		}

		private PlayState loop(AnimationTest<Animatable> test) {
			String animation = test.getDataOrDefault(Renderer.ANIMATION, "");
			if (animation.isEmpty()) {
				return PlayState.STOP;
			}
			return test.setAndContinue(RawAnimation.begin().thenLoop(animation));
		}

		@Override
		public AnimatableInstanceCache getAnimatableInstanceCache() {
			return this.cache;
		}
	}
}
