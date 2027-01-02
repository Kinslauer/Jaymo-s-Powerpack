package com.jaymospowers.client.power.darktide;

import com.jaymospowers.client.fx.MagicFxClient;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.darktide.DarktideFlow;
import com.jaymospowers.power.darktide.DarktideLooks;
import com.jaymospowers.power.darktide.DarktideMove;
import com.jaymospowers.power.darktide.DarktideNet;
import com.jaymospowers.power.darktide.DarktideShade;
import com.jaymospowers.power.darktide.DarktideState;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Darktide's client-only effects:
 * <ul>
 * <li>the riposte's <b>freeze frame</b>: both bodies' Darktide animations hold for {@link #FREEZE_TICKS} (only the drawn
 * poses; the server never pauses, so it's fair on the SMP), and a white <b>flash</b> on the screens of the two involved;</li>
 * <li>a Riptide flurry's hit flashes, a parry's glint;</li>
 * <li>Gedan's field: a mirror of still dark water (a {@code MagicFx} pool) spreading round anyone in the stance, a few
 * pale glints rising off it, and a faint blue tint on the screen of anyone standing inside one;</li>
 * <li>the tide on the body, from the synced {@link DarktideState#TIDE}: at high tide water lies at the feet and the eyes
 * shed a pale light; at spring tide the water is wider, ink rises off the shoulders and the blade paints a stroke
 * behind every swing.</li>
 * </ul>
 */
public final class DarktideFx {
	public static final int FREEZE_TICKS = 3;
	static final int FLASH_TICKS = 6, HIT_FLASH_TICKS = 2, PARRY_FLASH_TICKS = 3;
	static final int FIELD_COLOR = 0x5FA8E8;
	/** How solid the mirror and the water at the feet are drawn (0-1), and how far off the tide's looks are drawn (blocks). */
	static final float FIELD_SOLID = 0.8F, TIDE_SOLID = 0.85F;
	static final double LOOKS_RANGE = 64.0;
	/** The blade's trail at spring tide: how wide the stroke is and how long it stays (ticks). */
	static final float TRAIL_STROKE = 0.4F;
	static final int TRAIL_TICKS = 8;

	/** entity id → where its blade's tip was last tick, while it swings at spring tide. */
	private static final Map<Integer, Vec3> TIPS = new HashMap<>();

	/** entity id → the game time its freeze began. */
	private static final Map<Integer, Long> FROZEN = new HashMap<>();
	private static int flash;
	private static int flashLength = 1;
	private static int flashColor = 0xFFFFFF;
	private static float fieldTint;
	/** Extreme blinding sunlight washout intensity (0-1) while walking as a Night Shade under open sky. */
	private static float shadeSun;

	private DarktideFx() {
	}

	static void receive(DarktideNet.Fx fx) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer self = minecraft.player;
		if (self == null || minecraft.level == null) {
			return;
		}
		boolean involved = fx.entity() == self.getId() || fx.target() == self.getId();
		long now = minecraft.level.getGameTime();
		switch (fx.kind()) {
			case DarktideNet.Fx.RIPOSTE -> {
				FROZEN.put(fx.entity(), now);
				if (fx.target() >= 0) {
					FROZEN.put(fx.target(), now);
				}
				if (involved) {
					flash(FLASH_TICKS, 0xFFFFFF);
				}
			}
			case DarktideNet.Fx.HIT -> {
				if (involved) {
					flash(HIT_FLASH_TICKS, 0xCFE8FF);
				}
			}
			default -> {
				if (fx.entity() == self.getId()) {
					flash(PARRY_FLASH_TICKS, 0xBFE6FF);
				}
			}
		}
	}

	private static void flash(int ticks, int color) {
		flash = ticks;
		flashLength = ticks;
		flashColor = color;
	}

	/**
	 * The time a Darktide animation on {@code entity} is drawn at: the game time, except that a riposte's freeze holds it
	 * still for {@link #FREEZE_TICKS} and the rest of the move then plays on from there.
	 */
	static float animTime(Entity entity, float partialTicks) {
		float now = entity.level().getGameTime() + partialTicks;
		Long frozen = FROZEN.get(entity.getId());
		if (frozen == null || now < frozen) {
			return now;
		}
		if (now < frozen + FREEZE_TICKS) {
			return frozen;
		}
		return now - FREEZE_TICKS;
	}

	static void tick(Minecraft minecraft) {
		if (flash > 0) {
			flash--;
		}
		ClientLevel level = minecraft.level;
		LocalPlayer self = minecraft.player;
		if (level == null || self == null || minecraft.isPaused()) {
			fieldTint = Math.max(0.0F, fieldTint - 0.1F);
			shadeSun = Math.max(0.0F, shadeSun - 0.1F);
			return;
		}
		long now = level.getGameTime();
		for (Iterator<Map.Entry<Integer, Long>> it = FROZEN.entrySet().iterator(); it.hasNext(); ) {
			if (now - it.next().getValue() > 60) {
				it.remove();
			}
		}
		boolean inField = false;
		RandomSource random = level.getRandom();
		for (Player player : level.players()) {
			DarktideState.Move move = DarktideMove.current(player);
			if (move == null || move.kind() != DarktideMove.STANCE || player.distanceToSqr(self) > 64.0 * 64.0) {
				continue;
			}
			double r = fieldRadius(move, now);
			Vec3 c = player.position();
			// a few pale glints lifting off the mirror
			for (int i = 0; i < 2; i++) {
				double a = random.nextDouble() * Math.PI * 2.0;
				double d = Math.sqrt(random.nextDouble()) * r;
				level.addParticle(MagicFx.mote(DarktideLooks.PALE, 0.6F), c.x + Math.cos(a) * d, c.y + 0.1, c.z + Math.sin(a) * d, 0.0, 0.02, 0.0);
			}
			if (self.distanceTo(player) <= r) {
				inField = true;
			}
		}
		fieldTint = Mth.clamp(fieldTint + (inField ? 0.05F : -0.05F), 0.0F, 1.0F);
		boolean shadeBurning = DarktideShade.shade(self) && DarktideShade.sunlit(self) && !self.isCreative() && !self.isSpectator();
		shadeSun = Mth.clamp(shadeSun + (shadeBurning ? 0.035F : -0.08F), 0.0F, 1.0F);
		tide(minecraft, level, self, random);
		draws(level, self, random);
		gathers(minecraft, level, self, random);
	}

	/** The blade being drawn: water lifts off the ground round the feet and winds up the body to the hand, and drips off it after. */
	private static void draws(ClientLevel level, LocalPlayer self, RandomSource random) {
		for (Player player : level.players()) {
			DarktideState.Move move = DarktideMove.current(player);
			if (move == null || move.kind() != DarktideMove.DRAW || player.distanceToSqr(self) > LOOKS_RANGE * LOOKS_RANGE) {
				continue;
			}
			float p = (level.getGameTime() - move.start()) / (float) move.duration();
			double side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1.0 : -1.0;
			Vec3 ahead = Vec3.directionFromRotation(0.0F, player.yBodyRot);
			Vec3 right = Vec3.directionFromRotation(0.0F, player.yBodyRot + 90.0F);
			double tall = player.getBbHeight();
			Vec3 feet = player.position();
			Vec3 hand = feet.add(0.0, tall * 0.55, 0.0).add(ahead.scale(0.5)).add(right.scale(0.3 * side));
			// two runs of it, one behind the other, each a turn round the body before it reaches the hand
			for (int run = 0; run < 2; run++) {
				float at = Mth.clamp(p / DarktidePose.BLADE_TO * 1.25F - run * 0.25F, 0.0F, 1.0F);
				if (at <= 0.0F || at >= 1.0F) {
					continue;
				}
				Vec3 here = climb(feet, hand, ahead, right, side, at, run), next = climb(feet, hand, ahead, right, side, Math.min(1.0F, at + 0.14F), run);
				MagicFxClient.stroke(here, next, 0.13F - 0.03F * run, run == 0 ? DarktideLooks.DEEP : DarktideLooks.DROP, 7);
				for (int i = 0; i < 4; i++) {
					Vec3 drop = here.lerp(next, random.nextDouble()).add(random.nextGaussian() * 0.05, random.nextGaussian() * 0.05, random.nextGaussian() * 0.05);
					level.addParticle(MagicFx.mote(random.nextInt(3) == 0 ? DarktideLooks.PALE : DarktideLooks.DROP, 0.55F), drop.x, drop.y, drop.z,
						(next.x - here.x) * 0.25, 0.03 + (next.y - here.y) * 0.25, (next.z - here.z) * 0.25);
				}
			}
			if (p > DarktidePose.BLADE_FROM) {
				// the blade fills from the fist, and what it can't hold runs off it
				for (int i = 0; i < 2; i++) {
					level.addParticle(new MagicFx.Wisp(DarktideLooks.DROP, 0.6F, MagicFx.KIND_DROP), hand.x + random.nextGaussian() * 0.06, hand.y + random.nextDouble() * 0.9 * p,
						hand.z + random.nextGaussian() * 0.06, random.nextGaussian() * 0.02, 0.02, random.nextGaussian() * 0.02);
				}
			}
		}
	}

	/** Crescent's windup: water runs in off the ground to the raised blade and piles along it, longer and thicker the longer it's held. */
	private static void gathers(Minecraft minecraft, ClientLevel level, LocalPlayer self, RandomSource random) {
		for (Player player : level.players()) {
			DarktideState.Move move = DarktideMove.current(player);
			if (move == null || move.kind() != DarktideMove.CRESCENT_WINDUP || player.distanceToSqr(self) > LOOKS_RANGE * LOOKS_RANGE) {
				continue;
			}
			float ticks = level.getGameTime() - move.start();
			float in = Mth.clamp(ticks / DarktideMove.CRESCENT_TAP_TICKS, 0.0F, 1.0F);
			float full = Mth.clamp((ticks - DarktideMove.CRESCENT_TAP_TICKS) / (DarktideMove.CRESCENT_FULL_TICKS - DarktideMove.CRESCENT_TAP_TICKS), 0.0F, 1.0F);
			boolean own = player == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
			double side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1.0 : -1.0;
			Vec3 ahead = Vec3.directionFromRotation(0.0F, own ? player.getYRot() : player.yBodyRot);
			Vec3 right = Vec3.directionFromRotation(0.0F, (own ? player.getYRot() : player.yBodyRot) + 90.0F);
			double tall = player.getBbHeight();
			Vec3 feet = player.position();
			// (in your own eyes it stands further out, at the edge of the view)
			Vec3 hilt = feet.add(0.0, tall * (own ? 0.66 : 0.72), 0.0).add(ahead.scale(own ? 1.0 : 0.38)).add(right.scale((own ? -0.95 : -0.3) * side));
			Vec3 tip = hilt.add(0.0, 1.1 + 0.8 * full, 0.0).add(right.scale(-(0.25 + 0.2 * full) * side));
			float width = (0.08F + 0.1F * in + 0.42F * full) * (own ? 0.7F : 1.0F);
			MagicFxClient.stroke(hilt, hilt.lerp(tip, in), width, DarktideLooks.DEEP, 3);
			MagicFxClient.stroke(hilt, hilt.lerp(tip, in), width * 0.35F, full >= 1.0F ? DarktideLooks.PALE : DarktideLooks.DROP, 2);
			int runs = 1 + Math.round(3 * full);
			for (int i = 0; i < runs + 1; i++) {
				double a = random.nextDouble() * Mth.TWO_PI, far = 0.8 + 1.2 * full;
				Vec3 from = feet.add(Math.cos(a) * far, 0.1, Math.sin(a) * far);
				Vec3 to = hilt.lerp(tip, random.nextDouble() * in);
				Vec3 way = to.subtract(from).scale(0.11);
				level.addParticle(MagicFx.mote(random.nextInt(3) == 0 ? DarktideLooks.PALE : DarktideLooks.DROP, 0.6F + 0.4F * full), from.x, from.y, from.z, way.x, way.y, way.z);
				if (i < runs && ticks % 3 == 0) {
					MagicFxClient.stroke(from, from.lerp(to, 0.55).add(0.0, -0.15, 0.0), 0.07F + 0.05F * full, DarktideLooks.DEEP, 5);
				}
			}
			if (full >= 1.0F) {
				level.addParticle(new MagicFx.Wisp(DarktideLooks.DROP, 0.7F, MagicFx.KIND_DROP), tip.x, tip.y, tip.z, random.nextGaussian() * 0.03, 0.03, random.nextGaussian() * 0.03);
			}
		}
	}

	/** A place on the water's way up: from the ground beside the feet, once round the body, into the hand. */
	private static Vec3 climb(Vec3 feet, Vec3 hand, Vec3 ahead, Vec3 right, double side, float at, int run) {
		double turn = (at * 1.1 + run * 0.5) * Mth.TWO_PI * side;
		double wide = 0.55 - 0.15 * at;
		Vec3 round = feet.add(0.0, (hand.y - feet.y) * at + 0.05, 0.0).add(ahead.scale(Math.cos(turn) * wide)).add(right.scale(Math.sin(turn) * wide));
		float in = Mth.clamp((at - 0.6F) / 0.4F, 0.0F, 1.0F);
		return round.lerp(hand, in * in);
	}

	private static double fieldRadius(DarktideState.Move move, double now) {
		return DarktideLooks.FIELD_RADIUS * Mth.clamp((now - move.start()) / DarktideLooks.FIELD_GROW_TICKS, 0.0, 1.0);
	}

	private static int tideOf(Player player) {
		return player.isInvisible() || player.isSpectator() ? DarktideFlow.LOW : player.getAttachedOrElse(DarktideState.TIDE, DarktideFlow.LOW);
	}

	/** The tide on the body: at high tide the eyes shed pale light, ink rises off the shoulders and the blade paints a stroke. */
	private static void tide(Minecraft minecraft, ClientLevel level, LocalPlayer self, RandomSource random) {
		long now = level.getGameTime();
		for (Player player : level.players()) {
			int tide = tideOf(player);
			if (tide == DarktideFlow.LOW || player.distanceToSqr(self) > LOOKS_RANGE * LOOKS_RANGE) {
				TIPS.remove(player.getId());
				continue;
			}
			boolean ownView = player == minecraft.getCameraEntity() && minecraft.options.getCameraType().isFirstPerson();
			Vec3 look = player.getLookAngle();
			Vec3 right = Vec3.directionFromRotation(0.0F, player.getYRot() + 90.0F);
			if (!ownView && now % 3 == 0) {
				Vec3 eyes = player.getEyePosition().add(look.scale(0.27));
				for (int side = -1; side <= 1; side += 2) {
					Vec3 eye = eyes.add(right.scale(side * 0.13));
					level.addParticle(MagicFx.mote(DarktideLooks.PALE, 0.35F), eye.x, eye.y, eye.z, 0.0, 0.0, 0.0);
				}
			}
			if (!ownView && now % 2 == 0) {
				Vec3 shoulder = player.position().add(right.scale(random.nextBoolean() ? 0.35 : -0.35)).add(0.0, player.getBbHeight() * 0.78, 0.0);
				level.addParticle(MagicFx.miasma(DarktideLooks.INK, 1.1F), shoulder.x, shoulder.y, shoulder.z, 0.0, 0.03, 0.0);
			}
			if (player.isSwinging() && !player.getMainHandItem().isEmpty()) {
				float swing = player.getSwingAnimation(1.0F);
				Vec3 tip = player.getEyePosition().add(look.scale(1.5)).add(right.scale(0.9 - 1.8 * swing)).add(0.0, -0.2 - 0.7 * swing, 0.0);
				Vec3 was = TIPS.put(player.getId(), tip);
				if (was != null && was.distanceToSqr(tip) > 0.01 && was.distanceToSqr(tip) < 9.0) {
					MagicFxClient.stroke(was, tip, TRAIL_STROKE, DarktideLooks.INK, TRAIL_TICKS);
				}
			} else {
				TIPS.remove(player.getId());
			}
		}
	}

	/** What lies on the ground under them, drawn each frame so it follows: Stillwater's mirror, the tide at the feet. */
	static void renderWorld(LevelRenderContext context) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.player == null) {
			return;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = (level.getGameTime() % 4000L) + partial;
		for (Player player : level.players()) {
			if (player.distanceToSqr(minecraft.player) > LOOKS_RANGE * LOOKS_RANGE) {
				continue;
			}
			Vec3 at = player.getPosition(partial).subtract(camera);
			DarktideState.Move move = DarktideMove.current(player);
			if (move != null && move.kind() == DarktideMove.STANCE) {
				MagicFxClient.drawPool(context.submitNodeCollector(), context.poseStack(), at, (float) fieldRadius(move, level.getGameTime() + partial),
					DarktideLooks.MIRROR, time, FIELD_SOLID);
				continue;
			}
			int tide = tideOf(player);
			// (only from a move's start until a little after the last blow: DarktideState.POOLED)
			Long pooled = player.getAttached(DarktideState.POOLED);
			float left = pooled == null ? 0.0F : pooled - level.getGameTime() - partial;
			if (tide == DarktideFlow.HIGH && player.onGround() && left > 0.0F) {
				float shrink = Math.min(1.0F, left / DarktideState.POOL_SHRINK);
				MagicFxClient.drawPool(context.submitNodeCollector(), context.poseStack(), at,
					DarktideLooks.SPRING_POOL * shrink, DarktideLooks.WATER, time, TIDE_SOLID);
			}
		}
	}

	/** The flash, the field's tint, and the Night Shade's blinding sunlight washout. */
	static void renderOverlay(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		int width = graphics.guiWidth();
		int height = graphics.guiHeight();
		if (fieldTint > 0.0F) {
			// fainter (never gone) as the game's Distortion Effects slider goes down (Andy's accessibility picks, 2026-12-19)
			int alpha = (int) (fieldTint * 0x28 * com.jaymospowers.client.MotionSettings.telling(1.0F));
			graphics.fill(0, 0, width, height, alpha << 24 | FIELD_COLOR);
		}
		if (shadeSun > 0.0F) {
			// Extreme blinding sunlit washout POV that intensifies in direct sun and clears in shade or water
			float pulse = 0.94F + 0.06F * Mth.sin((Minecraft.getInstance().level != null ? Minecraft.getInstance().level.getGameTime() : 0L) * 0.45F);
			float intensity = Mth.clamp(0.45F + 0.55F * shadeSun, 0.0F, 1.0F) * Math.min(1.0F, shadeSun * 3.0F) * pulse;
			int alpha = (int) (intensity * 0xEE);
			graphics.fill(0, 0, width, height, alpha << 24 | 0xFFFBE6);
		}
		if (flash > 0) {
			float t = (flash - delta.getGameTimeDeltaPartialTick(false)) / flashLength;
			int alpha = (int) (Mth.clamp(t, 0.0F, 1.0F) * 0xB0);
			graphics.fill(0, 0, width, height, alpha << 24 | flashColor);
		}
	}
}
