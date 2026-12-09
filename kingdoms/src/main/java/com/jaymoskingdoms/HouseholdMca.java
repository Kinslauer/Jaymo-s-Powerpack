package com.jaymoskingdoms;

import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.relationship.RelationshipState;
import net.conczin.mca.server.world.data.FamilyTree;
import net.conczin.mca.server.world.data.FamilyTreeNode;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.npc.villager.Villager;

/** What {@link Household} asks of MCA's own classes; only called with MCA loaded. */
final class HouseholdMca {
	private HouseholdMca() {
	}

	/** {@code player}'s MCA family-tree node says they are married to a villager (not to another player, online or not). */
	static boolean marriedToVillager(ServerPlayer player) {
		FamilyTreeNode me = FamilyTree.get(player.level()).getOrEmpty(player.getUUID()).orElse(null);
		return me != null && me.getRelationshipState() == RelationshipState.MARRIED_TO_VILLAGER;
	}

	/** {@code villager}'s marriage to {@code player} ends on both sides, as MCA's own divorce papers end it. */
	static void divorce(Villager villager, ServerPlayer player) {
		if (villager instanceof VillagerEntityMCA m) {
			m.getRelationships().endRelationShip(RelationshipState.SINGLE);
			PlayerSaveData.get(player).endRelationShip(RelationshipState.SINGLE);
			m.getVillagerBrain().modifyMoodValue(-5);
		}
	}
}
