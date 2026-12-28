package com.jaymospowers.power.zfighter.farshore.life;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.phys.Vec3;

/** The Far Shore's beasts, each put down in a pen and let live a while. */
public final class ShoreLifeTests {
	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static ShoreBeast put(final GameTestHelper helper, final ShoreKind kind, final double x, final double y, final double z) {
		final ServerLevel level = helper.getLevel();
		final ShoreBeast beast = kind.type().create(level, EntitySpawnReason.COMMAND);
		final Vec3 at = helper.absoluteVec(new Vec3(x, y, z));
		beast.snapTo(at.x, at.y, at.z, 0.0F, 0.0F);
		// (other tests' players stand far off, and a wild one goes when everyone's far)
		beast.setPersistenceRequired();
		level.addFreshEntity(beast);
		return beast;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	@GameTest(maxTicks = 100)
	public void eachOfThemLives(final GameTestHelper helper) {
		floor(helper);
		final List<ShoreBeast> all = new ArrayList<>();
		for (final ShoreKind kind : ShoreKind.values()) {
			final ShoreBeast beast = put(helper, kind, 4.0, 1.0, 4.0);
			check(helper, beast.kind() == kind, "%s says it's %s", kind, beast.kind());
			check(helper, Math.abs(beast.getMaxHealth() - kind.health) < 0.01, "%s has %s hearts' worth", kind, beast.getMaxHealth());
			final ResourceKey<LootTable> loot = ResourceKey.create(Registries.LOOT_TABLE, JaymosPowers.id("entities/" + kind.key));
			check(helper, helper.getLevel().getServer().reloadableRegistries().getLootTable(loot) != LootTable.EMPTY, "%s leaves nothing", kind);
			beast.setPermanentlyInvulnerable(true);
			all.add(beast);
		}
		helper.runAfterDelay(60, () -> {
			for (final ShoreBeast beast : all) {
				check(helper, beast.isAlive() && Double.isFinite(beast.getY()), "%s didn't last", beast.kind());
				beast.discard();
			}
			helper.succeed();
		});
	}

	@GameTest
	public void threeToEachWorld(final GameTestHelper helper) {
		for (final ShoreWorld world : ShoreWorld.values()) {
			long many = 0;
			for (final ShoreKind kind : ShoreKind.values()) {
				many += kind.world == world ? 1 : 0;
			}
			check(helper, many == 3, "%s has %s beasts", world, many);
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 200)
	public void aSunbackShutsAndOpens(final GameTestHelper helper) {
		floor(helper);
		final ShoreBeast sunback = put(helper, ShoreKind.SUNBACK, 4.0, 1.0, 4.0);
		helper.runAfterDelay(65, () -> {
			sunback.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 6.0F);
			check(helper, sunback.special(), "hurt, it should shut");
			final float was = sunback.getHealth();
			sunback.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 10.0F);
			check(helper, was - sunback.getHealth() < 2.0F, "and shut, take little: %s", was - sunback.getHealth());
		});
		helper.runAfterDelay(145, () -> {
			check(helper, !sunback.special(), "then it should open");
			sunback.discard();
			helper.succeed();
		});
	}

	@GameTest(maxTicks = 80)
	public void aDropforgeHurries(final GameTestHelper helper) {
		floor(helper);
		final ShoreBeast forge = put(helper, ShoreKind.DROPFORGE, 4.0, 1.0, 4.0);
		final double pace = forge.getAttributeValue(Attributes.MOVEMENT_SPEED);
		forge.setHealth(forge.getMaxHealth() * 0.4F);
		helper.runAfterDelay(5, () -> {
			check(helper, forge.special() && forge.getAttributeValue(Attributes.MOVEMENT_SPEED) > pace * 2.0, "half beaten, it should hurry");
			forge.discard();
			helper.succeed();
		});
	}

	@GameTest
	public void palehoundsHearHowYouMove(final GameTestHelper helper) {
		final LivingEntity one = helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, 1, 2, 1);
		one.setDeltaMovement(Vec3.ZERO);
		final double still = ShoreHunter.Palehound.loud(one);
		one.setDeltaMovement(0.12, 0.0, 0.0);
		final double walks = ShoreHunter.Palehound.loud(one);
		one.setDeltaMovement(0.3, 0.0, 0.0);
		check(helper, still < walks && walks < ShoreHunter.Palehound.loud(one), "faster should be louder");
		one.discard();
		helper.succeed();
	}
}
