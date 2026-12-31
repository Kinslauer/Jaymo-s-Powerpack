package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Blows;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.fight.tactics.CreedTactics;
import com.jaymoskingdoms.fight.tactics.FightSkill;
import com.jaymoskingdoms.fight.tactics.MobCombat;
import com.jaymoskingdoms.fight.tactics.MobShields;
import com.jaymoskingdoms.fight.tactics.Turns;
import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.forms.FriendlyBouts;
import com.jaymoskingdoms.player.faith.Cordon;
import com.jaymoskingdoms.player.faith.CordonFolk;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.training.DrillBridge;
import com.jaymoskingdoms.player.training.TrainingPartners;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.Genetics;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Game tests for MCA villagers and Kingdoms people on Powers' shared combat core. */
public final class PeopleFightTests {
	/** Ticks a guard just made needs before its senses and brain are up. */
	private static final int SETTLED = 45;

	private static void check(GameTestHelper helper, boolean value, String what, Object... args) {
		if (!value) {
			throw helper.assertionException(what, args);
		}
	}

	private static boolean powersLoaded() {
		return FabricLoader.getInstance().isModLoaded("jaymospowers");
	}

	private static void setTestPeople(@Nullable Boolean value) throws ReflectiveOperationException {
		Field field = Class.forName("com.jaymospowers.fight.ArmedHumanoids").getDeclaredField("testPeople");
		field.setAccessible(true);
		field.set(null, value);
	}

	private static boolean peopleEnabled() throws ReflectiveOperationException {
		return (boolean) Class.forName("com.jaymospowers.fight.ArmedHumanoids").getMethod("peopleEnabled").invoke(null);
	}

	private static boolean swingBusy(LivingEntity entity) throws ReflectiveOperationException {
		return (boolean) Class.forName("com.jaymospowers.fight.Swing").getMethod("busy", LivingEntity.class).invoke(null, entity);
	}

	private static @Nullable Object swingOf(LivingEntity entity) throws ReflectiveOperationException {
		Method m = Class.forName("com.jaymospowers.fight.Swing").getDeclaredMethod("of", LivingEntity.class);
		m.setAccessible(true);
		return m.invoke(null, entity);
	}

	private static boolean swingRecoil(@Nullable Object swing) throws ReflectiveOperationException {
		if (swing == null) {
			return false;
		}
		Field f = swing.getClass().getDeclaredField("recoil");
		f.setAccessible(true);
		return f.getBoolean(swing);
	}

	private static void swingEdge(Object swing, float tick, Vec3[] out) throws ReflectiveOperationException {
		Method m = swing.getClass().getDeclaredMethod("edge", float.class, Vec3[].class);
		m.setAccessible(true);
		m.invoke(swing, tick, out);
	}

	private static void swingTickAll(MinecraftServer server) throws ReflectiveOperationException {
		Method m = Class.forName("com.jaymospowers.fight.Swing").getDeclaredMethod("tickAll", MinecraftServer.class);
		m.setAccessible(true);
		m.invoke(null, server);
	}

	private static boolean staggered(LivingEntity body) throws ReflectiveOperationException {
		Method m = Class.forName("com.jaymospowers.fight.Stagger").getDeclaredMethod("reeling", LivingEntity.class);
		m.setAccessible(true);
		return (boolean) m.invoke(null, body);
	}

