package com.jaymoskitchen.pw.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A blow that meets a guard (Andy, 2026-12-12: "the animations should react to blocks similar to kingdom come
 * deliverance's first person fighting ... using real world techniques, morhau, zwerchau etc"). As in his clip, the
 * blocked fighter's weapon bounces off wide, they twist away and step back, and work back to guard ({@code fiery_rebound},
 * {@link #REBOUND_TICKS}); the one who blocked is jolted on the client. The next blow the attacker throws within
 * {@link #WINDOW} ticks comes out of that bind as one of the techniques the manuals teach for it ({@link #technique}),
 * landing {@link #BONUS} times as hard:
 * <ul>
 * <li>a long or great sword: the Zwerchhau over a high bind, the Schielhau over a low one, the Mordhau on an armoured foe
 * (Liechtenauer's master strikes; the Mordhau, the murder stroke with the hilt, is armoured fighting's);</li>
 * <li>a one-handed sword or a rapier: the Zwerchhau high, the Krumphau low;</li>
 * <li>an axe: hooking the guard aside with the beard (Hurstwic, on the Viking axe);</li>
 * <li>a mace or a hammer: the crown blow straight down (the Scheitelhau's line);</li>
 * <li>a polearm, a spear or a staff: the butt end while the head is bound (Le Jeu de la Hache's queue);</li>
 * <li>a dagger: over the bound arm, point first (Fiore's dagger);</li>
 * <li>a pair: the off-hand blade cuts while the main blade holds the bind (Marozzo, Capo Ferro).</li>
 * </ul>
 * Fists and claws have no bind to work from.
 */
public final class Bind {
	/** How long the rebound is shown (ticks), and how long after it the next blow still comes from the bind. */
	public static final int REBOUND_TICKS = 14, WINDOW = 24;
	/** How much harder a blow from the bind lands. */
	public static final float BONUS = 1.15F;
	/** Looking up past this (degrees, pitch below it) the blow met the guard high. */
	static final float HIGH_PITCH = -5.0F;
	/** Armour at or above this makes a great sword's answer the Mordhau. */
	static final double ARMOURED = 12.0;

	/** When each fighter's blow was last turned by a guard, whether high, and whether the one guarding is armoured. Server side. */
	private record Held(long at, boolean high, boolean armoured) {
	}

	private static final Map<UUID, Held> BINDS = new HashMap<>();

	private Bind() {
	}

	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(server -> BINDS.clear());
	}

	/** {@code attacker}'s melee blow was turned by {@code defender}'s guard (server side). */
	public static void met(LivingEntity attacker, LivingEntity defender) {
		if (attacker.level().isClientSide()) {
			return;
		}
		FieryCombat.event(attacker, "rebound", REBOUND_TICKS);
		if (BINDS.size() > 512) {
			BINDS.clear();
		}
		BINDS.put(attacker.getUUID(), new Held(attacker.level().getGameTime(), attacker.getXRot() < HIGH_PITCH,
			defender.getAttributeValue(Attributes.ARMOR) >= ARMOURED));
	}

	/**
	 * The technique {@code attacker}'s blow thrown now comes out of the bind as (a clip's name, no namespace), or null for
	 * none; a technique taken ends the bind.
	 */
	public static @Nullable String take(LivingEntity attacker) {
		Held held = BINDS.get(attacker.getUUID());
		if (held == null) {
			return null;
		}
		long since = attacker.level().getGameTime() - held.at();
		if (since < 0L || since > REBOUND_TICKS + WINDOW) {
			BINDS.remove(attacker.getUUID());
			return null;
		}
		String technique = technique(attacker, held.high(), held.armoured());
		if (technique != null) {
			BINDS.remove(attacker.getUUID());
		}
		return technique;
	}

	/** The technique for what {@code attacker} holds, from a bind met {@code high} or low, on an {@code armoured} foe or not. */
	static @Nullable String technique(LivingEntity attacker, boolean high, boolean armoured) {
		if (DualWield.pair(attacker)) {
			return "fiery_offhand_cut";
		}
		ItemStack main = attacker.getMainHandItem();
		WeaponKind kind = WeaponKind.of(main);
		if (kind == null) {
			return null;
		}
		boolean both = Grip.twoHanded(attacker);
		return switch (kind) {
			case DAGGER -> "fiery_dagger_over";
			case SWORD, RAPIER, GREATSWORD -> {
				if (kind == WeaponKind.GREATSWORD || both) {
					yield armoured ? "fiery_mordhau" : high ? "fiery_zwerchhau" : "fiery_schielhau";
				}
				yield high ? "fiery_zwerchhau" : "fiery_krumphau";
			}
			case AXE -> "fiery_axe_hook";
			case MACE, HAMMER -> "fiery_crown";
			case POLEARM, POLEHAMMER, SPEAR, STAFF -> "fiery_butt_strike";
			case FIST, CLAW -> null;
		};
	}
}
