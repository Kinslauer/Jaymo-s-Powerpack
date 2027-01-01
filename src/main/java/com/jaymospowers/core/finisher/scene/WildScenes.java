package com.jaymospowers.core.finisher.scene;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A web slinger's finishers on what isn't a person's shape, or is far bigger than one (Andy's picks, 2027-01-01): something
 * flying yanked out of the air, a beast ridden down and muzzled, and a big one climbed. The foe's keys only put its body
 * somewhere and turn it ({@link Scene#pivot}): its legs and wings go on as they do. Made by eye with {@code SceneShots}.
 * <p>
 * For a big one the stage's own measures are its size ({@code core/finisher/Wilds}): {@code air} how high its shoulders are
 * and {@code far} how far its middle is past where a man's would be.
 */
public final class WildScenes {
	private static final Map<String, Scene> ALL = new LinkedHashMap<>();

	private WildScenes() {
	}

	/** The scene of this name (a {@code Finishers.Kind}'s), or null. */
	public static Scene of(String name) {
		return ALL.get(name);
	}

	public static Iterable<Scene> all() {
		return ALL.values();
	}

	private static Scene scene(String name, int length, int kill, float pivot) {
		Scene s = new Scene(name, length, kill).wild(pivot);
		ALL.put(name, s);
		return s;
	}

	static {
		yank();
		ride();
		mount("F_MOUNT", true);
		mount("F_MOUNT_REEL", false);
		climb("F_CLIMB", true);
		climb("F_CLIMB_REEL", false);
	}

	/** b1: both lines up to it, hauled out of the air over the head and straight down into the ground in front. */
	private static void yank() {
		Scene s = scene("F_YANK", 42, 24, Scene.HALF).line(3, 24, 3);
		s.me.at(0).stand();
		s.me.at(3).arms(-140, 10).bend(-10, 0).crouch(10, 0).head(-30);
		s.me.at(8).arms(-128, 8).bend(-14, 0).crouch(26, 0).head(-32);
		s.me.at(14).pos(-0.1F, 0).arms(-70, 14).bend(14, 0).crouch(40, 0).head(-25);
		s.me.at(19).pos(0, 0).arms(-172, 8).bend(-20, 0).crouch(12, 0).head(-25);
		s.me.at(24).pos(0.1F, 0).arms(-36, 8).bend(50, 0).crouch(54, 0).head(-10).hit();
		s.me.at(30).bend(44, 0).crouch(50, 0);
		s.me.at(42).pos(0, 0).stand();
		s.foe.at(0).pos(1.3F, 0).air(1).far(1);
		s.foe.at(4).air(1).far(1);
		s.foe.at(8).air(0.97F).far(0.95F).flip(-25).roll(12);
		s.foe.at(14).pos(1.5F, 1.6F).air(0.35F).far(0.4F).flip(-70).roll(-20);
		s.foe.at(19).pos(0.75F, 2.9F).air(0).far(0).flip(-120).roll(0);
		s.foe.at(24).pos(1.55F, 0).flip(-180).hit();
		s.foe.at(28).pos(1.6F, 0.1F).flip(-184);
		s.foe.at(31).pos(1.6F, 0).flip(-180).hit();
		s.ends(true, 0);
	}

	/** b2: over its head with a half turn and down astride it, a knee each side; its jaws webbed shut, and its neck wrung. */
	private static void ride() {
		Scene s = scene("F_RIDE", 58, 42, Scene.HALF).line(20, 31, 3);
		s.me.at(0).stand();
		s.me.at(4).arms(25, 20).bend(22, 0).crouch(46, 0).head(-15);
		s.me.at(10).pos(0.75F, 1.15F).turn(95).flip(20).arms(-110, 40).legs(-60, 22, 80).bend(15, 0).head(20);
		s.me.at(15).pos(1.5F, -0.36F).turn(180).flip(0).bend(34, 0).arms(-62, 12).legs(0, 26, 92).head(5).hit();
		s.me.at(19).bend(28, 0).right(-70, 4, 14).left(-70, 4, 14);
		s.me.at(23).bend(36, 8).right(-60, 10, 30).left(-82, 6, 0);
		s.me.at(27).bend(32, -8).right(-84, 6, 0).left(-58, 10, 30);
		s.me.at(31).bend(36, 8).right(-60, 10, 30).left(-82, 6, 0);
		s.me.at(37).bend(26, -14).right(-78, 4, 26).left(-70, 4, 26).head(10);
		s.me.at(42).bend(34, 38).right(-62, 20, 0).left(-88, 0, 40).head(15).hit();
		s.me.at(47).bend(28, 24);
		s.me.at(58).pos(1.9F, 0).stand();
		s.foe.at(0).pos(1.3F, 0);
		s.foe.at(10).pos(1.3F, 0.02F).flip(-6);
		s.foe.at(13).pos(1.3F, 0).flip(0);
		s.foe.at(15).pos(1.3F, -0.34F).hit();
		s.foe.at(20).pos(1.34F, -0.26F).roll(13).turn(-7);
		s.foe.at(25).pos(1.28F, -0.3F).roll(-14).turn(8);
		s.foe.at(30).pos(1.33F, -0.27F).roll(11).turn(-6);
		s.foe.at(36).pos(1.3F, -0.32F).roll(-4).turn(0);
		s.foe.at(42).pos(1.3F, -0.26F).roll(34).turn(-20).hit();
		s.foe.at(47).pos(1.3F, -0.3F).roll(72).turn(-16);
		s.ends(true, 180);
	}

	/** b3, on something with a back to sit on: up over its head and astride it, hammered from there, and off it as it rolls over. */
	private static void mount(String name, boolean falls) {
		Scene s = scene(name, 74, 58, 0.0F).line(2, 9, 3);
		s.me.at(0).stand();
		s.me.at(4).arms(-100, 12).bend(18, 0).crouch(44, 0).head(-20);
		s.me.at(11).pos(0.9F, 0.75F).air(1).turn(70).flip(40).arms(-120, 40).legs(-70, 20, 95).bend(20, 0).head(10);
		s.me.at(18).pos(1.3F, -0.62F).air(1).far(1).turn(180).flip(0).bend(24, 0).right(-60, 18, 0).left(-60, 18, 0).legs(-38, 38, 62).head(0).hit();
		s.me.at(24).bend(-10, 10).right(-165, 10, 0).left(-50, 14, 0).head(15);
		s.me.at(28).bend(40, -16).right(-52, 6, 10).head(10).hit();
		s.me.at(33).bend(-8, -10).left(-165, 10, 0).right(-50, 14, 0);
		s.me.at(37).bend(40, 16).left(-52, 6, 10).hit();
		s.me.at(43).bend(-20, 0).arms(-172, 6).head(-5);
		s.me.at(48).bend(46, 0).arms(-50, 4).head(10).hit();
		s.me.at(51).bend(20, 0).arms(-30, 24);
		s.me.at(55).pos(1.9F, 0.45F).air(0.9F).far(1.4F).flip(-60).arms(-120, 40).legs(-80, 10, 100).bend(20, 0);
		s.me.at(60).pos(2.5F, 0.35F).air(0.4F).far(1.8F).flip(-290).legs(-60, 10, 80);
		s.me.at(64).pos(2.7F, 0).air(0).far(1.9F).flip(-360).bend(34, 0).right(-30, 30, 0).left(-60, 20, 0).crouch(56, 0).hit();
		s.me.at(74).stand().arms(0, 4);
		s.foe.at(0).pos(1.3F, 0).far(1);
		s.foe.at(16).flip(0);
		s.foe.at(18).pos(1.3F, 0).flip(3).hit();
		s.foe.at(22).pos(1.35F, 0.08F).flip(-13).roll(5).turn(8);
		s.foe.at(26).pos(1.25F, 0).flip(9).roll(-5).turn(-8);
		s.foe.at(28).flip(13).hit();
		s.foe.at(33).pos(1.35F, 0.06F).flip(-10).roll(-7).turn(9);
		s.foe.at(37).flip(11).roll(3).turn(-4).hit();
		s.foe.at(43).flip(-5).roll(0).turn(3);
		s.foe.at(48).pos(1.3F, 0).flip(14).turn(0).hit();
		if (falls) {
			s.foe.at(53).air(0.06F).flip(9).roll(30);
			s.foe.at(58).pos(1.3F, 0).air(0.3F).flip(0).roll(88).hit();
		} else {
			s.foe.at(53).flip(17).roll(8);
			s.foe.at(58).flip(19).roll(-4).hit();
			s.foe.at(68).flip(0).roll(0);
		}
		s.ends(true, 180);
	}

	/** b3, on something that stands like a man: up it a foot at a time, over the head and on to its shoulders, and off as it goes down on its face. */
	private static void climb(String name, boolean falls) {
		Scene s = scene(name, 76, 60, 0.0F).line(2, 9, 3);
		s.me.at(0).stand();
		s.me.at(4).arms(-130, 12).bend(8, 0).crouch(42, 0).head(-30);
		s.me.at(9).pos(0.75F, 0).air(0.4F).far(0.4F).arms(-150, 14).rleg(-95, 6, 90).lleg(5, 8, 40).bend(6, 0).head(-25).hit();
		s.me.at(13).pos(0.8F, 0).air(0.72F).far(0.5F).right(-165, 10, 0).left(-60, 20, 0).lleg(-95, 6, 90).rleg(5, 8, 30);
		s.me.at(18).pos(1.25F, 0.95F).air(1).far(0.9F).turn(100).flip(20).arms(-60, 60).legs(-50, 30, 70).bend(20, 0).head(20);
		s.me.at(23).pos(1.45F, -0.55F).air(1).far(1.45F).turn(180).flip(8).bend(22, 0).right(-82, 14, 20).left(-82, 14, 20).legs(-62, 26, 88).head(0).hit();
		s.me.at(28).bend(-6, 12).right(-168, 10, 0).left(-82, 10, 24).head(12);
		s.me.at(32).bend(30, -14).right(-70, 6, 14).head(8).hit();
		s.me.at(37).bend(-6, -12).left(-168, 10, 0).right(-82, 10, 24);
		s.me.at(41).bend(30, 14).left(-70, 6, 14).hit();
		s.me.at(46).bend(-16, 0).arms(-174, 6).head(0);
		s.me.at(50).bend(36, 0).arms(-66, 4).head(10).hit();
		s.me.at(53).bend(16, 0).arms(-50, 20).legs(-90, 16, 120);
		s.me.at(57).pos(2.0F, 0.5F).air(0.95F).far(2.0F).flip(-70).arms(-120, 40).legs(-60, 10, 90).bend(16, 0);
		s.me.at(62).pos(2.5F, 0.3F).air(0.45F).far(2.4F).flip(-290).legs(-60, 10, 80);
		s.me.at(66).pos(2.7F, 0).air(0).far(2.5F).flip(-360).bend(34, 0).right(-30, 30, 0).left(-60, 20, 0).crouch(56, 0).hit();
		s.me.at(76).stand().arms(0, 4);
		s.foe.at(0).pos(1.3F, 0).far(1);
		s.foe.at(8).flip(0);
		s.foe.at(13).flip(4);
		s.foe.at(18).flip(-5).roll(3);
		s.foe.at(23).flip(-4).hit();
		s.foe.at(28).roll(-6).turn(10).flip(2);
		s.foe.at(32).flip(8).roll(-2).hit();
		s.foe.at(37).flip(-4).roll(6).turn(-10);
		s.foe.at(41).flip(8).roll(2).hit();
		s.foe.at(46).flip(-5).roll(0).turn(0);
		s.foe.at(50).flip(11).hit();
		if (falls) {
			s.foe.at(55).flip(34).air(0.03F);
			s.foe.at(60).flip(90).air(0.12F).hit();
			s.foe.at(63).flip(87).air(0.13F);
			s.foe.at(66).flip(90).air(0.12F);
		} else {
			s.foe.at(55).flip(21);
			s.foe.at(60).flip(24).hit();
			s.foe.at(70).flip(0);
		}
		s.ends(false, 180);
	}
}
