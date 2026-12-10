// Ported from Frostfleee Library Modules (https://github.com/Frostfleee/Frostfleee-Library-Modules), MIT License,
// Copyright (c) 2026 Frostfleee; see kitchen/src/main/resources/LICENSE_ragdoll_deaths. Package renamed for Jaymo's Kitchen.
package com.jaymoskitchen.ragdoll.physics;

/** The fixed world the bodies collide with. In game this is the block collision shapes around a ragdoll. */
public interface ColliderProvider {
	/** Adds every fixed box touching the given bounds to {@code out}. Called once per awake ragdoll per step. */
	void collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, BoxBuffer out);
}
