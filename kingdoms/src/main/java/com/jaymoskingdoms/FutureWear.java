package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * What the future's people wear (Andy, 2026-12-18: "them still being in medieval kit or naked makes no sense"). Powers'
 * survivors ({@link ZFighterFolk#SURVIVOR_TAG}) used to keep MCA's own, medieval, clothes; now each crew is dressed in its
 * own, one colour per crew so you can tell them apart at a glance (his picks on the tactical gear picks page), drawn by
 * {@code tools/gen_future_wear.py} into {@code skins/clothing/future/}:
 * <ul>
 * <li>the militia ({@link #MILITIA_TAG}): the same olive camo field uniform, a man's and a woman's cut, sleeves down or
 * rolled (Human Era: Vanilla Military, CC BY 4.0);</li>
 * <li>the raiders ({@link #RAIDERS_TAG}): street clothes all in black, and now and then a suit taken off the dead (SCP
 * Armour, CC0);</li>
 * <li>the holdouts (every other survivor): street clothes in plain worn colours, and now and then a working suit
 * ({@link #SUIT_ODDS}): a hazmat suit (The Wasteland, MIT), a medic's whites, a fire suit, an old khaki uniform (SCP
 * Armour), an old field uniform (Create: Clothes, MIT).</li>
 * </ul>
 * The crew is Powers' tag ({@code FutureCrews.Crew#tag}), put on just after the survivor is made, so Powers asks for
 * them to be dressed again then ({@link #dress}); {@link Uniforms#fit} keeps them in their crew's clothes when they load.
 * Over the clothes, each crew's 3D gear ({@link FutureGear}, {@link #gear}): the militia in full kit (a helmet, now and
 * then with night vision, and a plate carrier or a pack rig, a sergeant's helmet and vest on about one in eight), the
 * raiders in balaclavas and odd vests, their heavies in a breaching helmet and vest, and the holdouts now and then a gas
 * mask, a respirator or a vest (a hazmat suit always with its mask). It never drops on its own: it's taken by looting
 * the body (Andy's pick). MCA's own dressing leaves it on them ({@link #keeps}).
 * Credits are in {@code licenses/future-wear/} and {@code licenses/future-gear/}.
 */
public final class FutureWear {
	/** Powers' crew tags (FutureCrews.Crew#tag): no tag is a holdout. */
	static final String MILITIA_TAG = "jaymospowers_crew_militia", RAIDERS_TAG = "jaymospowers_crew_raiders";
	/** How many street outfits a holdout picks from for each working suit (so about 1 in 4 wears a suit). */
	static final int SUIT_ODDS = 3;
	/** The militia: a sergeant's kit, else a night-vision helmet (else the plain one), a pack rig (else Powers' carrier). */
	static final float SERGEANT = 0.125F, NIGHT_VISION = 0.3F, PACK_RIG = 0.2F;
	/** The raiders: a heavy's breaching kit; else a balaclava, a goggled helmet (else bare-headed); the vests' odds in turn (else none). */
	static final float HEAVY = 0.08F, BALACLAVA = 0.55F, GOGGLES = 0.15F;
	static final float[] RAIDER_VESTS = {0.25F, 0.25F, 0.2F, 0.15F};
	/** The holdouts: an old gas mask, a respirator (else bare-headed); a padded vest, a covert vest (else none). */
	static final float GAS_MASK = 0.1F, RESPIRATOR = 0.08F, PADDED_VEST = 0.12F, COVERT_VEST = 0.08F;
	/** The holdouts' hazmat suit (holdout_suit_0): its wearer always has the gas mask on. */
	static final String HAZMAT = Uniforms.PREFIX + "future/holdout_suit_0.png";

	static final List<String> MILITIA = Uniforms.ids("future/militia", 4);
	static final List<String> RAIDERS = Uniforms.ids("future/raider", 6);
	static final List<String> HOLDOUTS = holdouts();

	private FutureWear() {
	}

	/** The holdouts' street clothes, each {@link #SUIT_ODDS} times over, and their working suits once each. */
	private static List<String> holdouts() {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < SUIT_ODDS; i++) {
			out.addAll(Uniforms.ids("future/holdout", 6));
		}
		out.addAll(Uniforms.ids("future/holdout_suit", 6));
		return Collections.unmodifiableList(out);
	}

	/** What one of the future's survivors may wear, by their crew. */
	static List<String> outfits(Entity survivor) {
		if (survivor.entityTags().contains(MILITIA_TAG)) {
			return MILITIA;
		}
		if (survivor.entityTags().contains(RAIDERS_TAG)) {
			return RAIDERS;
		}
		return HOLDOUTS;
	}

	/**
	 * Called by Powers (reflection) once a survivor has been made and put in its crew: dressed in its crew's clothes (with
	 * MCA) and its crew's gear.
	 */
	public static void dress(@Nullable Entity survivor) {
		if (survivor == null || !survivor.entityTags().contains(ZFighterFolk.SURVIVOR_TAG)) {
			return;
		}
		if (McaCompat.LOADED) {
			McaBridge.fit(survivor);
		}
		if (survivor instanceof Mob man) {
			gear(man);
		}
	}

	/**
	 * {@code man}'s crew's gear, in slots it has nothing of this gear in (so dressing them again changes nothing). A raider's
	 * green carrier from Powers (GunGear gives one to some gunners) is swapped for black. Nothing of it drops on its own.
	 */
	static void gear(Mob man) {
		RandomSource random = man.getRandom();
		Set<String> tags = man.entityTags();
		if (tags.contains(MILITIA_TAG)) {
			if (random.nextFloat() < SERGEANT) {
				put(man, EquipmentSlot.HEAD, FutureGear.Piece.SERGEANT_HELMET.stack());
				put(man, EquipmentSlot.CHEST, FutureGear.Piece.SERGEANT_VEST.stack());
				return;
			}
			put(man, EquipmentSlot.HEAD, (random.nextFloat() < NIGHT_VISION ? FutureGear.Piece.NIGHT_VISION_HELMET : FutureGear.Piece.MILITIA_HELMET).stack());
			ItemStack carrier = FutureGear.powersCarrier().map(ItemStack::new).orElse(ItemStack.EMPTY);
			put(man, EquipmentSlot.CHEST, random.nextFloat() < PACK_RIG || carrier.isEmpty() ? FutureGear.Piece.FIELD_PACK_RIG.stack() : carrier);
		} else if (tags.contains(RAIDERS_TAG)) {
			if (FutureGear.powersCarrier().filter(man.getItemBySlot(EquipmentSlot.CHEST)::is).isPresent()) {
				man.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
				put(man, EquipmentSlot.CHEST, FutureGear.Piece.BLACK_PLATE_CARRIER.stack());
			}
			if (random.nextFloat() < HEAVY) {
				put(man, EquipmentSlot.HEAD, FutureGear.Piece.BREACHING_HELMET.stack());
				put(man, EquipmentSlot.CHEST, FutureGear.Piece.BREACHING_VEST.stack());
				return;
			}
			float head = random.nextFloat();
			put(man, EquipmentSlot.HEAD, head < BALACLAVA ? FutureGear.Piece.BALACLAVA.stack()
				: head < BALACLAVA + GOGGLES ? FutureGear.Piece.GOGGLED_HELMET.stack() : ItemStack.EMPTY);
			FutureGear.Piece[] vests = {FutureGear.Piece.BLACK_PLATE_CARRIER, FutureGear.Piece.CHEST_RIG, FutureGear.Piece.ARAMID_VEST,
				FutureGear.Piece.COVERT_VEST};
			float roll = random.nextFloat();
			for (int i = 0; i < vests.length; i++) {
				roll -= RAIDER_VESTS[i];
				if (roll < 0.0F) {
					put(man, EquipmentSlot.CHEST, vests[i].stack());
					break;
				}
			}
		} else {
			float head = random.nextFloat();
			boolean hazmat = McaCompat.LOADED && HAZMAT.equals(McaBridge.clothes(man));
			put(man, EquipmentSlot.HEAD, hazmat || head < GAS_MASK ? FutureGear.Piece.OLD_GAS_MASK.stack()
				: head < GAS_MASK + RESPIRATOR ? FutureGear.Piece.RESPIRATOR.stack() : ItemStack.EMPTY);
			float chest = random.nextFloat();
			put(man, EquipmentSlot.CHEST, chest < PADDED_VEST ? FutureGear.Piece.PADDED_VEST.stack()
				: chest < PADDED_VEST + COVERT_VEST ? FutureGear.Piece.COVERT_VEST.stack() : ItemStack.EMPTY);
		}
	}

	/** {@code stack} on {@code man}, if its {@code slot} is bare; whatever is there of this gear only comes off its body by looting. */
	private static void put(Mob man, EquipmentSlot slot, ItemStack stack) {
		if (FutureGear.wears(man, slot)) {
			man.setDropChance(slot, 0.0F);
			return;
		}
		if (stack.isEmpty() || !man.getItemBySlot(slot).isEmpty()) {
			return;
		}
		man.setItemSlot(slot, stack);
		man.setDropChance(slot, 0.0F);
	}

	/**
	 * From {@code McaEquipmentMixin}: MCA's own dressing (its best armour from the pack, or bare when it's calm) leaves
	 * one of the future's people's gear on them.
	 */
	public static boolean keeps(LivingEntity villager, EquipmentSlot slot) {
		return slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR && villager.entityTags().contains(ZFighterFolk.SURVIVOR_TAG)
			&& FutureGear.wears(villager, slot);
	}
}
