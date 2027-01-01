package com.jaymoskingdoms;

import com.jaymoskingdoms.player.faith.Faiths;
import com.jaymoskingdoms.player.faith.Patron;
import com.jaymoskingdoms.player.faith.RealmFaiths;
import com.jaymoskingdoms.seas.Mohknee;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The realms whose castles and cities came from Silveran666's and VarunaLLC's maps, by Andy's picks of 2026-12-24.
 * Each is founded as any castle with a court of its own is ({@link HighCitadels}, {@link CastleCourts}); what sets each apart:
 * <ul>
 * <li><b>The great castle</b> of Mohknee: the land's highest seat. Every other realm and village there bows to it, unless a
 * player rules it or it is at war with the castle ({@link #swear}).</li>
 * <li><b>The hill palace</b>: a rich and friendly kingdom whose court are vampires ({@link HiddenCourt}).</li>
 * <li><b>Nomport</b>: a cathedral of the Truth, its realm sworn to it.</li>
 * <li><b>The mage city</b>, Divine-born: anyone whose deeds are clean may walk in; killers and outlaws are turned away at the
 * gate ({@link #clean}, {@link HavenGates}).</li>
 * <li><b>The hanging town</b>: ordinary sky folk, traders and millers.</li>
 * <li><b>Ernmore</b>: the school of magic ({@link Academy}).</li>
 * <li><b>The island cathedral</b>: the seat of the Truth. It makes no war and none is made on it, nobody can take it, its
 * guards are the best there are, and a weapon drawn inside its walls angers every realm that keeps the Truth. The rulers meet
 * there every thirty days ({@link Council}).</li>
 * <li><b>Honor City</b>: the one kingdom of knights out in the far sea ({@link HonorCity}).</li>
 * </ul>
 * Those that hang in the air or stand in the sea ({@link #aloft}) never set their builders to work: the city is all there is.
 * Cost: once a second, each player's place against the handful of these realms in the world; the rest every five seconds and
 * every minute. Kept with the courts ({@code castle_courts}).
 */
public final class FarRealms {
	static final String GREAT = "great_castle", HILL = "hill_palace", NOMPORT = "nomport", MAGES = "mage_city", HANGING = "hanging_town",
		ERNMORE = "ernmore", CATHEDRAL = "island_cathedral", HONOR = "honor_city";
	private static final Set<String> ALL = Set.of(GREAT, HILL, NOMPORT, MAGES, HANGING, ERNMORE, CATHEDRAL, HONOR);
	/** How far from its seat the parts of one build may lie (blocks): Honor City's are the widest. */
	private static final double PART_REACH = 640.0;
	/** Guards past the usual, by realm. */
	private static final Map<String, Integer> MORE_GUARDS = Map.of(GREAT, 10, HILL, 6, NOMPORT, 4, MAGES, 6, HANGING, 2, ERNMORE, 4, CATHEDRAL, 16,
		// (as many again as the great castle, the best guarded of the rest, and the order)
		HONOR, 28 + HonorCity.ORDER);
	/** The treasury each starts with, times the usual. */
	private static final Map<String, Integer> RICHER = Map.of(GREAT, 3, HILL, 3, NOMPORT, 2, MAGES, 2, ERNMORE, 2, CATHEDRAL, 3, HONOR, 6);
	/** The island cathedral's guards: health and damage over any other's, and their armour's extra toughness. */
	private static final double ELITE_HEALTH = 60.0, ELITE_DAMAGE = 6.0, ELITE_TOUGH = 8.0;
	/** Blood or malice past this, or a name as a killer anywhere, and the mage city's gate stays shut ({@link Karma}, of a hundred). */
	static final float STAINED = 25.0F;
	/** What a weapon drawn in the island cathedral costs with every realm that keeps the Truth, and how long it is held before it counts (ticks). */
	static final int DRAWN_NAME = -200;
	private static final int DRAWN_TICKS = 100;
	private static final long DAY = 24000L;
	private static final int LINES = 3;

	private static final List<net.minecraft.world.item.Item> PLATE = List.of(Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS);

	/** Since when each player has stood in the cathedral with a weapon in hand, and until when their last offence there counts. */
	private static final Map<UUID, Long> DRAWN = new HashMap<>(), ANGERED = new HashMap<>();

	private FarRealms() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FarRealms::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((hurt, source, base, taken, blocked) -> {
			if (hurt.level() instanceof ServerLevel level && source.getEntity() instanceof ServerPlayer p && p != hurt && !p.isCreative()) {
				struck(level, p, hurt);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DRAWN.clear();
			ANGERED.clear();
		});
	}

	/** {@code castle} is one of these. */
	static boolean ours(String castle) {
		return ALL.contains(castle);
	}

	/** In the air. */
	static boolean sky(String castle) {
		return castle.equals(MAGES) || castle.equals(HANGING);
	}

	/** In the air or out in the sea: no land about it. */
	static boolean aloft(String castle) {
		return sky(castle) || castle.equals(CATHEDRAL) || castle.equals(HONOR);
	}

	/** Which of these {@code f} is, or null. */
	static @Nullable String of(@Nullable MinecraftServer server, @Nullable Faction f) {
		CastleCourts.Court c = CastleCourts.of(server, f);
		return c != null && ours(c.castle()) ? c.castle() : null;
	}

	static boolean is(@Nullable MinecraftServer server, @Nullable Faction f, String castle) {
		return castle.equals(of(server, f));
	}

	/** The realm that holds {@code castle} within {@link #PART_REACH} of {@code at} (a part of the build with no hall in it), or null. */
	static @Nullable Faction holder(MinecraftServer server, BlockPos at, String castle) {
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) <= PART_REACH * PART_REACH && CastleCourts.of(server, f) instanceof CastleCourts.Court c && c.castle().equals(castle)) {
				return f;
			}
		}
		return null;
	}

	/** (from {@link HighCitadels}) The realm in this castle: as any other's, these richer and better guarded. */
	static @Nullable Faction found(ServerLevel level, BlockPos top, StructureStart start, HighCitadels.Kind kind) {
		if (!kind.court() || !ours(kind.fief())) {
			return KingdomEvents.foundIn(level, top, start);
		}
		Faction[] made = new Faction[1];
		// (one in the air is founded as from its own height: the ground the game answers with is then the city's)
		Stacked.within(level, top.getY(), () -> {
			Faction f = KingdomEvents.foundIn(level, top, start);
			if (f == null) {
				return;
			}
			MinecraftServer server = level.getServer();
			f = Factions.update(server, f.id(), x -> x.withTreasury(x.treasury() * RICHER.getOrDefault(kind.fief(), 1)));
			for (int i = 0; f != null && i < MORE_GUARDS.getOrDefault(kind.fief(), 0); i++) {
				KingdomEvents.spawn(level, f, Folk.GUARD);
				f = Factions.get(server, f.id());
			}
			made[0] = f;
		});
		return made[0];
	}

	/** (from {@link CastleCourts#settle}) {@code f} holds {@code castle}: whose haven it is, and what its people believe. */
	static void settled(ServerLevel level, Faction f, String castle, List<Villager> folk) {
		if (sky(castle)) {
			Havens.make(level, f, Heritage.Kind.DIVINE.key());
		}
		if (castle.equals(ERNMORE)) {
			Academy.open(level, f);
		}
		if (castle.equals(HONOR) && HonorCity.state(level.getServer()).raised() < 0L) {
			HonorCity.open(level, f);
		}
		if (truth(castle)) {
			for (Villager v : folk) {
				v.setAttached(Faiths.FAITH, Patron.TRUTH.key);
			}
		}
	}

	private static boolean truth(String castle) {
		return castle.equals(CATHEDRAL) || castle.equals(NOMPORT);
	}

	/** {@code f} keeps the Truth as a realm, whatever its people are counted to believe. */
	public static boolean truth(@Nullable MinecraftServer server, @Nullable Faction f) {
		String castle = of(server, f);
		return castle != null && truth(castle);
	}

	/** {@code f} builds nothing: its city hangs in the air or stands in the sea. */
	static boolean finished(@Nullable MinecraftServer server, @Nullable Faction f) {
		String castle = of(server, f);
		return castle != null && aloft(castle);
	}

	/** {@code f} is the seat of the Truth: it makes no war, none is made on it, and nobody takes it. */
	static boolean sacred(@Nullable MinecraftServer server, @Nullable Faction f) {
		return is(server, f, CATHEDRAL);
	}

	/**
	 * (from {@link GuardKit}) What {@code f} gives {@code m} for a place of their kit whatever its stores hold (0 to 3 the armour, 4
	 * the blade, 5 the shield, then the harness), or null for the usual: the cathedral's guards their plate, Honor City's its steel.
	 */
	static @Nullable ItemStack issued(ServerLevel level, Faction f, LivingEntity m, int place) {
		String castle = of(level.getServer(), f);
		if (CATHEDRAL.equals(castle)) {
			return place < PLATE.size() ? new ItemStack(PLATE.get(place)) : null;
		}
		return HONOR.equals(castle) ? HonorCity.issued(level, f, m, place) : null;
	}

	// ---- every second --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (now % 20 != 3) {
			return;
		}
		for (Map.Entry<String, CastleCourts.Court> e : CastleCourts.all(server).entrySet()) {
			CastleCourts.Court c = e.getValue();
			if (!ours(c.castle())) {
				continue;
			}
			Faction f = Factions.get(server, Integer.parseInt(e.getKey()));
			if (f == null || f.fallen()) {
				continue;
			}
			if (c.castle().equals(GREAT) && now % 1200 == 3) {
				swear(server, f);
			}
			if (c.castle().equals(CATHEDRAL)) {
				for (ServerPlayer p : level.players()) {
					peace(level, f, c, p, now);
				}
				if (now % 100 == 3 && Raids.playerNear(level, f.seat(), CastleCourts.COURT_RANGE)) {
					elite(level, f);
				}
			}
		}
	}

	// ---- the great castle of Mohknee -----------------------------------------------------------------------------------

	/** Every other realm and village of Mohknee bows to the great castle, but one a player rules, one at war with it and one that bows already. */
	static void swear(MinecraftServer server, Faction great) {
		if (great.type() != FactionType.KINGDOM) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.id() != great.id() && !HonorCity.is(server, f) && !f.fallen() && f.type() != FactionType.BARBARIAN && f.overlord() < 0 && Stacked.band(server, f.seat().getY()) == 0
				&& Mohknee.on(f.seat().getX(), f.seat().getZ()) && Crowns.sovereign(server, f) == null && Wars.between(server, f.id(), great.id()) == null
				&& great.relation(f.id()) != Relation.WAR && Factions.all(server).stream().noneMatch(v -> v.overlord() == f.id())) {
				Relations.vassalize(server, f.id(), great.id());
				JaymosKingdoms.LOGGER.info("{} bows to {}, the greatest seat of Mohknee", f.name(), great.name());
			}
		}
	}

	// ---- the mage city's gate ------------------------------------------------------------------------------------------

	/** {@code f} is the Divine-born's city of mages. */
	static boolean mages(ServerLevel level, @Nullable Faction f) {
		return is(level.getServer(), f, MAGES);
	}

	/** {@code p}'s hands are clean enough for the mage city: no blood or malice to speak of, and no realm hunting them. */
	static boolean clean(ServerPlayer p) {
		return Karma.blood(p) < STAINED && Karma.malice(p) < STAINED && Theft.wantedUntil(p) <= p.level().getGameTime()
			&& !Bounties.wanted(p.level().getServer(), p);
	}

	// ---- the island cathedral ------------------------------------------------------------------------------------------

	/** Its guards: harder to bring down and harder hitting than any others, in the best plate there is. */
	private static void elite(ServerLevel level, Faction f) {
		for (Worker w : Workers.near(level, new AABB(f.seat()).inflate(CastleCourts.COURT_RANGE), w -> w.factionId() == f.id() && w.mob().isAlive()
			&& (w.role() == Folk.GUARD || w.role() == Folk.ARCHER))) {
			elite(w.mob(), w.role() == Folk.GUARD);
		}
	}

	static void elite(PathfinderMob mob, boolean plate) {
		boolean fresh = better(mob.getAttribute(Attributes.MAX_HEALTH), "truths_guard", ELITE_HEALTH);
		better(mob.getAttribute(Attributes.ATTACK_DAMAGE), "truths_guard", ELITE_DAMAGE);
		better(mob.getAttribute(Attributes.ARMOR_TOUGHNESS), "truths_guard", ELITE_TOUGH);
		if (fresh) {
			mob.setHealth(mob.getMaxHealth());
			if (plate) {
				mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
				mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
				mob.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
				mob.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
				for (EquipmentSlot slot : EquipmentSlot.values()) {
					if (slot.isArmor()) {
						mob.setDropChance(slot, 0.0F);
					}
				}
			}
		}
	}

	/** {@code v}'s health is {@code health} and full, never less, whatever their blood or make would take off it. */
	static void hardy(Villager v, double health) {
		AttributeInstance a = v.getAttribute(Attributes.MAX_HEALTH);
		if (a == null) {
			return;
		}
		a.setBaseValue(health);
		if (a.getValue() > 0.0 && a.getValue() < health) {
			a.setBaseValue(Math.ceil(health * health / a.getValue()));
		}
		v.setHealth(v.getMaxHealth());
	}

	/** {@code by} more of {@code a} for good, once under {@code name}. */
	static boolean better(@Nullable AttributeInstance a, String name, double by) {
		if (a == null || a.hasModifier(JaymosKingdoms.id(name))) {
			return false;
		}
		a.addPermanentModifier(new AttributeModifier(JaymosKingdoms.id(name), by, AttributeModifier.Operation.ADD_VALUE));
		return true;
	}

	/** A weapon in hand inside the cathedral: a guard asks for it to be put up; held on, it is an offence. */
	private static void peace(ServerLevel level, Faction f, CastleCourts.Court c, ServerPlayer p, long now) {
		if (p.isCreative() || p.isSpectator() || !p.isAlive() || !c.inside(p) || !p.getMainHandItem().has(DataComponents.WEAPON) || offended(p, now)) {
			DRAWN.remove(p.getUUID());
			return;
		}
		Long since = DRAWN.get(p.getUUID());
		if (since == null) {
			if (CastleCourts.nearest(level, f, p, 24.0) instanceof PathfinderMob by) {
				DRAWN.put(p.getUUID(), now);
				by.getLookControl().setLookAt(p, 30.0F, 30.0F);
				Speech.sayTo(level, by, p, Component.translatable("talk.jaymoskingdoms.cathedral.sheathe." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
			}
		} else if (now - since >= DRAWN_TICKS) {
			offence(level, f, p, now);
		}
	}

	private static boolean offended(ServerPlayer p, long now) {
		return ANGERED.getOrDefault(p.getUUID(), 0L) > now;
	}

	/** A blow struck by a player inside the cathedral (a monster's no matter). */
	private static void struck(ServerLevel level, ServerPlayer p, LivingEntity hurt) {
		if (level != level.getServer().overworld() || hurt instanceof net.minecraft.world.entity.monster.Enemy) {
			return;
		}
		Faction f = Factions.at(level.getServer(), level, hurt.blockPosition());
		if (sacred(level.getServer(), f) && CastleCourts.of(level.getServer(), f).inside(hurt) && !offended(p, level.getGameTime())) {
			offence(level, f, p, level.getGameTime());
		}
	}

	/** Every realm that keeps the Truth thinks the worse of {@code p}, once a day at most; the cathedral's own guards go for them. */
	static void offence(ServerLevel level, Faction f, ServerPlayer p, long now) {
		ANGERED.put(p.getUUID(), now + DAY);
		DRAWN.remove(p.getUUID());
		MinecraftServer server = level.getServer();
		for (Faction other : Factions.all(server)) {
			if (!other.fallen() && other.type().isRealm() && (other.id() == f.id() || RealmFaiths.patron(server, other) == Patron.TRUTH)) {
				Reputation.change(p, other, other.id() == f.id() ? DRAWN_NAME * 2 : DRAWN_NAME);
			}
		}
		PathfinderMob by = CastleCourts.nearest(level, f, p, 48.0);
		if (by != null) {
			Speech.say(level, by, Component.translatable("talk.jaymoskingdoms.cathedral.drawn." + level.getRandom().nextInt(LINES)), Speech.RED, 32.0);
		}
		for (Worker w : Workers.near(level, p.getBoundingBox().inflate(48.0), w -> w.factionId() == f.id() && w.mob().isAlive() && w.role() == Folk.GUARD)) {
			Rulers.charge(w.mob(), p);
		}
		Post.report(p.getUUID(), Component.translatable("message.jaymoskingdoms.cathedral.drawn", f.name()));
	}
}
