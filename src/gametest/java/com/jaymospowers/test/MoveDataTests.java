package com.jaymospowers.test;

import com.jaymospowers.combat.moves.MoveData;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.FileToIdConverter;

/** The Within move files (data/jaymospowers/within_moves): one that doesn't read is dropped whole, with only a log line. */
public class MoveDataTests {
	@GameTest
	public void everyMoveFileLoads(final GameTestHelper helper) {
		final FileToIdConverter files = FileToIdConverter.json("within_moves");
		final List<String> names = files.listMatchingResources(helper.getLevel().getServer().getResourceManager()).keySet().stream()
			.map(file -> files.fileToId(file).getPath()).sorted().toList();
		helper.assertTrue(names.contains("ab_nanite"), "the move files should be found at all");
		final List<String> dropped = names.stream().filter(name -> MoveData.group(name) == null).toList();
		helper.assertTrue(dropped.isEmpty(), "move files that didn't load: " + dropped);
		helper.assertTrue(!MoveData.abilities("nanite").isEmpty(), "the nanite body should have its abilities");
		helper.succeed();
	}
}
