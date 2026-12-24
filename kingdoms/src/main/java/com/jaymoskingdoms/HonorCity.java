package com.jaymoskingdoms;

import com.jaymoskingdoms.forms.Duels;
import com.jaymoskingdoms.money.Money;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.BlockPosTracker;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Honor City, the one proud kingdom of knights out in the far sea, by Andy's picks of 2026-12-24. {@link HighCitadels} and
 * {@link FarRealms} found it as they do the other realms cut from maps; what is its own:
 * <ul>
 * <li><b>The guard</b>: about twice as many as the richest kingdom's, all in steel, and <b>the order</b>: {@value #ORDER} knights in
 * the best armour there is, a fallen knight's place filled from the guard, one a day ({@link #issued}, {@link #order}).</li>
 * <li><b>The great siege</b>: nobody wins its crown any other way ({@link #barred}). A banner stands at its seat only with
 * {@value #HOST} fighters on that side and {@value #ENGINES} siege engines before the walls ({@link #refuses}), and must be held
 * three days ({@link #hold}) while its knights try to tear it down ({@link #defend}). Its ruler slain, an heir follows; a war lost
 * on points costs it tribute, never its freedom.</li>
 * <li><b>Squire to knight</b>: whoever asks the order's master may serve ({@link #talk}). Three steps: a night's vigil kept inside
 * the walls, {@value #FOES} raiders and monsters slain where people live, and a fair bout with the master.</li>
 * <li>Whoever stands within its walls has found it: the life-story road of the Honor City Squire is open to them. The way there is
 * told in pieces ({@link HonorHints}).</li>
 * </ul>
 * Cost: once a second, each player's place against its walls and one look at its state; every five seconds, with a player near,
 * its guards looked over; at a kill, two attachment reads.
 */
final class HonorCity {
	/** The knights of the order, and how much more each can take and deal than a guard. */
	static final int ORDER = 20;
	private static final double KNIGHT_HEALTH = 40.0, KNIGHT_DAMAGE = 5.0, KNIGHT_TOUGH = 6.0;
	/** What a siege of it takes: fighters on that side, engines within reach of its seat (blocks), and how long its seat is held (ticks). */
	static final int HOST = 60, ENGINES = 2;
	static final double ENGINE_RANGE = 200.0;
	static final long HOLD = 72000L;
	/** As many of its guards go for a banner at once. */
	private static final int SALLY = 6;
	/** A squire's three steps: how long the vigil lasts (ticks awake inside the walls by night), and foes slain near a settlement's seat (blocks). */
	static final int STEPS = 3, VIGIL = 6000, FOES = 12;
	private static final double FOE_RANGE = 128.0;
	/** The master in the last bout: health, blow, time between blows (ticks). */
	private static final double MASTER_HEALTH = 140.0;
	private static final float MASTER_HARM = 8.0F;
	private static final int MASTER_PACE = 19;
	/** What the city thinks the more of you for each step, and for your knighthood. */
	private static final int STEP_NAME = 60, KNIGHT_NAME = 300;
	private static final String MASTER = "honor_master";
	private static final int LINES = 3;
	static final String FOUND_DEED = "honor.found";

	/** The city's own: its knights, the day one was last raised to the order, its master, and who last took its seat in a siege. */
	record State(List<String> knights, long raised, String master, String victor) {
		static final State NEW = new State(List.of(), -1L, "", "");
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.listOf().optionalFieldOf("knights", List.of()).forGetter(State::knights),
			Codec.LONG.optionalFieldOf("raised", -1L).forGetter(State::raised),
			Codec.STRING.optionalFieldOf("master", "").forGetter(State::master),
			Codec.STRING.optionalFieldOf("victor", "").forGetter(State::victor)).apply(i, State::new));
	}

	/** A squire's service: steps done, ticks of the vigil kept, foes slain, and the day a bout was last lost. */
	record Squire(int steps, int vigil, int foes, long lost) {
		static final Squire NEW = new Squire(0, 0, 0, -1L);
		static final Codec<Squire> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("steps").forGetter(Squire::steps),
			Codec.INT.optionalFieldOf("vigil", 0).forGetter(Squire::vigil),
			Codec.INT.optionalFieldOf("foes", 0).forGetter(Squire::foes),
			Codec.LONG.optionalFieldOf("lost", -1L).forGetter(Squire::lost)).apply(i, Squire::new));

		boolean knight() {
			return this.steps >= STEPS;
		}

		/** What the step under way asks has been done (the third is the bout itself). */
		boolean ready() {
			return this.steps == 0 && this.vigil >= VIGIL || this.steps == 1 && this.foes >= FOES;
		}
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("honor_city"), builder -> builder.persistent(State.CODEC));
	/** On a player in the order's service. */
	static final AttachmentType<Squire> SQUIRE = AttachmentRegistry.create(JaymosKingdoms.id("honor_squire"),
		builder -> builder.persistent(Squire.CODEC).copyOnDeath());
	/** On one of the city's guards who is a knight of the order. */
	static final AttachmentType<Boolean> KNIGHT = AttachmentRegistry.create(JaymosKingdoms.id("honor_knight"), builder -> builder.persistent(Codec.BOOL));

	private HonorCity() {
	}

	static void register() {
		FarFolk.role(MASTER, HonorCity::talk);
		ServerTickEvents.END_SERVER_TICK.register(HonorCity::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			if (!(dead.level() instanceof ServerLevel level)) {
				return;
			}
			if (dead.hasAttached(KNIGHT) || MASTER.equals(FarFolk.roleOf(dead))) {
				fell(level, dead);
			} else if (source.getEntity() instanceof ServerPlayer p && p.getAttached(SQUIRE) instanceof Squire s && s.steps() == 1 && s.foes() < FOES) {
				slain(level, p, s, dead);
			}
		});
	}

	// ---- which realm ---------------------------------------------------------------------------------------------------

	static boolean is(@Nullable MinecraftServer server, @Nullable Faction f) {
		return FarRealms.is(server, f, FarRealms.HONOR);
	}

	/** The city, if it has been founded and stands. */
	static @Nullable Faction realm(MinecraftServer server) {
		for (var e : CastleCourts.all(server).entrySet()) {
			if (e.getValue().castle().equals(FarRealms.HONOR)) {
				Faction f = Factions.get(server, Integer.parseInt(e.getKey()));
				if (f != null && !f.fallen()) {
					return f;
				}
			}
		}
		return null;
	}

	static State state(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(STATE, State.NEW);
	}

	private static void put(MinecraftServer server, State s) {
		server.overworld().setAttached(STATE, s);
	}

	static boolean within(MinecraftServer server, Faction city, LivingEntity e) {
		return e.level() == server.overworld() && CastleCourts.of(server, city) instanceof CastleCourts.Court c && c.inside(e);
	}

	// ---- every second --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 13) {
			return;
		}
		Faction city = realm(server);
		if (city == null) {
			return;
		}
		ServerLevel level = server.overworld();
		boolean night = Vampires.night(level.getOverworldClockTime());
		for (ServerPlayer p : level.players()) {
			if (p.isSpectator() || !p.isAlive() || !within(server, city, p)) {
				continue;
			}
			found(p);
			if (night && !p.isSleeping()) {
				watched(p, 20);
			}
		}
		if (server.getTickCount() % 100 == 13 && Raids.playerNear(level, city.seat(), CastleCourts.COURT_RANGE)) {
			order(level, city);
		}
	}

	/** {@code p} has stood in it: they know where it is, and its road is open to them. */
	static void found(ServerPlayer p) {
		if (!FarPlaces.known(p, FarRealms.HONOR)) {
			FarPlaces.learn(p, FarRealms.HONOR);
			Deeds.done(p, FOUND_DEED);
		}
	}

	// ---- the order -----------------------------------------------------------------------------------------------------

	/** (from {@link FarRealms#settled}, once its hall is held) The master and the first twenty take their places. */
	static void open(ServerLevel level, Faction city) {
		order(level, city);
	}

	private static List<PathfinderMob> guards(ServerLevel level, Faction city, double range) {
		return Workers.near(level, new AABB(city.seat()).inflate(range), w -> w.factionId() == city.id() && w.role() == Folk.GUARD && w.mob().isAlive()
			&& !w.mob().isBaby()).stream().map(Worker::mob).toList();
	}

	/** The order made up to its number (all at once at its founding, then one a day), its knights as hardy as they should be, and its master at hand. */
	static void order(ServerLevel level, Faction city) {
		MinecraftServer server = level.getServer();
		State s = state(server);
		long today = Production.day(server);
		List<PathfinderMob> guards = guards(level, city, CastleCourts.COURT_RANGE);
		List<String> knights = new ArrayList<>(s.knights());
		boolean first = s.raised() < 0L;
		int room = first ? ORDER - knights.size() : knights.size() < ORDER && s.raised() < today ? 1 : 0;
		for (PathfinderMob m : guards) {
			if (room > 0 && !m.hasAttached(KNIGHT) && !Downed.isDowned(m)) {
				raise(m);
				knights.add(m.getStringUUID());
				room--;
			}
			if (m.hasAttached(KNIGHT)) {
				harden(m);
			}
		}
		String master = s.master();
		if (master.isEmpty() && (first || s.raised() < today)) {
			Castle.Keep keep = Factions.keep(server, city.id());
			Villager v = FarFolk.person(level, keep == null ? city.seat() : keep.hall(), 10, MASTER, VillagerProfession.WEAPONSMITH, null);
			if (v != null) {
				AttributeInstance health = v.getAttribute(Attributes.MAX_HEALTH);
				if (health != null) {
					health.setBaseValue(MASTER_HEALTH);
					v.setHealth(v.getMaxHealth());
				}
				master = v.getStringUUID();
			}
		}
		if (knights.size() != s.knights().size() || !master.equals(s.master())) {
			put(server, new State(List.copyOf(knights), today, master, s.victor()));
		}
	}

	/** {@code m} is a knight of the order from now on, and is kitted out afresh as one ({@link GuardKit}). */
	static void raise(PathfinderMob m) {
		m.setAttached(KNIGHT, true);
		m.removeAttached(GuardKit.KIT);
		harden(m);
	}

	private static void harden(PathfinderMob m) {
		if (FarRealms.better(m.getAttribute(Attributes.MAX_HEALTH), "honor_knight", KNIGHT_HEALTH)) {
			FarRealms.better(m.getAttribute(Attributes.ATTACK_DAMAGE), "honor_knight", KNIGHT_DAMAGE);
			FarRealms.better(m.getAttribute(Attributes.ARMOR_TOUGHNESS), "honor_knight", KNIGHT_TOUGH);
			m.setHealth(m.getMaxHealth());
			for (EquipmentSlot slot : EquipmentSlot.values()) {
				if (slot.isArmor()) {
					m.setDropChance(slot, 0.0F);
				}
			}
		}
	}

	private static void fell(ServerLevel level, LivingEntity dead) {
		MinecraftServer server = level.getServer();
		State s = state(server);
		String id = dead.getStringUUID();
		put(server, new State(s.knights().stream().filter(k -> !k.equals(id)).toList(), Production.day(server), s.master().equals(id) ? "" : s.master(), s.victor()));
	}

	private static final ArmorType[] ARMOUR = {ArmorType.HELMET, ArmorType.CHESTPLATE, ArmorType.LEGGINGS, ArmorType.BOOTS};
	private static final Item[] NETHERITE = {Items.NETHERITE_HELMET, Items.NETHERITE_CHESTPLATE, Items.NETHERITE_LEGGINGS, Items.NETHERITE_BOOTS};

	/**
	 * (from {@link FarRealms#issued}) What one of its guards is given for a place of their kit (0 to 3 the armour, 4 the blade, 5 the
	 * shield, then the harness): steel for the guard, the old world's own plate, the city's colours and a full harness for the order.
	 */
	static @Nullable ItemStack issued(ServerLevel level, Faction city, LivingEntity m, int place) {
		boolean knight = m.hasAttached(KNIGHT);
		Outfits.Heraldry arms = Outfits.heraldry(city, level.getServer());
		if (place < ARMOUR.length) {
			ItemStack piece = new ItemStack(knight ? NETHERITE[place] : Armory.STEEL_PLATE_PIECES.get(ARMOUR[place]));
			Ranks.trim(level, piece, arms);
			return knight && place == 1 ? Capes.cape(piece, arms) : piece;
		}
		if (place == GuardKit.MAINHAND) {
			return knight ? new ItemStack(Items.NETHERITE_SWORD) : SteelRealms.blade(new ItemStack(Items.IRON_SWORD));
		}
		if (place == GuardKit.OFFHAND) {
			return Ranks.shield(level, arms);
		}
		return !knight ? null : switch (Harness.Slot.values()[place - GuardKit.HARNESS]) {
			case SHOULDERS -> HeraldryArmour.stack("plate_spaulders");
			case ARMS -> HeraldryArmour.stack("plate_arm_harness");
			case HANDS -> HeraldryArmour.stack("plate_gauntlets");
			case THIGHS -> HeraldryArmour.stack("plate_cuisses");
			case SHINS -> HeraldryArmour.stack("plate_greaves");
			default -> null;
		};
	}

	// ---- the great siege -----------------------------------------------------------------------------------------------

	/** Why {@code side} may not plant a banner on {@code target}'s land yet (a message's key), or null: only the seat, and only with a host and engines. */
	static @Nullable String refuses(ServerLevel level, int side, Faction target, boolean seat) {
		if (!is(level.getServer(), target)) {
			return null;
		}
		if (!seat) {
			return "message.jaymoskingdoms.honor.land";
		}
		if (Wars.army(level.getServer(), side) < HOST) {
			return "message.jaymoskingdoms.honor.host";
		}
		return engines(level, target) < ENGINES ? "message.jaymoskingdoms.honor.engines" : null;
	}

	/** Siege engines standing finished within reach of the city's seat. */
	private static int engines(ServerLevel level, Faction city) {
		return level.getEntitiesOfClass(SiegeEngine.class, new AABB(city.seat()).inflate(ENGINE_RANGE), e -> e.isAlive() && e.finished()).size();
	}

	/** How long a banner at {@code target}'s seat must be held: {@code usual}, or three days at Honor City's. */
	static long hold(MinecraftServer server, Faction target, long usual) {
		return is(server, target) ? HOLD : usual;
	}

	/** Its guards near a banner at its seat go for it; true if one stands close enough to pause the holding. {@code torn} is run by one who reaches it. */
	static boolean defend(ServerLevel level, Faction city, BlockPos banner, double range, double holds, double reach, java.util.function.Consumer<PathfinderMob> torn) {
		Vec3 at = Vec3.atCenterOf(banner);
		List<PathfinderMob> able = guards(level, city, range + Math.sqrt(city.seat().distSqr(banner))).stream()
			.filter(m -> m.distanceToSqr(at) <= range * range && !Downed.isDowned(m) && !Captives.bound(m))
			.sorted(Comparator.comparingDouble(m -> m.distanceToSqr(at))).toList();
		if (able.isEmpty()) {
			return false;
		}
		PathfinderMob nearest = able.getFirst();
		if (nearest.distanceToSqr(at) <= reach * reach) {
			torn.accept(nearest);
			return true;
		}
		able.stream().filter(m -> m.getTarget() == null).limit(SALLY).forEach(m -> {
			m.stopSleeping();
			BehaviorUtils.setWalkAndLookTargetMemories(m, new BlockPosTracker(banner), 0.8F, 1);
		});
		return nearest.distanceToSqr(at) <= holds * holds;
	}

	/** A banner stands at the city's seat in {@code war}: the war isn't called off on points while it does. */
	static boolean besieged(MinecraftServer server, WarData.War war) {
		return WarData.banners(server).stream().anyMatch(b -> b.war() == war.id() && b.seat() && is(server, Factions.get(server, b.target())));
	}

	/** Its seat was held three days: {@code by} planted the banner, and may have the crown. */
	static void taken(MinecraftServer server, Faction target, @Nullable UUID by) {
		if (is(server, target)) {
			State s = state(server);
			put(server, new State(s.knights(), s.raised(), s.master(), by == null ? "" : by.toString()));
		}
	}

	/** {@code player} may not have {@code f}'s crown: it is Honor City's, and they never took it in a siege. */
	static boolean barred(@Nullable MinecraftServer server, @Nullable Faction f, UUID player) {
		return is(server, f) && !state(server).victor().equals(player.toString());
	}

	// ---- squire to knight ----------------------------------------------------------------------------------------------

	static int steps(Player p) {
		Squire s = p.getAttached(SQUIRE);
		return s == null ? 0 : s.steps();
	}

	static void enrol(ServerPlayer p) {
		if (!p.hasAttached(SQUIRE)) {
			p.setAttached(SQUIRE, Squire.NEW);
		}
	}

	/** {@code p} was awake inside the walls for {@code ticks} of a night. */
	static void watched(ServerPlayer p, int ticks) {
		Squire s = p.getAttached(SQUIRE);
		if (s != null && s.steps() == 0 && s.vigil() < VIGIL) {
			int now = Math.min(VIGIL, s.vigil() + ticks);
			p.setAttached(SQUIRE, new Squire(0, now, s.foes(), s.lost()));
			if (now >= VIGIL) {
				Post.report(p.getUUID(), Component.translatable("message.jaymoskingdoms.honor.vigil"));
			}
		}
	}

	/** {@code p}, a squire at the second step, brought {@code dead} down: it counts if it preyed on people, and somebody lives near. */
	private static void slain(ServerLevel level, ServerPlayer p, Squire s, LivingEntity dead) {
		MinecraftServer server = level.getServer();
		boolean foe = dead instanceof Enemy || dead instanceof Worker w && Factions.get(server, w.factionId()) instanceof Faction of && of.type() == FactionType.BARBARIAN;
		if (!foe || level != server.overworld()) {
			return;
		}
		Faction near = Factions.around(server, level, dead.blockPosition(), FOE_RANGE);
		if (near == null || near.type() == FactionType.BARBARIAN) {
			return;
		}
		p.setAttached(SQUIRE, new Squire(s.steps(), s.vigil(), s.foes() + 1, s.lost()));
		if (s.foes() + 1 >= FOES) {
			Post.report(p.getUUID(), Component.translatable("message.jaymoskingdoms.honor.foes"));
		}
	}

	private static void talk(ServerLevel level, ServerPlayer p, Villager who, String role) {
		Faction city = realm(level.getServer());
		Squire s = p.getAttached(SQUIRE);
		if (s != null && s.knight()) {
			FarFolk.say(level, who, p, "honor.knight", LINES);
			return;
		}
		if (city == null || Reputation.get(p, city.id()) < Reputation.WELCOME || !FarRealms.clean(p)) {
			FarFolk.say(level, who, p, "honor.unworthy", LINES);
			return;
		}
		if (s == null) {
			FarFolk.ask(p, who, line(level, "honor.welcome"), List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.honor.serve"), q -> {
				enrol(q);
				Speech.sayTo(level, who, q, Component.translatable("talk.jaymoskingdoms.honor.step.0"), Speech.WHITE);
			})));
			return;
		}
		if (s.ready()) {
			passed(level, p, who, city);
			return;
		}
		if (s.steps() < 2) {
			Speech.sayTo(level, who, p, s.steps() == 0 ? Component.translatable("talk.jaymoskingdoms.honor.step.0")
				: Component.translatable("talk.jaymoskingdoms.honor.step.1", s.foes(), FOES), Speech.WHITE);
			return;
		}
		if (s.lost() == Production.day(level.getServer())) {
			FarFolk.say(level, who, p, "honor.tomorrow", LINES);
			return;
		}
		FarFolk.ask(p, who, Component.translatable("talk.jaymoskingdoms.honor.step.2"),
			List.of(Menus.Choice.of(Component.translatable("menu.jaymoskingdoms.honor.bout"), q -> bout(level, q, who))));
	}

	private static Component line(ServerLevel level, String key) {
		return Component.translatable("talk.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES));
	}

	private static void bout(ServerLevel level, ServerPlayer p, Villager master) {
		if (steps(p) != 2) {
			return;
		}
		boolean on = Duels.bout(level, p, master, MASTER_HARM, MASTER_PACE, outcome -> {
			if (outcome == Duels.Outcome.OFF) {
				return;
			}
			master.setHealth(master.getMaxHealth());
			Faction city = realm(level.getServer());
			if (outcome == Duels.Outcome.WON && city != null) {
				passed(level, p, master, city);
			} else {
				Squire s = p.getAttachedOrElse(SQUIRE, Squire.NEW);
				p.setAttached(SQUIRE, new Squire(s.steps(), s.vigil(), s.foes(), Production.day(level.getServer())));
				FarFolk.say(level, master, p, "honor.lost", LINES);
			}
		});
		if (!on) {
			FarFolk.say(level, master, p, "school.hurt", LINES);
		}
	}

	/** The step under way is done: on to the next, or a knight, armed as the city's guard is and in its colours. */
	static void passed(ServerLevel level, ServerPlayer p, LivingEntity who, Faction city) {
		Squire s = p.getAttachedOrElse(SQUIRE, Squire.NEW);
		if (s.knight()) {
			return;
		}
		Squire next = new Squire(s.steps() + 1, s.vigil(), s.foes(), -1L);
		p.setAttached(SQUIRE, next);
		Reputation.change(p, city, next.knight() ? KNIGHT_NAME : STEP_NAME);
		if (!next.knight()) {
			Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.honor.passed." + (next.steps() - 1)), Speech.GOLD);
			return;
		}
		Speech.sayTo(level, who, p, Component.translatable("talk.jaymoskingdoms.honor.knighted"), Speech.GOLD);
		for (ItemStack piece : armour(level, city)) {
			Money.give(p, piece);
		}
		Post.report(p.getUUID(), Component.translatable("message.jaymoskingdoms.honor.knight", city.name()).withStyle(ChatFormatting.GOLD));
	}

	/** A new knight's arms: the guard's steel in the city's colours, with the order's cape, its shield and a steel blade. */
	static List<ItemStack> armour(ServerLevel level, Faction city) {
		Outfits.Heraldry arms = Outfits.heraldry(city, level.getServer());
		List<ItemStack> out = new ArrayList<>();
		for (ArmorType type : ARMOUR) {
			ItemStack piece = new ItemStack(Armory.STEEL_PLATE_PIECES.get(type));
			Ranks.trim(level, piece, arms);
			out.add(type == ArmorType.CHESTPLATE ? Capes.cape(piece, arms) : piece);
		}
		out.add(SteelRealms.blade(new ItemStack(Items.IRON_SWORD)));
		out.add(Ranks.shield(level, arms));
		return out;
	}

	/** Where a squire's story wakes: the city's seat, or where it will stand if nobody has been there yet; null if the world has none. */
	static @Nullable BlockPos where(MinecraftServer server) {
		Faction city = realm(server);
		return city != null ? city.seat() : Lone.find(server.overworld(), JaymosKingdoms.id(FarRealms.HONOR + "_1_1"));
	}
}
