package com.jaymospowers.test.flesh;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.world.entity.LivingEntity;

/** Test-only: our mods by name, so one rig films any version of them, with Powers or with Kitchen alone. */
final class Mods {
	static final boolean POWERS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers");

	private Mods() {
	}

	/** Calls the static {@code method} of {@code type} that takes these; null if that version hasn't got it (said once in the log). */
	static Object call(final String type, final String method, final Object... with) {
		try {
			search:
			for (Method each : Class.forName(type).getDeclaredMethods()) {
				if (!each.getName().equals(method) || each.getParameterCount() != with.length || !java.lang.reflect.Modifier.isStatic(each.getModifiers())) {
					continue;
				}
				for (int i = 0; i < with.length; i++) {
					final Class<?> wants = each.getParameterTypes()[i];
					if (!wants.isPrimitive() && with[i] != null && !wants.isInstance(with[i])) {
						continue search;
					}
				}
				each.setAccessible(true);
				return each.invoke(null, with);
			}
			missing(type + "." + method);
		} catch (ClassNotFoundException e) {
			missing(type);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(type + "." + method, e);
		}
		return null;
	}

	/** As {@link #call}, but a move that isn't there stops the run: a film of nothing would pass for the real thing. */
	static void must(final String type, final String method, final Object... with) {
		if (MISSING.contains(type) || MISSING.contains(type + "." + method)) {
			throw new IllegalStateException("No " + type + "." + method);
		}
		call(type, method, with);
		if (MISSING.contains(type) || MISSING.contains(type + "." + method)) {
			throw new IllegalStateException("No " + type + "." + method);
		}
	}

	/** Whether that version has {@code type}. */
	static boolean has(final String type) {
		try {
			Class.forName(type, false, Mods.class.getClassLoader());
			return true;
		} catch (ClassNotFoundException e) {
			return false;
		}
	}

	/** The constant {@code name} (any case) of an enum of ours. */
	static Object constant(final String type, final String name) {
		try {
			for (Object each : Class.forName(type).getEnumConstants()) {
				if (((Enum<?>) each).name().equalsIgnoreCase(name)) {
					return each;
				}
			}
		} catch (ClassNotFoundException e) {
			throw new IllegalStateException("No " + type);
		}
		throw new FleshMoves.Cannot("the game has no " + name + " in " + type.replaceAll("^.*\\.", ""));
	}

	/** A record (or anything with one constructor that takes these) of ours. */
	static Object make(final String type, final Object... with) {
		try {
			for (java.lang.reflect.Constructor<?> each : Class.forName(type).getDeclaredConstructors()) {
				if (each.getParameterCount() == with.length) {
					each.setAccessible(true);
					return each.newInstance(with);
				}
			}
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(type, e);
		}
		throw new IllegalStateException("No " + type + " of " + with.length);
	}

