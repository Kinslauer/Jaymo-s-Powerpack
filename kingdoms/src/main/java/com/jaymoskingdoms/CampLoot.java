package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, the captive-escape picks): what a camp takes off a captive ({@link Captors#take}). The chief looks it
 * over first and puts on any piece better than his own ({@link #chiefWears}: "this is my size?!" over his head); the rest is
 * shared out as before ({@link Captors}), and what nobody wears goes in his chest, locked ({@link #lockAway}): the one at the
 * back of his tent, or one set down by the camp's seat where there's no tent. The chief carries its key ({@link #KEY_ON}):
 * lifted off him asleep, from behind or lying downed ({@link Pickpocket}), or taken from his body when he dies. A lockpick
 * opens the chest as any locked chest ({@link Locks}). A chief who isn't about when it's filled looks it over, puts on what's
 * better and takes up the key when he next is ({@link #OWED}).
 */
final class CampLoot {
	/** A chest key's lock id: this, with the camp's id in the low half. */
	static final long KEY_BASE = 0x4348535400000000L;
	/** How near the chief's place (blocks) his chest is looked for. */
	static final int CHEST_NEAR = 4;
	/** The lock's level (Lockpicking's 1-5). */
	static final int LOCK_LEVEL = 3;
	/** The chief's line, of these many. */
	static final int LINES = 3;
	static final double SPEECH = 24.0;

	/** On a chief: the camp whose chest key he has on him. */
	static final AttachmentType<Integer> KEY_ON = AttachmentRegistry.create(JaymosKingdoms.id("camp_chest_key_on"), builder -> builder.persistent(Codec.INT));
	/**
	 * On the overworld: camp id → its chest, filled while its chief was away (not loaded). He looks it over and takes up its
	 * key when he's next about ({@link #lookOver}).
	 */
	static final AttachmentType<Map<String, BlockPos>> OWED = AttachmentRegistry.create(JaymosKingdoms.id("camp_chest_owed"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	/** Chiefs come about with a chest to look over: seen to on the next tick, not as they load. */
	private static final List<Mob> ABOUT = new ArrayList<>();

	private CampLoot() {
	}

	static void register() {
		// the key falls where he does
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Integer camp = entity.getAttached(KEY_ON);
			if (camp != null && entity.level() instanceof ServerLevel level) {
				entity.removeAttached(KEY_ON);
				entity.spawnAtLocation(level, key(camp));
			}
		});
		// a chief who was away when a captive's things were locked up looks them over when he's about again
		ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> {
			if (entity instanceof Mob m && world == Factions.level(world.getServer()) && !world.getAttachedOrElse(OWED, Map.of()).isEmpty()) {
				ABOUT.add(m);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!ABOUT.isEmpty()) {
				List<Mob> about = new ArrayList<>(ABOUT);
				ABOUT.clear();
				for (Mob m : about) {
					lookOver(Factions.level(server), m);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> ABOUT.clear());
		// lying downed, it's taken off him from the body menu
		PowersCompat.bodyOption("chest_key", 45, (player, body) -> Downed.isDowned(body) && keyOn(body), (player, body) -> {
			ItemStack key = liftKey(body);
			if (!key.isEmpty() && !player.getInventory().add(key)) {
				player.drop(key, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			return false;
		});
	}

	/** {@code e} has a camp's chest key on him. */
	static boolean keyOn(LivingEntity e) {
		return e.hasAttached(KEY_ON);
	}

	/** Lifted from {@code mark}: the chest key, if he has it; else nothing. */
	static ItemStack liftKey(LivingEntity mark) {
		Integer camp = mark.getAttached(KEY_ON);
		if (camp == null) {
			return ItemStack.EMPTY;
		}
		mark.removeAttached(KEY_ON);
		return key(camp);
	}

	/** The key to camp {@code camp}'s chest. */
	static ItemStack key(int camp) {
		ItemStack key = new ItemStack(Locks.KEY);
		key.set(Locks.LOCK_ID, id(camp));
		key.set(DataComponents.ITEM_NAME, Component.translatable("item.jaymoskingdoms.chest_key"));
		return key;
	}

	static long id(int camp) {
		return KEY_BASE | (camp & 0xFFFFFFFFL);
	}

	/** Camp {@code camp}'s chief, if he's about (loaded and alive). */
	static @Nullable Mob chief(ServerLevel level, Faction camp) {
		if (camp.leader().isEmpty()) {
			return null;
		}
		return level.getEntity(camp.leader().get()) instanceof Mob m && m.isAlive() && !m.isRemoved() ? m : null;
	}

	/**
	 * The chief looks {@code taken} over and puts on whatever's better than what he wears: what he had on goes into
	 * {@code putAway}. Returns what's left of {@code taken} for the rest.
	 */
	static List<ItemStack> chiefWears(ServerLevel level, Mob chief, List<ItemStack> taken, List<ItemStack> putAway) {
		List<ItemStack> rest = new ArrayList<>();
		boolean wore = false;
		for (ItemStack stack : taken) {
			EquipmentSlot slot = Captors.slotFor(stack);
			if (slot == null || !(worth(stack, slot) > worth(chief.getItemBySlot(slot), slot) + 0.01)) {
				rest.add(stack);
				continue;
			}
			ItemStack had = chief.getItemBySlot(slot);
			if (!had.isEmpty()) {
				putAway.add(had.copy());
			}
			chief.setItemSlot(slot, stack);
			chief.setGuaranteedDrop(slot);
			wore = true;
		}
		if (wore) {
			brag(level, chief);
		}
		return rest;
	}

	/** "This is my size?!", over his head, and the clink of it going on. */
	private static void brag(ServerLevel level, Mob chief) {
		Speech.say(level, chief, Dialects.trShared(chief, "speech.jaymoskingdoms.loot.my_size." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SPEECH);
		level.playSound(null, chief.getX(), chief.getY(), chief.getZ(), SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	/** How good {@code stack} is worn in {@code slot}: its armour (and half its toughness), or a weapon's damage. */
	static double worth(ItemStack stack, EquipmentSlot slot) {
		if (stack.isEmpty()) {
			return 0.0;
		}
		ItemAttributeModifiers mods = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		if (slot == EquipmentSlot.MAINHAND) {
			return mods.compute(Attributes.ATTACK_DAMAGE, 0.0, slot);
		}
		return mods.compute(Attributes.ARMOR, 0.0, slot) + 0.5 * mods.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot);
	}

	/**
	 * {@code items} go in the chief's chest (at the back of his tent; or one set down by {@code camp}'s seat), locked to the key
	 * he carries. Returns what didn't fit, or everything if there was nowhere to put a chest.
	 */
	static List<ItemStack> lockAway(ServerLevel level, Faction camp, @Nullable Mob chief, List<ItemStack> items) {
		if (items.isEmpty()) {
			return items;
		}
		BlockPos at = chest(level, camp, chief);
		if (at == null || !(level.getBlockEntity(at) instanceof ChestBlockEntity chest)) {
			return items;
		}
		List<ItemStack> left = new ArrayList<>();
		for (ItemStack stack : items) {
			ItemStack rest = stack.copy();
			for (int slot = 0; slot < chest.getContainerSize() && !rest.isEmpty(); slot++) {
				ItemStack in = chest.getItem(slot);
				if (in.isEmpty()) {
					chest.setItem(slot, rest);
					rest = ItemStack.EMPTY;
				} else if (ItemStack.isSameItemSameComponents(in, rest) && in.getCount() < in.getMaxStackSize()) {
					int move = Math.min(rest.getCount(), in.getMaxStackSize() - in.getCount());
					in.grow(move);
					rest.shrink(move);
				}
			}
			if (!rest.isEmpty()) {
				left.add(rest);
			}
		}
		chest.setChanged();
		long id = id(camp.id());
		Locks.put(level, at, new Locks.Fitted(id, Locks.kind(id), LOCK_LEVEL, camp.id(), true, false));
		if (chief != null) {
			chief.setAttached(KEY_ON, camp.id());
		} else {
			Map<String, BlockPos> owed = new HashMap<>(level.getAttachedOrElse(OWED, Map.of()));
			owed.put(Integer.toString(camp.id()), at.immutable());
			level.setAttached(OWED, Map.copyOf(owed));
		}
		return left;
	}

	/** {@code m}, come about: if he's the chief of a camp whose chest was filled while he was away, he looks it over and takes its key. */
	private static void lookOver(ServerLevel level, Mob m) {
		Map<String, BlockPos> owed = level.getAttachedOrElse(OWED, Map.of());
		if (!m.isAlive() || m.isRemoved() || owed.isEmpty()) {
			return;
		}
		for (Map.Entry<String, BlockPos> e : owed.entrySet()) {
			int camp;
			try {
				camp = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			Faction f = Factions.get(level.getServer(), camp);
			if (f != null && !f.leader().map(m.getUUID()::equals).orElse(false)) {
				continue;
			}
			Map<String, BlockPos> left = new HashMap<>(owed);
			left.remove(e.getKey());
			level.setAttached(OWED, Map.copyOf(left));
			if (f == null || f.fallen()) {
				return;
			}
			BlockPos at = e.getValue();
			if (Loaded.made(level, at) && level.getBlockEntity(at) instanceof ChestBlockEntity chest) {
				// what's better than his own he puts on; what he had on goes in, in its place
				boolean wore = false;
				for (int slot = 0; slot < chest.getContainerSize(); slot++) {
					ItemStack stack = chest.getItem(slot);
					EquipmentSlot where = stack.isEmpty() ? null : Captors.slotFor(stack);
					if (where == null || !(worth(stack, where) > worth(m.getItemBySlot(where), where) + 0.01)) {
						continue;
					}
					ItemStack had = m.getItemBySlot(where).copy();
					m.setItemSlot(where, stack.copy());
					m.setGuaranteedDrop(where);
					chest.setItem(slot, had);
					wore = true;
				}
				chest.setChanged();
				if (wore) {
					brag(level, m);
				}
			}
			m.setAttached(KEY_ON, camp);
			return;
		}
	}

	/** The chief's chest: the one nearest his place in his tent; else one set down beside the camp's seat. Null if neither. */
	private static @Nullable BlockPos chest(ServerLevel level, Faction camp, @Nullable Mob chief) {
		if (chief != null && chief.hasHome()) {
			BlockPos home = chief.getHomePosition();
			BlockPos best = null;
			for (BlockPos p : BlockPos.betweenClosed(home.offset(-CHEST_NEAR, -1, -CHEST_NEAR), home.offset(CHEST_NEAR, 1, CHEST_NEAR))) {
				// (not one of the camp's stores)
			if (level.getBlockEntity(p) instanceof ChestBlockEntity && !camp.holdings().storage().contains(p)
				&& (best == null || p.distSqr(home) < best.distSqr(home))) {
					best = p.immutable();
				}
			}
			if (best != null) {
				return best;
			}
		}
		BlockPos seat = camp.seat();
		if (seat == null) {
			return null;
		}
		// (one already set down here before)
		for (BlockPos p : BlockPos.betweenClosed(seat.offset(-3, -1, -3), seat.offset(3, 1, 3))) {
			Locks.Fitted f = Locks.raw(level, p);
			if (f != null && f.key() == id(camp.id()) && level.getBlockEntity(p) instanceof ChestBlockEntity) {
				return p.immutable();
			}
		}
		int[][] around = {{3, 0}, {-3, 0}, {0, 3}, {0, -3}, {2, 2}, {-2, 2}, {2, -2}, {-2, -2}, {3, 1}, {-3, -1}};
		for (int[] d : around) {
			BlockPos p = seat.offset(d[0], 0, d[1]);
			for (int dy = -1; dy <= 1; dy++) {
				BlockPos q = p.above(dy);
				BlockState here = level.getBlockState(q);
				if ((here.isAir() || here.canBeReplaced()) && here.getFluidState().isEmpty() && level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP)
					&& level.setBlock(q, Blocks.CHEST.defaultBlockState(), 3)) {
					return q;
				}
			}
		}
		return null;
	}
}
