package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.BarLoadout;
import com.jaymoskingdoms.forms.FormSkills;
import com.jaymoskingdoms.player.skills.BarAbilities;
import com.jaymoskingdoms.player.skills.Classes;
import com.mojang.authlib.GameProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Every ability by itself on the skill bar ({@link BarAbilities}): each has what it needs, and works for who it belongs to. */
public final class BarAbilitiesTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what) {
		if (!ok) {
			throw helper.assertionException(what);
		}
	}

	private static ServerPlayer someone(final GameTestHelper helper, final Classes.PlayerClass cls, final String option) {
		final UUID id = UUID.randomUUID();
		final ServerPlayer player = FakePlayer.get(helper.getLevel(), new GameProfile(id, "bar" + id.toString().substring(0, 8)));
		player.setGameMode(GameType.CREATIVE);
		player.setPos(helper.absoluteVec(new Vec3(4.5, 2.0, 4.5)));
		player.setAttached(Classes.CLASS, new Classes.Chosen(cls.key(), option, List.of(), 0));
		return player;
	}

	private static boolean there(final String path) {
		return FabricLoader.getInstance().getModContainer(JaymosKingdoms.MOD_ID).flatMap(mod -> mod.findPath(path)).isPresent();
	}

	@GameTest
	@SuppressWarnings("unchecked")
	public void everyOneHasASpellAnIconAndAName(final GameTestHelper helper) throws ReflectiveOperationException, IOException {
		final List<String> all = new ArrayList<>(BarAbilities.all());
		all.addAll((List<String>) Class.forName("com.jaymospowers.core.BarKeys").getMethod("all").invoke(null));
		all.addAll(List.of(FormSkills.CLASS_KEY, FormSkills.SECOND_CLASS_KEY, FormSkills.HERITAGE_KEY));
		final StringBuilder words = new StringBuilder();
		for (final String file : List.of("assets/jaymoskingdoms/lang/en_us.json", "assets/jaymoskingdoms/lang/parts/bar_abilities.json",
			"assets/jaymoskingdoms/lang/parts/bar_keys.json")) {
			final Path path = FabricLoader.getInstance().getModContainer(JaymosKingdoms.MOD_ID).flatMap(mod -> mod.findPath(file)).orElse(null);
			if (path != null) {
				words.append(Files.readString(path));
			}
		}
		final List<String> missing = new ArrayList<>();
		for (final String id : all) {
			final String key = FormSkills.KEY_PREFIX + id;
			if (!there("data/jaymoskingdoms/spell/" + key + ".json")) {
				missing.add(key + " spell");
			}
			if (!there("assets/jaymoskingdoms/textures/spell/" + key + ".png")) {
				missing.add(key + " icon");
			}
			if (words.indexOf("\"spell.jaymoskingdoms." + key + ".name\"") < 0) {
				missing.add(key + " name");
			}
		}
		check(helper, missing.isEmpty(), "missing (run tools/gen_bar_abilities.py): " + missing);
		helper.succeed();
	}

	@GameTest
	public void aSorcerersKeyComesApart(final GameTestHelper helper) {
		final ServerPlayer fire = someone(helper, Classes.PlayerClass.SORCERER, "fire");
		final List<String> theirs = BarAbilities.theirs(fire);
		check(helper, theirs.containsAll(List.of("sigil", "absorb", "barrage", "counterspell")), "a fire Sorcerer's bar should offer the sigil and its holds: " + theirs);
		for (final String not : List.of("storm_ring", "raise_dead", "blood_grip", "mend", "bless", "wild_shape", "soul_wisps")) {
			check(helper, !theirs.contains(not), "a fire Sorcerer has no " + not);
		}
		check(helper, BarAbilities.all().containsAll(theirs), "each of theirs should be one of all of them");
		final List<String> death = BarAbilities.theirs(someone(helper, Classes.PlayerClass.SORCERER, "death"));
		check(helper, death.contains("raise_dead") && death.contains("reap") && !death.contains("imbue") && !death.contains("flame_volley"), "death's own keys: " + death);
		check(helper, BarAbilities.theirs(someone(helper, Classes.PlayerClass.SORCERER, "restoration")).containsAll(List.of("mend", "renewal", "rekindle")), "a healer's three");
		check(helper, BarAbilities.theirs(someone(helper, Classes.PlayerClass.DRUID, "")).containsAll(List.of("wild_shape", "next_shape")), "a Druid's shapes");
		helper.succeed();
	}

	@GameTest
	public void theyWaitToBeAdded(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper, Classes.PlayerClass.SORCERER, "fire");
		check(helper, !FormSkills.barKeys(player).contains("sigil"), "nothing is offered till the server has looked");
		BarAbilities.refresh(player);
		final List<String> keys = FormSkills.barKeys(player);
		check(helper, keys.contains("sigil") && keys.contains(FormSkills.CLASS_KEY), "the whole key stays beside its parts: " + keys);
		check(helper, BarLoadout.EMPTY.hides(JaymosKingdoms.MOD_ID + ":" + FormSkills.KEY_PREFIX + "sigil"), "a new entry starts hidden");
		check(helper, "sigil".equals(FormSkills.keyOf(Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, FormSkills.KEY_PREFIX + "sigil"))), "its spell names it");
		helper.succeed();
	}

	@GameTest
	public void aPressCastsAndAHoldLasts(final GameTestHelper helper) {
		final ServerPlayer player = someone(helper, Classes.PlayerClass.SORCERER, "fire");
		// (the sigil's wait is kept on this)
		check(helper, !player.getCooldowns().isOnCooldown(Arcana.BONE_STAFF.getDefaultInstance()), "no sigil thrown yet");
		BarAbilities.use(player, "mend", true);
		BarAbilities.use(player, "no_such_thing", true);
		check(helper, !player.getCooldowns().isOnCooldown(Arcana.BONE_STAFF.getDefaultInstance()), "someone else's ability does nothing");
		BarAbilities.use(player, "sigil", true);
		BarAbilities.use(player, "sigil", false);
		check(helper, player.getCooldowns().isOnCooldown(Arcana.BONE_STAFF.getDefaultInstance()), "the sigil should be thrown");
		BarAbilities.use(player, "absorb", true);
		check(helper, Absorption.holding(player), "absorbing should last while it is held");
		BarAbilities.use(player, "absorb", false);
		check(helper, !Absorption.holding(player), "and stop when it is let go");
		helper.succeed();
	}
}
