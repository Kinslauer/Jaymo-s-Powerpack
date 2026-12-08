package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Mohknee;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

/**
 * The pillager band on Mohknee (structures-4-mohknee; Andy, 2026-11-24: "the rare pillager band made their way over and
 * joined forces with the barbarians, increasing gear and tactics among the two. meaning they can spawn together, share
 * gear/tactics, will have actual relation and learn each others language. they fight with Mohknee tribes the same way
 * they do on the mainland").
 * <p>Now and then ({@link #BAND_ONE_IN}) a barbarian camp rising on Mohknee has a band of pillagers living in it: camp
 * illagers ({@link Illagers}) whose camp is the barbarians' own. Its other Mohknee tribes keep the mainland's feud with
 * them (barbarians fall on illagers, and they on barbarians); with their own camp they are one people:
 * <ul>
 * <li><b>Spawn together, fight together</b>: they rise with the camp, and go out on its raids in the same party as its
 * raiders, crossbows behind the axes ({@link #raider}), as long as any of the band is left at home.</li>
 * <li><b>Share gear</b>: the band wears the tribe's hide and red iron ({@link #outfit}); it brought crossbows and bolts
 * to the camp's stores ({@link #stock}).</li>
 * <li><b>Relation</b>: neither side goes for the other ({@link #spares}, through every mob's {@code canAttack}), the band
 * spares whoever the camp spares (an outlaw, one in the camp's dress), and the illagers' hunt skips the camp's own.</li>
 * <li><b>Each other's language</b>: the band has learned the camp's tongue, so a player who speaks it understands them
 * and can talk with them ({@link #heardInCampTongue}); the camp's barbarians have picked up the illager tongue, so a
 * player who can talk with illagers ({@link IllagerTongue#TALK_FROM}) understands them ({@link #heardInIllagerTongue}).
 * Their talk round the fire mixes both ({@link #chatter}), and time on a banded camp's land teaches the illager tongue
 * as an illager camp's does.</li>
 * </ul>
 */
public final class MohkneeBands {
	// ================================================================================================================
	// Tuning
	/** One barbarian camp in this many rising on Mohknee has the band. */
	static final int BAND_ONE_IN = 5;
	/** The band: crossbowmen and axemen. */
	static final int BAND_PILLAGERS = 2, BAND_VINDICATORS = 1;
	/** On a banded camp's raid, every this many of the party is one of the band. */
	static final int RAID_EVERY = 3;
	/** The band keeps this near the fire. */
	static final int HOME_RADIUS = 12;
	/** What the band brings to the camp's stores. */
	static final int STOCK_BOLTS = 16, STOCK_CROSSBOWS = 1;
	/** Their mixed talk: lines, and the share of a band illager's chatter that is mixed. */
	static final int CHATTER_LINES = 6;
	static final float CHATTER_MIXED = 0.5F;
	// ================================================================================================================

	private MohkneeBands() {
	}

	/** Whether a new camp at {@code fire} on Mohknee has been joined by a band (a roll; on Mohknee only). */
	static boolean joins(ServerLevel level, BlockPos fire) {
		return Mohknee.on(fire.getX(), fire.getZ()) && level.getRandom().nextInt(BAND_ONE_IN) == 0;
	}

