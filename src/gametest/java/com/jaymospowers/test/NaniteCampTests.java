package com.jaymospowers.test;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.camp.FieldNotes;
import com.jaymospowers.power.nanite.camp.NaniteCampPiece;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.mob.NaniteMobs;
import com.jaymospowers.power.nanite.server.NaniteDeeds;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;

/** Game tests for the abandoned nanite camps and the Nanites advancements. */
public final class NaniteCampTests {
	private static final int APART = 6;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Builds one, and checks what every camp has: the notes, a chest with its own loot, and cubes in the cracked tank's water. */
	private static List<Entity> build(final GameTestHelper helper, final boolean bunker) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(0, 1, 0));
		final NaniteCampPiece piece = new NaniteCampPiece(level.getRandom(), at.getX(), at.getY(), at.getZ(), bunker);
		final BoundingBox around = new BoundingBox(at.getX() - 4, level.getMinY(), at.getZ() - 4, at.getX() + 13, level.getMaxY(), at.getZ() + 13);
		piece.postProcess(level, level.structureManager(), level.getChunkSource().getGenerator(), level.getRandom(), around, ChunkPos.containing(at), at);
		final AABB box = AABB.of(piece.getBoundingBox()).inflate(1.0);
		int notes = 0, chests = 0, water = 0;
		for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(box.getMinPosition()), BlockPos.containing(box.getMaxPosition()))) {
			if (level.getBlockEntity(p) instanceof LecternBlockEntity lectern && FieldNotes.is(lectern.getBook())) {
				notes++;
			} else if (level.getBlockEntity(p) instanceof ChestBlockEntity chest) {
				check(helper, (bunker ? NaniteCampPiece.BUNKER_CHEST : NaniteCampPiece.CAMP_CHEST).equals(chest.getLootTable()), "its own loot in the chest");
				chest.unpackLootTable(null);
				check(helper, !chest.isEmpty(), "and something in it");
				chests++;
			} else if (level.getBlockState(p).is(Blocks.WATER)) {
				water++;
			}
		}
		check(helper, notes == 1 && chests == 1 && water >= 1, "notes %s, chests %s, water %s", notes, chests, water);
		final List<Entity> in = level.getEntitiesOfClass(Entity.class, box, e -> e instanceof Display.BlockDisplay || e instanceof Zombie);
		check(helper, in.stream().filter(e -> e instanceof Display.BlockDisplay).count() == 3, "three cubes in the tank");
		return in;
	}

	@GameTest(padding = APART, skyAccess = true)
	public void aCampStandsOnTheGround(final GameTestHelper helper) {
		for (int x = -1; x < 10; x++) {
			for (int z = -1; z < 10; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final List<Entity> in = build(helper, false);
		check(helper, in.stream().noneMatch(e -> e instanceof Zombie), "nobody's home");
		in.forEach(Entity::discard);
		helper.succeed();
	}

	@GameTest(padding = APART)
	public void aBunkerIsGuarded(final GameTestHelper helper) {
		final List<Entity> in = build(helper, true);
		check(helper, in.stream().filter(e -> e instanceof Zombie zombie && NaniteMobs.is(zombie)).count() == 2, "two nanite zombies");
		in.forEach(Entity::discard);
		helper.succeed();
	}

	@GameTest
	public void campsAreInTheWorldsList(final GameTestHelper helper) {
		final var structures = helper.getLevel().registryAccess().lookupOrThrow(Registries.STRUCTURE);
		for (String name : List.of("nanite_camp", "nanite_bunker")) {
			final var structure = structures.getOrThrow(ResourceKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, name)));
			check(helper, structure.value().biomes().size() >= 14, "%s has its biomes", name);
		}
		helper.succeed();
	}

	/** Each deed is given once, the four first steps make one, and every challenge together makes All of It. */
	@GameTest
	public void deedsAreGiven(final GameTestHelper helper) {
		final ServerPlayer player = helper.makeMockServerPlayerInLevel(); // (a stand-in player is never given advancements)
		final var all = helper.getLevel().getServer().getAdvancements();
		int count = 0;
		for (AdvancementHolder holder : all.getAllAdvancements()) {
			if (holder.id().getNamespace().equals(NaniteBody.MOD_ID) && holder.id().getPath().startsWith("nanotech/")) {
				check(helper, all.tree().get(holder) != null, "%s hangs in the tab", holder.id());
				count++;
			}
		}
		check(helper, count == 34, "all of them load (%s)", count);
		FieldNotes.opened(player, FieldNotes.book());
		check(helper, NaniteDeeds.done(player, "someone_elses_notes"), "reading the notes");
		NaniteDeeds.look(player, NanoAttachments.get(player).withAbsorbed(true));
		check(helper, NaniteDeeds.done(player, "part_of_you") && NaniteDeeds.done(player, "root"), "nanites in them");
		for (String step : List.of("scan", "thrust", "glide")) {
			NaniteDeeds.step(player, step);
		}
		check(helper, !NaniteDeeds.done(player, "up_and_away"), "three steps of four");
		NaniteDeeds.landed(player, 20.0);
		check(helper, NaniteDeeds.done(player, "up_and_away") && !NaniteDeeds.done(player, "three_point_landing"), "a landing, not from high enough");
		NaniteDeeds.landed(player, 60.0);
		check(helper, NaniteDeeds.done(player, "three_point_landing"), "from high enough");
		player.setAttached(NanoAttachments.GUARD_START, 5L);
		NaniteDeeds.held(player, 15.0F);
		player.setAttached(NanoAttachments.GUARD_START, 9L);
		NaniteDeeds.held(player, 15.0F);
		check(helper, !NaniteDeeds.done(player, "hold_the_line"), "two guards don't add up");
		NaniteDeeds.held(player, 6.0F);
		check(helper, NaniteDeeds.done(player, "hold_the_line"), "one guard held");
		check(helper, !NaniteDeeds.done(player, "all_of_it"), "not all of them yet");
		NaniteDeeds.CHALLENGES.forEach(name -> NaniteDeeds.challenge(player, name));
		check(helper, NaniteDeeds.done(player, "all_of_it"), "all of them");
		helper.succeed();
	}
}
