package com.jaymospowers.wreaths;

import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.Bonds;
import com.mojang.authlib.GameProfile;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The eight sigil wreaths beside Azure Hope: each power does what it says to a foe and never to a friend, or the other way round, and the
 * great ones aren't held, moved or killed outright. The ranks and the pull of one wreath on another are here too.
 *
 * <p>The powers reach a long way, so each test plays out high in the air on a floor of its own, far over the others and out of their reach.
 */
public final class EightWreathTests {
	/** One test's place: its wearer, looking along +z, and everybody and everything it put in the world. */
	private static final class Stage {
		final GameTestHelper helper;
		final ServerLevel level;
		final Vec3 middle;
		final ServerPlayer player;
		final List<Entity> here = new ArrayList<>();
		final List<BlockPos> blocks = new ArrayList<>();

		Stage(final GameTestHelper helper, final int floor, final SigilWreath wreath) {
			this.helper = helper;
			this.level = helper.getLevel();
			this.middle = helper.absoluteVec(new Vec3(4.5, 1.0, 4.5)).add(0.0, 40.0 + 28.0 * floor, 0.0);
			this.player = this.wearer(wreath, Vec3.ZERO);
		}

		void check(final boolean ok, final String what, final Object... args) {
			if (!ok) {
				this.clear();
				throw this.helper.assertionException(what, args);
			}
		}

		void clear() {
			this.here.forEach(Entity::discard);
			for (final BlockPos pos : this.blocks) {
				this.level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
			}
		}

		void done() {
			this.clear();
			this.helper.succeed();
		}

		ServerPlayer wearer(final SigilWreath wreath, final Vec3 off) {
			final UUID id = UUID.randomUUID();
			final ServerPlayer made = FakePlayer.get(this.level, new GameProfile(id, "wreath" + id.toString().substring(0, 8)));
			made.setGameMode(GameType.SURVIVAL);
			made.snapTo(this.middle.x + off.x, this.middle.y + off.y, this.middle.z + off.z, 0.0F, 0.0F);
			this.level.addNewPlayer(made);
			this.here.add(made);
			final List<ItemStack> worn = new ArrayList<>(Baubles.worn(made));
			worn.set(0, new ItemStack(SigilWreaths.item(wreath)));
			Baubles.setWorn(made, worn);
			Bonds.rest(made);
			return made;
		}

		<T extends Mob> T mob(final EntityType<T> type, final double x, final double y, final double z) {
			final T mob = type.create(this.level, EntitySpawnReason.MOB_SUMMONED);
			mob.snapTo(this.middle.x + x, this.middle.y + y, this.middle.z + z, 0.0F, 0.0F);
			mob.removeFreeWill();
			mob.setNoGravity(true);
			this.level.addFreshEntity(mob);
			this.here.add(mob);
			return mob;
		}

		/** The wearer's own wolf, hurt. */
		Wolf wolf(final double x, final double y, final double z) {
			final Wolf wolf = this.mob(EntityTypes.WOLF, x, y, z);
			wolf.tame(this.player);
			wolf.setHealth(4.0F);
			return wolf;
		}

		ItemEntity item(final double x, final double z) {
			final ItemEntity item = new ItemEntity(this.level, this.middle.x + x, this.middle.y, this.middle.z + z, new ItemStack(Items.DIAMOND));
			item.setNoGravity(true);
			item.setDeltaMovement(Vec3.ZERO);
			this.level.addFreshEntity(item);
			this.here.add(item);
			return item;
		}

		void set(final int x, final int y, final int z, final BlockState state) {
			final BlockPos pos = BlockPos.containing(this.middle).offset(x, y, z);
			this.level.setBlockAndUpdate(pos, state);
			this.blocks.add(pos);
		}

		boolean cast(final String move) {
			return SigilWreaths.cast(this.player, move);
		}

		int charge() {
			return SigilWreaths.charge(Baubles.worn(this.player).get(0));
		}

		void spend(final int charge) {
			SigilWreaths.addCharge(Baubles.worn(this.player).get(0), -charge);
		}
	}

	private static void whole(final LivingEntity... bodies) {
		for (final LivingEntity body : bodies) {
			body.damageCooldownTime = 0;
			body.setHealth(body.getMaxHealth());
			body.clearFire();
			body.setDeltaMovement(Vec3.ZERO);
		}
	}

	private static boolean hurt(final LivingEntity body) {
		return body.getHealth() < body.getMaxHealth();
	}