	private static void setCombatMode(ServerPlayer player, boolean on) throws ReflectiveOperationException {
		@SuppressWarnings("unchecked")
		var mode = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<Boolean>) Class.forName("com.jaymospowers.fight.FightMode")
			.getField("MODE").get(null);
		if (on) {
			player.setAttached(mode, true);
		} else {
			player.removeAttached(mode);
		}
	}

	private static void guardHold(LivingEntity body, boolean up) throws ReflectiveOperationException {
		Class<?> stance = Class.forName("com.jaymospowers.fight.GuardStance");
		Object middle = Enum.valueOf(stance.asSubclass(Enum.class), "MIDDLE");
		Method m = Class.forName("com.jaymospowers.fight.Guard").getDeclaredMethod("hold", LivingEntity.class, boolean.class, stance);
		m.setAccessible(true);
		m.invoke(null, body, up, middle);
	}

	private static boolean guardParried(LivingEntity body) throws ReflectiveOperationException {
		Method up = Class.forName("com.jaymospowers.fight.Guard").getDeclaredMethod("up", LivingEntity.class);
		up.setAccessible(true);
		Object g = up.invoke(null, body);
		if (g == null) {
			return false;
		}
		Field f = g.getClass().getDeclaredField("parried");
		f.setAccessible(true);
		return f.getBoolean(g);
	}

	private static boolean guardUp(LivingEntity body) throws ReflectiveOperationException {
		Method m = Class.forName("com.jaymospowers.fight.Guard").getDeclaredMethod("guards", LivingEntity.class);
		m.setAccessible(true);
		return (boolean) m.invoke(null, body);
	}

	private static boolean mayStrike(LivingEntity owner, LivingEntity target) throws ReflectiveOperationException {
		Method m = Class.forName("com.jaymospowers.fight.BladeSweep").getDeclaredMethod("mayStrike", LivingEntity.class, LivingEntity.class);
		m.setAccessible(true);
		return (boolean) m.invoke(null, owner, target);
	}

	private static void stepCore(ServerLevel level, int ticks, LivingEntity... bodies) throws ReflectiveOperationException {
		for (int t = 0; t < ticks; t++) {
			for (LivingEntity body : bodies) {
				body.tickCount++;
				if (body instanceof Mob mob) {
					mob.getSensing().tick();
				}
			}
			swingTickAll(level.getServer());
		}
	}

	private static void floor(GameTestHelper helper) {
		for (int x = 0; x <= 8; x++) {
			for (int z = 0; z <= 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	private static void pen(GameTestHelper helper, int size) {
		for (int x = -1; x <= size + 1; x++) {
			for (int z = -1; z <= size + 1; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
				if (x < 0 || z < 0 || x > size || z > size) {
					for (int y = 1; y <= 3; y++) {
						helper.setBlock(new BlockPos(x, y, z), Blocks.GLASS);
					}
				}
			}
		}
	}

	private static ServerPlayer realPlayer(GameTestHelper helper, Vec3 at) {
		ServerPlayer player = SolmeriTests.visitor(helper, at);
		player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
		player.setHealth(player.getMaxHealth());
		return player;
	}

	private static void removePlayer(GameTestHelper helper, ServerPlayer player) {
		helper.getLevel().getServer().getPlayerList().remove(player);
	}

	private static Villager guard(GameTestHelper helper, double x, double z, float yaw, ItemStack weapon) {
		Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
		Villager v = McaCompat.spawnGuard(helper.getLevel(), at);
		// (their job came after their brain was made: a guard's own fighting is in a guard's brain)
		v.refreshBrain(helper.getLevel());
		v.snapTo(at.x, at.y, at.z, yaw, 0);
		v.setYHeadRot(yaw);
		v.yBodyRot = yaw;
		v.setLeftHanded(false);
		v.setOnGround(true);
		// (in their pack as well: a guard's brain draws what it carries)
		McaBridge.arm(v, net.minecraft.world.entity.EquipmentSlot.MAINHAND, weapon.copy());
		v.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		return v;
	}

	private static Folk soldier(GameTestHelper helper, double x, double z, float yaw, int factionId, ItemStack weapon) {
		Vec3 at = helper.absoluteVec(new Vec3(x, 1, z));
		Folk folk = helper.spawn(JaymosKingdoms.FOLK, new Vec3(x, 1, z), EntitySpawnReason.MOB_SUMMONED);
		folk.setFactionId(factionId);
		folk.snapTo(at.x, at.y, at.z, yaw, 0);
		folk.setYHeadRot(yaw);
		folk.yBodyRot = yaw;
		folk.setLeftHanded(false);
		folk.setOnGround(true);
		folk.setItemInHand(InteractionHand.MAIN_HAND, weapon.copy());
		folk.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
		return folk;
	}

	private static ItemStack weaponFor(String style) {
		return switch (style) {
			case "axe" -> new ItemStack(Items.IRON_AXE);
			case "spear" -> new ItemStack(Items.IRON_SPEAR);
			case "mace" -> new ItemStack(Items.MACE);
			case "greatsword" -> {
				var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(
					net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "iron_greatsword"));
				yield new ItemStack(item.orElse(Items.IRON_SWORD));
			}
			default -> new ItemStack(Items.IRON_SWORD);
		};
	}

	private static void setFight(String owner, String name, @Nullable Object value) throws ReflectiveOperationException {
		Field field = Class.forName("com.jaymospowers.fight." + owner).getDeclaredField(name);
		field.setAccessible(true);
		field.set(null, value);
	}

	/** Which way the limb of {@code foe}'s blow comes at {@code body}, or null if its model says nothing. */
	private static Vec3 @Nullable [][] limb(LivingEntity foe, LivingEntity body) throws ReflectiveOperationException {
		Method m = Class.forName("com.jaymospowers.fight.BlowLines").getDeclaredMethod("path", LivingEntity.class, LivingEntity.class);
		m.setAccessible(true);
		return (Vec3[][]) m.invoke(null, foe, body);
	}

	/** Every monster in the table of limbs is one of ours, and one with several moves strikes along the one it's making. */
	@GameTest
	public void monstersStrikeAlongTheirMove(GameTestHelper helper) throws ReflectiveOperationException, java.io.IOException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		floor(helper);
		var types = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE;
		int known = 0;
		var file = FabricLoader.getInstance().getModContainer("jaymoskingdoms").orElseThrow().findPath("data/jaymoskingdoms/fight/blow_lines.json").orElseThrow();
		try (var reader = java.nio.file.Files.newBufferedReader(file)) {
			for (String id : com.google.gson.JsonParser.parseReader(reader).getAsJsonObject().keySet()) {
				check(helper, types.getOptional(net.minecraft.resources.Identifier.parse(id)).isPresent(), "%s is no creature", id);
				known++;
			}
		}
		check(helper, known > 50, "the table is there: %s", known);
		LivingEntity body = helper.spawn(net.minecraft.world.entity.EntityTypes.MANNEQUIN, new Vec3(4.5, 1, 6.5), EntitySpawnReason.MOB_SUMMONED);
		for (String name : List.of("cyclops", "minotaur")) {
			var type = types.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", name)).orElseThrow();
			var monster = (com.jaymoskingdoms.beasts.ActingMonster) helper.spawn(type, new Vec3(4.5, 1, 2.5), EntitySpawnReason.MOB_SUMMONED);
			monster.setNoAi(true);
			Method act = com.jaymoskingdoms.beasts.ActingMonster.class.getDeclaredMethod("act", String.class, int.class);
			act.setAccessible(true);
			Field run = com.jaymoskingdoms.beasts.ActingMonster.class.getDeclaredField("actionRun");
			run.setAccessible(true);
			check(helper, monster.blow() == null, "%s: no move, no blow", name);
			String swing = name.equals("cyclops") ? "swing" : "swing_1";
			Vec3[][][] ways = new Vec3[2][][];
			for (int i = 0; i < 2; i++) {
				String move = i == 0 ? swing : "slam";
				act.invoke(monster, move, 40);
				run.setInt(monster, 14);
				check(helper, (move + "@14").equals(monster.blow()), "%s tells its move: %s", name, monster.blow());
				ways[i] = limb(monster, body);
				check(helper, ways[i] != null, "%s: a limb for %s", name, move);
			}
			check(helper, ways[0][0][1].distanceTo(ways[1][0][1]) > 0.2, "%s: its slam comes in another way than its swing", name);
			monster.discard();
		}
		body.discard();
		helper.succeed();
	}

	/** The red star over a heavy blow and the striker's call before a light one: each way of asking Powers for it still finds it. */
	@GameTest
	public void attackTellsAreFoundInPowers(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		floor(helper);
		Folk f = soldier(helper, 4.5, 4.5, 0, 77, new ItemStack(Items.IRON_SWORD));
		for (boolean heavy : new boolean[] {true, false}) {
			check(helper, PowersCompat.tellGlint(helper.getLevel(), f.getEyePosition(), heavy), "a tell (heavy %s)", heavy);
			check(helper, PowersCompat.tellGlint(helper.getLevel(), f.getEyePosition(), heavy, 20), "a held tell (heavy %s)", heavy);
			check(helper, PowersCompat.tellGlint(helper.getLevel(), f.getEyePosition(), heavy, 20, f), "a tell of its owner's (heavy %s)", heavy);
		}
		// (each falls back on the one before it, so all three are looked at)
		for (String name : new String[] {"tellGlint", "tellGlintHeld", "tellGlintOwned"}) {
			Field found = PowersCompat.class.getDeclaredField(name);
			found.setAccessible(true);
			check(helper, found.get(null) != null, "Powers has no %s", name);
		}
		f.discard();
		helper.succeed();
	}

	/** People and monsters against each other, no player in it: the guard meets the limb, the blade cuts, skill is Kingdoms' own. */
	@GameTest
	public void peopleFightMonstersBySkill(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		floor(helper);
		ServerPlayer viewer = realPlayer(helper, new Vec3(7.5, 1, 7.5));
		var ghoul = (Mob) helper.spawn(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getOptional(
			net.minecraft.resources.Identifier.fromNamespaceAndPath("graveyard", "ghoul")).orElseThrow(), new Vec3(4.5, 1, 2.6), EntitySpawnReason.MOB_SUMMONED);
		ghoul.setNoAi(true);
		// (enough of it for both: one the first of them had put down is nobody's foe any more)
		ghoul.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
		Folk f = soldier(helper, 4.5, 4.1, 180, 77, new ItemStack(Items.IRON_SWORD));
		Villager g = guard(helper, 4.5, 4.1, 180, new ItemStack(Items.IRON_SWORD));
		try {
			setTestPeople(true);
			setFight("Fencer", "test", true);
			setFight("Fencer", "testLuck", false);
			setFight("MonsterBlows", "test", true);
			Method mind = Class.forName("com.jaymospowers.fight.Fencer").getDeclaredMethod("mind", Mob.class);
			mind.setAccessible(true);
			for (PathfinderMob one : List.of(f, g)) {
				PathfinderMob other = one == f ? g : f;
				Vec3 aside = helper.absoluteVec(new Vec3(0.5, 1, 7.5)), at = helper.absoluteVec(new Vec3(4.5, 1, 4.1));
				other.setPos(aside);
				one.snapTo(at.x, at.y, at.z, 180, 0);
				one.setYHeadRot(180);
				one.yBodyRot = 180;
				one.setAttached(FightSkill.SKILL, 2);
				Object read = mind.invoke(null, one);
				Field step = read.getClass().getDeclaredField("step");
				step.setAccessible(true);
				check(helper, step.getInt(read) == 2, "%s fights at Kingdoms' step for them: %s", one, step.getInt(read));
				one.tickCount = 200;
				ghoul.tickCount = 200;
				ghoul.setHealth(ghoul.getMaxHealth());
				Vec3 before = helper.absoluteVec(new Vec3(4.5, 1, 2.6));
				ghoul.snapTo(before.x, before.y, before.z, 0, 0);
				Comrades.aim(one, ghoul);
				for (int t = 0; t < 14; t++) {
					BetterCombatBridge.fight(one, ghoul, false);
					stepCore(helper.getLevel(), 1, one, ghoul);
				}
				check(helper, guardUp(one), "%s guards against it (it is downed %s, ordinary %s, near %s, target %s, side %s/%s, gap %s)", one, Downed.isDowned(ghoul), BetterCombatBridge.ordinary(one, ghoul),
					BetterCombatBridge.nearby(one), Comrades.target(one), Comrades.side(one), Comrades.side(ghoul), one.distanceTo(ghoul));
				one.setHealth(one.getMaxHealth());
				one.damageCooldownTime = 0;
				check(helper, !one.hurtServer(helper.getLevel(), ghoul.damageSources().mobAttack(ghoul), 3) && one.getHealth() == one.getMaxHealth(),
					"%s: the guard meets its claws", one);
				// (a stroke of any kind they know, and a stab or a sweep can pass a stooped thing by: a few of them)
				for (int stroke = 0; stroke < 4 && ghoul.getHealth() == ghoul.getMaxHealth(); stroke++) {
					BetterCombatBridge.fight(one, ghoul, true);
					check(helper, stroke > 0 || swingBusy(one), "%s strikes back", one);
					stepCore(helper.getLevel(), 20, one, ghoul);
				}
				check(helper, ghoul.getHealth() < ghoul.getMaxHealth(), "%s: and cuts it", one);
				ghoul.damageCooldownTime = 0;
			}
		} finally {
			setTestPeople(null);
			setFight("Fencer", "test", null);
			setFight("Fencer", "testLuck", null);
			setFight("MonsterBlows", "test", null);
			f.discard();
			g.discard();
			ghoul.discard();
			removePlayer(helper, viewer);
		}
		helper.succeed();
	}

	/** The switch is off by default, and off means people, and every rule about a weapon, are exactly as they were. */
	@GameTest
	public void switchOffKeepsVanilla(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		floor(helper);
		ServerPlayer viewer = realPlayer(helper, new Vec3(4.5, 1, 4.5));
		Villager g = guard(helper, 2.5, 2.5, 0, new ItemStack(Items.IRON_SWORD));
		Folk f = soldier(helper, 2.5, 4.0, 180, 77, new ItemStack(Items.IRON_AXE));
		try {
			setTestPeople(null);
			check(helper, !peopleEnabled(), "armed_people starts off by default");
			check(helper, !BetterCombatBridge.nearby(g) && !BetterCombatBridge.nearby(f), "switch off keeps people off the core");
			check(helper, !PowersCompat.armedFighter(g) && !PowersCompat.armedFighter(f), "armedFighter is false when off");
			check(helper, !BetterCombatBridge.fight(g, f, true) && !swingBusy(g), "fight() declines when switch is off");

			ItemStack sword = new ItemStack(Items.IRON_SWORD);
			ItemStack axe = new ItemStack(Items.IRON_AXE);
			ItemStack spear = new ItemStack(Items.IRON_SPEAR);
			ItemStack great = weaponFor("greatsword");
			for (ItemStack weapon : List.of(sword, axe, spear, great)) {
				check(helper, !BetterCombatBridge.styled(weapon) && BetterCombatBridge.twoHanded(weapon) == null
					&& BetterCombatBridge.heavy(weapon) == null && BetterCombatBridge.reach(weapon) == 0.0, "switch off: the core isn't asked about %s", weapon);
			}
			check(helper, !Blows.heavy(sword) && Blows.heavy(axe) && !Blows.heavy(spear), "switch off: heavy as it always was");
			check(helper, !Blows.twoHanded(sword) && !Blows.twoHanded(axe) && !Blows.twoHanded(spear), "switch off: a spear leaves a hand for the shield");
			setTestPeople(true);
			check(helper, BetterCombatBridge.styled(sword) && !Blows.heavy(sword) && !Blows.twoHanded(sword), "sword weapon facts");
			check(helper, BetterCombatBridge.styled(axe) && Blows.heavy(axe) && !Blows.twoHanded(axe), "axe weapon facts");
			check(helper, Blows.twoHanded(spear) && BetterCombatBridge.reach(spear) > BetterCombatBridge.reach(sword), "spear facts");
			if (!great.is(Items.IRON_SWORD)) {
				check(helper, Blows.twoHanded(great) && Blows.heavy(great), "greatsword is heavy and two-handed");
			}
			check(helper, !BetterCombatBridge.styled(ItemStack.EMPTY) && !BetterCombatBridge.styled(new ItemStack(Items.STICK)), "non-weapons unstyled");
		} finally {
			setTestPeople(null);
			g.discard();
			f.discard();
			removePlayer(helper, viewer);
		}
		helper.succeed();
	}

	/**
	 * An MCA guard approaches a real player from ~5.6 blocks at an angle on its real brain + ArmedHumanoids.walkIn,
	 * lands a core sword stroke and a core spear stroke, then has a stroke parried by the player's guard.
	 */
	@GameTest(environment = "jaymoskingdoms-test:people_approach", maxTicks = 900)
	public void approachAndFightPlayer(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		Leftovers.realmsAround(helper);
		pen(helper, 8);
		ServerPlayer player = realPlayer(helper, new Vec3(5.5, 1, 5.5));
		player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		ServerPlayer[] parryPlayer = new ServerPlayer[1];
		List<ItemStack> weapons = List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.IRON_SPEAR));
		Villager[] active = new Villager[1];
		int[] state = {0, 0, -1}; // [stage: 0=sword, 1=spear, 2=parry, ticksInStage, strokeStartTick]
		boolean[] sawStroke = {false};
		boolean[] sawRecoil = {false};
		Object[] parrySwing = new Object[1];
		float[] startHealth = {player.getHealth()};
		setTestPeople(true);
		helper.onEachTick(() -> {
			if (state[0] >= 3) {
				return;
			}
			try {
				if (state[0] < 2) {
					if (active[0] == null) {
						Vec3 pAt = helper.absoluteVec(new Vec3(5.5, 1, 5.5));
						player.snapTo(pAt.x, pAt.y, pAt.z, 135, 0);
						player.setHealth(player.getMaxHealth());
						startHealth[0] = player.getHealth();
						sawStroke[0] = false;
						Villager g = guard(helper, 1.5, 1.5, -45, weapons.get(state[0]));
						g.setPersistenceRequired();
						active[0] = g;
					}
					Villager g = active[0];
					// (a moment to find its feet and look about, as any guard has had before a fight)
					if (state[1] >= SETTLED) {
						Comrades.aim(g, player);
					}
					sawStroke[0] |= swingBusy(g);
					state[1]++;
					boolean hit = player.getHealth() < startHealth[0];
					if (hit && sawStroke[0]) {
						check(helper, g.getMainHandItem().is(weapons.get(state[0]).getItem()), "it fought with its own weapon: %s", g.getMainHandItem());
						check(helper, g.getMainHandItem().getDamageValue() == 0, "guard weapon did not wear on player hit");
						g.discard();
						active[0] = null;
						state[0]++;
						state[1] = 0;
						return;
					}
					if (state[1] >= SETTLED + 200) {
						double gap = g.distanceTo(player);
						int stage = state[0];
						g.discard();
						active[0] = null;
						state[0] = 3;
						setTestPeople(null);
						removePlayer(helper, player);
						throw helper.assertionException("MCA guard stage %s failed to hit player (gap=%s, stroke=%s, hp=%s/%s)",
							stage, gap, sawStroke[0], player.getHealth(), startHealth[0]);
					}
				} else {
					// Stage 2: a fresh uninjured real player parries a real brain-started stroke from an MCA guard.
					if (active[0] == null) {
						ServerPlayer defender = realPlayer(helper, new Vec3(4.5, 1, 4.1));
						defender.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
						Vec3 pAt = helper.absoluteVec(new Vec3(4.5, 1, 4.1));
						defender.snapTo(pAt.x, pAt.y, pAt.z, 180, 0);
						defender.setYHeadRot(180);
						defender.yBodyRot = 180;
						setCombatMode(defender, true);
						parryPlayer[0] = defender;
						Villager g = guard(helper, 4.5, 2.5, 0, new ItemStack(Items.IRON_SWORD));
						if (g instanceof VillagerEntityMCA vm) {
							vm.getGenetics().setGene(Genetics.SIZE, 0.5F);
							vm.getGenetics().setGene(Genetics.WIDTH, 0.5F);
							vm.refreshDimensions();
						}
						g.setPersistenceRequired();
						active[0] = g;
						parrySwing[0] = null;
						sawRecoil[0] = false;
						state[1] = 0;
						state[2] = -1;
					}
					ServerPlayer defender = parryPlayer[0];
					Villager g = active[0];
					if (state[1] >= SETTLED) {
						Comrades.aim(g, defender);
					}
					Vec3 gAt = helper.absoluteVec(new Vec3(4.5, 1, 2.5));
					g.snapTo(gAt.x, gAt.y, gAt.z, 0, 0);
					g.setYHeadRot(0);
					g.yBodyRot = 0;
					Vec3 pAt = helper.absoluteVec(new Vec3(4.5, 1, 4.1));
					defender.snapTo(pAt.x, pAt.y, pAt.z, 180, 0);
					defender.setYHeadRot(180);
					defender.yBodyRot = 180;
					state[1]++;
					// each stroke is met with a fresh guard, three ticks into its wind-up
					if (!swingBusy(g)) {
						state[2] = -1;
						if (!guardParried(defender)) {
							guardHold(defender, false);
						}
					} else if (state[2] < 0) {
						parrySwing[0] = swingOf(g);
						state[2] = state[1];
					}
					if (state[2] >= 0 && state[1] == state[2] + 3) {
						guardHold(defender, true);
					}
					sawRecoil[0] |= swingRecoil(parrySwing[0]);
					if (guardParried(defender) && sawRecoil[0]) {
						check(helper, defender.getHealth() == defender.getMaxHealth() && defender.getLastHurtByMob() == null,
							"parry prevented damage (hp=%s/%s, hurtBy=%s)", defender.getHealth(), defender.getMaxHealth(), defender.getLastHurtByMob());
						guardHold(defender, false);
						setCombatMode(defender, false);
						g.discard();
						active[0] = null;
						state[0] = 3;
						setTestPeople(null);
						removePlayer(helper, defender);
						removePlayer(helper, player);
						helper.succeed();
						return;
					}
					if (state[1] >= SETTLED + 160) {
						boolean up = guardUp(defender);
						guardHold(defender, false);
						setCombatMode(defender, false);
						g.discard();
						active[0] = null;
						state[0] = 3;
						setTestPeople(null);
						removePlayer(helper, defender);
						removePlayer(helper, player);
						throw helper.assertionException("player failed to parry MCA guard stroke (started=%s, up=%s, scale=%s, parried=%s, recoil=%s, hp=%s/%s)",
							parrySwing[0] != null, up, defender.getScale(), guardParried(defender), sawRecoil[0], defender.getHealth(), defender.getMaxHealth());
					}
				}
			} catch (Exception e) {
				if (state[0] >= 3) {
					throw e instanceof RuntimeException failed ? failed : new IllegalStateException(e); // (already cleared up)
				}
				state[0] = 3;
				if (active[0] != null) {
					active[0].discard();
				}
				try {
					setTestPeople(null);
				} catch (ReflectiveOperationException ignored) {
				}
				if (parryPlayer[0] != null) {
					removePlayer(helper, parryPlayer[0]);
				}
				removePlayer(helper, player);
				throw e instanceof RuntimeException failed ? failed : new IllegalStateException(e);
			}
		});
	}

	/**
	 * The bouts nobody means harm in, each run by its own rules on real server ticks, with the core on: an honour duel (a short
	 * axe, begun out of its reach), Ten Parries to its end, a Valor spar and a lesson. It's an idle hour (people_bouts.json), when a
	 * villager shows the player beside them their trades and mustn't empty a fighter's hand for it. Each does its own harm whatever the weapon, and keeps its beat.
	 */
	@GameTest(environment = "jaymoskingdoms-test:people_bouts", maxTicks = 2200)
	public void boutsKeepTheirOwnHarmAndBeat(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		Leftovers.realmsAround(helper);
		pen(helper, 8);
		Bout[] now = new Bout[1];
		int[] stage = {0};
		helper.onEachTick(() -> {
			if (stage[0] >= Bout.KINDS.size()) {
				return;
			}
			try {
				setTestPeople(true);
				if (now[0] == null) {
					now[0] = new Bout(helper, Bout.KINDS.get(stage[0]));
				}
				if (now[0].tick()) {
					now[0].clear();
					now[0] = null;
					if (++stage[0] == Bout.KINDS.size()) {
						setTestPeople(null);
						helper.succeed();
					}
				}
			} catch (Exception e) {
				stage[0] = Bout.KINDS.size();
				if (now[0] != null) {
					now[0].clear();
				}
				try {
					setTestPeople(null);
				} catch (ReflectiveOperationException ignored) {
				}
				throw e instanceof RuntimeException failed ? failed : new IllegalStateException(e);
			}
		});
	}

	/** Every coach's line, companion's shout and blade bind has somebody to say or push it: Powers' lists hold Kingdoms' side. */
	@GameTest
	public void coachesAndBladeBindersAreHeardByPowers(GameTestHelper helper) throws ReflectiveOperationException {
		if (powersLoaded()) {
			for (String list : List.of("Coaching.SPEAKERS", "Coaching.EVENTS", "BladeBind.SKILL", "BladeBind.TIPS")) {
				int dot = list.indexOf('.');
				check(helper, !((List<?>) Class.forName("com.jaymospowers.fight." + list.substring(0, dot)).getField(list.substring(dot + 1)).get(null)).isEmpty(), "%s is empty", list);
			}
			var lang = net.minecraft.locale.Language.getInstance();
			for (var step : com.jaymoskingdoms.forms.LessonLadder.Step.values()) {
				check(helper, lang.has("lesson.jaymoskingdoms.step." + step.key()), "no words for the step %s", step);
				for (int i = 0; i < 3; i++) {
					check(helper, lang.has("training.jaymoskingdoms.ladder." + step.key() + "." + i), "nothing said for the step %s", step);
				}
			}
		}
		helper.succeed();
	}

	/**
	 * With the switch for armed people off, whoever trains you still does it on Powers' strokes: they just guard and your blows
	 * ring, they repeat one blow you can parry and answer it when asked to, and the lessons count what you did, step by step.
	 */
	// (an hour of its own: the bouts beside it would turn the people's switch on)
	@GameTest(environment = "jaymoskingdoms-test:people_training", maxTicks = 900)
	public void aPartnerTrainsOnTheNewFight(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		Leftovers.realmsAround(helper);
		pen(helper, 8);
		new Training(helper).run();
	}

	private static final class Training {
		final GameTestHelper helper;
		final ServerLevel level;
		final ServerPlayer player;
		final Villager partner;
		final List<String> seen = new java.util.ArrayList<>();
		final java.util.function.BiConsumer<ServerPlayer, Map.Entry<LivingEntity, String>> heard;
		int stage, ticks, xp;
		boolean over;

		Training(GameTestHelper helper) {
			this.helper = helper;
			this.level = helper.getLevel();
			this.player = realPlayer(helper, new Vec3(4.5, 1, 4.6));
			this.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
			this.partner = guard(helper, 4.5, 2.6, 0, new ItemStack(Items.IRON_SWORD));
			this.partner.addTag(ValorFolk.ROLLED);
			this.partner.setPersistenceRequired();
			this.heard = (who, e) -> {
				if (who == this.player) {
					this.seen.add(e.getValue());
				}
			};
			DrillBridge.onLesson(this.heard);
		}

		void run() {
			this.helper.onEachTick(() -> {
				if (this.over) {
					return;
				}
				try {
					tick();
				} catch (Throwable e) {
					clear();
					throw e instanceof RuntimeException failed ? failed : new IllegalStateException(e);
				}
			});
		}

		private void clear() {
			this.over = true;
			TrainingPartners.taught(this.level, this.player, this.partner);
			try {
				((List<?>) Class.forName("com.jaymospowers.fight.Coaching").getField("EVENTS").get(null)).remove(this.heard);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
			this.partner.discard();
			removePlayer(this.helper, this.player);
		}

		private void next() {
			this.stage++;
			this.ticks = 0;
			this.seen.clear();
		}

		private void press() throws ReflectiveOperationException {
			Method press = Class.forName("com.jaymospowers.fight.Swing").getDeclaredMethod("press", ServerPlayer.class, int.class);
			press.setAccessible(true);
			press.invoke(null, this.player, 0);
		}

		/** What the partner's drilled to do: {@code Drill}'s answer to one of its questions. */
		private boolean drill(String question) throws ReflectiveOperationException {
			Method m = Class.forName("com.jaymospowers.fight.Drill").getDeclaredMethod(question, LivingEntity.class);
			m.setAccessible(true);
			return (boolean) m.invoke(null, this.partner);
		}

		private void hail(Hails.Act act) {
			check(this.helper, TrainingPartners.hailed(this.level, this.player, this.partner, act), "they answer %s", act);
		}

		private void face() {
			Vec3 at = this.helper.absoluteVec(new Vec3(4.5, 1, 4.6)), to = this.partner.position().subtract(at);
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			this.player.snapTo(at.x, at.y, at.z, yaw, 0);
			this.player.setYHeadRot(yaw);
			this.player.yBodyRot = yaw;
			this.player.setDeltaMovement(Vec3.ZERO);
			this.player.setOnGround(true);
			this.player.setHealth(this.player.getMaxHealth());
			Retaliation.letGo(this.player, this.level, this.partner);
			this.player.doTick();
			setQuietly();
		}

		private void setQuietly() {
			try {
				setCombatMode(this.player, true);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}

		private void tick() throws ReflectiveOperationException {
			this.ticks++;
			face();
			check(this.helper, !peopleEnabled(), "armed people are off");
			check(this.helper, this.ticks < 260, "stage %s took too long: %s, partner %s blocks off, guard up %s, still training %s with %s, player swinging %s, striking %s", this.stage, this.seen,
				this.partner.distanceTo(this.player), guardUp(this.partner), TrainingPartners.active(this.partner, this.player), this.partner.getMainHandItem(), swingBusy(this.player),
				swingBusy(this.partner));
			switch (this.stage) {
				case 0 -> {
					// (one with something else on their mind says so: asked again a moment later)
					if (this.ticks >= SETTLED && this.ticks % 10 == 0) {
						hail(Hails.Act.TRAIN_BLOCK);
						if (TrainingPartners.active(this.partner, this.player)) {
							check(this.helper, drill("gives") && BetterCombatBridge.nearby(this.partner), "one who just blocks does it on Powers' guard: told %s, holding %s", drill("gives"),
								this.partner.getMainHandItem());
							next();
						}
					}
				}
				case 1 -> {
					// (your blow rings on their guard and carries on: it counts, and nobody's hurt)
					check(this.helper, !swingBusy(this.partner), "they throw nothing");
					if (this.ticks > 20 && guardUp(this.partner) && !swingBusy(this.player)) {
						press();
					}
					if (this.seen.contains("steer.0")) {
						check(this.helper, this.partner.getHealth() >= this.partner.getMaxHealth() - 0.01F, "a blow on their guard hurts nobody: %s of %s, by %s", this.partner.getHealth(),
							this.partner.getMaxHealth(), this.partner.getLastDamageSource());
						hail(Hails.Act.TRAIN_REPEAT);
						check(this.helper, (TrainingPartners.offered(this.player, this.partner) & Hails.Act.TRAIN_RIPOSTE.hiBit()) != 0L, "and can be asked to riposte");
						hail(Hails.Act.TRAIN_RIPOSTE);
						next();
					}
				}
				case 2 -> {
					// (a parry of the blow, as it comes: then theirs of it back)
					Object swing = swingOf(this.partner);
					boolean coming = swingBusy(this.partner) && !swingRecoil(swing);
					if (coming && !this.seen.contains("met.parry")) {
						guardHold(this.player, true);
						Object guard = guardOf(this.player);
						if (guard != null) {
							Method take = guard.getClass().getDeclaredMethod("take", swing.getClass(), Vec3.class);
							take.setAccessible(true);
							take.invoke(guard, swing, this.player.getEyePosition());
						}
					} else if (this.seen.contains("met.parry")) {
						guardHold(this.player, false);
						if (coming) {
							Field depth = swing.getClass().getDeclaredField("riposteDepth");
							depth.setAccessible(true);
							check(this.helper, depth.getInt(swing) == 1, "the answer to a parry is a riposte: %s deep", depth.getInt(swing));
							hail(Hails.Act.TRAIN_STOP);
							check(this.helper, !drill("on") && !BetterCombatBridge.nearby(this.partner), "and they're as they were once it's over");
							next();
						}
					}
				}
				case 3 -> {
					if (this.ticks < TrainingPartners.GRACE + 5) {
						return;
					}
					// (the lessons: a veteran's, which this one isn't yet)
					hail(Hails.Act.TRAIN_BLOCK);
					Field sessions = TrainingPartners.class.getDeclaredField("SESSIONS");
					sessions.setAccessible(true);
					Object session = ((Map<?, ?>) sessions.get(null)).get(this.player.getUUID());
					Class<?> modes = Class.forName("com.jaymoskingdoms.player.training.TrainingPartners$Mode");
					Method into = TrainingPartners.class.getDeclaredMethod("into", ServerLevel.class, ServerPlayer.class, session.getClass(), modes);
					into.setAccessible(true);
					into.invoke(null, this.level, this.player, session, Enum.valueOf(modes.asSubclass(Enum.class), "LADDER"));
					check(this.helper, com.jaymoskingdoms.forms.LessonLadder.place(this.player, this.partner)[0] == 0 && drill("gives"), "the first step");
					var progress = this.player.getAttached(Skills.PROGRESS);
					this.xp = progress == null ? 0 : progress.xp().values().stream().mapToInt(Integer::intValue).sum();
					next();
				}
				default -> {
					if (guardUp(this.partner) && !swingBusy(this.player)) {
						press();
					}
					int[] at = com.jaymoskingdoms.forms.LessonLadder.place(this.player, this.partner);
					if (at[0] > 0) {
						check(this.helper, at[0] == 1 && this.seen.stream().filter("steer.0"::equals).count() == 3, "three straight blows and the next step: %s, %s", at[0], this.seen);
						int now = this.player.getAttached(Skills.PROGRESS).xp().values().stream().mapToInt(Integer::intValue).sum();
						check(this.helper, now >= this.xp + 10, "a step done is worth something: %s, was %s", now, this.xp);
						clear();
						this.helper.succeed();
					}
				}
			}
		}

		private static @Nullable Object guardOf(LivingEntity body) throws ReflectiveOperationException {
			Method up = Class.forName("com.jaymospowers.fight.Guard").getDeclaredMethod("up", LivingEntity.class);
			up.setAccessible(true);
			return up.invoke(null, body);
		}
	}

	/** One asked to a duel while they see to someone downed leaves them to it, and isn't fetched back while it lasts. */
	@GameTest(environment = "jaymoskingdoms-test:people_bouts", maxTicks = 200)
	public void aDuellistIsNotCalledToTheDowned(GameTestHelper helper) throws ReflectiveOperationException {
		pen(helper, 8);
		ServerLevel level = helper.getLevel();
		ServerPlayer player = realPlayer(helper, new Vec3(4.5, 1, 5.0));
		Villager duellist = guard(helper, 4.5, 2.45, 0, new ItemStack(Items.IRON_SWORD));
		Villager body = guard(helper, 1.5, 6.5, 0, ItemStack.EMPTY);
		body.setNoAi(true);
		body.addTag(Downed.DOWNED_TAG);
		Method tend = Downed.class.getDeclaredMethod("tendBy", ServerLevel.class, LivingEntity.class, Villager.class, ServerPlayer.class);
		tend.setAccessible(true);
		tend.invoke(null, level, body, duellist, null);
		helper.runAfterDelay(3, () -> {
			check(helper, Downed.helping(duellist), "someone idle goes to the downed");
			check(helper, Duels.bout(level, player, duellist, 1.0F, 30, result -> {}), "a duel begins");
		});
		for (int at = 6; at <= 80; at++) {
			helper.runAfterDelay(at, () -> check(helper, Duels.busy(duellist.getUUID()) && !Downed.helping(duellist), "a duellist minds the duel"));
		}
		helper.runAfterDelay(81, () -> {
			body.discard();
			duellist.discard();
			removePlayer(helper, player);
			helper.succeed();
		});
	}

	private static final class Bout {
		static final List<String> KINDS = List.of("duel", "parries", "spar", "lesson");
		static final int GIVE_UP = 340, WANTED = 3, DRILL_GIVE_UP = 800;
		/** How near (blocks) the veteran of Ten Parries steps in to strike. */
		static final double PARRY_GAP = 1.54;
		/** The most the hardest difficulty makes of a mob's blow. */
		static final float HARDEST = 1.5F;
		final GameTestHelper helper;
		final ServerLevel level;
		final String kind;
		final ServerPlayer player;
		final Villager partner;
		final ItemStack weapon;
		final float harm;
		int turned, ticks, hits, strokes, strokeAt = -1000, shortest = Integer.MAX_VALUE;
		float worst, health;
		boolean busy, strokeSinceHit = true;

		Bout(GameTestHelper helper, String kind) throws ReflectiveOperationException {
			this.helper = helper;
			this.level = helper.getLevel();
			this.kind = kind;
			this.player = realPlayer(helper, new Vec3(4.5, 1, 5.0));
			// (an axe's stroke begins nearer than the 2.6 blocks a duel stands its fighter at)
			this.weapon = new ItemStack(kind.equals("duel") ? Items.IRON_AXE : Items.IRON_SWORD);
			this.partner = guard(helper, 4.5, 2.45, 0, this.weapon);
			// (some guards turn out to have Valor, whose rank adds to every blow: this one is ordinary, so each run is the same)
			this.partner.addTag(ValorFolk.ROLLED);
			// (nor do they show a move of a school: one of a trained guard's can win the duel at a blow, and these are the core's strokes)
			Field ready = com.jaymoskingdoms.forms.SchooledGuards.class.getDeclaredField("READY");
			ready.setAccessible(true);
			@SuppressWarnings("unchecked")
			var resting = (Map<net.minecraft.world.entity.Mob, Long>) ready.get(null);
			resting.put(this.partner, Long.MAX_VALUE);
			this.partner.setPersistenceRequired();
			this.face();
			this.health = this.player.getHealth();
			switch (kind) {
				case "duel" -> {
					this.harm = 3.0F;
					// (dressed for a watch that's over by now: MCA's round of their gear, some 100 ticks on, would empty their hands)
					this.partner.getBrain().setMemory(net.conczin.mca.entity.ai.MemoryModuleTypeMCA.WEARS_ARMOR, true);
					check(helper, Duels.bout(this.level, this.player, this.partner, this.harm, 30, result -> {}), "a duel begins");
				}
				case "parries" -> {
					this.harm = 2.0F;
					this.player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
					Class<?> kinds = Class.forName("com.jaymoskingdoms.forms.GuardDrills$Kind");
					Method begin = com.jaymoskingdoms.forms.GuardDrills.class.getDeclaredMethod("begin", ServerLevel.class, PathfinderMob.class, ServerPlayer.class, kinds);
					begin.setAccessible(true);
					check(helper, (boolean) begin.invoke(null, this.level, this.partner, this.player, Enum.valueOf(kinds.asSubclass(Enum.class), "PARRIES")), "Ten Parries begins");
				}
				case "spar" -> {
					Class<?> type = Class.forName("com.jaymoskingdoms.ValorFolk$Spar");
					var make = type.getDeclaredConstructors()[0];
					make.setAccessible(true);
					Field spars = ValorFolk.class.getDeclaredField("SPARS");
					spars.setAccessible(true);
					@SuppressWarnings("unchecked")
					var all = (java.util.Collection<Object>) spars.get(null);
					all.add(make.newInstance(this.partner, this.player.getUUID(), this.level.getGameTime() + 1200));
					Valor.Data data = Valor.of(this.partner);
					this.harm = ValorFolk.SPAR_HARM + ValorFolk.SPAR_HARM_PER_RANK * (data == null ? 0 : data.rank());
				}
				default -> {
					this.harm = Float.NaN;
					check(helper, TrainingPartners.hailed(this.level, this.player, this.partner, Hails.Act.TRAIN_SPAR)
						&& TrainingPartners.active(this.partner, this.player), "a lesson begins");
				}
			}
		}

		private void face() {
			Vec3 at = this.helper.absoluteVec(new Vec3(4.5, 1, 5.0));
			Vec3 to = this.partner.position().subtract(at);
			float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
			this.player.snapTo(at.x, at.y, at.z, yaw, 0);
			this.player.setYHeadRot(yaw);
			this.player.yBodyRot = yaw;
			this.player.setDeltaMovement(Vec3.ZERO);
		}

		/** Keeps the veteran before the shield, on the ground: from a step nearer, or a hop, his blade comes round it or over it. */
		private void stand() {
			Vec3 at = this.helper.absoluteVec(new Vec3(4.5, 1, 5.0 - PARRY_GAP));
			Vec3 now = this.partner.position();
			if (Math.abs(now.x - at.x) > 0.01 || now.y > at.y + 0.01 || now.z > at.z) {
				this.partner.setPos(at.x, at.y, Math.min(now.z, at.z));
				this.partner.setDeltaMovement(Vec3.ZERO);
			}
		}

		private int parries() throws ReflectiveOperationException {
			Field runs = com.jaymoskingdoms.forms.GuardDrills.class.getDeclaredField("RUNS");
			runs.setAccessible(true);
			Object run = ((Map<?, ?>) runs.get(null)).get(this.player.getUUID());
			if (run == null) {
				return 0;
			}
			Field parries = run.getClass().getDeclaredField("parries");
			parries.setAccessible(true);
			return parries.getInt(run);
		}

		/** Whether Ten Parries was seen through (only a finished drill is written down: the tenth parry can end it in the same tick). */
		private boolean finished() {
			var state = this.player.getAttached(com.jaymoskingdoms.forms.GuardDrills.DRILLS);
			return state != null && state.done().containsKey(this.partner.getUUID().toString());
		}

		/** One server tick of it; true once it's shown what it should. */
		boolean tick() throws ReflectiveOperationException {
			this.ticks++;
			this.face();
			// (a hothead may take being faced so long for a stare, and pick a fist fight on top of the bout)
			Retaliation.letGo(this.player, this.level, this.partner);
			check(this.helper, this.finished() || this.partner.getMainHandItem().is(this.weapon.getItem()), "%s: a fighter keeps their weapon in hand, not %s (tick %s)", this.kind,
				this.partner.getMainHandItem(), this.ticks);
			// (nobody's client sends this player's ticks: a shield raised has to be held a moment)
			this.player.doTick();
			boolean parry = this.kind.equals("parries");
			if (parry) {
				this.stand();
			}
			int turnedNow = parry ? this.parries() : 0;
			this.turned = Math.max(this.turned, turnedNow);
			// (one blow of the drill, after the second parry, is taken unguarded: it stings, and no more)
			if (parry && (this.turned < 2 || this.hits > 0)) {
				// (a player's shield is the guard key's, which works in combat mode)
				setCombatMode(this.player, true);
				if (!guardUp(this.player)) {
					guardHold(this.player, true);
				}
			} else if (guardUp(this.player)) {
				guardHold(this.player, false);
			}
			boolean striking = swingBusy(this.partner);
			if (striking && !this.busy) {
				this.strokes++;
				if (this.strokes > 1) {
					this.shortest = Math.min(this.shortest, this.ticks - this.strokeAt);
				}
				this.strokeAt = this.ticks;
				this.strokeSinceHit = true;
			}
			this.busy = striking;
			// (their health settles to its own most as they arrive)
			float lost = Math.min(this.health, this.player.getMaxHealth()) - this.player.getHealth();
			if (lost > 0.01F) {
				this.hits++;
				this.worst = Math.max(this.worst, lost);
				check(this.helper, this.strokeSinceHit, "%s: every hurt comes of a stroke (lost %s, holding %s, on the core %s, last hurt by %s)", this.kind, lost,
					this.partner.getMainHandItem(), BetterCombatBridge.nearby(this.partner), this.player.getLastDamageSource());
				this.strokeSinceHit = false;
				this.player.setHealth(this.player.getMaxHealth());
			}
			this.health = this.player.getHealth();
			boolean shown = parry ? this.finished() && this.hits == 1 : this.hits >= WANTED;
			check(this.helper, shown || this.ticks < (parry ? DRILL_GIVE_UP : GIVE_UP), "%s: only %s hits of %s strokes, %s parries in %s ticks (%s blocks apart)", this.kind, this.hits, this.strokes,
				this.turned, this.ticks, this.partner.distanceTo(this.player));
			if (!shown) {
				return false;
			}
			JaymosKingdoms.LOGGER.info("bout {}: {} hits of {} strokes in {} ticks, hardest {}, strokes at least {} ticks apart", this.kind, this.hits, this.strokes, this.ticks, this.worst, this.shortest);
			if (Float.isNaN(this.harm)) {
				check(this.helper, this.shortest >= MobCombat.swingTicks(this.partner), "a lesson keeps its pace: %s ticks apart, not %s", this.shortest, MobCombat.swingTicks(this.partner));
			} else {
				check(this.helper, this.worst <= this.harm * HARDEST + 0.01F, "%s does its own harm: %s, not the weapon's %s", this.kind, this.harm, this.worst);
			}
			return true;
		}

		void clear() {
			this.partner.discard();
			removePlayer(this.helper, this.player);
		}
	}

	/**
	 * Person-vs-person swings, blocks, clashes, weapon styles, shield order, MCA body-size blade scaling,
	 * and preserved on-hit hooks (CordonFolk AshRot & MCA attackedEntity).
	 */
	@GameTest
	public void personVsPersonStylesAndHooks(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		floor(helper);
		ServerLevel level = helper.getLevel();
		ServerPlayer viewer = realPlayer(helper, new Vec3(7.5, 1, 7.5));
		setTestPeople(true);
		try {
			// 1. MCA guard vs Folk soldier: stroke lands, no weapon wear, multiple styles.
			for (String style : List.of("sword", "axe", "spear")) {
				Villager g = guard(helper, 4.5, 2.5, 0, weaponFor(style));
				Folk f = soldier(helper, 4.5, 3.9, 180, 91, new ItemStack(Items.IRON_SWORD));
				try {
					check(helper, PowersCompat.armedFighter(g) && PowersCompat.armedFighter(f), "both on core for %s", style);
					float fHp = f.getHealth();
					check(helper, BetterCombatBridge.fight(g, f, true) && swingBusy(g) && PowersCompat.striking(g), "guard starts %s stroke", style);
					stepCore(level, 16, g, f);
					check(helper, f.getHealth() < fHp, "guard %s stroke hurts Folk soldier", style);
					check(helper, g.getMainHandItem().getDamageValue() == 0, "guard %s weapon does not wear", style);
				} finally {
					g.discard();
					f.discard();
				}
			}

			// 2. Person-vs-person block & no block weapon wear (plus stale guard drops once orders stop).
			Villager blocker = guard(helper, 4.5, 3.8, 180, new ItemStack(Items.IRON_SWORD));
			Folk attacker = soldier(helper, 4.5, 2.5, 0, 92, new ItemStack(Items.IRON_SWORD));
			try {
				// Step past the initial parry window (4 ticks) while keeping the order fresh so this tests a steady block.
				for (int i = 0; i < 12; i++) {
					BetterCombatBridge.fight(blocker, attacker, false);
					stepCore(level, 1, blocker, attacker);
				}
				check(helper, guardUp(blocker), "MCA guard raises blade guard");
				float bHp = blocker.getHealth();
				BetterCombatBridge.fight(attacker, blocker, true);
				Object atkSwing = swingOf(attacker);
				for (int i = 0; i < 12; i++) {
					BetterCombatBridge.fight(blocker, attacker, false);
					stepCore(level, 1, blocker, attacker);
				}
				check(helper, blocker.getHealth() == bHp && swingRecoil(atkSwing), "person blocks person stroke");
				check(helper, blocker.getMainHandItem().getDamageValue() == 0, "blocking person weapon does not wear");
				// Without refreshing the order, the guard drops cleanly after REST ticks.
				stepCore(level, 10, blocker, attacker);
				check(helper, !guardUp(blocker), "guard drops when orders stop");
			} finally {
				blocker.discard();
				attacker.discard();
			}

			// 3. Person-vs-person clash (two equal live blades meet at blade range -> both recoil, no damage).
			Villager cA = guard(helper, 4.5, 2.5, 0, new ItemStack(Items.IRON_SWORD));
			Folk cB = soldier(helper, 4.5, 5.1, 180, 93, new ItemStack(Items.IRON_SWORD));
			try {
				if (cA instanceof VillagerEntityMCA vm) {
					vm.getGenetics().setGene(Genetics.SIZE, 0.5F);
					vm.getGenetics().setGene(Genetics.WIDTH, 0.5F);
					// (a dwarf's arm, or a broad one's, brings the blade by elsewhere)
					List.copyOf(vm.getTraits().getTraits()).forEach(vm.getTraits()::removeTrait);
					vm.refreshDimensions();
				}
				cA.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0);
				cB.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(6.0);
				float hpA = cA.getHealth(), hpB = cB.getHealth();
				// (each its weapon's first stroke and the usual grip, not whichever is theirs: a blade in both hands is slower
				// and heavier, and passes the other by)
				setFight("Fencer", "test", false);
				setFight("Wield", "testHalf", false);
				BetterCombatBridge.fight(cA, cB, true);
				BetterCombatBridge.fight(cB, cA, true);
				check(helper, swingBusy(cA) && swingBusy(cB), "both start clash strokes");
				Object swA = swingOf(cA), swB = swingOf(cB);
				stepCore(level, 12, cA, cB);
				check(helper, swingRecoil(swA) && swingRecoil(swB) && cA.getHealth() == hpA && cB.getHealth() == hpB,
					"simultaneous strokes clash cleanly (recoil=%s/%s, hp=%s/%s vs %s/%s)",
					swingRecoil(swA), swingRecoil(swB), cA.getHealth(), hpA, cB.getHealth(), hpB);
			} finally {
				setFight("Fencer", "test", null);
				setFight("Wield", "testHalf", null);
				cA.discard();
				cB.discard();
			}

			// 4. Shield order on a person (Folk with off-hand shield: shield comes before stroke, stays down mid-stroke).
			Folk shielded = soldier(helper, 4.5, 2.5, 0, 94, new ItemStack(Items.IRON_SWORD));
			Villager foe = guard(helper, 4.5, 3.8, 180, new ItemStack(Items.IRON_SWORD));
			try {
				shielded.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
				shielded.setTarget(foe);
				MeleeAttackGoal goal = new MeleeAttackGoal(shielded, 1, false);
				shielded.setTarget(null);
				check(helper, MobShields.incoming(shielded, 40, 0, 20), "person raises shield for incoming shot");
				shielded.setTarget(foe);
				goal.tick();
				check(helper, MobShields.guarding(shielded) && !PowersCompat.striking(shielded), "shield comes before person stroke");
				shielded.stopUsingItem();
				BetterCombatBridge.fight(shielded, foe, true);
				check(helper, PowersCompat.striking(shielded), "person stroke started");
				check(helper, !MobShields.guard(shielded, foe) && !MobShields.guarding(shielded), "shield stays down mid-stroke on person");
			} finally {
				shielded.discard();
				foe.discard();
			}

			// 5. MCA body-size blade scaling: tall MCA guard sweeps higher/longer blade than short MCA guard.
			Villager tall = guard(helper, 2.5, 2.5, 0, new ItemStack(Items.IRON_SWORD));
			Villager tiny = guard(helper, 2.5, 2.5, 0, new ItemStack(Items.IRON_SWORD));
			Folk dummy = soldier(helper, 2.5, 4.0, 180, 95, new ItemStack(Items.IRON_SWORD));
			try {
				if (tall instanceof VillagerEntityMCA vTall && tiny instanceof VillagerEntityMCA vTiny) {
					vTall.getGenetics().setGene(Genetics.SIZE, 1.0F);
					vTall.getGenetics().setGene(Genetics.WIDTH, 1.0F);
					vTiny.getGenetics().setGene(Genetics.SIZE, 0.0F);
					vTiny.getGenetics().setGene(Genetics.WIDTH, 0.0F);
					for (VillagerEntityMCA sized : List.of(vTall, vTiny)) {
						// (a dwarf is short whatever their size gene)
						for (var trait : List.copyOf(sized.getTraits().getTraits())) {
							sized.getTraits().removeTrait(trait);
						}
					}
					vTall.refreshDimensions();
					vTiny.refreshDimensions();
					check(helper, vTall.getVisualVerticalScaleFactor() > vTiny.getVisualVerticalScaleFactor() + 0.1F,
						"tall MCA villager has larger vertical visual scale (%s vs %s)",
						vTall.getVisualVerticalScaleFactor(), vTiny.getVisualVerticalScaleFactor());
					BetterCombatBridge.fight(tall, dummy, true);
					BetterCombatBridge.fight(tiny, dummy, true);
					Vec3[] tallEdge = new Vec3[2], tinyEdge = new Vec3[2];
					swingEdge(swingOf(tall), 8.0F, tallEdge);
					swingEdge(swingOf(tiny), 8.0F, tinyEdge);
					double tallLen = tallEdge[0].distanceTo(tallEdge[1]);
					double tinyLen = tinyEdge[0].distanceTo(tinyEdge[1]);
					check(helper, tallEdge[0].y > tinyEdge[0].y + 0.1 && tallLen > tinyLen + 0.05,
						"MCA body size scales swept blade (y: %s vs %s, len: %s vs %s)",
						tallEdge[0].y, tinyEdge[0].y, tallLen, tinyLen);
				}
			} finally {
				tall.discard();
				tiny.discard();
				dummy.discard();
			}

			// 6. CordonFolk on-hit effect (Stalker applies AshRot on core stroke hit).
			CordonFolk stalker = helper.spawn(Cordon.TYPES.get(Cordon.Rank.STALKER), new Vec3(4.5, 1, 2.5), EntitySpawnReason.MOB_SUMMONED);
			Villager victim = guard(helper, 4.5, 3.9, 180, new ItemStack(Items.IRON_SWORD));
			try {
				Vec3 sAt = helper.absoluteVec(new Vec3(4.5, 1, 2.5));
				stalker.snapTo(sAt.x, sAt.y, sAt.z, 0, 0);
				stalker.setYHeadRot(0);
				stalker.yBodyRot = 0;
				stalker.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
				check(helper, BetterCombatBridge.fight(stalker, victim, true) && swingBusy(stalker), "Cordon Stalker starts core stroke");
				stepCore(level, 14, stalker, victim);
				check(helper, AshRot.stacks(victim) > 0, "Cordon Stalker core stroke applies AshRot");
			} finally {
				stalker.discard();
				victim.discard();
			}
		} finally {
			setTestPeople(null);
			removePlayer(helper, viewer);
		}
		helper.succeed();
	}

	/**
	 * Every Kingdoms rule holds at order time AND mid-stroke/guard/clash:
	 * friendly fire, hiring (and employer's party), bound, captives, ransom, downed,
	 * turn-taking, holding back (drummer, shield, staggered, breathing), creed, and duels.
	 */
	@GameTest
	public void kingdomsRulesSpareAlliesAndProtected(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		floor(helper);
		ServerLevel level = helper.getLevel();
		Villager a = guard(helper, 4.5, 2.5, 0, new ItemStack(Items.IRON_SWORD));
		Villager b = guard(helper, 4.5, 3.8, 180, new ItemStack(Items.IRON_SWORD));
		Folk f1 = soldier(helper, 2.5, 2.5, 0, 50, new ItemStack(Items.IRON_SWORD));
		Folk f2 = soldier(helper, 2.5, 3.8, 180, 50, new ItemStack(Items.IRON_SWORD));
		ServerPlayer player = realPlayer(helper, new Vec3(4.5, 1, 5.5));
		ServerPlayer ally = realPlayer(helper, new Vec3(6.5, 1, 5.5));
		setTestPeople(true);
		try {
			// Friendly fire: town guards spare each other, same-faction Folk spare each other — real strokes, guards, and clashes never touch them.
			check(helper, !BetterCombatBridge.ordinary(a, b), "town guards spare one another");
			BetterCombatBridge.fight(a, b, true);
			check(helper, !swingBusy(a) && !guardUp(a), "friendly town guard starts no stroke or guard");
			check(helper, !BetterCombatBridge.ordinary(f1, f2), "same-faction Folk spare one another");
			BetterCombatBridge.fight(f1, f2, true);
			check(helper, !swingBusy(f1) && !guardUp(f1), "same-faction Folk starts no stroke or guard");
			// Even if two allies are both swinging at external enemies right in front of each other, their blades do not clash.
			Folk foeA = soldier(helper, 4.5, 4.5, 180, 61, new ItemStack(Items.IRON_SWORD));
			Folk foeB = soldier(helper, 4.5, 1.8, 0, 62, new ItemStack(Items.IRON_SWORD));
			try {
				BetterCombatBridge.fight(a, foeA, true);
				BetterCombatBridge.fight(b, foeB, true);
				Object swA = swingOf(a), swB = swingOf(b);
				check(helper, swingBusy(a) && swingBusy(b), "allies swing at external foes");
				stepCore(level, 12, a, b, foeA, foeB);
				check(helper, !swingRecoil(swA) && !swingRecoil(swB), "allied blades never clash with one another");
			} finally {
				foeA.discard();
				foeB.discard();
			}
			stepCore(level, 16, a, b);

			// Hiring: hired guard spares employer AND employer's party mate (PvP off by default).
			b.setAttached(Followers.ORDER, new Followers.Order(Followers.FOLLOW, player.getUUID(), 0));
			check(helper, !BetterCombatBridge.ordinary(b, player), "hired guard spares employer");
			BetterCombatBridge.fight(b, player, true);
			check(helper, !swingBusy(b), "hired guard cannot swing at employer");
			Method joinParty = Parties.class.getDeclaredMethod("join", ServerPlayer.class, ServerPlayer.class);
			joinParty.setAccessible(true);
			joinParty.invoke(null, player, ally);
			check(helper, Parties.allied(player, ally) && !BetterCombatBridge.ordinary(b, ally), "hired guard spares employer's party ally");
			check(helper, BetterCombatBridge.ordinary(a, b), "different sides can fight");

			// Bound: protects both ways — revokes mid-windup stroke, prevents clash, prevents guard.
			BetterCombatBridge.fight(a, b, true);
			check(helper, swingBusy(a), "hostile guard begins stroke");
			b.setAttached(Captives.BOUND, true);
			check(helper, !BetterCombatBridge.ordinary(a, b) && !BetterCombatBridge.ordinary(b, a), "chains protect both ways");
			stepCore(level, 1, a, b);
			check(helper, !swingBusy(a) && !mayStrike(a, b), "binding cancels active stroke before contact");
			b.removeAttached(Captives.BOUND);
			stepCore(level, 10, a, b);

			// Captives: captive in custody cannot be struck.
			BetterCombatBridge.fight(a, b, true);
			check(helper, swingBusy(a), "stroke before custody");
			b.setAttached(Captives.CAPTIVE, new Captives.Captive(1, Optional.empty(), 0, 0));
			check(helper, !BetterCombatBridge.ordinary(a, b), "captive in custody");
			stepCore(level, 1, a, b);
			check(helper, !swingBusy(a) && !mayStrike(a, b), "captive cancels stroke");
			b.removeAttached(Captives.CAPTIVE);
			stepCore(level, 10, a, b);

			// Ransom: protects both ways and revokes active stroke.
			var world = Factions.level(level.getServer());
			var oldRansoms = world.getAttachedOrElse(FieldRansoms.RANSOMS, Map.of());
			try {
				BetterCombatBridge.fight(a, b, true);
				world.setAttached(FieldRansoms.RANSOMS, Map.of(b.getUUID().toString(), new FieldRansoms.Ransom(1, 2, 15, 0, false, 0)));
				check(helper, !BetterCombatBridge.ordinary(a, b) && !BetterCombatBridge.ordinary(b, a), "held for ransom");
				stepCore(level, 1, a, b);
				check(helper, !swingBusy(a), "ransom cancels stroke");
			} finally {
				world.setAttached(FieldRansoms.RANSOMS, oldRansoms);
			}
			stepCore(level, 10, a, b);

			// Downed: protects both ways and cancels stroke.
			BetterCombatBridge.fight(a, b, true);
			b.addTag(Downed.DOWNED_TAG);
			check(helper, !BetterCombatBridge.ordinary(a, b) && !BetterCombatBridge.ordinary(b, a), "downed spared");
			stepCore(level, 1, a, b);
			check(helper, !swingBusy(a), "downed cancels stroke");
			b.removeTag(Downed.DOWNED_TAG);
			stepCore(level, 10, a, b);

			// Turn-taking: waiting turn blocks and interrupts stroke.
			BetterCombatBridge.fight(a, b, true);
			a.addTag(Turns.POWERS_WAITING);
			check(helper, !BetterCombatBridge.ordinary(a, b), "waiting turn");
			stepCore(level, 1, a, b);
			check(helper, !swingBusy(a), "turn wait interrupts stroke");
			a.removeTag(Turns.POWERS_WAITING);
			stepCore(level, 10, a, b);

			// Holding back: drummer holding back blocks stroke.
			a.setAttached(Drummers.DRUM, true);
			check(helper, !BetterCombatBridge.ordinary(a, b), "drummer holds back");
			BetterCombatBridge.fight(a, b, true);
			check(helper, !swingBusy(a), "drummer does not swing");
			a.removeAttached(Drummers.DRUM);

			// Creed: Chivalry yielding blocks and interrupts stroke.
			BetterCombatBridge.fight(a, b, true);
			Method stateMethod = CreedTactics.class.getDeclaredMethod("state", Mob.class);
			stateMethod.setAccessible(true);
			Object tactics = stateMethod.invoke(null, a);
			Field yielding = tactics.getClass().getDeclaredField("yielding");
			yielding.setAccessible(true);
			yielding.setBoolean(tactics, true);
			check(helper, !BetterCombatBridge.ordinary(a, b), "chivalry yields");
			stepCore(level, 1, a, b);
			check(helper, !swingBusy(a), "chivalry yield interrupts stroke");
			yielding.setBoolean(tactics, false);
			stepCore(level, 10, a, b);
			check(helper, BetterCombatBridge.ordinary(a, b), "released to fight");

			// Duels: real player vs duellist; bystander spared from stroke/guard/clash; duel floor ends bout and revokes order.
			Vec3 pAt = helper.absoluteVec(new Vec3(4.5, 1, 3.8));
			player.snapTo(pAt.x, pAt.y, pAt.z, 180, 0);
			b.snapTo(pAt.x + 1.2, pAt.y, pAt.z, 180, 0);
			check(helper, Duels.bout(level, player, a, 3, 20, result -> {}), "duel starts");
			check(helper, BetterCombatBridge.bout(a, player) && !BetterCombatBridge.ordinary(b, player),
				"the duel partner may fight, a hired guard still spares their employer");
			check(helper, BetterCombatBridge.ordinary(f1, a) && BetterCombatBridge.ordinary(a, f1) && BetterCombatBridge.ordinary(f1, player),
				"a duel shields nobody from an enemy who isn't in it, nor stops them fighting back");
			check(helper, !mayStrike(b, a), "a bystander's blade passes the duellists by");
			BetterCombatBridge.fight(a, player, true);
			check(helper, swingBusy(a) && mayStrike(a, player) && !mayStrike(a, b), "duellist swings only at duel partner");
			player.hurtServer(level, a.damageSources().mobAttack(a), 1000);
			check(helper, player.isAlive() && !BetterCombatBridge.bout(a, player), "duel floor saves player and ends bout");
			stepCore(level, 1, a, player);
			check(helper, !swingBusy(a), "expired duel order cancels active stroke");
			check(helper, !FriendlyBouts.in(player.getUUID()), "duel cleared from FriendlyBouts");
		} finally {
			setTestPeople(null);
			a.discard();
			b.discard();
			f1.discard();
			f2.discard();
			removePlayer(helper, ally);
			removePlayer(helper, player);
		}
		helper.succeed();
	}

	/**
	 * Sixty people (30 MCA guards + 30 Folk soldiers) on their real AI over real server ticks:
	 * first with armed_people off (vanilla), then with armed_people on (shared core), measuring whole server tick cost.
	 */
	@GameTest(environment = "jaymoskingdoms-test:people_crowd", maxTicks = 1200)
	public void sixtyPeopleFieldBattle(GameTestHelper helper) throws ReflectiveOperationException {
		if (!powersLoaded()) {
			helper.succeed();
			return;
		}
		Leftovers.realmsAround(helper);
		pen(helper, 8);
		// (the plot can lie across a chunk's edge, and the last row past it must be awake as well)
		BlockPos middle = helper.absolutePos(new BlockPos(4, 1, 4));
		SolmeriTests.awake(helper.getLevel(), middle, 1, true);
		// Keep a live creative watcher above the field so peopleNearby's hasNearbyAlivePlayer is true without being targeted.
		ServerPlayer watcher = realPlayer(helper, new Vec3(4.5, 8, 4.5));
		watcher.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
		int[] tick = {0};
		FieldCrowd[] crowd = new FieldCrowd[1];
		long[] means = new long[2];
		helper.onEachTick(() -> {
			int phase = tick[0] / FieldCrowd.TICKS, in = tick[0]++ % FieldCrowd.TICKS;
			if (phase >= 2) {
				return;
			}
			try {
				if (in == 0) {
					setTestPeople(phase == 1);
					crowd[0] = new FieldCrowd(helper);
				}
				crowd[0].tick(in);
				if (in == FieldCrowd.TICKS - 1) {
					means[phase] = crowd[0].end(helper, phase == 1);
					if (phase == 1) {
						setTestPeople(null);
						removePlayer(helper, watcher);
						SolmeriTests.awake(helper.getLevel(), middle, 1, false);
						JaymosKingdoms.LOGGER.info("60 people field battle, mean whole-tick ns: off={}, on={}", means[0], means[1]);
						check(helper, means[1] < 50_000_000L, "60 people whole server tick mean stays under 50ms: %s ns", means[1]);
						helper.succeed();
					}
				}
			} catch (Exception e) {
				tick[0] = 2 * FieldCrowd.TICKS;
				if (crowd[0] != null) {
					crowd[0].clear();
				}
				try {
					setTestPeople(null);
				} catch (ReflectiveOperationException ignored) {
				}
				removePlayer(helper, watcher);
				SolmeriTests.awake(helper.getLevel(), middle, 1, false);
				if (e instanceof RuntimeException re) {
					throw re;
				}
				throw new IllegalStateException(e);
			}
		});
	}

	private static final class FieldCrowd {
		static final int WARM = 60, TICKS = 300;
		final PathfinderMob[] bodies = new PathfinderMob[60];
		final int[] starts = new int[60];
		final boolean[] busy = new boolean[60];
		final double[] walked = new double[60];
		final float[] health = new float[60];
		/** Who has lost health at any moment: a sun-blooded guard's Sunflare mends their whole side, so the last tick can't say. */
		final boolean[] hurt = new boolean[60];
		int hits;
		final Vec3[] last = new Vec3[60];
		final long[] times = new long[TICKS - WARM];
		private final Method busyMethod;

		FieldCrowd(GameTestHelper helper) throws ReflectiveOperationException {
			this.busyMethod = Class.forName("com.jaymospowers.fight.Swing").getMethod("busy", LivingEntity.class);
			String[] styles = {"sword", "axe", "spear", "sword", "axe", "greatsword"};
			for (int i = 0; i < 60; i++) {
				int pair = i / 2;
				boolean folkSide = i % 2 == 1;
				double x = 1.0 + (pair % 6) * 1.2;
				// (within the test's own 8 blocks: past them can be the next chunk, which nobody keeps awake)
				double z = 0.9 + (pair / 6) * 1.35 + (folkSide ? 1.5 : 0.0);
				ItemStack weapon = weaponFor(styles[i % styles.length]);
				PathfinderMob body = folkSide
					? soldier(helper, x, z, 180, 120, weapon)
					: guard(helper, x, z, 0, weapon);
				body.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100000);
				body.setHealth(body.getMaxHealth());
				body.setPersistenceRequired();
				this.bodies[i] = body;
				this.last[i] = body.position();
			}
		}

		void tick(int in) throws ReflectiveOperationException {
			if (in >= WARM) {
				this.times[in - WARM] = lastServerTickNanos(this.bodies[0]);
			}
			for (int i = 0; i < 60; i++) {
				PathfinderMob body = this.bodies[i];
				PathfinderMob foe = this.bodies[i ^ 1];
				Comrades.aim(body, foe);
				boolean now = (boolean) this.busyMethod.invoke(null, body);
				if (now && !this.busy[i]) {
					this.starts[i]++;
				}
				this.busy[i] = now;
				if (body.getHealth() < this.health[i] - 0.01F) {
					this.hits++;
					this.hurt[i] = true;
				}
				this.health[i] = body.getHealth();
				this.walked[i] += body.position().distanceTo(this.last[i]);
				this.last[i] = body.position();
			}
		}

		private static long lastServerTickNanos(Mob body) {
			MinecraftServer server = body.level().getServer();
			long[] ring = server.getTickTimesNanos();
			return ring[Math.floorMod(server.getTickCount() - 1, ring.length)];
		}

		void clear() {
			for (PathfinderMob body : this.bodies) {
				if (body != null) {
					body.discard();
				}
			}
		}

		long end(GameTestHelper helper, boolean on) {
			int slowest = 0, moved = 0, mcaFought = 0, folkFought = 0, worn = 0, damaged = 0;
			for (int t = 1; t < this.times.length; t++) {
				if (this.times[t] > this.times[slowest]) {
					slowest = t;
				}
			}
			for (int i = 0; i < 60; i++) {
				PathfinderMob body = this.bodies[i];
				if (this.walked[i] > 0.3) {
					moved++;
				}
				if (this.starts[i] >= 2) {
					if (i % 2 == 0) {
						mcaFought++;
					} else {
						folkFought++;
					}
				}
				if (body.getMainHandItem().getDamageValue() > 0) {
					worn++;
				}
				if (this.hurt[i]) {
					damaged++;
				}
			}
			long most = this.times[slowest];
			long mean = (long) Arrays.stream(this.times).average().orElseThrow();
			long[] sorted = this.times.clone();
			Arrays.sort(sorted);
			long p95 = sorted[sorted.length * 95 / 100];
			int totalStarts = Arrays.stream(this.starts).sum();
			JaymosKingdoms.LOGGER.info(
				"60 people field battle (armed_people={}): {} strokes (MCA active={}/30, Folk active={}/30), moved={}/60, damaged={}/60, worn={}, whole-tick ns mean={} p95={} max={} (tick {})",
				on, totalStarts, mcaFought, folkFought, moved, damaged, worn, mean, p95, most, slowest);
			int struck = 0;
			for (int i = 0; i < 60; i += 2) {
				struck += this.bodies[i].getLastHurtMob() != null ? 1 : 0;
			}
			JaymosKingdoms.LOGGER.info("60 people field battle (armed_people={}): {} of 30 guards landed a blow, {} hurts in all", on, struck, this.hits);
			clear();
			check(helper, moved >= 50, "people moved under real AI: %s/60", moved);
			if (on) {
				check(helper, mcaFought >= 28 && folkFought >= 28 && totalStarts >= 400,
					"both MCA guards (%s/30) and Folk (%s/30) kept striking (total=%s)", mcaFought, folkFought, totalStarts);
				check(helper, struck >= 15 && damaged >= 45 && this.hits >= 120, "their blades landed: %s of 30 guards, %s/60 hurt, %s hurts", struck, damaged, this.hits);
				check(helper, worn == 0, "no mob weapon wore out: %s", worn);
			} else {
				check(helper, totalStarts == 0, "switch off started zero core strokes: %s", totalStarts);
			}
			return mean;
		}
	}
}
