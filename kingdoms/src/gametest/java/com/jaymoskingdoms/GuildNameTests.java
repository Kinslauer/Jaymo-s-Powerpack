package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Dread;
import com.jaymoskingdoms.fight.combat.Fear;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** A player's own name in the guild: the rank and its mark, the seals, the horn. */
public final class GuildNameTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	@GameTest
	public void finishedJobsRaiseTheRankAndTheMarkFollows(final GameTestHelper helper) {
		final var player = helper.makeMockServerPlayerInLevel();
		final var other = helper.makeMockServerPlayerInLevel();
		try {
			check(helper, GuildRank.step(player) == 0 && GuildRank.hireLevels(player) == 0 && GuildRank.hireLevels(null) == 0, "a Fresh Hand to begin with");
			for (int i = 0; i < GuildRank.STEPS.length; i++) {
				check(helper, GuildRank.step(GuildRank.STEPS[i]) == i && (i == 0 || GuildRank.step(GuildRank.STEPS[i] - 1) == i - 1), "where step " + i + " begins");
			}
			final ItemStack mark = GuildRank.mark(player);
			player.getInventory().add(mark);
			check(helper, GuildRank.marked(player), "the mark is theirs");
			for (int i = 0; i < GuildRank.STEPS[2]; i++) {
				GuildHouses.worked(player, GuildHouses.House.values()[i % 3], TavernGuild.QUEST);
			}
			check(helper, GuildRank.of(player).jobs() == GuildRank.STEPS[2] && GuildRank.step(player) == 2, "a job counts once, whichever house it was for");
			// (with the owner away: a party home from a trip)
			GuildHouses.worked(helper.getLevel().getServer(), player.getUUID(), GuildHouses.House.COMPASS, TavernGuild.TRIP);
			check(helper, GuildRank.of(player).jobs() == GuildRank.STEPS[2] + 1, "and by the owner's id");
			final ItemStack held = player.getInventory().getItem(0);
			check(helper, GuildRank.look(held).equals("0"), "the mark shows what it did");
			GuildRank.Mark.refresh(helper.getLevel(), other, held);
			check(helper, GuildRank.look(held).equals("0") && !GuildRank.owns(other, held), "somebody else's hands don't change it");
			GuildRank.Mark.refresh(helper.getLevel(), player, held);
			check(helper, GuildRank.look(held).equals("2"), "its owner's do");
		} finally {
			player.discard();
			other.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void aSealShinesForOneHouseAndOnlyWhileItTrustsYou(final GameTestHelper helper) {
		final var player = helper.makeMockServerPlayerInLevel();
		try {
			final var watch = GuildHouses.House.WATCH;
			for (int i = 0; i < 10; i++) {
				GuildHouses.worked(player, watch, TavernGuild.BOUNTY);
			}
			check(helper, GuildHouses.step(player, watch) == GuildSeals.GIVEN_AT, "the Watch trusts them");
			final ItemStack seal = new ItemStack(GuildSeals.ITEMS.get(watch));
			check(helper, !GuildSeals.live(player, seal, watch), "a seal made out to nobody is dull");
			GuildRank.change(player, n -> n.withSeal(watch.key));
			final ItemStack theirs = GuildSeals.make(player, watch);
			check(helper, GuildSeals.live(player, theirs, watch) && GuildRank.look(theirs).equals(GuildSeals.LIVE), "theirs shines");
			GuildRank.change(player, n -> n.withSeal(GuildHouses.House.COMPASS.key));
			check(helper, !GuildSeals.live(player, theirs, watch), "another house's seal dulls it");
			GuildRank.change(player, n -> n.withSeal(watch.key));
			check(helper, GuildSeals.live(player, theirs, watch), "and it comes back");

			// worn, where Powers is there to wear it
			if (PowersCompat.wearCharm(player, theirs.copy())) {
				GuildSeals.look(player);
				check(helper, GuildSeals.has(player, watch), "worn counts as having it");
				check(helper, GuildSeals.steps(player) == 1.0, "the Watch's doesn't quieten steps");
				if (McaCompat.LOADED) {
					final Villager v = McaCompat.visitor(helper.getLevel(), Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1))), null, false);
					check(helper, v != null, "a villager should come");
					try {
						player.snapTo(v.position());
						final var blow = helper.getLevel().damageSources().generic();
						check(helper, GuildSeals.taken(v, blow, 10.0F) == 10.0F, "a stranger takes it all");
						v.setAttached(TavernMembers.MEMBER, new TavernMembers.Member(player.getUUID(), "test"));
						check(helper, Math.abs(GuildSeals.taken(v, blow, 10.0F) - 10.0F * GuildSeals.HARM) < 1.0E-4F, "one of theirs takes less");
					} finally {
						v.discard();
					}
				}
			}
			GuildHouses.worked(player, GuildHouses.House.COMPASS, TavernGuild.QUEST);
			check(helper, GuildHouses.step(player, watch) < GuildSeals.GIVEN_AT && !GuildSeals.live(player, theirs, watch), "trust lost, and it's dull");
			GuildSeals.look(player);
			check(helper, GuildSeals.off(1) == 1 && GuildSeals.off(50) == 4, "what the Compass's takes off");
		} finally {
			player.discard();
		}
		helper.succeed();
	}

	@GameTest
	public void theHornSteadiesOnlyThoseTravellingWithYou(final GameTestHelper helper) {
		if (!McaCompat.LOADED) {
			helper.succeed();
			return;
		}
		final var level = helper.getLevel();
		final var player = helper.makeMockServerPlayerInLevel();
		final Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 2, 1)));
		player.snapTo(at);
		final Villager with = McaCompat.visitor(level, at, null, false), home = McaCompat.visitor(level, at.add(1.0, 0.0, 0.0), null, false);
		final var foe = EntityTypes.ZOMBIE.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
		try {
			check(helper, with != null && home != null && foe != null, "they should come");
			foe.snapTo(at.add(3.0, 0.0, 0.0));
			level.addFreshEntity(foe);
			for (final Villager v : new Villager[] {with, home}) {
				v.setAttached(TavernMembers.MEMBER, new TavernMembers.Member(player.getUUID(), "test"));
			}
			check(helper, McaCompat.follow(with, player) && player.getUUID().equals(McaCompat.following(with)), "one goes with the player");
			for (final Villager v : new Villager[] {with, home}) {
				Fear.frighten(v, foe, 200);
				check(helper, Fear.frightened(v), "both are frightened");
			}
			GuildHorn.blow(level, player);
			check(helper, !Fear.frightened(with) && GuildHorn.steadied(with), "the one travelling with them is steadied");
			check(helper, Fear.frightened(home) && !GuildHorn.steadied(home), "the one who stayed isn't");
			Fear.frighten(with, foe, 200);
			Dread.flee(with, foe, 200);
			check(helper, !Fear.frightened(with) && !Dread.frightened(with), "and nothing frightens them for a while");
			check(helper, player.getUUID().equals(McaCompat.following(with)), "still with them");
		} finally {
			for (final var e : new net.minecraft.world.entity.Entity[] {with, home, foe, player}) {
				if (e != null) {
					e.discard();
				}
			}
		}
		helper.succeed();
	}
}
