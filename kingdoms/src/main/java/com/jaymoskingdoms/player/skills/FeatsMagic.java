package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.Mana;
import com.jaymoskingdoms.fight.combat.DamageKinds.Kind;
import com.jaymoskingdoms.player.skills.Feats.Feat;
import com.jaymoskingdoms.fight.combat.DamageKinds;
import com.jaymoskingdoms.fight.combat.Saves;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;

/**
 * The feats that change magic (see {@link Feats}):
 * <ul>
 * <li><b>War Caster</b>: a blow that would break a held spell ({@link Concentration}) is saved against twice, and the save holds
 * {@link FeatsBody#CASTER_SAVES} more often.</li>
 * <li><b>Elemental Adept</b>: a spell of fire, cold, lightning or acid ({@link DamageKinds}) lands {@link #ADEPT_SPELL}x and is never lessened by what
 * resists that element (a fire creature, a golem): at worst it lands as it would on anyone, and fire no longer feeds a creature of fire.</li>
 * <li><b>Spell Sniper</b>: a spell that is harm (not a blow or a shot) lands {@link #SNIPER_SPELL}x on a foe {@link #SNIPER_RANGE} blocks off or more.</li>
 * <li><b>Magic Initiate</b>: the everyday spells ({@link Cantrips}) are theirs, with no need to be attuned, and mana (for those who have any)
 * comes back {@link #INITIATE_REGEN} faster.</li>
 * <li><b>Ritual Caster</b>: the rituals {@link #RITUALS} are known without a class that teaches them ({@link NewSpells#knows}), the Magic key
 * opens for them, and every ritual takes {@link #RITUAL_QUICKER} of its time ({@link Rituals}).</li>
 * </ul>
 */
public final class FeatsMagic {
	/** Elemental Adept: the strength of its element's spells. */
	static final float ADEPT_SPELL = 1.15F;
	/** Spell Sniper: the range (blocks) and the strength beyond it. */
	static final double SNIPER_RANGE = 14.0;
	static final float SNIPER_SPELL = 1.25F;
	/** Magic Initiate: the share of a second's mana regeneration given again each second. */
	static final float INITIATE_REGEN = 0.3F;
	/** Ritual Caster: the rituals known, and the share of a ritual's time it takes. */
	static final Set<String> RITUALS = Set.of("find_magic", "identify", "speak_animals", "ward_line");
	static final float RITUAL_QUICKER = 0.6F;

	private FeatsMagic() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0) {
				return;
			}
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				if (Feats.has(p, Feat.MAGIC_INITIATE) && Mana.hasMana(p) && Mana.current(p) < Mana.max(p)) {
					Mana.give(p, Mana.regen(p) * INITIATE_REGEN);
				}
			}
		});
	}

	/** Whether {@code who} (a War Caster) rolls a second save to keep a spell through a blow. */
	public static boolean steadied(LivingEntity who) {
		return who instanceof ServerPlayer p && Feats.has(p, Feat.WAR_CASTER) && Saves.resist(p, Saves.Kind.FOCUS);
	}

	/** Whether {@code source} is a player's spell of {@code kind}: harm that is not a blow, a shot or a blast. */
	private static boolean spell(DamageSource source, Kind kind) {
		return source.getEntity() instanceof ServerPlayer && !kind.physical() && kind != Kind.THUNDER && !(source.getDirectEntity() instanceof AbstractArrow);
	}

	private static boolean element(Kind kind) {
		return kind == Kind.FIRE || kind == Kind.COLD || kind == Kind.LIGHTNING || kind == Kind.ACID;
	}

	/** Whether {@code source} is an Elemental Adept's spell of {@code kind}, which what resists the element does not lessen. */
	public static boolean adept(DamageSource source, Kind kind) {
		return element(kind) && spell(source, kind) && source.getEntity() instanceof ServerPlayer p && Feats.has(p, Feat.ELEMENTAL_ADEPT);
	}

	/** What the magic feats do to a blow. */
	static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof ServerPlayer p) || p == target || !Feats.has(p, Feat.ELEMENTAL_ADEPT) && !Feats.has(p, Feat.SPELL_SNIPER)) {
			return amount;
		}
		Kind kind = DamageKinds.of(target, source);
		if (!spell(source, kind)) {
			return amount;
		}
		if (element(kind) && Feats.has(p, Feat.ELEMENTAL_ADEPT)) {
			amount *= ADEPT_SPELL;
		}
		if (Feats.has(p, Feat.SPELL_SNIPER) && p.distanceToSqr(target) >= SNIPER_RANGE * SNIPER_RANGE) {
			amount *= SNIPER_SPELL;
		}
		return amount;
	}

	/** Whether {@code player} knows ritual {@code spell} from being a Ritual Caster. */
	public static boolean ritualKnown(net.minecraft.world.entity.player.Player player, String spell) {
		return Feats.has(player, Feat.RITUAL_CASTER) && RITUALS.contains(spell);
	}

	/** Whether {@code player} is a Ritual Caster (the Magic key opens for them). */
	public static boolean ritualist(net.minecraft.world.entity.player.Player player) {
		return Feats.has(player, Feat.RITUAL_CASTER);
	}

	/** How long a ritual of {@code ticks} takes {@code player}. */
	public static int ritualTicks(ServerPlayer player, int ticks) {
		return Feats.has(player, Feat.RITUAL_CASTER) ? Math.max(20, Math.round(ticks * RITUAL_QUICKER)) : ticks;
	}
}
