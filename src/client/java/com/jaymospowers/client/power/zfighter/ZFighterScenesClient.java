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
			case ZFighterScenes.GLANCE -> {
				// a friend running in: the view swings to them and back, nothing else
				if (arrival < 0) {
					arrival = 0;
					quiet = true;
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
			if (self == null || !self.isAlive() || steps >= BREAK_STEPS || ++arrival >= (quiet ? GLANCE_TICKS : ARRIVAL_TICKS) || it != null && !it.isAlive()) {
				// the view is yours again, looking where the shot left it (a glance gives it back as it was)
				if (self != null && !quiet) {
					self.setYRot(lastYaw);
					self.setYHeadRot(lastYaw);
					self.setXRot(Mth.clamp(lastPitch, -90.0F, 90.0F));
				}
				arrival = -1;
			} else {
				up = !quiet;
			}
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
			float k = quiet ? smooth(Mth.sin((arrival + partialTicks) / GLANCE_TICKS * Mth.PI) * 1.6F)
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

	private static float smooth(float k) {
		k = Mth.clamp(k, 0.0F, 1.0F);
		return k * k * (3.0F - 2.0F * k);
	}

	private static void render(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float shown = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), barsO, bars);
		if (shown <= 0.0F) {
			return;
		}
		int width = graphics.guiWidth(), height = graphics.guiHeight();
		int bar = Math.round(height * BAR * shown);
		graphics.fill(0, 0, width, bar, 0xFF000000);
		graphics.fill(0, height - bar, width, height, 0xFF000000);
	}

}
