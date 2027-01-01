package com.jaymoskingdoms.mixin;

import com.jaymoskingdoms.lootgoblins.LootGoblins;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.NaturalSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Now and then a mob vanilla spawns naturally is a loot goblin instead ({@link LootGoblins#replace}); a monster spawned
 * near a ward rope or within 64 blocks of a Staff of Suppression ({@code bomd.EndArena}), or on the home of a wayfarer Champion who's home ({@code WayfarerHelp}), isn't spawned at all ({@code Wards}); and the moon's phase thins or thickens what comes out under
 * the open sky ({@code NightThings}). A walker on a roof comes out on the ground near by, or not at all ({@code OffRoofs}). A spider in the dark deep may be a cave spider, and the humanoids below y 0 are
 * better armed ({@code mobs.UnderMobs}).
 */
@Mixin(NaturalSpawner.class)
abstract class NaturalSpawnerMixin {
	@WrapOperation(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntityWithPassengers(Lnet/minecraft/world/entity/Entity;)V"))
	private static void jaymoskingdoms$lootGoblins(ServerLevel level, Entity entity, Operation<Void> original) {
		if (com.jaymoskingdoms.blossomland.Wards.turnsAway(level, entity)) {
			// a ward rope close by: nothing comes out of the dark here
			entity.discard();
			return;
		}
		if (com.jaymoskingdoms.bomd.EndArena.wardTurnsAway(level, entity)) {
			// a Staff of Suppression within 64 blocks: nothing spawns here of itself (Bosses of Mass Destruction)
			entity.discard();
			return;
		}
		if (com.jaymoskingdoms.WayfarerHelp.turnsAway(level, entity)) {
			// a Champion's home: no monster comes out of the dark on it (Wayfarers)
			entity.discard();
			return;
		}
		if (com.jaymoskingdoms.wild.SolmereBeasts.turnsAway(level, entity)) {
			// the Solmeri's homeland: no monster comes out of the dark there
			entity.discard();
			return;
		}
		if (com.jaymoskingdoms.wild.Hush.turnsAway(level, entity)) {
			// where people never came: nothing that was ever one of them, or lives as they do
			entity.discard();
			return;
		}
		if (com.jaymoskingdoms.blossomland.NightThings.moonKeepsAway(level, entity)) {
			// a bright moon: less comes out under the open sky
			entity.discard();
			return;
		}
		if (com.jaymoskingdoms.fight.pathing.OffRoofs.turnedAway(level, entity)) {
			// on a roof with no ground near where it could have come out instead (OffRoofs): nothing spawns
			entity.discard();
			return;
		}
		original.call(level, com.jaymoskingdoms.mobs.UnderMobs.natural(level, LootGoblins.replace(level, entity)));
		com.jaymoskingdoms.blossomland.NightThings.darkMoonBrings(level, entity);
	}
}
