package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.BodyWeapons;
import com.jaymospowers.armory.OldAgeArms;
import com.jaymospowers.armory.ThrownWeapon;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.ground.FirstTools;
import com.jaymospowers.ground.GroundRocks;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the Solmeri wear and carry. Andy (2026-12-25): "I dont think Solmeri have a loadout yet. They obviously dont NEED weapons,
 * but they do opt for polearms and javelins to extend their reach, and they can throw weapons like bullets, so javelins and rocks
 * become a primary combat option for their race." His picks (2026-12-26):
 * <ul>
 * <li><b>Ordinary folk</b> hold nothing and wear no armour: they throw rocks. <b>Warriors</b> (and the scouts) hold a polearm, with
 * three javelins on the back ({@link #hang}) and a bronze muscle cuirass over the uniform, their golden arms bare. The <b>ruler</b>
 * holds a glaive and wears a gold laurel. Children carry nothing. The cuirass and laurel are Kingdoms' ({@code ZFighterFolk#solmeriArmour}).</li>
 * <li><b>"Everything is limited"</b> ({@link Stock}): {@link #ROCKS} rocks and three javelins each. A rock that lies whole where it
 * fell and a javelin standing in the ground are taken up again in passing, and javelins are gone back for when the fight is over
 * ({@link #fetch}). Fresh rocks are gathered after {@link #GATHERS} with nobody to fight; javelins that are lost are replaced from
 * the racks at home, or a day later anywhere else.</li>
 * </ul>
 * Those already in the world are dressed the next time they are near a player ({@link #keep}). The people of a story who are led by
 * it ({@link #plain}) are left as it dresses them.
 */
public final class SolmereGear {
	// ---- tuning (by standing: ordinary, warrior, ruler, child) ----
	static final int[] ROCKS = {6, 6, 8, 0}, JAVELINS = {0, 3, 0, 0};
	/** How much further a polearm in hand reaches than a fist (blocks). */
	static final double POLE_REACH = 1.4;
	/** With nobody to fight for this long (ticks) their rocks are full again; their javelins at home; and anywhere else. */
	static final long GATHERS = 600L, RACKS = 1200L, RESUPPLIED = 24000L;
	/** They take up what lies within this of them in passing, and go back this far for a javelin once the fight is over (blocks). */
	static final double TAKES = 3.0, FETCHES = 32.0;
	static final int LOOK_EVERY = 20;
	/** One warrior in this many holds an iron glaive; the rest a leaf-bladed spear. */
	static final int GLAIVES = 3;

	/** What one of them has left to throw, and since when they have had nobody to fight (game time). */
	record Stock(int rocks, int javelins, long calm) {
		static final Codec<Stock> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("rocks").forGetter(Stock::rocks), Codec.INT.fieldOf("javelins").forGetter(Stock::javelins),
			Codec.LONG.fieldOf("calm").forGetter(Stock::calm)).apply(i, Stock::new));
	}

	static final AttachmentType<Stock> STOCK = AttachmentRegistry.create(JaymosPowers.id("solmeri_stock"), builder -> builder.persistent(Stock.CODEC));
	/** On one of them: the standing they were last dressed for. */
	static final AttachmentType<Integer> DRESSED = AttachmentRegistry.create(JaymosPowers.id("solmeri_dressed"), builder -> builder.persistent(Codec.INT));

	private static @Nullable Method armour;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				armour = Class.forName("com.jaymoskingdoms.ZFighterFolk").getMethod("solmeriArmour", LivingEntity.class, int.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				// (an older Kingdoms: they go without)
				armour = null;
			}
		}
	}

	private SolmereGear() {
	}

	// ---- who carries what -------------------------------------------------------------------------------------------------

	/** Their javelin: the bronze leaf-bladed spear, balanced to throw. */
	static ItemStack javelin() {
		return new ItemStack(OldAgeArms.BRONZE_LEAF_SPEAR);
	}

	static ItemStack rock() {
		return new ItemStack(GroundRocks.ROCKS.get(GroundRocks.Variant.STONE).asItem());
	}

	/** Whether {@code stack} is one of the polearms they are given. */
	private static boolean polearm(ItemStack stack) {
		return stack.is(OldAgeArms.LEAF_SPEAR) || stack.is(armory("iron_glaive")) || stack.is(armory("golden_glaive"));
	}

	private static Item armory(String id) {
		return BuiltInRegistries.ITEM.getValue(JaymosPowers.id(id));
	}

	private static ItemStack polearm(PathfinderMob mob, int standing) {
		return switch (standing) {
			case Solmeri.WARRIOR -> Math.floorMod(mob.getUUID().hashCode(), GLAIVES) == 0 ? new ItemStack(armory("iron_glaive")) : new ItemStack(OldAgeArms.LEAF_SPEAR);
			case Solmeri.RULER -> new ItemStack(armory("golden_glaive"));
			default -> ItemStack.EMPTY;
		};
	}

	/** One of a story's people, dressed by it and not by this class. */
	private static boolean plain(PathfinderMob mob) {
		return SolmereBell.is(mob) || SolmereChild.is(mob) || SolmereCameDown.is(mob);
	}

	/** How much further {@code mob} reaches than its fists: one of the Solmeri with a polearm in hand. */
	public static double reach(LivingEntity mob) {
		return Solmeri.is(mob) && polearm(mob.getMainHandItem()) ? POLE_REACH : 0.0;
	}

	/** On each of their steps: dressed for their standing, and what lies at their feet taken up. */
	static void keep(ServerLevel level, PathfinderMob mob) {
		int standing = Solmeri.standing(mob);
		if (plain(mob)) {
			return;
		}
		Integer was = mob.getAttached(DRESSED);
		if (was == null || was != standing) {
			dress(mob, standing);
			mob.setAttached(DRESSED, standing);
		}
		if (!SolmereThrows.winding(mob) && ours(mob.getOffhandItem())) {
			// (the server stopped with it drawn back)
			mob.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		if ((mob.tickCount + mob.getId()) % LOOK_EVERY < Solmeri.STEP && lacks(mob)) {
			take(level, mob);
		}
	}

	private static void dress(PathfinderMob mob, int standing) {
		ItemStack held = mob.getMainHandItem();
		if (held.isEmpty() || polearm(held)) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, polearm(mob, standing));
		}
		if (armour != null) {
			try {
				armour.invoke(null, mob, standing);
			} catch (ReflectiveOperationException | RuntimeException e) {
				JaymosPowers.LOGGER.warn("One of the Solmeri couldn't be armoured", e);
				armour = null;
			}
		}
		stock(mob, new Stock(ROCKS[standing], JAVELINS[standing], 0L));
	}

	// ---- what they have left ------------------------------------------------------------------------------------------------

	static Stock stock(LivingEntity mob) {
		int standing = Solmeri.standing(mob);
		Stock stock = mob.getAttached(STOCK);
		// (a story's people, and the Farwatch's, were never dressed: rocks, and no javelins)
		return stock == null ? new Stock(ROCKS[standing], 0, 0L) : stock;
	}

	private static void stock(LivingEntity mob, Stock stock) {
		Stock was = mob.getAttached(STOCK);
		mob.setAttached(STOCK, stock);
		if (was == null || was.javelins() != stock.javelins()) {
			hang(mob, stock.javelins());
		}
	}

	private static boolean lacks(LivingEntity mob) {
		int standing = Solmeri.standing(mob);
		Stock stock = stock(mob);
		return stock.rocks() < ROCKS[standing] || mob.hasAttached(DRESSED) && stock.javelins() < JAVELINS[standing];
	}

	/** One rock or javelin is in their hand, or ({@code by} 1) back where it was. */
	static void count(LivingEntity mob, boolean javelin, int by) {
		Stock s = stock(mob);
		stock(mob, new Stock(Math.max(0, s.rocks() + (javelin ? 0 : by)), Math.max(0, s.javelins() + (javelin ? by : 0)), 0L));
	}

	/** {@code count} javelins, side by side across the back (a stack of that many in the back's place: {@code BodyWeaponsLayer}). */
	private static void hang(LivingEntity mob, int count) {
		if (count <= 0) {
			mob.removeAttached(BodyWeapons.SHOWN);
			return;
		}
		List<ItemStack> homes = new ArrayList<>(Collections.nCopies(BodyWeapons.Home.values().length, ItemStack.EMPTY));
		homes.set(BodyWeapons.Home.BACK_RIGHT.ordinal(), javelin().copyWithCount(count));
		mob.setAttached(BodyWeapons.SHOWN, Collections.unmodifiableList(homes));
	}

	/** On each step with nobody to fight: fresh rocks after a while, and new javelins at home or a day later. */
	static void calm(ServerLevel level, PathfinderMob mob, long now) {
		if (!lacks(mob)) {
			return;
		}
		Stock s = stock(mob);
		if (s.calm() == 0L || s.calm() > now) {
			stock(mob, new Stock(s.rocks(), s.javelins(), now));
			return;
		}
		int standing = Solmeri.standing(mob);
		long since = now - s.calm();
		boolean racks = mob.hasAttached(DRESSED) && since >= (level.dimension() == Solmere.LEVEL || Solmeri.sails(mob) ? RACKS : RESUPPLIED);
		int rocks = since >= GATHERS ? ROCKS[standing] : s.rocks(), javelins = racks ? JAVELINS[standing] : s.javelins();
		if (rocks != s.rocks() || javelins != s.javelins()) {
			stock(mob, new Stock(rocks, javelins, s.calm()));
		}
	}

	// ---- picked up again ----------------------------------------------------------------------------------------------------

	private static boolean ours(ItemStack stack) {
		return stack.is(OldAgeArms.BRONZE_LEAF_SPEAR) || FirstTools.rock(stack);
	}

	/** Whether {@code e} is a javelin one of them threw, standing in the ground. */
	private static boolean lies(ThrownWeapon e) {
		return e.isAlive() && e.lying() && e.getItem().is(OldAgeArms.BRONZE_LEAF_SPEAR) && Solmeri.is(e.getOwner());
	}

	/** Takes up the rocks and javelins within reach of {@code mob}, as many as they are short of. */
	static void take(ServerLevel level, PathfinderMob mob) {
		int standing = Solmeri.standing(mob);
		if (mob.hasAttached(DRESSED)) {
			for (ThrownWeapon lying : level.getEntitiesOfClass(ThrownWeapon.class, mob.getBoundingBox().inflate(TAKES), SolmereGear::lies)) {
				if (stock(mob).javelins() >= JAVELINS[standing]) {
					break;
				}
				lying.discard();
				taken(level, mob, true);
			}
		}
		for (ItemEntity lying : level.getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(TAKES), e -> e.isAlive() && FirstTools.rock(e.getItem()))) {
			if (stock(mob).rocks() >= ROCKS[standing]) {
				break;
			}
			ItemStack left = lying.getItem().copy();
			left.shrink(1);
			if (left.isEmpty()) {
				lying.discard();
			} else {
				lying.setItem(left);
			}
			taken(level, mob, false);
		}
	}

	private static void taken(ServerLevel level, PathfinderMob mob, boolean javelin) {
		Stock s = stock(mob);
		stock(mob, new Stock(s.rocks() + (javelin ? 0 : 1), s.javelins() + (javelin ? 1 : 0), s.calm()));
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.3F, 0.8F);
	}

	/** The fight is over: {@code mob} goes back for a javelin of theirs still standing somewhere near. True while they are at it. */
	static boolean fetch(ServerLevel level, PathfinderMob mob) {
		if (!mob.hasAttached(DRESSED) || stock(mob).javelins() >= JAVELINS[Solmeri.standing(mob)] || Solmeri.standing(mob) != Solmeri.WARRIOR) {
			return false;
		}
		Entity best = null;
		double bestD = FETCHES * FETCHES;
		for (ThrownWeapon lying : level.getEntitiesOfClass(ThrownWeapon.class, mob.getBoundingBox().inflate(FETCHES), SolmereGear::lies)) {
			double d = lying.distanceToSqr(mob);
			if (d < bestD) {
				bestD = d;
				best = lying;
			}
		}
		if (best == null) {
			return false;
		}
		if (bestD <= TAKES * TAKES) {
			take(level, mob);
			return true;
		}
		Vec3 at = best.position();
		if (mob.onGround() && bestD < 100.0 && Math.abs(at.y - mob.getY()) < 2.0 && mob.getNavigation().moveTo(at.x, at.y, at.z, 1.0)) {
			return true;
		}
		// (they hover within a few blocks of where they're going, so they aim to be right over it)
		return Brawl.flyOver(mob, at.add(at.subtract(mob.position()).multiply(1.0, 0.0, 1.0).normalize().scale(3.0)), Solmeri.STEP + 4);
	}
}
