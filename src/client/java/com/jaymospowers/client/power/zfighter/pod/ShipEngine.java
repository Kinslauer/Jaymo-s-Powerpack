package com.jaymospowers.client.power.zfighter.pod;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.client.power.zfighter.FlightClient;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodFlight;
import com.jaymospowers.power.zfighter.pod.ShipSounds;
import com.jaymospowers.power.zfighter.pod.Wayfarers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

/**
 * A ship's engine, heard and seen: three loops from every ship under way ({@code PodEntity#burn}), the works ticking over, the
 * engine and the boost, each coming up and dying away as it burns; and the fire out of its bell, longer the harder it burns.
 * Aboard, the sound is all round you; from outside it comes from the ship.
 */
public final class ShipEngine {
	/** How loud each loop gets, aboard, and how much of that is heard outside. */
	static final float HUM = 0.30F, BURN = 0.42F, ROAR = 0.62F, OUTSIDE = 1.6F;
	/** How fast a loop comes up and dies away (share a tick): the boost is there at once. */
	static final float RISE = 0.18F, RISE_ROAR = 0.5F, FALL = 0.07F;
	/** The fire: how long (blocks) with the engine on and boosted, and how wide where it leaves the bell. */
	static final float FLAME = 1.1F, FLAME_BOOST = 3.4F, FLAME_WIDE = 0.26F;
	/** A jump winding up: how loud it gets, and its pitch from the start to the leap. */
	static final float CHARGE = 0.75F, CHARGE_LOW = 0.6F, CHARGE_HIGH = 1.7F;
	private static @org.jspecify.annotations.Nullable Charge charging;
	private static final Identifier WHITE = Identifier.withDefaultNamespace("textures/block/white_concrete.png");
	private static final int LIGHT = 15728880;

	/** Every ship loaded here, and whether its loops are playing. */
	private static final Map<Entity, Boolean> SHIPS = new HashMap<>();

	private ShipEngine() {
	}

