package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.monsters.LegendMonster;
import com.jaymoskingdoms.monsters.Monsters;
import com.jaymoskingdoms.monsters.Ogre;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;

import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The studded clubs ({@link StuddedClubs}) and the two-headed ogre's club ({@link Ogre}). */
public final class StuddedClubsTests {
	private static final TagKey<Item> THROUGH_GUARD = item("jaymospowers", "through_guard"), CRUSHING = item("jaymospowers", "crushing"),
		TWO_HANDED = item("jaymoskingdoms", "two_handed"), BLUDGEONS = item("jaymoskingdoms", "bludgeons"), BLUNT_FORMS = item("jaymoskingdoms", "form_blunt");
	/** Whether the last blow taken came from an attacker carrying Powers' violet tag; null before one lands. */
	private static volatile @Nullable Boolean lastViolet;

	static {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((target, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof Ogre ogre) {
				lastViolet = ogre.entityTags().contains(PowersCompat.UNBLOCKABLE_TAG);
			}
		});
	}

	private static TagKey<Item> item(String ns, String path) {
		return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(ns, path));
	}

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static Zombie target(final GameTestHelper helper) {
		Zombie zombie = helper.spawn(net.minecraft.world.entity.EntityTypes.ZOMBIE, new Vec3(3.5, 1, 4.5), EntitySpawnReason.MOB_SUMMONED);
		zombie.setNoAi(true);
		zombie.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000.0);
		zombie.setHealth(1000.0F);
		return zombie;
	}

	@GameTest
	public void theClubsAreHeavyMacesThatGoThroughAGuard(final GameTestHelper helper) {
		for (String tier : StuddedClubs.TIERS) {
			ItemStack club = StuddedClubs.club(tier);
			check(helper, !club.isEmpty(), "a %s studded club", tier);
			check(helper, club.is(StuddedClubs.CLUBS) && club.is(THROUGH_GUARD) && club.is(CRUSHING) && club.is(TWO_HANDED) && club.is(BLUDGEONS) && club.is(BLUNT_FORMS),
				"the %s one is a club that goes through a guard, breaks bones and takes both hands", tier);
			check(helper, !Will.gentle(club), "the %s one kills, as a war club does, and doesn't only down", tier);
		}
		check(helper, StuddedClubs.club("netherite").has(net.minecraft.core.component.DataComponents.DAMAGE_RESISTANT), "the netherite one doesn't burn");
		try {
			Object kind = Class.forName("com.jaymospowers.gear.WeaponKind").getMethod("of", ItemStack.class).invoke(null, StuddedClubs.club("iron"));
			check(helper, kind != null && "MACE".equals(kind.toString()), "Powers' fighting swings it as a mace, not %s", kind);
		} catch (ReflectiveOperationException e) {
			throw helper.assertionException("Jaymo's Powers' WeaponKind: %s", e);
		}
		helper.succeed();
	}

	@GameTest
	public void aBlowSlowsWhatItLandsOnAsAMacesDoes(final GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		FakePlayer player = FakePlayer.get(level, new GameProfile(UUID.fromString("00000000-0000-0000-0000-00000096a001"), "ClubTester"));
		ItemStack club = StuddedClubs.club("iron");
		player.setItemInHand(InteractionHand.MAIN_HAND, club);
		// (a fake player is never ticked, so the club's strength is put on by hand)
		club.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attribute, modifier) -> player.getAttribute(attribute).addOrReplacePermanentModifier(modifier));
		float full = (float) player.getAttributeValue(Attributes.ATTACK_DAMAGE);
		check(helper, full > 6.0F, "an iron studded club hits harder than an iron sword (6): %s", full);
		Zombie zombie = target(helper);
		zombie.hurtServer(level, player.damageSources().playerAttack(player), full);
		check(helper, zombie.hasEffect(MobEffects.SLOWNESS), "its blow slows what it lands on");
		club.forEachModifier(net.minecraft.world.entity.EquipmentSlot.MAINHAND, (attribute, modifier) -> player.getAttribute(attribute).removeModifier(modifier.id()));
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		zombie.discard();
		helper.succeed();
	}

	@GameTest
	public void aTwoHeadedOgresClubGoesThroughAGuard(final GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Ogre ogre = helper.spawn(Monsters.OGRE, new Vec3(3.5, 1, 1.5), EntitySpawnReason.MOB_SUMMONED);
		ogre.setNoAi(true);
		ogre.setTwoHeads(true);
		boolean clubbed = false, punched = false;
		for (int i = 0; i < 40 && !(clubbed && punched); i++) {
			Zombie zombie = target(helper);
			lastViolet = null;
			check(helper, ogre.doHurtTarget(level, zombie), "the ogre's blow lands");
			boolean club = ogre.swingingArm() == LegendMonster.LEFT;
			check(helper, lastViolet != null && lastViolet == club, "its club arm's blows go through a guard and its fist's don't (club=%s violet=%s)", club, lastViolet);
			clubbed |= club;
			punched |= !club;
			zombie.discard();
		}
		check(helper, clubbed && punched, "it struck with both arms");
		check(helper, !ogre.entityTags().contains(PowersCompat.UNBLOCKABLE_TAG), "and carries nothing after");
		ogre.setTwoHeads(false);
		Zombie zombie = target(helper);
		lastViolet = null;
		ogre.doHurtTarget(level, zombie);
		check(helper, Boolean.FALSE.equals(lastViolet), "a one-headed ogre has no club");
		ogre.discard();
		zombie.discard();
		helper.succeed();
	}
}
