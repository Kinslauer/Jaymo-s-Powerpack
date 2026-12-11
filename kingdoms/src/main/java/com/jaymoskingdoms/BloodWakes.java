package com.jaymoskingdoms;

import java.util.Set;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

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

	private BloodWakes() {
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
		if (!(who instanceof LivingEntity living) || who instanceof net.minecraft.world.entity.player.Player) {
			return;
		}
		Heritage.Kind blood = VillagerHeritage.of(who);
		if (blood == null || !HAVEN_WAKES.contains(blood)) {
			return;
		}
		Faction home = Havens.home(living);
		if (home == null) {
			return;
		}
		String haven = Havens.of(player.level().getServer(), home);
		if (haven.equals(blood.key()) || haven.equals(Havens.MIXED)) {
			Heritage.unlockForLater(player, blood);
		}
	}
}
