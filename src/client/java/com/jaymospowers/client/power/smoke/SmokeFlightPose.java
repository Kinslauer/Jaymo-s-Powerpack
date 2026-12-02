package com.jaymospowers.client.power.smoke;

import com.jaymospowers.client.Dismembered;
import com.jaymospowers.client.power.wind.WindPose;
import com.jaymospowers.power.smoke.SmokeMoves;
import com.jaymospowers.power.smoke.SmokeParticles;
import com.jaymospowers.power.smoke.SmokeVapour;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * How Vapour Form looks, on everyone's screen (from the synced {@link SmokeVapour#FORM}; also for a second after a hard
 * landing, {@link SmokeMoves#LAND}, when the smoke spills out flat): no legs (and no leggings or boots), only a thick tail
 * of smoke pouring from the waist, straight down while hovering and streaming out behind at
 * speed, where Wind's pose lays the flier out flat ({@link #cruising}). The faster they go the longer the tail streams out
 * behind, fraying into thin curls; wholly smoke, the cloud keeps the shape of a body (head, chest and arms), laid out
 * along the flight at speed (Andy's picks, 2026-12-02).
 */
public final class SmokeFlightPose {
	/** On a player in Vapour Form: the legs are hidden (the value is unused). */
	public static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymospowers:smoke_vapour");

	/** Someone else moving at least this fast (blocks a tick) in Vapour Form is taken to be cruising. */
	static final double CRUISE_SPEED = 0.6;
	/** Smoke a tick from the waist: big dark puffs and pale wisps; fewer from your own in first person (they'd fill the view). */
	static final int PUFFS = 8, WISPS = 6, OWN_FIRST_PERSON = 3;
	/** How far the tail reaches below the waist (blocks, the legs' length) and how fast it pours. */
	static final double TAIL = 0.9, POUR = 0.12;
	/** Wholly smoke: extra puffs a tick for the rest of the body, and the body height the cloud keeps. */
	static final int WHOLE_PUFFS = 6;
	/** Wholly smoke: puffs a tick that hold the body's shape. */
	static final int SHAPE_PUFFS = 9;
	/** The tail grows this much longer per block a tick of speed, up to {@link #TAIL_MOST} times; thin curls off it a tick. */
	static final double TAIL_GROWS = 2.5, TAIL_MOST = 3.0;
	static final int CURLS = 3;
	static final double STANDING = 1.8;
	/** A hard landing's spill: puffs a tick, and how fast they roll out along the ground. */
	static final int SPILL = 6;
	static final double SPILL_SPEED = 0.12;

	private static final String[] LEGS = {"right_leg", "left_leg", "right_pants", "left_pants"};

	private SmokeFlightPose() {
	}

	/** In Vapour Form and flying fast enough to lie out flat (WindPose asks). */
	public static boolean cruising(Player player) {
		if (!SmokeVapour.active(player)) {
			return false;
		}
		if (player == Minecraft.getInstance().player) {
			return SmokeFlightClient.cruising();
		}
		double dx = player.getX() - player.xo, dy = player.getY() - player.yo, dz = player.getZ() - player.zo;
		return dx * dx + dy * dy + dz * dz >= CRUISE_SPEED * CRUISE_SPEED;
	}

	/** Every client tick: the smoke pouring from everyone in Vapour Form. */
	static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		for (AbstractClientPlayer player : level.players()) {
			if (SmokeVapour.active(player) && !player.isInvisible()) {
				boolean own = player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
				pour(level, player, own);
			} else if (landing(player) && !player.isInvisible()) {
				spill(level, player);
			}
		}
	}

	/** Landed hard (SmokeMoves.LAND): the legs are smoke for a second. */
	static boolean landing(Player player) {
		SmokeMoves.Move move = SmokeMoves.get(player);
		Minecraft minecraft = Minecraft.getInstance();
		if (move == null || move.kind() != SmokeMoves.LAND || minecraft.level == null) {
			return false;
		}
		long t = minecraft.level.getGameTime() - move.start();
		return t >= 0 && t < SmokeMoves.length(SmokeMoves.LAND);
	}

	/** The smoke legs of a hard landing spilling out flat round the feet. */
	private static void spill(ClientLevel level, Player player) {
		RandomSource random = player.getRandom();
		Vec3 hips = player.position().add(0.0, player.getBbHeight() * 0.35, 0.0);
		for (int i = 0; i < SPILL; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double out = SPILL_SPEED * (0.5 + random.nextDouble());
			Vec3 at = hips.add(random.nextGaussian() * 0.15, -random.nextDouble() * 0.7, random.nextGaussian() * 0.15);
			level.addParticle(SmokeParticles.puff(player, random.nextInt(3) == 0 ? ParticleTypes.WHITE_SMOKE : ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, Math.cos(a) * out,
				-0.01, Math.sin(a) * out);
		}
	}

	/** The smoke tail: from the waist down to where the feet were, or out behind along the flight. */
	private static void pour(ClientLevel level, Player player, boolean own) {
		RandomSource random = player.getRandom();
		boolean wholly = SmokeVapour.wholly(player);
		float cruise = wholly ? 1.0F : WindPose.amount(player, 1.0F);
		// wholly smoke lies in a small box; the cloud keeps a body's size
		double height = wholly ? STANDING : player.getBbHeight();
		double scale = height / 1.8;
		Vec3 look = player.getLookAngle();
		// the waist: three-eighths up the standing body; laid out flat it's just behind the middle
		Vec3 waistUp = player.position().add(0.0, height * 0.42, 0.0);
		Vec3 waistFlat = player.position().add(0.0, height * 0.5, 0.0).subtract(look.scale(height * 0.08));
		Vec3 waist = waistUp.lerp(waistFlat, cruise);
		Vec3 down = new Vec3(0.0, -1.0, 0.0).lerp(look.scale(-1.0), cruise).normalize();
		Vec3 motion = player == Minecraft.getInstance().player ? player.getDeltaMovement()
			: new Vec3(player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo);
		// the faster they go, the further the tail streams out behind
		double tail = TAIL * scale * Math.min(TAIL_MOST, 1.0 + motion.length() * TAIL_GROWS);
		int puffs = own ? OWN_FIRST_PERSON : PUFFS;
		for (int i = 0; i < puffs; i++) {
			// anywhere along the tail, thickest at the waist
			double along = random.nextDouble() * random.nextDouble() * tail;
			Vec3 at = waist.add(down.scale(along)).add(random.nextGaussian() * 0.12 * scale, random.nextGaussian() * 0.08 * scale,
				random.nextGaussian() * 0.12 * scale);
			Vec3 v = down.scale(POUR + random.nextDouble() * 0.05).add(motion.scale(0.3));
			level.addParticle(SmokeParticles.puff(player, ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, v.x + random.nextGaussian() * 0.015, v.y, v.z + random.nextGaussian() * 0.015);
		}
		for (int i = 0; i < (own ? 1 : WISPS); i++) {
			Vec3 at = waist.add(down.scale(random.nextDouble() * tail * 1.2))
				.add(random.nextGaussian() * 0.15 * scale, 0.0, random.nextGaussian() * 0.15 * scale);
			Vec3 v = down.scale(POUR * 0.6).add(motion.scale(0.2));
			level.addParticle(SmokeParticles.puff(player, ParticleTypes.WHITE_SMOKE), at.x, at.y, at.z, v.x, v.y, v.z);
		}
		for (int i = 0; i < (own ? 1 : CURLS); i++) {
			// thin curls fraying off the tail, more toward its end
			double along = (0.4 + 0.6 * random.nextDouble()) * tail;
			Vec3 at = waist.add(down.scale(along)).add(random.nextGaussian() * 0.18 * scale, random.nextGaussian() * 0.1 * scale,
				random.nextGaussian() * 0.18 * scale);
			Vec3 v = down.scale(POUR * 0.4).add(motion.scale(0.15)).add(random.nextGaussian() * 0.03, 0.01, random.nextGaussian() * 0.03);
			level.addParticle(SmokeParticles.WISP, at.x, at.y, at.z, v.x, v.y, v.z);
		}
		if (wholly && !own) {
			shape(level, player, random, look, motion, cruise, height);
		}
		if (wholly) {
			// the rest of the body, head to waist, is a streaming cloud too
			Vec3 middle = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
			for (int i = 0; i < (own ? 1 : WHOLE_PUFFS); i++) {
				Vec3 at = middle.add(look.scale((random.nextDouble() - 0.3) * height * 0.6))
					.add(random.nextGaussian() * 0.2, random.nextGaussian() * 0.15, random.nextGaussian() * 0.2);
				Vec3 v = look.scale(-0.05).add(motion.scale(0.4));
				level.addParticle(SmokeParticles.puff(player, random.nextInt(3) == 0 ? ParticleTypes.WHITE_SMOKE : ParticleTypes.LARGE_SMOKE), at.x, at.y, at.z, v.x, v.y, v.z);
			}
		}
		if (random.nextInt(own ? 6 : 3) == 0) {
			// the tip of the tail curls away in a big slow plume
			Vec3 tip = waist.add(down.scale(tail));
			level.addParticle(SmokeParticles.puff(player, ParticleTypes.CAMPFIRE_COSY_SMOKE), tip.x, tip.y, tip.z, down.x * 0.03 + motion.x * 0.1, -0.02,
				down.z * 0.03 + motion.z * 0.1);
		}
	}

	/** Wholly smoke: puffs on a body's head, chest and arms, standing up or laid out along the flight, moving with it. */
	private static void shape(ClientLevel level, Player player, RandomSource random, Vec3 look, Vec3 motion, float cruise, double height) {
		double scale = height / 1.8;
		Vec3 flat = new Vec3(look.x, 0.0, look.z);
		Vec3 ahead = flat.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
		Vec3 side = new Vec3(-ahead.z, 0.0, ahead.x);
		// the body's long axis: straight up standing, along the look laid out flat
		Vec3 axis = new Vec3(0.0, 1.0, 0.0).lerp(look, cruise).normalize();
		Vec3 middle = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
		Vec3 base = middle.subtract(axis.scale(0.9 * scale));
		Vec3 keep = motion.scale(0.85);
		for (int i = 0; i < SHAPE_PUFFS; i++) {
			int part = random.nextInt(5);
			Vec3 at = switch (part) {
				// the head
				case 0 -> base.add(axis.scale((1.55 + random.nextDouble() * 0.2) * scale));
				// the arms, shoulder to hand
				case 1, 2 -> base.add(axis.scale((1.4 - random.nextDouble() * 0.6) * scale)).add(side.scale((part == 1 ? 0.38 : -0.38) * scale));
				// the chest and belly
				default -> base.add(axis.scale((0.8 + random.nextDouble() * 0.6) * scale)).add(side.scale(random.nextGaussian() * 0.1 * scale));
			};
			at = at.add(random.nextGaussian() * 0.05, random.nextGaussian() * 0.05, random.nextGaussian() * 0.05);
			level.addParticle(part == 0 || random.nextBoolean() ? SmokeParticles.puff(player, ParticleTypes.SMOKE) : SmokeParticles.WISP,
				at.x, at.y, at.z, keep.x, keep.y + 0.005, keep.z);
		}
	}

	/** From the avatar renderer's extractRenderState: no leggings or boots on smoke. */
	static void extract(Avatar entity, AvatarRenderState state) {
		boolean form = entity instanceof Player player && (SmokeVapour.active(player) || landing(player));
		state.setData(KEY, form ? Boolean.TRUE : null);
		if (form) {
			state.legsEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			state.feetEquipment = net.minecraft.world.item.ItemStack.EMPTY;
		}
		if (entity instanceof Player player && SmokeVapour.wholly(player)) {
			// wholly smoke: no body at all, nothing worn or held, only the smoke ({@link #pour})
			state.isInvisible = true;
			state.isInvisibleToPlayer = true;
			state.headEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			state.chestEquipment = net.minecraft.world.item.ItemStack.EMPTY;
			state.headItem.clear();
			state.rightHandItemState.clear();
			state.leftHandItemState.clear();
			state.showCape = false;
			state.parrotOnLeftShoulder = null;
			state.parrotOnRightShoulder = null;
		}
	}

	/** Right after a model animates (with the lost limbs, so they're shown again once it's drawn): the legs hidden. */
	public static void hide(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || avatar.getData(KEY) == null) {
			return;
		}
		ModelPart root = model.root();
		for (String name : LEGS) {
			Dismembered.hidePart(Dismembered.find(root, name));
		}
	}
}
