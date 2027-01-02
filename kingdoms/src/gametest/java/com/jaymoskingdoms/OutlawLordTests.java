package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePiecesBuilder;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** The outlaw lord and his garrison ({@link OutlawLords}): where they stand, how he takes someone on, his weapons and his rage. */
public final class OutlawLordTests {
	private static final Identifier CASTLE = JaymosKingdoms.id("ck5/outlaw_castle");

	private static void check(GameTestHelper helper, boolean ok, String what, Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static List<BlockPos> posts() {
		List<BlockPos> all = new ArrayList<>(List.of(OutlawLords.SEAT));
		all.addAll(List.of(OutlawLords.SWORDS));
		all.addAll(List.of(OutlawLords.BOWS));
		return all;
	}

	private static StructureStart castle(ServerLevel level, BlockPos corner, Rotation rotation) {
		StructurePiecesBuilder pieces = new StructurePiecesBuilder();
		pieces.addPiece(new ReadySteadings.Piece(level.getStructureTemplateManager(), CASTLE, corner, rotation, 1.0F, false));
		Structure structure = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).getValue(JaymosKingdoms.id(OutlawLords.CASTLE));
		return new StructureStart(structure, ChunkPos.containing(corner), 0, pieces.build());
	}

	/** His castle built far from the other tests, whichever way it is turned: every post is a place to stand, and each has its man. */
	@GameTest(environment = "jaymoskingdoms-test:castles", maxTicks = 400)
	public void theCastleHasItsGarrison(GameTestHelper helper) {
		ServerLevel level = helper.getLevel();
		BlockPos corner = helper.absolutePos(BlockPos.ZERO).offset(-900, 100, -900);
		StructureStart start = castle(level, corner, Rotation.CLOCKWISE_90);
		for (Rotation rotation : Rotation.values()) {
			StructureStart turned = castle(level, corner, rotation);
			for (BlockPos post : posts()) {
				check(helper, turned.getBoundingBox().isInside(OutlawLords.within(turned, post)), "%s turned %s is in the castle", post, rotation);
			}
		}
		BoundingBox box = start.getBoundingBox();
		List<ChunkPos> held = ChunkPos.rangeClosed(new ChunkPos(box.minX() >> 4, box.minZ() >> 4), new ChunkPos(box.maxX() >> 4, box.maxZ() >> 4)).toList();
		held.forEach(c -> level.setChunkForced(c.x(), c.z(), true));
		boolean[] built = {false};
		helper.succeedWhen(() -> {
			check(helper, held.stream().allMatch(c -> level.isPositionEntityTicking(c.getWorldPosition())), "the ground is awake");
			if (!built[0]) {
				var piece = (ReadySteadings.Piece)start.getPieces().getFirst();
				piece.template().placeInWorld(level, piece.templatePosition(), piece.templatePosition(), piece.placeSettings(), level.getRandom(), 2);
				built[0] = true;
			}
			for (BlockPos post : posts()) {
				BlockPos at = OutlawLords.within(start, post);
				check(helper, !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()
					&& level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty(),
					"%s is somewhere to stand: %s on %s", post, level.getBlockState(at), level.getBlockState(at.below()));
			}
			FarSites.Site site = FarSites.settleNow(level, start, OutlawLords.CASTLE, OutlawLords.CASTLE + ":test");
			check(helper, site != null, "his people moved in");
			List<Villager> people = level.getEntitiesOfClass(Villager.class, AABB.of(box).inflate(4.0), v -> OutlawLords.is(v) || OutlawLords.man(v));
			try {
				check(helper, people.size() == posts().size() && people.stream().filter(OutlawLords::is).count() == 1, "one lord and his men: %s", people.size());
				for (Villager v : people) {
					BlockPos at = v.getAttached(OutlawLords.POST);
					check(helper, at != null && v.position().distanceTo(Vec3.atBottomCenterOf(at)) < 4.0, "%s stands at %s", v.position(), at);
					check(helper, Outlaws.is(v) && !v.getMainHandItem().isEmpty(), "an armed outlaw");
				}
			} finally {
				people.forEach(Villager::discard);
				held.forEach(c -> level.setChunkForced(c.x(), c.z(), false));
			}
		});
	}

