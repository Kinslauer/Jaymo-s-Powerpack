package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.Abilities;
import com.jaymoskingdoms.Absorption;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.SecondClass;
import com.jaymoskingdoms.BloodBlasts;
import com.jaymoskingdoms.Hemomancy;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.ShapeWheel;
import com.jaymoskingdoms.Spellcraft;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** (0.6.0) The classes' key: {@code J} is a Sorcerer's sigil, held their Imbue ({@link Spellcraft}, {@link com.jaymoskingdoms.player.skills.Sigils}). */
final class ClassKeys {
	/** A press of the class ability from Powers' ] wheel, waiting for the next tick (a tap of J). */
	private static boolean pressed;

	/** (The ] wheel's Class ability slot) a tap of J, as soon as the wheel has closed. */
	static void pressAbility() {
		pressed = true;
	}

	/** The class key held down by Powers' ] (its Class ability picked last on the wheel), not by J itself. */
	private static boolean wheelHeld;

	/**
	 * (Andy, 2026-12-13: "i need a way to use abilities with their shift and hold modifiers with the ] wheel") Powers' ]
	 * held down as the class key, or let go: pressed, it's a press of J, and while it's held J counts as held, so a Sorcerer's
	 * hold, Sneak and a hold, a Druid's wheel, a Hunter's senses and a Monk's Hundred Fists all work from ] as from J.
	 */
	static void holdAbility(boolean down) {
		if (down) {
			if (!wheelHeld) {
				wheelHeld = true;
				pressed = true;
			}
			imbue.setDown(true);
		} else if (wheelHeld) {
			wheelHeld = false;
			InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(imbue);
			boolean own = com.jaymoskingdoms.client.HeldKeys.down(bound);
			if (!own) {
				imbue.setDown(false);
			}
		}
	}

	private static boolean takePressed() {
		boolean was = pressed;
		pressed = false;
		return was;
	}

	private static KeyMapping imbue, growth, second;
	/** (0.7.554) A Blood Sorcerer's J is down (BloodBlasts.Hold sent). */
	private static boolean bloodHeld;
	/** (0.7.570) Any other Sorcerer's J is down (Absorption.Hold sent). */
	private static boolean elementHeld;
	/** Sneak and the class key (0) or the second class's (1) is down: the ticks so far ({@link Abilities#HOLD_TICKS}: the hold went); -1 when not. */
	private static final int[] sneakHeld = {-1, -1};
	/** A Druid's class key is down (not sneaking): the ticks so far; a tap takes the shape, held {@link #WHEEL_HOLD} the wheel of shapes opens. -1 when not. */
	private static int druidHeld = -1;
	private static final int WHEEL_HOLD = 8;

	/** The "classes" key category; 26.3 throws if a category id is registered twice, so every class key shares this one. */
	private static KeyMapping.Category category;

	private ClassKeys() {
	}

	/** The class key (J unless rebound), for a hold read elsewhere ({@link HunterWaysClient}). */
	static KeyMapping classKey() {
		return imbue;
	}

	/** The second class's key (Right Alt unless rebound). */
	static KeyMapping secondKey() {
		return second;
	}

	/** The shared "classes" key category, registered the first time it's asked for. */
	static KeyMapping.Category category() {
		if (category == null) {
			category = KeyMapping.Category.register(JaymosKingdoms.id("classes"));
		}
		return category;
	}

