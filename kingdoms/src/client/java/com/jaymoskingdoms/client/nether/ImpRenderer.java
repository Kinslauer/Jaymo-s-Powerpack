package com.jaymoskingdoms.client.nether;

import com.geckolib.constant.DefaultAnimations;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.wings.GeoWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.nether.Imp;
import com.jaymoskingdoms.nether.Imps;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Draws the imp (com.jaymoskingdoms.nether.Imp) with GeckoLib: one model and one set of animations for both kinds
 * (geckolib/models/entity/imp.geo.json, geckolib/animations/entity/imp.animation.json), the zombified in its own skin.
 * The fireball over its head is a bone of the model, shown only while it holds one. Its thrown fireball is drawn as a
 * ghast's, a fire charge three times the size. Its wings are grown ones ({@code wings/imp.json}), a blur in the air, swept
 * back as it swoops, and shut down its back on its feet, in place of the model's own (left off).
 */
public final class ImpRenderer extends GeoEntityRenderer<Imp, LivingEntityRenderState> {
	static final float SHADOW = 0.4F, FIREBALL_SCALE = 3.0F;
	/** One wingbeat (seconds), how hard; swooping, how hard and how its arms are held; how long they take to open and to shut (ticks). */
	private static final int BEAT_STEPS = 24;
	private static final double BEAT = 0.25, POWER = 1.15, SWOOP_POWER = 0.15;
	private static final double[] ARM = {16.0, 20.0, 6.0, -16.0}, SWOOP_ARM = {30.0, 40.0, 26.0, 6.0};
	private static final float OPEN = 5.0F, SHUT = 8.0F, SWOOP = 4.0F;
	private static final String[] OLD_WINGS = {"right_wing", "right_wing_tip", "left_wing", "left_wing_tip"};

	private final WingMoves.Ease open = new WingMoves.Ease(), swoop = new WingMoves.Ease();

	static final DataTicket<Boolean> HOLDS_BALL = DataTicket.create("jaymoskingdoms_imp_ball", Boolean.class);

	ImpRenderer(EntityRendererProvider.Context context, boolean zombified) {
		super(context, zombified ? new DefaultedEntityGeoModel<Imp>(JaymosKingdoms.id("imp")).withAltTexture(JaymosKingdoms.id("zombified_imp"))
			: new DefaultedEntityGeoModel<Imp>(JaymosKingdoms.id("imp")));
		this.shadowRadius = SHADOW;
		Identifier skin = JaymosKingdoms.id("textures/entity/wings/" + (zombified ? "zombified_imp" : "imp") + ".png");
		this.withRenderLayer(new GeoWings<>(this, HeldWings.skin("imp").quick(BEAT_STEPS), "body", state -> skin));
	}

	public static void register() {
		EntityRenderers.register(Imps.IMP, context -> new ImpRenderer(context, false));
		EntityRenderers.register(Imps.ZOMBIFIED_IMP, context -> new ImpRenderer(context, true));
		EntityRenderers.register(Imps.IMP_FIREBALL, context -> new ThrownItemRenderer<>(context, FIREBALL_SCALE, true));
	}

	@Override
	public void addRenderData(Imp imp, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(imp, related, state, partialTick);
		state.addGeckolibData(HOLDS_BALL, imp.charging() != 0 && imp.isAlive());
		state.addGeckolibData(GeoWings.HOLD, wings(imp, state.ageInTicks));
	}

	private Hold wings(Imp imp, float age) {
		int id = imp.getId();
		float open = WingMoves.smooth(this.open.to(id, age, imp.isAlive() && (!imp.resting() || !imp.onGround()) ? 1.0F : 0.0F, OPEN, SHUT));
		float swoop = WingMoves.smooth(this.swoop.to(id, age, GeoWings.doing(imp, "swoop") ? 1.0F : 0.0F, SWOOP, SWOOP));
		float stretch = imp.isAlive() ? WingMoves.stretch(id, age) * (1.0F - open) : 0.0F;
		return new Hold(Math.max(open, stretch), Mth.lerp(swoop, POWER, SWOOP_POWER) * open, WingMoves.phase(age, BEAT, id), HeldWings.breath(age, id), 0.0,
			swoop > 0.0F ? WingMoves.arm(ARM, SWOOP_ARM, swoop) : null, WingMoves.LIFT);
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		DefaultAnimations.hardcodedHeadRotation(info, snapshots, "head");
		boolean ball = info.getOrDefaultGeckolibData(HOLDS_BALL, false);
		snapshots.ifPresent("fireball", bone -> bone.skipRender(!ball));
		for (String old : OLD_WINGS) {
			snapshots.ifPresent(old, bone -> bone.skipRender(true));
		}
	}
}
