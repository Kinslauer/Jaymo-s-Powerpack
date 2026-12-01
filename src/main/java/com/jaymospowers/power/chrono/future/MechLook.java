package com.jaymospowers.power.chrono.future;

/**
 * What the android mech's model and renderer read off whatever wears it ({@link FutureMech}, the Rig's heavy frame): its
 * build (the skin and parts: see the client's AndroidMechModel), whether its arm cannons are up, and its smash's ticks left.
 */
public interface MechLook {
	int build();

	boolean aiming();

	int getAttackAnimationTick();
}
