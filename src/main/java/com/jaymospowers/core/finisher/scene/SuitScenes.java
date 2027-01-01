package com.jaymospowers.core.finisher.scene;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The symbiote's tendrils' finishers and the Octo Core arms', as the two bodies act them out (Andy's picks, 2027-01-01). What
 * holds and throws the other one isn't here: the tendrils and the arms are drawn from one body to the other wherever this
 * has them ({@code client/power/web/SuitCords}, {@code client/rig/RigOctoClient}). Made by eye with {@code tools/scene_preview.py}.
 */
public final class SuitScenes {
	private static final Map<String, Scene> ALL = new LinkedHashMap<>();

	private SuitScenes() {
	}

	/** The scene of this name (a {@code Finishers.Kind}'s), or null. */
	public static Scene of(String name) {
		return ALL.get(name);
	}

	public static Iterable<Scene> all() {
		return ALL.values();
	}

	private static Scene scene(String name, int length, int kill) {
		Scene s = new Scene(name, length, kill);
		ALL.put(name, s);
		return s;
	}

	static {
		whirl();
		crash();
		spikes();
		pin();
		tear();
		hammer();
		spin();
	}

	/** y1: taken up on the tendrils, swung twice round through everybody near, then up over and slammed down. */
	private static void whirl() {
		Scene s = scene("Y_WHIRL", 60, 46);
		s.me.at(0).stand();
		s.me.at(4).arms(-55, 22).bend(16, 0).crouch(24, 0).head(-10);
		s.me.at(9).right(-20, 62, 0).left(-20, 62, 0).bend(-10, 0).crouch(34, 0).head(-5);
		s.me.at(15).bend(-8, 24);
		s.me.at(21).bend(-8, -24);
		s.me.at(27).bend(-8, 24);
		s.me.at(33).bend(-8, -20).right(-30, 70, 0).left(-30, 70, 0);
		s.me.at(40).bend(-22, 0).arms(-165, 20).crouch(20, 0).head(-25);
		s.me.at(46).bend(42, 0).right(-38, 14, 0).left(-38, 14, 0).crouch(52, 0).head(5).hit();
		s.me.at(51).bend(36, 0).crouch(46, 0);
		s.me.at(60).stand();
		s.foe.at(0).stand();
		s.foe.at(5).bend(14, 0).arms(-30, 20).head(-10);
		s.foe.at(10).pos(2.0F, 0.9F).flip(-20).bend(20, 0).arms(-70, 45).legs(-20, 12, 40).head(20);
		s.foe.at(15).pos(2.6F, 1.0F).orbit(70).flip(-55).roll(-25).bend(25, 0).right(-130, 35, 0).left(-70, 55, 0).rleg(-45, 12, 30).lleg(10, 16, 40);
		s.foe.at(21).pos(2.7F, 0.7F).orbit(230).flip(-65);
		s.foe.at(27).pos(2.7F, 1.0F).orbit(420).right(-80, 50, 0).left(-130, 30, 0);
		s.foe.at(33).pos(2.5F, 1.4F).orbit(610).flip(-60);
		s.foe.at(40).pos(1.5F, 3.2F).orbit(720).roll(0).flip(-60).bend(-20, 0).arms(-150, 40).legs(5, 14, 40).head(-25);
		s.foe.at(46).pos(2.1F, 0).flip(-90).lie().hit();
		s.foe.at(50).lie();
		s.ends(true, 0);
	}

