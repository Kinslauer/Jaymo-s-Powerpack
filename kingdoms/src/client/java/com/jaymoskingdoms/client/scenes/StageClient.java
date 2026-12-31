package com.jaymoskingdoms.client.scenes;

import com.jaymoskingdoms.SceneTrack;
import com.jaymoskingdoms.Staging;
import com.jaymoskingdoms.Staging.Reel;
import com.jaymoskingdoms.StoryScenes;
import com.jaymoskingdoms.client.MotionPrefs;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A cutscene's acted piece on this game ({@link Staging}): the reel the server sent, run on this game's own ticks. It walks
 * your body along the track the server worked out ({@link #travel}, in place of your own keys), says which shot, line and
 * darkness are on now, and keeps whoever isn't in the scene out of the lens ({@link #hides}). When the piece is over your
 * body stays where it left you until the scene goes on or lets you go.
 */
public final class StageClient {
	/** How near the line of sight a stranger may stand before they're left out of the picture (blocks). */
	static final double LENS = 0.9;
	/** Darkness comes and goes over this (ticks). */
	static final float DIM = 7.0F;

	private static @Nullable Reel reel;
	private static int age;
	private static final SceneCamera CAMERA = new SceneCamera();

	private StageClient() {
	}

	static void register() {
		ClientPlayNetworking.registerGlobalReceiver(Reel.TYPE, (payload, context) -> {
			if (reel == null) {
				CAMERA.reset();
			}
			reel = payload;
			age = 0;
			if (!MotionPrefs.filmAllows(true)) {
				// (films off: the piece is over at once, and its choice is up)
				skip();
			}
		});
	}

	/** Whether a scene with a stage is on (a piece under way, or its people standing by while you choose). */
	public static boolean on() {
		return reel != null && StorySceneClient.running();
	}

	/** Whether a piece is under way. */
	static boolean playing() {
		return on() && age < reel.total();
	}

	static void end() {
		reel = null;
		age = 0;
		CAMERA.reset();
	}

	static void tick() {
		if (reel != null) {
			age++;
		}
	}

	/** Asks for the piece to be over: the server ends it just where it would have ended. */
	static void skip() {
		if (reel != null && ClientPlayNetworking.canSend(StoryScenes.Answer.TYPE)) {
			ClientPlayNetworking.send(new StoryScenes.Answer(reel.scene(), reel.node(), StoryScenes.SKIP));
		}
	}

	/** Your body moves with the scene this tick, not with your keys ({@code mixin.tweaks.SceneTravelMixin}). */
	public static boolean moves(LocalPlayer self) {
		return on() && reel.yours() != null && self.isAlive();
	}

	/** (in place of the player's own travel) Your body's next step along its track. */
	public static void travel(LocalPlayer self) {
		SceneTrack.Place to = reel.yours().at(age);
		Vec3 at = new Vec3(to.x(), to.y(), to.z()), step = at.subtract(self.position());
		if (step.lengthSqr() < 2.25) {
			// (moved, not set down: so it walks, with the sound of its steps)
			self.move(MoverType.SELF, step);
		}
		if (self.position().distanceToSqr(at) > 1.0E-4) {
			self.setPos(at.x, at.y, at.z);
		}
		self.setDeltaMovement(Vec3.ZERO);
		self.setOnGround(true);
		self.resetFallDistance();
		self.setYRot(to.yaw());
		self.setYHeadRot(to.yaw());
		self.setXRot(to.pitch());
		if (!to.walking()) {
			self.setYBodyRot(to.yaw());
		}
	}

	/** The line on now, or null. */
	static Staging.@Nullable Line line() {
		if (reel != null) {
			for (int i = reel.lines().size() - 1; i >= 0; i--) {
				Staging.Line line = reel.lines().get(i);
				if (age >= line.start() && age < line.start() + line.ticks()) {
					return line;
				}
			}
		}
		return null;
	}

	/** How many ticks {@code line} has been up. */
	static int into(Staging.Line line) {
		return age - line.start();
	}

	private static Staging.@Nullable Shot shot() {
		Staging.Shot now = null;
		if (reel != null) {
			for (Staging.Shot s : reel.shots()) {
				if (s.start() <= age && (now == null || s.start() >= now.start())) {
					now = s;
				}
			}
			if (now == null && !reel.shots().isEmpty()) {
				// (before the first: that one, so it never opens on nothing)
				now = reel.shots().get(0);
			}
		}
		return now;
	}

	private static Staging.@Nullable Shot was;

	/** The camera for the piece now: {where, looking at}, or null for the scene's usual framing. */
	static Vec3 @Nullable [] framing(LocalPlayer self) {
		Staging.Shot now = shot();
		return now == null ? null : CAMERA.frame(self, now, Math.max(0, age - now.start()), 1.0F);
	}

	/** Whether the shot on now is new since last asked, and is a cut rather than a glide. */
	static boolean cut() {
		Staging.Shot now = shot();
		boolean cut = now != was && now != null && !now.glide();
		was = now;
		return cut;
	}

	/** How dark it is this frame (0 to 1). */
	static float dark(float partialTicks) {
		float most = 0.0F, t = age + partialTicks;
		if (reel != null) {
			for (Staging.Dark d : reel.darks()) {
				if (t >= d.start() && t < d.start() + d.ticks()) {
					float dim = Math.min(DIM, d.ticks() * 0.4F);
					most = Math.max(most, Mth.clamp(Math.min((t - d.start()) / dim, (d.start() + d.ticks() - t) / dim), 0.0F, 1.0F));
				}
			}
		}
		return most;
	}

	/** Shots held in a hand, not on a stand or a crane: they sway a little. */
	private static final java.util.Set<String> HANDHELD = java.util.Set.of("two", "over", "close", "low", "track", "back", "eyes");
	/** How far a handheld shot sways (degrees). */
	static final float SWAY = 0.35F;

	/**
	 * How far the camera is turned off its aim this frame ({yaw, pitch}, degrees): the sway of a hand, and the shakes of the
	 * piece, each dying away as the square of what's left of it, the hardest leading. The mix of quick and slow is that of
	 * Vis's Halfblade (its Cam and Noise), used with permission. None with Reduced motion on.
	 */
	static float[] sway(float partialTicks) {
		float allowed = MotionPrefs.shake();
		if (!playing() || allowed <= 0.0F) {
			return new float[] {0.0F, 0.0F};
		}
		double t = (age + partialTicks) / 20.0;
		double sum = 0.0;
		for (Staging.Shake s : reel.shakes()) {
			float left = 1.0F - (age + partialTicks - s.start()) / s.ticks();
			if (left > 0.0F && left <= 1.0F) {
				double now = s.strength() * left * left;
				sum += now * now;
			}
		}
		double s = Math.sqrt(sum), slow = s * s;
		double yaw = s * (0.8 * noise(12.1 * t, 4) + 0.7 * noise(5.3 * t, 5)) + slow * 0.8 * noise(1.9 * t, 6);
		double pitch = s * (0.95 * noise(13.0 * t, 1) + 0.8 * noise(6.1 * t, 2)) + slow * 1.1 * noise(2.3 * t, 3);
		Staging.Shot now = shot();
		if (now != null && HANDHELD.contains(now.kind())) {
			yaw += SWAY * noise(0.45 * t, 7);
			pitch += SWAY * 0.7 * noise(0.6 * t, 8);
		}
		return new float[] {(float)yaw * allowed, (float)pitch * allowed};
	}

	/** Smooth noise along a line, about -1 to 1 (gradient noise). */
	private static double noise(double t, int seed) {
		long i = Mth.lfloor(t);
		double f = t - i, a = slope(i, seed) * f, b = slope(i + 1, seed) * (f - 1.0);
		return 2.0 * (a + (b - a) * f * f * f * (f * (f * 6.0 - 15.0) + 10.0));
	}

	private static double slope(long i, int seed) {
		long h = i * -7046029254386353131L + seed * -4417276706812531889L;
		h = (h ^ h >>> 30) * -4658895280553007687L;
		h = (h ^ h >>> 27) * -7723592293110705685L;
		return (h >>> 40) / 8388608.0 - 1.0;
	}

	/** Whether {@code entity} is left out of the picture: no part of the scene, and a monster, or stood in the way of the lens. */
	public static boolean hides(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		if (StorySceneClient.hidesSelf(entity)) {
			// (the camera gliding back into your eyes after the scene)
			return true;
		}
		if (playing() && shot() instanceof Staging.Shot now && now.kind().equals("eyes") && now.on() == entity.getId()) {
			// (seen out of their own eyes)
			return true;
		}
		if (!on() || entity == minecraft.player || !(entity instanceof LivingEntity) || reel.cast().contains(entity.getId())) {
			return false;
		}
		if (entity instanceof Enemy) {
			return true;
		}
		Vec3[] sight = StorySceneClient.sight();
		Vec3 line = sight[1].subtract(sight[0]), to = entity.getBoundingBox().getCenter().subtract(sight[0]);
		double far = line.lengthSqr(), k = far < 1.0E-6 ? 0.0 : Mth.clamp(to.dot(line) / far, 0.0, 1.0);
		return to.subtract(line.scale(k)).horizontal().lengthSqr() < LENS * LENS && k < 0.95;
	}
}
