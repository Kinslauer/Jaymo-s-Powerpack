package com.jaymoskitchen;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.63) Blood for Kitchen's bodies, hangings, grates and machines. Andy (2026-11-05): "the redstone like particle effect
 * needs to go as well. it does not ever resemble blood." Kitchen bled redstone-block crumbs and red dust; now it sends
 * Jaymo's Powers' red blood (small spatters of Iron's Simple Blood's drops), and with no Powers, none at all.
 */
public final class KitchenBlood {
	private static @Nullable ParticleOptions red;
	private static boolean looked;

	private KitchenBlood() {
	}

	/** Powers' red blood fleck, or null without Powers. */
	static @Nullable ParticleOptions red() {
		if (!looked) {
			looked = true;
			if (BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.fromNamespaceAndPath(OptionalItems.POWERS, "blood_fleck_red"))
				instanceof net.minecraft.core.particles.SimpleParticleType fleck) {
				red = fleck;
			}
		}
		return red;
	}

	/** (0.5.86) Powers' {@code BladeBlood.bodyBlood(Entity)} and {@code BloodParticles.fleck(int, float)}, by reflection. */
	private static java.lang.invoke.@Nullable MethodHandle bodyBlood, fleckOf;
	private static boolean lookedForBody;
	/** Powers' {@code BladeBlood.NO_BLOOD}. */
	private static final int NO_BLOOD = -1;
	/** {@link #of}: a body with no blood in it. */
	public static final int NONE = NO_BLOOD;

	/**
	 * (0.5.86) Andy: "Kitchen's own blood ... double check that". {@code body}'s own blood (a living one's, or a corpse's: an
	 * Emberborn's magma, a zombie's rotten blood), {@code count} of it at {@code x, y, z}; nothing from a body with no blood
	 * (a skeleton, a Stoneborn) or without Powers. Falls back to plain red with an older Powers.
	 */
	public static void send(ServerLevel level, net.minecraft.world.entity.Entity body, double x, double y, double z, int count, double dx,
		double dy, double dz, double speed) {
		if (burning(body)) {
			// Dege (2026-12-21): "the blood burns up it should not be sputtering or visible at all in an inferno like that"
			return;
		}
		lookForBody();
		if (bodyBlood != null && fleckOf != null) {
			try {
				int color = (int) bodyBlood.invoke(body);
				if (color != NO_BLOOD) {
					level.sendParticles((ParticleOptions) fleckOf.invoke(color, 1.0F), x, y, z, count, dx, dy, dz, speed);
				}
				return;
			} catch (Throwable e) {
				bodyBlood = null;
			}
		}
		if (com.jaymoskitchen.blood.Splatter.ON) {
			// no Powers: Kitchen's own drops, which land and stain
			com.jaymoskitchen.blood.Splatter.send(level, body instanceof com.jaymoskitchen.corpse.CorpseEntity corpse && corpse.sourceType() != null
				? kind(corpse.sourceType()) : kind(body.getType()), x, y, z, count, dx, dy, dz, speed);
			return;
		}
		send(level, x, y, z, count, dx, dy, dz, speed);
	}

	/**
	 * A fleck of {@code color} blood (RGB) {@code size} big (Powers' {@code BloodParticles.fleck}), for a client to add itself;
	 * null for no blood ({@link #NONE}) or without Powers.
	 */
	public static @Nullable ParticleOptions fleck(int color, float size) {
		if (color == NO_BLOOD) {
			return null;
		}
		lookForBody();
		if (fleckOf != null) {
			try {
				return (ParticleOptions) fleckOf.invoke(color, size);
			} catch (Throwable e) {
				fleckOf = null;
			}
		}
		return null;
	}

	/** Finds Powers' blood by name, once. */
	private static void lookForBody() {
		if (!lookedForBody) {
			lookedForBody = true;
			try {
				var lookup = java.lang.invoke.MethodHandles.publicLookup();
				bodyBlood = lookup.findStatic(Class.forName("com.jaymospowers.core.BladeBlood"), "bodyBlood",
					java.lang.invoke.MethodType.methodType(int.class, net.minecraft.world.entity.Entity.class));
				Class<?> particles = Class.forName("com.jaymospowers.core.blood.BloodParticles");
				fleckOf = lookup.findStatic(particles, "fleck", java.lang.invoke.MethodType.methodType(
					Class.forName("com.jaymospowers.core.blood.BloodParticles$Fleck"), int.class, float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				bodyBlood = null;
				fleckOf = null;
			}
		}
	}

	/** Plain red, for a body's insides without Jaymo's Powers to say what it bleeds. */
	public static final int RED = 0x80000D;

	/**
	 * {@code body}'s blood colour (RGB), as Jaymo's Powers has it (an enderman's purple, a zombie's rotten brown), or
	 * {@link #NONE} for a body with no blood in it (a skeleton, a blaze). Plain {@link #RED} without Powers.
	 */
	public static int of(net.minecraft.world.entity.Entity body) {
		lookForBody();
		if (bodyBlood != null) {
			try {
				return (int) bodyBlood.invoke(body);
			} catch (Throwable e) {
				bodyBlood = null;
			}
		}
		return kind(body.getType());
	}

	/** Whether {@code body} is burning, or died by fire: its blood boils away before it shows. */
	public static boolean burning(net.minecraft.world.entity.Entity body) {
		if (body == null) {
			return false;
		}
		if (body.isOnFire()) {
			return true;
		}
		if (body instanceof net.minecraft.world.entity.LivingEntity living && living.isDeadOrDying()) {
			net.minecraft.world.damagesource.DamageSource last = living.getLastDamageSource();
			return last != null && last.is(net.minecraft.tags.DamageTypeTags.IS_FIRE);
		}
		return false;
	}

	/**
	 * What a kind of body bleeds without Jaymo's Powers to say, matching Powers' {@code BladeBlood.color}: a creeper's
	 * green, an enderman's purple, a slime's green, a magma cube's orange, nothing from bones and golems; red otherwise.
	 */
	public static int kind(net.minecraft.world.entity.EntityType<?> type) {
		return switch (BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath()) {
			case "creeper" -> 0x4FA13A;
			case "enderman" -> 0x800D80;
			case "slime" -> 0x76BE6D;
			case "magma_cube" -> 0xFF5A0A;
			// (an armour stand is wood: it splinters, pw.core.ArmourStands)
			case "skeleton", "wither_skeleton", "stray", "bogged", "iron_golem", "armor_stand" -> NONE;
			default -> RED;
		};
	}

	/** Sends {@code count} of it at {@code x, y, z} as {@code sendParticles} would (Kitchen's own drops without Powers). */
	public static void send(ServerLevel level, double x, double y, double z, int count, double dx, double dy, double dz, double speed) {
		if (com.jaymoskitchen.blood.Splatter.ON) {
			com.jaymoskitchen.blood.Splatter.send(level, RED, x, y, z, count, dx, dy, dz, speed);
			return;
		}
		ParticleOptions blood = red();
		if (blood != null) {
			level.sendParticles(blood, x, y, z, count, dx, dy, dz, speed);
		}
	}
}
