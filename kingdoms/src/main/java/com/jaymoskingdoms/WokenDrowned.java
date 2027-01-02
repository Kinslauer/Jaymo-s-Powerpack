package com.jaymoskingdoms;

import com.jaymoskingdoms.night.undead.DrownedCrews;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A drowned given their life back (Andy's pick, 2027-01-01): Powers' Darktide, on the light road, rings a bell inside the Maelstrom, and when the
 * water falls an ordinary person is lying where the drowned was, in the clothes of the trade they drowned at where we have them.
 */
public final class WokenDrowned {
	/** How many different things they say as they come to. */
	static final int LINES = 4;

	private WokenDrowned() {
	}

	/** Called by Powers (by name): the person {@code drowned} was, in the world at {@code at} facing {@code yaw}; null if none could be made. */
	public static @Nullable LivingEntity wake(ServerLevel level, Vec3 at, float yaw, Entity drowned) {
		Villager person = McaCompat.newVillager(level, at);
		if (person == null) {
			return null;
		}
		person.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		person.setYHeadRot(yaw);
		if (!level.addFreshEntity(person)) {
			return null;
		}
		String clothes = clothes(DrownedCrews.role(drowned.getAttached(DrownedCrews.WORE)), level.getRandom().nextInt(12));
		if (!clothes.isEmpty()) {
			McaCompat.look(person, Map.of(), "jaymoskingdoms:skins/clothing/crew/" + clothes + ".png");
		}
		Speech.say(level, person, Component.translatable("speech.jaymoskingdoms.woken_drowned." + level.getRandom().nextInt(LINES)), Speech.WHITE, 24.0);
		return person;
	}

	/** The clothes of ours nearest to what they drowned in; none for a trade we've no clothes for, who wakes in their own. */
	static String clothes(DrownedCrews.@Nullable Role role, int any) {
		return role == null ? "" : switch (role) {
			case SEAMAN, WHALER -> "seaman_" + any % 6;
			case PIRATE -> "deckhand_" + any % 6;
			case CAPTAIN -> "sea_captain_" + any % 4;
			case FISHER -> "";
		};
	}
}