	/** Someone comes before him: he waits, sword up, then comes on; with Powers, on its core though the switch for people is off. */
	@GameTest(environment = "jaymoskingdoms-test:outlaw_draw", maxTicks = 400)
	public void heLetsYouDraw(GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Villager lord = OutlawLords.lord(level, helper.absolutePos(new BlockPos(1, 1, 1)));
		check(helper, lord != null, "a lord");
		check(helper, FarPlacesTests.gained(lord, 0.0F, OutlawLords.HEALTH), "his health: %s", lord.getMaxHealth());
		check(helper, FightSkill.judge(lord) == FightSkill.MASTER && "daimyo".equals(EasternSchools.of(lord)), "a master of the lords' school: %s %s", FightSkill.judge(lord),
			EasternSchools.of(lord));
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(6.5, 1, 6.5));
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		boolean powers = FabricLoader.getInstance().isModLoaded("jaymospowers");
		if (powers) {
			Field switched = Class.forName("com.jaymospowers.fight.ArmedHumanoids").getDeclaredField("testPeople");
			switched.setAccessible(true);
			check(helper, switched.get(null) == null, "nobody has the people's switch in hand");
			check(helper, BetterCombatBridge.nearby(lord), "he is on the core whatever the switch says");
		}
		long[] seen = {-1L};
		boolean[] waited = {false};
		Vec3[] stood = {null};
		double[] stirred = {0.0};
		helper.onEachTick(() -> {
			// (his hand is his own all along: an idle villager by a player empties it to show their trades)
			check(helper, Ranks.weapon(lord.getMainHandItem()), "sword in hand, not %s", lord.getMainHandItem());
			if (seen[0] < 0 && lord.hasLineOfSight(player)) {
				seen[0] = level.getGameTime();
			} else if (seen[0] >= 0) {
				long since = level.getGameTime() - seen[0];
				if (since == OutlawLords.STANCE / 5) {
					stood[0] = lord.position();
				} else if (since > OutlawLords.STANCE / 5 && since <= OutlawLords.STANCE / 2) {
					stirred[0] = Math.max(stirred[0], lord.position().distanceTo(stood[0]));
				}
				if (since == OutlawLords.STANCE / 2) {
					waited[0] = Comrades.target(lord) == null;
				}
			}
			player.setHealth(player.getMaxHealth());
		});
		helper.succeedWhen(() -> {
			check(helper, Comrades.target(lord) == player, "he comes on");
			check(helper, waited[0], "and not before he has let them draw");
			check(helper, stirred[0] < 0.5, "he stands where he is while they draw: he went %s", stirred[0]);
			lord.discard();
			level.getServer().getPlayerList().remove(player);
		});
	}

	/** Struck, he answers at once; half beaten he calls his men; he changes weapons and never carries two of one; dead, he leaves a blade. */
	@GameTest(environment = "jaymoskingdoms-test:castles", maxTicks = 700)
	public void hisRageAndHisWeapons(GameTestHelper helper) {
		floor(helper);
		ServerLevel level = helper.getLevel();
		Villager lord = OutlawLords.lord(level, helper.absolutePos(new BlockPos(1, 1, 1)));
		Villager man = OutlawLords.man(level, helper.absolutePos(new BlockPos(1, 1, 6)), false);
		check(helper, lord != null && man != null, "a lord and his man");
		check(helper, FightSkill.judge(man) == FightSkill.TRAINED, "his men are trained: %s", FightSkill.judge(man));
		var first = lord.getMainHandItem().getItem();
		for (int i = 1; i <= 4; i++) {
			McaCompat.swapArm(lord, EasternArms.stack(OutlawLords.ARMS[i % 2]));
			check(helper, lord.getMainHandItem().is(EasternArms.stack(OutlawLords.ARMS[i % 2]).getItem()), "he takes up the %s", OutlawLords.ARMS[i % 2]);
			var pack = ((net.conczin.mca.entity.VillagerEntityMCA)lord).getInventory();
			int arms = 0;
			for (int s = 0; s < pack.getContainerSize(); s++) {
				for (String arm : OutlawLords.ARMS) {
					arms += pack.getItem(s).is(EasternArms.stack(arm).getItem()) ? 1 : 0;
				}
			}
			check(helper, arms == 1, "one weapon in his pack, not %s", arms);
		}
		check(helper, lord.getMainHandItem().is(first), "back to his katana");
		ServerPlayer player = SolmeriTests.visitor(helper, new Vec3(6.5, 1, 6.5));
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		boolean[] swapped = {false};
		helper.onEachTick(() -> {
			player.setHealth(player.getMaxHealth());
			swapped[0] |= !lord.getMainHandItem().is(first) && !lord.getMainHandItem().isEmpty();
		});
		helper.runAfterDelay(5, () -> {
			lord.hurtServer(level, level.damageSources().playerAttack(player), 2.0F);
			check(helper, Comrades.target(lord) == player && Comrades.target(man) == player, "struck, he answers at once, and so does his man");
			lord.setHealth(lord.getMaxHealth() * 0.4F);
		});
		helper.runAfterDelay(20, () -> check(helper, lord.hasEffect(net.minecraft.world.effect.MobEffects.STRENGTH), "half beaten, he rages"));
		helper.succeedWhen(() -> {
			check(helper, swapped[0], "he changes his weapon");
			lord.hurtServer(level, level.damageSources().genericKill(), Float.MAX_VALUE);
			check(helper, !lord.isAlive(), "he can die");
			check(helper, !level.getEntitiesOfClass(ItemEntity.class, lord.getBoundingBox().inflate(6.0), e -> {
				String name = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(e.getItem().getItem()).getPath();
				return List.of("steel_tachi", "steel_naginata", "steel_yari").contains(name);
			}).isEmpty(), "he leaves a blade");
			man.discard();
			level.getServer().getPlayerList().remove(player);
		});
	}
}