	static void register() {
		KeyMapping.Category category = category();
		imbue = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.imbue", InputConstants.KEY_J, category));
		// the feats and paths screen, for a pack without the H menu (unbound unless the player binds it)
		growth = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.growth", InputConstants.UNKNOWN.getValue(), category));
		// the second class's button has a key of its own (Left Alt rolls, so it can't be a chord with the class key)
		second = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.jaymoskingdoms.second_class", InputConstants.KEY_RALT, category));
		// (Andy, 2026-12-07: "remove the class ability button and put it on the wheel") Jaymo's Powers' ] wheel has a Class
		// ability slot on its Skills tab, shown to anyone with a class, that taps J for you
		var share = net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:class_wheel_has", (java.util.function.Predicate<net.minecraft.world.entity.player.Player>)p -> Classes.classOf(p) != null);
		share.put("jaymoskingdoms:class_wheel_use", (Runnable)ClassKeys::pressAbility);
		share.put("jaymoskingdoms:class_wheel_hold", (java.util.function.Consumer<Boolean>)ClassKeys::holdAbility);
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			while (second.consumeClick()) {
				// (a key held down clicks again and again: not while its sneak-hold is being told from a tap)
				if (minecraft.player != null && minecraft.gui.screen() == null && Classes.second(minecraft.player) != null && sneakHeld[1] < 0) {
					if (minecraft.player.isShiftKeyDown() && Abilities.holds(minecraft.player, true)) {
						sneakHeld[1] = 0;
					} else if (HunterWaysClient.takes(minecraft.player, 1)) {
						// a Hunter's key: a tap reads the ground, held it is the senses (told apart as it's let go)
					} else {
						ClientPlayNetworking.send(new SecondClass.Key(minecraft.player.isShiftKeyDown()));
					}
				}
			}
			while (growth.consumeClick()) {
				if (minecraft.player != null && minecraft.gui.screen() == null) {
					minecraft.gui.setScreen(new GrowthScreen());
				}
			}
			while (imbue.consumeClick() || takePressed()) {
				if (minecraft.player != null && minecraft.gui.screen() == null && sneakHeld[0] < 0) {
					// (0.7.554) a Blood Sorcerer's J is held, not pressed: gather the blood near, empty-handed throw it
					// (BloodBlasts; a tap is still the Imbue, decided on the server when it's let go)
					if (Hemomancy.bloodMage(minecraft.player) && !minecraft.player.isShiftKeyDown()) {
						if (!bloodHeld) {
							bloodHeld = true;
							ClientPlayNetworking.send(new BloodBlasts.Hold(true));
						}
					} else if ((Absorption.absorber(minecraft.player) || Classes.is(minecraft.player, Classes.PlayerClass.SORCERER))
						&& !minecraft.player.isShiftKeyDown()) {
						// (0.7.570) every other element: held to absorb it (fire: the cone), empty-handed to throw it
						// (class trees) and for every Sorcerer, a tap is the sigil and a hold the Imbue (told apart on the server)
						if (!elementHeld) {
							elementHeld = true;
							ClientPlayNetworking.send(new Absorption.Hold(true));
						}
					} else if (HunterWaysClient.takes(minecraft.player, 0)) {
						// a Hunter's key: a tap reads the ground, held it is the senses (told apart as it's let go)
					} else if (!minecraft.player.isShiftKeyDown() && Classes.is(minecraft.player, Classes.PlayerClass.DRUID) && !com.jaymoskingdoms.Druids.shaped(minecraft.player)) {
						// a Druid's tap takes the shape (sent as it's let go); held, the wheel of shapes opens
						druidHeld = 0;
					} else if (minecraft.player.isShiftKeyDown() && !elementHeld && Abilities.holds(minecraft.player, false)) {
						// sneak and the key: a Druid's and a Sorcerer's is told apart, a tap from a hold, as it's let go
						sneakHeld[0] = 0;
					} else {
						ClientPlayNetworking.send(new Spellcraft.Imbue(minecraft.player.isShiftKeyDown()));
					}
				}
			}
			druidHold(minecraft);
			sneakHold(minecraft, 0, imbue);
			sneakHold(minecraft, 1, second);
			if (bloodHeld && (!imbue.isDown() || minecraft.player == null || minecraft.gui.screen() != null)) {
				bloodHeld = false;
				if (minecraft.getConnection() != null) {
					ClientPlayNetworking.send(new BloodBlasts.Hold(false));
				}
			}
			if (elementHeld && (!imbue.isDown() || minecraft.player == null || minecraft.gui.screen() != null)) {
				elementHeld = false;
				if (minecraft.getConnection() != null) {
					ClientPlayNetworking.send(new Absorption.Hold(false));
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(ShapeWheel.Data.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			if (minecraft.gui.screen() instanceof ShapeWheelScreen screen) {
				screen.refresh(payload.slices());
			} else if (payload.open() && imbue.isDown() && minecraft.gui.screen() == null && minecraft.player != null) {
				minecraft.gui.setScreen(new ShapeWheelScreen(com.jaymoskingdoms.client.forms.BarKeyDrive.driver(imbue), payload.slices()));
			}
		});
		// the Room Marker's wheel, for the room the player used it on
		ClientPlayNetworking.registerGlobalReceiver(com.jaymoskingdoms.RoomMarks.Open.TYPE, (payload, context) -> {
			Minecraft minecraft = context.client();
			if (minecraft.player != null && (minecraft.gui.screen() == null || minecraft.gui.screen() instanceof RoomMarkerScreen)) {
				minecraft.gui.setScreen(new RoomMarkerScreen(payload.cell(), payload.kind(), payload.marked()));
			}
		});
		// (0.7.49) an imbued blade says whose element it carries and for how long, in anyone's hands
		ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
			Spellcraft.Charge charge = Spellcraft.charge(stack);
			Minecraft minecraft = Minecraft.getInstance();
			if (charge == null || minecraft.level == null) {
				return;
			}
			long left = charge.until() - minecraft.level.getGameTime();
			if (left <= 0) {
				return;
			}
			lines.add(Math.min(1, lines.size()), Component.translatable("tooltip.jaymoskingdoms.imbued",
				Component.translatable(Classes.elementKey(charge.element())), charge.name(), left / 20)
				.withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
		});
	}

