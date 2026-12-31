package com.jaymoskingdoms;

import com.jaymoskingdoms.monsters.BeastLairs;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-11: "the only selectable heritages from this screen should be Hearthlander, Earthling, Sylvan, Emberborn,
 * Frostborn, Nightborn, Warriorborn, Dawnborn and Rubberfolk. All others should be unlockable") How the four bloods that
 * left the birthplace page wake in a player ({@link Heritage#unlock}: the toast on their next respawn, their children can
 * carry it, its birthplace back on the page in their next life story):
 * <ul>
 * <li><b>Stoneborn, Tideborn, Beastfolk</b>: talking with one of that blood who lives in a haven of theirs (a haven of
 * that blood or a mixed one), from a hail or a talk begun ({@link RaisedPeoples#meet}).</li>
 * <li><b>Verdant</b>: reaching the Verdant World.</li>
 * <li><b>Beastfolk</b> too: killing a beast that keeps a lair, the gorgon at its ruin or the grizzly at its den
 * ({@link BeastLairs#KEEPER_TAG}).</li>
 * </ul>
 */
public final class BloodWakes {
	/** The bloods woken by talking with their folk in a haven. */
	static final Set<Heritage.Kind> HAVEN_WAKES = Set.of(Heritage.Kind.STONEBORN, Heritage.Kind.TIDEBORN, Heritage.Kind.BEASTFOLK);

	/**
	 * (Andy 2026-12-11, round 3 "cards") The bloods the "Of another blood" card's page lists, in its order: the four that left
	 * the birthplace page and the earned ones. Each row is open once that blood has woken in the player ({@link Heritage#unlocked}).
	 * (The Divine-born keep the afterlife's road; the peoples keep "Raised by another people".)
	 */
	public static final List<Heritage.Kind> BLOODLINE = List.of(Heritage.Kind.STONEBORN, Heritage.Kind.TIDEBORN, Heritage.Kind.VERDANT,
		Heritage.Kind.BEASTFOLK, Heritage.Kind.BIOBUILT, Heritage.Kind.SWARM, Heritage.Kind.STORMBORN, Heritage.Kind.ENDBORN,
		Heritage.Kind.DRAGONBLOOD, Heritage.Kind.DEEPBORN, Heritage.Kind.HOLLOW, Heritage.Kind.SOLMERI);
	/** The road deed that opens the card: any of {@link #BLOODLINE} woken ({@link RoadLocks#look}). */
	static final String BLOOD_DEED = "blood.woken";

	private BloodWakes() {
	}

	/** Whether {@code kind} is a row of the "Of another blood" page open to {@code player}: one of {@link #BLOODLINE}, woken in them. */
	public static boolean bloodlineOpen(@Nullable Player player, Heritage.@Nullable Kind kind) {
		return player != null && kind != null && BLOODLINE.contains(kind) && Heritage.unlocked(player, kind);
	}

	/** The blood picked on the card's page ({@code ordinal}, a {@link Heritage.Kind}'s), if {@code player} may take it; null if not. */
	static Heritage.@Nullable Kind bloodlinePick(ServerPlayer player, int ordinal) {
		Heritage.Kind[] kinds = Heritage.Kind.values();
		Heritage.Kind kind = ordinal >= 0 && ordinal < kinds.length ? kinds[ordinal] : null;
		return bloodlineOpen(player, kind) ? kind : null;
	}

	/** Whether any blood of the page has woken in {@code player} (the card's deed; the card itself is always open, {@link RoadLocks#OPEN}). */
	static boolean anyBloodline(Player player) {
		for (Heritage.Kind k : BLOODLINE) {
			if (Heritage.woken(player, k)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (Andy 2026-12-11, round 3 "havenmeet") Whether {@code who}, of blood {@code blood}, lives in a haven of theirs: a haven of
	 * that blood or a mixed one. Only talking with such a one wakes a haven blood or opens "Born in a haven" for it.
	 */
	static boolean inOwnHaven(ServerPlayer player, Entity who, Heritage.Kind blood) {
		if (!(who instanceof LivingEntity living) || who instanceof Player) {
			return false;
		}
		Faction home = Havens.home(living);
		if (home == null) {
			return false;
		}
		String haven = Havens.of(player.level().getServer(), home);
		return haven.equals(blood.key()) || haven.equals(Havens.MIXED);
	}

	static void register() {
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> {
			if (to.dimension().identifier().equals(Verdants.WORLD)) {
				Heritage.unlockForLater(player, Heritage.Kind.VERDANT);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (source.getEntity() instanceof ServerPlayer killer && dead.entityTags().contains(BeastLairs.KEEPER_TAG)) {
				Heritage.unlockForLater(killer, Heritage.Kind.BEASTFOLK);
			}
		});
	}

	/** (From {@link RaisedPeoples#meet}) {@code player} spoke with {@code who}: one of a haven's own folk wakes their blood. */
	static void met(ServerPlayer player, Entity who) {
		if (who instanceof Player) {
			return;
		}
		Heritage.Kind blood = VillagerHeritage.of(who);
		if (blood != null && HAVEN_WAKES.contains(blood) && inOwnHaven(player, who, blood)) {
			Heritage.unlockForLater(player, blood);
		}
	}
}