	/** The band comes to live in {@code camp}, about its {@code fire}. */
	static void settle(ServerLevel level, Faction camp, BlockPos fire) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < BAND_PILLAGERS + BAND_VINDICATORS; i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				fire.offset(random.nextInt(HOME_RADIUS) - HOME_RADIUS / 2, 0, random.nextInt(HOME_RADIUS) - HOME_RADIUS / 2));
			Mob mob = Illagers.spawn(level, camp, i < BAND_PILLAGERS ? Illagers.PILLAGER : Illagers.VINDICATOR, at, fire, HOME_RADIUS, false);
			if (mob != null) {
				outfit(mob, camp.color());
			}
		}
		stock(level, Factions.get(level.getServer(), camp.id()));
		JaymosKingdoms.LOGGER.info("A pillager band lives with the barbarian camp {}", camp.name());
	}

	/** What the band brings to the camp's stores: bolts and a spare crossbow. */
	static void stock(ServerLevel level, @Nullable Faction camp) {
		if (camp != null && !camp.holdings().storage().isEmpty()) {
			Storage.put(level, camp, Items.ARROW, STOCK_BOLTS);
			Storage.put(level, camp, Items.CROSSBOW, STOCK_CROSSBOWS);
		}
	}

	/** One of the band, in the tribe's gear: its riveted hide coat and leggings in the tribe's marks ({@code tribe}, its banner colour), a red iron helm or (one in three) the hide cap, and an axeman's red iron axe. */
	static void outfit(Mob mob, net.minecraft.world.item.DyeColor tribe) {
		mob.setItemSlot(EquipmentSlot.CHEST, MohkneeGear.wear(ArmorType.CHESTPLATE, tribe));
		mob.setItemSlot(EquipmentSlot.LEGS, MohkneeGear.wear(ArmorType.LEGGINGS, tribe));
		// one in MohkneeGear.CAP_ONE_IN wears the hide cap, as the barbarians do; the rest keep the red iron helm
		mob.setItemSlot(EquipmentSlot.HEAD, mob.getRandom().nextInt(MohkneeGear.CAP_ONE_IN) == 0
			? MohkneeGear.wear(ArmorType.HELMET, tribe) : new ItemStack(RedIronstone.PIECES.get(ArmorType.HELMET)));
		if (!(mob instanceof net.minecraft.world.entity.monster.illager.Pillager)) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(RedIronstone.AXE));
		}
		// (their gear is the camp's; it isn't dropped)
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.MAINHAND}) {
			mob.setDropChance(slot, 0.0F);
		}
	}

	// ---- who is whose ----------------------------------------------------------------------------------------------

	/** {@code camp} is a barbarian camp with any of a band still on its roster. */
	static boolean banded(MinecraftServer server, int camp) {
		Faction f = Factions.get(server, camp);
		return f != null && !f.fallen() && Camps.BARBARIAN.equals(Camps.kind(server, camp))
			&& f.holdings().count(Illagers.PILLAGER) + f.holdings().count(Illagers.VINDICATOR) > 0;
	}

	/** {@code e} is one of a band: an illager whose camp is a barbarian camp. */
	static boolean bandIllager(@Nullable Entity e) {
		Illagers.Tag tag = e == null ? null : Illagers.tag(e);
		MinecraftServer server = e == null ? null : e.level().getServer();
		return tag != null && server != null && Camps.BARBARIAN.equals(Camps.kind(server, tag.camp()));
	}

	/** The barbarian camp {@code e} belongs to (a band illager, a raider, a chief, a camp's MCA villager), or -1. */
	static int campOf(Entity e) {
		Illagers.Tag tag = Illagers.tag(e);
		if (tag != null) {
			return bandIllager(e) ? tag.camp() : -1;
		}
		if (e instanceof Folk folk) {
			return Barbarians.isBarbarian(folk) ? folk.factionId() : -1;
		}
		return Barbarians.isCampVillager(e) && e instanceof Worker w ? w.factionId() : -1;
	}

	/** {@code target} is one of {@code camp}'s band (so its raiders leave it be). */
	static boolean ofBand(int camp, Entity target) {
		return bandIllager(target) && Illagers.tag(target).camp() == camp;
	}

	/**
	 * ({@code ThrallTargetMixin}) {@code attacker} leaves {@code target} be: a band and its own camp never go for each other,
	 * and the band spares whom its camp spares.
	 */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (!bandIllager(attacker) && !bandIllager(target)) {
			return false;
		}
		int a = campOf(attacker);
		if (a >= 0 && target instanceof ServerPlayer player && bandIllager(attacker)) {
			return Barbarians.spares(player, a);
		}
		return a >= 0 && a == campOf(target);
	}

	// ---- the raids ------------------------------------------------------------------------------------------------

	/** The {@code i}th of a banded camp's raiding party, if it's one of the band's turn: a band illager, else null. */
	static @Nullable Mob raider(ServerLevel level, Faction camp, int i, BlockPos at, BlockPos home, int radius, boolean raid) {
		if (i % RAID_EVERY != RAID_EVERY - 1 || !banded(level.getServer(), camp.id())) {
			return null;
		}
		Mob mob = Illagers.spawn(level, camp, i % (RAID_EVERY * 2) == RAID_EVERY - 1 ? Illagers.PILLAGER : Illagers.VINDICATOR, at, home, radius, raid);
		if (mob != null) {
			outfit(mob, camp.color());
		}
		return mob;
	}

	// ---- their tongues -----------------------------------------------------------------------------------------------

	/** {@code speaker} is a band illager and {@code player} speaks its camp's tongue: they understand each other. */
	static boolean heardInCampTongue(ServerPlayer player, Entity speaker) {
		if (!bandIllager(speaker)) {
			return false;
		}
		MinecraftServer server = player.level().getServer();
		Faction camp = Factions.get(server, Illagers.tag(speaker).camp());
		return camp != null && Languages.speaks(player, Languages.of(server, camp));
	}

	/** {@code speaker} is a banded camp's barbarian and {@code player} can talk with illagers: they understand each other. */
	static boolean heardInIllagerTongue(ServerPlayer player, Entity speaker) {
		int camp = campOf(speaker);
		return camp >= 0 && !bandIllager(speaker) && IllagerTongue.points(player) >= IllagerTongue.TALK_FROM && banded(player.level().getServer(), camp);
	}

	/** {@code pos} is on a banded camp's land (where the illager tongue is about to be overheard). */
	static boolean onBandedLand(ServerLevel level, BlockPos pos) {
		Faction f = Factions.at(level.getServer(), level, pos);
		return f != null && banded(level.getServer(), f.id());
	}

	/** A band illager's chatter round the fire is now and then mixed: the camp's words in the illager tongue, or the other way. */
	static @Nullable Component chatter(Entity illager, RandomSource random) {
		return bandIllager(illager) && random.nextFloat() < CHATTER_MIXED
			? Component.translatable("illager_tongue.jaymoskingdoms.chatter.band." + random.nextInt(CHATTER_LINES)) : null;
	}
}
