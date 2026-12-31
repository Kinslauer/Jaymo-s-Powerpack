package com.jaymospowers.power.darktide;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.fight.DashBlow;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The Ebb thrust (Andy's pick {@code dt-thrust}): a katana's stroke out of a forward dash, for {@link #FLOW} Flow, carries
 * you up to {@link #MOST} blocks through the first foe and out past it. While {@link #CHAIN_TICKS} last the next stroke that
 * finds a foe ahead is another, at one not cut yet, {@link #CHAIN} in all. The cut itself is the fight core's stroke, landing
 * as its blade meets them on the way through.
 */
final class DarktideEbb {
	/** The most it crosses, and how far past the foe it comes out (blocks); its Flow; how many in a chain, and how long the next may wait (ticks). */
	static final double MOST = 7.0, PAST = 1.8;
	static final float FLOW = 8.0F;
	static final int CHAIN = 3, CHAIN_TICKS = 24;

	private static final class Chain {
		int thrusts;
		long until;
		final Set<UUID> cut = new HashSet<>();
	}

	private static final Map<UUID, Chain> CHAINS = new HashMap<>();

	private DarktideEbb() {
	}

	static void init() {
		DashBlow.register(DarktideEbb::thrown);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CHAINS.remove(handler.player.getUUID()));
	}

	private static boolean thrown(ServerPlayer player, Vec3 way, boolean dashed) {
		boolean trident = DarktideMaelstrom.inMode(player) && player.getMainHandItem().is(net.minecraft.world.item.Items.TRIDENT);
		boolean katana = DarktideWeapons.isKatana(player.getMainHandItem());
		if (!dashed && !CHAINS.containsKey(player.getUUID()) || !DarktidePower.has(player) || (!katana && !trident)) {
			return false;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		// Deep Stinger: corkscrew drill of dark water when wielding Maelstrom trident or at full Stillness (level 3)
		boolean deepStinger = dashed && (trident || DarktideStillness.level(player) >= DarktideStillness.MAX_LEVEL);
		if (deepStinger && DarktidePower.spendFlowQuietly(player, FLOW * 1.5F)) {
			Vec3 dir = way.normalize();
			double dist = 11.0;
			Vec3 from = player.position().add(0.0, player.getBbHeight() * 0.55, 0.0);
			Vec3 dest = player.position().add(dir.scale(dist));
			net.minecraft.world.phys.HitResult wall = level.clip(new net.minecraft.world.level.ClipContext(from, dest.add(0.0, 0.5, 0.0),
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
			if (wall.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
				dest = wall.getLocation().subtract(dir.scale(0.8));
			}
			float drillDmg = DarktideMoves.weapon(player) * 0.65F;
			for (LivingEntity foe : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().expandTowards(dest.subtract(player.position())).inflate(1.6),
				e -> e.isAlive() && !e.isSpectator() && !DarktideMoves.friendly(player, e) && !player.isAlliedTo(e))) {
				for (int h = 0; h < 3 && foe.isAlive(); h++) {
					DarktideMoves.hit(player, foe, drillDmg);
				}
				foe.setDeltaMovement(dir.scale(0.9).add(0.0, 0.25, 0.0));
				foe.needsSync = true;
			}
			player.teleportTo(dest.x, dest.y, dest.z);
			MagicFx.beam(level, from, dest.add(0.0, 0.6, 0.0), 0.45F, DarktideLooks.DEEP, 10);
			MagicFx.ring(level, dest.add(0.0, 0.6, 0.0), dir, 2.0F, DarktideLooks.PALE, 10);
			DarktideLooks.ink(level, dest.add(0.0, 0.5, 0.0), 20, 0.6);
			level.playSound(null, dest.x, dest.y, dest.z, SoundEvents.TRIDENT_RIPTIDE_3, SoundSource.PLAYERS, 1.0F, 0.85F);
			com.jaymospowers.combat.Flourish.note(player, "darktide:deep_stinger", 14);
			return true;
		}
		Chain chain = CHAINS.get(player.getUUID());
		if (dashed || chain == null || now > chain.until || chain.thrusts >= CHAIN) {
			CHAINS.remove(player.getUUID());
			chain = null;
			if (!dashed) {
				return false;
			}
		}
		if (chain != null && DashBlow.foe(player, way, MOST, chain.cut) == null || !DarktidePower.spendFlowQuietly(player, FLOW)) {
			return false;
		}
		if (chain == null) {
			chain = new Chain();
			CHAINS.put(player.getUUID(), chain);
		}
		chain.thrusts++;
		chain.until = now + CHAIN_TICKS;
		LivingEntity foe = DashBlow.carry(player, way, MOST, PAST, chain.cut);
		Vec3 to = foe == null ? way : foe.position().subtract(player.position()).multiply(1.0, 0.0, 1.0).normalize();
		Vec3 from = player.position().add(0.0, player.getBbHeight() * 0.55, 0.0);
		MagicFx.stroke(level, from, from.add(to.scale(foe == null ? MOST : Math.min(MOST, player.distanceTo(foe) + PAST))), 0.18F, DarktideLooks.PALE);
		DarktideLooks.ink(level, player.position().add(0.0, 0.3, 0.0), 10, 0.3);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RIPTIDE_1, SoundSource.PLAYERS, 0.6F, 1.5F);
		Set<UUID> cut = chain.cut;
		if (foe != null) {
			cut.add(foe.getUUID());
		}
		DashBlow.lands(player, struck -> {
			cut.add(struck.getUUID());
			Vec3 at = struck.position().add(0.0, struck.getBbHeight() * 0.55, 0.0);
			DarktideLooks.cut(level, player.position(), at, 1.6, 0.14F, DarktideLooks.PALE);
			DarktideLooks.ink(level, at, 8, 0.25);
		});
		return true;
	}
}
