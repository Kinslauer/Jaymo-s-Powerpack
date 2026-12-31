package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Knowledge;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Enchanter glowing trance work scene in {@link WorkScenes}: a town Librarian (or Court Wizard) near an
 * {@link Blocks#ENCHANTING_TABLE} fetches a book and lapis from {@link Storage}, enters a visible glowing trance at
 * the table, and fulfills enchanted book orders back into {@link Storage}.
 * <p>
 * Respects Knowledge Level 3 ({@link Knowledge#ENCHANTING}, Skeleton Lord slain): towns will not fulfill enchanting
 * book orders until at least one player on the server has unlocked Knowledge Level 3.
 */
public final class EnchanterOrders {
	static final int TABLE_REACH = 8;
	static final int LAPIS_COST = 2, DEFAULT_TARGET_BOOKS = 2, ENCHANT_POWER = 15;
	static final double ARRIVE = 2.2;
	static final float WALK = 0.55F;
	static final int TRANCE_TICKS = 160, TRIP_MAX = 600;
	static final long COOLDOWN_TICKS = 1200L;
	static final int TRANCE_COLOR = 0x9C6BFF;

	private static final class Order {
		final BlockPos table;
		final BlockPos depot;
		final int factionId;
		final long started;
		boolean fetched;
		long tranceStarted = -1L;

		Order(BlockPos table, BlockPos depot, int factionId, long started) {
			this.table = table;
			this.depot = depot;
			this.factionId = factionId;
			this.started = started;
		}
	}

	private static final Map<UUID, Order> ORDERS = new HashMap<>();
	private static final Map<UUID, Long> COOLDOWN = new HashMap<>();

	private EnchanterOrders() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ORDERS.clear();
			COOLDOWN.clear();
		});
	}

	/** A held-out suit piece, paid for in the town's currency at a working table. */
	public static boolean suitOrder(ServerPlayer player, Villager v) {
		if (!(v.level() instanceof ServerLevel level) || player.level() != level || player.distanceToSqr(v) > 16
			|| busy(v) || v.isBaby() || (!v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)
			&& v.getVillagerData().profession().value() != Professions.WIZARD)) return false;
		Faction town = TownWork.realm(level, v.blockPosition());
		BlockPos table = findEnchantingTable(level, v.blockPosition());
		return town != null && table != null && table.closerThan(v.blockPosition(), 4)
			&& com.jaymoskingdoms.money.Money.chargeCoin(player, Currencies.of(level.getServer(), town), 1);
	}

	static boolean busy(Villager v) {
		return ORDERS.containsKey(v.getUUID());
	}

	/**
	 * Called from {@link WorkScenes} for a librarian (or wizard). Returns true while the villager is fetching books/lapis
	 * or channeling the glowing trance at an enchanting table.
	 */
	static boolean step(ServerLevel level, Villager v, BlockPos site, long now) {
		if (!v.getVillagerData().profession().is(VillagerProfession.LIBRARIAN)
			&& v.getVillagerData().profession().value() != Professions.WIZARD) {
			return false;
		}
		Order order = ORDERS.get(v.getUUID());
		if (order == null) {
			if (now < COOLDOWN.getOrDefault(v.getUUID(), 0L) || !enchantingUnlocked(level.getServer())) {
				return false;
			}
			Faction f = TownWork.realm(level, site);
			if (f == null || !Storage.loaded(level, f)) {
				return false;
			}
			int targetBooks = Math.max(DEFAULT_TARGET_BOOKS, StockOrders.target(level.getServer(), f.id(), Items.ENCHANTED_BOOK));
			if (Storage.count(level, f, Items.ENCHANTED_BOOK) >= targetBooks
				|| Storage.count(level, f, Items.BOOK) < 1
				|| Storage.count(level, f, Items.LAPIS_LAZULI) < LAPIS_COST) {
				return false;
			}
			BlockPos table = findEnchantingTable(level, site);
			if (table == null) {
				return false;
			}
			order = new Order(table, Builders.depot(f), f.id(), now);
			ORDERS.put(v.getUUID(), order);
		}
		if (now - order.started > TRIP_MAX || Downed.isDowned(v) || Frights.afraid(v.getUUID())
			|| !level.getBlockState(order.table).is(Blocks.ENCHANTING_TABLE)) {
			abort(v);
			return false;
		}
		Faction f = Factions.get(level.getServer(), order.factionId);
		if (f == null || f.fallen() || !Storage.loaded(level, f)) {
			abort(v);
			return false;
		}
		// Phase 1: Walk to storehouse depot to fetch book + lapis
		if (!order.fetched) {
			Vec3 depotPos = Vec3.atCenterOf(order.depot);
			if (v.position().distanceToSqr(depotPos) > ARRIVE * ARRIVE * 1.6) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, order.depot, WALK, 1);
				return true;
			}
			ItemStack book = Storage.take(level, f, Items.BOOK, 1);
			ItemStack lapis = Storage.take(level, f, Items.LAPIS_LAZULI, LAPIS_COST);
			if (book.isEmpty() || lapis.getCount() < LAPIS_COST) {
				if (!book.isEmpty()) {
					Storage.put(level, f, book);
				}
				if (!lapis.isEmpty()) {
					Storage.put(level, f, lapis);
				}
				abort(v);
				COOLDOWN.put(v.getUUID(), now + COOLDOWN_TICKS);
				return false;
			}
			order.fetched = true;
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(Items.BOOK));
			level.playSound(null, order.depot, SoundEvents.BARREL_CLOSE, SoundSource.NEUTRAL, 0.45F, 1.0F);
		}
		// Phase 2: Walk to the enchanting table and enter the glowing trance
		Vec3 tableAt = Vec3.atCenterOf(order.table);
		if (order.tranceStarted < 0L) {
			if (v.position().distanceToSqr(tableAt) > ARRIVE * ARRIVE) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, order.table, WALK, 1);
				return true;
			}
			order.tranceStarted = now;
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(Items.ENCHANTED_BOOK));
			Fx.sigil(level, tableAt.add(0.0, 0.1, 0.0), 1.4F, TRANCE_COLOR, TRANCE_TICKS);
		}
		v.getNavigation().stop();
		v.getLookControl().setLookAt(tableAt.x, tableAt.y + 0.85, tableAt.z);
		if ((now - order.tranceStarted) % 10 == 0) {
			level.sendParticles(ParticleTypes.ENCHANT, tableAt.x, tableAt.y + 1.35, tableAt.z, 8, 0.35, 0.35, 0.35, 0.5);
			level.sendParticles(Fx.rune(TRANCE_COLOR, 0.45F), v.getX(), v.getY() + 1.5, v.getZ(), 3, 0.35, 0.3, 0.35, 0.02);
		}
		if ((now - order.tranceStarted) % 40 == 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, order.table, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.5F, 1.25F);
		}
		// Phase 3: Finish enchanted book and place in storage
		if (now - order.tranceStarted >= TRANCE_TICKS) {
			ItemStack result = EnchantmentHelper.enchantItem(level.getRandom(), new ItemStack(Items.BOOK),
				ENCHANT_POWER, level.registryAccess(), Optional.empty());
			ItemStack left = Storage.put(level, f, result);
			if (!left.isEmpty()) {
				v.spawnAtLocation(level, left);
			}
			level.playSound(null, order.table, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.8F, 1.0F);
			Fx.ring(level, tableAt.add(0.0, 0.8, 0.0), 1.5F, TRANCE_COLOR);
			abort(v);
			COOLDOWN.put(v.getUUID(), now + COOLDOWN_TICKS);
			return false;
		}
		return true;
	}

	private static void abort(Villager v) {
		ORDERS.remove(v.getUUID());
		if (WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	private static boolean enchantingUnlocked(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (Knowledge.has(player, Knowledge.ENCHANTING)) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable BlockPos findEnchantingTable(ServerLevel level, BlockPos site) {
		for (BlockPos p : BlockPos.betweenClosed(site.offset(-TABLE_REACH, -3, -TABLE_REACH),
			site.offset(TABLE_REACH, 3, TABLE_REACH))) {
			if (Loaded.made(level, p) && level.getBlockState(p).is(Blocks.ENCHANTING_TABLE)) {
				return p.immutable();
			}
		}
		return null;
	}
}
