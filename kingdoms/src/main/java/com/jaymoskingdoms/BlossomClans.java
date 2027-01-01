package com.jaymoskingdoms;

import com.jaymoskingdoms.seas.Mohknee;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * The two clans of the Blossom land (Andy's ck-3: theblackchimera's two samurai clans from Chimera's Knights, under our own
 * names). The Akane fly red and take a stranger kindly; the Sumi fly black, keep a warlord's temper, and their guards take
 * any stranger for a foe until he has earned better. Every realm among Mohknee's cherry trees is of one of them: the first of
 * each clan is its own realm, under its daimyo, and every realm that rises after swears to the nearer clan as a fiefdom.
 * Every Blossom village swears to the nearest clan realm ({@link Relations#vassalize}: it stays a village, the realm its
 * lord), takes the clan's colour, and its two great standards ({@link BlossomArmour}'s sashimono) go up by its bell.
 * <p>
 * Where the clans show: their arms ({@link Outfits#heraldry}), the guards' lacquer and ranks ({@link GuardKit},
 * {@link EasternWear}, {@link BlossomVillages}), the daimyo's war harness ({@link RoyalDress}), the ruler's temper
 * ({@link Tempers#of}) and a stranger's standing with them ({@link Reputation}). They fight as the pack's NPCs fight.
 */
public final class BlossomClans {
	/** A clan: its colour, its arms (charge tincture, ordinary, device or -1), a stranger's standing, and its rulers' temper. */
	enum Clan {
		/** A white sun within a scalloped border on red. */
		AKANE("akane", DyeColor.RED, DyeColor.WHITE, 13, 2, 100, Tempers.Temper.NOBLE),
		/** A red disc on black. */
		SUMI("sumi", DyeColor.BLACK, DyeColor.RED, 10, -1, -150, Tempers.Temper.WARLORD);

		final String key;
		final DyeColor color, charge;
		final int ordinary, device, welcome;
		final Tempers.Temper temper;

		Clan(String key, DyeColor color, DyeColor charge, int ordinary, int device, int welcome, Tempers.Temper temper) {
			this.key = key;
			this.color = color;
			this.charge = charge;
			this.ordinary = ordinary;
			this.device = device;
			this.welcome = welcome;
			this.temper = temper;
		}

		/** Its lacquer among theblackchimera's four ("red", "black"). */
		String lacquer() {
			return EasternWear.lacquer(this.color.getTextureDiffuseColor() & 0xFFFFFF);
		}

		Component title() {
			return Component.translatable("clan.jaymoskingdoms." + this.key);
		}
	}

	/** How often (ticks) the cherry lands' realms and villages are looked to. */
	static final int LOOK_TICKS = 20 * 10;
	/** How far from a seat its guards' bows are looked to. */
	static final double GUARD_RANGE = 96.0;
	/** The great standards stand this far from the bell, on its two diagonals (clear of every road and lantern). */
	static final int STANDARD_OFF = 2;
	/** One sworn man in this many is a kensei, a sword master. */
	static final int KENSEI_ONE_IN = 4;

	/** Realm id → its clan (ordinal), on the Overworld. Saved. */
	static final AttachmentType<Map<String, Integer>> CLANS = AttachmentRegistry.create(JaymosKingdoms.id("blossom_clans"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** The same, read once a server starts (it is looked up on every standing a player is judged by). */
	static final Map<Integer, Clan> REALMS = new HashMap<>();

	private BlossomClans() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			REALMS.clear();
			Factions.level(server).getAttachedOrElse(CLANS, Map.of()).forEach((id, clan) -> REALMS.put(Integer.parseInt(id),
				Clan.values()[Math.floorMod(clan, Clan.values().length)]));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> REALMS.clear());
		ServerTickEvents.END_SERVER_TICK.register(BlossomClans::tick);
	}

	// ---- who is of which clan ------------------------------------------------------------------------------------------

	/** The clan {@code f} is of: its own if it is a clan realm, else the highest of its lords' (a village sworn to one). */
	static @Nullable Clan of(MinecraftServer server, @Nullable Faction f) {
		if (f == null || REALMS.isEmpty()) {
			return null;
		}
		Clan found = null;
		Faction at = f;
		for (int hop = 0; hop < 8 && at != null && !at.fallen(); hop++) {
			Clan own = REALMS.get(at.id());
			if (own != null) {
				found = own;
			}
			at = at.overlord() < 0 ? null : Factions.get(server, at.overlord());
		}
		return found;
	}

	/** The clan of the realm {@code f} itself (no lords looked to), for the temper of its ruler. */
	static @Nullable Clan ownClan(Faction f) {
		return REALMS.get(f.id());
	}

	/** What {@code faction} thinks of a stranger it has no word of: its clan's wariness, or nothing. */
	static int welcome(@Nullable MinecraftServer server, int faction) {
		if (server == null || REALMS.isEmpty()) {
			return 0;
		}
		Clan clan = of(server, Factions.get(server, faction));
		return clan == null ? 0 : clan.welcome;
	}

	/**
	 * {@code f} thinks ill of {@code player} only as a clan thinks of any stranger: no hunting party or contract for that
	 * ({@link Hunts}, {@link Assassins}), only its guards' blades in its own land.
	 */
	static boolean wary(ServerPlayer player, Faction f) {
		return of(player.level().getServer(), f) != null && !Reputation.known(player, f.id());
	}

	// ---- the clans taking the land ---------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % LOOK_TICKS != 3) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !level.isPositionEntityTicking(f.seat()) || !Mohknee.on(level, f.seat())) {
				continue;
			}
			if (f.type() == FactionType.KINGDOM && !REALMS.containsKey(f.id()) && !playerLed(f) && BlossomVillages.blossom(level, f)) {
				join(level, f);
			} else if (f.type() == FactionType.VILLAGE && unsworn(server, f) && BlossomVillages.blossom(level, f)) {
				swear(level, f);
			}
			Faction now = Factions.get(server, f.id());
			Clan clan = of(server, now);
			if (clan != null && now != null) {
				bows(level, now);
				HouseCrests.tend(level, now, clan);
				HouseBlades.tend(level, now);
			}
		}
	}

	/** A player's own realm (its ruler one of its members) never joins a clan. */
	private static boolean playerLed(Faction f) {
		return f.leader().isPresent() && f.members().containsKey(f.leader().get());
	}

	/** A village with no lord, or whose lord has fallen. */
	private static boolean unsworn(MinecraftServer server, Faction village) {
		if (village.overlord() < 0) {
			return true;
		}
		Faction lord = Factions.get(server, village.overlord());
		return lord == null || lord.fallen();
	}

	/**
	 * {@code realm}, a new realm among Mohknee's cherry trees, takes a clan: the first is the Akane's, the next the Sumi's
	 * (the two rivals), and once both stand every other swears to the nearer as its fiefdom.
	 */
	static void join(ServerLevel level, Faction realm) {
		MinecraftServer server = level.getServer();
		if (REALMS.containsKey(realm.id())) {
			return;
		}
		Faction akane = head(server, Clan.AKANE), sumi = head(server, Clan.SUMI);
		Clan clan;
		Faction lord = null;
		if (akane == null) {
			clan = Clan.AKANE;
		} else if (sumi == null) {
			clan = Clan.SUMI;
		} else {
			lord = akane.seat().distSqr(realm.seat()) <= sumi.seat().distSqr(realm.seat()) ? akane : sumi;
			clan = lord == akane ? Clan.AKANE : Clan.SUMI;
		}
		record(level, realm.id(), clan);
		Factions.update(server, realm.id(), f -> f.withColor(clan.color));
		if (lord != null) {
			Relations.vassalize(server, realm.id(), lord.id());
		} else {
			Faction rival = head(server, clan == Clan.AKANE ? Clan.SUMI : Clan.AKANE);
			if (rival != null) {
				Relations.set(server, realm.id(), rival.id(), Relation.RIVAL);
			}
		}
		JaymosKingdoms.LOGGER.info("{} is of the {} clan{}", realm.name(), clan.key, lord == null ? ", its own realm" : ", sworn to " + lord.name());
	}

	/** {@code village} swears to the nearest standing clan realm, takes its colour, and raises its standards by the bell. */
	static void swear(ServerLevel level, Faction village) {
		MinecraftServer server = level.getServer();
		Faction lord = null;
		double best = Double.MAX_VALUE;
		for (Map.Entry<Integer, Clan> entry : REALMS.entrySet()) {
			Faction realm = Factions.get(server, entry.getKey());
			if (realm == null || realm.fallen() || !realm.type().isRealm()) {
				continue;
			}
			double far = realm.seat().distSqr(village.seat());
			if (far < best) {
				best = far;
				lord = realm;
			}
		}
		if (lord == null) {
			return;
		}
		Relations.vassalize(server, village.id(), lord.id());
		Clan clan = of(server, Factions.get(server, village.id()));
		if (clan == null) {
			return;
		}
		Factions.update(server, village.id(), f -> f.withColor(clan.color));
		standards(level, village.seat(), clan);
		JaymosKingdoms.LOGGER.info("The Blossom village of {} swore to {} ({} clan)", village.name(), lord.name(), clan.key);
	}

	/** The clan's own realm: its standing realm that answers to no one (the oldest), or any standing realm of it. */
	static @Nullable Faction head(MinecraftServer server, Clan clan) {
		Faction any = null, top = null;
		for (Map.Entry<Integer, Clan> entry : REALMS.entrySet()) {
			if (entry.getValue() != clan) {
				continue;
			}
			Faction realm = Factions.get(server, entry.getKey());
			if (realm == null || realm.fallen() || !realm.type().isRealm()) {
				continue;
			}
			if (any == null || realm.id() < any.id()) {
				any = realm;
			}
			if (realm.overlord() < 0 && (top == null || realm.id() < top.id())) {
				top = realm;
			}
		}
		return top != null ? top : any;
	}

	private static void record(ServerLevel level, int realm, Clan clan) {
		REALMS.put(realm, clan);
		Map<String, Integer> saved = new HashMap<>(level.getAttachedOrElse(CLANS, Map.of()));
		saved.put(Integer.toString(realm), clan.ordinal());
		level.setAttached(CLANS, Map.copyOf(saved));
	}

	/** The clan's two great standards on the bell's diagonals, where the ground is firm and clear. */
	static void standards(ServerLevel level, BlockPos bell, Clan clan) {
		Block standard = BuiltInRegistries.BLOCK.getOptional(JaymosKingdoms.id("sashimono_big_" + clan.lacquer())).orElse(null);
		if (standard == null) {
			return;
		}
		int[][] spots = {{STANDARD_OFF, STANDARD_OFF}, {-STANDARD_OFF, -STANDARD_OFF}};
		Direction[] faces = {Direction.SOUTH, Direction.NORTH};
		for (int i = 0; i < spots.length; i++) {
			BlockPos at = bell.offset(spots[i][0], 0, spots[i][1]);
			BlockState state = standard.defaultBlockState();
			if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
				state = state.setValue(BlockStateProperties.HORIZONTAL_FACING, faces[i]);
			}
			if (level.getBlockState(at).isAir() && level.getBlockState(at.above()).isAir() && state.canSurvive(level, at)) {
				DoublePlantBlock.placeAt(level, state, at, Block.UPDATE_ALL);
			}
		}
	}

	// ---- the ranks -------------------------------------------------------------------------------------------------------

	/** {@code sworn}, one of a clan's sworn men, is one of its kensei, the sword masters (the same man always is, or never). */
	static boolean kensei(Entity sworn) {
		return kensei(sworn.getUUID().hashCode());
	}

	private static boolean kensei(int hash) {
		return Math.floorMod(hash >>> 4, KENSEI_ONE_IN) == 0;
	}

	/**
	 * With MCA: a clan settlement's own MCA guards, in the clan's lacquer, each in what his rank wears ({@link #wear}).
	 * What they carry is their kit's ({@link GuardKit}).
	 */
	static void dress(ServerLevel level, Faction f, Villager v, Clan clan) {
		int who = GuardKit.who(v, f);
		if (who == 0 || who == GuardKit.GUN) {
			who = GuardKit.MIL;
		}
		dress(v, clan, rank(who, v.getUUID().hashCode()), IronVeins.near(level, f));
	}

	/** A clan's man out on the roads ({@link ClanPatrols}), away from any kit: a sworn samurai, some of them kensei, or the levy. */
	static void dress(Villager v, Clan clan) {
		dress(v, clan, !BlossomVillages.sworn(v) ? Rank.LEVY : kensei(v) ? Rank.KENSEI : Rank.SWORN, false);
	}

	/** One of a clan's levy out on the roads, straw hat and all, whoever he is. */
	static void levy(Villager v, Clan clan) {
		dress(v, clan, Rank.LEVY, false);
	}

	private static void dress(Villager v, Clan clan, Rank rank, boolean iron) {
		// (his coat or his mask is put on him once: one that was taken off him since stays taken)
		boolean face = v.getItemBySlot(EquipmentSlot.FEET).isEmpty() && !wear(clan, rank, 3, v.getUUID().hashCode(), iron).isEmpty() && v.addTag(FACE_TAG);
		if (face || !v.getItemBySlot(EquipmentSlot.CHEST).is(wear(clan, rank, 1, v.getUUID().hashCode(), iron).getItem())) {
			for (int i = 0; i < SLOTS.length; i++) {
				put(v, SLOTS[i], wear(clan, rank, i, v.getUUID().hashCode(), iron));
			}
		}
	}

	/** What a clan's man is to it: its levy, a spearman, a sworn samurai, a sword master, the captain. */
	enum Rank {
		LEVY, SPEAR, SWORN, KENSEI, CAPTAIN
	}

	private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
	/** On a clan's man once his coat or his mask was put on him. */
	private static final String FACE_TAG = "jaymoskingdoms.clan_face";
	/** What a sword master hides his face behind. */
	private static final String[] MASKS = {"red_oni_mask", "gilded_oni_mask", "hannya_mask", "wolf_menpo"};

	/** The rank of a man who serves as {@code who} ({@link GuardKit#who}): the veterans are kensei, and some of the sworn ({@link #kensei}). */
	static Rank rank(int who, int hash) {
		return switch (who) {
			case GuardKit.LEAD -> Rank.CAPTAIN;
			case GuardKit.VET -> Rank.KENSEI;
			case GuardKit.KN -> kensei(hash) ? Rank.KENSEI : Rank.SWORN;
			case GuardKit.SOL -> BlossomVillages.sworn(hash) ? Rank.SWORN : Rank.SPEAR;
			default -> Rank.LEVY;
		};
	}

	/**
	 * What a clan's man of {@code rank} wears in armour slot {@code i} (0 the helm to 3 the boots, where the coats and masks
	 * go): the levy the light ashigaru armour under the sandogasa; a spearman the ashigaru's, the heavy one where the clan
	 * has {@code iron} by; the sworn a samurai's; a sword master the same behind a mask; the captain under horns, in a
	 * jinbaori of the clan's colour (the Akane's is made with the armour, so he has a mask as well).
	 */
	static ItemStack wear(Clan clan, Rank rank, int i, int hash, boolean iron) {
		String lacquer = clan.lacquer();
		String mask = MASKS[Math.floorMod(hash >>> 9, MASKS.length)];
		String name = switch (rank) {
			case LEVY -> new String[] {"sandogasa", "light_ashigaru_armour_" + lacquer, "ashigaru_leggings_" + lacquer, ""}[i];
			case SPEAR -> new String[] {"kabuto_" + lacquer, (iron ? "heavy_ashigaru_armour_" : "ashigaru_armour_") + lacquer, "ashigaru_leggings_" + lacquer, ""}[i];
			case SWORN -> new String[] {"kabuto_" + lacquer + ((hash >>> 6 & 1) == 0 ? "" : "_halfmask"), "samurai_armour_" + lacquer, "samurai_leggings_" + lacquer, ""}[i];
			case KENSEI -> new String[] {"kabuto_" + lacquer, "samurai_armour_" + lacquer, "samurai_leggings_" + lacquer, mask}[i];
			case CAPTAIN -> clan == Clan.AKANE
				? new String[] {"kabuto_" + lacquer + "_horned", "samurai_armour_jinbaori", "samurai_leggings_" + lacquer, mask}[i]
				: new String[] {"kabuto_" + lacquer + "_horned_menpo", "samurai_armour_" + lacquer, "samurai_leggings_" + lacquer, "jinbaori_" + lacquer}[i];
		};
		return name.isEmpty() ? ItemStack.EMPTY : BlossomArmour.piece(name);
	}

	private static void put(LivingEntity mob, EquipmentSlot slot, ItemStack stack) {
		if (!stack.isEmpty()) {
			mob.setItemSlot(slot, stack);
		}
	}

	/** A clan's archers draw the yumi: any other bow in an archer's hands near {@code f}'s seat is changed for one. */
	private static void bows(ServerLevel level, Faction f) {
		ItemStack yumi = EasternArms.stack("yumi");
		if (yumi.isEmpty()) {
			return;
		}
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, new AABB(f.seat()).inflate(GUARD_RANGE),
			m -> m.isAlive() && GuardKit.archer(m) && m.getMainHandItem().getItem() instanceof BowItem && !m.getMainHandItem().is(yumi.getItem()))) {
			if (GuardKit.serves(m) != null && GuardKit.serves(m).id() == f.id()) {
				m.setItemSlot(EquipmentSlot.MAINHAND, yumi.copy());
			}
		}
	}

	/** The daimyo's war harness, for a clan realm's ruler when he arms: the horned kabuto and the lord's armour in its lacquer. */
	static @Nullable ItemStack daimyo(Clan clan, PathfinderMob ruler, EquipmentSlot slot) {
		String lacquer = clan.lacquer();
		return switch (slot) {
			case HEAD -> BlossomArmour.piece("daimyo_kabuto_" + lacquer + "_horned" + (1 + Math.floorMod(ruler.getUUID().hashCode(), 7)));
			case CHEST -> BlossomArmour.piece("daimyo_samurai_armour_" + lacquer);
			// the lord's armour is one suit, its skirt and all: nothing under it
			case LEGS, FEET -> ItemStack.EMPTY;
			default -> null;
		};
	}
}
