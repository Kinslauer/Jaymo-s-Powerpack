package com.jaymospowers.client.alchemy;

import com.jaymospowers.armory.hunters.HuntersGear;
import com.jaymospowers.armory.hunters.HunterSet;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;

/**
 * Hunter's mail marks the hurt (Hunter's Road, patch 8, "E4"): while you wear it, every monster under half health within
 * {@link HuntersGear#MAIL_MARK_RANGE} blocks a piece is outlined, seen by you alone ({@code DarkSightGlowMixin}, as grey sight is:
 * nothing is set on the entity). A monster is a hostile mob or a body of one of Kingdoms' kinds (the tags
 * {@code jaymoskingdoms:kind/*} other than people); a vampire or a werewolf that is only a player or villager in a shape is not
 * seen here.
 */
public final class MailMarkClient {
	private static final Set<Integer> MARKED = new HashSet<>();
	private static final TagKey<EntityType<?>>[] KINDS = kinds();

	private MailMarkClient() {
	}

	@SuppressWarnings("unchecked")
	private static TagKey<EntityType<?>>[] kinds() {
		TagKey<EntityType<?>>[] out = new TagKey[HuntersGear.MONSTER_KINDS.length];
		for (int i = 0; i < out.length; i++) {
			out[i] = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("jaymoskingdoms", "kind/" + HuntersGear.MONSTER_KINDS[i]));
		}
		return out;
	}

	/** Whether {@code entity} is marked by the mail on this screen. */
	public static boolean marked(Entity entity) {
		return MARKED.contains(entity.getId());
	}

	private static boolean monster(LivingEntity e) {
		if (e instanceof Enemy) {
			return true;
		}
		for (TagKey<EntityType<?>> kind : KINDS) {
			if (e.is(kind)) {
				return true;
			}
		}
		return false;
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			MARKED.clear();
			LocalPlayer player = minecraft.player;
			if (player == null || minecraft.level == null || player.isSpectator()) {
				return;
			}
			int pieces = HunterSet.MAIL.worn(player);
			if (pieces == 0) {
				return;
			}
			double range = HuntersGear.MAIL_MARK_RANGE * pieces;
			for (LivingEntity living : minecraft.level.getEntitiesOfClass(LivingEntity.class, new AABB(player.blockPosition()).inflate(range),
				e -> e != player && e.isAlive() && !e.isInvisible() && e.getHealth() < e.getMaxHealth() * HuntersGear.MAIL_MARK_HEALTH
					&& e.distanceToSqr(player) <= range * range && monster(e))) {
				MARKED.add(living.getId());
			}
		});
	}
}
