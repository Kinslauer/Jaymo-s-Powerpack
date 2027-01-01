package com.jaymoskingdoms.fieldguide;

import com.jaymoskingdoms.fight.stealth.TrailReading;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;

/** Andy (2026-12-31): a beast's trail is followed by "only rangers and that perk", and a Ranger studies from further off. */
public final class StudyingTests {
	private static ServerPlayer player(final GameTestHelper helper) {
		final UUID id = UUID.randomUUID();
		return FakePlayer.get(helper.getLevel(), new GameProfile(id, "study" + id.toString().substring(0, 8)));
	}

	@GameTest
	public void onlyRangersAndReadersTrack(final GameTestHelper helper) {
		final ServerPlayer plain = player(helper), ranger = player(helper), reader = player(helper);
		ranger.setAttached(Classes.CLASS, new Classes.Chosen(Classes.PlayerClass.RANGER.key(), "", List.of(), 0));
		reader.setAttached(Skills.PROGRESS, new Skills.Progress(Map.of(), Map.of(Skills.Perk.READ_THE_GROUND.key(), 1)));
		helper.assertTrue(TrailReading.follows(plain) < 0, "anyone can track");
		helper.assertTrue(TrailReading.follows(ranger) == 1, "a Ranger should track as the best reader does");
		helper.assertTrue(TrailReading.follows(reader) == 0, "the perk's first rank should track as it reads");
		helper.assertTrue(Studying.reach(ranger) > Studying.reach(plain) && Studying.reach(reader) == Studying.reach(plain), "only a Ranger studies from further off");
		helper.succeed();
	}
}
