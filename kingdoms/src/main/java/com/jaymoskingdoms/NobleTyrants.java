package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Arsenal;
import com.jaymoskingdoms.night.changelings.Doubles;
import com.jaymoskingdoms.player.faith.CastOut;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03): "a new village type or king temperament that would never send their women to war. like a noble
 * tyrant, doing what is best, and following the truth." The {@link Tempers.Temper#NOBLE_TYRANT}'s law, as Andy answered
 * it on his question page (every answer on the suggestion, with two notes of his own):
 * <ul>
 * <li><b>Whose law.</b> His realm's, and the villages under it or allied to it ({@link #law}). It ends with him: his heir
 * draws a temper of his own, and for a good while after, his folk say how much better it was under the noble tyrant
 * ({@link #NOSTALGIA_DAYS}). A queen can be one, and keeps the same law; some of her men grumble about it.</li>
 * <li><b>His rounds</b> ({@link #meet}). A nod and bread from the stores (when they're full) for those at work or with
 * nothing against them; a hard word for the idle by day; one blow for a villager with a crime on record. A shapeshifter's
 * copy he meets is found out.</li>
 * <li><b>No women at arms.</b> His guards, archers and everyone who marches for him are men ({@link #menOnly}): women
 * already serving lay down their arms and go back to a trade, and men are drafted in their place. In a siege or a raid the
 * women and children go in and bar the doors, and if the guard falls below half the grown men take up their tools as a
 * last levy ({@link #levy}). A woman struck still defends herself; none is called up. A woman sworn to his realm is never
 * called up either, and his war party won't take her ("it's not your fight"); she may fight of her own will. His women
 * won't sign on with a player's company. They see the party off and welcome it home, and a soldier's widow has a pension
 * from the treasury. Now and then a woman who laid down her arms leaves to take them up elsewhere.</li>
 * <li><b>War.</b> His soldiers never strike women or the unarmed ({@link #spares}), carry off no captives, and burn walls
 * and gates, never homes. He never breaks a treaty or a truce; tension with him rises only from real wrongs done him
 * ({@link #wronged}), never from wealth, faster with tyrants and purists, and it eases with noble rulers. A broken word
 * he remembers for good ({@link #grudge}).</li>
 * <li><b>Justice.</b> Only what's proven is judged; nobody in his law takes a bribe; he can't be lied to: a lie to him or
 * at his audience is seen through (a fine, then a flogging), and a lie to his townsfolk that comes out costs double good
 * name. He reads the marks on a player ({@link KarmaMarks}): light earns an audience at once, blood or malice has his
 * guards watch them, the worst marks get no audience at all. Near him or his seat sorcery hides no one: the Ash
 * Whisperer's smoke fails, and those who partake of what The Truth cleanses are named aloud ({@link #name}).</li>
 * </ul>
 */
public final class NobleTyrants {
	// ---- tuning ----
	/** Food in the stores before he hands out bread on his rounds, and the bread he gives. */
	static final int STORES_FULL = 96, ROUND_BREAD = 2;
	/** His blow to a villager with a crime on record: damage (only above this health), and the push. */
	static final float STRIKE_DAMAGE = 1.0F, STRIKE_SPARES = 10.0F;
	static final double STRIKE_PUSH = 0.5;
	/** The working day (time of day) when idleness earns a hard word. */
	static final long DAY_ENDS = 12000L;
	/** How far round his seat sorcery fails, how near him the cursed are named, and how near him a lie counts as told at his audience. */
	static final double SEAT_RANGE = 64.0, NAME_RANGE = 16.0, AUDIENCE_RANGE = 8.0;
	/** A proven crime stays on his books this long (ticks: seven days). */
	static final long PROVEN_TICKS = 24000L * 7;
	/** A lie seen through: the fine (silver), and the flogging after (blows, damage, never below this health, ticks between). */
	static final int LIE_FINE = 3, FLOG_BLOWS = 3, FLOG_GAP = 16;
	static final float FLOG_DAMAGE = 2.0F, FLOG_SPARES = 6.0F;
	/** A lie told to one of his townsfolk that comes out: this much good name, and twice the usual from a tale's lie. */
	static final int LIE_OUT_REP = 6, LIE_WEIGHT = 2;
	/** A broken word with him: good name won with his realm is this much of the usual, for good. */
	static final int BROKEN_GAIN_PERCENT = 50;
	/** Karma: truth that cost you, an outlaw brought in alive, a fine paid in his realm (light); a lie to his face (malice). */
	static final float TRUTH_LIGHT = 3.0F, BROUGHT_LIGHT = 4.0F, FINE_LIGHT = 1.0F, LIE_MALICE = 3.0F;
	/** After his reign, for this many days, his folk talk of it this often a day; a queen's grumbling men, this often a day. */
	static final int NOSTALGIA_DAYS = 60;
	static final float NOSTALGIA_CHANCE = 0.35F, GRUMBLE_CHANCE = 0.3F, ROUND_GRUMBLE = 0.2F;
	/** The last levy: at most this many men, from this far, at this reach, a blow this hard this often (ticks). */
	static final int LEVY_MOST = 8, LEVY_BLOW_TICKS = 20;
	static final double LEVY_RANGE = 48.0, LEVY_SIGHT = 20.0, LEVY_REACH = 2.4;
	static final float LEVY_BLOW = 3.0F;
	/** A widow's pension: silver from the treasury a day, and bread from the stores. */
	static final int PENSION = 1, PENSION_BREAD = 2;
	/** The women who see a party off (at most), from how far; doors barred this near a home. */
	static final int SEE_OFF_MOST = 6;
	static final double SEE_OFF_RANGE = 48.0;
	static final int BAR_REACH = 3;
	/** A former woman guard: the chance a day she leaves to take up arms elsewhere. */
	static final float ARMS_ELSEWHERE = 0.004F;
	/** Tension with him: what each wrong counts, times this with a tyrant or a purist; and a noble ruler's daily ease. */
	static final float HARSH_TEMPERS = 1.5F, NOBLE_EASE = 1.0F, WRONG_RAID = 6.0F, WRONG_TREATY = 15.0F, WRONG_INSULT = 2.0F;
	/** Lines of each kind. */
	static final int LINES = 3;
	/** The law looked up again this often (ticks). */
	static final long LAW_CACHE = 100L;

	/** On a player: "proven:<realm>" (when a crime was proven), "lies:<realm>" (lies seen through), "broke:<realm>". */
	static final AttachmentType<Map<String, Long>> RECORD = AttachmentRegistry.create(JaymosKingdoms.id("noble_tyrant_record"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)).copyOnDeath());
	/** On the Overworld: realm id → -1 while a noble tyrant reigns there, else the day his reign ended. */
	static final AttachmentType<Map<String, Long>> REIGNS = AttachmentRegistry.create(JaymosKingdoms.id("noble_tyrant_reigns"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** On the Overworld: widow → the realm paying her pension. */
	static final AttachmentType<Map<String, Integer>> WIDOWS = AttachmentRegistry.create(JaymosKingdoms.id("noble_tyrant_widows"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On the Overworld: "his realm/theirs" → wrongs not yet felt as tension; "grudge:his/theirs" → a broken treaty (for good). */
	static final AttachmentType<Map<String, Float>> WRONGS = AttachmentRegistry.create(JaymosKingdoms.id("noble_tyrant_wrongs"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.FLOAT)));
	/** On a villager: she laid down her arms by his law. */
	static final AttachmentType<Boolean> LAID_DOWN = AttachmentRegistry.create(JaymosKingdoms.id("laid_down_arms"), b -> b.persistent(Codec.BOOL));

	private record Flog(UUID player, UUID by, int left, long next) {
	}

	/** Levied man → whether he was handed his tool (to take it back after). */
	private static final Map<UUID, Boolean> LEVY = new HashMap<>();
	private static final Map<UUID, Long> LEVY_STRUCK = new HashMap<>();
	private static final List<Flog> FLOGS = new ArrayList<>();
	/** Faction id → [law's id or -1, when looked up]. */
	private static final Map<Integer, long[]> LAW = new HashMap<>();
	/** "realm/player" → the day they were named. */
	private static final Map<String, Long> NAMED = new HashMap<>();
	private static long lastDay = -1L;

	private NobleTyrants() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(NobleTyrants::serverTick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level) {
				fallen(level, entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LEVY.clear();
			LEVY_STRUCK.clear();
			FLOGS.clear();
			LAW.clear();
			NAMED.clear();
			lastDay = -1L;
		});
	}

	// ---- whose law -------------------------------------------------------------------------------------------------------

	/** {@code f} is a noble tyrant's own realm. */
	static boolean is(@Nullable Faction f) {
		return Tempers.of(f) == Tempers.Temper.NOBLE_TYRANT;
	}

	/**
	 * (Andy's answer q3) The noble tyrant's realm whose law holds in {@code f}: its own, its overlord's (a fief, or a village
	 * under him), or an ally's; null where none does.
	 */
	public static @Nullable Faction law(@Nullable MinecraftServer server, @Nullable Faction f) {
		if (server == null || f == null || f.fallen() || f.type() == FactionType.BARBARIAN) {
			return null;
		}
		if (is(f)) {
			return f;
		}
		long now = server.getTickCount();
		long[] had = LAW.get(f.id());
		if (had == null || now - had[1] >= LAW_CACHE) {
			had = new long[] {lookUp(server, f), now};
			LAW.put(f.id(), had);
		}
		return had[0] < 0 ? null : Factions.get(server, (int)had[0]);
	}

	private static long lookUp(MinecraftServer server, Faction f) {
		if (Tempers.of(f) != null) {
			// (a ruler of another temper keeps his own law)
			return -1L;
		}
		Faction top = Wars.top(server, f);
		if (is(top)) {
			return top.id();
		}
		for (Faction x : Factions.all(server)) {
			if (is(x) && !x.fallen() && Relations.between(server, f.id(), x.id()) == Relation.ALLIED) {
				return x.id();
			}
		}
		return -1L;
	}

	/** The noble tyrant's law where {@code pos} is. */
	static @Nullable Faction lawAt(ServerLevel level, BlockPos pos) {
		return law(level.getServer(), Factions.around(level.getServer(), level, pos, Economy.POPULATION_RANGE));
	}

	/** The noble tyrant's law {@code e} lives under: its own faction's for one of a settlement's people, else where it stands. */
	static @Nullable Faction lawOf(Entity e) {
		if (!(e.level() instanceof ServerLevel level)) {
			return null;
		}
		if (e instanceof Worker w && w.factionId() >= 0) {
			return law(level.getServer(), Factions.get(level.getServer(), w.factionId()));
		}
		return lawAt(level, e.blockPosition());
	}

	/** (q19, q20) {@code f}'s guards, archers and everyone it marches are men. */
	public static boolean menOnly(@Nullable MinecraftServer server, @Nullable Faction f) {
		return law(server, f) != null;
	}

	/** (MCA's own draft) a villager at {@code e}'s place is under a law that keeps women from arms. */
	public static boolean menOnlyAt(Entity e) {
		return e.level() instanceof ServerLevel level && lawAt(level, e.blockPosition()) != null;
	}

	/** A woman: an MCA villager's sex, or a player's from their life story. */
	static boolean woman(@Nullable Entity e) {
		if (e instanceof ServerPlayer p) {
			return LifeStory.FEMALE.equals(p.getAttached(LifeStory.GENDER));
		}
		return e instanceof LivingEntity l && McaCompat.female(l);
	}

	/** (q23) The noble tyrant's realm {@code p} is a woman sworn to, or null. Unsworn players are outside his law. */
	static @Nullable Faction swornWoman(ServerPlayer p) {
		MinecraftServer server = p.level().getServer();
		return server == null || !woman(p) ? null : law(server, Factions.of(server, p.getUUID()));
	}

	/** (q24) {@code v} is a woman of his law (she won't sign on as a soldier). */
	static boolean womanOfHisLaw(Villager v) {
		return woman(v) && lawOf(v) != null;
	}

	// ---- his rounds ------------------------------------------------------------------------------------------------------

	/** (q7, q17) He meets {@code v} on his round: true when he's dealt with it (no plain greeting after). */
	static boolean meet(ServerLevel level, PathfinderMob king, Faction f, Villager v) {
		RandomSource random = level.getRandom();
		if (v.hasAttached(Doubles.COPY)) {
			// (no face put on by sorcery passes him)
			say(level, king, "unmask", Speech.RED);
			Doubles.expose(level, v, king);
			return true;
		}
		if (Crooks.isCriminal(v)) {
			// one blow, and the word for it
			king.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Vec3 push = v.position().subtract(king.position()).multiply(1.0, 0.0, 1.0).normalize();
			v.push(push.x * STRIKE_PUSH, 0.15, push.z * STRIKE_PUSH);
			if (v.getHealth() > STRIKE_SPARES) {
				v.hurtServer(level, level.damageSources().mobAttack(king), STRIKE_DAMAGE);
			}
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.0F);
			say(level, king, "struck", Speech.RED);
			return true;
		}
		if (idle(v) && Royals.timeOfDay(level) < DAY_ENDS) {
			say(level, king, "idle", Speech.YELLOW);
			level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.6F, 1.0F);
			return true;
		}
		// a nod, and bread when the stores are full
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.6F, 0.9F);
		if (storesFull(level, f)) {
			Tempers.gift(v, Tempers.fromStores(level, f, ROUND_BREAD));
		}
		say(level, king, "nod", Speech.GOLD);
		if (Rulers.queen(f) && !woman(v) && McaCompat.adult(v) && random.nextFloat() < ROUND_GRUMBLE) {
			// (Andy's note on q5) under a queen, some of the men grumble about it
			Speech.say(level, v, Component.translatable("noble_tyrant.jaymoskingdoms.grumble.aside." + random.nextInt(LINES)), Speech.YELLOW,
				Tempers.SPEECH_RANGE / 2);
		}
		return true;
	}

	/** Grown, with no trade and no work for the realm. */
	private static boolean idle(Villager v) {
		if (v.isBaby() || v instanceof Worker w && w.role() >= 0) {
			return false;
		}
		var job = v.getVillagerData().profession();
		return job.is(VillagerProfession.NONE) || job.is(VillagerProfession.NITWIT);
	}

	private static boolean storesFull(ServerLevel level, Faction f) {
		if (!Storage.loaded(level, f)) {
			return false;
		}
		int food = 0;
		for (Map.Entry<net.minecraft.world.item.Item, Integer> e : Storage.totals(level, f).entrySet()) {
			if (Storage.isFood(new ItemStack(e.getKey()))) {
				food += e.getValue();
			}
		}
		return food >= STORES_FULL;
	}

	private static void say(ServerLevel level, Entity who, String what, int colour) {
		Speech.say(level, who, Component.translatable(Rulers.herHere("noble_tyrant.jaymoskingdoms." + what + "." + level.getRandom().nextInt(LINES), who)),
			colour, Tempers.SPEECH_RANGE);
	}

	// ---- his days --------------------------------------------------------------------------------------------------------

	/** Every {@link Tempers#TICK} for his realm while its seat is loaded ({@code ruler} null while he's not about). */
	static void tick(ServerLevel level, Faction f, @Nullable PathfinderMob ruler, long now) {
		if (ruler != null && !Downed.isDowned(ruler)) {
			for (ServerPlayer p : level.getEntitiesOfClass(ServerPlayer.class, ruler.getBoundingBox().inflate(NAME_RANGE))) {
				if (!p.isCreative() && !p.isSpectator() && CastOut.partakes(p) && ruler.hasLineOfSight(p)) {
					name(level, f, ruler, p);
				}
			}
		}
		levy(level, f, now);
		if (now % 1200L == 0L) {
			disarmWomen(level, f);
		}
	}

	/** (q17) The cursed near him are named aloud: no hiding what they are from him. */
	private static void name(ServerLevel level, Faction f, PathfinderMob ruler, ServerPlayer p) {
		String k = f.id() + "/" + p.getUUID();
		long day = Production.day(level.getServer());
		if (NAMED.getOrDefault(k, -1L) == day) {
			return;
		}
		NAMED.put(k, day);
		ruler.getLookControl().setLookAt(p, 30.0F, 30.0F);
		Speech.say(level, ruler, Component.translatable("noble_tyrant.jaymoskingdoms.named." + level.getRandom().nextInt(LINES), Identities.shownName(p)),
			Speech.RED, NAME_RANGE * 2);
		CastOut.named(ruler, p);
	}

	/** (q17) Near a noble tyrant's seat, sorcery hides no one (the Ash Whisperer's smoke fails there). A plain hood still works. */
	public static boolean sorceryFails(Player player) {
		if (!(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Faction f = lawAt(level, player.blockPosition());
		return f != null && player.blockPosition().closerThan(f.seat(), SEAT_RANGE);
	}

	/** (q20) The women at arms under his law lay them down and go back to a trade; men are drafted in their places. */
	private static void disarmWomen(ServerLevel level, Faction f) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && !v.isBaby() && woman(v) && v instanceof PathfinderMob m && McaCompat.isGuard(m))) {
			if (McaCompat.layDownArms(v)) {
				v.setAttached(LAID_DOWN, true);
				Speech.say(level, v, Component.translatable(Rulers.herHere("noble_tyrant.jaymoskingdoms.lay_down." + level.getRandom().nextInt(LINES), v)),
					Speech.WHITE, Tempers.SPEECH_RANGE);
			}
		}
	}

	/** (q26) A woman who laid down her arms here: now and then she leaves to take them up elsewhere ({@link Emigrants}). */
	static float armsElsewhere(Villager v) {
		return Boolean.TRUE.equals(v.getAttached(LAID_DOWN)) && lawOf(v) != null ? ARMS_ELSEWHERE : 0.0F;
	}

	/** Once a day: reigns begun and ended, the talk of the old days, a queen's grumbling men, the widows' pensions. */
	private static void serverTick(MinecraftServer server) {
		if (!FLOGS.isEmpty()) {
			flogs(server);
		}
		if (server.getTickCount() % 200 != 0) {
			return;
		}
		long day = Production.day(server);
		if (day == lastDay) {
			return;
		}
		lastDay = day;
		ServerLevel level = Factions.level(server);
		RandomSource random = level.getRandom();
		Map<String, Long> reigns = new HashMap<>(level.getAttachedOrElse(REIGNS, Map.of()));
		for (Faction f : Factions.all(server)) {
			String id = Integer.toString(f.id());
			Long had = reigns.get(id);
			if (f.fallen()) {
				reigns.remove(id);
			} else if (is(f)) {
				reigns.put(id, -1L);
				if (Rulers.queen(f) && random.nextFloat() < GRUMBLE_CHANCE) {
					gossip(server, f, "grumble", random);
				}
			} else if (had != null && had < 0) {
				// (q2) his law ends at his death: his heir is another man
				reigns.put(id, day);
			} else if (had != null && day - had > NOSTALGIA_DAYS) {
				reigns.remove(id);
			} else if (had != null && random.nextFloat() < NOSTALGIA_CHANCE) {
				// (Andy's note on q2) and they say how much better it was under him
				gossip(server, f, "missed", random);
			}
		}
		level.setAttached(REIGNS, Map.copyOf(reigns));
		pensions(level);
	}

	private static void gossip(MinecraftServer server, Faction f, String what, RandomSource random) {
		String k = "noble_tyrant.jaymoskingdoms." + what + ".";
		int n = random.nextInt(LINES);
		Overheard.gossip(server, f.id(), List.of(Component.translatable(k + n, f.name()), Component.translatable(k + "reply." + n, f.name())));
	}

	// ---- war -------------------------------------------------------------------------------------------------------------

	/**
	 * (q22) {@code attacker}, one of a noble tyrant's soldiers out on a war party or a border clash, leaves {@code target}
	 * be: a woman, or someone unarmed. (His guards at home still arrest whoever breaks his law.)
	 */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof Worker w) || w.factionId() < 0 || !(target instanceof Player || target instanceof Villager || target instanceof Folk)
			|| !WarParties.isSoldier(w) && !BorderClashes.TASK.equals(w.task())) {
			return false;
		}
		MinecraftServer server = attacker.level().getServer();
		if (law(server, server == null ? null : Factions.get(server, w.factionId())) == null) {
			return false;
		}
		return woman(target) || target.getMainHandItem().isEmpty() && !(target instanceof Worker t && (t.role() == Folk.GUARD || t.role() == Folk.ARCHER));
	}

	/** (q21) Under his law the women and children shelter, never standing to fight. */
	static boolean shelters(Villager v) {
		return (v.isBaby() || woman(v)) && lawOf(v) != null;
	}

	/** (q21) Sheltering at home: the doors near it are shut and barred. */
	static void barDoors(ServerLevel level, Villager v, BlockPos home) {
		if (lawOf(v) == null || !Loaded.made(level, home.offset(-BAR_REACH, 0, -BAR_REACH), home.offset(BAR_REACH, 0, BAR_REACH))) {
			return;
		}
		for (BlockPos p : BlockPos.betweenClosed(home.offset(-BAR_REACH, -1, -BAR_REACH), home.offset(BAR_REACH, 2, BAR_REACH))) {
			BlockState s = level.getBlockState(p);
			if (s.getBlock() instanceof DoorBlock door && s.getValue(DoorBlock.OPEN)) {
				door.setOpen(v, level, s, p.immutable(), false);
			}
		}
	}

	/** (q21) A man of the last levy: he holds the gate with the guards, and doesn't hide. */
	static boolean levied(Entity e) {
		return LEVY.containsKey(e.getUUID());
	}

	/**
	 * (q21) A siege at his seat with its guard fallen below half: the grown men take up their tools as a last levy and go
	 * at the soldiers. When the siege is over they go home, the tools they were handed taken back.
	 */
	private static void levy(ServerLevel level, Faction f, long now) {
		WarParties.Party siege = null;
		for (WarParties.Party p : WarParties.active()) {
			if (p.target == f.id() && p.phase == WarParties.Phase.SIEGE && !p.siegeOver) {
				siege = p;
			}
		}
		AABB town = new AABB(f.seat()).inflate(LEVY_RANGE);
		if (siege == null) {
			if (!LEVY.isEmpty()) {
				standDown(level, town);
			}
			return;
		}
		int full = f.holdings().count(Folk.GUARD) + f.holdings().count(Folk.ARCHER);
		int standing = Workers.near(level, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			w -> w.isAlive() && w.factionId() == f.id() && (w.role() == Folk.GUARD || w.role() == Folk.ARCHER) && !Downed.isDowned(w.mob())).size();
		if (full > 0 && standing * 2 < full) {
			int have = (int)level.getEntitiesOfClass(Villager.class, town, v -> LEVY.containsKey(v.getUUID())).size();
			for (Villager v : level.getEntitiesOfClass(Villager.class, town, v -> v.isAlive() && McaCompat.adult(v) && !woman(v)
				&& !LEVY.containsKey(v.getUUID()) && !(v instanceof PathfinderMob m && McaCompat.isGuard(m)) && !Rulers.is(v) && !Downed.isDowned(v)
				&& !Captives.bound(v))) {
				if (have >= LEVY_MOST) {
					break;
				}
				boolean handed = v.getMainHandItem().isEmpty();
				if (handed && Arsenal.give(v, Arsenal.trade(v), Arsenal.Metal.IRON).isEmpty()) {
					// (j4: their trade's weapon; the old axe or hoe without one)
					v.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.getRandom().nextBoolean() ? Items.IRON_AXE : Items.IRON_HOE));
				}
				LEVY.put(v.getUUID(), handed);
				have++;
				Speech.say(level, v, Component.translatable("noble_tyrant.jaymoskingdoms.levy." + level.getRandom().nextInt(LINES)), Speech.RED,
					Tempers.SPEECH_RANGE);
			}
		}
		List<LivingEntity> foes = new ArrayList<>();
		for (UUID id : siege.soldiers) {
			if (level.getEntity(id) instanceof LivingEntity s && s.isAlive() && !Downed.isDowned(s)) {
				foes.add(s);
			}
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, town, v -> LEVY.containsKey(v.getUUID()) && v.isAlive() && !Downed.isDowned(v))) {
			LivingEntity foe = null;
			double best = LEVY_SIGHT * LEVY_SIGHT;
			for (LivingEntity s : foes) {
				double d = s.distanceToSqr(v);
				if (d < best) {
					best = d;
					foe = s;
				}
			}
			if (foe == null) {
				continue;
			}
			v.getLookControl().setLookAt(foe, 30.0F, 30.0F);
			if (v.distanceTo(foe) > LEVY_REACH) {
				v.getNavigation().moveTo(foe, 0.8);
			} else if (now - LEVY_STRUCK.getOrDefault(v.getUUID(), Long.MIN_VALUE / 2) >= LEVY_BLOW_TICKS) {
				LEVY_STRUCK.put(v.getUUID(), now);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				foe.hurtServer(level, level.damageSources().mobAttack(v), LEVY_BLOW);
			}
		}
	}

	private static void standDown(ServerLevel level, AABB town) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, town, v -> LEVY.containsKey(v.getUUID()))) {
			if (Boolean.TRUE.equals(LEVY.get(v.getUUID()))) {
				ItemStack held = v.getMainHandItem();
				if (held.is(Items.IRON_AXE) || held.is(Items.IRON_HOE)) {
					v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				}
			}
			LEVY.remove(v.getUUID());
			LEVY_STRUCK.remove(v.getUUID());
		}
	}

	/** (q25) His war party marches from {@code muster}: the women come out to see it off. */
	static void seeOff(ServerLevel level, Faction from, BlockPos muster) {
		if (law(level.getServer(), from) == null) {
			return;
		}
		int n = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(from.seat()).inflate(SEE_OFF_RANGE),
			v -> v.isAlive() && !v.isBaby() && woman(v) && !Downed.isDowned(v) && !Captives.bound(v))) {
			if (n++ >= SEE_OFF_MOST) {
				break;
			}
			BlockPos spot = muster.offset(level.getRandom().nextInt(9) - 4, 0, level.getRandom().nextInt(9) - 4);
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(spot, 0.6F, 3));
			if (n <= 2) {
				Speech.say(level, v, Component.translatable("noble_tyrant.jaymoskingdoms.see_off." + level.getRandom().nextInt(LINES)), Speech.GOLD,
					Tempers.SPEECH_RANGE * 2);
			}
		}
	}

	/** (q25) His war party is home: the women welcome it. */
	static void welcome(ServerLevel level, @Nullable Faction from) {
		if (from == null || law(level.getServer(), from) == null || !level.isPositionEntityTicking(from.seat())) {
			return;
		}
		int n = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(from.seat()).inflate(SEE_OFF_RANGE),
			v -> v.isAlive() && !v.isBaby() && woman(v) && !Downed.isDowned(v))) {
			if (n++ >= 2) {
				break;
			}
			level.sendParticles(ParticleTypes.HAPPY_VILLAGER, v.getX(), v.getY() + 1.8, v.getZ(), 5, 0.3, 0.3, 0.3, 0.0);
			Speech.say(level, v, Component.translatable("noble_tyrant.jaymoskingdoms.welcome." + level.getRandom().nextInt(LINES)), Speech.GOLD,
				Tempers.SPEECH_RANGE * 2);
		}
	}

	/** (q25) One of his men at arms died: his widow has a pension from the treasury. */
	private static void fallen(ServerLevel level, LivingEntity dead) {
		if (!(dead instanceof Worker w) || w.role() != Folk.GUARD && w.role() != Folk.ARCHER || woman(dead)) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction law = law(server, Factions.get(server, w.factionId()));
		Faction own = Factions.get(server, w.factionId());
		if (law == null || own == null) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(own.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && McaCompat.kinOf(v, dead.getUUID()) == McaCompat.PARTNER)) {
			ServerLevel overworld = Factions.level(server);
			Map<String, Integer> widows = new HashMap<>(overworld.getAttachedOrElse(WIDOWS, Map.of()));
			widows.put(v.getStringUUID(), law.id());
			overworld.setAttached(WIDOWS, Map.copyOf(widows));
			Speech.say(level, v, Component.translatable("noble_tyrant.jaymoskingdoms.widow." + level.getRandom().nextInt(LINES), law.name()), Speech.WHITE,
				Tempers.SPEECH_RANGE);
			return;
		}
	}

	private static void pensions(ServerLevel overworld) {
		MinecraftServer server = overworld.getServer();
		Map<String, Integer> widows = new HashMap<>(overworld.getAttachedOrElse(WIDOWS, Map.of()));
		if (widows.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<String, Integer>> it = widows.entrySet().iterator(); it.hasNext();) {
			Map.Entry<String, Integer> e = it.next();
			Faction f = Factions.get(server, e.getValue());
			if (f == null || f.fallen() || !is(f)) {
				// (his law ends with him, and his pensions with it)
				it.remove();
				continue;
			}
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException bad) {
				it.remove();
				continue;
			}
			if (f.treasury() < PENSION) {
				continue;
			}
			Factions.update(server, f.id(), x -> x.withTreasury(Math.max(0L, x.treasury() - PENSION)));
			if (overworld.getEntity(id) instanceof Villager v) {
				if (!v.isAlive()) {
					it.remove();
					continue;
				}
				Tempers.gift(v, Tempers.fromStores(overworld, f, PENSION_BREAD));
			}
		}
		overworld.setAttached(WIDOWS, Map.copyOf(widows));
	}

	/** (q27) {@code by} did {@code victim}'s realm a real wrong ({@code points} of tension, felt the next day). */
	static void wronged(MinecraftServer server, int victim, int by, float points) {
		Faction v = Factions.get(server, victim);
		if (!is(v) || victim == by) {
			return;
		}
		ServerLevel level = Factions.level(server);
		Map<String, Float> wrongs = new HashMap<>(level.getAttachedOrElse(WRONGS, Map.of()));
		wrongs.merge(victim + "/" + by, points, Float::sum);
		level.setAttached(WRONGS, Map.copyOf(wrongs));
	}

	/** (q18) {@code breaker} tore up a treaty with {@code his}: he remembers it for good. */
	static void grudge(MinecraftServer server, Faction his, Faction breaker) {
		if (!is(his)) {
			return;
		}
		ServerLevel level = Factions.level(server);
		Map<String, Float> wrongs = new HashMap<>(level.getAttachedOrElse(WRONGS, Map.of()));
		wrongs.put("grudge:" + his.id() + "/" + breaker.id(), 1.0F);
		level.setAttached(WRONGS, Map.copyOf(wrongs));
		wronged(server, his.id(), breaker.id(), WRONG_TREATY);
	}

	/** (q18) {@code his} remembers a broken word from {@code other}. */
	static boolean grudges(MinecraftServer server, Faction his, Faction other) {
		return Factions.level(server).getAttachedOrElse(WRONGS, Map.of()).containsKey("grudge:" + his.id() + "/" + other.id());
	}

	/**
	 * (q27, q28) A day's tension between {@code a} and {@code b} when one is a noble tyrant: only the wrongs done him since
	 * yesterday (half again from a tyrant or a purist), less a day's ease with a noble; null when neither is one.
	 */
	static @Nullable Float tension(MinecraftServer server, Faction a, Faction b) {
		boolean na = is(a), nb = is(b);
		if (!na && !nb) {
			return null;
		}
		ServerLevel level = Factions.level(server);
		Map<String, Float> wrongs = new HashMap<>(level.getAttachedOrElse(WRONGS, Map.of()));
		float delta = 0.0F;
		if (na) {
			delta += felt(wrongs.remove(a.id() + "/" + b.id()), b);
		}
		if (nb) {
			delta += felt(wrongs.remove(b.id() + "/" + a.id()), a);
		}
		level.setAttached(WRONGS, Map.copyOf(wrongs));
		Tempers.Temper other = na ? Tempers.of(b) : Tempers.of(a);
		if (other == Tempers.Temper.NOBLE || other == Tempers.Temper.NOBLE_TYRANT) {
			delta -= NOBLE_EASE;
		}
		return delta;
	}

	private static float felt(@Nullable Float points, Faction by) {
		if (points == null) {
			return 0.0F;
		}
		Tempers.Temper t = Tempers.of(by);
		return t == Tempers.Temper.TYRANT || t == Tempers.Temper.PURIST ? points * HARSH_TEMPERS : points;
	}

	// ---- justice ---------------------------------------------------------------------------------------------------------

	private static Map<String, Long> record(ServerPlayer p) {
		return p.getAttachedOrElse(RECORD, Map.of());
	}

	private static void note(ServerPlayer p, String key, long value) {
		Map<String, Long> r = new HashMap<>(record(p));
		r.put(key, value);
		p.setAttached(RECORD, Map.copyOf(r));
	}

	/** (From {@link Theft#lawKnows}) {@code p}'s crime in {@code f} was seen and cried: it's proven, under his law. */
	static void proven(ServerPlayer p, Faction f) {
		Faction law = law(p.level().getServer(), f);
		if (law != null) {
			note(p, "proven:" + law.id(), p.level().getGameTime());
			insulted(p, law);
		}
	}

	/** (q27) {@code p} wronged his realm (a crime, an insult to his men): a wrong done him by the realm they're sworn to. */
	static void insulted(ServerPlayer p, @Nullable Faction f) {
		MinecraftServer server = p.level().getServer();
		Faction law = law(server, f), theirs = server == null ? null : Factions.of(server, p.getUUID());
		if (law != null && theirs != null) {
			wronged(server, law.id(), Wars.top(server, theirs).id(), WRONG_INSULT);
		}
	}

	/** (q11) {@code p} has a crime proven in {@code law}'s realm, and not long ago, or is hunted there now. */
	static boolean provenCrime(Faction law, ServerPlayer p) {
		Long at = record(p).get("proven:" + law.id());
		return at != null && p.level().getGameTime() - at < PROVEN_TICKS || Theft.wanted(p, law.id());
	}

	/** (q11, q16) His guards watch {@code p}: a proven crime, or blood or malice that shows. */
	static boolean watched(Faction law, ServerPlayer p) {
		return provenCrime(law, p) || KarmaMarks.seenBlood(p) > 0 || KarmaMarks.seenMalice(p) > 0;
	}

	/** (q16) The worst marks show on {@code p}: he gives them no audience. */
	static boolean worstMarks(ServerPlayer p) {
		return KarmaMarks.seenBlood(p) >= 3 || KarmaMarks.seenMalice(p) >= 3;
	}

	/** (q16) Light shows on {@code p}: he trusts them, and hears them at once. */
	static boolean lightShows(ServerPlayer p) {
		return KarmaMarks.seenLight(p) > 0;
	}

	/** (q10) Nobody under his law takes a bribe, nor lies for one. */
	static boolean incorruptible(Entity who) {
		return lawOf(who) != null;
	}

	/** (q15) The noble tyrant {@code who} is, or whose audience {@code who} stands at; null for anyone else. */
	static @Nullable Faction seesThrough(LivingEntity who) {
		if (!(who.level() instanceof ServerLevel level)) {
			return null;
		}
		if (Rulers.is(who)) {
			Faction f = Factions.get(level.getServer(), Rulers.faction(who));
			if (is(f)) {
				return f;
			}
		}
		for (Entity e : level.getEntities(who, who.getBoundingBox().inflate(AUDIENCE_RANGE), Rulers::is)) {
			Faction f = Factions.get(level.getServer(), Rulers.faction(e));
			if (is(f)) {
				return f;
			}
		}
		return null;
	}

	/** (q15, q30) {@code p} lied to him, or at his audience: seen through. A fine the first time, then a flogging. */
	static void liedTo(ServerLevel level, ServerPlayer p, LivingEntity who, Faction f) {
		Karma.malice(p, LIE_MALICE, "lie_to_noble_tyrant");
		String key = "lies:" + f.id();
		long told = record(p).getOrDefault(key, 0L) + 1L;
		note(p, key, told);
		PathfinderMob ruler = Rulers.of(level, f);
		Entity speaker = ruler != null && ruler.distanceTo(p) <= AUDIENCE_RANGE * 2 ? ruler : who;
		if (told <= 1L) {
			int paid = Currencies.fine(level.getServer(), p, f, LIE_FINE);
			if (paid > 0) {
				Factions.update(level.getServer(), f.id(), x -> x.withTreasury(x.treasury() + paid));
			}
			Speech.say(level, speaker, Component.translatable("noble_tyrant.jaymoskingdoms.lie.fined." + level.getRandom().nextInt(LINES),
				Currencies.asked(level.getServer(), f, LIE_FINE)), Speech.RED, Tempers.SPEECH_RANGE);
			return;
		}
		Speech.say(level, speaker, Component.translatable("noble_tyrant.jaymoskingdoms.lie.flogged." + level.getRandom().nextInt(LINES)), Speech.RED,
			Tempers.SPEECH_RANGE);
		Entity by = nearestGuard(level, f, p);
		FLOGS.add(new Flog(p.getUUID(), (by != null ? by : speaker).getUUID(), FLOG_BLOWS, level.getGameTime() + FLOG_GAP));
	}

	private static @Nullable Entity nearestGuard(ServerLevel level, Faction f, ServerPlayer p) {
		List<Worker> guards = Workers.near(level, p.getBoundingBox().inflate(AUDIENCE_RANGE * 2),
			w -> w.isAlive() && w.factionId() == f.id() && w.role() == Folk.GUARD && !Downed.isDowned(w.mob()));
		guards.sort((a, b) -> Double.compare(a.mob().distanceToSqr(p), b.mob().distanceToSqr(p)));
		return guards.isEmpty() ? null : guards.getFirst().mob();
	}

	private static void flogs(MinecraftServer server) {
		for (int i = FLOGS.size() - 1; i >= 0; i--) {
			Flog fl = FLOGS.get(i);
			ServerPlayer p = server.getPlayerList().getPlayer(fl.player());
			if (p == null || !p.isAlive()) {
				FLOGS.remove(i);
				continue;
			}
			ServerLevel level = p.level();
			if (level.getGameTime() < fl.next()) {
				continue;
			}
			Entity by = level.getEntity(fl.by());
			if (by instanceof Mob m) {
				// (Andy's pick w2) a whip from the realm's stores, put back after
				CourtWhips.take(level, m, null);
			}
			CourtWhips.lash(level, by instanceof LivingEntity l ? l : null, p);
			if (p.getHealth() > FLOG_SPARES) {
				p.hurtServer(level, by instanceof LivingEntity l ? level.damageSources().mobAttack(l) : level.damageSources().generic(), FLOG_DAMAGE);
			}
			CourtWhips.flinch(p, by instanceof LivingEntity l ? l : null);
			if (fl.left() <= 1) {
				FLOGS.remove(i);
				if (by instanceof Mob m) {
					CourtWhips.putBack(level, m);
				}
			} else {
				FLOGS.set(i, new Flog(fl.player(), fl.by(), fl.left() - 1, level.getGameTime() + FLOG_GAP));
			}
		}
	}

	/** (q15) A lie to one of {@code who}'s townsfolk came out: good name, doubled under his law (0 elsewhere). */
	static int lieOut(LivingEntity who) {
		return lawOf(who) != null ? LIE_OUT_REP : 0;
	}

	/** (q15) How much a tale's lie that came out in {@code f} costs: twice the usual under his law. */
	static int lieWeight(MinecraftServer server, @Nullable Faction f) {
		return law(server, f) != null ? LIE_WEIGHT : 1;
	}

	/** (q18) {@code p} broke their word in {@code f}: under his law, it's remembered for good. */
	static void brokeWord(ServerPlayer p, @Nullable Faction f) {
		Faction law = law(p.level().getServer(), f);
		if (law != null) {
			note(p, "broke:" + law.id(), 1L);
		}
	}

	/** (q18) Good name won with {@code kingdom}: halved for good with one who broke their word to his law. */
	static int reputation(Faction kingdom, ServerPlayer p, int by) {
		return by > 0 && is(kingdom) && record(p).containsKey("broke:" + kingdom.id()) ? Math.max(1, by * BROKEN_GAIN_PERCENT / 100) : by;
	}

	/** (q30) Truth that cost {@code p} something, told under his law: light. */
	static void truthCost(ServerPlayer p, @Nullable Faction f) {
		if (law(p.level().getServer(), f) != null) {
			Karma.light(p, TRUTH_LIGHT, "truth_cost");
		}
	}

	/** (q30) An outlaw brought in alive under his law: light. */
	static void broughtAlive(ServerPlayer p, @Nullable Faction f) {
		if (law(p.level().getServer(), f) != null) {
			Karma.light(p, BROUGHT_LIGHT, "brought_alive");
		}
	}

	/** (q30) A fine paid under his law: light. */
	static void finePaid(ServerPlayer p, @Nullable Faction f) {
		if (law(p.level().getServer(), f) != null) {
			Karma.light(p, FINE_LIGHT, "fine_paid");
		}
	}

	/** (q16) Turned away at his gate for the worst marks: the guard says why. */
	static void noAudience(ServerLevel level, PathfinderMob guard) {
		Speech.say(level, guard, Component.translatable("noble_tyrant.jaymoskingdoms.no_audience." + level.getRandom().nextInt(LINES)), Speech.RED,
			Tempers.SPEECH_RANGE);
		level.playSound(null, guard.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.9F);
	}

	// ---- talk ------------------------------------------------------------------------------------------------------------

	/** (q29) A hail key for {@code mob} to {@code player} under his law (plain words), or null. */
	static @Nullable String hail(ServerLevel level, Mob mob, ServerPlayer player) {
		Faction law = lawOf(mob);
		if (law == null) {
			return null;
		}
		RandomSource random = level.getRandom();
		Faction sworn = swornWoman(player);
		if (sworn != null && sworn.id() == law.id() && Downed.isGuard(mob) && !Wars.warsOf(level.getServer(), law.id()).isEmpty()) {
			return "greet.noble_tyrant.not_your_fight." + random.nextInt(LINES);
		}
		return random.nextFloat() < 0.4F ? "greet.noble_tyrant." + random.nextInt(LINES) : null;
	}

	/** (q23) A woman sworn to him asks to march: a guard near tells her it's not her fight. */
	static void notHerFight(ServerLevel level, ServerPlayer p, Faction law) {
		Entity guard = nearestGuard(level, law, p);
		if (guard != null) {
			Speech.sayTo(level, guard, p, Component.translatable("noble_tyrant.jaymoskingdoms.not_your_fight." + level.getRandom().nextInt(LINES)),
				Speech.WHITE);
		}
	}

	/** (q8) A disaster: he opens the stores to his people as well as paying for the repairs. */
	static void openStores(ServerLevel level, Faction f, boolean quiet) {
		if (!is(f)) {
			return;
		}
		Component note = Component.translatable("relief.jaymoskingdoms.stores_opened", f.name()).withStyle(ChatFormatting.GOLD);
		KingdomEvents.announce(level.getServer(), note);
		if (quiet || !level.isPositionEntityTicking(f.seat())) {
			return;
		}
		for (Villager v : level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE), Villager::isAlive)) {
			Tempers.gift(v, Tempers.fromStores(level, f, ROUND_BREAD));
		}
	}
}