	/** Calls {@code method} on {@code object}, its class's own or one it inherits. */
	static Object on(final Object object, final String method, final Object... with) {
		for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
			search:
			for (Method each : type.getDeclaredMethods()) {
				if (!each.getName().equals(method) || each.getParameterCount() != with.length) {
					continue;
				}
				for (int i = 0; i < with.length; i++) {
					final Class<?> wants = each.getParameterTypes()[i];
					if (!wants.isPrimitive() && with[i] != null && !wants.isInstance(with[i])) {
						continue search;
					}
				}
				try {
					each.setAccessible(true);
					return each.invoke(object, with);
				} catch (ReflectiveOperationException e) {
					throw new IllegalStateException(type.getName() + "." + method, e);
				}
			}
		}
		throw new IllegalStateException("No " + object.getClass().getName() + "." + method);
	}

	private static Field find(final Object object, final String name) {
		for (Class<?> type = object.getClass(); type != null; type = type.getSuperclass()) {
			for (Field each : type.getDeclaredFields()) {
				if (each.getName().equals(name)) {
					each.setAccessible(true);
					return each;
				}
			}
		}
		throw new IllegalStateException("No " + object.getClass().getName() + "." + name);
	}

	static Object get(final Object object, final String name) {
		try {
			return find(object, name).get(object);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(name, e);
		}
	}

	static void set(final Object object, final String name, final Object value) {
		try {
			find(object, name).set(object, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(name, e);
		}
	}

	/** Puts one of our attachments on {@code body} (null: takes it off). */
	@SuppressWarnings({"unchecked", "UnstableApiUsage"})
	static void attach(final Object body, final String type, final String name, final Object value) {
		((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) body).setAttached((net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object>) field(type, name), value);
	}

	/** Whether {@code body} has the attachment "Type.FIELD". */
	static boolean attached(final Object body, final String path) {
		return ((net.fabricmc.fabric.api.attachment.v1.AttachmentTarget) body).getAttached(
			(net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>) field(path.substring(0, path.lastIndexOf('.')), path.substring(path.lastIndexOf('.') + 1))) != null;
	}

	static void setStatic(final String type, final String name, final Object value) {
		try {
			final Field field = Class.forName(type).getDeclaredField(name);
			field.setAccessible(true);
			field.set(null, value);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(type + "." + name, e);
		}
	}

	static Object field(final String type, final String name) {
		try {
			final Field field = Class.forName(type).getDeclaredField(name);
			field.setAccessible(true);
			return field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(type + "." + name, e);
		}
	}

	/** The game's own table of which key works what (private there). */
	@SuppressWarnings("unchecked")
	static java.util.Map<com.mojang.blaze3d.platform.InputConstants.Key, java.util.List<net.minecraft.client.KeyMapping>> keyTable() {
		return (java.util.Map<com.mojang.blaze3d.platform.InputConstants.Key, java.util.List<net.minecraft.client.KeyMapping>>) field("net.minecraft.client.KeyMapping", "MAP");
	}

	private static final java.util.Set<String> MISSING = new java.util.HashSet<>();

	private static void missing(final String what) {
		if (MISSING.add(what)) {
			System.out.println("[flesh] not in this version: " + what);
		}
	}

	private static boolean is(final String type, final String method, final Object body) {
		return Boolean.TRUE.equals(call(type, method, body));
	}

	/** Whether the balance engine is drawing {@code body} catching its feet (only the client knows; never in versions without it). */
	static boolean catching(final net.minecraft.world.entity.Entity body) {
		return body != null && is("com.jaymoskitchen.client.ragdoll.BalanceClient", "on", body);
	}

	/** What the server says {@code body} is doing: lying limp, getting up, down, in the air, reeling, or else standing. */
	static String state(final LivingEntity body) {
		if (!body.isAlive()) {
			return "dead";
		}
		if (is("com.jaymoskitchen.ragdoll.LivingRagdolls", "isLimp", body) || is("com.jaymoskitchen.ragdoll.MobRagdolls", "isLimp", body)) {
			return "limp";
		}
		if (is("com.jaymoskitchen.ragdoll.GetUp", "rising", body)) {
			return "rising";
		}
		final String wounds = POWERS ? "com.jaymospowers.core.wounds." : "com.jaymoskitchen.pw.core.wounds.";
		if (is(wounds + "Downed", "isDowned", body) || is(wounds + "Tripped", "tripped", body)) {
			return "down";
		}
		if (body.getPose() == net.minecraft.world.entity.Pose.SWIMMING && !body.isInWater()) {
			// (flat on its belly: crawling, or with no leg left to stand on)
			return "down";
		}
		if (!body.onGround() && !body.isPassenger() && !body.isInWater()) {
			return "airborne";
		}
		if (POWERS) {
			return is("com.jaymospowers.fight.Stagger", "reeling", body) ? "staggering" : "standing";
		}
		return is("com.jaymoskitchen.pw.combat.Stagger", "reeling", body) ? "staggering" : "standing";
	}
}
