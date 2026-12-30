package com.jaymospowers.power.zfighter.pod;

import net.minecraft.world.phys.Vec3;

/** Somebody out in deep space that raiders and the Patrol can go after: in a ship ({@link PodSpace}), or by themselves on a sigil wreath ({@link SpaceSolo}). */
interface Afloat {
	Vec3 shipPos();

	/** How far they go a tick. */
	Vec3 velocity();

	/** The way they face. */
	Vec3 nose();

	/** Whether they sit on Solmere's throne (its raid ship leaves them be). */
	boolean throned();
}
