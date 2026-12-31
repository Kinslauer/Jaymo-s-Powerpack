package com.jaymoskingdoms;

import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.disasters.Disasters;
import com.jaymoskingdoms.night.undead.Hollows;
import com.jaymoskingdoms.sailing.Ship;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.conczin.mca.server.world.data.PlayerSaveData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Game tests for the Solmeri, the people of Powers' Solmere: how hardy each standing is, their children, the walls that break
 * when one of them throws somebody, a visitor's day and crimes, the duel, the throne and its horn, and their ships.
 */
public final class SolmeriTests {
	private static final String SOLMERE = "com.jaymospowers.power.zfighter.solmere.";
	private static final int ORDINARY = 0, WARRIOR = 1, RULER = 2, CHILD = 3;

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Powers' {@code type.name(args)}, whoever may see it (Powers isn't compiled against here). */
	private static Object powers(final String type, final String name, final Object... args) {
		try {
			for (final Method m : Class.forName(type).getDeclaredMethods()) {
				if (m.getName().equals(name) && fits(m, args)) {
					m.setAccessible(true);
					return m.invoke(null, args);
				}
			}
		} catch (final InvocationTargetException e) {
			throw new IllegalStateException(type + "." + name, e.getCause());
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(type + "." + name, e);
		}
		throw new IllegalStateException("no " + type + "." + name);
	}

	private static boolean fits(final Method m, final Object[] args) {
		final Class<?>[] types = m.getParameterTypes();
		if (types.length != args.length) {
			return false;
		}
		for (int i = 0; i < types.length; i++) {
			if (args[i] != null && !types[i].isPrimitive() && !types[i].isInstance(args[i])) {
				return false;
			}
		}
		return true;
	}

	private static PathfinderMob make(final GameTestHelper helper, final Vec3 at, final int standing) {
		final Object made = powers(SOLMERE + "Solmeri", "make", helper.getLevel(), helper.absoluteVec(at), 0.0F, standing);
		check(helper, made instanceof PathfinderMob, "none of the Solmeri was made");
		check(helper, ((PathfinderMob)made).position().distanceTo(helper.absoluteVec(at)) < 1.0, "made somewhere else: %s", helper.relativeVec(((PathfinderMob)made).position()));
		return (PathfinderMob)made;
	}

	/** {@code mob} wears the uniform's pictures that begin with {@code who}, for a man or a woman as they are, and the picture is there. */
	private static void dressed(final GameTestHelper helper, final PathfinderMob mob, final String who) {
		final VillagerEntityMCA villager = (VillagerEntityMCA)mob;
		final String sex = who.equals("child_") ? "" : villager.getGenetics().getGender() == Gender.FEMALE ? "f_" : "m_";
		final String clothes = villager.getClothes();
		check(helper, clothes.startsWith(Uniforms.PREFIX + "solmeri/" + who + sex), "wears %s, not %s", clothes, who + sex);
		check(helper, SolmeriTests.class.getResource("/assets/" + clothes.replace(':', '/')) != null, "no picture %s", clothes);
	}

	/** {@code player} past the Hearth tier, whose rule holds down any one hit, or back in it. */
	public static void hearth(final ServerPlayer player, final boolean in) {
		WorldTiers.set(player, in ? WorldTiers.Tier.HEARTH : WorldTiers.Tier.BORDERLANDS);
	}

	/** How many visitors there have been: a name for each. */
	private static final java.util.concurrent.atomic.AtomicInteger VISITORS = new java.util.concurrent.atomic.AtomicInteger();

	/**
	 * A player in survival at {@code at}, under a name nobody else has. A party is kept by its members' names, so when they were all called
	 * the same, one test's party had every visitor after it in it: whoever of them stood near was given another test's tale too.
	 */
	public static ServerPlayer visitor(final GameTestHelper helper, final Vec3 at) {
		// (the helper's own mock players are always in creative, whom the Solmeri leave alone)
		final ServerLevel level = helper.getLevel();
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "visitor" + VISITORS.incrementAndGet()), false);
		final ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		// (their character is made: a newcomer still in MCA's creator is held up in the sky, out of harm's way, by StoryStasis)
		PlayerSaveData.get(player).setEntityDataSet(true);
		player.setGameMode(GameType.SURVIVAL);
		final Vec3 to = helper.absoluteVec(at);
		player.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		player.setHealth(player.getMaxHealth());
		return player;
	}

	private static void floor(final GameTestHelper helper) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
	}

	@GameTest
	public void eachIsAsHardyAsTheirStanding(final GameTestHelper helper) {
		floor(helper);
		final float[] health = {200.0F, 400.0F, 1500.0F};
		for (int s = ORDINARY; s <= RULER; s++) {
			final PathfinderMob mob = make(helper, new Vec3(2.5, 1.0, 2.5), s);
			check(helper, mob.getMaxHealth() == health[s] && mob.getHealth() == health[s], "standing %s has %s of %s health", s, mob.getHealth(), mob.getMaxHealth());
			check(helper, mob.entityTags().contains(ZFighterFolk.SOLMERI_STANDING + s), "standing %s isn't tagged with it", s);
			dressed(helper, mob, s == ORDINARY ? "folk_" : s == RULER ? "ruler_" : "warrior_");
			final float was = mob.getHealth();
			mob.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 40.0F);
			check(helper, mob.getHealth() < was, "standing %s can't be hurt", s);
			mob.discard();
		}
		helper.succeed();
	}

	/** What each wears and carries (Andy's picks, 2026-12-26), and that a warrior's javelin leaves a player with nothing on barely standing. */
	@GameTest(maxTicks = 200)
	public void theyAreArmedAndThrowHard(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final PathfinderMob folk = make(helper, new Vec3(1.5, 1.0, 1.5), ORDINARY), warrior = make(helper, new Vec3(3.5, 1.0, 1.5), WARRIOR),
			ruler = make(helper, new Vec3(6.5, 1.0, 1.5), RULER);
		for (final PathfinderMob mob : new PathfinderMob[] {folk, warrior, ruler}) {
			powers(SOLMERE + "SolmereGear", "keep", level, mob);
		}
		check(helper, folk.getMainHandItem().isEmpty() && folk.getItemBySlot(EquipmentSlot.CHEST).isEmpty(), "ordinary folk wear and hold nothing, not %s", folk.getMainHandItem());
		final ItemStack cuirass = warrior.getItemBySlot(EquipmentSlot.CHEST);
		check(helper, cuirass.is(HeraldryArmour.stack("muscle_cuirass").getItem()) && HeraldryArmour.BRONZE.equals(cuirass.get(HeraldryArmour.FINISH)),
			"a warrior should wear a bronze muscle cuirass, not %s", cuirass);
		check(helper, !warrior.getMainHandItem().isEmpty(), "a warrior should hold a polearm");
		check(helper, ruler.getItemBySlot(EquipmentSlot.HEAD).is(Regalia.ITEMS.get("laurel_crown")) && ruler.getItemBySlot(EquipmentSlot.CHEST).isEmpty(),
			"the ruler should wear a laurel, not %s", ruler.getItemBySlot(EquipmentSlot.HEAD));
		folk.discard();
		ruler.discard();
		warrior.setNoAi(true);
		final ServerPlayer player = visitor(helper, new Vec3(3.5, 1.0, 6.5));
		// (in Hearth no one hit takes more than a fifth of a player's health, whoever it is from: WorldTiers.hearthHit)
		check(helper, WorldTiers.hearthHit(player, level.damageSources().mobAttack(warrior), 100.0F) <= player.getMaxHealth() * WorldTiers.HEARTH_MOST_HIT, "Hearth's rule holds");
		WorldTiers.set(player, WorldTiers.Tier.BORDERLANDS);
		// (a newcomer can't be hurt for a moment)
		helper.runAfterDelay(80, () -> {
			player.setHealth(player.getMaxHealth());
			powers(SOLMERE + "SolmereThrows", "wind", level, warrior, player, true);
		});
		helper.runAfterDelay(120, () -> {
			final float left = player.getHealth() / player.getMaxHealth();
			check(helper, left < 0.5F, "a warrior's javelin left %s of %s", player.getHealth(), player.getMaxHealth());
			check(helper, player.isAlive() && left > 0.0F, "it should nearly kill, not kill");
			warrior.discard();
			level.getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** Powers' knocks hardly ever floor one plated to the shoulder ({@code fight.Footing}), cracked or not, and a raised guard takes most of a blast. */
	@GameTest
	public void platesToTheShoulderKeepTheirFeet(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final Method share = Class.forName("com.jaymospowers.fight.Footing").getMethod("share", net.minecraft.world.entity.player.Player.class);
		player.removeAttached(Gravitas.GRAVITAS);
		final float anyone = (float) share.invoke(null, player);
		player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(0, Gravitas.SHOULDER));
		final float plated = (float) share.invoke(null, player);
		check(helper, anyone >= 0.5F && plated > 0.0F && plated <= anyone * 0.051F, "falls left: %s, and %s with plates", anyone, plated);
		player.setAttached(Gravitas.BROKEN, new Gravitas.Broken(2, Gravitas.day(player)));
		Gravitas.mend(player);
		check(helper, (float) share.invoke(null, player) == plated, "cracked plates don't take their footing");
		// (the same knock as from Kitchen: it asks Powers)
		final Method floors = Class.forName("com.jaymoskitchen.ragdoll.LivingRagdolls").getMethod("floors", net.minecraft.world.entity.player.Player.class, float.class);
		int fell = 0;
		for (int i = 0; i < 2000; i++) {
			fell += (boolean) floors.invoke(null, player, 1.0F) ? 1 : 0;
		}
		check(helper, fell < 200, "Kitchen floored them %s times of 2000", fell);
		player.discard();
		helper.succeed();
	}

	/** Every one of them has golden arms, and a hard enough blow knocks a step's plates off till the next day. */
	@GameTest(maxTicks = 600)
	public void theirArmsAreGoldAndCrack(final GameTestHelper helper) {
		floor(helper);
		for (int s = ORDINARY; s <= CHILD; s++) {
			final PathfinderMob mob = make(helper, new Vec3(2.5, 1.0, 2.5), s);
			final int reach = Gravitas.reach(mob);
			check(helper, reach >= (s == RULER ? Gravitas.SHOULDER : s == WARRIOR ? 2 : 0), "standing %s has arms of %s", s, reach);
			check(helper, (mob.getAttachedOrElse(Gravitas.STATE, 0) & Gravitas.UP) == 0, "standing %s's arms show with nobody to fight", s);
			mob.discard();
		}
		final PathfinderMob gold = make(helper, new Vec3(2.5, 1.0, 2.5), ORDINARY), other = make(helper, new Vec3(5.5, 1.0, 2.5), ORDINARY);
		gold.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(Gravitas.Shape.BANDS.ordinal(), 3));
		other.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(Gravitas.Shape.LONG.ordinal(), 4));
		final var blow = helper.getLevel().damageSources().mobAttack(other);
		final float less = Gravitas.dealt(gold, blow, 100.0F), want = 100.0F * (1.0F + Valor.ARMAMENT[4] + Gravitas.LONG) * (1.0F - Valor.REINFORCE[3] - Gravitas.BANDS);
		check(helper, Math.abs(less - want) < 0.01F, "a blow of 100 came to %s, not %s", less, want);
		check(helper, (gold.getAttachedOrElse(Gravitas.STATE, 0) & Gravitas.UP) != 0 && (other.getAttachedOrElse(Gravitas.STATE, 0) & Gravitas.UP) != 0, "their arms don't show in a fight");
		gold.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 4.0F);
		check(helper, Gravitas.left(gold) == 3, "a light blow cracked them");
		gold.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 90.0F);
		check(helper, Gravitas.left(gold) == 2 && Gravitas.reach(gold) == 3, "after a great blow %s of %s is left", Gravitas.left(gold), Gravitas.reach(gold));
		// (one with cracked arms holds them out to complain of it now and then, with a visitor near: SolmereArms. Waited out)
		final long fought = helper.getTick();
		helper.succeedWhen(() -> {
			check(helper, helper.getTick() >= fought + Gravitas.OVER + 20, "the fight isn't over yet");
			check(helper, Gravitas.left(gold) == 2 && (gold.getAttachedOrElse(Gravitas.STATE, 0) & Gravitas.UP) == 0, "%s left once the fight is over, state %s",
				Gravitas.left(gold), gold.getAttachedOrElse(Gravitas.STATE, 0));
			gold.setAttached(Gravitas.BROKEN, new Gravitas.Broken(1, Gravitas.day(gold) - 1L));
			Gravitas.mend(gold);
			check(helper, Gravitas.left(gold) == 3, "%s left the next day", Gravitas.left(gold));
			gold.discard();
			other.discard();
		});
	}

	/** A player's golden arms: they wake at the hands, grow by fair fights, slip a step after a fall, and All of It is all of it, then nothing. */
	@GameTest(maxTicks = 300)
	public void aPlayersArmsWakeGrowAndSlip(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final long now = helper.getLevel().getGameTime();
		check(helper, Gravitas.reach(player) == -1 && Gravitas.left(player) == -1, "a stranger has arms of %s", Gravitas.reach(player));
		GravitasPlayers.wake(player);
		check(helper, Gravitas.reach(player) == 0, "woken at %s", Gravitas.reach(player));
		final PathfinderMob warrior = make(helper, new Vec3(5.5, 1.0, 2.5), WARRIOR);
		check(helper, GravitasPlayers.worth(warrior, player) == 5, "a warrior counts as %s", GravitasPlayers.worth(warrior, player));
		GravitasPlayers.won(player, warrior);
		check(helper, Gravitas.reach(player) == 0, "one win took them to %s", Gravitas.reach(player));
		GravitasPlayers.won(player, warrior);
		check(helper, Gravitas.reach(player) == 1, "ten fair fights' worth took them to %s", Gravitas.reach(player));
		check(helper, GravitasPlayers.back(GravitasPlayers.Growth.NONE, now) == 0, "set back for nothing");
		check(helper, GravitasPlayers.back(new GravitasPlayers.Growth(0, GravitasPlayers.AWAY + GravitasPlayers.AWAY_STEP, now + 1L), now) == 3, "thirty days away and a fall are %s",
			GravitasPlayers.back(new GravitasPlayers.Growth(0, GravitasPlayers.AWAY + GravitasPlayers.AWAY_STEP, now + 1L), now));
		Gravitas.back(player, 1);
		check(helper, Gravitas.steady(player) == 0 && Gravitas.reach(player) == 1, "set back to %s of %s", Gravitas.steady(player), Gravitas.reach(player));
		Gravitas.back(player, 3);
		check(helper, Gravitas.left(player) == 0, "set back below the hands: %s", Gravitas.left(player));
		GravitasPlayers.all(player);
		check(helper, Gravitas.left(player) == Gravitas.SHOULDER, "all of it is %s", Gravitas.left(player));
		helper.runAfterDelay(GravitasPlayers.ALL + 10, () -> {
			check(helper, Gravitas.left(player) == -1 && GravitasPlayers.wait(player) > 0, "after all of it %s is left, %s to wait", Gravitas.left(player), GravitasPlayers.wait(player));
			warrior.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** Turned by what killed them, one born Solmeri is a Hollow with their gold, their moves and their flight; anyone else gets none of it, nor does a new life. */
	@GameTest
	public void theTurnedKeepTheirGold(final GameTestHelper helper) {
		floor(helper);
		final Hollows.Turn zombie = new Hollows.Turn(HeritageVariants.Variant.ZOMBIE, 1.0F, "zombie");
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		Heritage.set(player, Heritage.Kind.SOLMERI, true);
		HeritageVariants.set(player, HeritageVariants.Variant.STAYEDBLOOD);
		check(helper, moves(player) && SolmeriFlight.learns(player), "one born to the blood has no moves");
		Hollows.turn(player, zombie);
		check(helper, Heritage.of(player) == Heritage.Kind.HOLLOW && HeritageVariants.of(player) == HeritageVariants.Variant.ZOMBIE, "turned into %s", Heritage.of(player));
		check(helper, moves(player) && SolmeriFlight.learns(player) && Gravitas.reach(player) >= 0, "the turn took their gold");
		check(helper, GravitasPlayers.stayed(player) && Valor.unbound(player), "the turn changed what blood it is");
		// (turned before the blood was kept: what only the born ever learn tells it)
		player.removeAttached(Heritage.GOLDEN_BEFORE);
		check(helper, !moves(player), "moves with nothing to show for them");
		player.setAttached(SolmeriFlight.WINGS, 1);
		Heritage.recallGold(player);
		check(helper, moves(player), "one turned long ago didn't get them back");
		Heritage.set(player, Heritage.Kind.SYLVAN, true);
		check(helper, !moves(player), "a Sylvan has them");
		Hollows.turn(player, zombie);
		Heritage.recallGold(player);
		check(helper, !moves(player), "a Sylvan turned has them");
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** The piece of the ground they tear up, one block or eight, lies on both palms until it's thrown. */
	@GameTest(maxTicks = 60)
	public void aSmallBoulderLiesOnThePalms(final GameTestHelper helper) {
		boulder(helper, false);
	}

	@GameTest(maxTicks = 60)
	public void aBigBoulderLiesOnThePalms(final GameTestHelper helper) {
		boulder(helper, true);
	}

	private static void boulder(final GameTestHelper helper, final boolean practised) {
		floor(helper);
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 1, z), Blocks.DIRT);
				helper.setBlock(new BlockPos(x, 2, z), Blocks.DIRT);
			}
		}
		final String gravitas = "com.jaymospowers.mortal.gravitas.", cluster = "com.jaymospowers.core.BlockCluster";
		final ServerPlayer player = visitor(helper, new Vec3(4.5, 3.0, 4.5));
		Heritage.set(player, Heritage.Kind.SOLMERI, true);
		if (practised) {
			powers(gravitas + "GravitasKit", "unlockAll", player);
		}
		player.setXRot(60.0F);
		// (the crosshair on the dirt in front of their feet: a tear takes what the crosshair is on)
		final BlockPos ground = helper.absolutePos(new BlockPos(4, 2, 5));
		final net.minecraft.world.phys.BlockHitResult aim = new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(ground).add(0.0, 0.5, 0.0),
			net.minecraft.core.Direction.UP, ground, false);
		check(helper, Boolean.TRUE.equals(powers(gravitas + "Boulders", "tear", player, 1.0F, aim)), "no piece of the ground came up");
		final Entity chunk = (Entity)powers(gravitas + "Boulders", "chunk", player);
		check(helper, chunk != null && chunk.hasAttached(aloft(cluster)), "nobody is told whose hands it's in");
		final List<?> pieces = pieces(chunk);
		check(helper, practised ? pieces.size() > 1 : pieces.size() == 1, "%s blocks came", pieces.size());
		helper.runAfterDelay(15, () -> {
			// (its underside where it's drawn, over the feet: the palms of a body with its arms up are at 1.93)
			final double under = chunk.getY() + 0.7 - ((AABB)powers(cluster, "bounds", pieces)).getYsize() * 0.5 - player.getY();
			check(helper, under > 1.85 && under < 2.0, "its underside is %s over the feet", under);
			check(helper, chunk.position().subtract(player.position()).horizontalDistance() < 0.3, "it isn't over the hands");
			check(helper, Boolean.TRUE.equals(powers(gravitas + "Boulders", "hurl", player, 1.0F)), "it can't be thrown");
			check(helper, !chunk.hasAttached(aloft(cluster)), "thrown, it's still in the hands");
			chunk.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	private static List<?> pieces(final Entity chunk) {
		try {
			return (List<?>)chunk.getClass().getMethod("pieces").invoke(chunk);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static AttachmentType<?> aloft(final String cluster) {
		try {
			return (AttachmentType<?>)Class.forName(cluster).getField("ALOFT").get(null);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	/** Whether Powers gives {@code player} the golden arms' moves. */
	private static boolean moves(final ServerPlayer player) {
		return Boolean.TRUE.equals(powers("com.jaymospowers.mortal.gravitas.GravitasKit", "has", player));
	}

	/** The whole gold, as Powers calls on it: over the whole body, spent at once by the last blow, bare arms after, and not again for a minute. */
	@GameTest
	public void theWholeGoldIsSpent(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		check(helper, !GravitasPlayers.whole(player, 300), "a stranger has it");
		GravitasPlayers.wake(player);
		check(helper, GravitasPlayers.whole(player, 300) && Gravitas.golden(player) && Gravitas.left(player) == Gravitas.SHOULDER, "it doesn't cover them");
		check(helper, GravitasPlayers.wholeLeft(player) == 300 && !GravitasPlayers.whole(player, 300), "%s left, and it could begin again", GravitasPlayers.wholeLeft(player));
		GravitasPlayers.wholeSpent(player);
		helper.runAfterDelay(3, () -> {
			check(helper, !Gravitas.golden(player) && Gravitas.left(player) == -1 && GravitasPlayers.wholeLeft(player) == 0, "spent, %s of it is left", Gravitas.left(player));
			check(helper, GravitasPlayers.wait(player) > GravitasPlayers.SPENT - 20 && GravitasPlayers.wait(player) <= GravitasPlayers.SPENT, "the next waits %s", GravitasPlayers.wait(player));
			final PathfinderMob ruler = make(helper, new Vec3(5.5, 1.0, 2.5), RULER);
			Gravitas.golden(ruler, 100);
			check(helper, Gravitas.golden(ruler), "the ruler's gold doesn't cover them");
			Gravitas.golden(ruler, 0);
			check(helper, !Gravitas.golden(ruler) && Gravitas.left(ruler) == -1, "the ruler's arms aren't bare after");
			Gravitas.golden(ruler, -1);
			check(helper, Gravitas.left(ruler) >= 0, "the ruler's arms stay bare");
			ruler.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** Their blood: whom you may court, whose children have golden hands, how far the gold climbs, and who minds seeing it. */
	@GameTest
	public void theirBloodIsCourtedAndPassedOn(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final PathfinderMob one = make(helper, new Vec3(3.5, 1.0, 2.5), ORDINARY), ruler = make(helper, new Vec3(5.5, 1.0, 2.5), RULER);
		check(helper, VillagerHeritage.of(one) == Heritage.Kind.SOLMERI, "one of the Solmeri is %s", VillagerHeritage.of(one));
		SolmeriKin.welcome(player, false);
		check(helper, !SolmeriKin.courts(player, one) && SolmeriKin.refuses(player, one), "a stranger may court them");
		check(helper, !ZFighterFolk.keeps(player, one, "flirt"), "a stranger may flirt");
		SolmeriKin.welcome(player, true);
		check(helper, SolmeriKin.courts(player, one) && !SolmeriKin.refuses(player, one) && ZFighterFolk.keeps(player, one, "flirt"), "one with leave to stay may not court them");
		check(helper, !SolmeriKin.courts(player, ruler) && SolmeriKin.refuses(player, ruler), "their ruler may be courted");
		check(helper, !SolmeriKin.canAsk(player, one), "asked where to live by someone they aren't married to");
		// (one Solmeri parent is enough, whatever blood the child takes)
		check(helper, SolmeriKin.golden(Heritage.Kind.SYLVAN, one, null) && SolmeriKin.golden(Heritage.Kind.SYLVAN, null, one) && !SolmeriKin.golden(Heritage.Kind.SYLVAN, player, null),
			"golden hands went to the wrong child");
		final VillagerEntityMCA other = helper.spawn(net.conczin.mca.registry.EntitiesMCA.MALE_VILLAGER, new BlockPos(6, 1, 6));
		VillagerHeritage.born(other, Heritage.Kind.SYLVAN, null);
		// (only the gold: some villagers hold any other blood against you, by their own temper)
		check(helper, SolmeriKin.minds(other, player) == 0, "a player with bare arms is minded");
		Gravitas.born(other);
		check(helper, Gravitas.reach(other) == 0, "born with arms of %s", Gravitas.reach(other));
		other.setAttached(SolmeriKin.RAISED, new SolmeriKin.Raised(100, 20));
		SolmeriKin.raise(other);
		check(helper, Gravitas.reach(other) == 0 && !other.hasAttached(SolmeriKin.RAISED), "raised on light ground, the gold climbed to %s", Gravitas.reach(other));
		other.removeAttached(Gravitas.GRAVITAS);
		Heritage.set(player, Heritage.Kind.SOLMERI);
		check(helper, Gravitas.reach(player) == 0, "born Solmeri with arms of %s", Gravitas.reach(player));
		final Vec3 by = helper.absoluteVec(new Vec3(4.5, 1.0, 6.5));
		player.snapTo(by.x, by.y, by.z, 0.0F, 0.0F);
		// (walkers made under a test's lid are put out on top of it, out of sight: OffRoofs)
		final Vec3 stands = helper.absoluteVec(new Vec3(6.5, 1.0, 6.5));
		other.snapTo(stands.x, stands.y, stands.z, 0.0F, 0.0F);
		SolmeriKin.seen(player);
		check(helper, SolmeriKin.minds(other, player) > 0, "the gold wasn't seen: from %s, in sight %s, arms of their own %s", helper.relativeVec(other.position()), other.hasLineOfSight(player),
			Gravitas.reach(other));
		check(helper, Prejudice.minds(other, player) > 0, "nobody minds the gold they saw");
		one.discard();
		ruler.discard();
		other.discard();
		level.getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** A Solmeri's bare hand hits as hard as a stone sword from the first level, and only a bare hand of that blood does. */
	@GameTest
	public void theirFistsHitLikeAStoneSword(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final var blow = net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE;
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		Heritage.set(player, Heritage.Kind.HEARTLANDER);
		final double bare = player.getAttributeValue(blow), sword = Heritage.stoneSword(player.getAttributeBaseValue(blow));
		check(helper, sword >= 4.0 && bare < sword, "a stone sword hits for %s, a Heartlander's fist for %s", sword, bare);
		Heritage.set(player, Heritage.Kind.SOLMERI);
		final double young = player.getAttributeValue(blow);
		check(helper, Heritage.greenLeft(player) > 0.9 && young >= sword - 1.0E-6 && young < sword * 1.1, "a new Solmeri's fist hits for %s, a stone sword for %s (weakness left %s)",
			young, sword, Heritage.greenLeft(player));
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
		player.doTick();
		check(helper, player.getAttributeValue(blow) < sword, "with a stick in hand it still hits for %s", player.getAttributeValue(blow));
		player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		player.doTick();
		check(helper, player.getAttributeValue(blow) >= sword - 1.0E-6, "the hand emptied, it hits for %s", player.getAttributeValue(blow));
		Heritage.set(player, Heritage.Kind.HEARTLANDER);
		check(helper, Math.abs(player.getAttributeValue(blow) - bare) < 1.0E-6, "another blood kept the fists: %s", player.getAttributeValue(blow));
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** Anyone may be born to them from their first life; only the throne wakes the blood for one's children. */
	@GameTest
	public void theirBloodIsOpenFromTheStart(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final Heritage.Kind solmeri = Heritage.Kind.SOLMERI;
		check(helper, Heritage.unlocked(player, solmeri) && RaisedPeoples.bornOpen(helper.getLevel().getServer(), player, solmeri), "a newcomer can't be born to them");
		check(helper, RoadLocks.OPEN.contains(LifeStory.Start.BLOODLINE) && BloodWakes.bloodlinePick(player, solmeri.ordinal()) == solmeri, "a newcomer can't wake among them");
		check(helper, BloodWakes.bloodlinePick(player, Heritage.Kind.ENDBORN.ordinal()) == null, "a newcomer may be Endborn");
		Heritage.unlockQuietly(player, solmeri);
		check(helper, !Heritage.woken(player, solmeri) && !BloodWakes.anyBloodline(player), "a newcomer has woken the blood");
		Heritage.set(player, Heritage.Kind.HEARTLANDER);
		for (int i = 0; i < 50; i++) {
			check(helper, VillagerHeritage.passed(player, helper.getLevel().getRandom()) == Heritage.Kind.HEARTLANDER, "one who never won the throne passes their blood on");
		}
		Heritage.set(player, solmeri);
		check(helper, !Heritage.woken(player, solmeri), "born to it is woken");
		GravitasPlayers.wake(player);
		check(helper, Heritage.woken(player, solmeri) && BloodWakes.anyBloodline(player), "the throne woke nothing");
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** The three kinds of them: where each one's gold starts and stops, and what the paths are worth. */
	@GameTest
	public void theThreeKindsAndTheirPaths(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final PathfinderMob warrior = make(helper, new Vec3(5.5, 1.0, 2.5), WARRIOR);
		check(helper, HeritageVariants.of(warrior) == null, "one of the homeland is %s", HeritageVariants.of(warrior));
		Heritage.set(player, Heritage.Kind.SOLMERI);
		check(helper, Gravitas.reach(player) == 0 && !SolmeriKin.ringward(player), "city-born with arms of %s", Gravitas.reach(player));
		HeritageVariants.set(player, HeritageVariants.Variant.ISLANDBORN);
		check(helper, Gravitas.reach(player) == 1 && SolmeriKin.ringward(player), "island-born with arms of %s", Gravitas.reach(player));
		HeritageVariants.set(player, HeritageVariants.Variant.ISLANDBORN);
		check(helper, Gravitas.reach(player) == 1, "island-born twice over: %s", Gravitas.reach(player));

		HeritageVariants.set(player, HeritageVariants.Variant.STAYEDBLOOD);
		player.setAttached(GravitasPlayers.GROWTH, new GravitasPlayers.Growth(GravitasPlayers.STEPS[4], 0L, 0L));
		GravitasPlayers.won(player, warrior);
		check(helper, Gravitas.reach(player) == GravitasPlayers.FOREARM, "the blood that stayed reached %s", Gravitas.reach(player));

		// (measuring arms: a little, once a day)
		HeritageVariants.set(player, null);
		player.setAttached(GravitasPlayers.GROWTH, new GravitasPlayers.Growth(0, 0L, 0L));
		GravitasPlayers.measured(player);
		GravitasPlayers.measured(player);
		check(helper, player.getAttached(GravitasPlayers.GROWTH).points() == GravitasPlayers.MEASURE, "measuring arms twice in a day came to %s", player.getAttached(GravitasPlayers.GROWTH).points());

		// (the ring's keeper takes less from a beast, and by water less again; the neighbouring tests may have water)
		final var wolf = helper.spawnWithNoFreeWill(EntityTypes.WOLF, new BlockPos(6, 1, 6));
		final var bite = helper.getLevel().damageSources().mobAttack(wolf);
		check(helper, HeritagePaths.ringKeeps(player, bite) == 1.0F, "the ring keeps one who never kept it");
		HeritagePaths.deed(player, HeritagePaths.Path.SM_RING, HeritagePaths.Path.SM_RING.open);
		check(helper, HeritagePaths.walked(player) == HeritagePaths.Path.SM_RING && HeritagePaths.ringKeeps(player, bite) == 1.0F, "walking %s, and its first step woke with no great foe fallen",
			HeritagePaths.walked(player));
		// (as every path's: each step wants its great foe too)
		Knowledge.set(player, 1);
		check(helper, HeritagePaths.step(player, HeritagePaths.Path.SM_RING) == 1, "the Keeper of the Ring is at step %s", HeritagePaths.step(player, HeritagePaths.Path.SM_RING));
		final float kept = HeritagePaths.ringKeeps(player, bite);
		check(helper, kept <= 1.0F - HeritagePaths.RING_KEEPS + 0.001F && kept >= 1.0F - 2 * HeritagePaths.RING_KEEPS - 0.001F, "a wolf's bite comes to %s", kept);
		wolf.discard();
		warrior.discard();
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** {@code /unlockall}: all the gold they may ever have and free flight, for each kind who has it, and {@code /unlockall undo} puts it back. */
	@GameTest
	public void unlockAllGivesTheirGoldAndFlight(final GameTestHelper helper) {
		floor(helper);
		final String unlocks = "com.jaymospowers.core.TestUnlocks";
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final long now = helper.getLevel().getGameTime();

		// (someone else who won it flies by the gold)
		GravitasPlayers.wake(player);
		check(helper, SolmeriFlight.limit(player, Gravitas.steady(player)) > 0.0F, "golden hands already fly for good");
		powers(unlocks, "unlock", player);
		check(helper, Gravitas.reach(player) == Gravitas.SHOULDER && SolmeriFlight.limit(player, Gravitas.steady(player)) == 0.0F, "one who won it has arms of %s", Gravitas.reach(player));
		check(helper, !player.hasAttached(SolmeriFlight.WINGS), "one not of the blood learned to fly by flying");
		check(helper, (boolean)powers(unlocks, "undo", player), "nothing to undo");
		check(helper, Gravitas.reach(player) == 0, "undone, one who won it has arms of %s", Gravitas.reach(player));

		// (born to it, a little practised, set back for a day, never home)
		Heritage.set(player, Heritage.Kind.SOLMERI);
		final GravitasPlayers.Growth grown = new GravitasPlayers.Growth(500, 0L, now + 1000L);
		player.setAttached(GravitasPlayers.GROWTH, grown);
		player.setAttached(SolmeriFlight.WINGS, 500);
		check(helper, SolmeriFlight.limit(player, 0) > 0.0F && SolmeriFlight.most(player) < 1.0F, "a beginner flies like a master");
		powers(unlocks, "unlock", player);
		check(helper, SolmeriFlight.wings(player) == 1.0F && SolmeriFlight.limit(player, 0) == 0.0F && SolmeriFlight.most(player) == 1.0F, "unlocked, their wings are %s", SolmeriFlight.wings(player));
		check(helper, Gravitas.steady(player) == Gravitas.SHOULDER && GravitasPlayers.back(player.getAttached(GravitasPlayers.GROWTH), now) == 0, "unlocked, their arms are %s of %s",
			Gravitas.steady(player), Gravitas.reach(player));
		check(helper, GravitasPlayers.unhomed(player), "their homecoming was taken from them");
		check(helper, (boolean)powers(unlocks, "undo", player), "nothing to undo the second time");
		check(helper, player.getAttachedOrElse(SolmeriFlight.WINGS, 0) == 500 && Gravitas.reach(player) == 0 && grown.equals(player.getAttached(GravitasPlayers.GROWTH)),
			"undone, their wings are %s, arms %s, growth %s", player.getAttached(SolmeriFlight.WINGS), Gravitas.reach(player), player.getAttached(GravitasPlayers.GROWTH));

		// (the blood that stayed: no further than the forearm, and the sky all the same)
		HeritageVariants.set(player, HeritageVariants.Variant.STAYEDBLOOD);
		powers(unlocks, "unlock", player);
		check(helper, Gravitas.reach(player) == GravitasPlayers.FOREARM && SolmeriFlight.wings(player) == 1.0F, "the blood that stayed has arms of %s, wings %s", Gravitas.reach(player),
			SolmeriFlight.wings(player));
		powers(unlocks, "undo", player);

		// (what the scourge burnt out stays gone)
		player.setAttached(Scourge.BURNT, true);
		GravitasPlayers.strip(player);
		powers(unlocks, "unlock", player);
		check(helper, Gravitas.reach(player) == -1, "the scourge's burnt gold came back: %s", Gravitas.reach(player));
		powers(unlocks, "undo", player);
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** The launch: only for one with the gold, who stands on the ground and isn't flying already; it tears the ground up, and they fly once they say so. */
	@GameTest
	public void theChargeJumpLaunchesOnlyWhoCanFly(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		player.setOnGround(true);
		check(helper, !GravitasPlayers.mayTakeOff(player) && !SolmeriFlight.launch(player, 1.0F), "a stranger took off");
		Heritage.set(player, Heritage.Kind.SOLMERI);
		player.setOnGround(false);
		check(helper, !SolmeriFlight.launch(player, 1.0F), "took off from the air");
		player.setOnGround(true);
		player.setAttached(Scourge.FAILS, helper.getLevel().getGameTime() + 100L);
		check(helper, !SolmeriFlight.launch(player, 1.0F), "took off with the gold failing");
		helper.assertBlockPresent(Blocks.STONE, new BlockPos(3, 0, 2));
		player.removeAttached(Scourge.FAILS);
		check(helper, GravitasPlayers.mayTakeOff(player) && !player.isShiftKeyDown() && SolmeriFlight.launch(player, 0.34F), "a new Solmeri can't take off");
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(3, 0, 2));
		check(helper, !GravitasPlayers.flying(player), "they fly without saying so");
		player.setOnGround(false);
		GravitasPlayers.toggle(player);
		check(helper, GravitasPlayers.flying(player), "launched, they can't fly");
		player.setOnGround(true);
		check(helper, !SolmeriFlight.launch(player, 1.0F), "took off twice");
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** The ways down: a flare and a sink that end gently, and a hard landing that throws whoever is near and leaves them standing. */
	@GameTest
	public void theyLandOnTheirFeet(final GameTestHelper helper) {
		floor(helper);
		for (final boolean flares : new boolean[] {true, false}) {
			double left = SolmeriFlight.FLARE_FROM, last = 0.0;
			int ticks = 0;
			while (left > 0.0 && ticks < 100) {
				last = Math.min(left, flares ? SolmeriFlight.flare(left) : SolmeriFlight.sink(left));
				left -= last;
				ticks++;
			}
			check(helper, left <= 0.0 && ticks < 40 && last <= 0.25, "%s takes %s ticks, and ends at %s", flares ? "a flare" : "a sink", ticks, last);
		}
		check(helper, SolmeriFlight.sink(100.0) > 1.0, "high up they sink at %s", SolmeriFlight.sink(100.0));
		check(helper, SolmeriFlight.diving(1.0F, new Vec3(0.0, -1.0, 0.0)) && !SolmeriFlight.diving(1.0F, new Vec3(1.0, 0.0, 0.0)) && !SolmeriFlight.diving(0.1F, new Vec3(0.0, -1.0, 0.0)),
			"only a fast dive is one");
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		Heritage.set(player, Heritage.Kind.SOLMERI);
		check(helper, SolmeriFlight.ground(player, 8.0) < 0.1, "the ground is %s off", SolmeriFlight.ground(player, 8.0));
		final Zombie near = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(4, 1, 2));
		// (whoever has just come into the world isn't found yet; and a newcomer is taken to where the world begins meanwhile)
		helper.runAfterDelay(5, () -> {
			final Vec3 back = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
			player.snapTo(back.x, back.y, back.z, 0.0F, 0.0F);
			// (nor does a zombie stay where it's put beside one: found on the lid of the test's box)
			near.snapTo(back.x + 2.0, back.y, back.z, 0.0F, 0.0F);
			near.setDeltaMovement(Vec3.ZERO);
			player.setOnGround(false);
			GravitasPlayers.toggle(player);
			player.setOnGround(true);
			check(helper, !SolmeriFlight.slam(player, 1.5F), "it landed hard unasked");
			player.setAttached(SolmeriFlight.STATE, 120 | SolmeriFlight.HERO);
			check(helper, SolmeriFlight.hero(player) && !SolmeriFlight.ghosts(player, 1.0F), "coming down hard they'd still go through the ground");
			check(helper, SolmeriFlight.slam(player, 1.5F), "it didn't land");
			check(helper, !GravitasPlayers.flying(player) && player.getAttachedOrElse(SolmeriFlight.STATE, 0) == 0, "down, and still flying");
			check(helper, near.getHealth() < near.getMaxHealth() && near.getDeltaMovement().x > 0.1 && near.getDeltaMovement().y > 0.1, "whoever is near isn't thrown: %s, %s, at %s, they at %s", near.getHealth(),
				near.getDeltaMovement(), helper.relativeVec(near.position()), helper.relativeVec(player.position()));
			near.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** Double-tapped Jump takes one with the gold up from the water, a dive back in ends the flight, and out at sea the next may still begin. */
	@GameTest(maxTicks = 100)
	public void theyTakeOffFromTheWater(final GameTestHelper helper) {
		floor(helper);
		final Vec3 under = new Vec3(4.5, 1.0, 4.5), over = new Vec3(4.5, 5.5, 4.5);
		tank(helper, Blocks.GLASS, Blocks.WATER);
		final ServerPlayer player = visitor(helper, under);
		Heritage.set(player, Heritage.Kind.SOLMERI);
		wet(helper, player, under, 1);
		check(helper, player.isInWater() && !GravitasPlayers.flying(player), "in the water, on nothing");
		GravitasPlayers.toggle(player);
		check(helper, GravitasPlayers.flying(player), "they can't take off under water");
		helper.runAfterDelay(4L, () -> {
			check(helper, GravitasPlayers.flying(player), "the water ended a flight begun in it");
			wet(helper, player, over, WaterTakeOff.DRY_TICKS + 1);
		});
		helper.runAfterDelay(8L, () -> {
			check(helper, GravitasPlayers.flying(player) && !player.isInWater(), "out of the water they stopped flying");
			wet(helper, player, under, 1);
		});
		helper.runAfterDelay(12L, () -> {
			check(helper, player.isInWater() && !GravitasPlayers.flying(player), "a dive didn't end the flight");
			GravitasPlayers.toggle(player);
			check(helper, GravitasPlayers.flying(player), "come down on the water, they can't take off again");
			tank(helper, Blocks.AIR, Blocks.AIR);
			helper.getLevel().getServer().getPlayerList().remove(player);
			helper.succeed();
		});
	}

	/** A glass tank, three blocks deep in {@code fill}, or gone. */
	private static void tank(final GameTestHelper helper, final Block wall, final Block fill) {
		for (int x = 3; x <= 5; x++) {
			for (int z = 3; z <= 5; z++) {
				for (int y = 1; y <= 3; y++) {
					helper.setBlock(new BlockPos(x, y, z), x == 4 && z == 4 ? fill : wall);
				}
			}
		}
	}

	/** {@code player} is at {@code at}, {@code ticks} later, and knows whether that's in the water. */
	private static void wet(final GameTestHelper helper, final ServerPlayer player, final Vec3 at, final int ticks) {
		final Vec3 to = helper.absoluteVec(at);
		player.setPos(to.x, to.y, to.z);
		player.setOnGround(false);
		player.tickCount += ticks;
		player.baseTick();
	}

	/** One who comes to test a player's arms: turned away it is talked about, beaten it is worth a win, and losing costs a step for a day. */
	@GameTest
	public void oneComesToTestYourArms(final GameTestHelper helper) {
		floor(helper);
		final String testers = SOLMERE + "SolmereTesters", duels = SOLMERE + "SolmereDuel";
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		GravitasPlayers.wake(player);
		check(helper, (boolean)powers(testers, "come", player), "nobody came");
		check(helper, !(boolean)powers(testers, "come", player), "two came at once");
		PathfinderMob one = (PathfinderMob)powers(testers, "here", player);
		check(helper, one != null && one.getMaxHealth() == 400.0F, "the one who came is no warrior");
		check(helper, !(boolean)powers(testers, "refused", player), "talked about before anyone was turned away");
		powers(testers, "refuse", player, one);
		check(helper, (boolean)powers(testers, "refused", player) && powers(testers, "here", player) == null, "turned away, and nothing came of it");
		one.discard();

		for (final boolean won : new boolean[] {true, false}) {
			player.setAttached(GravitasPlayers.GROWTH, new GravitasPlayers.Growth(0, 0L, 0L));
			check(helper, (boolean)powers(testers, "come", player), "nobody came again");
			one = (PathfinderMob)powers(testers, "here", player);
			powers(testers, "accept", player, one);
			check(helper, (boolean)powers(duels, "dueling", one), "taken up on it, they don't fight");
			final Object duel = ((Map<?, ?>)field(duels, "DUELS")).get(player.getUUID());
			if (won) {
				powers(duels, "won", player, duel);
			} else {
				powers(duels, "lost", player, duel, "duel.lost");
			}
			final GravitasPlayers.Growth after = player.getAttached(GravitasPlayers.GROWTH);
			check(helper, won ? after.points() == 5 * GravitasPlayers.FAIR && after.setback() == 0L : after.points() == 0 && after.setback() > helper.getLevel().getGameTime(),
				"won %s, and it came to %s", won, after);
			check(helper, !(boolean)powers(duels, "dueling", one) && powers(testers, "here", player) == null, "it is over, and they stay");
			check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "welcome", player), "a test won leave to stay");
			one.discard();
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** The scouts: two warriors, one on a knee, whom nothing hurts; they speak once you are up, and a no is worth something to eat. */
	@GameTest(maxTicks = 300)
	public void scoutsComeForOneOfTheBlood(final GameTestHelper helper) {
		floor(helper);
		final String scouts = SOLMERE + "SolmereScouts";
		final ServerPlayer player = visitor(helper, new Vec3(3.5, 1.0, 3.5));
		check(helper, powers(scouts, "wake", player, null) == null, "they came for someone who isn't left for dead");
		check(helper, (boolean)powers(scouts, "come", player), "nobody came");
		check(helper, !(boolean)powers(scouts, "come", player), "they came twice");
		final List<?> two = (List<?>)powers(scouts, "here", player);
		check(helper, two.size() == 2, "%s came", two.size());
		for (final Object o : two) {
			final PathfinderMob mob = (PathfinderMob)o;
			mob.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 40.0F);
			check(helper, mob.getHealth() == 400.0F, "a scout with %s health", mob.getHealth());
		}
		check(helper, ((PathfinderMob)two.get(0)).isShiftKeyDown() && !((PathfinderMob)two.get(1)).isShiftKeyDown(), "one kneels, and only one");
		final boolean[] said = {false};
		helper.succeedWhen(() -> {
			if (!said[0]) {
				check(helper, "ASKS".equals(powers(scouts, "phase", player)), "they haven't asked");
				check(helper, ((List<?>)powers(scouts, "answered", player, false)).size() == 2, "nothing was left to eat");
				check(helper, player.getInventory().contains(s -> s.is(Items.BREAD)), "no bread in the pack");
				said[0] = true;
			}
			check(helper, "".equals(powers(scouts, "phase", player)), "they are still here");
			check(helper, !(boolean)powers(scouts, "passenger", player), "carried off after a no");
			two.forEach(o -> ((PathfinderMob)o).discard());
			helper.getLevel().getServer().getPlayerList().remove(player);
		});
	}

	/** Each kind of the blood has its own scene, and both answers in it are heard. */
	@GameTest
	public void theScoutsHaveSomethingToSayToEachKind(final GameTestHelper helper) {
		for (final String kind : List.of(SolmeriScouts.CITY, SolmeriScouts.ISLES, SolmeriScouts.STAYED)) {
			check(helper, StoryScenes.exists("solmeri_scouts_" + kind), "no scene for %s", kind);
		}
		helper.succeed();
	}

	/** The lift stands still first and then only climbs; the way down never touches a roof and ends where they stand. */
	@GameTest
	public void theScoutsFlyClearOfTheRoofs(final GameTestHelper helper) {
		final String flight = SOLMERE + "ScoutFlight";
		final Vec3 ground = new Vec3(10.5, 70.0, -4.5);
		final List<?> up = (List<?>)powers(flight, "lift", ground, new Vec3(1.0, 0.0, 0.0), 230.0);
		check(helper, ((Vec3)powers(flight, "at", up, 0.1)).distanceTo(ground) < 0.05 && ((Vec3)powers(flight, "at", up, 1.0)).y > 299.0, "the lift goes wrong");
		final Vec3 to = new Vec3(0.5, 66.0, 0.5);
		try {
			final Class<?> roofs = Class.forName(flight + "$Roofs");
			final Object city = java.lang.reflect.Proxy.newProxyInstance(roofs.getClassLoader(), new Class<?>[] {roofs},
				(proxy, method, args) -> Math.hypot((double)args[0], (double)args[1]) < 12.0 ? 66.0 : (double)args[1] < -200.0 ? 63.0 : 100.0);
			final List<?> down = (List<?>)powers(flight, "descent", new Vec3(40.5, 232.0, -499.5), to, city, 13.0);
			for (int i = 0; i <= 200; i++) {
				final Vec3 at = (Vec3)powers(flight, "at", down, i / 200.0);
				final double off = Math.hypot(at.x, at.z);
				check(helper, at.y > (off < 12.0 ? 65.9 : at.z < -200.0 ? 63.0 : 100.0), "at %s they are in a roof", at);
			}
			check(helper, ((Vec3)powers(flight, "at", down, 1.0)).distanceTo(to) < 0.01, "they don't come down where they should");
		} catch (final ClassNotFoundException e) {
			throw new IllegalStateException(e);
		}
		helper.succeed();
	}

	/** The island-born wake on dry ground past the ring of sea. */
	@GameTest(maxTicks = 400)
	public void theIslandBornWakeOnTheIslands(final GameTestHelper helper) {
		final ServerLevel solmere = helper.getLevel().getServer().getLevel(SolmereShips.SOLMERE);
		final BlockPos feet = (BlockPos)powers(SOLMERE + "Solmere", "isle", solmere);
		check(helper, feet != null, "nowhere to stand on the wild islands");
		check(helper, !(boolean)powers(SOLMERE + "Solmere", "inHomeland", feet.getX(), feet.getZ()), "%s is in the homeland", feet);
		check(helper, solmere.getFluidState(feet).isEmpty() && solmere.getFluidState(feet.below()).isEmpty() && !solmere.getBlockState(feet.below()).isAir(), "%s is no place to stand", feet);
		helper.succeed();
	}

	@GameTest
	public void aChildIsOutOfHarmsWayAndGrowsUp(final GameTestHelper helper) {
		floor(helper);
		final PathfinderMob child = make(helper, new Vec3(2.5, 1.0, 2.5), CHILD);
		check(helper, child.isBaby(), "the child isn't a child");
		dressed(helper, child, "child_");
		final float was = child.getHealth();
		child.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 40.0F);
		check(helper, child.isAlive() && child.getHealth() == was, "a child was hurt: %s of %s", child.getHealth(), was);
		powers(SOLMERE + "Solmeri", "growUp", child);
		check(helper, !child.isBaby() && child.getMaxHealth() == 200.0F, "grown up: a baby %s, %s health", child.isBaby(), child.getMaxHealth());
		dressed(helper, child, "folk_");
		child.discard();
		helper.succeed();
	}

	@GameTest
	public void onlyTheirThrowsBreakWalls(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final PathfinderMob warrior = make(helper, new Vec3(1.5, 1.0, 1.5), WARRIOR);
		final Zombie body = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(3, 1, 3)), other = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(6, 1, 6));
		// (walkers made under a test's lid are put out on top of it: OffRoofs)
		final Vec3 stands = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		body.snapTo(stands.x, stands.y, stands.z, 0.0F, 0.0F);
		for (int x = 4; x <= 5; x++) {
			for (int y = 1; y <= 4; y++) {
				for (int z = 1; z <= 5; z++) {
					helper.setBlock(new BlockPos(x, y, z), y == 4 ? Blocks.OBSIDIAN : Blocks.STONE_BRICKS);
				}
			}
		}
		final Vec3 into = helper.absoluteVec(new Vec3(1.0, 0.0, 0.0)).subtract(helper.absoluteVec(Vec3.ZERO));
		final String breaker = "com.jaymospowers.power.zfighter.WallBreak";
		check(helper, (int)powers(breaker, "walls", other) == 0 && (int)powers(breaker, "walls", warrior) == 3, "how many walls each goes through");
		final var rules = level.getGameRules();
		final boolean griefing = rules.get(GameRules.MOB_GRIEFING);
		try {
			rules.set(GameRules.MOB_GRIEFING, false, level.getServer());
			check(helper, !(boolean)powers(breaker, "through", level, body, into, 3, warrior), "a wall broke with mobGriefing off");
			rules.set(GameRules.MOB_GRIEFING, true, level.getServer());
			check(helper, !(boolean)powers(breaker, "through", level, body, into, 0, other), "a zombie's throw broke a wall");
			helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(4, 1, 3));
			final boolean through = (boolean)powers(breaker, "through", level, body, into, 3, warrior);
			check(helper, through, "a warrior's throw didn't go through two blocks of stone: into %s from %s, %s and %s in the way", into,
				helper.relativeVec(body.position()), helper.getBlockState(new BlockPos(4, 1, 3)), helper.getBlockState(new BlockPos(5, 2, 3)));
		} finally {
			rules.set(GameRules.MOB_GRIEFING, griefing, level.getServer());
		}
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(4, 1, 3));
		helper.assertBlockPresent(Blocks.AIR, new BlockPos(5, 2, 3));
		helper.assertBlockPresent(Blocks.STONE_BRICKS, new BlockPos(4, 1, 1));
		helper.assertBlockPresent(Blocks.OBSIDIAN, new BlockPos(4, 4, 3));
		warrior.discard();
		body.discard();
		other.discard();
		helper.succeed();
	}

	@GameTest
	public void strikingOneCrossesThemAll(final GameTestHelper helper) {
		floor(helper);
		final PathfinderMob mob = make(helper, new Vec3(2.5, 1.0, 2.5), ORDINARY);
		final ServerPlayer player = visitor(helper, new Vec3(4.5, 1.0, 2.5));
		check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "crossed", player), "crossed from the start");
		mob.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 1.0F);
		check(helper, (boolean)powers(SOLMERE + "SolmereVisitors", "crossed", player), "struck one of them, and they let it go");
		powers(SOLMERE + "SolmereVisitors", "forgive", player);
		check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "crossed", player), "it isn't over when they are gone");
		mob.discard();
		player.discard();
		helper.succeed();
	}

	@GameTest(maxTicks = 400)
	public void aWarriorBeatenInADuelLetsYouStay(final GameTestHelper helper) {
		duel(helper, true);
	}

	@GameTest(maxTicks = 400)
	public void aHelperSpoilsADuel(final GameTestHelper helper) {
		duel(helper, false);
	}

	private static void duel(final GameTestHelper helper, final boolean fair) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final PathfinderMob warrior = make(helper, new Vec3(2.5, 1.0, 2.5), WARRIOR);
		final ServerPlayer player = visitor(helper, new Vec3(4.5, 1.0, 2.5));
		final Zombie helping = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, new BlockPos(6, 1, 6));
		check(helper, (boolean)powers(SOLMERE + "SolmereDuel", "mayAsk", player, warrior), "the warrior won't be asked");
		powers(SOLMERE + "SolmereDuel", "begin", player, warrior);
		// (their ground is right here, in the test; the player keeps by them)
		final Object duel = ((java.util.Map<?, ?>)field(SOLMERE + "SolmereDuel", "DUELS")).get(player.getUUID());
		try {
			final var ground = duel.getClass().getDeclaredField("ground");
			ground.setAccessible(true);
			ground.set(duel, warrior.blockPosition());
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		final boolean[] struckEarly = {false};
		helper.onEachTick(() -> {
			if (!player.isRemoved() && !warrior.isRemoved()) {
				player.setPos(warrior.getX() + 1.5, warrior.getY(), warrior.getZ());
				player.setHealth(player.getMaxHealth());
				if (!struckEarly[0]) {
					struckEarly[0] = true;
					final float was = warrior.getHealth();
					warrior.hurtServer(level, level.damageSources().playerAttack(player), 5.0F);
					check(helper, warrior.getHealth() == was, "a blow landed before the count");
				}
			}
		});
		final long[] ended = {0L};
		helper.succeedWhen(() -> {
			if (ended[0] == 0L) {
				check(helper, powers(SOLMERE + "SolmereDuel", "foe", level, warrior) == player, "the count isn't done: dueling %s, the warrior at %s, the player at %s",
					powers(SOLMERE + "SolmereDuel", "dueling", warrior), helper.relativeVec(warrior.position()), helper.relativeVec(player.position()));
				ended[0] = level.getGameTime();
				if (fair) {
					warrior.setHealth(warrior.getMaxHealth() * 0.1F);
				}
			}
			if (!fair && (boolean)powers(SOLMERE + "SolmereDuel", "dueling", warrior)) {
				// (again till one gets through: a warrior slips some blows)
				warrior.hurtServer(level, level.damageSources().mobAttack(helping), 1.0F);
			}
			check(helper, level.getGameTime() > ended[0] + 2L, "over yet?");
			check(helper, !(boolean)powers(SOLMERE + "SolmereDuel", "dueling", warrior), "it goes on");
			check(helper, (boolean)powers(SOLMERE + "SolmereVisitors", "welcome", player) == fair, "fair %s, and welcome is not", fair);
			check(helper, player.distanceTo(warrior) < 8.0F, "the player was taken away, %s off", player.distanceTo(warrior));
			check(helper, warrior.isAlive() && !(boolean)powers(SOLMERE + "SolmereDuel", "mayAsk", player, warrior), "they may ask again at once");
			warrior.discard();
			helping.discard();
			player.discard();
		});
	}

	@GameTest(maxTicks = 300)
	public void theHornCallsThreeWarriors(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(4.5, 1.0, 4.5));
		final Vec3 at = player.position();
		helper.onEachTick(() -> player.setPos(at.x, at.y, at.z));
		powers(SOLMERE + "SolmereThrone", "crown", player);
		check(helper, (boolean)powers(SOLMERE + "SolmereThrone", "holds", player), "the throne isn't theirs");
		powers(SOLMERE + "SolmereThrone", "horn", player);
		helper.succeedWhen(() -> {
			final List<?> called = List.copyOf((Collection<?>)powers(SOLMERE + "SolmereThrone", "called"));
			check(helper, called.size() == 3, "%s came", called.size());
			for (final Object o : called) {
				check(helper, o instanceof PathfinderMob mob && mob.getMaxHealth() == 400.0F, "one who came is no warrior");
			}
			powers(SOLMERE + "SolmereThrone", "horn", player);
			check(helper, ((Collection<?>)powers(SOLMERE + "SolmereThrone", "called")).isEmpty(), "the horn again, and they stay");
			called.forEach(o -> ((PathfinderMob)o).discard());
			final ServerLevel solmere = helper.getLevel().getServer().getLevel(SolmereShips.SOLMERE);
			final Object reign = field(SOLMERE + "SolmereThrone", "REIGN");
			solmere.removeAttached((net.fabricmc.fabric.api.attachment.v1.AttachmentType<?>)reign);
			player.discard();
		});
	}

	private static Object field(final String type, final String name) {
		try {
			final var f = Class.forName(type).getDeclaredField(name);
			f.setAccessible(true);
			return f.get(null);
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(type + "." + name, e);
		}
	}

	// ---- their ships ------------------------------------------------------------------------------------------------------

	@GameTest
	public void theShipsKeepTheirRounds(final GameTestHelper helper) {
		for (int k = 0; k < SolmereShips.KINDS.size(); k++) {
			final var points = SolmereShips.KINDS.get(k).route().points;
			check(helper, points.stream().filter(SolmereShips.Point::berth).count() == 4, "ship %s doesn't stop at four places", k);
			final java.util.Set<Integer> stops = new java.util.HashSet<>();
			SolmereShips.Due last = null;
			for (long t = 0; t < 72000L; t += 20) {
				final SolmereShips.Due due = SolmereShips.due(k, t);
				if (due.phase() == SolmereShips.TURN) {
					stops.add(due.point());
				}
				check(helper, last == null || due.at().distanceTo(last.at()) < 20.0, "ship %s jumps from %s to %s", k, last == null ? "" : last.at(), due.at());
				last = due;
			}
			check(helper, stops.size() == 4, "ship %s lay at %s berths in three days", k, stops.size());
		}
		helper.succeed();
	}

	@GameTest(maxTicks = 3000)
	public void theGreatShipSails(final GameTestHelper helper) {
		sails(helper, 0, 11000, 10);
	}

	@GameTest(maxTicks = 3000)
	public void theSwiftShipSails(final GameTestHelper helper) {
		sails(helper, 1, 1800, 5);
	}

	@GameTest(maxTicks = 3000)
	public void theLightShipSails(final GameTestHelper helper) {
		sails(helper, 2, 1400, 4);
	}

	/** How many of these tests need each chunk awake: they stand side by side, and the first one done mustn't put the others' ships to sleep. */
	private static final Map<GlobalPos, Integer> AWAKE = new HashMap<>();
	/** The chunks these tests woke. The rest were awake already, for the tests beside them, and stay so. */
	private static final java.util.Set<GlobalPos> WOKEN = new java.util.HashSet<>();

	/** The chunks within {@code reach} of {@code at} are kept awake, or no longer needed by this test. */
	static void awake(final ServerLevel level, final BlockPos at, final int reach, final boolean on) {
		for (int cx = (at.getX() >> 4) - reach; cx <= (at.getX() >> 4) + reach; cx++) {
			for (int cz = (at.getZ() >> 4) - reach; cz <= (at.getZ() >> 4) + reach; cz++) {
				final GlobalPos chunk = GlobalPos.of(level.dimension(), new BlockPos(cx, 0, cz));
				final int need = AWAKE.merge(chunk, on ? 1 : -1, Integer::sum);
				if (on && need == 1 && level.setChunkForced(cx, cz, true)) {
					WOKEN.add(chunk);
				} else if (!on && need == 0 && WOKEN.remove(chunk)) {
					level.setChunkForced(cx, cz, false);
				}
			}
		}
	}

	/** Put out off her berth on Solmere's sea, whole and manned: she lies in the water, comes in, lies along her berth, and her time up goes on. */
	private static void sails(final GameTestHelper helper, final int kind, final int blocks, final int crew) {
		final ServerLevel level = helper.getLevel().getServer().getLevel(SolmereShips.SOLMERE);
		final SolmereShips.Kind k = SolmereShips.KINDS.get(kind);
		final int stop = kind == 0 ? 0 : kind == 1 ? 12 : 8;
		final SolmereShips.Point berth = k.route().at(stop);
		final double way = Math.toRadians(berth.yaw());
		// (off her berth the way she'll lie, so there's as much water there as she needs)
		final BlockPos to = new BlockPos(berth.x(), (int)k.keel(), berth.z()), at = to.offset((int)(Math.sin(way) * 50.0), 0, (int)(-Math.cos(way) * 50.0));
		awake(level, at, 5, true);
		awake(level, to, 5, true);
		// (someone near enough to see her: a ship with nobody about is put away)
		final ServerPlayer watching = visitor(helper, new Vec3(4.5, 1.0, 4.5));
		watching.setGameMode(GameType.CREATIVE);
		final Vec3 from = new Vec3(to.getX(), 150.0, to.getZ());
		watching.teleportTo(level, from.x, from.y, from.z, java.util.Set.of(), 0.0F, 0.0F, true);
		helper.onEachTick(() -> watching.setPos(from.x, from.y, from.z));
		final Ship[] ship = {null};
		final long[] lay = {0L};
		helper.succeedWhen(() -> {
			if (ship[0] == null) {
				check(helper, Loaded.made(level, at.offset(-64, 0, -64), at.offset(64, 0, 64)) && level.isPositionEntityTicking(at) && level.isPositionEntityTicking(to), "the sea isn't there yet");
				ship[0] = SolmereShips.launch(level, kind, Vec3.atBottomCenterOf(at), stop, SolmereShips.GO);
				check(helper, ship[0] != null, "she wouldn't go: the sea bed there at %s", level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR, at.getX(), at.getZ()));
				final int has = ship[0].hull().pieces.size(), hands = ship[0].crewAboard().size();
				JaymosKingdoms.LOGGER.info("Solmere's ship {}: {} blocks, {} aboard, floats {}, draft {}", kind, has, hands, ship[0].hull().floats, ship[0].hull().draft);
				check(helper, has >= blocks && hands == crew, "she has %s blocks and %s aboard", has, hands);
			}
			final Ship s = ship[0];
			final SolmereShips.Voyage v = s.getAttached(SolmereShips.VOYAGE);
			check(helper, !s.isRemoved() && !s.flying() && !s.foundering(), "she isn't afloat (gone %s, flying %s)", s.isRemoved(), s.flying());
			final double off = Math.hypot(s.getX() - berth.x() - 0.5, s.getZ() - berth.z() - 0.5);
			if (v.phase() == SolmereShips.LIE && v.point() == stop && lay[0] == 0L) {
				lay[0] = level.getGameTime();
				final double turned = Math.abs(net.minecraft.util.Mth.wrapDegrees(s.getYRot() * 2.0F - berth.yaw() * 2.0F)) / 2.0;
				JaymosKingdoms.LOGGER.info("Solmere's ship {} lies at {}, {} off her berth, {} degrees off it", kind, s.position(), off, turned);
				check(helper, off < 6.0 && turned < 8.0, "she lies %s blocks and %s degrees off", off, turned);
				check(helper, Math.abs(s.getY() - k.keel()) < 1.5, "her keel lies at %s", s.getY());
				// (her three minutes are up)
				s.setAttached(SolmereShips.VOYAGE, new SolmereShips.Voyage(kind, stop, SolmereShips.LIE, lay[0] - SolmereShips.STAY + 40, lay[0]));
			}
			check(helper, lay[0] > 0L && v.phase() == SolmereShips.GO && off > 12.0, "not there and on her way again yet: at %s, %s off, doing %s of %s", s.position(), off, v.phase(), v.point());
			SolmereShips.stow(level, s);
			check(helper, s.isRemoved(), "she is still there");
			watching.discard();
			awake(level, at, 5, false);
			awake(level, to, 5, false);
		});
	}

	/** "Ask something else" only brings back what else can be asked: nothing is said over it, unless they've something new to say. */
	@GameTest
	public void turningBackToTheOptionsSaysNothing(final GameTestHelper helper) {
		final String npcs = "com.jaymospowers.power.zfighter.ZFighterNpcs";
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final Zombie who = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(4, 1, 4));
		final Runnable nothing = () -> { };
		final Object asks = option("talk.test.who", nothing), news = option("talk.test.news", nothing);
		final boolean[] quiet = new boolean[4];
		quiet[0] = (boolean)powers(npcs, "seenBefore", player, who, List.of(asks));
		powers(npcs, "pick", player, option("talk.test.who", () -> quiet[1] = (boolean)powers(npcs, "seenBefore", player, who, List.of(asks))));
		powers(npcs, "pick", player, option("talk.jaymospowers.zfighter.back", () -> quiet[2] = (boolean)powers(npcs, "seenBefore", player, who, List.of(asks))));
		powers(npcs, "pick", player, option("talk.jaymospowers.zfighter.back", () -> quiet[3] = (boolean)powers(npcs, "seenBefore", player, who, List.of(news))));
		check(helper, !quiet[0], "they say nothing as a talk begins");
		check(helper, !quiet[1], "they don't answer what they're asked");
		check(helper, quiet[2], "turned back to the options, they greet you over again");
		check(helper, !quiet[3], "something new to say, and they keep it to themselves");
		check(helper, SaidLines.turnsBack(net.minecraft.network.chat.Component.translatable("talk.jaymospowers.zfighter.back")), "your character says the button's words");
		player.discard();
		who.discard();
		helper.succeed();
	}

	private static Object option(final String key, final Runnable pick) {
		return powers("com.jaymospowers.power.zfighter.ZFighterNpcs$Option", "of", key, true, pick, new Object[0]);
	}

	/** Her deck holds whoever comes down on it as she hangs in the sky: dropped, slammed down, or flying into it at any speed. */
	@GameTest(maxTicks = 400)
	public void aDeckInTheSkyHoldsWhoeverLandsOnIt(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final BlockPos at = helper.absolutePos(new BlockPos(4, 140, 4));
		awake(level, at, 4, true);
		final String[] wrong = {null};
		final Ship[] launched = {null};
		final long[] since = {0L};
		helper.succeedWhen(() -> {
			check(helper, wrong[0] == null, "%s", wrong[0]);
			if (launched[0] == null) {
				check(helper, Loaded.made(level, at.offset(-60, 0, -60), at.offset(60, 0, 60)), "the sky isn't there yet");
				launched[0] = SolmereShips.launch(level, 2, Vec3.atCenterOf(at), 1, SolmereShips.GO);
				check(helper, launched[0] != null, "she wouldn't go");
				since[0] = level.getGameTime();
			}
			check(helper, level.getGameTime() - since[0] > 10L, "under way");
			final Ship ship = launched[0];
			final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
			final List<String> through = new java.util.ArrayList<>();
			int tried = 0;
			for (final boolean flying : new boolean[] {false, true}) {
				if (flying) {
					GravitasPlayers.wake(player);
					player.setOnGround(false);
					GravitasPlayers.toggle(player);
					check(helper, GravitasPlayers.flying(player), "can't fly");
					player.setAttached(SolmeriFlight.STATE, 255);
				}
				for (final Vec3 seat : com.jaymoskingdoms.sailing.Fleet.stations(ship).deck()) {
					final Vec3 deck = ship.toWorld(seat.x, seat.y, seat.z);
					for (final double speed : new double[] {0.5, 3.0, 9.0}) {
						player.snapTo(deck.x, deck.y + 1.0, deck.z, 0.0F, 90.0F);
						player.noPhysics = false;
						final Vec3 down = new Vec3(0.0, -speed, 0.0);
						player.setDeltaMovement(down);
						for (int i = 0; i < Math.ceil(4.0 / speed); i++) {
							player.noPhysics = false;
							player.setDeltaMovement(down);
							player.move(net.minecraft.world.entity.MoverType.SELF, down);
						}
						tried++;
						if (player.getY() < deck.y - 0.6) {
							through.add((flying ? "flying at " : "falling at ") + speed + " by " + (deck.y - player.getY()));
						}
					}
				}
			}
			// (whoever talks aboard her as she flies is "up here", her crew all at their posts, her captain with them)
			final boolean manned = ship.crew.captained(ship) && ship.crewAboard().size() == 4;
			final boolean up = ship.crewAboard().stream().allMatch(e -> WhatHere.place(level, (net.minecraft.world.entity.LivingEntity)e) == WhatHere.Place.ALOFT);
			JaymosKingdoms.LOGGER.info("Her deck: {} landings, {} through: {}", tried, through.size(), through.stream().map(t -> t.substring(0, t.indexOf(" by"))).collect(java.util.stream.Collectors.groupingBy(t -> t, java.util.TreeMap::new, java.util.stream.Collectors.counting())));
			player.discard();
			SolmereShips.stow(level, ship);
			awake(level, at, 4, false);
			wrong[0] = tried == 0 || !through.isEmpty() ? through.size() + " of " + tried + " went through" : !manned ? "her crew aren't all aboard"
				: !up ? "aboard her in the sky isn't up here" : null;
			check(helper, wrong[0] == null, "%s", wrong[0]);
		});
	}

	private static final String LETTER = SOLMERE + "SolmereHearing";

	/** The letter as the tale hands it over. */
	private static ItemStack letter() {
		final ItemStack stack = new ItemStack(Items.PAPER);
		final CompoundTag tag = new CompoundTag();
		tag.putString(Tales.KEY_THING, GoldenHand.TALE);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
		return stack;
	}

	/** An axe breaks on her hand, and whoever saw it is in the tale. */
	@GameTest
	public void aHandTurnsGoldAndTheTaleBegins(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final VillagerEntityMCA her = helper.spawn(net.conczin.mca.registry.EntitiesMCA.FEMALE_VILLAGER, new BlockPos(4, 1, 4));
		final Zombie by = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(5, 1, 4));
		by.setNoAi(true);
		by.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_AXE));
		check(helper, Tales.mayFind(player, GoldenHand.TALE), "nobody could find the tale");
		check(helper, GoldenHand.raise(helper.getLevel(), her, by, player), "the tale didn't start");
		check(helper, by.getMainHandItem().isEmpty(), "the axe is whole");
		check(helper, Gravitas.of(her) != null && her.entityTags().contains(GoldenHand.TAG), "her hand isn't gold");
		check(helper, Tales.atStep(player, GoldenHand.TALE, "saw"), "the tale isn't at its first step");
		check(helper, !Tales.mayFind(player, GoldenHand.TALE), "it could begin twice");
		check(helper, !GoldenHand.carries(player), "the letter was handed over already");
		Tales.handOver(player, GoldenHand.TALE, "city");
		check(helper, GoldenHand.carries(player), "the letter isn't known for what it is");
		check(helper, (boolean)powers(LETTER, "carries", player), "Powers doesn't know the letter Kingdoms wrote");
		her.hurtServer(helper.getLevel(), helper.getLevel().damageSources().generic(), 1000.0F);
		check(helper, her.isAlive(), "she died before her tale was told");
		her.discard();
		by.discard();
		player.discard();
		helper.succeed();
	}

	/** The burnt city is laid out, with everything the tale looks for in it. */
	@GameTest(maxTicks = 2400)
	public void theBurntCityStands(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		BurntCity.wanted(level, helper.absolutePos(BlockPos.ZERO));
		helper.succeedWhen(() -> {
			final BurntCity.City city = BurntCity.of(level);
			check(helper, city != null, "no ground was found");
			check(helper, city.built(), "the city isn't built");
			check(helper, city.camped(), "the camp isn't laid out");
			for (final String key : List.of("street", "hooks", "long_table", "rack", "bracket", "horse", "tower", "camp", "box")) {
				final BlockPos at = BurntCity.mark(city, key);
				// (ash may lie there, a few layers of it: it's a burnt street)
				check(helper, level.getBlockState(at).is(Disasters.ASH_LAYER) || level.getBlockState(at).getCollisionShape(level, at).isEmpty(), "%s is inside %s at %s", key,
					level.getBlockState(at), at);
				check(helper, at.closerThan(BurntCity.mark(city, "street"), Tales.CLUE_RANGE) || key.equals("tower") || key.equals("camp") || key.equals("box"),
					"%s is out of a clue's range", key);
			}
			check(helper, !level.getBlockState(BurntCity.rider(city)).isAir(), "no rider at the camp");
			check(helper, !level.getBlockState(BurntCity.table(city)).isAir(), "no table in the tower");
		});
	}

	/** Its bearer is heard, each way it can end leaves its own thing, and only a reading tells the Solmeri. */
	@GameTest(maxTicks = 1600)
	public void theLetterIsAnswered(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer gives = visitor(helper, new Vec3(1.5, 1.0, 1.5)), reads = visitor(helper, new Vec3(2.5, 1.0, 5.5));
		gives.getInventory().add(letter());
		final ServerLevel overworld = helper.getLevel().getServer().overworld();
		powers(SOLMERE + "SolmereVisitors", "cross", gives, "castle");
		check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "crossed", gives), "set upon with the letter in hand");
		check(helper, powers(LETTER, "check", gives, "letter") == null, "it ended by itself");
		powers(LETTER, "end", gives, ending("GIVEN"));
		check(helper, "given".equals(powers(LETTER, "check", gives, "letter")), "given, it came out as %s", powers(LETTER, "check", gives, "letter"));
		check(helper, !GoldenHand.carries(gives) && gives.getInventory().contains(s -> s.is(Items.HONEYCOMB)), "the seal wasn't kept");
		check(helper, (boolean)powers(SOLMERE + "SolmereVisitors", "earned", gives), "no leave to stay");
		check(helper, !(boolean)powers(LETTER, "known", overworld.getServer()), "the Solmeri know of a letter nobody read");
		reads.getInventory().add(letter());
		final List<PathfinderMob> crowd = List.of(make(helper, new Vec3(5.5, 1.0, 2.5), ORDINARY), make(helper, new Vec3(5.5, 1.0, 4.5), WARRIOR), make(helper, new Vec3(5.5, 1.0, 6.5), ORDINARY));
		powers(LETTER, "read", reads, crowd);
		helper.succeedWhen(() -> {
			check(helper, "read".equals(powers(LETTER, "check", reads, "letter")), "still reading");
			check(helper, reads.getInventory().contains(s -> s.is(Items.WRITTEN_BOOK)), "the open letter wasn't kept");
			check(helper, (boolean)powers(LETTER, "known", overworld.getServer()), "it was read, and they don't know");
			// (forgotten again: it decides how many of them come out conquering, which other tests count)
			powers(SOLMERE + "SolmereLetter", "set", overworld.getServer(), null, notYet());
			crowd.forEach(PathfinderMob::discard);
			gives.discard();
			reads.discard();
		});
	}

	private static final String CAME_DOWN = SOLMERE + "SolmereCameDown";

	/** A farmhand of the tale, no different to look at from any other man. */
	private static VillagerEntityMCA farmhand(final GameTestHelper helper) {
		return helper.spawn(net.conczin.mca.registry.EntitiesMCA.MALE_VILLAGER, new BlockPos(1, 1, 4));
	}

	/** The wall is begun, whole or lowered; nobody would be stood inside anything; and the barn is there. */
	@GameTest
	public void dobsWallGoesUp(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		// (high over the other tests, and taken away again at once)
		final BlockPos at = helper.absolutePos(new BlockPos(0, 60, 0));
		final DobsWall.Farm farm = new DobsWall.Farm(at, at, true, DobsWall.BEGUN, DobsWall.BEGUN, 0L);
		DobsWall.build(level, at);
		final int begun = stones(level, at);
		DobsWall.wall(level, at, DobsWall.WHOLE);
		final int whole = stones(level, at);
		check(helper, level.getBlockState(DobsWall.mark(farm, "top")).isAir() && !level.getBlockState(DobsWall.mark(farm, "top").below()).isAir(), "nobody could sit on it");
		check(helper, level.getBlockState(DobsWall.mark(farm, "wall")).isAir() && !level.getBlockState(DobsWall.mark(farm, "wall").below()).isAir(), "nobody could stand by it");
		DobsWall.wall(level, at, DobsWall.LOWERED);
		final int lowered = stones(level, at);
		final int along = DobsWall.WALL_X1 - DobsWall.WALL_X0 + 1;
		final boolean barn = level.getBlockState(at.offset(DobsWall.BARN_X0, 0, DobsWall.BARN_Z)).is(Blocks.STRIPPED_SPRUCE_LOG);
		for (final BlockPos p : BlockPos.betweenClosed(at.offset(DobsWall.X0 - 1, -6, DobsWall.Z0 - 1), at.offset(DobsWall.X1 + 1, DobsWall.CLEAR + 1, DobsWall.Z1 + 1))) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		}
		check(helper, whole == along * DobsWall.HIGH, "whole, it has %s stones", whole);
		check(helper, begun < whole && lowered == along * (DobsWall.HIGH - 1), "begun it has %s stones, lowered %s", begun, lowered);
		check(helper, barn, "there is no barn");
		helper.succeed();
	}

	private static int stones(final ServerLevel level, final BlockPos at) {
		int n = 0;
		for (int x = DobsWall.WALL_X0; x <= DobsWall.WALL_X1; x++) {
			for (int y = 0; y < DobsWall.HIGH; y++) {
				n += level.getBlockState(at.offset(x, y, DobsWall.WALL_Z)).isAir() ? 0 : 1;
			}
		}
		return n;
	}

	/** The two come for him: nobody is hurt before it begins, each is out of it at a quarter, and nobody dies. */
	@GameTest(maxTicks = 1600)
	public void dobAndHisFriendWinInTheField(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 2.5));
		final VillagerEntityMCA dob = farmhand(helper);
		final String clothes = dob.getClothes();
		final net.minecraft.world.entity.Mob ilvane = CameDown.solmeri(level, helper.absoluteVec(new Vec3(6.5, 1.0, 5.5)), true, false, "Ilvane");
		final net.minecraft.world.entity.Mob orrend = CameDown.solmeri(level, helper.absoluteVec(new Vec3(6.5, 1.0, 3.5)), false, false, "Orrend");
		check(helper, ilvane != null && orrend != null, "nobody came for him");
		dressed(helper, (PathfinderMob)ilvane, "warrior_");
		powers(CAME_DOWN, "begin", player, "test", dob, ilvane, orrend, helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)));
		check(helper, SolmeriKin.solmeri(dob) && dob.getMaxHealth() == 400.0F, "he fights as a farmhand, with %s health", dob.getMaxHealth());
		check(helper, dob.getClothes().equals(clothes), "he is in %s", dob.getClothes());
		final net.minecraft.world.damagesource.DamageSource blow = level.damageSources().playerAttack(player);
		orrend.hurtServer(level, blow, 1000.0F);
		check(helper, orrend.getHealth() == orrend.getMaxHealth(), "struck before it began");
		final Map<?, ?> out = (Map<?, ?>)field(CAME_DOWN, "CAME_OUT");
		helper.succeedWhen(() -> {
			// (once it is over they can be killed like anyone, and that isn't what is asked here)
			if (!out.containsKey("test")) {
				dob.hurtServer(level, blow, 1000.0F);
				ilvane.hurtServer(level, blow, 1000.0F);
				orrend.hurtServer(level, blow, 1000.0F);
			}
			check(helper, dob.isAlive() && ilvane.isAlive() && orrend.isAlive(), "one of them died of it");
			check(helper, "won".equals(out.get("test")), "it came out as %s", out.get("test"));
			out.remove("test");
			dob.discard();
			ilvane.discard();
			orrend.discard();
			player.discard();
		});
	}

	/** Home for good, only a player can kill him. */
	@GameTest
	public void dobStaysOnTheFarm(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final VillagerEntityMCA dob = farmhand(helper);
		final java.lang.reflect.Constructor<?> hand = Class.forName(CAME_DOWN + "$Hand").getDeclaredConstructors()[0];
		hand.setAccessible(true);
		powers(CAME_DOWN, "settle", dob, hand.newInstance(List.of(), "test", dob.blockPosition(), "Marta"), dob.blockPosition());
		check(helper, (boolean)powers(CAME_DOWN, "is", dob), "he isn't theirs to keep");
		final Zombie by = helper.spawn(EntityTypes.ZOMBIE, new BlockPos(6, 1, 6));
		by.setNoAi(true);
		dob.hurtServer(level, level.damageSources().mobAttack(by), 2000.0F);
		check(helper, dob.isAlive(), "a zombie killed him");
		by.discard();
		dob.discard();
		helper.succeed();
	}

	/** The tale runs to its end by way of Powers, which remembers how; given up, he is worth leave to stay on Solmere. */
	@GameTest(maxTicks = 600)
	public void theOneWhoCameDownEnds(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer lets = visitor(helper, new Vec3(1.5, 1.0, 1.5)), hands = visitor(helper, new Vec3(2.5, 1.0, 5.5));
		final VillagerEntityMCA her = helper.spawn(net.conczin.mca.registry.EntitiesMCA.FEMALE_VILLAGER, new BlockPos(4, 1, 4));
		// (no barn put up in the middle of the other tests)
		powers("com.jaymoskingdoms.DobsWall", "keep", level, new DobsWall.Farm(her.blockPosition(), her.blockPosition(), false, DobsWall.BEGUN, DobsWall.BEGUN, 0L));
		final Tale tale = Tale.get(DobsWall.TALE);
		check(helper, tale != null, "there is no such tale");
		for (final ServerPlayer p : List.of(lets, hands)) {
			final Object run = powers("com.jaymoskingdoms.Tales", "start", level, p, tale, her, 0, her.blockPosition(), null);
			check(helper, Tales.atStep(p, DobsWall.TALE, "ask"), "it doesn't open with her");
			Tales.go(p, (Tales.Run)run, new com.google.gson.JsonPrimitive(p == lets ? "let_end" : "hand_end"), null);
		}
		helper.succeedWhen(() -> {
			check(helper, CameDown.instance(lets, DobsWall.TALE).isEmpty(), "it isn't over");
			check(helper, Tales.atStep(hands, DobsWall.TALE, "gloves"), "nobody has found the gloves");
			check(helper, (boolean)powers(SOLMERE + "SolmereVisitors", "earned", hands), "no leave to stay");
			check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "earned", lets), "leave to stay for nothing");
			her.discard();
			lets.discard();
			hands.discard();
		});
	}

	private static final String CHILD_FELL = SOLMERE + "SolmereChild";

	/** The yard she fell in: room to stand wherever the tale has her, a ridge to sit on, and a wall that holds a folded coat. */
	@GameTest
	public void theHayYardIsPutUp(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		// (high over the other tests, and taken away again at once)
		final BlockPos at = helper.absolutePos(new BlockPos(0, 60, 0));
		final HayYard.Yard yard = new HayYard.Yard(at, at, true, false, false);
		HayYard.build(level, at);
		HayYard.coat(level, yard);
		String blocked = "";
		for (final String mark : List.of("hay", "cart", "calf", "wall", "barn")) {
			final BlockPos p = HayYard.mark(yard, mark);
			if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir() || level.getBlockState(p.below()).isAir()) {
				blocked += mark + " ";
			}
		}
		final BlockPos seat = BlockPos.containing(HayYard.roof(yard));
		final boolean ridge = level.getBlockState(seat).is(Blocks.DARK_OAK_SLAB) && level.getBlockState(seat.above()).isAir();
		final boolean coat = level.getBlockState(HayYard.mark(yard, "wall").offset(0, 1, -1)).is(Blocks.CARPET.pick(net.minecraft.world.item.DyeColor.GREEN));
		for (final BlockPos p : BlockPos.betweenClosed(at.offset(DobsWall.X0 - 1, -6, DobsWall.Z0 - 1), at.offset(DobsWall.X1 + 1, DobsWall.CLEAR + 1, DobsWall.Z1 + 1))) {
			level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
		}
		check(helper, blocked.isEmpty(), "nobody could stand at: %s", blocked);
		check(helper, ridge, "there is no ridge to sit on");
		check(helper, coat, "there is no coat on the wall");
		helper.succeed();
	}

	/** Two of the tests' visitors in a party leave the rest of them out of it. */
	@GameTest
	public void aVisitorIsInNobodyElsesParty(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer host = visitor(helper, new Vec3(1.5, 1.0, 1.5)), mate = visitor(helper, new Vec3(3.5, 1.0, 1.5)), other = visitor(helper, new Vec3(5.5, 1.0, 1.5));
		powers("com.jaymoskingdoms.Parties", "join", host, mate);
		check(helper, Parties.allied(host, mate), "the two are in no party");
		check(helper, !Parties.allied(host, other) && Parties.members(other).size() == 1, "a visitor is in the others' party");
		for (final ServerPlayer p : List.of(host, mate, other)) {
			helper.getLevel().getServer().getPlayerList().remove(p);
		}
		helper.succeed();
	}

	/** Up on their back nobody goes for them, the warriors have their say, and home is worth leave to stay where the gate isn't. */
	@GameTest(maxTicks = 1200)
	public void theChildWhoFellGoesHome(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer home = visitor(helper, new Vec3(1.5, 1.0, 1.5)), gate = visitor(helper, new Vec3(2.5, 1.0, 5.5));
		final VillagerEntityMCA him = helper.spawn(net.conczin.mca.registry.EntitiesMCA.MALE_VILLAGER, new BlockPos(4, 1, 4));
		HayYard.keep(level, new HayYard.Yard(him.blockPosition(), him.blockPosition(), false, true, false));
		// (she only comes where the ground is awake (Tales#ground), and on a slow machine this plot's wasn't in time)
		final BlockPos farm = him.blockPosition();
		awake(level, farm, 2, true);
		final Tale tale = Tale.get(HayYard.TALE);
		check(helper, tale != null, "there is no such tale");
		for (final ServerPlayer p : List.of(home, gate)) {
			final Object run = powers("com.jaymoskingdoms.Tales", "start", level, p, tale, him, 0, him.blockPosition(), null);
			check(helper, Tales.atStep(p, HayYard.TALE, "ask"), "it doesn't open with him");
			Tales.go(p, (Tales.Run)run, new com.google.gson.JsonPrimitive("fly"), null);
		}
		@SuppressWarnings("unchecked")
		final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object> with = (net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object>)field(CHILD_FELL, "WITH");
		final java.util.Set<ServerPlayer> met = new java.util.HashSet<>();
		helper.succeedWhen(() -> {
			for (final ServerPlayer p : List.of(home, gate)) {
				if (met.contains(p)) {
					continue;
				}
				check(helper, (boolean)powers(CHILD_FELL, "carries", p), "she isn't with them (the ground awake %s, at step %s, alive %s, %s blocks from the farm, she %s)",
					level.isPositionEntityTicking(farm), Tales.runOf(p, HayYard.TALE) == null ? "none" : Tales.runOf(p, HayYard.TALE).step, p.isAlive(),
					Math.round(Math.sqrt(p.distanceToSqr(Vec3.atCenterOf(farm)))), String.valueOf(CameDown.who(p, HayYard.TALE, "tavi")));
				final PathfinderMob tavi = (PathfinderMob)((Map<?, ?>)field(CHILD_FELL, "BODIES")).get(p.getUUID());
				check(helper, tavi != null && tavi.getVehicle() == p && tavi.isBaby(), "she isn't on their back");
				check(helper, tavi.getName().getString().equals("Tavi"), "she is called %s", tavi.getName().getString());
				powers(SOLMERE + "SolmereVisitors", "cross", p, "struck");
				check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "crossed", p), "they would be struck with her there");
				meets(helper, p, tavi, with);
				met.add(p);
				final Object now = p.getAttached(with);
				p.setAttached(with, powersOn(now, "said", p == home ? 5 : 6));
			}
			check(helper, Tales.atStep(home, HayYard.TALE, "up"), "she isn't home");
			check(helper, CameDown.instance(gate, HayYard.TALE).isEmpty(), "it isn't over at the gate");
			check(helper, (boolean)powers(SOLMERE + "SolmereVisitors", "earned", home), "no leave to stay");
			check(helper, !(boolean)powers(SOLMERE + "SolmereVisitors", "earned", gate), "leave to stay for nothing");
			check(helper, !home.hasAttached(with) && !gate.hasAttached(with), "she is still with them");
			awake(level, farm, 2, false);
			him.discard();
			home.discard();
			gate.discard();
		});
	}

	/** The warriors come, and she lifts one of them over her head. */
	private static void meets(final GameTestHelper helper, final ServerPlayer p, final PathfinderMob tavi, final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object> with) {
		long now = helper.getLevel().getGameTime();
		powers(CHILD_FELL, "meet", p, now);
		final Object scene = ((Map<?, ?>)field(CHILD_FELL, "SCENES")).get(p.getUUID());
		boolean lifted = false;
		for (int i = 0; i < 6; i++) {
			now += 400;
			powers(CHILD_FELL, "step", p, p.getAttached(with), scene, tavi, now);
			lifted |= tavi.getVehicle() == null && tavi.getPassengers().size() == 1;
		}
		check(helper, lifted, "she lifted nobody");
		check(helper, tavi.getPassengers().isEmpty(), "she never put them down");
		final Object w = p.getAttached(with);
		check(helper, (int)powersOn(w, "said") == 4, "they weren't met");
		check(helper, ((java.util.Optional<?>)powersOn(w, "house")).isPresent() && ((java.util.Optional<?>)powersOn(w, "gate")).isPresent(), "there is no way home");
	}

	private static Object powersOn(final Object on, final String name, final Object... args) {
		try {
			for (final Method m : on.getClass().getDeclaredMethods()) {
				if (m.getName().equals(name) && fits(m, args)) {
					m.setAccessible(true);
					return m.invoke(on, args);
				}
			}
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(name, e);
		}
		throw new IllegalStateException("no " + name);
	}

	/** She stays: nothing hurts her, as a child or grown, and twenty days on she is grown. */
	@GameTest
	public void theChildWhoFellStays(final GameTestHelper helper) throws ReflectiveOperationException {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final PathfinderMob tavi = (PathfinderMob)CameDown.solmeri(level, helper.absoluteVec(new Vec3(3.5, 1.0, 3.5)), true, true, "Tavi");
		check(helper, tavi != null && tavi.isBaby(), "she is no child");
		dressed(helper, tavi, "child_");
		final java.lang.reflect.Constructor<?> farm = Class.forName(CHILD_FELL + "$Farm").getDeclaredConstructors()[0];
		farm.setAccessible(true);
		powers(CHILD_FELL, "settle", tavi, farm.newInstance(tavi.blockPosition(), "Perrin"));
		check(helper, (boolean)powers(CHILD_FELL, "is", tavi), "the farm hasn't got her");
		tavi.hurtServer(level, level.damageSources().generic(), 50.0F);
		check(helper, tavi.getHealth() == tavi.getMaxHealth(), "she was hurt");
		powers(SOLMERE + "Solmeri", "growUp", tavi);
		check(helper, !tavi.isBaby(), "she never grew up");
		tavi.hurtServer(level, level.damageSources().generic(), 50.0F);
		check(helper, tavi.getHealth() == tavi.getMaxHealth(), "she was hurt, grown");
		tavi.discard();
		helper.succeed();
	}

	private static final String BELL = SOLMERE + "SolmereBell", STREET = SOLMERE + "SolmereStreet", CARVED = "the_ones_who_carved_the_sea";

	/** The street under the sea: a bell on its post, room to swim to it, and air left in just two of the houses. */
	@GameTest(maxTicks = 200)
	public void theDrownedStreetIsCut(final GameTestHelper helper) {
		// (where it belongs, on Solmere: far from every other test, and there is no need to take it away again)
		final ServerLevel solmere = helper.getLevel().getServer().getLevel(SolmereShips.SOLMERE);
		check(helper, solmere != null, "there is no Solmere");
		final BlockPos at = (BlockPos)field(STREET, "AT"), bell = (BlockPos)powers(STREET, "bell");
		final int wide = (int)field(STREET, "WIDE"), length = (int)field(STREET, "LONG");
		powers(STREET, "lay", solmere, at, 0, (int)field(STREET, "DONE"));
		check(helper, solmere.getBlockState(bell).is(Blocks.BELL), "there is no bell at the end of it");
		int air = 0, water = 0;
		for (final BlockPos p : BlockPos.betweenClosed(at.offset(0, 1, 0), at.offset(length - 1, 6, wide - 1))) {
			if (solmere.getBlockState(p).isAir()) {
				air++;
			} else if (solmere.getBlockState(p).is(Blocks.WATER)) {
				water++;
			}
		}
		check(helper, air > 20 && water > air, "%s of air and %s of water", air, water);
		powers(STREET, "bell", solmere, false);
		check(helper, solmere.getBlockState(bell).is(Blocks.WATER), "it can't be taken");
		powers(STREET, "bell", solmere, true);
		check(helper, solmere.getBlockState(bell).is(Blocks.BELL), "it never comes back");
		helper.succeed();
	}

	/** Whoever has the bell is dragged down by it, gets it back once it is up, and has it no longer when it is his. */
	@GameTest
	public void theBellIsHeavy(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = visitor(helper, new Vec3(3.5, 1.0, 3.5));
		final var gravity = player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.GRAVITY);
		final double was = gravity.getValue();
		powers(BELL, "give", player);
		check(helper, (boolean)powers(BELL, "has", player), "it isn't in their hands");
		powers(BELL, "weigh", player, true);
		check(helper, gravity.getValue() > was + 0.5, "it weighs nothing");
		story(level, "UP", null);
		player.getInventory().clearContent();
		powers(BELL, "hands", level, player);
		check(helper, (boolean)powers(BELL, "has", player), "it is lost for good");
		story(level, "NIGHT", null);
		powers(BELL, "hands", level, player);
		check(helper, !(boolean)powers(BELL, "has", player) && gravity.getValue() == was, "they have it yet");
		level.removeAttached(stories());
		player.discard();
		helper.succeed();
	}

	/** He goes up on their back, and over there Kessa and her hunters come to the bell with spears. */
	@GameTest
	public void theBellIsRungAcross(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final PathfinderMob asker = make(helper, new Vec3(6.5, 1.0, 6.5), ORDINARY);
		check(helper, Tales.found(level, player, CARVED, asker), "the tale doesn't start");
		story(level, "ACROSS", "ACROSS");
		powers(BELL, "up", player);
		final PathfinderMob harrod = (PathfinderMob)field(BELL, "harrod");
		check(helper, harrod != null && harrod.getVehicle() == player, "he isn't on their back");
		check(helper, harrod.getName().getString().equals("Harrod"), "he is called %s", harrod.getName().getString());
		check(helper, Gravitas.of(harrod).reach() == Gravitas.SHOULDER, "his gold stops short");
		final BlockPos bell = helper.absolutePos(new BlockPos(4, 3, 4));
		level.setBlock(bell.above(), Blocks.OAK_LOG.defaultBlockState(), 3);
		powers(BELL, "arrive", level, player, bell);
		beats(helper);
		final PathfinderMob kessa = (PathfinderMob)field(BELL, "kessa");
		check(helper, level.getBlockState(bell).is(Blocks.BELL), "the bell doesn't hang there");
		check(helper, harrod.getVehicle() == null, "he never got down");
		check(helper, kessa != null && kessa.getName().getString().equals("Kessa"), "Kessa didn't come");
		check(helper, !kessa.getMainHandItem().isEmpty(), "she has no spear");
		check(helper, Uniforms.POOR.contains(((VillagerEntityMCA)kessa).getClothes()), "she wears %s", ((VillagerEntityMCA)kessa).getClothes());
		check(helper, ((Collection<?>)field(BELL, "HUNTING")).size() == 3, "she came alone");
		kessa.hurtServer(level, level.damageSources().generic(), 50.0F);
		check(helper, kessa.getHealth() == kessa.getMaxHealth(), "she was hurt");
		ends(helper, level, player, asker);
	}

	/** It is hung in the square with the ruler looking on, and whoever holds the throne would be spoken to instead. */
	@GameTest
	public void theBellIsHungInTheSquare(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 6.5));
		story(level, "SQUARE", "SQUARE");
		powers(BELL, "square", level, player, helper.absolutePos(new BlockPos(4, 1, 3)));
		final int came = ((Collection<?>)field(BELL, "CITY")).size();
		beats(helper);
		helper.assertBlockPresent(Blocks.BELL, new BlockPos(4, 4, 3));
		check(helper, came == 3, "%s came to hear it", came);
		ends(helper, level, player, null);
	}

	/** It is by his bed under a cloth, and his pick is theirs. */
	@GameTest
	public void theBellIsLeftWithHim(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 1.5));
		story(level, "LEFT", "LEFT");
		powers(BELL, "bedside", level, player, helper.absolutePos(new BlockPos(4, 1, 4)));
		beats(helper);
		check(helper, player.getInventory().contains(s -> s.is(Items.NETHERITE_PICKAXE) && s.isEnchanted()), "he kept his pick");
		powers(BELL, "clear", level);
		check(helper, level.getEntitiesOfClass(net.minecraft.world.entity.Display.BlockDisplay.class, helper.getBounds(), d -> d.entityTags().contains("jaymospowers_solmere_cloth")).isEmpty(),
			"the cloth is there yet");
		ends(helper, level, player, null);
	}

	/** The tale itself, by each of its three ways, as the story on Solmere moves on. */
	@GameTest(maxTicks = 900)
	public void theOnesWhoCarvedTheSeaIsTold(final GameTestHelper helper) {
		floor(helper);
		final ServerLevel level = helper.getLevel();
		final ServerLevel solmere = level.getServer().getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
			net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "solmere")));
		check(helper, solmere != null, "there is no Solmere");
		final PathfinderMob asker = make(helper, new Vec3(6.5, 1.0, 6.5), ORDINARY);
		final List<String> ways = List.of("ACROSS", "SQUARE", "LEFT");
		final ServerPlayer[] who = {null};
		final int[] at = {0, 0};
		solmere.removeAttached(stories());
		helper.succeedWhen(() -> {
			if (who[0] == null) {
				story(solmere, "SITS", null);
				who[0] = visitor(helper, new Vec3(2.5, 1.0, 2.5));
				check(helper, Tales.found(level, who[0], CARVED, asker), "the tale doesn't start");
				at[1] = 0;
			}
			final String way = ways.get(at[0]);
			if (at[1] == 0) {
				check(helper, Tales.atStep(who[0], CARVED, "down"), "he hasn't asked");
				story(solmere, "UP", null);
				at[1]++;
			}
			if (at[1] == 1) {
				check(helper, Tales.atStep(who[0], CARVED, "told"), "the bell isn't up");
				story(solmere, "ASKS", null);
				at[1]++;
			}
			if (at[1] == 2) {
				check(helper, Tales.atStep(who[0], CARVED, "say"), "he hasn't told it");
				story(solmere, way, way);
				at[1]++;
			}
			if (at[1] == 3) {
				check(helper, Tales.atStep(who[0], CARVED, way.toLowerCase(java.util.Locale.ROOT)), "it isn't going by %s", way);
				story(solmere, "SETTLED", way);
				at[1]++;
			}
			check(helper, CameDown.instance(who[0], CARVED).isEmpty(), "%s isn't over", way);
			check(helper, !Tales.found(level, who[0], CARVED, asker), "it is told twice");
			who[0].discard();
			who[0] = null;
			check(helper, ++at[0] == ways.size(), "one way more");
			solmere.removeAttached(stories());
			asker.discard();
		});
	}

	@SuppressWarnings("unchecked")
	private static net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object> stories() {
		return (net.fabricmc.fabric.api.attachment.v1.AttachmentType<Object>)field(BELL, "STORY");
	}

	private static void story(final ServerLevel level, final String stage, final String how) {
		Object story = field(BELL + "$Story", "NEW");
		if (how != null) {
			story = powersOn(story, "chose", constant(BELL + "$How", how));
		}
		level.setAttached(stories(), powersOn(story, "at", constant(BELL + "$Stage", stage), Long.MAX_VALUE));
	}

	/** Everything that is said and done, all at once. */
	private static void beats(final GameTestHelper helper) {
		final Object scene = field(BELL, "scene");
		check(helper, scene != null, "nothing happens");
		try {
			final var beats = scene.getClass().getDeclaredField("beats");
			beats.setAccessible(true);
			for (final Object beat : List.copyOf((List<?>)beats.get(scene))) {
				((Runnable)beat).run();
			}
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void ends(final GameTestHelper helper, final ServerLevel level, final ServerPlayer player, final PathfinderMob asker) {
		final String stage = powersOn(level.getAttached(stories()), "stage").toString();
		powers(BELL, "nobody");
		level.removeAttached(stories());
		player.discard();
		if (asker != null) {
			asker.discard();
		}
		check(helper, stage.equals("SETTLED"), "it isn't settled but %s", stage);
		helper.succeed();
	}

	private static Object notYet() {
		return constant(SOLMERE + "SolmereLetter$Fate", "NOT_YET");
	}

	private static Object ending(final String name) {
		return constant(LETTER + "$Ending", name);
	}

	private static Object constant(final String type, final String name) {
		try {
			for (final Object e : Class.forName(type).getEnumConstants()) {
				if (((Enum<?>)e).name().equals(name)) {
					return e;
				}
			}
		} catch (final ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		throw new IllegalStateException(name);
	}

	/** With no key held a hovering flyer stays where they are: the pull of the ground is taken back out, and never turned into a climb. */
	@GameTest
	public void aHoverHoldsItsHeight(final GameTestHelper helper) {
		final double gravity = 0.08;
		double y = 0.0, height = 0.0;
		for (int i = 0; i < 200; i++) {
			// (as GravitasClient eases towards a standstill, then as the game moves them and pulls them down)
			y = SolmeriFlight.unweighed(y, gravity) * 0.7;
			height += y;
			y = (y - gravity) * 0.98;
		}
		check(helper, Math.abs(height) < 0.5, "10 seconds of hovering came to %s blocks", height);
		check(helper, SolmeriFlight.unweighed(-0.01, gravity) == 0.0, "a light fall was turned into a climb");
		helper.succeed();
	}

	/** One who came to test you opens their own talk at once, and so does any Solmeri you meet away from Solmere, but not one you may court. */
	@GameTest
	public void oneWhoCameToSeeYouSaysWhy(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final PathfinderMob one = make(helper, new Vec3(3.5, 1.0, 2.5), WARRIOR);
		check(helper, !PowersCompat.zfighterVisits(player, one), "one who only stands there came to see them");
		SolmeriKin.welcome(player, false);
		check(helper, ZFighterFolk.opensTalk(player, one), "met away from Solmere, they can't be asked what they are doing here");
		SolmeriKin.welcome(player, true);
		check(helper, !ZFighterFolk.opensTalk(player, one), "one you may court lost the rest of their menu");
		one.discard();
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}

	/** One held for a talk stays put and faces you, though their own mind had somewhere to walk to ({@link Crossroads}' folk). */
	@GameTest(maxTicks = 100)
	public void oneWhoStopsToTalkStaysThere(final GameTestHelper helper) {
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(1.5, 1.0, 1.5));
		final VillagerEntityMCA other = helper.spawn(net.conczin.mca.registry.EntitiesMCA.MALE_VILLAGER, new BlockPos(3, 1, 3));
		final Vec3 stands = helper.absoluteVec(new Vec3(3.5, 1.0, 3.5));
		other.snapTo(stands.x, stands.y, stands.z, 0.0F, 0.0F);
		check(helper, Crossroads.before(player, other), "they aren't in front of someone facing them");
		player.setYRot(180.0F);
		check(helper, !Crossroads.before(player, other), "they are in front of someone facing away");
		Conversations.hold(other, true);
		helper.onEachTick(() -> {
			if (!other.isRemoved()) {
				TaleScenes.walkTo(other, helper.absoluteVec(new Vec3(7.5, 1.0, 7.5)), 0.75F);
				Conversations.still(other, player);
			}
		});
		helper.runAfterDelay(60, () -> {
			final double went = other.position().distanceTo(stands);
			Conversations.hold(other, false);
			other.discard();
			helper.getLevel().getServer().getPlayerList().remove(player);
			check(helper, went < 0.5, "they walked %s blocks off in the middle of a talk", went);
			helper.succeed();
		});
	}

	/** Out in space neither the sun's heat nor the cold reaches the Solmeri or the ki attuned; anyone else feels both, and home's weather is everyone's. */
	@GameTest
	public void spaceNeitherBurnsNorChillsThem(final GameTestHelper helper) {
		final String flight = "com.jaymospowers.power.zfighter.SpaceFlight", heat = "com.jaymoskitchen.climate.BodyHeat";
		floor(helper);
		final ServerPlayer player = visitor(helper, new Vec3(2.5, 1.0, 2.5));
		final ServerLevel space = helper.getLevel().getServer().getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
			net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", "deep_space")));
		check(helper, space != null, "there is no deep space");
		// (inside the sun's heat, outside the light that throws a body back)
		final Vec3 hot = new Vec3(0.0, 0.0, 260.0);
		for (final String who : List.of("anyone", "attuned", "solmeri")) {
			final boolean hardy = !who.equals("anyone");
			Heritage.set(player, who.equals("solmeri") ? Heritage.Kind.SOLMERI : Heritage.Kind.HEARTLANDER);
			player.setAttached(Mana.ATTUNED, who.equals("attuned"));
			check(helper, !(boolean)powers(heat, "temperate", player), "%s: home's weather doesn't reach them", who);
			player.teleportTo(space, hot.x, hot.y, hot.z, java.util.Set.of(), 0.0F, 0.0F, true);
			player.clearFire();
			powers(flight, "sunHeat", player, space, hot, 0);
			check(helper, player.getRemainingFireTicks() > 0 != hardy, "%s by the sun: alight for %s ticks", who, player.getRemainingFireTicks());
			check(helper, (boolean)powers(heat, "temperate", player) == hardy, "%s: the cold of space is wrong", who);
			player.clearFire();
			final Vec3 back = helper.absoluteVec(new Vec3(2.5, 1.0, 2.5));
			player.teleportTo(helper.getLevel(), back.x, back.y, back.z, java.util.Set.of(), 0.0F, 0.0F, true);
		}
		helper.getLevel().getServer().getPlayerList().remove(player);
		helper.succeed();
	}
}
