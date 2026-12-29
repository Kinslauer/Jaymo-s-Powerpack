package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterRogue;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A living world's champions are people (Andy's picks: "talk first", and "other versions of townsfolk from your side: same name
 * and face, a different life"). They and their soldiers let you come down, and one deal goes for all three of them:
 * <ul>
 * <li><b>Push together</b>: while they stand, every push at their world counts for more ({@link #help}).</li>
 * <li><b>Time to leave</b>: for {@link #LEAVING} their people go off in their own boats. Then the champions go too, and the
 * heart lies open with nobody hurt.</li>
 * <li><b>Fight</b>: or strike one of them, or put a great blast into their world, and any deal is over for good.</li>
 * </ul>
 * Who they are is taken from townsfolk your players know, met while the world is on its way ({@link #notice}); the one at home can
 * be told of it after (Jaymo's Kingdoms' {@code SkyDoubles} asks {@link #fate}). Without Kingdoms and MCA they are the fighters
 * they were, with nobody's face, and still hold off until struck.
 */
public final class Parley {
	// ---- tuning ----
	/** How much more a push counts for, for each of them still standing. */
	static final float HELP = 0.25F;
	/** How long their people need (ticks), and how often one more of them is away. */
	static final int LEAVING = 24000, ONE_AWAY = LEAVING / Ferry.ALL;
	/** A blast of this weight ({@link Blows#crack}) is meant. */
	static final float MEANT = 16.0F;
	/** What each player who had spoken with them has toward the prize when they stand aside. */
	private static final float ASIDE_DEED = 0.2F;
	/** One with a townsperson's face: how much they can take, what they hit for, how far they see. */
	private static final double HEALTH = 600.0, ARMOUR = 6.0, SEES = 56.0;
	private static final float BLOW = 6.0F;
	/** How near you come before they speak up. */
	private static final double HAILS = 16.0;
	private static final int EVERY = 20, NOTICES = 200, LINES = 3, COLOR = 0xFFE8F0FF, LIGHT = 0xBFE4FF;
	/** How many different lives they may have led. */
	static final int LIVES = 6;
	/** How many endings are remembered, for telling the ones at home. */
	private static final int KEPT = 6;

	/** Nobody has struck anybody, or agreed on anything; pushing together; their people leaving; at war; gone. */
	static final int QUIET = 0, TOGETHER = 1, LEAVE = 2, FIGHT = 3, GONE = 4;

	/** On each of a living world's champions: which ground they belong to (its stretch after). */
	private static final String GROUND = Landing.TAG + "_ground_";
	private static final String K = "talk.jaymospowers.parley.";

	/** Somebody at home one of them is the other of: who, their name and look (Kingdoms' {@code ZFighterFolk.look}), whether a player knows them, and which players met the other one. */
	record Other(UUID id, String name, CompoundTag look, boolean known, List<UUID> met) {
		static final Codec<Other> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.STRING_CODEC.fieldOf("id").forGetter(Other::id),
			Codec.STRING.fieldOf("name").forGetter(Other::name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Other::look),
			Codec.BOOL.optionalFieldOf("known", false).forGetter(Other::known),
			UUIDUtil.STRING_CODEC.listOf().optionalFieldOf("met", List.of()).forGetter(Other::met)).apply(i, Other::new));

		Other met(List<UUID> met) {
			return new Other(this.id, this.name, this.look, this.known, List.copyOf(met));
		}
	}

	/** How it stands with the champions of one falling world: the deal, how long their people still need, who they are at home (the first is the first champion's...), and whether one has been down with a {@link Charge}. */
	record Talks(int deal, int left, List<Other> doubles, boolean sent) {
		static final Talks NONE = new Talks(QUIET, 0, List.of(), false);
		static final Codec<Talks> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("deal", QUIET).forGetter(Talks::deal),
			Codec.INT.optionalFieldOf("left", 0).forGetter(Talks::left),
			Other.CODEC.listOf().optionalFieldOf("doubles", List.of()).forGetter(Talks::doubles),
			Codec.BOOL.optionalFieldOf("sent", false).forGetter(Talks::sent)).apply(i, Talks::new));

		Talks deal(int deal) {
			return new Talks(deal, deal == LEAVE ? LEAVING : 0, this.doubles, this.sent);
		}

		Talks doubles(List<Other> doubles) {
			return new Talks(this.deal, this.left, List.copyOf(doubles), this.sent);
		}

		Talks sent(boolean sent) {
			return new Talks(this.deal, this.left, this.doubles, sent);
		}
	}

	/** One that's over: how it stood, which champions had fallen (a bit each), how it ended ({@link Aftermath}). */
	record Past(Talks talks, int fallen, int how) {
		static final Codec<Past> CODEC = RecordCodecBuilder.create(i -> i.group(
			Talks.CODEC.fieldOf("talks").forGetter(Past::talks),
			Codec.INT.optionalFieldOf("fallen", 0).forGetter(Past::fallen),
			Codec.INT.optionalFieldOf("how", 0).forGetter(Past::how)).apply(i, Past::new));
	}

	/** On the Overworld: the last few that ended whose people somebody had met, the latest last. */
	static final AttachmentType<List<Past>> PAST = AttachmentRegistry.create(JaymosPowers.id("incursion_doubles"), b -> b.persistent(Past.CODEC.listOf()));

	/** Champions about now, by {@code stretch|index}; and those who have spoken up. */
	private static final Map<String, PathfinderMob> BODIES = new HashMap<>();
	private static final Set<UUID> HAILED = new HashSet<>();

	private Parley() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player) {
				struck(entity, player);
			}
		});
		// (their own soldiers take villagers for prey, and they're not to be that)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !entity.entityTags().contains(Landing.TAG)
			|| !(source.getEntity() instanceof Mob by) || !by.entityTags().contains(Landing.TAG));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BODIES.clear();
			HAILED.clear();
		});
	}

	// ---------------------------------------------------------------- how it stands

	/** The falling living world {@code champion} holds, or null: not one of these, or it's over. */
	private static Falls.@Nullable Fall of(Entity champion) {
		if (!champion.entityTags().contains(Landing.TAG) || !(champion.level() instanceof ServerLevel level)) {
			return null;
		}
		for (Falls.Fall fall : Falls.all(level.getServer())) {
			if (living(fall) && champion.entityTags().contains(GROUND + fall.site().stretch())) {
				return fall;
			}
		}
		return null;
	}

	private static boolean living(Falls.@Nullable Fall fall) {
		return fall != null && fall.state().what() == Incursion.Kind.LIVING;
	}

	/** Whether {@code champion} is one of a living world's nobody has struck yet: they take nobody on. */
	public static boolean holds(Entity champion) {
		Falls.Fall fall = of(champion);
		return fall != null && fall.talks().deal() != FIGHT;
	}

	/** Whether the one falling on {@code world} is a living one that nobody has a quarrel with yet: its soldiers keep off too. */
	static boolean quiet(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		return living(fall) && fall.talks().deal() != FIGHT;
	}

	/** What a push at the one falling on {@code world} counts for, with its champions at it too. */
	static float help(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		return living(fall) && fall.talks().deal() == TOGETHER ? 1.0F + HELP * (Landing.CHAMPIONS - Integer.bitCount(fall.site().fallen())) : 1.0F;
	}

	/** Agrees on {@code deal} with the champions of the one falling on {@code world}. False if it's past talking. */
	static boolean agree(MinecraftServer server, int world, int deal) {
		if (!quiet(server, world) || Falls.on(server, world).talks().deal() == GONE) {
			return false;
		}
		Falls.change(server, world, f -> f.with(f.talks().deal(deal)));
		if (deal == FIGHT) {
			up(server, world, "fights");
		}
		return true;
	}

	/** {@code by} has struck {@code champion}: no deal stands after that. */
	static void struck(Entity champion, ServerPlayer by) {
		met(by, champion);
		Falls.Fall fall = of(champion);
		if (fall != null && champion.level() instanceof ServerLevel level) {
			broken(level.getServer(), fall.state().target());
		}
	}

	/** {@code weight} of breaking has gone into the one falling on {@code world}: a great blast is meant. */
	static void cracked(MinecraftServer server, int world, float weight) {
		if (weight >= MEANT) {
			broken(server, world);
		}
	}

	private static void broken(MinecraftServer server, int world) {
		if (!quiet(server, world)) {
			return;
		}
		int was = Falls.on(server, world).talks().deal();
		if (was != GONE) {
			Falls.change(server, world, f -> f.with(f.talks().deal(FIGHT)));
			up(server, world, was == QUIET ? "struck" : "betrayed");
		}
	}

	/** They call the city to arms. */
	private static void up(MinecraftServer server, int world, String what) {
		for (PathfinderMob mob : bodies(Falls.on(server, world))) {
			say(mob, what);
			mob.level().playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.HOSTILE, 12.0F, 0.7F);
		}
	}

	private static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, Component.translatable(K + what + "." + mob.getRandom().nextInt(LINES)), COLOR, 48.0);
	}

	// ---------------------------------------------------------------- as it goes on

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (Falls.Fall fall : Falls.all(server)) {
			if (!living(fall)) {
				continue;
			}
			if (server.getTickCount() % NOTICES == 0) {
				server.getPlayerList().getPlayers().forEach(player -> notice(player, fall.state().target()));
			}
			if (fall.talks().deal() == LEAVE && !server.getPlayerList().getPlayers().isEmpty()) {
				leaving(server, fall.state().target(), EVERY);
			}
		}
	}

	/** Their people are {@code ticks} nearer away. */
	static void leaving(MinecraftServer server, int world, int ticks) {
		Falls.Fall fall = Falls.on(server, world);
		if (fall == null || fall.talks().deal() != LEAVE) {
			return;
		}
		int was = fall.talks().left(), left = Math.max(0, was - ticks);
		// (some may have been got off by ship already)
		int more = Math.min((LEAVING - left) / ONE_AWAY - (LEAVING - was) / ONE_AWAY, Ferry.ALL - fall.lifted());
		Falls.change(server, world, f -> {
			Falls.Fall next = f.with(new Talks(LEAVE, left, f.talks().doubles(), f.talks().sent()));
			for (int i = 0; i < more; i++) {
				next = next.lift();
			}
			return next;
		});
		if (left == 0) {
			aside(server, world);
		}
	}

	/** Their people are away. The champions go after them, and nobody holds the heart. */
	private static void aside(MinecraftServer server, int world) {
		Falls.Fall fall = Falls.on(server, world);
		if (fall == null) {
			return;
		}
		Set<UUID> spoke = new HashSet<>();
		fall.talks().doubles().forEach(d -> spoke.addAll(d.met()));
		List<PathfinderMob> bodies = bodies(fall);
		Falls.change(server, world, f -> {
			Falls.Fall next = f.with(f.talks().deal(GONE)).with(f.site().opened());
			for (UUID player : spoke) {
				next = next.deed(player, ASIDE_DEED);
			}
			return next;
		});
		bodies.forEach(mob -> {
			say(mob, "goes");
			off(mob);
		});
		ServerLevel level = Landing.level(server, fall.state());
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (spoke.contains(player.getUUID()) || player.level() == level && Landing.at(level, player.position()).target() == world) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.aside"));
			}
		}
	}

	/** {@code mob} is gone. */
	static void off(PathfinderMob mob) {
		if (mob.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.CLOUD, mob.getX(), mob.getY() + 1.0, mob.getZ(), 24, 0.4, 0.8, 0.4, 0.03);
		}
		mob.discard();
	}

	// ---------------------------------------------------------------- who they are

	/**
	 * Townsfolk near {@code player} at home have others on the one falling on {@code world}: those the player knows first, and
	 * never the same person on two of them. Settled once any of its champions has been seen.
	 */
	private static void notice(ServerPlayer player, int world) {
		MinecraftServer server = player.level().getServer();
		Falls.Fall fall = Falls.on(server, world);
		if (fall == null || player.isSpectator() || player.level().dimension() != Level.OVERWORLD || fall.site().shown() != 0
			|| fall.talks().doubles().size() >= Landing.CHAMPIONS && fall.talks().doubles().stream().allMatch(Other::known)) {
			return;
		}
		if (KingdomsCompat.call("FallingFolk", "townsfolk", new Class<?>[] {ServerPlayer.class}, null, player) instanceof List<?> found) {
			for (Object one : found) {
				if (one instanceof CompoundTag tag) {
					settle(server, world, tag.getStringOr("id", ""), tag.getStringOr("name", ""), tag.getCompoundOrEmpty("look"), tag.getBooleanOr("known", false));
				}
			}
		}
	}

	/** One of the champions of the one falling on {@code world} is {@code id}'s other, if there's room for them. */
	static void settle(MinecraftServer server, int world, String id, String name, CompoundTag look, boolean known) {
		Falls.Fall fall = Falls.on(server, world);
		if (fall == null || id.isEmpty() || name.isBlank()) {
			return;
		}
		UUID who = UUID.fromString(id);
		if (Falls.all(server).stream().anyMatch(f -> f.state().target() != world && f.talks().doubles().stream().anyMatch(d -> d.id().equals(who)))) {
			return;
		}
		List<Other> next = new ArrayList<>(fall.talks().doubles());
		Other one = new Other(who, name, look, known, List.of());
		for (int i = 0; i < next.size(); i++) {
			if (next.get(i).id().equals(who)) {
				next.set(i, one);
				Falls.change(server, world, f -> f.with(f.talks().doubles(next)));
				return;
			}
		}
		if (next.size() < Landing.CHAMPIONS) {
			next.add(one);
		} else {
			int stranger = known ? next.stream().map(Other::known).toList().indexOf(false) : -1;
			if (stranger < 0) {
				return;
			}
			next.set(stranger, one);
		}
		Falls.change(server, world, f -> f.with(f.talks().doubles(next)));
	}

	/**
	 * Champion {@code index} of {@code fall}, a person, stood at {@code at} and in {@code level}: somebody's other, or a stranger called
	 * {@code name} if nobody was met. Null without Kingdoms and MCA.
	 */
	static @Nullable PathfinderMob person(ServerLevel level, Falls.Fall fall, int index, Vec3 at, Component name) {
		Other of = index < fall.talks().doubles().size() ? fall.talks().doubles().get(index) : null;
		CompoundTag look = of == null ? new CompoundTag() : of.look();
		boolean female = of == null ? level.getRandom().nextBoolean() : look.getBooleanOr("female", false);
		PathfinderMob mob = person(level, at, female, of == null ? name.getString() : of.name(), look);
		if (mob != null) {
			stout(mob, HEALTH);
		}
		return mob;
	}

	/** Somebody of another world at {@code at} and in {@code level}, by that name and look (empty: a face of their own). Null without Kingdoms and MCA. */
	static @Nullable PathfinderMob person(ServerLevel level, Vec3 at, boolean female, String name, CompoundTag look) {
		return KingdomsCompat.call("FallingFolk", "champion", new Class<?>[] {ServerLevel.class, Vec3.class, float.class, boolean.class, String.class, CompoundTag.class}, null,
			level, at, level.getRandom().nextFloat() * 360.0F, female, name, look) instanceof PathfinderMob mob ? mob : null;
	}

	/** {@code mob} can take {@code health}, all of it whole. */
	static void stout(PathfinderMob mob, double health) {
		set(mob, Attributes.MAX_HEALTH, health);
		set(mob, Attributes.ARMOR, ARMOUR);
		mob.setHealth(mob.getMaxHealth());
	}

	private static void set(PathfinderMob mob, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double to) {
		var attribute = mob.getAttribute(what);
		if (attribute != null) {
			attribute.setBaseValue(to);
		}
	}

	/** {@code champion} belongs to {@code fall}. */
	static void mark(Entity champion, Falls.Fall fall) {
		if (living(fall)) {
			champion.addTag(GROUND + fall.site().stretch());
		}
	}

	// ---------------------------------------------------------------- while you're there

	/** Champion {@code index} of {@code fall} is about, as {@code mob}. */
	static void about(Falls.Fall fall, int index, PathfinderMob mob) {
		BODIES.put(fall.site().stretch() + "|" + index, mob);
	}

	/** A champion of {@code fall} still standing, one who isn't about if there is one; or -1. */
	static int spare(Falls.Fall fall) {
		int found = -1;
		for (int i = 0; i < Landing.CHAMPIONS; i++) {
			if ((fall.site().fallen() & 1 << i) == 0) {
				PathfinderMob mob = BODIES.get(fall.site().stretch() + "|" + i);
				if (mob == null || mob.isRemoved()) {
					return i;
				}
				found = found < 0 ? i : found;
			}
		}
		return found;
	}

	/** Champion {@code index} of {@code fall} has gone from it for a while: any body of theirs up there (not {@code keep}) is taken off. */
	static void away(Falls.Fall fall, int index, @Nullable PathfinderMob keep) {
		PathfinderMob mob = BODIES.remove(fall.site().stretch() + "|" + index);
		if (mob != null && mob != keep && !mob.isRemoved()) {
			off(mob);
		}
	}

	private static List<PathfinderMob> bodies(Falls.@Nullable Fall fall) {
		List<PathfinderMob> found = new ArrayList<>();
		for (int i = 0; fall != null && i < Landing.CHAMPIONS; i++) {
			PathfinderMob mob = BODIES.get(fall.site().stretch() + "|" + i);
			if (mob != null && mob.isAlive() && !mob.isRemoved()) {
				found.add(mob);
			}
		}
		return found;
	}

	/** A moment of the champions of {@code fall}, with {@code there} on it: waiting for a word, or fighting. */
	static void step(ServerLevel level, Falls.Fall fall, List<ServerPlayer> there) {
		BODIES.values().removeIf(mob -> mob.isRemoved() || !mob.isAlive());
		if (!living(fall)) {
			return;
		}
		int now = level.getServer().getTickCount();
		if (fall.talks().deal() == GONE) {
			if (now % 40 == 0) {
				// (any who were out of sight as the others went)
				for (ServerPlayer player : there) {
					level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(96.0), Landing::champion).forEach(Parley::off);
				}
			}
			return;
		}
		for (PathfinderMob mob : bodies(fall)) {
			ServerPlayer near = null;
			boolean fights = fall.talks().deal() == FIGHT;
			for (ServerPlayer player : there) {
				if (player.isAlive() && !player.isSpectator() && !(fights && player.isCreative()) && player.distanceTo(mob) < SEES && (near == null || player.distanceToSqr(mob) < near.distanceToSqr(mob))) {
					near = player;
				}
			}
			if (fights) {
				fights(level, mob, near, now);
				continue;
			}
			mob.setTarget(null);
			mob.getNavigation().stop();
			if (near != null) {
				mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
				if (near.distanceTo(mob) < HAILS && HAILED.add(mob.getUUID())) {
					say(mob, "hail");
				}
			}
			if (fall.talks().deal() == TOGETHER && now % 40 == 0) {
				// their own light, going up at ours
				MagicFx.beam(level, mob.position().add(0.0, 2.2, 0.0), mob.position().add(0.0, 48.0, 0.0), 0.3F, LIGHT, 40);
			}
		}
	}

	private static void fights(ServerLevel level, PathfinderMob mob, @Nullable ServerPlayer foe, int now) {
		if (now % EVERY == 0) {
			// (what the soldiers can't hurt they shouldn't waste themselves on)
			for (Mob soldier : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(24.0), m -> m != mob && m.entityTags().contains(Landing.TAG))) {
				if (soldier.getTarget() != null && soldier.getTarget().entityTags().contains(Landing.TAG)) {
					soldier.setTarget(foe);
				}
			}
		}
		// (one of the old fighters has a head of their own)
		if (foe != null && !(mob instanceof ZFighterRogue)) {
			fight(level, mob, foe, BLOW);
		}
	}

	/** {@code mob} draws, and goes for {@code foe}. */
	static void fight(ServerLevel level, PathfinderMob mob, ServerPlayer foe, float blow) {
		if (mob.getMainHandItem().isEmpty()) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			mob.setDropChance(EquipmentSlot.CHEST, 0.0F);
		}
		ZFighterPatrol.champion(level, mob, foe, blow, false);
	}

	// ---------------------------------------------------------------- talking

	/** Which of their lives {@code id}'s other has led: Kingdoms' {@code SkyDoubles} reckons it the same way. */
	static int life(UUID id) {
		return Math.floorMod(id.hashCode(), LIVES);
	}

	private static @Nullable Other other(Falls.Fall fall, Entity champion) {
		for (int i = 0; i < fall.talks().doubles().size(); i++) {
			if (Landing.champion(champion, i)) {
				return fall.talks().doubles().get(i);
			}
		}
		return null;
	}

	/** {@code player} has met {@code champion}: the one at home can be told. */
	static void met(ServerPlayer player, Entity champion) {
		Falls.Fall fall = of(champion);
		if (fall != null) {
			met(player, fall, other(fall, champion));
		}
	}

	/** {@code player} has met champion {@code index} of the one falling on {@code world}, down here. */
	static void met(ServerPlayer player, int world, int index) {
		Falls.Fall fall = Falls.on(player.level().getServer(), world);
		if (fall != null && index < fall.talks().doubles().size()) {
			met(player, fall, fall.talks().doubles().get(index));
		}
	}

	private static void met(ServerPlayer player, Falls.Fall fall, @Nullable Other other) {
		if (other != null && !other.met().contains(player.getUUID())) {
			List<UUID> met = new ArrayList<>(other.met());
			met.add(player.getUUID());
			List<Other> next = fall.talks().doubles().stream().map(d -> d == other ? d.met(met) : d).toList();
			Falls.change(player.level().getServer(), fall.state().target(), f -> f.with(f.talks().doubles(next)));
		}
	}

	/** {@code player} talks to one of them. False if {@code npc} isn't one. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		if (of(npc) == null) {
			return false;
		}
		met(player, npc);
		menu(player, npc, null, false);
		return true;
	}

	/** They say {@code words} (null: how things stand), and what can be answered. */
	private static void menu(ServerPlayer player, LivingEntity npc, @Nullable Component words, boolean told) {
		MinecraftServer server = player.level().getServer();
		Falls.Fall fall = of(npc);
		if (fall == null || !npc.isAlive()) {
			return;
		}
		int world = fall.state().target(), deal = fall.talks().deal();
		Other other = other(fall, npc);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		if (deal != FIGHT && deal != GONE) {
			if (!told) {
				options.add(ZFighterNpcs.Option.of(K + "opt.who", true, () -> menu(player, npc, Component.translatable(K + "life." + life(other == null ? npc.getUUID() : other.id())), true)));
			}
			if (deal != TOGETHER) {
				options.add(ZFighterNpcs.Option.of(K + "opt.push", true, () -> deal(player, npc, world, TOGETHER, "push")));
			}
			if (deal != LEAVE) {
				options.add(ZFighterNpcs.Option.of(K + "opt.leave", true, () -> deal(player, npc, world, LEAVE, "leave")));
			}
			options.add(ZFighterNpcs.Option.of(K + "opt.fight", true, () -> agree(server, world, FIGHT)));
		}
		if (words == null) {
			String line = switch (deal) {
				case TOGETHER -> "together";
				case LEAVE -> "leaving";
				case QUIET -> other != null && other.known() ? "known" : "first";
				default -> "busy";
			};
			words = Component.translatable(K + line + "." + npc.getRandom().nextInt(LINES));
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	private static void deal(ServerPlayer player, LivingEntity npc, int world, int deal, String key) {
		if (npc.isAlive() && agree(player.level().getServer(), world, deal)) {
			ZFighterNpcs.ask(player, npc, Component.translatable(K + "agreed." + key + "." + npc.getRandom().nextInt(LINES)), List.of());
		}
	}

	// ---------------------------------------------------------------- telling the one at home

	/** {@code state}'s world is done with, {@code how} ({@link Aftermath}): whoever was met on it is remembered. */
	static void over(MinecraftServer server, Incursion.State state, int how) {
		Falls.Fall fall = Falls.on(server, state.target());
		if (!living(fall) || fall.talks().doubles().stream().allMatch(d -> d.met().isEmpty())) {
			return;
		}
		List<Past> past = new ArrayList<>(server.overworld().getAttachedOrElse(PAST, List.of()));
		past.add(new Past(fall.talks(), fall.site().fallen(), how));
		server.overworld().setAttached(PAST, List.copyOf(past.subList(Math.max(0, past.size() - KEPT), past.size())));
	}

	/**
	 * (Jaymo's Kingdoms, by name) What {@code player} could tell {@code villager} of their other: {@code met}, {@code together},
	 * {@code left}, {@code killed} or {@code gone} with their world; empty if the two never met.
	 */
	public static String fate(MinecraftServer server, UUID villager, UUID player) {
		for (Falls.Fall fall : Falls.all(server)) {
			String fate = fate(fall.talks(), fall.site().fallen(), 0, villager, player);
			if (!fate.isEmpty()) {
				return fate;
			}
		}
		List<Past> past = server.overworld().getAttachedOrElse(PAST, List.of());
		for (int i = past.size() - 1; i >= 0; i--) {
			String fate = fate(past.get(i).talks(), past.get(i).fallen(), past.get(i).how(), villager, player);
			if (!fate.isEmpty()) {
				return fate;
			}
		}
		return "";
	}

	private static String fate(Talks talks, int fallen, int how, UUID villager, UUID player) {
		for (int i = 0; i < talks.doubles().size(); i++) {
			Other one = talks.doubles().get(i);
			if (one.id().equals(villager) && one.met().contains(player)) {
				// (once they've stood aside all three count as down, and none of them is)
				return talks.deal() == GONE ? "left" : (fallen & 1 << i) != 0 ? "killed" : how == Aftermath.BROKEN || how == Aftermath.LANDED ? "gone"
					: talks.deal() == TOGETHER ? "together" : "met";
			}
		}
		return "";
	}

	/** (Jaymo's Kingdoms, by name) {@code player} has told {@code villager}: once is enough. */
	public static void told(MinecraftServer server, UUID villager, UUID player) {
		for (Falls.Fall fall : Falls.all(server)) {
			if (living(fall)) {
				Falls.change(server, fall.state().target(), f -> f.with(told(f.talks(), villager, player)));
			}
		}
		List<Past> past = server.overworld().getAttachedOrElse(PAST, List.of()).stream().map(p -> new Past(told(p.talks(), villager, player), p.fallen(), p.how()))
			.filter(p -> p.talks().doubles().stream().anyMatch(d -> !d.met().isEmpty())).toList();
		server.overworld().setAttached(PAST, past.isEmpty() ? null : past);
	}

	private static Talks told(Talks talks, UUID villager, UUID player) {
		return talks.doubles(talks.doubles().stream().map(d -> d.id().equals(villager) ? d.met(d.met().stream().filter(m -> !m.equals(player)).toList()) : d).toList());
	}
}
