package com.jaymoskingdoms.tinker;

import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.money.Money;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * Dege's implant picks (2026-12-13): Jaymo's Powers' brass implants, as the realms' smiths fit them. Powers asks this by
 * reflection ({@code KingdomsCompat.call("tinker.ImplantFitting", ...)}) from its fitting menu ({@code implant.Fitting}):
 * <ul>
 * <li>{@link #fitter}: a smith (an armourer, toolsmith or weaponsmith) within {@link #REACH} blocks of the patient fits for
 * coin, as the Mad Tinkerer does ("who: all").</li>
 * <li>{@link #price} and {@link #fee}: the fee, in the coin of the place ({@link Money}).</li>
 * <li>{@link #nerves}: Steady Nerves ({@link #NERVES}, a Tinkerer perk after Implant) lets a body carry more parts before gear
 * fever, {@link #NERVES_PER_RANK} strain a rank.</li>
 * </ul>
 * A smith's Interact page also has "Fit Parts" ({@link #ACTION}, {@code InteractActions}), which opens the same menu.
 */
public final class ImplantFitting {
	/** How near the smith must be to the patient (blocks): Powers' own reach for a fitter. */
	static final double REACH = 6.0;
	/** Steady Nerves: its key on the Tinkerer's tree, and the strain each rank lets a body carry. */
	public static final String NERVES = "tink_nerves";
	static final int NERVES_PER_RANK = 2;
	/** The smiths' Interact page button ({@code gui.button.act.fit_parts}). */
	public static final String ACTION = "fit_parts";

	private static @Nullable MethodHandle openBy;
	private static boolean looked;

	private ImplantFitting() {
	}

	/** (Jaymo's Powers, by reflection) The smith nearest {@code patient} who'll fit their parts for coin, or null. */
	public static @Nullable LivingEntity fitter(ServerPlayer patient) {
		Villager nearest = null;
		double best = REACH * REACH;
		for (Villager v : patient.level().getEntitiesOfClass(Villager.class, patient.getBoundingBox().inflate(REACH), ImplantFitting::smith)) {
			double d = v.distanceToSqr(patient);
			if (d < best) {
				best = d;
				nearest = v;
			}
		}
		return nearest;
	}

	/** (Jaymo's Powers, by reflection) {@code silver} silver as {@code player} would pay it here, in the coin of the place. */
	public static Component price(ServerPlayer player, int silver) {
		return Money.text(player, Money.worth(silver));
	}

	/** (Jaymo's Powers, by reflection) Takes {@code silver} silver from {@code player} in the coin of the place: true if paid. */
	public static boolean fee(ServerPlayer player, int silver) {
		return Money.charge(player, Money.worth(silver));
	}

	/** (Jaymo's Powers, by reflection) The strain Steady Nerves lets {@code player} carry on top of the usual. */
	public static int nerves(ServerPlayer player) {
		// (Cogtail picks) a Cogtail's body takes more before gear fever: their kit's gift
		return ClassTrees.has(player, NERVES) * NERVES_PER_RANK + (com.jaymoskingdoms.Cogtails.tinkerHands(player) ? com.jaymoskingdoms.Cogtails.MORE_STRAIN : 0);
	}

	/** A grown armourer, toolsmith or weaponsmith, awake and about. */
	public static boolean smith(Villager v) {
		if (!v.isAlive() || v.isBaby() || v.isSleeping()) {
			return false;
		}
		Holder<VillagerProfession> trade = v.getVillagerData().profession();
		return trade.is(VillagerProfession.ARMORER) || trade.is(VillagerProfession.TOOLSMITH) || trade.is(VillagerProfession.WEAPONSMITH);
	}

	// ---- the Interact page's "Fit Parts" --------------------------------------------------------------------------------

	/** Whether {@code v} offers {@code player} "Fit Parts": a smith near them, with Jaymo's Powers here. */
	public static boolean offers(ServerPlayer player, LivingEntity v) {
		return v instanceof Villager villager && smith(villager) && v.distanceTo(player) <= REACH && lookUp() != null;
	}

	/** {@code player} asked {@code smith} to fit their parts: Powers' fitting menu opens on their screen, with the smith's fees. */
	public static void ask(ServerPlayer player, LivingEntity smith) {
		MethodHandle open = lookUp();
		if (open == null) {
			return;
		}
		try {
			open.invoke(player, smith);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Jaymo's Powers' fitting menu didn't open", e);
		}
	}

	private static @Nullable MethodHandle lookUp() {
		if (!looked) {
			looked = true;
			if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					openBy = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.implant.Fitting"), "openBy",
						MethodType.methodType(void.class, ServerPlayer.class, LivingEntity.class));
				} catch (ReflectiveOperationException | LinkageError e) {
					JaymosKingdoms.LOGGER.warn("Jaymo's Powers has no implant fitting (older Powers?)", e);
				}
			}
		}
		return openBy;
	}
}
