package com.jaymoskingdoms;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.conczin.mca.registry.EntitiesMCA;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Andy's nanite pick s5 (2026-12-22, "looters can cut it open, given time"): a looter goes to a cocoon of nanites (Powers), saws
 * at it for a good while, wears and keeps the best of what was in it and leaves the rest lying ({@link Looters}).
 */
public final class LooterCocoonTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** A cocoon of {@code owner}'s, as Powers makes one when they die (its classes aren't here to compile against). */
	@SuppressWarnings("unchecked")
	private static void cocoon(final GameTestHelper helper, final BlockPos pos, final UUID owner, final List<ItemStack> things) {
		final ServerLevel level = helper.getLevel();
		level.setBlock(pos, BuiltInRegistries.BLOCK.getValue(Identifier.parse("jaymosnanites:nanite_cocoon")).defaultBlockState(), 3);
		final BlockEntity cocoon = level.getBlockEntity(pos);
		check(helper, cocoon != null, "Powers' cocoon is there");
		try {
			cocoon.getClass().getMethod("fill", UUID.class, String.class, List.class, long.class).invoke(cocoon, owner, "Dana", things, level.getGameTime());
			final AttachmentType<Map<String, List<GlobalPos>>> all = (AttachmentType<Map<String, List<GlobalPos>>>)
				Class.forName("com.jaymospowers.power.nanite.form.NanoAttachments").getField("COCOONS_WORLD").get(null);
			level.getServer().overworld().setAttached(all, Map.of(owner.toString(), List.of(GlobalPos.of(level.dimension(), pos))));
		} catch (ReflectiveOperationException e) {
			throw helper.assertionException("Powers' cocoon has changed: %s", e);
		}
	}

	@GameTest(maxTicks = 1200)
	public void aLooterCutsACocoonOpenGivenTime(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerLevel level = helper.getLevel();
		final BlockPos pos = helper.absolutePos(new BlockPos(5, 1, 5));
		final UUID owner = UUID.randomUUID();
		cocoon(helper, pos, owner, List.of(new ItemStack(Items.BREAD, 5), new ItemStack(Items.NETHERITE_SWORD), new ItemStack(Items.DIRT, 9)));
		check(helper, PowersCompat.cocoons(level).contains(pos) && owner.equals(PowersCompat.cocoonOwner(level, pos)) && "Dana".equals(PowersCompat.cocoonOwnerName(level, pos)),
			"Kingdoms sees it");
		final Villager looter = (Villager)helper.spawn(EntitiesMCA.MALE_VILLAGER, new BlockPos(1, 1, 1));
		final Vec3 feet = helper.absoluteVec(new Vec3(1.5, 1.0, 1.5));
		looter.snapTo(feet.x, feet.y, feet.z, 0.0F, 0.0F);
		Looters.work(looter, null, pos, level.getGameTime());
		final long began = level.getGameTime();
		helper.succeedWhen(() -> {
			check(helper, PowersCompat.cocoonOwner(level, pos) == null, "still at it");
			check(helper, level.getGameTime() - began >= 600L, "it takes a while: %s ticks", level.getGameTime() - began);
			final ItemStack sword = looter.getItemBySlot(EquipmentSlot.MAINHAND);
			check(helper, sword.is(Items.NETHERITE_SWORD) && owner.equals(TakenGear.owner(sword)), "the sword's in his hand, marked as Dana's: %s", sword);
			check(helper, level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(4.0)).stream().anyMatch(i -> i.getItem().is(Items.DIRT)), "what's worth nothing lies there");
			check(helper, PowersCompat.cocoons(level).isEmpty(), "and it's off the world's list");
			looter.discard();
		});
	}
}
