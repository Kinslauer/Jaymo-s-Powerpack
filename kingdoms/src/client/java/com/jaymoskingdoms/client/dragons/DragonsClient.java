package com.jaymoskingdoms.client.dragons;

import com.jaymoskingdoms.client.hud.HudStyle;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.equestrian.FreeReinClient;
import com.jaymoskingdoms.client.hud.HudZones;
import com.jaymoskingdoms.dragons.DragonBreath;
import com.jaymoskingdoms.dragons.Dragons;
import com.jaymoskingdoms.dragons.SaintsArt;
import com.jaymoskingdoms.dragons.WindDragon;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.137) The dragons on the client ({@link Dragons}): their renderers ({@link WindDragonRenderer}); flying a ridden
 * dragon (the rider's client moves it, as with the bat horse's flight in {@code MythicMountsClient}, with the free-rein
 * camera); the breath key; and the HUD (bottom right, right of the hotbar, in Equestrian's place and style): the
 * dragon's stamina while you ride it, and its trust while you're winning it over (only you see it).
 * <p>
 * Flight: Space takes off from the ground and climbs; W flies where you look (the camera under free rein) and keeps its
 * momentum; let go and it glides, sinking slowly; S brakes to a hover; Shift dives (in the air it doesn't dismount,
 * {@code DragonDiveInputMixin}; on the ground it does). An exhausted dragon can only glide down.
 * <p>
 * The breath key is R by default, the same as Jaymo's Powers' first ability key: it's polled (not clicked) so it works
 * whichever mapping the game hands the key to; with a power, R in the saddle also fires the ability (rebind one of
 * them to keep them apart).
 */
public final class DragonsClient {
	/** Climb per tick holding Space, the fastest climb; the hop that takes it off the ground. */
	static final double LIFT = 0.07, MAX_CLIMB = 0.55, TAKE_OFF = 0.75;
	/** Thrust per tick holding W (along the look), the top speed, the top speed diving. */
	static final double THRUST = 0.06, CRUISE = 1.0, MAX_DIVE_SPEED = 1.6;
	/** Gliding: how fast it sinks and the most it sinks; how much way it loses a tick without W. */
	static final double SINK = 0.02, MAX_SINK = 0.3, GLIDE_DRAG = 0.992;
	/** S: the brake (share of speed kept a tick) and the hover's damping of any rise or fall. */
	static final double BRAKE = 0.88, HOVER_DAMP = 0.8;
	/** Shift: how hard it dives and the fastest fall. */
	static final double DIVE = 0.09, MAX_DIVE = 1.4;
	/** Exhausted, it can't keep height: it sinks at least this fast. */
	static final double EXHAUSTED_SINK = 0.15;
	/**
	 * Vanilla's air drag on a mount's motion each tick (horizontal, vertical): the flight undoes it, so the dragon keeps
	 * the momentum it's given.
	 */
	static final double AIR_DRAG = 0.91, AIR_DRAG_Y = 0.98;
	/** The trust meter shows for a dragon this near. */
	static final double TRUST_RANGE = 24.0;
	static final int BAR_WIDTH = 64, CHIP = 20;
	/** The species' shadows (blocks). */
	static final float NOTUS_SHADOW = 2.0F, BOREAS_SHADOW = 1.8F, ZEPHYRUS_SHADOW = 1.8F, EURUS_SHADOW = 1.6F, AEOLUS_SHADOW = 5.0F;
	/** (0.7.326) How big the Fire Dragon model is drawn for each: its back under the riders' seats. */
	static final float NOTUS_SCALE = 0.53F, BOREAS_SCALE = 0.45F;
	/** (0.7.329) How big the Kintsugi wyvern is drawn for each (it stands 7.9 blocks, 25 across the wings), and how far it reaches from its middle at full size. */
	static final float EURUS_SCALE = 0.28F, AEOLUS_SCALE = 0.75F, KINTSUGI_REACH = 16.5F;
	/**
	 * The lesser dragons on Saint's Dragons' own models ({@code docs/SaintsDragons-Plan.md}): shadow, how big Saint's model is
	 * drawn (our body's width over Saint's, so it fills the body we gave it), and how far it reaches from its middle (its
	 * head and tail: Atroxiia's serpent tail and Varasuchus's are long).
	 */
	static final float STEGONAUT_SHADOW = 2.25F, STEGONAUT_SCALE = 1.0F, STEGONAUT_REACH = 4.6F;
	static final float ZEPHYRUS_SCALE = 0.65F, ZEPHYRUS_REACH = 11.0F;
	static final float ATROXIIA_SHADOW = 2.0F, ATROXIIA_SCALE = 0.94F, ATROXIIA_REACH = 17.5F;
	static final float VARASUCHUS_SHADOW = 2.4F, VARASUCHUS_SCALE = 0.89F, VARASUCHUS_REACH = 13.5F;
	/** Ignivorus, the Nether's fire dragon on Saint's model: shadow, drawn size, reach (its tail, 23 blocks back at full size). */
	static final float IGNIVORUS_SHADOW = 3.6F, IGNIVORUS_SCALE = 0.55F, IGNIVORUS_REACH = 23.5F;
	/** Raevyx, the storm flyer on Saint's model at its own size: shadow, drawn size, reach (its wings and tail). */
	static final float RAEVYX_SHADOW = 2.4F, RAEVYX_SCALE = 1.0F, RAEVYX_REACH = 16.0F;
	/** (0.7.522) Aetherion, the star dragon: shadow, drawn size, reach (its wings: about 17 blocks across). */
	static final float AETHERION_SHADOW = 2.8F, AETHERION_SCALE = 1.25F, AETHERION_REACH = 13.5F;
	/** The Aether Dragon: shadow, drawn size (the mod's model as it came: about 18 blocks across its wings), reach. */
	static final float AETHER_DRAGON_SHADOW = 2.8F, AETHER_DRAGON_SCALE = 1.0F, AETHER_DRAGON_REACH = 10.0F;
	static final int STAMINA_COLOR = 0xFF9A3A, LOW_COLOR = 0xFFD45A, EXHAUSTED_COLOR = 0xE04040, TRUST_COLOR = 0xFFC86A;

	private static @Nullable KeyMapping breathKey, biteKey;
	/** Whether the bite key was down last tick (a bite is sent on the press). */
	private static boolean biteWasDown;
	/** Sprint flight (after Dragonforge): thrust and top speed while the rider holds sprint aloft. */
	static final double SPRINT_THRUST = 1.6, SPRINT_TOP = 1.45;
	static final int MARK_READY = 0xE0E0E0, MARK_COOLING = 0x606060;

	private DragonsClient() {
	}

	public static void register() {
		// both nyxaris' Fire Dragon, drawn and animated by GeckoLib, down to each one's size: Notus's back as high as its
		// saddle, Boreas smaller
		EntityRenderers.register(Dragons.NOTUS_DRAGON, c -> new FireDragonRenderer<>(c, "notus", NOTUS_SHADOW, NOTUS_SCALE));
		EntityRenderers.register(Dragons.BOREAS_DRAGON, c -> new FireDragonRenderer<>(c, "boreas", BOREAS_SHADOW, BOREAS_SCALE));
		// Saint's own Sylvestria, down to Zephyrus's length
		EntityRenderers.register(Dragons.ZEPHYRUS_DRAGON, c -> new SaintsDragonRenderer<>(c, SaintsArt.SYLVESTRIA, ZEPHYRUS_SHADOW, ZEPHYRUS_SCALE,
			ZEPHYRUS_REACH));
		// (0.7.329) both eanncrod's Kintsugi wyvern: Eurus small enough to ride, Aeolus vast
		EntityRenderers.register(Dragons.EURUS_DRAGON, c -> new WindDragonRenderer<>(c, "eurus", new KintsugiDragonModel(), EURUS_SHADOW, EURUS_SCALE,
			KINTSUGI_REACH).wings("kintsugi", true).ownDeath());
		EntityRenderers.register(Dragons.AEOLUS_DRAGON, c -> new WindDragonRenderer<>(c, "aeolus", new KintsugiDragonModel(), AEOLUS_SHADOW, AEOLUS_SCALE,
			KINTSUGI_REACH).wings("kintsugi", true).ownDeath());
		// Saint's Dragons' own Stegonaut, Atroxiia and Varasuchus (Leon Saint's art, used with his permission), by GeckoLib
		EntityRenderers.register(Dragons.STEGONAUT_DRAGON, c -> new SaintsDragonRenderer<>(c, SaintsArt.STEGONAUT, STEGONAUT_SHADOW, STEGONAUT_SCALE,
			STEGONAUT_REACH));
		EntityRenderers.register(Dragons.ATROXIIA_DRAGON, c -> new SaintsDragonRenderer<>(c, SaintsArt.ATROXIIA, ATROXIIA_SHADOW, ATROXIIA_SCALE,
			ATROXIIA_REACH));
		EntityRenderers.register(Dragons.VARASUCHUS_DRAGON, c -> new SaintsDragonRenderer<>(c, SaintsArt.VARASUCHUS, VARASUCHUS_SHADOW,
			VARASUCHUS_SCALE, VARASUCHUS_REACH));
		// Ignivorus: Saint's own too, at 0.55 of its size (our body is 4.4 wide, Saint's 8)
		EntityRenderers.register(Dragons.IGNIVORUS_DRAGON, c -> new SaintsDragonRenderer<>(c, SaintsArt.IGNIVORUS, IGNIVORUS_SHADOW, IGNIVORUS_SCALE,
			IGNIVORUS_REACH));
		EntityRenderers.register(Dragons.RAEVYX_DRAGON, c -> new SaintsDragonRenderer<>(c, SaintsArt.RAEVYX, RAEVYX_SHADOW, RAEVYX_SCALE, RAEVYX_REACH));
		EntityRenderers.register(Dragons.AETHERION_DRAGON, c -> new AetherionDragonRenderer(c, AETHERION_SHADOW, AETHERION_SCALE, AETHERION_REACH));
		EntityRenderers.register(Dragons.AETHER_DRAGON, c -> new AetherDragonRenderer(c, AETHER_DRAGON_SHADOW, AETHER_DRAGON_SCALE, AETHER_DRAGON_REACH));
		// one category for both keys: registering it twice stops the game starting
		KeyMapping.Category category = KeyMapping.Category.register(JaymosKingdoms.id("dragons"));
		breathKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.dragon_breath", InputConstants.KEY_R, category));
		biteKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.dragon_bite", InputConstants.KEY_G, category));
		RubbleParticle.register();
		ClientTickEvents.END_CLIENT_TICK.register(DragonsClient::tick);
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, JaymosKingdoms.id("dragon"), DragonsClient::hud);
	}

	/** The dragon {@code player} rides and steers. */
	public static @Nullable WindDragon steered(@Nullable Player player) {
		return player != null && player.getVehicle() instanceof WindDragon dragon && dragon.getControllingPassenger() == player ? dragon : null;
	}

	private static boolean breathHeld(Minecraft minecraft) {
		return held(minecraft, breathKey);
	}

	private static boolean held(Minecraft minecraft, @Nullable KeyMapping mapping) {
		if (mapping == null || minecraft.gui.screen() != null) {
			return false;
		}
		if (mapping.isDown()) {
			return true;
		}
		// (polled: the key may be shared with another mod's mapping, which then gets its presses)
		InputConstants.Key key = KeyMappingHelper.getBoundKeyOf(mapping);
		return com.jaymoskingdoms.client.HeldKeys.down(key);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.level == null || minecraft.isPaused()) {
			return;
		}
		WindDragon dragon = steered(player);
		if (dragon == null) {
			return;
		}
		float yaw = FreeReinClient.on() ? FreeReinClient.yaw() : player.getYRot();
		float pitch = FreeReinClient.on() ? FreeReinClient.pitch() : player.getXRot();
		if (dragon.isTamed() && breathHeld(minecraft) && player.tickCount % 2 == 0 && ClientPlayNetworking.canSend(Dragons.Breathe.TYPE)) {
			ClientPlayNetworking.send(new Dragons.Breathe(yaw, pitch));
		}
		boolean bite = held(minecraft, biteKey);
		if (dragon.isTamed() && bite && !biteWasDown && ClientPlayNetworking.canSend(Dragons.RiderMove.TYPE)) {
			ClientPlayNetworking.send(new Dragons.RiderMove(Dragons.RiderMove.BITE));
		}
		biteWasDown = bite;
		if (dragon.isTamed() && sprinting(minecraft, dragon) && player.tickCount % 2 == 0 && ClientPlayNetworking.canSend(Dragons.RiderMove.TYPE)) {
			ClientPlayNetworking.send(new Dragons.RiderMove(Dragons.RiderMove.SPRINT));
		}
		if (dragon.swims() && dragon.isInWater() && dragon.isNoGravity()) {
			swim(minecraft, dragon, yaw, pitch);
		} else if (dragon.isNoGravity()) {
			fly(minecraft, dragon, yaw, pitch);
		}
	}

	/** (0.7.522) Swimming a ridden swimmer (Atroxiia, Varasuchus): W where you look, Space up (and out at a bank), Shift down, S brakes. */
	static final double SWIM_THRUST = 0.05, SWIM_DRAG = 0.9, SWIM_RISE = 0.05, SWIM_HOP = 0.5;

	private static void swim(Minecraft minecraft, WindDragon dragon, float yaw, float pitch) {
		boolean up = minecraft.options.keyJump.isDown();
		boolean forward = minecraft.options.keyUp.isDown();
		boolean brake = minecraft.options.keyDown.isDown();
		boolean dive = minecraft.options.keyShift.isDown();
		double top = dragon.swimSpeed() * (dragon.exhausted() ? 0.5 : 1.0);
		Vec3 m = dragon.getDeltaMovement();
		// (undo the drag its own travel put on it this tick: it keeps its way)
		double x = m.x / AIR_DRAG, y = m.y / AIR_DRAG_Y, z = m.z / AIR_DRAG;
		if (forward) {
			Vec3 look = DragonBreath.aim(yaw, pitch);
			x += look.x * SWIM_THRUST;
			y += look.y * SWIM_THRUST;
			z += look.z * SWIM_THRUST;
		} else {
			x *= SWIM_DRAG;
			y *= SWIM_DRAG;
			z *= SWIM_DRAG;
		}
		if (up) {
			y = Math.min(y + SWIM_RISE, top);
		} else if (dive) {
			y = Math.max(y - SWIM_RISE, -top);
		}
		if (brake) {
			x *= BRAKE;
			y *= BRAKE;
			z *= BRAKE;
		}
		double speed = Math.sqrt(x * x + y * y + z * z);
		if (speed > top) {
			x *= top / speed;
			y *= top / speed;
			z *= top / speed;
		}
		if (up && dragon.horizontalCollision) {
			// heaving itself out onto the bank
			y = SWIM_HOP;
		}
		dragon.setDeltaMovement(x, y, z);
	}

	/** Its rider holds sprint while it flies forward and isn't spent. */
	private static boolean sprinting(Minecraft minecraft, WindDragon dragon) {
		return com.jaymoskingdoms.client.Running.held(minecraft) && minecraft.options.keyUp.isDown() && dragon.isNoGravity() && !dragon.onGround()
			&& !dragon.isInWater() && !dragon.exhausted();
	}

	private static void fly(Minecraft minecraft, WindDragon dragon, float yaw, float pitch) {
		// (0.7.141) some fly faster for some riders (Eurus for a Wind user in a gale)
		LocalPlayer rider = minecraft.player;
		double boost = rider == null ? 1.0 : dragon.riderSpeedFactor(rider);
		boolean sprint = sprinting(minecraft, dragon);
		boolean tired = dragon.exhausted();
		boolean up = minecraft.options.keyJump.isDown() && !tired;
		boolean forward = minecraft.options.keyUp.isDown();
		boolean brake = minecraft.options.keyDown.isDown();
		boolean dive = minecraft.options.keyShift.isDown();
		Vec3 m = dragon.getDeltaMovement();
		if (dragon.onGround()) {
			if (up) {
				dragon.setDeltaMovement(m.x, TAKE_OFF, m.z);
			}
			return;
		}
		// (undo the drag the mount's own movement put on it this tick: momentum)
		double x = m.x / AIR_DRAG, y = m.y / AIR_DRAG_Y, z = m.z / AIR_DRAG;
		if (forward && !tired) {
			Vec3 look = DragonBreath.aim(yaw, pitch);
			double thrust = THRUST * boost * (sprint ? SPRINT_THRUST : 1.0);
			x += look.x * thrust;
			y += look.y * thrust;
			z += look.z * thrust;
		} else {
			x *= GLIDE_DRAG;
			z *= GLIDE_DRAG;
		}
		if (up) {
			y = Math.min(y + LIFT, MAX_CLIMB);
		}
		if (brake) {
			x *= BRAKE;
			z *= BRAKE;
			y *= HOVER_DAMP;
		} else if (dive) {
			y = Math.max(y - DIVE, -MAX_DIVE);
		} else if (!up && !forward) {
			y = Math.max(y - SINK, -MAX_SINK);
		}
		if (tired) {
			y = Math.min(y, -EXHAUSTED_SINK);
		}
		double speed = Math.sqrt(x * x + y * y + z * z), top = (dive ? MAX_DIVE_SPEED : CRUISE) * boost * (sprint ? SPRINT_TOP : 1.0);
		if (speed > top) {
			x *= top / speed;
			y *= top / speed;
			z *= top / speed;
		}
		dragon.setDeltaMovement(x, y, z);
	}

	// ---- the HUD -------------------------------------------------------------------------------------------------------

	private static void hud(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null || minecraft.gui.hud.isHidden()) {
			return;
		}
		float time = player.tickCount + delta.getGameTimeDeltaPartialTick(false);
		if (player.getVehicle() instanceof WindDragon riding) {
			float share = riding.stamina() / WindDragon.STAMINA;
			int color = riding.exhausted() ? pulse(EXHAUSTED_COLOR, 0xFFFFFF, time * 0.5F) : share < WindDragon.RECOVER / WindDragon.STAMINA ? LOW_COLOR
				: STAMINA_COLOR;
			MutableComponent label = riding.getDisplayName().copy().withColor(0xB0B0B0);
			if (riding.exhausted()) {
				label.append(Component.literal("  ")).append(Component.translatable("hud.jaymoskingdoms.dragon_exhausted").withColor(EXHAUSTED_COLOR));
			} else if (riding.isTamed() && !riding.isBaby()) {
				// the ready marks: lit when it can, dim while it's cooling down
				label.append(Component.literal("  ")).append(mark(breathKey, "hud.jaymoskingdoms.dragon_breath", true));
				label.append(Component.literal(" ")).append(mark(biteKey, "hud.jaymoskingdoms.dragon_bite", riding.biteCooldown() == 0));
				if (riding.winged()) {
					label.append(Component.literal(" ")).append(Component.translatable("hud.jaymoskingdoms.dragon_slam")
						.withColor(riding.slamCooldown() == 0 ? MARK_READY : MARK_COOLING));
				}
			}
			bar(graphics, minecraft.font, share, color, label, WindDragon.RECOVER / WindDragon.STAMINA);
			return;
		}
		WindDragon wooed = null;
		for (WindDragon dragon : player.level().getEntitiesOfClass(WindDragon.class, player.getBoundingBox().inflate(TRUST_RANGE),
			d -> !d.isTamed() && d.tamerId() == player.getId() && d.trust() > 0.0F)) {
			wooed = dragon;
		}
		if (wooed != null) {
			float share = wooed.trust() / WindDragon.TRUST_FULL;
			Component label = Component.translatable("hud.jaymoskingdoms.dragon_trust", wooed.getDisplayName()).withColor(0xB0B0B0);
			bar(graphics, minecraft.font, share, pulse(TRUST_COLOR, 0xFFFFFF, time * 0.15F), label, -1.0F);
		}
	}

	/** "[key] what", lit when {@code ready}. */
	private static Component mark(@Nullable KeyMapping key, String what, boolean ready) {
		Component name = key == null ? Component.literal("?") : key.getTranslatedKeyMessage();
		return Component.literal("[").append(name).append("] ").append(Component.translatable(what)).withColor(ready ? MARK_READY : MARK_COOLING);
	}

	/** A bar in Equestrian's place (right of the hotbar, over the powers' chips), with its label over it. */
	private static void bar(GuiGraphicsExtractor graphics, Font font, float share, int color, Component label, float mark) {
		// (HUD rework) right dock, row 41 (under the riding bar's row 40 in the stack's order); label above the bar
		int boxW = Math.max(BAR_WIDTH, font.width(label));
		int[] at = HudZones.place(HudZones.DOCK_RIGHT, "jaymoskingdoms:dragon", 41, boxW, 15);
		if (at == null) {
			return;
		}
		int x0 = at[0];
		int y = at[1] + 12;
		share = Mth.clamp(share, 0.0F, 1.0F);
		graphics.fill(x0 - 1, y - 1, x0 + BAR_WIDTH + 1, y + 3, HudStyle.PLATE);
		graphics.fill(x0, y, x0 + Mth.ceil(BAR_WIDTH * share), y + 2, 0xFF000000 | color);
		if (mark > 0.0F) {
			int markX = x0 + Math.round(BAR_WIDTH * mark);
			graphics.fill(markX, y - 1, markX + 1, y + 3, 0xFF606060);
		}
		graphics.text(font, label, x0, y - 11, 0xE0FFFFFF);
	}

	private static int pulse(int a, int b, float t) {
		float k = (Mth.sin(t) + 1.0F) * 0.5F;
		int r = (int)Mth.lerp(k, a >> 16 & 255, b >> 16 & 255), g = (int)Mth.lerp(k, a >> 8 & 255, b >> 8 & 255), bl = (int)Mth.lerp(k, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}
}