	/** y2: wrapped and held out ahead, a coil, a great leap up, over, and the two of them straight back down. */
	private static void crash() {
		Scene s = scene("Y_CRASH", 60, 36);
		s.me.at(0).stand();
		s.me.at(4).arms(-88, 14).bend(10, 0).crouch(16, 0);
		s.me.at(10).arms(-60, 16).bend(34, 0).crouch(66, 0).head(-35);
		s.me.at(13).pos(0.1F, 0.7F).bend(-8, 0).arms(-80, 14).legs(12, 6, 12).head(-30);
		s.me.at(21).pos(0.3F, 5.2F).flip(8).arms(-84, 12).rleg(-60, 6, 85).lleg(-15, 8, 50).head(10);
		s.me.at(26).pos(0.5F, 5.5F).flip(45).bend(20, 0).arms(-88, 10).legs(-50, 8, 90).head(-10);
		s.me.at(30).pos(0.75F, 4.3F).flip(62).bend(15, 0).legs(-70, 10, 110);
		s.me.at(36).pos(1.0F, 0.1F).flip(20).bend(40, 0).arms(-62, 12).crouch(72, 0.08F).head(-5).hit();
		s.me.at(43).flip(8).bend(38, 0).crouch(66, 0.02F);
		s.me.at(50).pos(0.7F, 0).flip(0).bend(12, 0).arms(-15, 14).crouch(26, 0);
		s.me.at(60).pos(0.6F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(5).arms(6, 2).bend(-6, 0).legs(0, 0, 0).head(-15);
		s.foe.at(10).pos(1.2F, 0.35F).flip(-10).legs(4, 0, 8);
		s.foe.at(13).pos(1.25F, 1.0F).flip(-14);
		s.foe.at(21).pos(1.35F, 5.3F).flip(-20).legs(10, 2, 20).head(-25);
		s.foe.at(26).pos(1.45F, 5.0F).flip(-62);
		s.foe.at(30).pos(1.5F, 3.5F).flip(-88).head(0);
		s.foe.at(36).pos(1.55F, 0).flip(-90).lie().hit();
		s.foe.at(41).lie();
		s.ends(true, 0);
	}

	/** y3: both palms driven into the floor, and what went into it comes up under them, and holds them there; then lets go. */
	private static void spikes() {
		Scene s = scene("Y_SPIKES", 58, 46);
		s.me.at(0).stand();
		s.me.at(5).pos(-0.15F, 0.1F).bend(-12, 0).arms(-165, 12).crouch(8, 0.05F).head(-15);
		s.me.at(10).pos(-0.1F, 0).bend(62, 0).arms(-44, 12).crouch(78, 0).head(-45).hit();
		s.me.at(15).bend(60, 0);
		s.me.at(24).bend(20, 0).right(-120, 14, 0).left(0, 20, 0).crouch(36, 0).head(-25);
		s.me.at(34).bend(-4, 0).right(-132, 10, 0).left(5, 16, 0).crouch(12, 0).head(-22);
		s.me.at(40).right(-120, 6, 18).bend(4, 8).crouch(14, 0);
		s.me.at(46).right(-20, 12, 0).bend(14, 0).crouch(18, 0).head(5);
		s.me.at(58).pos(0, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(8).bend(-5, 0).arms(-45, 18).head(0);
		s.foe.at(11).pos(1.3F, 0).bend(10, 0).head(30);
		s.foe.at(14).pos(1.5F, 1.7F).flip(-48).bend(-26, 0).arms(-60, 75).legs(14, 16, 30).head(-30).hit();
		s.foe.at(20).pos(1.5F, 1.9F).flip(-62).bend(-30, 0).right(20, 80, 0).left(5, 88, 0).rleg(24, 10, 38).lleg(10, 18, 55).head(-45);
		s.foe.at(33).pos(1.5F, 1.8F).flip(-60).right(25, 70, 0).left(15, 78, 0).rleg(18, 12, 44).lleg(20, 14, 40);
		s.foe.at(40).pos(1.5F, 2.05F).flip(-66).bend(-38, 0).arms(-20, 85);
		s.foe.at(46).pos(1.6F, 0).flip(-90).lie().hit();
		s.foe.at(50).lie();
		s.ends(true, 0);
	}

	/** y4: tendrils flung out over the shoulders, down on to them and into the floor; drawn tight; and one more, straight down. */
	private static void pin() {
		Scene s = scene("Y_PIN", 54, 40);
		s.me.at(0).stand();
		s.me.at(4).pos(-0.25F, 0).bend(-16, 0).arms(-150, 24).crouch(14, 0).head(-10);
		s.me.at(9).pos(-0.2F, 0).bend(38, 0).arms(-48, 18).crouch(44, 0).head(-10).hit();
		s.me.at(16).pos(-0.1F, 0).bend(24, 0).arms(-62, 26).crouch(34, 0);
		s.me.at(26).pos(0, 0).bend(20, 0).right(-70, 8, 24).left(-70, 8, 24).crouch(38, 0).head(5);
		s.me.at(33).bend(-10, 0).right(-168, 6, 0).left(-40, 24, 0).crouch(16, 0).head(10);
		s.me.at(40).bend(44, 14).right(-46, 6, 8).left(15, 26, 0).crouch(48, 0).hit();
		s.me.at(45).bend(38, 10).crouch(42, 0);
		s.me.at(54).stand();
		s.foe.at(0).stand();
		s.foe.at(6).bend(-4, 0).arms(-70, 24).head(-20);
		s.foe.at(8).pos(1.35F, 0).bend(20, 0).arms(-40, 30).legs(-20, 6, 40).head(10);
		s.foe.at(12).pos(1.75F, 0).flip(-90).lie().hit();
		s.foe.at(18).lie().bend(10, 0).right(-55, 30, 0).left(-35, 42, 0).head(20);
		s.foe.at(25).lie().right(-20, 44, 0).left(-50, 36, 0).lleg(-25, 10, 50).head(5);
		s.foe.at(32).lie().bend(6, 0).right(-45, 36, 0).left(-20, 46, 0).rleg(-22, 8, 44).head(15);
		s.foe.at(40).lie().hit();
		s.foe.at(44).lie();
		s.ends(true, 0);
	}

	/** y5: a hold of it at the chest, heels dug in, hauled at till it comes away whole; and they're left on their knees, then down. */
	private static void tear() {
		Scene s = scene("Y_TEAR", 64, 50);
		s.me.at(0).stand();
		s.me.at(6).pos(0.35F, 0).bend(18, 0).arms(-84, 2).rleg(-32, 4, 22).lleg(24, 4, 12).head(5);
		s.me.at(12).pos(0.2F, -0.08F).bend(-8, 0).arms(-88, 4).rleg(-42, 5, 18).lleg(18, 5, 30).head(10);
		s.me.at(17).pos(0.12F, -0.1F).bend(-14, 10).arms(-84, 4);
		s.me.at(22).pos(0.05F, -0.12F).bend(-16, -10).arms(-80, 6);
		s.me.at(27).pos(-0.02F, -0.14F).bend(-20, 10).arms(-76, 6).rleg(-50, 5, 20).lleg(14, 5, 42);
		s.me.at(32).pos(-0.1F, -0.14F).bend(-22, 0).arms(-74, 6).hit();
		s.me.at(36).pos(-0.6F, 0).bend(-26, 34).right(-30, 62, 0).left(-96, 10, 30).crouch(30, 0).head(0);
		s.me.at(42).pos(-0.7F, 0).bend(14, 20).right(8, 40, 0).left(-30, 20, 0).crouch(34, 0).head(-5);
		s.me.at(52).pos(-0.6F, 0).bend(8, 0).arms(-8, 12).crouch(16, 0);
		s.me.at(64).pos(-0.5F, 0).stand();
		s.foe.at(0).stand();
		s.foe.at(7).bend(-8, 0).arms(-50, 30).head(-15);
		s.foe.at(12).pos(1.25F, 0).bend(14, 0).arms(20, 50).head(-35);
		s.foe.at(17).bend(20, -12).right(28, 62, 0).left(10, 44, 0).head(-40).crouch(14, 0);
		s.foe.at(22).bend(22, 12).right(10, 46, 0).left(30, 64, 0).head(-30);
		s.foe.at(27).pos(1.2F, 0).bend(28, -10).right(34, 66, 0).left(20, 50, 0).head(-45).crouch(20, 0);
		s.foe.at(32).pos(1.15F, 0).bend(30, 0).head(-45).crouch(22, 0).hit();
		s.foe.at(36).pos(1.35F, 0).bend(-16, 0).arms(-30, 50).crouch(16, 0).head(-30);
		s.foe.at(43).pos(1.4F, -0.46F).bend(26, 0).arms(4, 14).legs(0, 6, 92).head(35);
		s.foe.at(50).pos(1.5F, 0).flip(90).lieFace().hit();
		s.foe.at(54).lieFace();
		s.ends(false, 180);
	}

	/** o1: the arms have them, and lift them, and put them down, three times over; he hardly moves. */
	private static void hammer() {
		Scene s = scene("O_HAMMER", 66, 48);
		s.me.at(0).stand();
		s.me.at(6).arms(-20, 14).bend(-4, 0).crouch(10, 0).head(5);
		s.me.at(12).right(-110, 14, 0).left(-10, 18, 0).bend(-8, 0).head(-25);
		s.me.at(18).right(-38, 12, 0).bend(10, 0).crouch(20, 0).head(22).hit();
		s.me.at(26).right(-118, 14, 0).bend(-8, 0).crouch(10, 0).head(-25);
		s.me.at(32).right(-36, 12, 0).bend(12, 0).crouch(22, 0).head(22).hit();
		s.me.at(41).arms(-140, 26).bend(-16, 0).crouch(10, 0).head(-35);
		s.me.at(48).arms(-36, 20).bend(26, 0).crouch(36, 0).head(10).hit();
		s.me.at(54).bend(18, 0).crouch(28, 0);
		s.me.at(66).stand();
		s.foe.at(0).stand();
		s.foe.at(5).bend(10, 0).arms(-25, 20).legs(-4, 4, 10);
		s.foe.at(12).pos(2.0F, 2.4F).flip(-25).bend(6, 0).arms(-60, 50).legs(-10, 12, 35).head(15);
		s.foe.at(18).pos(2.2F, 0).flip(-90).lie().hit();
		s.foe.at(20).lie();
		s.foe.at(26).pos(2.1F, 2.6F).flip(-70).bend(24, 0).arms(-110, 40).legs(-34, 10, 30).head(25);
		s.foe.at(32).pos(2.3F, 0).flip(-90).lie().hit();
		s.foe.at(34).lie();
		s.foe.at(41).pos(1.9F, 3.3F).flip(-80).bend(30, 0).arms(-120, 35).legs(-45, 10, 20).head(30);
		s.foe.at(48).pos(2.2F, 0).flip(-90).lie().hit();
		s.foe.at(52).lie();
		s.ends(true, 0);
	}

	/** o2: coiled, and round once, all the arms out; whoever's near goes with them. */
	private static void spin() {
		Scene s = scene("O_SPIN", 50, 27);
		s.me.at(0).stand();
		s.me.at(8).turn(-70).bend(22, -25).right(-40, 10, 30).left(-50, 8, 30).crouch(48, 0).head(10);
		s.me.at(11).turn(-76).crouch(50, 0);
		s.me.at(15).turn(20).bend(4, 10).arms(-12, 70).crouch(24, 0).head(0);
		s.me.at(21).turn(250).bend(2, 0).arms(-10, 82).crouch(18, 0);
		s.me.at(27).turn(380).bend(8, 12).arms(-10, 66).crouch(26, 0);
		s.me.at(33).turn(366).bend(18, 0).arms(0, 34).crouch(36, 0).head(-10);
		s.me.at(50).turn(360).stand();
		s.foe.at(0).stand();
		s.foe.at(8).bend(-6, 0).arms(-60, 18).head(0);
		s.foe.at(14).pos(1.3F, 0).bend(-8, 0).arms(-85, 14).legs(-8, 5, 14);
		s.foe.at(16).pos(1.35F, 0).hit();
		s.foe.at(20).pos(2.0F, 0.95F).far(0.4F).flip(-35).roll(55).bend(30, 0).right(-120, 40, 0).left(-60, 60, 0).rleg(-50, 10, 30).lleg(5, 16, 40).head(25);
		s.foe.at(27).pos(2.9F, 0).far(1).flip(-90).roll(0).lie().hit();
		s.foe.at(31).lie();
		s.ends(true, 0);
	}
}
