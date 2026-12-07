package com.jaymoskingdoms.client.spirits;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.ManaClient;
import com.jaymoskingdoms.spirits.AsOne;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Two as One as the attuned see it (docs/Crowd-Fights-Plan.md, steps 8 and 9; Andy, 2026-11-30: "it draws your mana spirit,
 * and the non attuned just see the enemy reaction to the hit"):
 * <ul>
 * <li><b>It takes the body</b> ({@link AsOne#TAKE}): at each blow of the keeper's, the spirit itself stands where they stand,
 * facing the one struck, and swings through the blow over {@link #TAKE_TICKS} ticks, bright, while a long blade's sweep
 * of sparks hangs in the air ahead ({@link #sweep}). Then it drains away over {@link #DRAIN_TICKS}. The keeper isn't drawn
 * meanwhile ({@link #hidden}, through {@code AsOneHidesKeeperMixin}), and is back halfway through the drain.</li>
 * <li><b>It stays on the last one</b> ({@link AsOne#LEFT}): when a kill carries the keeper on to the next foe, the figure
 * stays {@link #LEFT_TICKS} ticks where they were, finishing its swing at the one that fell, then fades.</li>
 * </ul>
 * The Quiet One, who shows no body anywhere else, is drawn here whole: the white-hooded figure of the Long Defence film,
 * in the film's own white suit ({@code stranger}, LoreFilmClient.QUIET_SUIT: the hood is its hat layer), half clear and
 * self-lit, under one shell of its spirit's light. The others are their own figures ({@link SpiritFigure}), staged.
 * Only for a viewer who can see mana ({@link SpiritArms#visibleToAttuned}); everyone else sees the keeper as ever.
 */
public final class AsOneFigure {
	/** Ticks the spirit swings through a blow, then drains away; how fast it comes in. */
	static final float TAKE_TICKS = 8.0F, DRAIN_TICKS = 6.0F, IN_TICKS = 1.5F;
	/** How bright it is taking the body, over a manifested figure's light. */
	static final float TAKE_LIGHT = 1.25F;
	/** Where in a blow (0-1) its swing starts: most of the drawing back is over, so it lands with the keeper's blow. */
	static final float TAKE_FROM = SpiritFigure.STRIKE_DRAW * 0.6F;
	/** Ticks a figure left behind stays, of which the last are its fading; where in a blow it starts (finishing it). */
	static final float LEFT_TICKS = 20.0F, LEFT_FADE = 8.0F, LEFT_FROM = 0.5F;
	/** The blade's sweep: its reach and its hilt's distance (blocks), its arc (degrees), sparks along it, and its height. */
	static final double BLADE_REACH = 2.6, BLADE_HILT = 0.9, BLADE_UP = 1.1, BLADE_TILT = 0.45;
	static final float BLADE_ARC = 140.0F;
	static final int BLADE_STEPS = 18;
	/** The Quiet One's figure: its suit, the film's white, its body's alpha, and its light shell's swell. */
	static final Identifier HOODED_SKIN = JaymosKingdoms.id("textures/entity/film/stranger.png");
	static final int HOODED_WHITE = 0xF2F0E6;
	static final float HOODED_ALPHA = 0.72F, HOODED_SHELL = 0.4F;

	/** The hooded figure's blow, {phase 0-1}, on its render state. */
	static final RenderStateDataKey<float[]> BLOW = RenderStateDataKey.create(() -> "jaymoskingdoms:as_one_blow");

	private static @Nullable Hooded hooded, hoodedShell;
	/** The last blow each keeper's sweep was drawn for. */
	private static final Map<Integer, Long> SWEPT = new HashMap<>();

	private AsOneFigure() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(AsOneFigure::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> SWEPT.clear());
	}

	private static float smooth(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	/** Whether {@code entity}'s spirit can be shown to this viewer at all just now. */
	private static boolean seen(LivingEntity entity, @Nullable SpiritState spirit) {
		return spirit != null && spirit.out() && spirit.kind() >= 0 && spirit.kind() <= Spirits.QUIET && !entity.isInvisible()
			&& !com.jaymoskingdoms.spirits.Grue.born(spirit) && SpiritArms.visibleToAttuned(entity) && SpiritManifest.duelBoss(entity) == null;
	}

	/** Ticks since {@code entity}'s last blow as one, while its spirit is drawn for it; else -1. */
	static float takeAge(LivingEntity entity, SpiritState spirit, double now) {
		AsOne.Take take = spirit.toggled(SpiritState.AS_ONE) ? entity.getAttached(AsOne.TAKE) : null;
		if (take == null) {
			return -1.0F;
		}
		float a = (float)(now - take.at());
		return a >= 0.0F && a < TAKE_TICKS + DRAIN_TICKS ? a : -1.0F;
	}

	/** Whether {@code entity}'s own body is not drawn now, its spirit standing in its place for this viewer. */
	public static boolean hidden(Entity entity) {
		if (!(entity instanceof Player player)) {
			return false;
		}
		SpiritState spirit = player.getAttached(Spirits.SPIRIT);
		Minecraft minecraft = Minecraft.getInstance();
		if (spirit == null || !spirit.toggled(SpiritState.AS_ONE) || minecraft.level == null) {
			return false;
		}
		double now = minecraft.level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float a = takeAge(player, spirit, now);
		return a >= 0.0F && a < TAKE_TICKS + DRAIN_TICKS * 0.5F && seen(player, spirit);
	}

	/**
	 * Draws {@code entity}'s spirit taking its body, and any figure it left behind. True while it takes the body (the faint
	 * figure over its back is left out then).
	 */
	static boolean draw(LevelRenderContext context, Vec3 camera, LivingEntity entity, SpiritState spirit, float partial, double now) {
		if (!seen(entity, spirit)) {
			return false;
		}
		drawLeft(context, camera, entity, spirit, now);
		float a = takeAge(entity, spirit, now);
		if (a < 0.0F) {
			return false;
		}
		AsOne.Take take = entity.getAttached(AsOne.TAKE);
		Vec3 at = entity.getPosition(partial);
		Entity foe = take == null ? null : entity.level().getEntity(take.foe());
		Vec3 look = foe != null ? foe.getPosition(partial) : at.add(Vec3.directionFromRotation(0.0F, entity.getYRot()));
		float phase = TAKE_FROM + (1.0F - TAKE_FROM) * Math.min(a / TAKE_TICKS, 1.0F);
		float light = Math.min(a / IN_TICKS, 1.0F) * (1.0F - smooth((a - TAKE_TICKS) / DRAIN_TICKS));
		float glitch = a < 2.0F ? 0.5F * (1.0F - a / 2.0F) : 0.0F;
		figure(context, camera, entity, spirit, at.x, at.y, at.z, look.x, look.z, phase, light * TAKE_LIGHT, a > TAKE_TICKS, glitch, now);
		return true;
	}

	/** The figure left where the keeper was when a kill carried them on, finishing its swing. */
	private static void drawLeft(LevelRenderContext context, Vec3 camera, LivingEntity entity, SpiritState spirit, double now) {
		AsOne.Left left = entity.getAttached(AsOne.LEFT);
		if (left == null) {
			return;
		}
		float a = (float)(now - left.at());
		if (a < 0.0F || a >= LEFT_TICKS) {
			return;
		}
		float swing = LEFT_TICKS - LEFT_FADE;
		float phase = LEFT_FROM + (1.0F - LEFT_FROM) * Math.min(a / swing, 1.0F);
		float light = 1.0F - smooth((a - swing) / LEFT_FADE);
		float turn = (left.yaw() + 90.0F) * Mth.DEG_TO_RAD;
		figure(context, camera, entity, spirit, left.x(), left.y(), left.z(), left.x() + Mth.cos(turn), left.z() + Mth.sin(turn), phase, light, a > swing,
			0.0F, now);
	}

	/** One whole figure of {@code entity}'s spirit at a spot, facing a point, at {@code phase} of a blow. */
	private static void figure(LevelRenderContext context, Vec3 camera, LivingEntity entity, SpiritState spirit, double x, double y, double z, double lookX,
		double lookZ, float phase, float light, boolean fading, float glitch, double now) {
		if (light < 0.01F) {
			return;
		}
		int kind = spirit.kind();
		float solid = SpiritManifest.solid(spirit.level());
		int color = GrueClient.tint(entity, SpiritArms.mix(Spirits.of(kind).color()));
		if (kind == Spirits.QUIET) {
			hooded(context, camera, entity, x, y, z, lookX, lookZ, phase, light, color, now);
			return;
		}
		SpiritFigure.Frame frame = new SpiritFigure.Frame(kind, true, kind, Spirits.of(kind).size(spirit), 1.0F, 0.0F, -1.0F, 0.0F, 0.0F, fading, 1.0F, phase,
			0.0F, false, 0.15F);
		SpiritManifest.figureAt(context, camera, entity, frame, kind, x, y, z, lookX, lookZ, 0.0F, light * solid * SpiritManifest.STAGE_LIGHT,
			SpiritManifest.CORE_ALPHA * light * solid, now, glitch, color, SpiritArms.ghost(color));
	}

	/** The Quiet One, hooded and white, swinging its blade at {@code phase}. */
	private static void hooded(LevelRenderContext context, Vec3 camera, LivingEntity entity, double x, double y, double z, double lookX, double lookZ,
		float phase, float light, int color, double now) {
		if (hooded == null || hoodedShell == null) {
			hooded = new Hooded(LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot());
			hoodedShell = new Hooded(LayerDefinition.create(PlayerModel.createMesh(new CubeDeformation(HOODED_SHELL), false), 64, 64).bakeRoot());
		}
		float yaw = (float)(Mth.atan2(lookZ - z, lookX - x) * Mth.RAD_TO_DEG) - 90.0F;
		HumanoidRenderState state = new HumanoidRenderState();
		state.ageInTicks = (float)(now % 100000.0) + (entity.getId() & 63);
		state.setData(BLOW, new float[] {phase});
		PoseStack pose = context.poseStack();
		pose.pushPose();
		pose.translate(x - camera.x, y - camera.y, z - camera.z);
		pose.rotateDegrees(Axis.YP, 180.0F - yaw);
		pose.scale(-1.0F, -1.0F, 1.0F);
		pose.scale(SpiritArms.PLAYER_SCALE, SpiritArms.PLAYER_SCALE, SpiritArms.PLAYER_SCALE);
		pose.translate(0.0F, SpiritArms.MODEL_DROP, 0.0F);
		int alpha = (int)(Mth.clamp(HOODED_ALPHA * light, 0.0F, 1.0F) * 255.0F);
		var collector = context.submitNodeCollector();
		collector.order(SpiritManifest.ORDER).submitModel(hooded, state, pose, RenderTypes.entityTranslucent(HOODED_SKIN), SpiritManifest.FULL_BRIGHT,
			OverlayTexture.NO_OVERLAY, ARGB.color(alpha, ARGB.red(HOODED_WHITE), ARGB.green(HOODED_WHITE), ARGB.blue(HOODED_WHITE)), null, 0);
		float rise = (state.ageInTicks * ManaClient.RISE * SpiritArms.ARM_FLOW) % 1.0F;
		collector.order(SpiritManifest.ORDER + 1).submitModel(hoodedShell, state, pose, RenderTypes.energySwirl(ManaClient.TEXTURE, 0.21F, -rise),
			SpiritManifest.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, ManaClient.tint(color, Mth.clamp(0.35F * light, 0.0F, 1.0F)), null, 0);
		pose.popPose();
	}

	/** The Quiet One's body: a person's, in a blow (the right arm leading, the left following, feet set). */
	static final class Hooded extends HumanoidModel<HumanoidRenderState> {
		Hooded(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			resetPose();
			float[] blow = state.getData(BLOW);
			float phase = blow == null ? 0.0F : blow[0];
			this.rightArm.xRot = SpiritFigure.swing(phase);
			this.rightArm.yRot = -0.25F;
			this.leftArm.xRot = SpiritFigure.swing(phase + 0.15F) * 0.6F;
			this.leftArm.zRot = -0.15F;
			this.body.yRot = 0.35F * Mth.sin(phase * Mth.PI) - 0.15F;
			this.head.xRot = 0.15F;
			this.rightLeg.xRot = -0.4F;
			this.leftLeg.xRot = 0.35F;
		}
	}

	// ---- the blade's sweep -------------------------------------------------------------------------------------------------

	/** Each tick: a new blow by any keeper as one draws its blade's sweep, for those who see it. */
	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		long now = level.getGameTime();
		for (Player player : level.players()) {
			AsOne.Take take = player.getAttached(AsOne.TAKE);
			if (take == null || now - take.at() > 3L) {
				continue;
			}
			Long done = SWEPT.put(player.getId(), take.at());
			SpiritState spirit = player.getAttached(Spirits.SPIRIT);
			if ((done == null || done != take.at()) && seen(player, spirit) && spirit.toggled(SpiritState.AS_ONE)) {
				sweep(level, player, spirit, take);
			}
		}
		if (now % 200L == 0L) {
			SWEPT.keySet().removeIf(id -> level.getEntity(id) == null);
		}
	}

	/** The long blade's sweep, hanging in the air ahead of the keeper: an arc of sparks, hilt to tip, cut on a slant. */
	private static void sweep(ClientLevel level, Player player, SpiritState spirit, AsOne.Take take) {
		Entity foe = level.getEntity(take.foe());
		Vec3 at = player.position();
		float face = foe == null ? player.getYRot()
			: (float)(Mth.atan2(foe.getZ() - at.z, foe.getX() - at.x) * Mth.RAD_TO_DEG) - 90.0F;
		// each blow cuts the other way from the last
		float way = (take.at() & 1L) == 0L ? 1.0F : -1.0F;
		int color = SpiritArms.ghost(GrueClient.tint(player, SpiritArms.mix(Spirits.of(spirit.kind()).color()))) & 0xFFFFFF;
		ParticleOptions edge = Fx.spark(color, 0.7F);
		for (int i = 0; i <= BLADE_STEPS; i++) {
			float k = i / (float)BLADE_STEPS;
			float yaw = (face + way * (k - 0.5F) * BLADE_ARC) * Mth.DEG_TO_RAD;
			double dx = -Mth.sin(yaw), dz = Mth.cos(yaw);
			double y = at.y + BLADE_UP + way * (0.5 - k) * BLADE_TILT * 2.0;
			for (int j = 0; j < 3; j++) {
				double r = BLADE_HILT + (BLADE_REACH - BLADE_HILT) * (j + 0.5) / 3.0;
				level.addParticle(edge, at.x + dx * r, y, at.z + dz * r, 0.0, 0.0, 0.0);
			}
			level.addParticle(Fx.LIGHT, at.x + dx * BLADE_REACH, y, at.z + dz * BLADE_REACH, 0.0, 0.0, 0.0);
		}
	}
}
