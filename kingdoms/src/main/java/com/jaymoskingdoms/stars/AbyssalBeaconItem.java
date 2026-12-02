package com.jaymoskingdoms.stars;

import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.bosses.BossConstellations;
import com.jaymoskingdoms.bosses.BossRites;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The Abyssal Beacon: lit on the Void Sovereign's island over the End's void (standing on its abyssal stone), on a world
 * played at Legend, by one who has slain the Sun Herald, it calls up the {@link VoidSovereign} nine blocks ahead after a
 * long rite. One Sovereign at a time. Made of the void essence mined from the island, stardust and a woken star core.
 * Ported from Celestial Ascent's {@code AbyssalBeacon} by lonitys (GNU GPL v3; see {@code licenses/celestialascent/NOTICE}).
 */
public class AbyssalBeaconItem extends Item {
	/** The rite's length (ticks), how far ahead it wakes, how far down to look for the island, and for a living Sovereign. */
	static final int RITE_TICKS = 80, AHEAD = 9, ISLAND_DEPTH = 4;
	static final double PRESENT_RANGE = 96.0;

	public AbyssalBeaconItem(Item.Properties properties) {
		super(properties);
	}

	private static void tell(Player player, String key, Object... args) {
		player.sendOverlayMessage(Component.translatable("item.jaymoskingdoms.abyssal_beacon." + key, args).withColor(VoidSovereign.COLOR));
	}

	/** Whether {@code player} stands on the island: abyssal stone (or where it crumbled) a few blocks under their feet. */
	static boolean onIsland(Level level, Player player) {
		BlockPos.MutableBlockPos m = player.blockPosition().mutable();
		for (int i = 0; i <= ISLAND_DEPTH; i++) {
			m.move(0, -1, 0);
			var block = level.getBlockState(m).getBlock();
			if (block instanceof AbyssalStoneBlock || block instanceof CrumbledStoneBlock) {
				return true;
			}
		}
		return false;
	}

	@Override
	public InteractionResult use(Level level, Player player, InteractionHand hand) {
		ItemStack stack = player.getItemInHand(hand);
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) {
			return InteractionResult.SUCCESS;
		}
		if (level.dimension() != Level.END || !onIsland(level, sp)) {
			tell(sp, "island");
			return InteractionResult.FAIL;
		}
		if (WorldTiers.of(sp) != WorldTiers.Tier.LEGEND && !sp.isCreative()) {
			tell(sp, "tier", WorldTiers.Tier.LEGEND.title());
			return InteractionResult.FAIL;
		}
		if (!BossConstellations.has(sp, "jaymoskingdoms:sun_herald") && !sp.isCreative()) {
			tell(sp, "herald");
			return InteractionResult.FAIL;
		}
		if (!server.getEntitiesOfClass(VoidSovereign.class, new AABB(sp.blockPosition()).inflate(PRESENT_RANGE), e -> e.isAlive()).isEmpty()) {
			sp.sendOverlayMessage(Component.translatable("block.jaymoskingdoms.storm_altar.present").withColor(VoidSovereign.COLOR));
			return InteractionResult.FAIL;
		}
		if (!sp.hasInfiniteMaterials()) {
			stack.shrink(1);
		}
		Vec3 look = sp.getLookAngle().multiply(1, 0, 1);
		Vec3 ahead = look.lengthSqr() < 1.0E-4 ? new Vec3(0, 0, 1) : look.normalize();
		Vec3 at = sp.position().add(ahead.scale(AHEAD));
		float yaw = sp.getYRot() + 180.0F;
		server.playSound(null, sp.blockPosition(), SoundEvents.WARDEN_EMERGE, SoundSource.HOSTILE, 3.0F, 0.5F);
		for (int t = 0; t < RITE_TICKS; t += 4) {
			int tick = t;
			BossRites.later(server, t + 1, () -> {
				server.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + tick / 20.0, at.z, 40, 1.5, 1, 1.5, 0.1);
				if (tick % 20 == 0) {
					Fx.ring(server, at.add(0, 0.2, 0), 4.0F - tick / 30.0F, VoidSovereign.COLOR);
				}
			});
		}
		BossRites.later(server, RITE_TICKS, () -> {
			VoidSovereign boss = Stars.VOID_SOVEREIGN.create(server, EntitySpawnReason.MOB_SUMMONED);
			if (boss == null) {
				return;
			}
			BlockPos g = BlockPos.containing(at);
			for (int i = 0; i < 24 && g.getY() > server.getMinY() + 6 && !server.getBlockState(g.below()).isSolid(); i++) {
				g = g.below();
			}
			boss.snapTo(at.x, g.getY(), at.z, yaw, 0.0F);
			boss.setHome(g);
			server.addFreshEntity(boss);
			Fx.blast(server, Vec3.atCenterOf(g).add(0, 2, 0), 5.0F, VoidSovereign.COLOR);
			server.sendParticles(ParticleTypes.EXPLOSION_EMITTER, at.x, g.getY() + 2, at.z, 2, 1, 1, 1, 0);
			server.playSound(null, g, SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 4.0F, 0.4F);
		});
		return InteractionResult.CONSUME;
	}
}