	public static void init() {
		ClientEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PodEntity || Wayfarers.ship(entity)) {
				SHIPS.put(entity, false);
			}
		});
		ClientEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			SHIPS.remove(entity);
		});
		ClientTickEvents.END_CLIENT_TICK.register(ShipEngine::tick);
	}

	/** What {@code ship}'s engine is doing ({@code PodEntity.PARKED} to {@code BOOSTING}). */
	private static int burn(Entity ship) {
		return ship instanceof PodEntity pod ? pod.burn() : Wayfarers.burn(ship);
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			SHIPS.clear();
			return;
		}
		for (Iterator<Map.Entry<Entity, Boolean>> it = SHIPS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Entity, Boolean> ship = it.next();
			Entity pod = ship.getKey();
			if (pod.isRemoved() || pod.level() != minecraft.level) {
				it.remove();
				continue;
			}
			boolean running = burn(pod) != PodEntity.PARKED;
			if (running && !ship.getValue()) {
				minecraft.getSoundManager().play(new Loop(pod, ShipSounds.HUM, PodEntity.COASTING, HUM));
				minecraft.getSoundManager().play(new Loop(pod, ShipSounds.BURN, PodEntity.BURNING, BURN));
				minecraft.getSoundManager().play(new Loop(pod, ShipSounds.ROAR, PodEntity.BOOSTING, ROAR));
			}
			ship.setValue(running);
		}
		// a jump winding up, heard aboard: it climbs as it charges
		PodFlight.State state = FlightClient.state();
		if (state != null && state.charge() > 0.02F && (charging == null || charging.isStopped())) {
			charging = new Charge();
			minecraft.getSoundManager().play(charging);
		}
	}

	/** The jump's hum, all round you: louder and higher the further it is wound up. */
	private static final class Charge extends AbstractTickableSoundInstance {
		Charge() {
			super(ShipSounds.CHARGE, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.looping = true;
			this.delay = 0;
			this.relative = true;
			this.attenuation = SoundInstance.Attenuation.NONE;
			this.volume = 0.0001F;
			this.pitch = CHARGE_LOW;
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			PodFlight.State state = FlightClient.state();
			float charge = state == null || (state.flags() & PodFlight.F_LEAP) != 0 ? 0.0F : state.charge();
			this.volume = Math.max(0.0001F, this.volume + (charge * CHARGE - this.volume) * 0.3F);
			this.pitch = CHARGE_LOW + (CHARGE_HIGH - CHARGE_LOW) * charge;
			if (charge <= 0.0F && this.volume < 0.01F) {
				this.stop();
			}
		}
	}

	/** One of the three loops, on one ship. */
	private static final class Loop extends AbstractTickableSoundInstance {
		private final Entity ship;
		private final int from;
		private final float loud;

		Loop(Entity ship, SoundEvent sound, int from, float loud) {
			super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
			this.ship = ship;
			this.from = from;
			this.loud = loud;
			this.looping = true;
			this.delay = 0;
			this.volume = 0.0001F;
			place();
		}

		private void place() {
			Minecraft minecraft = Minecraft.getInstance();
			boolean aboard = minecraft.player != null && (minecraft.player.getVehicle() == this.ship || !(this.ship instanceof PodEntity) && Wayfarers.on(minecraft.player, this.ship));
			this.relative = aboard;
			this.attenuation = aboard ? SoundInstance.Attenuation.NONE : SoundInstance.Attenuation.LINEAR;
			this.x = aboard ? 0.0 : this.ship.getX();
			this.y = aboard ? 0.0 : this.ship.getY() + 0.7;
			this.z = aboard ? 0.0 : this.ship.getZ();
		}

		@Override
		public boolean canStartSilent() {
			return true;
		}

		@Override
		public void tick() {
			int burn = this.ship.isRemoved() ? PodEntity.PARKED : burn(this.ship);
			float want = burn >= this.from ? this.loud * (this.relative ? 1.0F : OUTSIDE) : 0.0F;
			this.volume += (want - this.volume) * (want < this.volume ? FALL : this.from == PodEntity.BOOSTING ? RISE_ROAR : RISE);
			// the works run quicker the harder it burns
			float pitch = this.from == PodEntity.BOOSTING ? 1.0F : 0.92F + 0.10F * Math.max(0, burn - PodEntity.COASTING);
			this.pitch += (pitch - this.pitch) * 0.15F;
			place();
			if (burn == PodEntity.PARKED && this.volume < 0.005F) {
				this.stop();
			}
			this.volume = Math.max(0.0001F, this.volume);
		}
	}

	/**
	 * The fire out of a bell at the pose's origin, going back along -z: two layers, each four faces drawn in to a point,
	 * shaking a little. {@code burn} is 0 (out) to 1 (the engine) to 2 (boosted).
	 */
	public static void flame(SubmitNodeCollector collector, PoseStack poseStack, float burn, float time) {
		if (burn < 0.03F) {
			return;
		}
		float shake = 1.0F + 0.10F * Mth.sin(time * 2.9F) + 0.07F * Mth.sin(time * 5.3F + 1.0F);
		float lit = Math.min(1.0F, burn), over = Math.max(0.0F, burn - 1.0F);
		float length = (FLAME * lit + (FLAME_BOOST - FLAME) * over) * shake, wide = FLAME_WIDE * (0.6F + 0.4F * lit + 0.25F * over);
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			spike(buffer, pose, wide * 0.55F, length * 0.62F, 0xE0FFF2D0);
			if (!LowEndMode.on()) {
				spike(buffer, pose, wide, length, 0x70FF9A3C);
			}
		});
	}

	/** Four faces from a square {@code wide} each way from the middle to a point {@code length} back. */
	private static void spike(VertexConsumer buffer, PoseStack.Pose pose, float wide, float length, int colour) {
		float[][] c = {{-wide, -wide}, {wide, -wide}, {wide, wide}, {-wide, wide}};
		int faded = colour & 0xFFFFFF;
		for (int i = 0; i < 4; i++) {
			float[] a = c[i], b = c[(i + 1) % 4];
			// (both ways round, so it shows from either side)
			vertex(buffer, pose, a[0], a[1], 0.0F, colour);
			vertex(buffer, pose, b[0], b[1], 0.0F, colour);
			vertex(buffer, pose, 0.0F, 0.0F, -length, faded);
			vertex(buffer, pose, 0.0F, 0.0F, -length, faded);
			vertex(buffer, pose, 0.0F, 0.0F, -length, faded);
			vertex(buffer, pose, 0.0F, 0.0F, -length, faded);
			vertex(buffer, pose, b[0], b[1], 0.0F, colour);
			vertex(buffer, pose, a[0], a[1], 0.0F, colour);
		}
	}

	private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int colour) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(0.5F, 0.5F).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LIGHT)
			.setNormal(pose, 0.0F, 1.0F, 0.0F);
	}
}
