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

	/** Whether {@code entity} is casting or channelling a Spell Engine spell just now (false without Spell Engine). Either side. */
	public static boolean casting(LivingEntity entity) {
		return loaded && Hooks.casting(entity);
	}

	/** Stops {@code player}'s Whirlwind where it is (no last blow, no cooldown). Server side. */
	public static void stopSpin(Player player) {
		if (loaded) {
			Hooks.stopSpin(player);
		}
	}

	/** A blow {@code player} parried, told to Spell Engine as a shield block (the passives that wait on one fire). */
	public static void shieldBlock(Player player, net.minecraft.world.damagesource.DamageSource source, float amount) {
		if (loaded) {
			Hooks.shieldBlock(player, source, amount);
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			SpellThrows.init();
			// a dodge (Left Alt) is Spell Engine's roll, and a blow it slips is an evasion: the class trees' upgrades that wait
			// on a roll (Kingdoms' SpellUpgrades: the traps, Phase Shift, Blazing Speed, Arctic Reflex) fire on them
			com.jaymospowers.stamina.Dodge.onDodge((player, direction) -> net.spell_engine.internals.SpellTriggers.onRoll(player));
			com.jaymospowers.stamina.Dodge.onEvade((player, source) -> net.spell_engine.internals.SpellTriggers.onEvasion(player, 0.0F, source));
			// Kingdoms' Serrated Traps: whoever springs a bear trap is left with an open wound on a leg
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomImpact(Identifier.fromNamespaceAndPath("jaymospowers", "open_leg_wound"),
				(spell, power, caster, target, context) -> {
					boolean cut = target instanceof LivingEntity body && legWound(body);
					return new net.spell_engine.api.spell.event.SpellHandlers.ImpactResult(cut, false);
				});
			// no spinning up again while down (knocked out by the spin or anything else)
			SpellEvents.CASTING_ATTEMPT.PRE.register(args -> WHIRLWIND.equals(idOf(args.spell())) && Downed.isDowned(args.caster())
				? SpellCast.Attempt.none() : null);
			// a snuffed caster casts nothing (the magic snuffer bomb)
			SpellEvents.CASTING_ATTEMPT.PRE.register(args -> com.jaymospowers.alchemy.bomb.BombStatus.snuffed(args.caster()) ? SpellCast.Attempt.none() : null);
		}

		static void shieldBlock(Player player, net.minecraft.world.damagesource.DamageSource source, float amount) {
			net.spell_engine.internals.SpellTriggers.onShieldBlock(player, source, amount);
		}

		/** Opens a (dirty) cut on one of {@code body}'s legs, if it has legs and bleeds. */
		static boolean legWound(LivingEntity body) {
			com.jaymospowers.core.wounds.BodyPlan plan = com.jaymospowers.core.wounds.BodyPlan.of(body);
			if (plan == null || body.getType().builtInRegistryHolder().is(com.jaymospowers.core.BladeBlood.BLOODLESS)) {
				return false;
			}
			boolean left = body.getRandom().nextBoolean();
			com.jaymospowers.core.wounds.BodyPart leg = switch (plan) {
				case HUMANOID -> left ? com.jaymospowers.core.wounds.BodyPart.LEFT_LEG : com.jaymospowers.core.wounds.BodyPart.RIGHT_LEG;
				case QUADRUPED -> left ? com.jaymospowers.core.wounds.BodyPart.FRONT_LEGS : com.jaymospowers.core.wounds.BodyPart.HIND_LEGS;
				case ARTHROPOD -> com.jaymospowers.core.wounds.BodyPart.LEGS;
				default -> null;
			};
			if (leg == null) {
				return false;
			}
			com.jaymospowers.core.wounds.Bleeding.openStruck(body, leg, true);
			return true;
		}

		static boolean spinning(LivingEntity entity) {
			if (!(entity instanceof SpellCaster.Entity caster)) {
				return false;
			}
			SpellCast.Process process = caster.getSpellCastProcess();
			return process != null && WHIRLWIND.equals(idOf(process.spell()));
		}

		static boolean casting(LivingEntity entity) {
			return entity instanceof SpellCaster.Entity caster && caster.getSpellCastProcess() != null;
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
