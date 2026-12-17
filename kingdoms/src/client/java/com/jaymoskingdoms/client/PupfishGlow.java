package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Mana;
import java.util.Optional;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

/**
 * The Devil's Hole pupfish as the attuned see them (Andy's pick f5 for the Devil's Palm, 2026-12-17: "attuned players see the
 * pupfish glow faintly, as they see mana"). Alex's Mobs draws the fish through its own renderer, which takes none of our
 * render layers, so the glow is faint motes of mana's blue rising off each fish now and then (the magic effects' mote, docs/MagicFx.md), seen only by those who see mana
 * ({@link Mana#seesMana}). Nothing shows for anyone else.
 */
public final class PupfishGlow {
	static final Identifier PUPFISH = Identifier.fromNamespaceAndPath("alexsmobs", "devils_hole_pupfish");
	/** How far off a fish's glow is seen (blocks), how often it's looked for (ticks), and the chance a fish shows a mote each time. */
	static final double REACH = 32.0;
	static final int EVERY = 5;
	static final float CHANCE = 0.45F;
	/** The mote's size (on redstone dust's scale): small and faint, a fish's worth of mana. */
	static final float MOTE = 0.35F;

	private static Optional<EntityType<?>> type;

	private PupfishGlow() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(PupfishGlow::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		ClientLevel level = minecraft.level;
		if (player == null || level == null || minecraft.isPaused() || level.getGameTime() % EVERY != 0L || !Mana.seesMana(player)) {
			return;
		}
		if (type == null) {
			type = BuiltInRegistries.ENTITY_TYPE.getOptional(PUPFISH);
		}
		if (type.isEmpty()) {
			return;
		}
		EntityType<?> pupfish = type.get();
		for (Entity fish : level.getEntities((Entity) null, player.getBoundingBox().inflate(REACH), e -> e.getType() == pupfish)) {
			if (fish.isInvisible() || level.getRandom().nextFloat() >= CHANCE) {
				continue;
			}
			level.addParticle(com.jaymoskingdoms.Fx.mote(ManaClient.COLOR, MOTE), fish.getRandomX(0.7), fish.getRandomY(), fish.getRandomZ(0.7), 0.0, 0.01, 0.0);
		}
	}
}
