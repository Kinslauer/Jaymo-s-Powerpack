package com.jaymoskingdoms;

import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;

/**
 * (siege-mangonel; Andy, 2026-12-18: "abandoned enemy engines can be taken over") A war party's engine whose crew are all
 * dead or downed is anyone's: use it with an empty hand and it becomes a player's own, whole and ready to load. A
 * war party's {@link Mangonel} becomes a {@link FieldMangonel}; its field {@link Cannon} a {@link Bombard} (a kingdom's own
 * wall guns are never taken this way); its {@link FieldMortar} stays a mortar, kept and worked by hand as a player's is.
 */
final class SiegeTakeover {
	private SiegeTakeover() {
	}

	/** Whether {@code player} may take an engine with this crew: its crew all gone, and the player's hand empty. */
	static boolean may(ServerLevel level, Haul haul, Player player, InteractionHand hand) {
		// ((field battles) a battle's engine, for a player of its own side: its crew step aside for them, FieldBattles#mans)
		// ((walled-city pick k1) and a band's siege camp's engine, for a player it spares: SiegeCamps#mans)
		return !player.isSpectator() && (haul.crew(level).isEmpty() || FieldBattles.mans(level, haul, player)
			|| player instanceof ServerPlayer sp && SiegeCamps.mans(level, haul, sp)) && player.getItemInHand(hand).isEmpty();
	}

	/** {@code old} replaced where it stands by a finished engine of {@code type}, {@code player}'s own. */
	static InteractionResult take(ServerLevel level, Entity old, EntityType<? extends SiegeEngine> type, Player player) {
		SiegeEngine engine = type.create(level, EntitySpawnReason.CONVERSION);
		if (engine == null) {
			return InteractionResult.PASS;
		}
		engine.snapTo(old.getX(), old.getY(), old.getZ(), old.getYRot(), 0.0F);
		engine.takenOver(player);
		old.ejectPassengers();
		old.discard();
		level.addFreshEntity(engine);
		taken(level, engine, player);
		return InteractionResult.SUCCESS;
	}

	/** The sound and word of an engine taken. */
	static void taken(ServerLevel level, Entity engine, Player player) {
		level.playSound(null, engine.getX(), engine.getY() + 0.5, engine.getZ(), SoundEvents.WOOD_PLACE, SoundSource.NEUTRAL, 1.0F, 0.7F);
		level.sendParticles(ParticleTypes.POOF, engine.getX(), engine.getY() + 0.6, engine.getZ(), 8, 0.6, 0.3, 0.6, 0.01);
		player.sendOverlayMessage(Component.translatable("hud.jaymoskingdoms.engine.taken", engine.getDisplayName()).withStyle(ChatFormatting.GRAY));
	}
}