	private static Arrow shot(final Stage on, final LivingEntity by, final Vec3 off, final Vec3 way) {
		final Arrow arrow = new Arrow(on.level, by, new ItemStack(Items.ARROW), null);
		arrow.setPos(on.middle.add(off));
		arrow.setDeltaMovement(way);
		on.level.addFreshEntity(arrow);
		on.here.add(arrow);
		return arrow;
	}

	@GameTest
	public void everyWreathIsWholeAndItsOwn(final GameTestHelper helper) {
		final List<String> all = new ArrayList<>();
		for (final SigilWreath wreath : SigilWreath.values()) {
			if (SigilWreaths.item(wreath) == null || !Baubles.fits(0, new ItemStack(SigilWreaths.item(wreath)))) {
				throw helper.assertionException("%s should be a wreath for the amulet slot", wreath);
			}
		}
		final Stage on = new Stage(helper, 0, SigilWreath.RESOLVE);
		for (final SigilWreath wreath : SigilWreath.values()) {
			if (wreath == SigilWreath.DAWN) {
				continue;
			}
			final ServerPlayer wearer = on.wearer(wreath, new Vec3(0.0, 0.0, 1.0));
			final List<String> moves = SigilWreaths.moves(wearer);
			on.check(moves.size() == (wreath == SigilWreath.ECLIPSE ? 7 : 6), "%s puts %s on the bar", wreath, moves);
			for (final String move : moves) {
				on.check(SigilWreaths.owns(move) && move.startsWith("wreath_"), "%s should be a wreath's own", move);
				on.check(move.equals(WreathSuit.MOVE) || move.equals(WreathBeam.MOVE) || !all.contains(move), "two wreaths have %s", move);
				all.add(move);
			}
			wearer.discard();
		}
		on.done();
	}

