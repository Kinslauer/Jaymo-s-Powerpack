package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.BeamCinematic;
import com.jaymospowers.client.hud.TitleCard;
import com.jaymospowers.client.sound.SceneMusic;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterScenes;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Z Fighter's scene shots ({@link ZFighterScenes}) on your own game. Neither ever takes your feet: you walk on through
 * both.
 * <ul>
 * <li><b>A sense:</b> your view drifts toward the power (further for a bigger one, at most {@link #SENSE_TURN} degrees)
 * and back, a faint roll of ki comes in from that side and a low thrum sounds. A miss sounds too, thinner, and the view
 * stays where it is.</li>
 * <li><b>An arrival:</b> bars slide in, the view swings to the foe as he comes in, his name comes up on the card and his
 * music starts. Three fresh steps (any movement key) break out of it: the view is yours again where it was looking and
 * the bars go, and the name and the music play on (Andy's X10 note).</li>
 * </ul>
 * A beam battle's film has the camera first; these wait under it.
 */
public final class ZFighterScenesClient {
	/** A sense: how long the glance lasts (ticks), and how far the view turns at most (degrees, for the strongest power). */
	static final int SENSE_TICKS = 34;
	static final float SENSE_TURN = 40.0F, SENSE_TURN_LEAST = 12.0F;
	/** An arrival: how long the view holds on him (ticks), how long it takes to swing there, and the steps that break out. */
	static final int ARRIVAL_TICKS = 70, SWING_TICKS = 14, BREAK_STEPS = 3;
	/** A glance to someone (a friend running in): how long it lasts, there and back (ticks). */
	static final int GLANCE_TICKS = 36;
	/** Once round a spot: how long it takes (ticks), and how high over it the camera rides (blocks). */
	static final int ORBIT_TICKS = 140;
	static final double ORBIT_UP = 2.2;
	/** A long shot from behind someone: how far behind and how high the camera starts, and how much further it draws back. */
	/** The dragon rising: how long the tilt takes (ticks), and how far back and up from you the camera stands. */
	static final int RISE_TICKS = 150;
	static final double RISE_BACK = 9.0, RISE_UP = 2.5;
	static final double VISTA_BACK = 3.0, VISTA_UP = 1.2, VISTA_PULL = 9.0, VISTA_RISE = 2.5;
	/** The colour draining from the edges: how long (ticks), how deep it reaches (share of the screen), in how many bands. */
	static final int DREAD_TICKS = 80, DREAD_BANDS = 10;
	static final float DREAD_DEPTH = 0.22F;
	/** The name card's timing (ticks). */
	static final int CARD_IN = 10, CARD_STAY = 70, CARD_OUT = 25;
	/** Each bar's height (share of the screen) and how fast it slides (share a tick). */
	static final float BAR = 0.1F, BAR_EASE = 0.25F;
	/** The ki that rolls in on a sense: motes, how far out they start (blocks), their colour. */
	static final int ROLL_MOTES = 14;
	static final double ROLL_FAR = 7.0;
	static final int ROLL_COLOR = 0xFFF2C8;

	/** The sense running: ticks in, its turn (yaw, pitch offsets at full) and whether it was felt. */
	private static int sense = -1;
	private static float senseYaw, sensePitch;
	/** The arrival running: ticks in (-1 = none), the foe, where he lands, the steps taken, the keys down last tick. */
	private static int arrival = -1, foe = -1, steps;
	/** How long his name (and so his music) stays up yet (ticks): it outlasts a shot broken early. */
	private static int named;
	/** The arrival shot is a glance only ({@link ZFighterScenes#GLANCE}): no bars, no name, shorter, and the view comes back. */
	private static boolean quiet;
	private static Vec3 land = Vec3.ZERO;
	/** How long the glance runs (ticks): a friend's is short, a look at a place as long as the shot says. */
	private static int glanceTicks = GLANCE_TICKS;
	/** The look is through a spyglass (ringed in black). */
	private static boolean scoped;
	/** Once round a spot: ticks in (-1 = none), the spot, the radius, the steps that break out. */
	private static int orbit = -1;
	private static Vec3 orbitAt = Vec3.ZERO;
	private static float orbitRadius;
	/** A long shot: ticks in (-1 = none), how long it holds, who it's behind, where he stood. */
	private static int vista = -1, vistaTicks, vistaWho = -1;
	private static Vec3 vistaAt = Vec3.ZERO;
	/** Low and still: ticks in (-1 = none), how long it holds, who it looks up at, where the camera stands. */
	private static int low = -1, lowTicks, lowWho = -1;
	private static Vec3 lowAt = Vec3.ZERO;
	/** The dragon rising (the wish orbs): ticks in (-1 = none), the foot of it, how tall it rises. */
	private static int rise = -1;
	private static Vec3 riseAt = Vec3.ZERO;
	private static float riseHeight;
	/** A blur of white: ticks left, and how long it was. */
	private static int white, whiteTicks;
	/** The colour draining: ticks left. */
	private static int dread;
	/** Coming to: ticks left of the black, and how long it was. */
	private static int black, blackTicks;
	private static boolean movingBefore;
	private static float bars, barsO;
	/** The view the camera last gave (yaw, pitch), handed back to you when a shot lets go. */
	private static float lastYaw, lastPitch;

	private ZFighterScenesClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(ZFighterScenes.Shot.TYPE, (shot, context) -> start(context.client(), shot));
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (!minecraft.isPaused()) {
				tick(minecraft);
			}
		});
		HudElementRegistry.addLast(JaymosPowers.id("zfighter_scene_bars"), (HudElement)ZFighterScenesClient::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			sense = -1;
			arrival = -1;
			orbit = -1;
			vista = -1;
			low = -1;
			rise = -1;
			white = 0;
			ZFighterRiteSky.stop();
			ZFighterDragonSky.stop();
			dread = 0;
			black = 0;
			named = 0;
			com.jaymospowers.client.LockOnClient.PARLEY.clear();
			bars = 0.0F;
			barsO = 0.0F;
		});
	}

	private static void start(Minecraft minecraft, ZFighterScenes.Shot shot) {
		LocalPlayer self = minecraft.player;
		if (self == null) {
			return;
		}
		Vec3 at = new Vec3(shot.x(), shot.y(), shot.z());
		switch (shot.kind()) {
			case ZFighterScenes.SENSE -> {
				float s = shot.strength();
				Vec3 to = at.subtract(self.getEyePosition());
				float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
				float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
				float reach = Mth.lerp(s, SENSE_TURN_LEAST, SENSE_TURN);
				// toward it, only so far: a glance, not a turn
				senseYaw = Mth.clamp(Mth.wrapDegrees(yaw - self.getYRot()), -reach, reach);
				sensePitch = Mth.clamp(pitch - self.getXRot(), -reach * 0.5F, reach * 0.5F);
				sense = arrival >= 0 ? -1 : 0;
				roll(minecraft, self, to, s);
				sound(minecraft, SoundEvents.BEACON_AMBIENT, 0.35F + 0.5F * s, 0.5F);
				sound(minecraft, SoundEvents.WARDEN_HEARTBEAT, 0.25F + 0.45F * s, 0.7F);
			}
			case ZFighterScenes.WORDS -> {
				if (shot.strength() > 0.0F) {
					com.jaymospowers.client.LockOnClient.PARLEY.add(shot.entity());
				} else {
					com.jaymospowers.client.LockOnClient.PARLEY.remove(shot.entity());
				}
			}
			case ZFighterScenes.SENSE_MISS -> sound(minecraft, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.25F, 0.5F);
			case ZFighterScenes.LOOK, ZFighterScenes.SCOPE -> {
				// drawn to a place a while (a master's arm, a light far off, a spyglass), and given back
				arrival = 0;
				quiet = true;
				scoped = shot.kind() == ZFighterScenes.SCOPE;
				glanceTicks = Math.max(10, Math.round(shot.strength()));
				sense = -1;
				foe = -1;
				land = at.subtract(0.0, 1.5, 0.0);
				steps = 0;
				movingBefore = moving(minecraft);
				lastYaw = self.getYRot();
				lastPitch = self.getXRot();
			}
			case ZFighterScenes.ORBIT -> {
				orbit = 0;
				orbitAt = at;
				orbitRadius = Math.max(2.0F, shot.strength());
				steps = 0;
				movingBefore = moving(minecraft);
			}
			case ZFighterScenes.VISTA -> {
				vista = 0;
				vistaTicks = Math.max(20, Math.round(shot.strength()));
				vistaWho = shot.entity();
				vistaAt = at;
				steps = 0;
				movingBefore = moving(minecraft);
				// the wind off the edge
				sound(minecraft, SoundEvents.ELYTRA_FLYING, 0.35F, 0.55F);
			}
			case ZFighterScenes.LOW -> {
				low = 0;
				lowTicks = Math.max(20, Math.round(shot.strength()));
				lowWho = shot.entity();
				lowAt = at;
				steps = 0;
				movingBefore = moving(minecraft);
			}
			case ZFighterScenes.RISE -> {
				rise = 0;
				riseAt = at;
				riseHeight = Math.max(4.0F, shot.strength());
				steps = 0;
				movingBefore = moving(minecraft);
			}
			case ZFighterScenes.SKY -> ZFighterDragonSky.start(Math.round(shot.strength()));
			case ZFighterScenes.WHITE -> {
				whiteTicks = Math.max(4, Math.round(shot.strength()));
				white = whiteTicks;
				sound(minecraft, SoundEvents.AMETHYST_BLOCK_RESONATE, 0.5F, 1.6F);
			}
			case ZFighterScenes.NIGHT -> ZFighterRiteSky.start(minecraft, Math.round(shot.strength()));
			// (on the Tinkerer's table) the world dull and far, his humming clear
			case ZFighterScenes.MUFFLE -> com.jaymospowers.client.wounds.BlackoutHush.muffle(Math.round(shot.strength()));
			case ZFighterScenes.WAKE -> {
				blackTicks = Math.max(1, Math.round(shot.strength()));
				black = blackTicks;
				// a slow breath in the dark
				sound(minecraft, SoundEvents.WARDEN_HEARTBEAT, 0.35F, 0.6F);
			}
			case ZFighterScenes.DREAD -> {
				dread = DREAD_TICKS;
				sound(minecraft, SoundEvents.WARDEN_HEARTBEAT, 0.6F, 0.5F);
			}
			case ZFighterScenes.GLANCE -> {
				// a friend running in: the view swings to them and back, nothing else
				if (arrival < 0) {
					arrival = 0;
					quiet = true;
					scoped = false;
					glanceTicks = GLANCE_TICKS;
					sense = -1;
					foe = shot.entity();
					land = at;
					steps = 0;
					movingBefore = moving(minecraft);
					lastYaw = self.getYRot();
					lastPitch = self.getXRot();
				}
			}
			case ZFighterScenes.ARRIVAL -> {
				arrival = 0;
				quiet = false;
				scoped = false;
				sense = -1;
				foe = shot.entity();
				land = at;
				steps = 0;
				movingBefore = moving(minecraft);
				lastYaw = self.getYRot();
				lastPitch = self.getXRot();
				named = CARD_IN + CARD_STAY;
				TitleCard.setTimes(CARD_IN, CARD_STAY, CARD_OUT);
				TitleCard.setSubtitle(Component.translatable("scene.jaymospowers.zfighter_arrival"));
				TitleCard.setTitle(shot.name());
			}
			default -> {
			}
		}
	}

	/** A faint roll of ki from the power's side, washing past you. */
	private static void roll(Minecraft minecraft, LocalPlayer self, Vec3 to, float strength) {
		if (minecraft.level == null || to.lengthSqr() < 1.0E-4) {
			return;
		}
		Vec3 way = to.normalize();
		Vec3 eye = self.getEyePosition();
		int motes = Math.max(4, Math.round(ROLL_MOTES * strength));
		for (int i = 0; i < motes; i++) {
			Vec3 from = eye.add(way.scale(ROLL_FAR)).add((self.getRandom().nextDouble() - 0.5) * 3.0,
				(self.getRandom().nextDouble() - 0.5) * 2.0, (self.getRandom().nextDouble() - 0.5) * 3.0);
			Vec3 drift = way.scale(-0.35 - 0.15 * self.getRandom().nextDouble());
			minecraft.level.addParticle(MagicFx.mote(ROLL_COLOR, 0.5F + 0.4F * strength), from.x, from.y, from.z, drift.x, drift.y, drift.z);
		}
	}

	private static void sound(Minecraft minecraft, SoundEvent event, float volume, float pitch) {
		minecraft.getSoundManager().play(SimpleSoundInstance.forUI(event, pitch, volume));
	}

	private static boolean moving(Minecraft minecraft) {
		for (KeyMapping key : new KeyMapping[] {minecraft.options.keyUp, minecraft.options.keyDown, minecraft.options.keyLeft,
			minecraft.options.keyRight, minecraft.options.keyJump}) {
			if (key.isDown()) {
				return true;
			}
		}
		return false;
	}

	private static void tick(Minecraft minecraft) {
		barsO = bars;
		LocalPlayer self = minecraft.player;
		// the skip key, or a Films setting that leaves out shots of what you only see, breaks out of a scene shot as three steps
		// would (Andy's accessibility picks, 2026-12-19)
		if ((arrival >= 0 || orbit >= 0 || vista >= 0 || low >= 0 || rise >= 0)
			&& (com.jaymospowers.client.FilmPrefs.skipped() || !com.jaymospowers.client.FilmPrefs.allows(false))) {
			steps = BREAK_STEPS;
		}
		if (sense >= 0 && ++sense >= SENSE_TICKS) {
			sense = -1;
		}
		boolean up = false;
		if (arrival >= 0) {
			boolean now = moving(minecraft);
			if (now && !movingBefore) {
				steps++;
			}
			movingBefore = now;
			Entity it = self == null || minecraft.level == null ? null : minecraft.level.getEntity(foe);
			if (self == null || !self.isAlive() || steps >= BREAK_STEPS || ++arrival >= (quiet ? glanceTicks : ARRIVAL_TICKS) || it != null && !it.isAlive()) {
				// the view is yours again, looking where the shot left it (a glance gives it back as it was)
				if (self != null && !quiet) {
					self.setYRot(lastYaw);
					self.setYHeadRot(lastYaw);
					self.setXRot(Mth.clamp(lastPitch, -90.0F, 90.0F));
				}
				arrival = -1;
				scoped = false;
			} else {
				up = !quiet;
			}
		}
		if (orbit >= 0) {
			boolean now = moving(minecraft);
			if (now && !movingBefore) {
				steps++;
			}
			movingBefore = now;
			if (self == null || !self.isAlive() || steps >= BREAK_STEPS || ++orbit >= ORBIT_TICKS) {
				orbit = -1;
			} else {
				up = true;
			}
		}
		if (vista >= 0) {
			boolean now = moving(minecraft);
			if (now && !movingBefore) {
				steps++;
			}
			movingBefore = now;
			if (self == null || !self.isAlive() || steps >= BREAK_STEPS || ++vista >= vistaTicks) {
				vista = -1;
			} else {
				up = true;
			}
		}
		if (low >= 0) {
			boolean now = moving(minecraft);
			if (now && !movingBefore) {
				steps++;
			}
			movingBefore = now;
			if (self == null || !self.isAlive() || steps >= BREAK_STEPS || ++low >= lowTicks) {
				low = -1;
			} else {
				up = true;
			}
		}
		if (rise >= 0) {
			boolean now = moving(minecraft);
			if (now && !movingBefore) {
				steps++;
			}
			movingBefore = now;
			if (self == null || !self.isAlive() || steps >= BREAK_STEPS || ++rise >= RISE_TICKS) {
				rise = -1;
			} else {
				up = true;
			}
		}
		ZFighterDragonSky.tick();
		if (white > 0) {
			white--;
		}
		if (ZFighterRiteSky.tick(minecraft)) {
			// (the rite's dawn has been held: a breath of black hides the real sky coming back)
			blackTicks = 24;
			black = blackTicks;
		}
		if (dread > 0) {
			dread--;
		}
		if (black > 0) {
			black--;
		}
		// his music comes in with the bars and lingers on after them, whatever broke the shot
		if (named > 0) {
			named--;
		}
		SceneMusic.scene("zfighter_arrival", up || named > 0);
		bars += ((up ? 1.0F : 0.0F) - bars) * BAR_EASE;
		if (!up && bars < 0.01F) {
			bars = 0.0F;
		}
	}

	/** The view this frame ({yaw, pitch}), or null when no shot has it. */
	public static float @Nullable [] view(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (self == null || BeamCinematic.running() || minecraft.getCameraEntity() != self) {
			return null;
		}
		float yaw = self.getViewYRot(partialTicks), pitch = self.getViewXRot(partialTicks);
		if (arrival >= 0) {
			Entity it = minecraft.level == null ? null : minecraft.level.getEntity(foe);
			Vec3 at = it != null ? it.getPosition(partialTicks).add(0.0, it.getBbHeight() * 0.8, 0.0) : land.add(0.0, 1.5, 0.0);
			Vec3 to = at.subtract(self.getEyePosition(partialTicks));
			float wantYaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			float wantPitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
			float k = quiet ? smooth(Mth.sin((arrival + partialTicks) / glanceTicks * Mth.PI) * 1.6F)
				: smooth((arrival + partialTicks) / SWING_TICKS);
			lastYaw = yaw + Mth.wrapDegrees(wantYaw - yaw) * k;
			lastPitch = Mth.lerp(k, pitch, Mth.clamp(wantPitch, -70.0F, 70.0F));
			return new float[] {lastYaw, lastPitch};
		}
		if (sense >= 0) {
			// out and back: a glance
			float k = Mth.sin((sense + partialTicks) / SENSE_TICKS * Mth.PI);
			k = smooth(k);
			return new float[] {yaw + senseYaw * k, pitch + sensePitch * k};
		}
		return null;
	}

	/**
	 * Where the camera is this frame when it goes round a spot ({x, y, z, yaw, pitch}), or null. Once round, beginning
	 * behind you, looking in at the spot the whole way.
	 */
	public static double @Nullable [] orbit(Minecraft minecraft, float partialTicks) {
		LocalPlayer self = minecraft.player;
		if (self != null && vista >= 0 && !BeamCinematic.running() && minecraft.getCameraEntity() == self) {
			return vista(minecraft, partialTicks);
		}
		if (self != null && low >= 0 && !BeamCinematic.running() && minecraft.getCameraEntity() == self) {
			return low(minecraft, partialTicks);
		}
		if (self != null && rise >= 0 && !BeamCinematic.running() && minecraft.getCameraEntity() == self) {
			return rise(self, partialTicks);
		}
		if (orbit < 0 || self == null || BeamCinematic.running() || minecraft.getCameraEntity() != self) {
			return null;
		}
		Vec3 from = self.getEyePosition(partialTicks).subtract(orbitAt);
		double start = Math.atan2(from.z, from.x);
		double angle = start + Math.PI * 2.0 * smooth((orbit + partialTicks) / ORBIT_TICKS);
		double x = orbitAt.x + Math.cos(angle) * orbitRadius, y = orbitAt.y + ORBIT_UP, z = orbitAt.z + Math.sin(angle) * orbitRadius;
		Vec3 to = orbitAt.subtract(x, y, z);
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
		return new double[] {x, y, z, yaw, pitch};
	}

	/** The long shot this frame: behind him, drawing back and up, looking out over his shoulder and down to the land. */
	private static double[] vista(Minecraft minecraft, float partialTicks) {
		Entity who = minecraft.level == null ? null : minecraft.level.getEntity(vistaWho);
		Vec3 at = who != null ? who.getPosition(partialTicks) : vistaAt;
		float yaw = who != null ? who.getYRot() : 0.0F;
		Vec3 out = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(yaw * Mth.DEG_TO_RAD));
		float k = smooth((vista + partialTicks) / vistaTicks);
		Vec3 eye = at.subtract(out.scale(VISTA_BACK + VISTA_PULL * k)).add(0.0, VISTA_UP + VISTA_RISE * k, 0.0);
		Vec3 to = at.add(out.scale(40.0)).add(0.0, -10.0, 0.0).subtract(eye);
		float camYaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
		return new double[] {eye.x, eye.y, eye.z, camYaw, pitch};
	}

	/** Low and still this frame: the camera where it was set, looking up at his head as he stands or rises. */
	private static double[] low(Minecraft minecraft, float partialTicks) {
		Entity who = minecraft.level == null ? null : minecraft.level.getEntity(lowWho);
		Vec3 at = who != null ? who.getPosition(partialTicks).add(0.0, who.getBbHeight() * 0.85, 0.0) : lowAt.add(0.0, 2.0, 0.0);
		Vec3 to = at.subtract(lowAt);
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
		return new double[] {lowAt.x, lowAt.y, lowAt.z, yaw, pitch};
	}

	/**
	 * The long shot of the dragon rising this frame: the camera stands back behind you and above, away from its foot, and
	 * tilts slowly up its length from near the ground to its head.
	 */
	private static double[] rise(LocalPlayer self, float partialTicks) {
		Vec3 you = self.getPosition(partialTicks);
		Vec3 out = you.subtract(riseAt).multiply(1.0, 0.0, 1.0);
		out = out.lengthSqr() < 1.0E-4 ? new Vec3(0.0, 0.0, 1.0) : out.normalize();
		Vec3 eye = you.add(out.scale(RISE_BACK)).add(0.0, RISE_UP, 0.0);
		float k = smooth((rise + partialTicks) / RISE_TICKS);
		Vec3 to = riseAt.add(0.0, 2.0 + (riseHeight - 2.0) * k, 0.0).subtract(eye);
		float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float pitch = (float)-(Mth.atan2(to.y, Math.sqrt(to.x * to.x + to.z * to.z)) * Mth.RAD_TO_DEG);
		return new double[] {eye.x, eye.y, eye.z, yaw, Mth.clamp(pitch, -85.0F, 85.0F)};
	}

	private static float smooth(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		if (scoped && arrival >= 0) {
			// through a spyglass: black round a circle in the middle
			int r = Math.round(Math.min(width, height) * 0.42F);
			int cx = width / 2, cy = height / 2;
			graphics.fill(0, 0, width, Math.max(0, cy - r), 0xFF000000);
			graphics.fill(0, Math.min(height, cy + r), width, height, 0xFF000000);
			for (int y = Math.max(0, cy - r); y < Math.min(height, cy + r); y++) {
				int half = (int)Math.round(Math.sqrt(Math.max(0.0, (double)r * r - (double)(y - cy) * (y - cy))));
				graphics.fill(0, y, Math.max(0, cx - half), y + 1, 0xFF000000);
				graphics.fill(Math.min(width, cx + half), y, width, y + 1, 0xFF000000);
			}
		}
		if (white > 0) {
			// white, quickly, then fading back over the rest
			float t = whiteTicks - white + delta.getGameTimeDeltaPartialTick(false);
			float rise = whiteTicks * 0.2F;
			float k = t < rise ? t / rise : 1.0F - (t - rise) / (whiteTicks - rise);
			graphics.fill(0, 0, width, height, Math.round(255 * Mth.clamp(k, 0.0F, 1.0F)) << 24 | 0xFFFFFF);
		}
		if (black > 0) {
			// black, the last third of it fading back to the world
			float fade = blackTicks / 3.0F;
			float k = black >= fade ? 1.0F : Mth.clamp((black - delta.getGameTimeDeltaPartialTick(false)) / fade, 0.0F, 1.0F);
			graphics.fill(0, 0, width, height, Math.round(255 * k) << 24);
		}
		if (dread > 0) {
			// the colour drains in from the edges and back: grey bands, deepest at the rim
			float k = Mth.sin((float)dread / DREAD_TICKS * Mth.PI);
			int depthX = Math.round(width * DREAD_DEPTH), depthY = Math.round(height * DREAD_DEPTH);
			for (int band = 0; band < DREAD_BANDS; band++) {
				int alpha = Math.round(150 * k * (1.0F - (float)band / DREAD_BANDS));
				int color = alpha << 24 | 0x6E6E6E;
				int x0 = depthX * band / DREAD_BANDS, x1 = depthX * (band + 1) / DREAD_BANDS;
				int y0 = depthY * band / DREAD_BANDS, y1 = depthY * (band + 1) / DREAD_BANDS;
				graphics.fill(x0, y0, x1, height - y0, color);
				graphics.fill(width - x1, y0, width - x0, height - y0, color);
				graphics.fill(x1, y0, width - x1, y1, color);
				graphics.fill(x1, height - y1, width - x1, height - y0, color);
			}
		}
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		if (shown <= 0.0F) {
			return;
		}
		int bar = Math.round(height * BAR * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}

}
