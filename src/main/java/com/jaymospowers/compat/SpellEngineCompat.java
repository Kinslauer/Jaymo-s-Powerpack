package com.jaymospowers.compat;

import com.jaymospowers.baubles.Baubles;
import net.fabricmc.loader.api.FabricLoader;
import com.jaymospowers.core.wounds.Downed;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.spell_engine.api.spell.event.SpellEvents;
import net.spell_engine.internals.casting.SpellCast;
import net.spell_engine.internals.casting.SpellCaster;

/**
 * (RPG Series) Spell Engine (optional; GPL-3.0, shipped unchanged with Zsolt Molnar's Wizards, Archers and Rogues &amp;
 * Warriors). Spell Engine looks for quivers and spell trinkets in Trinkets' slots, and our {@link Baubles} are kept in
 * Trinkets' slots ({@code baubles/BaublesTrinkets}), so it reads what is worn there itself: rings, necklaces and charms
 * that carry spells, and a quiver worn in the body slot feeding bows and arrow spells. The slots' tags take Spell
 * Engine's own item tags. Spells themselves are learned on Jaymo's Kingdoms' skill web or from a trainer, never from
 * books (its Learnables), so the spell book slot it asks Trinkets for is turned off ({@code data/trinkets/slots/spell}),
 * with its other slots, whose things are worn in ours.
 * <p>(0.20.58) Impale throws the spear itself, which lands to be picked up again ({@link SpellThrows}).
 * <p>Holding the big axes' Whirlwind too long knocks the spinner out ({@link com.jaymospowers.core.wounds.SpinDizzy}):
 * this says who is spinning, stops the spin, and refuses a new one to anyone down.
 */
public final class SpellEngineCompat {
	private static final String MOD_ID = "spell_engine";
	/** The RPG Series' Whirlwind: the held spin of the double axe and the other big axes. */
	static final Identifier WHIRLWIND = Identifier.fromNamespaceAndPath("rpg_series", "whirlwind");
	private static boolean loaded;

	private SpellEngineCompat() {
	}

	public static void init() {
		if (FabricLoader.getInstance().isModLoaded(MOD_ID)) {
			loaded = true;
			Hooks.init();
		}
	}

	/** Whether {@code entity} is holding Whirlwind's spin just now (false without Spell Engine). Either side. */
	public static boolean spinning(LivingEntity entity) {
		return loaded && Hooks.spinning(entity);
	}

	/** Stops {@code player}'s Whirlwind where it is (no last blow, no cooldown). Server side. */
	public static void stopSpin(Player player) {
		if (loaded) {
			Hooks.stopSpin(player);
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			SpellThrows.init();
			// no spinning up again while down (knocked out by the spin or anything else)
			SpellEvents.CASTING_ATTEMPT.PRE.register(args -> WHIRLWIND.equals(idOf(args.spell())) && Downed.isDowned(args.caster())
				? SpellCast.Attempt.none() : null);
			// a snuffed caster casts nothing (the magic snuffer bomb)
			SpellEvents.CASTING_ATTEMPT.PRE.register(args -> com.jaymospowers.alchemy.bomb.BombStatus.snuffed(args.caster()) ? SpellCast.Attempt.none() : null);
		}

		static boolean spinning(LivingEntity entity) {
			if (!(entity instanceof SpellCaster.Entity caster)) {
				return false;
			}
			SpellCast.Process process = caster.getSpellCastProcess();
			return process != null && WHIRLWIND.equals(idOf(process.spell()));
		}

		static void stopSpin(Player player) {
			if (player instanceof SpellCaster.Player caster && caster.getInteractor() != null && spinning(player)) {
				caster.getInteractor().requestClear();
			}
		}

		private static @org.jspecify.annotations.Nullable Identifier idOf(net.minecraft.core.Holder<net.spell_engine.api.spell.Spell> spell) {
			return spell.unwrapKey().map(key -> key.identifier()).orElse(null);
		}
	}
}