	/** A Druid's class key: let go early it is a tap (take the shape); held, the server is asked for the wheel. */
	private static void druidHold(Minecraft minecraft) {
		if (druidHeld < 0) {
			return;
		}
		if (minecraft.player == null || minecraft.gui.screen() != null || minecraft.getConnection() == null) {
			druidHeld = -1;
		} else if (!imbue.isDown()) {
			if (druidHeld < WHEEL_HOLD) {
				ClientPlayNetworking.send(new Spellcraft.Imbue(false));
			}
			druidHeld = -1;
		} else if (druidHeld < WHEEL_HOLD && ++druidHeld >= WHEEL_HOLD) {
			// it stays at the full count until the key is let go, so the hold isn't followed by a tap
			ClientPlayNetworking.send(new ShapeWheel.Ask());
		}
	}

	/**
	 * Sneak and a class key held down ({@code which}: 0 the class key, 1 the second class's): let go before
	 * {@link Abilities#HOLD_TICKS} it was sneak and a tap; held that long it is the hold's own working ({@link Spellcraft.Held}).
	 */
	private static void sneakHold(Minecraft minecraft, int which, KeyMapping key) {
		if (sneakHeld[which] < 0) {
			return;
		}
		if (minecraft.player == null || minecraft.gui.screen() != null || minecraft.getConnection() == null) {
			sneakHeld[which] = -1;
		} else if (!key.isDown()) {
			if (sneakHeld[which] < Abilities.HOLD_TICKS) {
				ClientPlayNetworking.send(which == 0 ? new Spellcraft.Imbue(true) : new SecondClass.Key(true));
			}
			sneakHeld[which] = -1;
		} else if (sneakHeld[which] < Abilities.HOLD_TICKS && ++sneakHeld[which] >= Abilities.HOLD_TICKS) {
			// it stays at the full count until the key is let go, so a hold isn't followed by a tap
			ClientPlayNetworking.send(new Spellcraft.Held(which == 1));
		}
	}
}
