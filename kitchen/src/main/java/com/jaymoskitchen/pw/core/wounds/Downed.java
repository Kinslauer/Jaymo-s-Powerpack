package com.jaymoskitchen.pw.core.wounds;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;

/** Stand-in for Powers' downed state: nobody is downed in Kitchen. */
public final class Downed {
	private Downed() {
	}

	public static boolean isDowned(Entity entity) {
		return false;
	}

	public static final String FINISHING_TAG = "jaymoskitchen.finishing";

	public static boolean passedOut(Entity entity) {
		return false;
	}

	/** Nobody goes down in Kitchen: Powers' knock-outs never take. */
	public static boolean downable(LivingEntity entity) {
		return false;
	}

	public static boolean stunnable(LivingEntity entity) {
		return false;
	}

	public static boolean knockOut(ServerLevel level, LivingEntity entity, int ticks, boolean anyBody, String message) {
		return false;
	}
}
