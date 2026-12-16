package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Blacksmith gear recycling at the forge: melts worn-out or surplus iron and bronze tools/armour from {@link Storage}
 * back into ingots at the forge furnace, complementing {@link WorkScenes} and {@link SmithMending}.
 */
public final class SmithRecycling {
	static final int FORGE_REACH = 8;
	static final float WORN_THRESHOLD = 0.5F;
	static final int SURPLUS_KEEP = 2;
	static final double ARRIVE = 2.2;
	static final float WALK = 0.55F;
	static final int MELT_TICKS = 100, TRIP_MAX = 400;
	static final long COOLDOWN_TICKS = 600L;

	private static final class Job {
		final BlockPos furnace;
		final int factionId;
		final ItemStack scrap;
		final boolean bronze;
		final long started;
		long arrived = -1L;

		Job(BlockPos furnace, int factionId, ItemStack scrap, boolean bronze, long started) {
			this.furnace = furnace;
			this.factionId = factionId;
			this.scrap = scrap;
			this.bronze = bronze;
			this.started = started;
		}
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();
	private static final Map<UUID, Long> COOLDOWN = new HashMap<>();

	private SmithRecycling() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			COOLDOWN.clear();
		});
	}

	static boolean busy(Villager v) {
		return JOBS.containsKey(v.getUUID());
	}

	/**
	 * Called from {@link WorkScenes} when a smith has no regular crafting batch or wants to recycle scrap.
	 * Returns true while recycling a piece at the forge.
	 */
	static boolean step(ServerLevel level, Villager v, BlockPos site, long now) {
		var prof = v.getVillagerData().profession();
		if (!prof.is(VillagerProfession.ARMORER) && !prof.is(VillagerProfession.TOOLSMITH) && !prof.is(VillagerProfession.WEAPONSMITH)) {
			return false;
		}
		Job job = JOBS.get(v.getUUID());
		if (job == null) {
			if (now < COOLDOWN.getOrDefault(v.getUUID(), 0L)) {
				return false;
			}
			Faction f = TownWork.realm(level, site);
			if (f == null || !Storage.loaded(level, f)) {
				return false;
			}
			BlockPos smeltery = TownSmelteries.near(level, site, TownSmelteries.NEAR);
			if (smeltery != null && TownSmelteries.Reach.formed(level, smeltery)) {
				// (Andy's smeltery pick j1) the melting is done at the town's smeltery now (SmelteryWork)
				return false;
			}
			BlockPos furnace = findFurnace(level, site);
			if (furnace == null) {
				return false;
			}
			ItemStack taken = takeRecyclable(level, f);
			if (taken.isEmpty()) {
				COOLDOWN.put(v.getUUID(), now + COOLDOWN_TICKS);
				return false;
			}
			job = new Job(furnace, f.id(), taken, isBronzeGear(taken), now);
			JOBS.put(v.getUUID(), job);
			v.setItemSlot(EquipmentSlot.OFFHAND, WorkScenes.marked(taken.getItem()));
		}
		if (now - job.started > TRIP_MAX || Downed.isDowned(v) || Frights.afraid(v.getUUID())) {
			refundAndAbort(level, v, job);
			return false;
		}
		Vec3 at = Vec3.atCenterOf(job.furnace);
		if (job.arrived < 0L) {
			if (v.position().distanceToSqr(at) > ARRIVE * ARRIVE) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, job.furnace, WALK, 1);
				return true;
			}
			job.arrived = now;
		}
		v.getNavigation().stop();
		v.getLookControl().setLookAt(at.x, at.y, at.z);
		if ((now - job.arrived) % 10 == 0) {
			level.sendParticles(ParticleTypes.FLAME, at.x, at.y + 0.6, at.z, 3, 0.2, 0.15, 0.2, 0.01);
			level.sendParticles(Fx.spark(job.bronze ? 0xE09B40 : 0xFFB850, 0.3F), at.x, at.y + 0.8, at.z, 3, 0.15, 0.1, 0.15, 0.04);
		}
		if ((now - job.arrived) % 25 == 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, job.furnace, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.7F, 1.0F);
		}
		if (now - job.arrived >= MELT_TICKS) {
			Faction f = Factions.get(level.getServer(), job.factionId);
			Item ingot = job.bronze ? bronzeIngot() : Items.IRON_INGOT;
			int yield = isHeavyGear(job.scrap) ? 2 : 1;
			if (f != null && !f.fallen() && Storage.loaded(level, f)) {
				Storage.put(level, f, ingot, yield);
			} else {
				v.spawnAtLocation(level, new ItemStack(ingot, yield));
			}
			level.playSound(null, job.furnace, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 1.3F);
			JOBS.remove(v.getUUID());
			if (WorkScenes.isMarked(v.getOffhandItem())) {
				v.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
			}
			COOLDOWN.put(v.getUUID(), now + COOLDOWN_TICKS);
			return false;
		}
		return true;
	}

	private static void refundAndAbort(ServerLevel level, Villager v, Job job) {
		JOBS.remove(v.getUUID());
		if (WorkScenes.isMarked(v.getOffhandItem())) {
			v.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		Faction f = Factions.get(level.getServer(), job.factionId);
		if (f != null && !f.fallen() && Storage.loaded(level, f)) {
			Storage.put(level, f, job.scrap);
		}
	}

	/** Withdraws one worn-out or surplus iron/bronze tool or armour piece from {@code f}'s storage. */
	static ItemStack takeRecyclable(ServerLevel level, Faction f) {
		Map<Item, Integer> counts = new HashMap<>();
		for (Container c : Storage.containers(level, f)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (!st.isEmpty() && isRecyclable(st)) {
					counts.merge(st.getItem(), st.getCount(), Integer::sum);
				}
			}
		}
		for (Container c : Storage.containers(level, f)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				ItemStack st = c.getItem(i);
				if (st.isEmpty() || !isRecyclable(st)) {
					continue;
				}
				boolean worn = st.isDamageableItem() && st.getDamageValue() >= st.getMaxDamage() * WORN_THRESHOLD;
				boolean surplus = counts.getOrDefault(st.getItem(), 0) > SURPLUS_KEEP;
				if (worn || surplus) {
					ItemStack taken = c.removeItem(i, 1);
					c.setChanged();
					return taken;
				}
			}
		}
		return ItemStack.EMPTY;
	}

	private static boolean isRecyclable(ItemStack stack) {
		if (!stack.isDamageableItem() || stack.isEnchanted()) {
			return false;
		}
		return isIronGear(stack) || isBronzeGear(stack);
	}

	private static boolean isIronGear(ItemStack stack) {
		Item item = stack.getItem();
		if (item == Items.IRON_SWORD || item == Items.IRON_PICKAXE || item == Items.IRON_AXE || item == Items.IRON_SHOVEL
			|| item == Items.IRON_HOE || item == Items.IRON_HELMET || item == Items.IRON_CHESTPLATE
			|| item == Items.IRON_LEGGINGS || item == Items.IRON_BOOTS) {
			return true;
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(item);
		return id.getPath().contains("iron_") && (id.getPath().contains("helmet") || id.getPath().contains("chest")
			|| id.getPath().contains("leggings") || id.getPath().contains("boots") || id.getPath().contains("sword"));
	}

	private static boolean isBronzeGear(ItemStack stack) {
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return id.getPath().contains("bronze");
	}

	private static boolean isHeavyGear(ItemStack stack) {
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return path.contains("chestplate") || path.contains("cuirass") || path.contains("leggings") || path.contains("greaves");
	}

	private static Item bronzeIngot() {
		for (Item item : BuiltInRegistries.ITEM) {
			if (new ItemStack(item).is(Armory.BRONZE_INGOTS)) {
				return item;
			}
		}
		return Items.COPPER_INGOT;
	}

	private static @Nullable BlockPos findFurnace(ServerLevel level, BlockPos site) {
		for (BlockPos p : BlockPos.betweenClosed(site.offset(-FORGE_REACH, -3, -FORGE_REACH),
			site.offset(FORGE_REACH, 3, FORGE_REACH))) {
			if (Loaded.made(level, p)) {
				var st = level.getBlockState(p);
				if (st.is(Blocks.BLAST_FURNACE) || st.is(Blocks.FURNACE)) {
					return p.immutable();
				}
			}
		}
		return null;
	}
}
