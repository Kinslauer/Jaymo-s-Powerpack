package com.jaymospowers.soulslike;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * The Soulslike arms' magic: every shot costs mana like a spell (Kingdoms' {@code Mana.pay}, intent harm), and flies as
 * the bosses' own blades (Kingdoms' {@code soulslike.SoulsShots}). Without Kingdoms there is no mana, so no shot flies;
 * the arms still cut.
 */
public final class SoulsMagic {
	private static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	/** Kingdoms' intent for a shot that harms (its {@code Mana.HARM}). */
	private static final int HARM = 0;

	private static @Nullable MethodHandle pay, canPay, shoot, flamePillar, moonPillar, summon, moonveil, nightsEdge;
	private static boolean looked;

	private SoulsMagic() {
	}

	private static boolean look() {
		if (!KINGDOMS) {
			return false;
		}
		if (!looked) {
			looked = true;
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			try {
				Class<?> mana = Class.forName("com.jaymoskingdoms.Mana");
				pay = lookup.findStatic(mana, "pay", MethodType.methodType(boolean.class, ServerPlayer.class, float.class, int.class));
				canPay = lookup.findStatic(mana, "canPay", MethodType.methodType(boolean.class, ServerPlayer.class, float.class));
				shoot = lookup.findStatic(Class.forName("com.jaymoskingdoms.soulslike.SoulsShots"), "shoot",
					MethodType.methodType(boolean.class, ServerPlayer.class, String.class, float.class, float.class, float.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				pay = canPay = shoot = null;
			}
			try {
				flamePillar = lookup.findStatic(Class.forName("com.jaymoskingdoms.soulslike.SoulsShots"), "flamePillar",
					MethodType.methodType(boolean.class, ServerPlayer.class, double.class, double.class, double.class, float.class, float.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				flamePillar = null;
			}
			try {
				moonPillar = lookup.findStatic(Class.forName("com.jaymoskingdoms.soulslike.SoulsShots"), "moonPillar",
					MethodType.methodType(boolean.class, ServerPlayer.class, double.class, double.class, double.class, float.class, float.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				moonPillar = null;
			}
			try {
				moonveil = lookup.findStatic(Class.forName("com.jaymoskingdoms.soulslike.SoulsShots"), "moonveil",
					MethodType.methodType(boolean.class, ServerPlayer.class, float.class, int.class, boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				moonveil = null;
			}
			try {
				nightsEdge = lookup.findStatic(Class.forName("com.jaymoskingdoms.soulslike.SoulsShots"), "nightsEdge",
					MethodType.methodType(boolean.class, ServerPlayer.class, double.class, double.class, double.class, float.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				nightsEdge = null;
			}
			try {
				summon = lookup.findStatic(Class.forName("com.jaymoskingdoms.soulslike.SoulsShots"), "summon",
					MethodType.methodType(net.minecraft.world.entity.Entity.class, ServerPlayer.class, String.class, double.class, double.class,
						double.class, float.class, float.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				summon = null;
			}
		}
		return pay != null && canPay != null && shoot != null;
	}

	/** Whether {@code player} could pay {@code cost} mana now (quietly). */
	public static boolean canPay(ServerPlayer player, float cost) {
		if (!look()) {
			return false;
		}
		try {
			return (boolean) canPay.invoke(player, cost);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Takes {@code cost} mana from {@code player} for a shot; false (and Kingdoms' word on the screen) if they can't pay. */
	public static boolean pay(ServerPlayer player, float cost) {
		if (!look()) {
			return false;
		}
		try {
			return (boolean) pay.invoke(player, cost, HARM);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Looses Kingdoms' {@code shot} from {@code player} (paid for already); whether it flew. */
	public static boolean shoot(ServerPlayer player, String shot, float damage, float yawOffset, float speed) {
		if (!look()) {
			return false;
		}
		try {
			return (boolean) shoot.invoke(player, shot, damage, yawOffset, speed);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Raises Kingdoms' Day Stalker flame pillar at {@code x, y, z} for {@code player} (paid for already); whether it rose. */
	public static boolean flamePillar(ServerPlayer player, double x, double y, double z, float damage, float radius, int warmup) {
		if (!look() || flamePillar == null) {
			return false;
		}
		try {
			return (boolean) flamePillar.invoke(player, x, y, z, damage, radius, warmup);
		} catch (Throwable t) {
			return false;
		}
	}

	/**
	 * Raises Kingdoms' soul summon {@code kind} ("familiar_ghost", "forlorn", "soulmass", "remnant") at {@code x, y, z} as
	 * {@code player}'s ally for {@code life} ticks, stronger by the bonuses; the summon, or null.
	 */
	public static net.minecraft.world.entity.@Nullable Entity summon(ServerPlayer player, String kind, double x, double y, double z, float bonusHealth,
		float bonusAttack, int life) {
		if (!look() || summon == null) {
			return null;
		}
		try {
			return (net.minecraft.world.entity.Entity) summon.invoke(player, kind, x, y, z, bonusHealth, bonusAttack, life);
		} catch (Throwable t) {
			return null;
		}
	}

	/** Raises Kingdoms' Fallen Icon moonlight pillar at {@code x, y, z} for {@code player} (paid for already); whether it rose. */
	public static boolean moonPillar(ServerPlayer player, double x, double y, double z, float damage, float radius, int warmup) {
		if (!look() || moonPillar == null) {
			return false;
		}
		try {
			return (boolean) moonPillar.invoke(player, x, y, z, damage, radius, warmup);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Looses Kingdoms' moonveil wave for {@code player} (paid for already); whether it flew. */
	public static boolean moonveil(ServerPlayer player, float damage, int life, boolean vertical) {
		if (!look() || moonveil == null) {
			return false;
		}
		try {
			return (boolean) moonveil.invoke(player, damage, life, vertical);
		} catch (Throwable t) {
			return false;
		}
	}

	/** Raises Kingdoms' Night's Edge blade at {@code x, y, z} for {@code player} (paid for already); whether it rose. */
	public static boolean nightsEdge(ServerPlayer player, double x, double y, double z, float damage, int warmup) {
		if (!look() || nightsEdge == null) {
			return false;
		}
		try {
			return (boolean) nightsEdge.invoke(player, x, y, z, damage, warmup);
		} catch (Throwable t) {
			return false;
		}
	}
}
