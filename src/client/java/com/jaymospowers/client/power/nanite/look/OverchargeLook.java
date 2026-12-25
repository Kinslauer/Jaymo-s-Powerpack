package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Overcharged (struck by lightning with a rod inside you: see server LightningRodServer): little sparks run over
 * your cubes while it lasts, for everyone to see.
 */
public final class OverchargeLook {
	private OverchargeLook() {
	}

	public static void tick(final Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused()) {
			return;
		}
		final RandomSource random = minecraft.level.getRandom();
		for (Player player : minecraft.level.players()) {
			if (!NanoAttachments.overcharged(player) || player.isInvisible() || random.nextInt(LowEndMode.on() ? 9 : 3) != 0) {
				continue;
			}
			final AABB box = player.getBoundingBox();
			final double x = box.minX + random.nextDouble() * box.getXsize();
			final double y = box.minY + random.nextDouble() * box.getYsize();
			final double z = box.minZ + random.nextDouble() * box.getZsize();
			minecraft.level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, (random.nextDouble() - 0.5) * 0.2, random.nextDouble() * 0.15,
				(random.nextDouble() - 0.5) * 0.2);
		}
	}
}
