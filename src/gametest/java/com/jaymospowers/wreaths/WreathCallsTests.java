package com.jaymospowers.wreaths;

import com.jaymospowers.armory.Lodged;
import com.jaymospowers.baubles.BaubleItem;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.Afflictions;
import com.jaymospowers.core.wounds.Breaks;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Mortality;
import com.jaymospowers.wreaths.WreathDeeds.Deed;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.bee.Bee;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * How a wreath finds somebody ({@link WreathCalls}): its deeds draw it, it's taken out of the air or walked away from,
 * it's handed over whole, and it leaves whoever stays away. A batch of its own by day, a wreath to each test, so none sees another's.
 */
public final class WreathCallsTests {
	private static final String DAY = "jaymospowers-test:wreath_calls";

	private static void check(final GameTestHelper helper, final boolean ok, final String what, final Object... args) {
		if (!ok) {
			throw helper.assertionException(what, args);
		}
	}

	/** Somebody really here (in the server's list, as the wreaths look for them), on a floor of stone. */
	static ServerPlayer visitor(final GameTestHelper helper, final Vec3 at) {
		for (int x = 0; x < 8; x++) {
			for (int z = 0; z < 8; z++) {
				helper.setBlock(new BlockPos(x, 0, z), Blocks.STONE);
			}
		}
		final ServerLevel level = helper.getLevel();
		final UUID id = UUID.randomUUID();
		final CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(id, "called" + id.toString().substring(0, 6)), false);
		final ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		final Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.getInventory().clearContent();
		final Vec3 to = helper.absoluteVec(at);
		player.snapTo(to.x, to.y, to.z, 0.0F, 0.0F);
		return player;
	}

	static void leave(final ServerPlayer player) {
		player.level().getServer().getPlayerList().remove(player);
	}

	private static List<CallingWreath> near(final GameTestHelper helper, final SigilWreath wreath) {
		return helper.getLevel().getEntitiesOfClass(CallingWreath.class, new AABB(helper.absolutePos(new BlockPos(4, 0, 4))).inflate(20.0, 60.0, 20.0),
			it -> it.wreath() == wreath);
	}

	/** {@code player} has as much of {@code wreath}'s in them as it asks. */
	private static void ready(final ServerPlayer player, final SigilWreath wreath) {
		player.setAttached(WreathDeeds.COUNT, Map.of(wreath.id, WreathDeeds.ENOUGH));
	}

	@GameTest(environment = DAY)
	public void deedsDrawTheirOwn(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		try {
			for (final Deed deed : Deed.values()) {
				check(helper, WreathCalls.CALLERS.containsAll(deed.wreaths), "%s counts for a wreath that calls nobody", deed);
			}
			for (final SigilWreath wreath : SigilWreath.values()) {
				int most = 0;
				for (final Deed deed : Deed.values()) {
					most += deed.wreaths.contains(wreath) ? WreathDeeds.A_DAY : 0;
				}
				check(helper, most >= WreathDeeds.ENOUGH, "%s has too few deeds ever to call", wreath);
			}
			// (nobody of Kingdoms' has them here, so they're free from the start)
			for (final SigilWreath wreath : List.of(SigilWreath.WRATH, SigilWreath.DREAD, SigilWreath.AVARICE)) {
				ready(player, wreath);
				check(helper, WreathCalls.calls(player) == wreath, "%s should call, once it's free", wreath);
			}
			ready(player, SigilWreath.ECLIPSE);
			check(helper, WreathCalls.calls(player) == null, "Eclipse shouldn't call somebody who hasn't died in the deep dark");
			WreathDeeds.fell(player);
			check(helper, !player.hasAttached(WreathDeeds.DARK), "dying anywhere else isn't that");
			player.setAttached(WreathDeeds.DARK, true);
			check(helper, WreathCalls.calls(player) == SigilWreath.ECLIPSE, "and should call one who has");
			player.removeAttached(WreathDeeds.COUNT);
			for (int i = 0; i < 20; i++) {
				WreathDeeds.did(player, Deed.TAMED);
			}
			check(helper, WreathDeeds.count(player, SigilWreath.DEVOTION) == WreathDeeds.A_DAY, "one deed over and over adds %s in a day, not %s",
				WreathDeeds.A_DAY, WreathDeeds.count(player, SigilWreath.DEVOTION));
			WreathDeeds.did(player, Deed.CURED);
			check(helper, WreathDeeds.count(player, SigilWreath.HOPE) == 40 && WreathDeeds.count(player, SigilWreath.DAWN) == 40, "a cure is Hope's and Dawn's");
			check(helper, WreathCalls.calls(player) == null, "that's not enough to be called by");
			ready(player, SigilWreath.DAWN);
			check(helper, WreathCalls.calls(player) == null, "Dawn shouldn't call somebody who couldn't wear it");
			ready(player, SigilWreath.DEVOTION);
			player.setGameMode(GameType.CREATIVE);
			check(helper, WreathCalls.calls(player) == null, "nor any call somebody in creative");
		} finally {
			leave(player);
		}
		helper.succeed();
	}

	/** What the game itself says somebody did counts: its own triggers, and its own counts. */
	@GameTest(environment = DAY)
	public void theGamesOwnEventsCount(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		try {
			CriteriaTriggers.SUMMONED_ENTITY.trigger(player, helper.spawnWithNoFreeWill(EntityTypes.IRON_GOLEM, new BlockPos(2, 1, 2)));
			check(helper, WreathDeeds.count(player, SigilWreath.RESOLVE) == Deed.GOLEM.worth, "an iron golem built should count, not %s", WreathDeeds.count(player, SigilWreath.RESOLVE));
			CriteriaTriggers.CURED_ZOMBIE_VILLAGER.trigger(player, helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE_VILLAGER, new BlockPos(6, 1, 2)),
				helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, new BlockPos(6, 1, 6)));
			check(helper, WreathDeeds.count(player, SigilWreath.HOPE) == Deed.CURED.worth, "somebody cured should count, not %s", WreathDeeds.count(player, SigilWreath.HOPE));
			final Bee one = helper.spawnWithNoFreeWill(EntityTypes.BEE, new BlockPos(2, 2, 6)), two = helper.spawnWithNoFreeWill(EntityTypes.BEE, new BlockPos(3, 2, 6));
			CriteriaTriggers.BRED_ANIMALS.trigger(player, one, two, null);
			check(helper, WreathDeeds.count(player, SigilWreath.MERCY) == Deed.BEES.worth, "bees bred should count, not %s", WreathDeeds.count(player, SigilWreath.MERCY));
			WreathDeeds.read(player);
			final int before = WreathDeeds.count(player, SigilWreath.HOPE);
			player.awardStat(Stats.FISH_CAUGHT, 3);
			WreathDeeds.read(player);
			WreathDeeds.read(player);
			check(helper, WreathDeeds.count(player, SigilWreath.HOPE) == before + 3 * Deed.FISHED.worth, "three fish should count once each, not %s", WreathDeeds.count(player, SigilWreath.HOPE) - before);
		} finally {
			leave(player);
		}
		helper.succeed();
	}

	/** Killed by {@code player}'s own hand, as the game says it. */
	private static void kills(final GameTestHelper helper, final ServerPlayer player, final LivingEntity body, final DamageSource how) {
		ServerLivingEntityEvents.AFTER_DEATH.invoker().afterDeath(body, how);
		body.discard();
	}

	private static void adds(final GameTestHelper helper, final ServerPlayer player, final SigilWreath wreath, final int more, final String what, final Runnable deed) {
		final int was = WreathDeeds.count(player, wreath);
		deed.run();
		check(helper, WreathDeeds.count(player, wreath) - was == more, "%s should add %s, not %s", what, more, WreathDeeds.count(player, wreath) - was);
	}

	/** What draws the four that villains had first. */
	@GameTest(environment = DAY)
	public void theVillainsDeedsCount(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		final BlockPos at = new BlockPos(2, 1, 2);
		final DamageSource hand = player.damageSources().playerAttack(player);
		try {
			WreathDeeds.read(player);
			adds(helper, player, SigilWreath.WRATH, Deed.BLAZE.worth, "a blaze", () -> kills(helper, player, helper.spawnWithNoFreeWill(EntityTypes.BLAZE, at), hand));
			adds(helper, player, SigilWreath.WRATH, Deed.BURNT.worth, "a foe on fire", () -> {
				final var husk = helper.spawnWithNoFreeWill(EntityTypes.HUSK, at);
				husk.igniteForSeconds(5.0F);
				kills(helper, player, husk, hand);
			});
			adds(helper, player, SigilWreath.DREAD, Deed.BOLT.worth, "a foe struck down by lightning", () -> kills(helper, player, helper.spawnWithNoFreeWill(EntityTypes.HUSK, at),
				player.damageSources().source(DamageTypes.LIGHTNING_BOLT, player)));
			adds(helper, player, SigilWreath.AVARICE, Deed.PERSON.worth, "somebody killed", () -> kills(helper, player, helper.spawnWithNoFreeWill(EntityTypes.VILLAGER, at), hand));
			adds(helper, player, SigilWreath.AVARICE, Deed.SLAUGHTER.worth, "a cow killed", () -> kills(helper, player, helper.spawnWithNoFreeWill(EntityTypes.COW, at), hand));
			adds(helper, player, SigilWreath.ECLIPSE, Deed.WITHER_SKELETON.worth, "a wither skeleton", () -> kills(helper, player, helper.spawnWithNoFreeWill(EntityTypes.WITHER_SKELETON, at), hand));
			adds(helper, player, SigilWreath.WRATH, 0, "a cow killed by nobody", () -> kills(helper, player, helper.spawnWithNoFreeWill(EntityTypes.COW, at), player.damageSources().generic()));
			adds(helper, player, SigilWreath.AVARICE, 2 * Deed.RAW.worth, "raw meat eaten twice", () -> {
				player.awardStat(Stats.ITEM_USED.get(Items.BEEF), 2);
				WreathDeeds.read(player);
			});
			adds(helper, player, SigilWreath.ECLIPSE, 2 * Deed.SLAIN.worth, "twenty-five killed", () -> {
				player.awardStat(Stats.MOB_KILLS, 25);
				WreathDeeds.read(player);
			});
			adds(helper, player, SigilWreath.DREAD, Deed.LIGHTNING.worth, "being struck by lightning", () ->
				ServerLivingEntityEvents.AFTER_DAMAGE.invoker().afterDamage(player, player.damageSources().source(DamageTypes.LIGHTNING_BOLT), 5.0F, 5.0F, false));
			player.setHealth(3.0F);
			adds(helper, player, SigilWreath.AVARICE, Deed.BLED.worth, "losing nearly all their blood", () ->
				ServerLivingEntityEvents.AFTER_DAMAGE.invoker().afterDamage(player, hand, 5.0F, 5.0F, false));
			helper.setBiome(Biomes.DEEP_DARK);
			WreathDeeds.fell(player);
			check(helper, player.hasAttached(WreathDeeds.DARK), "dying in the deep dark should be remembered");
		} finally {
			leave(player);
		}
		helper.succeed();
	}

	/** In a hardcore world Eclipse may answer a last death: they get up wearing it, whole, at half their health. */
	@GameTest(environment = DAY)
	public void eclipseRaisesOneWhoseDeathWasTheirLast(final GameTestHelper helper) throws ReflectiveOperationException {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		final Predicate<ServerPlayer> was = WreathCalls.answers;
		final Class<?> mortality = Class.forName("com.jaymospowers.core.wounds.Mortality");
		final Method lets = mortality.getDeclaredMethod("lets", ServerPlayer.class, DamageSource.class);
		lets.setAccessible(true);
		final DamageSource blow = player.damageSources().generic();
		try {
			check(helper, !WreathCalls.raises(player), "it raises nobody where the world isn't hardcore");
			WreathCalls.answers = p -> p == player;
			SigilWreaths.bring(server, SigilWreath.ECLIPSE);
			check(helper, !WreathCalls.raises(player), "nor while somebody has it");
			SigilWreaths.remember(server, SigilWreath.ECLIPSE, null);
			player.getInventory().setItem(3, new ItemStack(SigilWreaths.item(SigilWreath.MERCY)));
			check(helper, !WreathCalls.raises(player), "nor somebody who carries another");
			player.getInventory().clearContent();
			player.containerMenu.setCarried(new ItemStack(SigilWreaths.item(SigilWreath.MERCY)));
			check(helper, !WreathCalls.raises(player), "nor somebody moving another about on a screen");
			player.containerMenu.setCarried(ItemStack.EMPTY);

			// an injury still open since they were last left for dead: this death is the end, whatever dealt it
			player.setAttached(Mortality.SURVIVOR, true);
			player.setAttached(Mortality.WOKEN, 9);
			player.setAttached(Breaks.BROKEN, 1 << 2);
			check(helper, Mortality.openInjury(player), "the test should have them hurt");
			check(helper, (boolean) lets.invoke(null, player, player.damageSources().fellOutOfWorld()), "the void keeps whoever it takes");
			player.removeAttached(Mortality.FINAL);
			check(helper, SigilWreaths.available(server, SigilWreath.ECLIPSE), "so the wreath isn't spent on it");
			clearFate(player);

			// executed, by whatever: that's the end
			final Method executed = mortality.getDeclaredMethod("executed", LivingEntity.class, boolean.class), done = mortality.getDeclaredMethod("doneExecuting", LivingEntity.class);
			executed.setAccessible(true);
			done.setAccessible(true);
			executed.invoke(null, player, false);
			check(helper, (boolean) lets.invoke(null, player, blow) && SigilWreaths.available(server, SigilWreath.ECLIPSE), "nobody gets up from an execution");
			done.invoke(null, player);
			player.removeAttached(Mortality.FINAL);
			clearFate(player);

			// three bonds, one of them the amulet's; a dream of another; cut in two; and the bauble screen open
			final List<ItemStack> wears = new ArrayList<>(Baubles.worn(player));
			final ItemStack amulet = new ItemStack(BuiltInRegistries.ITEM.stream().filter(i -> !(i instanceof SigilWreathItem) && i instanceof BaubleItem
				&& Bonds.needs(new ItemStack(i)) && Baubles.fits(0, new ItemStack(i))).findFirst().orElseThrow());
			wears.set(0, amulet);
			Baubles.setWorn(player, wears);
			check(helper, Bonds.bond(player, amulet), "the amulet should bond");
			final List<Bonds.Bond> bonds = new ArrayList<>(Bonds.bonds(player));
			while (bonds.size() < Bonds.MOST) {
				bonds.add(new Bonds.Bond(UUID.randomUUID(), new ItemStack(Items.STICK)));
			}
			player.setAttached(Bonds.BONDS, List.copyOf(bonds));
			player.setAttached(WreathCalls.DREAMT, SigilWreath.MERCY.id);
			Dismember.halvedDown(player, blow);
			check(helper, Lodged.lodge(player, new ItemStack(Items.TRIDENT)), "the test should have a trident in them");
			player.openMenu(new SimpleMenuProvider((id, pack, who) -> ChestMenu.threeRows(id, pack), Component.literal("open")));
			player.setHealth(1.0F);
			check(helper, !(boolean) lets.invoke(null, player, blow), "they shouldn't die");
			check(helper, player.containerMenu == player.inventoryMenu, "whatever they had open should close");
			check(helper, !Dismember.halved(player), "they shouldn't bleed out of it after all");
			check(helper, Lodged.stuck(player).isEmpty() && !helper.getLevel().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(2.0), e -> e.getItem().is(Items.TRIDENT)).isEmpty(),
				"the trident that was in them should lie at their feet");
			check(helper, !player.hasAttached(WreathCalls.DREAMT), "Mercy shouldn't come to them now");
			check(helper, player.getInventory().contains(new ItemStack(amulet.getItem())) || player.getInventory().hasAnyMatching(s -> s.is(amulet.getItem())), "the amulet should be in their pack");
			check(helper, Bonds.bonds(player).size() == Bonds.MOST, "with three bonds still, not %s", Bonds.bonds(player).size());
			check(helper, !Mortality.waking(player) && !Mortality.isFinal(player) && !Downed.isDowned(player), "nor be left for dead: they're on their feet");
			check(helper, Math.abs(player.getHealth() - player.getMaxHealth() * 0.5F) < 0.1F && Breaks.unset(player) == 0, "whole, at half their health, not %s", player.getHealth());
			final ItemStack worn = SigilWreaths.worn(player, SigilWreath.ECLIPSE);
			check(helper, !worn.isEmpty() && Bonds.bonded(player, worn) && SigilWreaths.idOf(worn).equals(SigilWreaths.one(server, SigilWreath.ECLIPSE)), "with the one there is on them, and theirs");
			check(helper, !WreathCalls.raises(player), "and only the once");

			// a venom that runs its course is a last death as well
			player.getInventory().clearContent();
			player.removeAttached(Bonds.BONDS);
			Baubles.setWorn(player, List.of());
			SigilWreaths.remember(server, SigilWreath.ECLIPSE, null);
			player.setAttached(Afflictions.CARRIED, Map.of("venom", 0L));
			final Method succumb = mortality.getDeclaredMethod("succumb", ServerPlayer.class, Mortality.Cause.class);
			succumb.setAccessible(true);
			succumb.invoke(null, player, Mortality.Cause.VENOM);
			check(helper, player.isAlive() && !Mortality.isFinal(player) && !player.hasAttached(Afflictions.CARRIED), "they should be up, and the venom gone");
			check(helper, !SigilWreaths.worn(player, SigilWreath.ECLIPSE).isEmpty(), "with the wreath on");
		} finally {
			WreathCalls.answers = was;
			leave(player);
			SigilWreaths.remember(server, SigilWreath.ECLIPSE, null);
		}
		helper.succeed();
	}

	/** What a death weighed them as, forgotten. */
	private static void clearFate(final ServerPlayer player) throws ReflectiveOperationException {
		final Field fate = Class.forName("com.jaymospowers.core.wounds.Karma").getDeclaredField("FATE");
		fate.setAccessible(true);
		player.removeAttached((AttachmentType<?>) fate.get(null));
	}

	/** Somebody ready for it, sound asleep, dreams of it; and once only. */
	@GameTest(environment = DAY)
	public void itComesInTheirSleep(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		ready(player, SigilWreath.RESOLVE);
		helper.runAfterDelay(3, () -> {
			try {
				check(helper, !player.hasAttached(WreathCalls.DREAMT), "nobody dreams awake");
				player.setSleepingPos(player.blockPosition());
				final Field slept = Player.class.getDeclaredField("sleepCounter");
				slept.setAccessible(true);
				slept.setInt(player, 100);
				// (looked at in this same tick, before anything can wake them)
				WreathCalls.tick(helper.getLevel().getServer());
				check(helper, SigilWreath.RESOLVE.id.equals(player.getAttached(WreathCalls.DREAMT)), "they should have dreamt of Resolve, not %s (asleep %s, long enough %s, it calls %s)",
					player.getAttached(WreathCalls.DREAMT), player.isSleeping(), player.isSleepingLongEnough(), WreathCalls.calls(player));
				check(helper, WreathCalls.calls(player) == null, "and not be called twice");
			} catch (final ReflectiveOperationException e) {
				throw helper.assertionException(e.toString());
			}
		});
		helper.runAfterDelay(5, () -> {
			leave(player);
			helper.succeed();
		});
	}

	@GameTest(environment = DAY, skyAccess = true, maxTicks = 700)
	public void dreamtOfItComesAndIsTaken(final GameTestHelper helper) {
		final ServerLevel level = helper.getLevel();
		final MinecraftServer server = level.getServer();
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 2.0));
		ready(player, SigilWreath.HOPE);
		check(helper, WreathCalls.calls(player) == SigilWreath.HOPE, "Hope should call them");
		player.setAttached(WreathCalls.DREAMT, SigilWreath.HOPE.id);
		// while it's on its way no star holds it
		final Map<String, UUID> was = server.overworld().getAttached(SigilWreaths.OUT);
		for (final SigilWreath other : SigilWreath.values()) {
			SigilWreaths.remember(server, other, other == SigilWreath.HOPE ? null : UUID.randomUUID());
		}
		boolean held = false;
		for (int i = 0; i < 100; i++) {
			held |= SigilWreaths.fromStar(level, helper.absolutePos(new BlockPos(4, 2, 4)), level.getRandom());
		}
		if (was == null) {
			server.overworld().removeAttached(SigilWreaths.OUT);
		} else {
			server.overworld().setAttached(SigilWreaths.OUT, was);
		}
		check(helper, !held, "a star held the one on its way");
		helper.succeedWhen(() -> {
			final List<CallingWreath> come = near(helper, SigilWreath.HOPE);
			check(helper, !come.isEmpty() && come.get(0).waiting(), "it hangs before them");
			check(helper, SigilWreaths.available(server, SigilWreath.HOPE), "it isn't out in the world till it's taken");
			final CallingWreath it = come.get(0);
			check(helper, it.distanceTo(player) < 4.0F, "%s blocks off is out of reach", it.distanceTo(player));
			final ServerPlayer other = visitor(helper, new Vec3(6.0, 1.0, 4.0));
			final boolean theirs = it.interact(other, InteractionHand.MAIN_HAND, Vec3.ZERO) == InteractionResult.SUCCESS;
			leave(other);
			check(helper, !theirs && !it.isRemoved(), "nobody else can take it");
			check(helper, it.interact(player, InteractionHand.MAIN_HAND, Vec3.ZERO) == InteractionResult.SUCCESS && it.isRemoved(), "they can");
			final ItemStack stack = player.getMainHandItem();
			check(helper, stack.is(SigilWreaths.item(SigilWreath.HOPE)) && SigilWreaths.idOf(stack).equals(SigilWreaths.one(server, SigilWreath.HOPE)), "and have the one there is");
			check(helper, !player.hasAttached(WreathCalls.DREAMT) && WreathDeeds.count(player, SigilWreath.HOPE) == 0, "and its call is done");
			leave(player);
			SigilWreaths.remember(server, SigilWreath.HOPE, null);
		});
	}

	@GameTest(environment = DAY, skyAccess = true, maxTicks = 700)
	public void walkedAwayFromItGoes(final GameTestHelper helper) {
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 2.0));
		ready(player, SigilWreath.MERCY);
		player.setAttached(WreathCalls.DREAMT, SigilWreath.MERCY.id);
		final boolean[] walked = {false};
		helper.succeedWhen(() -> {
			if (!walked[0]) {
				final List<CallingWreath> come = near(helper, SigilWreath.MERCY);
				check(helper, !come.isEmpty() && come.get(0).waiting(), "it hangs before them");
				player.snapTo(player.getX(), player.getY() + CallingWreath.LEFT + 3.0, player.getZ(), 0.0F, 0.0F);
				player.setNoGravity(true);
				walked[0] = true;
			}
			check(helper, near(helper, SigilWreath.MERCY).isEmpty(), "it should go");
			check(helper, !player.hasAttached(WreathCalls.DREAMT) && WreathDeeds.count(player, SigilWreath.MERCY) == 0, "and start afresh with them");
			check(helper, SigilWreaths.available(helper.getLevel().getServer(), SigilWreath.MERCY), "and be nobody's");
			leave(player);
		});
	}

	@GameTest(environment = DAY)
	public void handedOverItMoves(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer giver = visitor(helper, new Vec3(3.0, 1.0, 4.0)), taker = visitor(helper, new Vec3(5.0, 1.0, 4.0));
		try {
			final ItemStack wreath = SigilWreaths.bring(server, SigilWreath.RESOLVE);
			final UUID id = SigilWreaths.idOf(wreath);
			giver.setItemInHand(InteractionHand.MAIN_HAND, wreath);
			for (int i = 0; i < 36; i++) {
				taker.getInventory().setItem(i, new ItemStack(Items.STICK, 64));
			}
			check(helper, !WreathCalls.handOver(giver, taker) && giver.getMainHandItem().is(SigilWreaths.item(SigilWreath.RESOLVE)), "with no room for it, it stays");
			taker.getInventory().clearContent();
			check(helper, WreathCalls.handOver(giver, taker), "it should go over");
			check(helper, giver.getInventory().isEmpty() && Bonds.bonds(giver).isEmpty(), "the giver should have nothing of it left");
			check(helper, taker.getMainHandItem().is(SigilWreaths.item(SigilWreath.RESOLVE)) && id.equals(SigilWreaths.idOf(taker.getMainHandItem())), "the taker should have the same one");
			check(helper, server.overworld().getAttached(WreathCalls.HOLDERS).get(SigilWreath.RESOLVE.id).who().equals(taker.getUUID()), "and be its holder");
			// the white one won't go to somebody who couldn't wear it
			giver.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SigilWreaths.item(SigilWreath.DAWN)));
			check(helper, !WreathCalls.handOver(giver, taker), "Dawn shouldn't go to one it refuses");
		} finally {
			leave(giver);
			leave(taker);
			SigilWreaths.remember(server, SigilWreath.RESOLVE, null);
		}
		helper.succeed();
	}

	@GameTest(environment = DAY)
	public void itLeavesWhoeverStaysAway(final GameTestHelper helper) {
		final MinecraftServer server = helper.getLevel().getServer();
		final ServerPlayer player = visitor(helper, new Vec3(4.0, 1.0, 4.0));
		try {
			final String id = SigilWreath.DEVOTION.id;
			final ItemStack wreath = SigilWreaths.bring(server, SigilWreath.DEVOTION);
			player.getInventory().setItem(5, wreath);
			WreathCalls.carried(player);
			final WreathCalls.Holder holder = server.overworld().getAttached(WreathCalls.HOLDERS).get(id);
			check(helper, holder != null && holder.who().equals(player.getUUID()) && holder.away() == 0, "whoever carries it holds it");
			WreathCalls.away(server, id, holder, 14 * WreathCalls.DAY - 1, 14);
			check(helper, !SigilWreaths.available(server, SigilWreath.DEVOTION), "a minute short of it, it's theirs yet");
			WreathCalls.away(server, id, holder, 100 * WreathCalls.DAY, 0);
			check(helper, !SigilWreaths.available(server, SigilWreath.DEVOTION), "with the rule at 0 it never leaves");
			WreathCalls.away(server, id, holder, 14 * WreathCalls.DAY, 14);
			check(helper, SigilWreaths.available(server, SigilWreath.DEVOTION) && !server.overworld().getAttached(WreathCalls.HOLDERS).containsKey(id), "after fourteen days it's gone from them");
			WreathCalls.carried(player);
			check(helper, player.getInventory().getItem(5).isEmpty(), "and out of their pack once they're back");
			check(helper, SigilWreaths.available(server, SigilWreath.DEVOTION), "without being taken for the one again");
		} finally {
			leave(player);
			SigilWreaths.remember(server, SigilWreath.DEVOTION, null);
		}
		helper.succeed();
	}
}
