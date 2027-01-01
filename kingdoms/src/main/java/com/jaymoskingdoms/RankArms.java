package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Epic Knights' and theblackchimera's weapons and shields among the guards (Andy's armour picks, 2026-12-26), next to what
 * they carried ({@link GuardKit#weapons} buys them like the rest):
 * <ul>
 * <li><b>By rank</b>, half the men of a realm: the militia an ahlspiess or a guisarme, soldiers a short blade, a morgenstern or
 * a pike, knights a bastard sword, an estoc or a heavy mace, veterans and captains the great swords and pole arms. At half
 * the archers' belts, a stylet.</li>
 * <li><b>By land</b>, the half who dress for it ({@link EasternWear#wears}): scimitars in the desert and the badlands, the dao on
 * the savanna, the jian in the jungle and the dadao for its veterans; the Saracen bow for the dry lands' archers.</li>
 * <li><b>By people</b>, all of a town's men: the Stoneborn's war hammers, the Warrior-born's great axes, the Sylvan's long bows.</li>
 * <li><b>Shields</b>: a buckler for a man with a sword, a kingdom's heater, a fiefdom's kite, the levy's round shield, in the
 * realm's arms; and a pavese on a crossbowman's back.</li>
 * </ul>
 */
public final class RankArms {
	/** An arm by its name after the metal, how it is paid for (0 a sword's price, 1 a spear's, 2 a heavy arm's), and whose it is. */
	record Arm(String name, int size, boolean eastern) {
		/** It in {@code metal} ("iron", "steel"), or empty where there is none. */
		ItemStack in(String metal) {
			return this.eastern ? EasternArms.stack(metal + "_" + this.name) : KnightsCompat.stack(metal + "_" + this.name);
		}
	}

	static final List<Arm> MILITIA = List.of(knights("ahlspiess", 1), knights("guisarme", 1)),
		SOLDIERS = List.of(knights("shortsword", 0), knights("katzbalger", 0), knights("morgenstern", 0), knights("pike", 1)),
		KNIGHTS = List.of(knights("bastardsword", 0), knights("estoc", 0), knights("heavymace", 2), knights("lucernhammer", 2)),
		VETERANS = List.of(knights("zweihander", 2), knights("concavehalberd", 2), knights("ranseur", 2), knights("flamebladedsword", 2),
			knights("chainmorgenstern", 0)),
		CAPTAINS = List.of(knights("claymore", 2), knights("flamebladedsword", 2), knights("bastardsword", 0));
	static final Arm STYLET = knights("stylet", 1), WARHAMMER = knights("heavywarhammer", 2), GREAT_AXE = knights("lochaberaxe", 2),
		SCIMITAR = new Arm("scimitar", 0, true), DAO = new Arm("dao", 0, true), JIAN = new Arm("jian", 0, true), DADAO = new Arm("dadao", 2, true);

	private RankArms() {
	}

	private static Arm knights(String name, int size) {
		return new Arm(name, size, false);
	}

	private static boolean dry(Climate land) {
		return land == Climate.DESERT || land == Climate.BADLANDS || land == Climate.SAVANNA;
	}

	/** The new arm {@code c}'s guard carries, always the same for the same man in the same rank, or null for what they had. */
	static @Nullable Arm of(GuardKit.Ctx c) {
		if (c.is(GuardKit.GUN | GuardKit.ARCH)) {
			return null;
		}
		if (c.people().equals("stoneborn")) {
			return WARHAMMER;
		}
		if (c.people().equals("warriorborn")) {
			return GREAT_AXE;
		}
		if (c.land() == Climate.CHERRY || c.templar()) {
			return null;
		}
		long h = c.mobHash() * 0xA0761D6478BD642FL;
		h ^= h >>> 32;
		if (!c.is(GuardKit.MIL) && EasternWear.wears(c.mobHash())) {
			switch (c.land()) {
				case DESERT, BADLANDS -> {
					return SCIMITAR;
				}
				case SAVANNA -> {
					return DAO;
				}
				case JUNGLE -> {
					return c.is(GuardKit.VET | GuardKit.LEAD) ? DADAO : JIAN;
				}
				default -> {
				}
			}
		}
		if (!c.realm() || (h & 1) != 0) {
			return null;
		}
		List<Arm> from = c.is(GuardKit.MIL) ? MILITIA : c.is(GuardKit.SOL) ? SOLDIERS : c.is(GuardKit.KN) ? KNIGHTS : c.is(GuardKit.VET) ? VETERANS : CAPTAINS;
		return from.get((int)Math.floorMod(h >>> 1, (long)from.size()));
	}

	/** (from {@link Sidearms#issue}) A stylet for half of the realms' archers, or empty. */
	public static ItemStack sidearm(Mob archer) {
		Faction f = GuardKit.serves(archer);
		return f == null || !f.type().isRealm() || (archer.getUUID().hashCode() >>> 5 & 1) != 0 ? ItemStack.EMPTY : STYLET.in("iron");
	}

	/** Whether {@code stack} is the sidearm {@link #sidearm(Mob)} gives. */
	public static boolean stylet(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().endsWith("_stylet");
	}

	/** The new shield for {@code c}'s guard with {@code weapon} in hand, in the realm's arms, or empty in the Blossom lands and where Epic Knights isn't there. */
	static ItemStack shield(GuardKit.Ctx c, ItemStack weapon) {
		if (c.land() == Climate.CHERRY) {
			// (the Blossom lands' men keep theirs)
			return ItemStack.EMPTY;
		}
		String path = BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		boolean sword = path.contains("sword") || path.contains("katzbalger") || path.contains("estoc") || path.contains("scimitar") || path.contains("rapier");
		String kind = sword && !c.is(GuardKit.MIL) && Math.floorMod(c.mobHash() >>> 7, 2L) == 0 ? "iron_buckler" : !c.realm() || c.is(GuardKit.MIL) ? "wood_roundshield"
			: c.kind(GuardKit.FIEF) ? "iron_kiteshield" : "iron_heatershield";
		return emblazoned(c.level(), c.f(), kind);
	}

	private static ItemStack emblazoned(ServerLevel level, Faction f, String shield) {
		ItemStack stack = KnightsCompat.stack(shield);
		return stack.isEmpty() ? stack : KnightsCompat.surcoat(stack, level.registryAccess(), Outfits.heraldry(f, level.getServer()));
	}

	/** The bow an archer of {@code f} draws instead of the game's plain one: the dry lands' the Saracen's, the Sylvan's a long bow; any other as it is. */
	static ItemStack bow(ServerLevel level, Faction f, ItemStack bow) {
		if (!bow.is(Items.BOW)) {
			return bow;
		}
		ItemStack own = Havens.of(level.getServer(), f).equals("sylvan") ? KnightsCompat.stack("longbow")
			: dry(Climate.at(level, f.seat())) ? EasternArms.stack("saracen_bow") : ItemStack.EMPTY;
		return own.isEmpty() ? bow : bow.transmuteCopy(own.getItem());
	}

	/** {@code m}, one of {@code f}'s, takes up his own land's bow; a crossbowman slings a pavese in its arms on his back. */
	static void take(ServerLevel level, Mob m, Faction f) {
		ItemStack held = m.getMainHandItem(), bow = bow(level, f, held);
		if (bow != held) {
			m.setItemSlot(EquipmentSlot.MAINHAND, bow);
		}
		// (one he took in hand under fire is his: DualBlades#threat)
		if (held.getItem() instanceof CrossbowItem && m.getItemBySlot(EquipmentSlot.BODY).isEmpty() && !m.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
			ItemStack pavese = emblazoned(level, f, "wood_pavese");
			if (!pavese.isEmpty()) {
				m.setItemSlot(EquipmentSlot.BODY, pavese);
				m.setDropChance(EquipmentSlot.BODY, 0.0F);
			}
		}
	}
}
