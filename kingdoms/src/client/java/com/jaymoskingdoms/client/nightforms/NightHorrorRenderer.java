package com.jaymoskingdoms.client.nightforms;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.wings.GeoWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.nightforms.NightHorror;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * Draws the true shape of the night ({@link NightHorror}) with GeckoLib: our own gaunt, winged model
 * ({@code geckolib/models/entity/night_horror.geo.json}) in one of five skins ({@code textures/entity/night_horror*.png}), the
 * one it wears picked by who wears it (the same player always has the same skin), with its eyes and veins drawn over it in
 * the dark ({@code night_horror_glow.png}). Its wings are a vampire's, grown larger and in its skin's colours
 * ({@code wings/night_horror.json}): shut down its back, flung open to leap, to strike and to roar. The wearer does not see it from inside in first person.
 */
public final class NightHorrorRenderer extends GeoEntityRenderer<NightHorror, LivingEntityRenderState> {
	static final float SHADOW = 0.9F;
	static final String[] SKINS = {"night_horror", "night_horror_pale", "night_horror_dusk", "night_horror_russet", "night_horror_ebon"};
	/** How far its wings open to strike, and running (and how they stir then); how fast they open and shut (ticks). */
	private static final float STRIKE = 0.55F, RUN = 0.16F, RUN_STIR = 0.05F, OPEN = 5.0F, SHUT = 7.0F;
	/** How far they turn up off its back as they open (degrees), and its arms as they're held, and to roar. */
	private static final double PITCH = -22.0, SHIVER = 4.0;
	private static final double[] ARM = {16.0, 20.0, 6.0, -16.0}, ROAR_ARM = {30.0, 8.0, 22.0, -14.0};
	private static final String[] OLD_WINGS = {"right_wing", "right_wing_outer", "left_wing", "left_wing_outer"};

	private final WingMoves.Ease open = new WingMoves.Ease(), leap = new WingMoves.Ease(), roar = new WingMoves.Ease();

	static final DataTicket<Integer> SKIN = DataTicket.create("jaymoskingdoms_night_horror_skin", Integer.class);

	public NightHorrorRenderer(EntityRendererProvider.Context context) {
		super(context, new Model());
		this.shadowRadius = SHADOW;
		this.withRenderLayer(new Glow(this));
		this.withRenderLayer(new GeoWings<>(this, HeldWings.skin("night_horror").from(HeldWings.NEAR_BIG), "chest", state -> JaymosKingdoms.id("textures/entity/wings/" + name(state) + ".png")));
	}

	/** Which of the skins the player with entity id {@code host} wears (their id's own, so it stays the same). */
	private static int skinOf(int host) {
		Entity wearer = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(host);
		int key = wearer == null ? host : wearer.getUUID().hashCode();
		return Math.floorMod(key, SKINS.length);
	}

	private static String name(GeoRenderState state) {
		return SKINS[Math.floorMod(state.getOrDefaultGeckolibData(SKIN, 0), SKINS.length)];
	}

	private static Identifier skin(GeoRenderState state) {
		return JaymosKingdoms.id("textures/entity/" + name(state) + ".png");
	}

	/** The one model, in the skin the wearer's. */
	static final class Model extends DefaultedEntityGeoModel<NightHorror> {
		Model() {
			super(JaymosKingdoms.id("night_horror"));
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return skin(state);
		}
	}

	/** Its eyes and veins, bright in the dark. */
	private static final class Glow extends TextureLayerGeoLayer<NightHorror, Void, LivingEntityRenderState> {
		Glow(NightHorrorRenderer renderer) {
			super(renderer, JaymosKingdoms.id("textures/entity/night_horror_glow.png"), RenderTypes::eyes);
		}
	}

	@Override
	public void addRenderData(NightHorror horror, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(horror, related, state, partialTick);
		state.addGeckolibData(SKIN, skinOf(horror.host()));
		state.addGeckolibData(GeoWings.HOLD, wings(horror, state.ageInTicks));
	}

	private Hold wings(NightHorror horror, float age) {
		int id = horror.getId();
		boolean leaping = GeoWings.doing(horror, "leap"), roaring = GeoWings.doing(horror, "roar"), running = horror.motion() == NightHorror.RUN;
		float want = leaping || roaring ? 1.0F : GeoWings.doing(horror, "strike") ? STRIKE : running ? RUN + RUN_STIR * Mth.sin(age * 0.6F) : 0.0F;
		float open = WingMoves.smooth(this.open.to(id, age, want, OPEN, SHUT));
		float leap = this.leap.to(id, age, leaping ? 1.0F : 0.0F, OPEN, SHUT), roar = WingMoves.smooth(this.roar.to(id, age, roaring ? 1.0F : 0.0F, OPEN, SHUT));
		float stretch = horror.motion() == NightHorror.STILL ? WingMoves.stretch(id, age) * (1.0F - open) : 0.0F;
		// it shivers them as it roars, and beats them once or twice as it leaps
		double[] arm = roar > 0.0F ? WingMoves.arm(ARM, ROAR_ARM, roar) : null;
		if (arm != null) {
			arm[2] += SHIVER * Math.sin(age * 1.3) * roar;
		}
		return new Hold(Math.max(open, stretch), Mth.lerp(leap, 0.11, 0.55), age * 0.45, HeldWings.breath(age, id), PITCH * open, arm, WingMoves.LIFT);
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		for (String old : OLD_WINGS) {
			snapshots.ifPresent(old, bone -> bone.skipRender(true));
		}
	}

	@Override
	public boolean shouldRender(NightHorror horror, Frustum frustum, double x, double y, double z, float partialTick) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player != null && horror.host() == minecraft.player.getId() && minecraft.options.getCameraType().isFirstPerson()) {
			return false;
		}
		return super.shouldRender(horror, frustum, x, y, z, partialTick);
	}
}