	@GameTest
	public void resolveStands(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 1, SigilWreath.RESOLVE);
		on.player.setAirSupply(20);
		SigilWreaths.passive(on.player, 1);
		on.check(on.player.getAirSupply() == 20, "out of the water it should do nothing for their breath");
		on.set(0, 1, 0, Blocks.WATER.defaultBlockState());
		SigilWreaths.passive(on.player, 1);
		on.check(on.player.getAirSupply() == on.player.getMaxAirSupply() && on.charge() == SigilWreaths.CAPACITY - SigilWreaths.BREATH_COST, "under water it should give them breath, for a little charge");
		on.set(0, 1, 0, Blocks.AIR.defaultBlockState());
		on.spend(-SigilWreaths.BREATH_COST);
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		final Wolf wolf = on.wolf(0.6, 0.0, 3.0);
		on.player.addEffect(new MobEffectInstance(MobEffects.POISON, 400));
		on.player.addEffect(new MobEffectInstance(MobEffects.SPEED, 400));
		on.check(on.cast(ResolveWreath.STEADFAST), "Steadfast should go");
		on.check(!on.player.hasEffect(MobEffects.POISON) && on.player.hasEffect(MobEffects.SPEED) && on.player.hasEffect(MobEffects.RESISTANCE), "it should take off only what's bad, and harden");
		on.check(on.charge() == SigilWreaths.CAPACITY - 23, "30 less a quarter is 23, not %s", SigilWreaths.CAPACITY - on.charge());
		on.check(on.cast(ResolveWreath.BLAST) && hurt(husk) && husk.getDeltaMovement().z > 0.5, "the blast should hurt a husk and throw it back: %s", husk.getDeltaMovement());
		on.check(wolf.getHealth() == 4.0F && wolf.getDeltaMovement().z < 0.1, "and pass your wolf by");
		whole(husk);
		on.check(on.cast(ResolveWreath.SLAM) && hurt(husk) && husk.getDeltaMovement().y > 0.4, "the slam should hurt it and throw it up: %s", husk.getDeltaMovement());
		on.check(wolf.getHealth() == 4.0F, "never your wolf");
		husk.snapTo(on.middle.x, on.middle.y, on.middle.z + 12.0);
		on.check(on.cast(ResolveWreath.AEGIS) && wolf.hasEffect(MobEffects.RESISTANCE) && !husk.hasEffect(MobEffects.RESISTANCE), "an Aegis should cover your side");
		final Arrow theirs = shot(on, husk, new Vec3(0.0, 1.0, 5.0), new Vec3(0.0, 0.0, -1.0)), ours = shot(on, wolf, new Vec3(1.0, 1.0, 5.0), new Vec3(0.0, 0.0, 1.0));
		ResolveWreath.tick();
		on.check(theirs.isRemoved() && !ours.isRemoved(), "a foe's shot should break on it, and a friend's fly on");
		on.done();
	}

	@GameTest
	public void wrathBurnsFoesOnly(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 2, SigilWreath.WRATH);
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 1.6);
		final Wolf wolf = on.wolf(1.2, 0.0, 0.6);
		SigilWreaths.passive(on.player, 1);
		on.check(!on.player.hasEffect(MobEffects.STRENGTH), "whole, they're no stronger");
		on.player.setHealth(on.player.getMaxHealth() * 0.5F);
		SigilWreaths.passive(on.player, 1);
		on.check(on.player.hasEffect(MobEffects.STRENGTH) && on.player.getEffect(MobEffects.STRENGTH).getAmplifier() == 0, "hurt, they should be stronger");
		on.player.setHealth(on.player.getMaxHealth() * 0.2F);
		SigilWreaths.passive(on.player, 1);
		on.check(on.player.getEffect(MobEffects.STRENGTH).getAmplifier() == 1, "nearly gone, stronger still");
		for (final String move : List.of(WrathWreath.PLASMA, WrathWreath.ERUPTION, WrathWreath.BURST, WrathWreath.CHARGE)) {
			whole(husk);
			husk.snapTo(on.middle.x, on.middle.y, on.middle.z + 1.6);
			on.check(on.cast(move), "%s should go", move);
			WrathWreath.tick();
			on.check(hurt(husk) && husk.isOnFire(), "%s should burn a husk", move);
			on.check(wolf.getHealth() == 4.0F && !wolf.isOnFire(), "%s shouldn't touch your wolf", move);
		}
		on.done();
	}

	@GameTest
	public void dreadHoldsAndDrivesOff(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 3, SigilWreath.DREAD);
		on.check(!on.cast(DreadWreath.TERROR) && on.charge() == SigilWreaths.CAPACITY, "with nobody to frighten it shouldn't go or cost");
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		final Wolf wolf = on.wolf(2.0, 0.0, 2.0);
		on.check(on.cast(DreadWreath.CAGE) && WreathHolds.is(husk, WreathHolds.Kind.CAGE), "the husk should be caged");
		husk.setPos(husk.position().add(1.0, 0.0, 0.0));
		WreathHolds.tick(husk);
		on.check(husk.getDeltaMovement().x < -0.3, "one who steps out should be drawn back: %s", husk.getDeltaMovement());
		husk.snapTo(on.middle.x, on.middle.y, on.middle.z + 6.0);
		on.check(on.cast(DreadWreath.SPIKES) && hurt(husk), "spikes should hurt it");
		whole(husk);
		on.check(on.cast(DreadWreath.SEAR) && hurt(husk) && husk.isOnFire() && husk.hasEffect(MobEffects.WEAKNESS), "the bolt should burn and weaken it");
		on.check(WreathHolds.harmless(husk), "and set it running");
		husk.setTarget(on.player);
		on.check(husk.getTarget() == null, "one running shouldn't be set on anybody");
		on.check(on.cast(DreadWreath.TERROR), "Terror should go");
		on.check(!wolf.hasEffect(MobEffects.WEAKNESS) && !WreathHolds.harmless(wolf) && wolf.getHealth() == 4.0F, "your wolf shouldn't mind any of it");
		husk.discard();
		final Mob elder = on.mob(EntityTypes.ELDER_GUARDIAN, 0.0, 0.0, 6.0);
		on.check(on.cast(DreadWreath.CAGE) && !WreathHolds.is(elder, WreathHolds.Kind.CAGE) && elder.hasEffect(MobEffects.SLOWNESS), "one of the great ones should only be slowed");
		on.check(on.cast(DreadWreath.TERROR) && !WreathHolds.harmless(elder), "and not run");
		on.done();
	}

	@GameTest
	public void avariceTakesOnlyWhatItMay(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 4, SigilWreath.AVARICE);
		final ServerPlayer other = on.wearer(SigilWreath.DREAD, new Vec3(-12.0, 0.0, -2.0));
		final ItemEntity free = on.item(8.0, 0.0), thrown = on.item(0.0, -8.0), theirs = on.item(-10.0, 0.0);
		thrown.setThrower(other);
		AvariceWreath.died(other);
		on.check(on.cast(AvariceWreath.COVET), "Covet should go");
		on.check(free.distanceTo(on.player) < 1.0F, "what's nobody's should come");
		on.check(thrown.distanceTo(on.player) > 6.0F && theirs.distanceTo(on.player) > 8.0F, "not what another threw down, nor what lies where they died");
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		husk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
		on.check(on.cast(AvariceWreath.PLUNDER) && hurt(husk) && husk.getMainHandItem().isEmpty() && on.player.getInventory().contains(new ItemStack(Items.IRON_SWORD)), "Plunder should hurt it and take its sword");
		husk.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE_SWORD));
		whole(husk);
		// (the blow may knock it out of its hand, as any can: it just isn't the player's)
		on.check(on.cast(AvariceWreath.PLUNDER) && !on.player.getInventory().contains(new ItemStack(Items.STONE_SWORD)), "but only once");
		whole(husk);
		on.check(on.cast(AvariceWreath.GRASP) && husk.getDeltaMovement().z < -0.5, "Grasp should haul it in: %s", husk.getDeltaMovement());
		on.check(on.cast(AvariceWreath.HOARD) && WreathAllies.count(on.player, SigilWreath.AVARICE) == 2, "two echoes should come");
		final Wolf wolf = on.wolf(2.0, 0.0, 2.0);
		for (final Mob echo : on.level.getEntitiesOfClass(Mob.class, on.player.getBoundingBox().inflate(6.0), e -> WreathAllies.follows(e, on.player))) {
			on.here.add(echo);
			on.check(WreathWork.friend(on.player, echo) && WreathAllies.spares(echo, on.player) && WreathAllies.spares(echo, wolf) && !WreathAllies.spares(echo, husk), "an echo should fight for them and not against");
			echo.setTarget(on.player);
			on.check(echo.getTarget() == null, "it can't be set on its own wearer");
		}
		on.check(on.cast(AvariceWreath.HOARD) && WreathAllies.count(on.player, SigilWreath.AVARICE) == 2, "called again, the first two should go");
		for (final Mob echo : on.level.getEntitiesOfClass(Mob.class, on.player.getBoundingBox().inflate(6.0), e -> WreathAllies.follows(e, on.player))) {
			on.here.add(echo);
		}
		Baubles.setWorn(on.player, List.of());
		WreathAllies.tick(on.player);
		on.check(WreathAllies.count(on.player, SigilWreath.AVARICE) == 0, "and with the wreath off, both");
		on.done();
	}

	@GameTest(maxTicks = 200)
	public void mercyGetsToPeople(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 5, SigilWreath.MERCY);
		for (int x = -1; x <= 1; x++) {
			for (int y = 0; y <= 3; y++) {
				on.set(x, y, 10, Blocks.STONE.defaultBlockState());
			}
		}
		on.check(on.cast(MercyWreath.BLINK), "Blink should go");
		final double went = on.player.getZ() - on.middle.z;
		on.check(went > 6.0 && went < 9.6 && on.level.noCollision(on.player), "it should stop short of a wall, clear of it: %s", went);
		on.player.snapTo(on.middle.x, on.middle.y, on.middle.z, 0.0F, 0.0F);
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		on.check(on.cast(MercyWreath.EXCHANGE), "Exchange should go");
		on.check(Math.abs(on.player.getZ() - on.middle.z - 6.0) < 0.1 && Math.abs(husk.getZ() - on.middle.z) < 0.1, "they should have changed places");
		on.player.snapTo(on.middle.x, on.middle.y, on.middle.z, 180.0F, 0.0F);
		husk.discard();
		on.check(!on.cast(MercyWreath.RESCUE) && !on.cast(MercyWreath.SOLACE), "nobody is hurt, so neither should go");
		final Mob cow = on.mob(EntityTypes.COW, 5.0, 0.0, 0.0);
		cow.setHealth(1.0F);
		final Wolf wolf = on.wolf(-9.0, 0.0, 0.0);
		on.check(on.cast(MercyWreath.RESCUE) && wolf.distanceTo(on.player) < 2.5F && wolf.getHealth() == Math.min(wolf.getMaxHealth(), 12.0F), "the wolf should be brought and mended: %s off, %s", wolf.distanceTo(on.player), wolf.getHealth());
		on.check(cow.getHealth() == 1.0F && cow.distanceTo(on.player) > 4.0F, "somebody's cow shouldn't");
		wolf.setHealth(wolf.getMaxHealth());
		on.player.setHealth(5.0F);
		on.check(on.cast(MercyWreath.SOLACE) && on.player.getHealth() == 15.0F, "Solace should mend them to 15, not %s", on.player.getHealth());
		// a lit beacon fills it
		on.set(0, 0, 3, Blocks.BEACON.defaultBlockState());
		on.spend(500);
		final int was = on.charge();
		SigilWreaths.passive(on.player, 1);
		on.check(on.charge() == was, "a beacon that isn't lit shouldn't fill it");
		for (int x = -1; x <= 1; x++) {
			for (int z = 2; z <= 4; z++) {
				on.set(x, -1, z, Blocks.IRON_BLOCK.defaultBlockState());
			}
		}
		final int[] ticks = {0};
		helper.onEachTick(() -> {
			if (ticks[0] < 0) {
				return;
			}
			SigilWreaths.passive(on.player, 1);
			if (on.charge() > was) {
				ticks[0] = -1;
				on.done();
			} else {
				on.check(++ticks[0] < 170, "a lit one should");
			}
		});
	}

	@GameTest
	public void devotionKeeps(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 6, SigilWreath.DEVOTION);
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		final Wolf wolf = on.wolf(2.0, 0.0, 1.0);
		SigilWreaths.passive(on.player, DevotionWreath.PASSIVE_EVERY);
		on.check(wolf.getHealth() == 5.0F && wolf.hasEffect(MobEffects.STRENGTH) && !on.player.hasEffect(MobEffects.STRENGTH), "your wolf should mend and hit harder, and not you");
		on.check(on.cast(DevotionWreath.CRYSTAL) && WreathHolds.is(husk, WreathHolds.Kind.CRYSTAL), "the husk should be shut in");
		on.check(!husk.hurtServer(on.level, on.level.damageSources().magic(), 5.0F) && !hurt(husk), "nothing should reach it");
		on.check(!wolf.hurtServer(on.level, on.level.damageSources().mobAttack(husk), 3.0F), "nor it anybody");
		husk.damageCooldownTime = 0;
		husk.hurtServer(on.level, on.level.damageSources().magic(), 30.0F);
		on.check(!WreathHolds.is(husk, WreathHolds.Kind.CRYSTAL) && !hurt(husk), "struck enough, the crystal should break, and the husk not");
		on.check(on.cast(DevotionWreath.DEVOTION) && on.cast(DevotionWreath.EMBRACE), "both should go");
		on.check(wolf.hasEffect(MobEffects.RESISTANCE) && wolf.hasEffect(MobEffects.REGENERATION) && on.player.hasEffect(MobEffects.RESISTANCE), "your side should have both");
		on.check(!husk.hasEffect(MobEffects.RESISTANCE) && !husk.hasEffect(MobEffects.REGENERATION), "a husk neither");
		on.check(on.cast(DevotionWreath.ENTHRALL) && WreathWork.friend(on.player, husk), "the husk should come over");
		husk.setTarget(on.player);
		on.check(husk.getTarget() == null, "and not be set on them");
		husk.discard();
		final Mob villager = on.mob(EntityTypes.VILLAGER, 0.0, 0.0, 6.0);
		on.check(!on.cast(DevotionWreath.ENTHRALL), "a villager can't be enthralled");
		villager.discard();
		on.mob(EntityTypes.WITHER, 0.0, 0.0, 4.0);
		on.check(!on.cast(DevotionWreath.ENTHRALL) && !on.cast(DevotionWreath.CRYSTAL), "nor one of the great ones, nor shut in");
		on.done();
	}

	@GameTest
	public void eclipseTakesLife(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 7, SigilWreath.ECLIPSE);
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		final Wolf wolf = on.wolf(2.0, 0.0, 1.0);
		on.player.addEffect(new MobEffectInstance(MobEffects.WITHER, 400));
		SigilWreaths.passive(on.player, 1);
		on.check(!on.player.hasEffect(MobEffects.WITHER), "nothing should wither them");
		on.player.setHealth(5.0F);
		on.check(on.cast(EclipseWreath.DRAIN) && husk.getHealth() == 12.0F && on.player.getHealth() == 9.0F, "Drain should take 8 and give 4: %s, %s", husk.getHealth(), on.player.getHealth());
		whole(husk);
		on.check(on.cast(EclipseWreath.HARVEST) && husk.getHealth() == 14.0F && on.player.getHealth() == 12.0F, "Harvest should take 6 and give 3: %s, %s", husk.getHealth(), on.player.getHealth());
		on.check(on.cast(EclipseWreath.DARK) && husk.hasEffect(MobEffects.WITHER), "The Long Dark should wither a husk");
		on.check(wolf.getHealth() == 4.0F && !wolf.hasEffect(MobEffects.WITHER), "none of it your wolf");
		whole(husk);
		on.check(on.cast(EclipseWreath.REAP) && husk.isAlive() && hurt(husk), "Reap should only wound one who's whole");
		on.spend(-SigilWreaths.CAPACITY);
		whole(husk);
		husk.setHealth(4.0F);
		on.check(on.cast(EclipseWreath.REAP) && !husk.isAlive(), "and end one who's nearly gone");
		husk.discard();
		final Mob wither = on.mob(EntityTypes.WITHER, 0.0, 0.0, 6.0);
		wither.setHealth(60.0F);
		on.check(on.cast(EclipseWreath.REAP) && wither.isAlive() && wither.getHealth() > 40.0F, "one of the great ones should only take the blow");
		wither.discard();
		on.check(on.cast(EclipseWreath.RISE) && WreathAllies.count(on.player, SigilWreath.ECLIPSE) == 3, "three of the dead should rise");
		Baubles.setWorn(on.player, List.of());
		WreathAllies.tick(on.player);
		on.check(WreathAllies.count(on.player, SigilWreath.ECLIPSE) == 0, "and lie down again with the wreath off");
		on.done();
	}

	private static void bearSeven(final ServerPlayer player) {
		for (final SigilWreath wreath : WreathRanks.SEVEN) {
			WreathRanks.worn(player, wreath, 10);
		}
	}

	@GameTest
	public void dawnWantsTheSevenAndTurnsDeathAway(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 8, SigilWreath.DAWN);
		on.check(SigilWreaths.moves(on.player).isEmpty() && !on.cast(DawnWreath.LIFE), "it should do nothing for somebody who hasn't borne the seven");
		on.check(!DawnWreath.saves(on.player, on.level.damageSources().generic()), "nor save them");
		bearSeven(on.player);
		on.check(SigilWreaths.moves(on.player).size() == 7, "and wake for one who has");
		on.check(!on.cast(DawnWreath.LIFE), "with nobody hurt and nothing to burn Life shouldn't go");
		final Mob husk = on.mob(EntityTypes.HUSK, 0.0, 0.0, 6.0);
		final Cow cow = on.mob(EntityTypes.COW, -5.0, 0.0, 0.0);
		cow.setHealth(2.0F);
		final Wolf wolf = on.wolf(2.0, 0.0, 1.0);
		wolf.setHealth(1.0F);
		on.check(on.cast(DawnWreath.LIFE) && wolf.getHealth() == 7.0F && hurt(husk) && cow.getHealth() == 2.0F, "Life should mend your wolf, burn a husk, and let a cow be");
		whole(husk);
		wolf.setHealth(wolf.getMaxHealth());
		on.check(on.cast(DawnWreath.RADIANCE) && hurt(husk), "Radiance should burn it too");
		whole(husk);
		on.check(on.cast(DawnWreath.PURGE) && hurt(husk), "so should Purge");
		whole(husk);
		on.set(3, -1, 2, Blocks.FARMLAND.defaultBlockState());
		on.set(3, 0, 2, Blocks.WHEAT.defaultBlockState());
		final BlockPos crop = BlockPos.containing(on.middle).offset(3, 0, 2);
		on.check(on.cast(DawnWreath.BLOOM) && on.level.getBlockState(crop).is(Blocks.WHEAT) && on.level.getBlockState(crop).getValue(CropBlock.AGE) > 0, "Bloom should grow wheat: %s", on.level.getBlockState(crop));
		on.check(cow.getHealth() == cow.getMaxHealth() && cow.isInLove(), "and mend the cow");
		wolf.setHealth(1.0F);
		on.check(on.cast(DawnWreath.FIRST) && wolf.getHealth() == wolf.getMaxHealth() && wolf.hasEffect(MobEffects.RESISTANCE), "The First Dawn should make your wolf whole");
		on.check(!husk.isAlive() || WreathHolds.is(husk, WreathHolds.Kind.CALM), "and calm a husk");
		on.spend(on.charge() - DawnWreath.SAVE_COST);
		on.player.setHealth(1.0F);
		on.check(DawnWreath.saves(on.player, on.level.damageSources().generic()) && on.player.getHealth() == on.player.getMaxHealth() * DawnWreath.SAVE_HEALTH && on.charge() == 0, "it should turn a death away, for its charge");
		on.check(!DawnWreath.saves(on.player, on.level.damageSources().generic()), "and not with none left");
		on.done();
	}

	@GameTest
	public void theyCanBeDrainedDry(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 10, SigilWreath.ECLIPSE);
		final Vec3 to = on.middle.add(0.0, 1.0, 6.0);
		on.check(SigilWreaths.drained(on.player, 80, to) == 80 && on.charge() == SigilWreaths.CAPACITY - 80, "80 should go out of it, to %s", on.charge());
		on.spend(on.charge() - 90);
		on.check(on.cast(WreathSuit.MOVE) && WreathSuit.on(on.player) && on.charge() == 90 - WreathSuit.CALL_COST, "its suit should come");
		on.check(SigilWreaths.drained(on.player, 40, to) == 40 && WreathSuit.on(on.player), "and stay while there's charge");
		on.check(SigilWreaths.drained(on.player, 80, to) == 30 && on.charge() == 0 && !WreathSuit.on(on.player), "and go back as it runs dry");
		on.check(SigilWreaths.drained(on.player, 80, to) == 0, "with nothing more to take");
		on.spend(-SigilWreaths.CAPACITY);
		on.player.setGameMode(GameType.CREATIVE);
		on.check(SigilWreaths.drained(on.player, 80, to) == 0 && on.charge() == SigilWreaths.CAPACITY, "nor anything from a creative player");
		on.done();
	}

	@GameTest
	public void theyKnowTheirWearersAndEachOther(final GameTestHelper helper) {
		final Stage on = new Stage(helper, 9, SigilWreath.ECLIPSE);
		on.check(WreathRanks.rank(on.player, SigilWreath.ECLIPSE) == 0 && SigilWreaths.strength(on.player) == 1.0F, "new, it should be plain");
		SigilWreaths.passive(on.player, SigilWreaths.COUNT_EVERY);
		on.check(on.player.getAttachedOrElse(WreathRanks.BORNE, new HashMap<>()).equals(Map.of(SigilWreath.ECLIPSE.id, SigilWreaths.COUNT_EVERY / 20)), "the time worn should be counted");
		WreathRanks.worn(on.player, SigilWreath.ECLIPSE, 1200 * 60);
		on.check(WreathRanks.rank(on.player, SigilWreath.ECLIPSE) == 4 && WreathRanks.rank(on.player, SigilWreath.WRATH) == 0, "twenty hours should make the last rank, with that wreath alone");
		on.check(SigilWreaths.strength(on.player) > 1.2F && SigilWreaths.price(on.player, SigilWreath.ECLIPSE, 100) == 80, "stronger, and cheaper: %s, %s", SigilWreaths.strength(on.player), SigilWreaths.price(on.player, SigilWreath.ECLIPSE, 100));
		final float alone = SigilWreaths.strength(on.player);
		final ServerPlayer dawn = on.wearer(SigilWreath.DAWN, new Vec3(6.0, 0.0, 0.0));
		on.check(SigilWreaths.strength(on.player) == alone, "one it does nothing for shouldn't weigh on others");
		bearSeven(dawn);
		on.check(SigilWreaths.strength(on.player) == alone * WreathRanks.HALVED && SigilWreaths.strength(dawn) == WreathRanks.HALVED, "Dawn and Eclipse should halve each other");
		dawn.setPos(on.middle.add(20.0, 0.0, 0.0));
		on.check(SigilWreaths.strength(on.player) == alone, "but not from afar");
		final ServerPlayer wrath = on.wearer(SigilWreath.WRATH, new Vec3(0.0, 0.0, 5.0));
		final ItemStack worn = Baubles.worn(wrath).get(0);
		on.check(SigilWreaths.strength(wrath) == 1.0F && !SigilWreaths.loosened(wrath, worn), "Wrath should burn as it is, and cling");
		on.wearer(SigilWreath.HOPE, new Vec3(0.0, 0.0, 8.0));
		on.check(SigilWreaths.strength(wrath) == WreathRanks.COOLED && SigilWreaths.loosened(wrath, worn), "with Hope near it should cool and let go");
		on.done();
	}
}
