package com.jaymoskingdoms;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import org.jspecify.annotations.Nullable;

/**
 * Poaching (Andy's Kingdom Come pick w4: "deer and boar in a realm's woods belong to its lord; poached meat is contraband
 * guards' searches find"). The lord's game ({@link #LORDS_GAME}: deer, boar, moose and elk, ours and other mods') killed by
 * a player on land a realm holds ({@link Banners#owner}) is poached, unless the player is its lord or of rank enough to take
 * from its stores ({@link Theft#exempt}). Everything the beast gives up, as it falls or as it's butchered after (its loot
 * table rolled by anyone with it as the beast), is marked as stolen from that realm ({@link StolenGoods#mark}), unseen: the
 * guards' stop-and-search and pocket searches find it like any stolen goods, a fence takes it, and the realm's verdicts
 * weigh it. Cooking it makes new food, which carries no mark.
 */
final class Poaching {
	/** The lord's game: what a realm's woods keep for its lord. */
	static final TagKey<EntityType<?>> LORDS_GAME = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("lords_game"));

	private Poaching() {
	}

	static void register() {
		LootTableEvents.MODIFY_DROPS.register((table, context, drops) -> {
			Entity entity = context.getOptional(LootContextParams.THIS_ENTITY);
			if (drops.isEmpty() || !(entity instanceof LivingEntity beast) || !beast.getType().builtInRegistryHolder().is(LORDS_GAME)
				|| !(context.getLevel() instanceof ServerLevel level)) {
				return;
			}
			ServerPlayer poacher = context.getOptional(LootContextParams.LAST_DAMAGE_PLAYER) instanceof ServerPlayer p ? p
				: beast.getLastHurtByMob() instanceof ServerPlayer p2 ? p2 : null;
			Faction lord = poacher == null ? null : lordOf(level, beast);
			if (lord == null || Wars.isLord(lord, poacher.getUUID()) || Theft.exempt(poacher, lord)) {
				return;
			}
			for (ItemStack stack : drops) {
				StolenGoods.mark(level, stack, lord, poacher, false);
			}
		});
	}

	/** The realm whose land {@code beast} fell on, or null (nobody's, a fallen realm's, or not a realm). */
	static @Nullable Faction lordOf(ServerLevel level, LivingEntity beast) {
		MinecraftServer server = level.getServer();
		if (level != Factions.level(server)) {
			return null;
		}
		Faction f = Banners.owner(server, ChunkPos.containing(beast.blockPosition()));
		return f == null || f.fallen() || !f.type().isRealm() ? null : f;
	}
}
