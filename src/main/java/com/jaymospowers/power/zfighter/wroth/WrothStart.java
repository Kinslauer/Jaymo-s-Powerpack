package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.core.Scout;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where the Vile soul born in the {@link Wroth} wakes (Andy's picks: "the bottom of a hold's crew"): in the hold nearest the
 * world's middle that no other player is one of, on its last rung. Its people made them, and would sell them. The first way up is
 * through the one above ({@link WrothHolds}). The hold is of the side their blood puts them on ({@link WrothSides}).
 */
public final class WrothStart {
	// ---- tuning ----
	/** How far a village is looked for (rings of their spacing), and from how much farther off each time one's taken (blocks). */
	private static final int RINGS = 6, FARTHER = 900, TRIES = 4;
	/** How near the middle of the hold they wake (blocks). */
	private static final double LEAST = 6.0, MOST = 16.0;

	private WrothStart() {
	}

	/** Called by Kingdoms (by name): the hold {@code player} is to wake in; null if there's none. Its land needn't be made yet. */
	public static @Nullable BlockPos hold(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Wroth.level(server);
		if (level == null) {
			return null;
		}
		BlockPos middle = Wroth.middle(server), first = null;
		for (int i = 0; i < TRIES; i++) {
			double a = i * Math.PI * 0.7;
			BlockPos from = i == 0 ? middle : middle.offset(Mth.floor(Math.cos(a) * FARTHER * i), 0, Mth.floor(Math.sin(a) * FARTHER * i));
			BlockPos found = Scout.nearest(level, StructureTags.VILLAGE, from, RINGS);
			if (found == null || !Wroth.stands(server, found.getX(), found.getZ())) {
				continue;
			}
			first = first == null ? found : first;
			WrothHolds.Hold hold = WrothHolds.near(level, found, 96.0);
			if (hold == null || hold.life().side() == WrothSides.blood(player) || hold.crew().stream().noneMatch(m -> m.player() && !m.id().equals(player.getStringUUID()))) {
				return found;
			}
		}
		// (every one near has somebody in it: they share the first)
		return first;
	}

	/** Wakes {@code player} there. False without a hold. */
	public static boolean land(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel level = Wroth.level(server);
		BlockPos at = hold(player);
		if (level == null || at == null) {
			return false;
		}
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				WrothHolds.found(level, level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z));
			}
		}
		WrothHolds.Hold hold = WrothHolds.near(level, at, 96.0);
		if (hold == null) {
			hold = WrothHolds.found(level, at);
		}
		if (hold.life().side() != WrothSides.blood(player) && hold.crew().stream().noneMatch(m -> m.player() && !m.id().equals(player.getStringUUID()))) {
			hold = WrothHolds.turned(level, hold, WrothSides.blood(player));
		}
		// one more on the ladder, at the foot of it, in the place of whoever was there
		List<WrothHolds.Member> crew = new ArrayList<>(hold.crew());
		crew.removeIf(m -> m.id().equals(player.getStringUUID()));
		if (crew.size() >= WrothLife.BODIES) {
			crew.removeLast();
		}
		crew.add(WrothHolds.Member.of(player));
		WrothHolds.put(level, hold.with(crew));
		player.setAttached(Wroth.OF_IT, true);
		WrothUrge.begin(player);
		Vec3 wake = wake(level, player, hold.at());
		player.teleportTo(level, wake.x, wake.y, wake.z, Set.of(), player.getRandom().nextFloat() * 360.0F, 0.0F, true);
		player.resetFallDistance();
		if (player.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
			player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.LEATHER_CHESTPLATE));
		}
		for (ItemStack stack : new ItemStack[] {new ItemStack(Items.STONE_AXE), new ItemStack(Items.ROTTEN_FLESH, 4), new ItemStack(Items.TORCH, 6)}) {
			player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
		}
		return true;
	}

	private static Vec3 wake(ServerLevel level, ServerPlayer player, BlockPos middle) {
		Vec3 best = null;
		for (int i = 0; i < 24; i++) {
			double a = player.getRandom().nextDouble() * Math.PI * 2.0, r = Mth.lerp(player.getRandom().nextDouble(), LEAST, MOST);
			int x = Mth.floor(middle.getX() + Math.cos(a) * r), z = Mth.floor(middle.getZ() + Math.sin(a) * r);
			level.getChunk(x >> 4, z >> 4);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (!level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
				continue;
			}
			// (the lowest of them: the street, not a roof)
			if (best == null || y < best.y) {
				best = new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		return best != null ? best : Vec3.atBottomCenterOf(middle.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, middle.getX(), middle.getZ())));
	}
}
