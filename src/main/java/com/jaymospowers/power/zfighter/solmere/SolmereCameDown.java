package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The One Who Came Down (Andy's tale, 2026-12-24; Jaymo's Kingdoms tells it, {@code the_one_who_came_down}, and {@code CameDown}
 * there answers who and where its people are): Dob, a castle guard of the {@link Solmeri} who was told to drop a lost man in the
 * sea and took him home instead, and the two who come for him: his sister Ilvane, and Orrend, who trained them both.
 * <ul>
 * <li><b>The fight</b> ({@link Fight}). The player and Dob against the two, out in the field and never near the house. Each of
 * the four is out of it at a quarter of their health, the player too: nobody dies of it. Out before both of the others, the
 * player and Dob have lost, and he is taken.</li>
 * <li><b>If he stays</b> ({@link Hand}), he lives by the wall with his sleeves untied, teaches the player his throw
 * ({@link #taught}), and goes for whoever attacks the town.</li>
 * <li><b>On Solmere</b> ({@link #GUESTS}) he stands beside a different door if he was given up; his sister is there if he was
 * hidden, and both of them if they were beaten.</li>
 * </ul>
 */
public final class SolmereCameDown {
	static final String TALE = "the_one_who_came_down";
	/** On whoever of them is by a door on Solmere: there while a player who knows them is, never kept. */
	static final String GUEST_TAG = "jaymospowers_solmeri_guest";
	/** Each is out of the fight at this share of their health. */
	static final float YIELDS = 0.25F;
	/** The fight begins with Orrend this near the field's middle and the player this near him; this long after (ticks). */
	static final double THERE = 6.0, NEAR = 20.0;
	static final int COUNT = 60;
	/** Not there on foot after this long, they fly; a player further off than this for that long, and it hasn't begun after all. */
	static final int WALKS = 300, LEFT_FOR = 600;
	static final double LEFT = 72.0;
	/** What is said once it is over: this long between (ticks). */
	static final int SAYS = 70;
	/** At home: how far he strolls, how far off he turns back, about how often he strolls (steps of {@link Solmeri#STEP}). */
	static final double STROLL = 8.0, STRAYS = 28.0;
	static final int IDLE_EVERY = 50;
	/** How often he looks round for whoever attacks the town (ticks); how near a player has to be to see his arms. */
	static final int LOOKS = 20;
	static final double SEES = 24.0;
	/** Beaten down by something else, he is back at it from this share of his health. */
	static final float RESTED = 0.6F;
	/** How much harder a player he taught throws. */
	public static final double THROW = 1.5;
	/** On Solmere: how near the player their doors are, and how far from someone's home a door is looked for. */
	static final double DOORS_NEAR = 80.0;
	static final int DOOR = 6;

	/** How it ended. */
	enum End {
		HID, HANDED, WON, LET, LOST;

		static final Codec<End> CODEC = Codec.STRING.xmap(s -> valueOf(s.toUpperCase(Locale.ROOT)), e -> e.name().toLowerCase(Locale.ROOT));

		boolean stays() {
			return this != HANDED && this != LOST;
		}
	}

	/** One of the three as they are met again: their name and their look. */
	record Someone(String name, CompoundTag look) {
		static final Codec<Someone> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Someone::name),
			CompoundTag.CODEC.fieldOf("look").forGetter(Someone::look)).apply(i, Someone::new));
	}

	/** On a player: how it ended for them, and the three of them by role. */
	record Known(End how, Map<String, Someone> them) {
		static final Codec<Known> CODEC = RecordCodecBuilder.create(i -> i.group(
			End.CODEC.fieldOf("how").forGetter(Known::how),
			Codec.unboundedMap(Codec.STRING, Someone.CODEC).fieldOf("them").forGetter(Known::them)).apply(i, Known::new));
	}

	static final AttachmentType<Known> KNOWN = AttachmentRegistry.create(JaymosPowers.id("solmere_came_down"),
		builder -> builder.persistent(Known.CODEC).copyOnDeath());
	/** On a player: that he taught them his throw. */
	static final AttachmentType<Boolean> TAUGHT = AttachmentRegistry.create(JaymosPowers.id("solmere_dobs_throw"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** On Dob, home for good: whose doing it was, which telling of the tale, where the wall is, and what the farmer is called. */
	record Hand(List<UUID> friends, String instance, BlockPos wall, String farmer) {
		static final Codec<Hand> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.listOf().fieldOf("friends").forGetter(Hand::friends),
			Codec.STRING.fieldOf("instance").forGetter(Hand::instance),
			BlockPos.CODEC.fieldOf("wall").forGetter(Hand::wall),
			Codec.STRING.fieldOf("farmer").forGetter(Hand::farmer)).apply(i, Hand::new));
	}

	static final AttachmentType<Hand> HAND = AttachmentRegistry.create(JaymosPowers.id("solmere_farmhand"), builder -> builder.persistent(Hand.CODEC));

	/** One fight, by the telling of the tale it belongs to. */
	private static final class Fight {
		final ServerPlayer player;
		final ServerLevel level;
		final PathfinderMob dob, ilvane, orrend;
		final Vec3 field;
		final long since;
		/** Who has had enough of it: of the three, and the player. */
		final Set<LivingEntity> out = new HashSet<>();
		/** When the blows begin (0: they are on their way to the field); when the next thing is said; since when the player is gone. */
		long begins, next, gone;
		int said;

		Fight(ServerPlayer player, PathfinderMob dob, PathfinderMob ilvane, PathfinderMob orrend, Vec3 field) {
			this.player = player;
			this.level = player.level();
			this.dob = dob;
			this.ilvane = ilvane;
			this.orrend = orrend;
			this.field = field;
			this.since = level.getGameTime();
		}

		boolean has(@Nullable Entity e) {
			return e == dob || e == ilvane || e == orrend;
		}

		boolean on() {
			return begins > 0L && level.getGameTime() >= begins && !won() && !lost();
		}

		boolean won() {
			return out.contains(ilvane) && out.contains(orrend);
		}

		boolean lost() {
			return !won() && out.contains(dob) && out.contains(player);
		}
	}

	private static final Map<String, Fight> FIGHTS = new HashMap<>();
	/** How each fight came out, for everyone who shares the tale. */
	private static final Map<String, String> CAME_OUT = new HashMap<>();
	/** Whom he goes for at home, and when he last looked; and that he is resting. */
	private record Watch(@Nullable LivingEntity foe, long at, boolean rests) {
	}

	private static final Map<PathfinderMob, Watch> WATCHES = new WeakHashMap<>();
	/** Who stands by a door on Solmere, by the player who knows them and their role. */
	private static final Map<String, PathfinderMob> GUESTS = new HashMap<>();
	private static boolean making;

	private SolmereCameDown() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereCameDown::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FIGHTS.clear();
			CAME_OUT.clear();
			WATCHES.clear();
			GUESTS.clear();
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SolmereCameDown::allowDamage);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !stays(entity, source));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			Fight f = entity.isAlive() && entity.getHealth() <= entity.getMaxHealth() * YIELDS ? fight(entity) : null;
			if (f != null && f.on() && (entity != f.player || f.has(source.getEntity()))) {
				out(f, entity);
			}
		});
	}

	// ---- asked of Kingdoms --------------------------------------------------------------------------------------------------

	static @Nullable PathfinderMob who(ServerPlayer player, String tale, String role) {
		return KingdomsCompat.call("CameDown", "who", new Class<?>[] {ServerPlayer.class, String.class, String.class}, null, player, tale, role) instanceof PathfinderMob mob ? mob : null;
	}

	/** {@link #who}; there again if they went missing and {@code player} is by the tale's place {@code key}. */
	static @Nullable PathfinderMob needed(ServerPlayer player, String tale, String role, String key) {
		return KingdomsCompat.call("CameDown", "needed", new Class<?>[] {ServerPlayer.class, String.class, String.class, String.class}, null, player, tale, role, key)
			instanceof PathfinderMob mob ? mob : null;
	}

	static @Nullable BlockPos place(ServerPlayer player, String tale, String key) {
		return KingdomsCompat.call("CameDown", "place", new Class<?>[] {ServerPlayer.class, String.class, String.class}, null, player, tale, key) instanceof BlockPos at ? at : null;
	}

	/** {@code what} ({@code instance} or {@code giver}) of {@code player}'s {@code tale}; empty if they aren't in it. */
	static String told(ServerPlayer player, String tale, String what) {
		return KingdomsCompat.call("CameDown", what, new Class<?>[] {ServerPlayer.class, String.class}, "", player, tale) instanceof String s ? s : "";
	}

	private static void fights(PathfinderMob mob, boolean on) {
		KingdomsCompat.call("CameDown", "fights", new Class<?>[] {PathfinderMob.class, boolean.class}, null, mob, on);
	}

	/** {@code mob} is one of the Solmeri from now on, a warrior: Dob, whom the tale set out as a farmhand. */
	private static void turn(PathfinderMob mob) {
		if (!Solmeri.is(mob)) {
			KingdomsCompat.call("CameDown", "turn", new Class<?>[] {PathfinderMob.class}, null, mob);
			Solmeri.join(mob, Solmeri.WARRIOR);
		}
	}

	static CompoundTag look(PathfinderMob mob) {
		// (with his clothes: a farmhand's are his own)
		return KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag tag ? tag.copy() : new CompoundTag();
	}

	/** Called by Kingdoms (reflection): one of the two for the tale, at {@code at}. Null without MCA. */
	public static @Nullable PathfinderMob body(ServerLevel level, Vec3 at, float yaw, boolean female) {
		return Solmeri.make(level, at, yaw, Solmeri.WARRIOR, female);
	}

	// ---- the tale's steps ---------------------------------------------------------------------------------------------------

	/** Whether {@code op} is one of the tale's: {@code dob_fight} ({@code won} or {@code lost}), {@code dob_end} (its {@code arg} is how). */
	public static boolean op(String op) {
		return op.equals("dob_fight") || op.equals("dob_end");
	}

	public static @Nullable String check(ServerPlayer player, String op, String arg) {
		String instance = told(player, TALE, "instance");
		if (instance.isEmpty()) {
			return null;
		}
		if (op.equals("dob_end")) {
			// (for everyone who shares it: the step is over for them all at once)
			End how = End.valueOf(arg.toUpperCase(Locale.ROOT));
			for (ServerPlayer p : player.level().getServer().getPlayerList().getPlayers()) {
				if (p == player || told(p, TALE, "instance").equals(instance)) {
					end(p, instance, how);
				}
			}
			FIGHTS.remove(instance);
			CAME_OUT.remove(instance);
			return "done";
		}
		String out = CAME_OUT.get(instance);
		if (out == null && !FIGHTS.containsKey(instance)) {
			begin(player, instance);
		}
		return out;
	}

	private static void begin(ServerPlayer player, String instance) {
		BlockPos at = place(player, TALE, "field");
		PathfinderMob dob = needed(player, TALE, "dob", "barn"), ilvane = needed(player, TALE, "ilvane", "barn"), orrend = needed(player, TALE, "orrend", "barn");
		if (at != null && dob != null && ilvane != null && orrend != null && player.isAlive() && player.level() == dob.level() && player.distanceTo(dob) < LEFT) {
			begin(player, instance, dob, ilvane, orrend, Vec3.atBottomCenterOf(at));
		}
	}

	/** {@code player} and {@code dob} against the two, at {@code field}. */
	static void begin(ServerPlayer player, String instance, PathfinderMob dob, PathfinderMob ilvane, PathfinderMob orrend, Vec3 field) {
		turn(dob);
		for (PathfinderMob mob : List.of(dob, ilvane, orrend)) {
			mob.stopRiding();
			mob.setHealth(mob.getMaxHealth());
			fights(mob, true);
		}
		FIGHTS.put(instance, new Fight(player, dob, ilvane, orrend, field));
	}

	/** It has ended for {@code player}, {@code how}; the first of those who share it settles where the three of them go. */
	private static void end(ServerPlayer player, String instance, End how) {
		if (player.hasAttached(KNOWN)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		ServerLevel level = server.overworld();
		PathfinderMob dob = who(player, TALE, "dob");
		PathfinderMob home = Solmeri.in(level).stream().filter(m -> m.hasAttached(HAND) && m.getAttached(HAND).instance().equals(instance)).findFirst().orElse(null);
		Map<String, Someone> them = new HashMap<>();
		for (String role : List.of("dob", "ilvane", "orrend")) {
			PathfinderMob mob = role.equals("dob") && home != null ? home : who(player, TALE, role);
			if (mob != null) {
				them.put(role, new Someone(mob.getName().getString(), look(mob)));
			}
		}
		player.setAttached(KNOWN, new Known(how, Map.copyOf(them)));
		if (how == End.HANDED) {
			SolmereVisitors.earn(player);
		}
		BlockPos wall = place(player, TALE, "barn");
		if (how.stays()) {
			if (home != null) {
				Hand h = home.getAttached(HAND);
				List<UUID> friends = new ArrayList<>(h.friends());
				friends.add(player.getUUID());
				home.setAttached(HAND, new Hand(List.copyOf(friends), h.instance(), h.wall(), h.farmer()));
			} else if (dob != null && wall != null) {
				// (hidden, he comes back up the lane)
				BlockPos lane = how == End.HID ? place(player, TALE, "lane") : null;
				settle(dob, new Hand(List.of(player.getUUID()), instance, wall, told(player, TALE, "giver")), lane == null ? wall : lane);
			}
		} else if (dob != null) {
			turn(dob);
			KingdomsCompat.call("CameDown", "release", new Class<?>[] {PathfinderMob.class, BlockPos.class}, null, dob, dob.blockPosition());
			SolmereThrone.go(dob, level.getGameTime());
		}
		for (String role : List.of("ilvane", "orrend")) {
			PathfinderMob mob = who(player, TALE, role);
			if (mob != null) {
				SolmereThrone.go(mob, level.getGameTime());
			}
		}
	}

	/** He stays: out of the tale, and home, there again at {@code from} if he had gone out of sight. */
	static void settle(PathfinderMob dob, Hand hand, BlockPos from) {
		turn(dob);
		dob.setAttached(HAND, hand);
		KingdomsCompat.call("CameDown", "release", new Class<?>[] {PathfinderMob.class, BlockPos.class}, null, dob, from);
		dob.setPersistenceRequired();
		dob.setTarget(null);
	}

	// ---- the fight ----------------------------------------------------------------------------------------------------------

	private static @Nullable Fight fight(@Nullable Entity e) {
		if (e != null && !FIGHTS.isEmpty()) {
			for (Fight f : FIGHTS.values()) {
				if (f.has(e) || f.player == e) {
					return f;
				}
			}
		}
		return null;
	}

	/** Whether {@code mob} is one of the three while the tale has them, him at home, or one met again: nobody's business but this class's. */
	static boolean is(Entity mob) {
		return mob.hasAttached(HAND) || mob.entityTags().contains(GUEST_TAG) || fight(mob) != null
			|| mob instanceof PathfinderMob && Solmeri.home((PathfinderMob)mob) == null && cast(mob);
	}

	static boolean cast(Entity mob) {
		return Boolean.TRUE.equals(KingdomsCompat.call("CameDown", "tales", new Class<?>[] {Entity.class}, false, mob));
	}

	/** {@code player} struck {@code victim}: true if it is nothing the people on Solmere hear of. */
	static boolean struck(LivingEntity victim) {
		return victim.level().dimension() != Solmere.LEVEL && is(victim);
	}

	/** Whether {@code by} may hurt {@code victim} though both are Solmeri. */
	static boolean against(Entity by, Entity victim) {
		Fight f = fight(by);
		return f != null && f.has(victim) && (by == f.dob) != (victim == f.dob);
	}

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		Fight f = fight(victim);
		if (f == null || !f.has(victim) && !f.has(source.getEntity())) {
			return true;
		}
		// (no blows before it begins, none at whoever is out, none between those on one side)
		Entity by = source.getEntity();
		return by != null && f.on() && !f.out.contains(victim) && !(by instanceof LivingEntity one && f.out.contains(one)) && !(victim == f.dob && by instanceof Player)
			&& !(victim == f.player && by == f.dob);
	}

	/** About to die of it: held at a yield instead. Him, at home, nothing kills but a player. */
	private static boolean stays(LivingEntity entity, DamageSource source) {
		Fight f = fight(entity);
		if (f != null && f.on() && (entity != f.player || f.has(source.getEntity()))) {
			entity.setHealth(Math.max(1.0F, entity.getMaxHealth() * YIELDS));
			out(f, entity);
			return true;
		}
		if (entity.hasAttached(HAND) && !(source.getEntity() instanceof Player)) {
			entity.setHealth(Math.max(1.0F, entity.getMaxHealth() * YIELDS));
			WATCHES.put((PathfinderMob)entity, new Watch(null, entity.level().getGameTime(), true));
			return true;
		}
		return false;
	}

	private static void out(Fight f, LivingEntity who) {
		if (!f.out.add(who)) {
			return;
		}
		if (who instanceof PathfinderMob mob) {
			mob.setTarget(null);
			ZFighterStrings.release(mob);
			mob.getNavigation().stop();
		}
		if (who == f.orrend) {
			Solmeri.say(who, words("orrend.beaten"));
		} else if (who == f.ilvane) {
			Solmeri.say(who, words("ilvane.beaten"));
		}
		f.next = f.level.getGameTime() + SAYS;
	}

	private static Component words(String key, Object... args) {
		return Component.translatable("talk.jaymospowers.solmeri.dob." + key, args);
	}

	/** Whom {@code mob} fights: in the field, or for the town. */
	static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob mob) {
		Fight f = fight(mob);
		if (f != null) {
			if (!f.on() || f.out.contains(mob)) {
				return null;
			}
			LivingEntity him = f.out.contains(f.dob) ? null : f.dob, you = f.out.contains(f.player) || !f.player.isAlive() || f.player.level() != level ? null : f.player;
			if (mob == f.dob) {
				// (whichever of the two the player isn't busy with; Orrend, if it is all one)
				LivingEntity yours = f.player.getLastHurtMob();
				LivingEntity first = yours == f.orrend ? f.ilvane : f.orrend, second = first == f.orrend ? f.ilvane : f.orrend;
				return f.out.contains(first) ? second : first;
			}
			LivingEntity first = mob == f.orrend ? him : you, second = first == him ? you : him;
			return first != null ? first : second;
		}
		Hand hand = mob.getAttached(HAND);
		return hand == null ? null : forTheTown(level, mob, hand);
	}

	/** Whoever attacks the town he lives by, or struck him. */
	private static @Nullable LivingEntity forTheTown(ServerLevel level, PathfinderMob mob, Hand hand) {
		long now = level.getGameTime();
		Watch w = WATCHES.getOrDefault(mob, new Watch(null, 0L, false));
		if (w.rests()) {
			if (mob.getHealth() < mob.getMaxHealth() * RESTED) {
				return null;
			}
			w = new Watch(null, 0L, false);
		}
		boolean stands = w.foe() != null && w.foe().isAlive() && w.foe().level() == level;
		if (now - w.at() >= LOOKS || !stands && w.foe() != null) {
			LivingEntity struck = mob.getLastHurtByMob();
			LivingEntity foe = struck != null && struck.isAlive() && !(struck instanceof Player) && !Solmeri.is(struck) && struck.distanceTo(mob) < Solmeri.ANSWERS ? struck
				: KingdomsCompat.call("CameDown", "attacker", new Class<?>[] {ServerLevel.class, BlockPos.class, PathfinderMob.class}, null, level, hand.wall(), mob)
					instanceof LivingEntity e ? e : null;
			w = new Watch(foe, now, false);
			WATCHES.put(mob, w);
		}
		return w.foe() != null && w.foe().isAlive() ? w.foe() : null;
	}

	/** Whether {@code mob} has something to do here with no one to fight, and does it. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		Fight f = fight(mob);
		if (f != null) {
			field(f, mob, now);
			return true;
		}
		Hand hand = mob.getAttached(HAND);
		if (hand != null) {
			atHome(level, mob, hand, now);
			return true;
		}
		// (by a door on Solmere, or where the tale has them: Kingdoms walks them)
		if (mob.entityTags().contains(GUEST_TAG)) {
			Player near = level.getNearestPlayer(mob, 8.0);
			if (near != null) {
				mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
			}
			return true;
		}
		return Solmeri.home(mob) == null && level.dimension() != Solmere.LEVEL && cast(mob);
	}

	private static void field(Fight f, PathfinderMob mob, long now) {
		if (f.won() || f.lost() || f.out.contains(mob)) {
			if (f.won() && mob == f.ilvane && f.said >= 1 && mob.distanceTo(f.dob) > 1.8) {
				mob.getNavigation().moveTo(f.dob, 0.6);
			} else {
				mob.getNavigation().stop();
			}
			mob.getLookControl().setLookAt(mob == f.dob ? f.ilvane : f.dob, 30.0F, 30.0F);
			return;
		}
		Vec3 at = f.field.add(mob == f.dob ? -4.0 : 4.0, 0.0, mob == f.ilvane ? 3.0 : 0.0);
		if (mob.position().distanceTo(at) > 2.5) {
			if (now - f.since > WALKS || !mob.getNavigation().moveTo(at.x, at.y, at.z, 0.7) && now - f.since > WALKS / 3) {
				Brawl.flyOver(mob, at, Solmeri.STEP + 4);
			}
		} else {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(mob == f.dob ? f.orrend : f.dob, 30.0F, 30.0F);
		}
	}

	private static void step(String instance, Fight f) {
		long now = f.level.getGameTime();
		boolean here = !f.player.isRemoved() && f.player.isAlive() && f.player.level() == f.level && f.player.distanceTo(f.orrend) < LEFT;
		if (f.dob.isRemoved() || f.ilvane.isRemoved() || f.orrend.isRemoved()) {
			over(instance, f, null);
			return;
		}
		if (f.won()) {
			if (now < f.next) {
				return;
			}
			f.next = now + SAYS;
			switch (f.said++) {
				case 0 -> {
				}
				case 1 -> Solmeri.say(f.ilvane, words("ilvane.written"));
				case 2 -> Solmeri.say(f.dob, words("written"));
				// (she straightens his collar)
				case 3 -> f.ilvane.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				default -> over(instance, f, "won");
			}
			return;
		}
		if (f.lost()) {
			if (now >= f.next) {
				over(instance, f, "lost");
			}
			return;
		}
		if (f.begins == 0L) {
			if (here && f.orrend.position().distanceTo(f.field) < THERE && f.player.distanceTo(f.orrend) < NEAR) {
				f.begins = now + COUNT;
				SolmereArms.show(f.dob, COUNT);
				SolmereArms.show(f.ilvane, COUNT);
				SolmereArms.show(f.orrend, COUNT);
			}
			return;
		}
		if (here) {
			f.gone = 0L;
		} else if (f.gone == 0L) {
			f.gone = now;
		} else if (now - f.gone > LEFT_FOR) {
			// (they went, or died of something else: it is all to do again when they are back)
			over(instance, f, null);
		}
	}

	/** The fight is over, {@code how} (null: it isn't settled, and begins again when the player is back). */
	private static void over(String instance, Fight f, @Nullable String how) {
		FIGHTS.remove(instance);
		for (PathfinderMob mob : List.of(f.dob, f.ilvane, f.orrend)) {
			if (!mob.isRemoved()) {
				mob.setTarget(null);
				mob.setLastHurtByMob(null);
				ZFighterStrings.release(mob);
				fights(mob, false);
			}
		}
		if (how != null) {
			CAME_OUT.put(instance, how);
		}
	}

	// ---- at home --------------------------------------------------------------------------------------------------------------

	private static void atHome(ServerLevel level, PathfinderMob mob, Hand hand, long now) {
		if (level.getNearestPlayer(mob, SEES) != null) {
			// (he has stopped tying his sleeves)
			SolmereArms.show(mob, SolmereArms.OUT);
		}
		Player near = level.getNearestPlayer(mob, 8.0);
		if (near != null) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
		Vec3 at = Vec3.atBottomCenterOf(hand.wall());
		if (mob.position().distanceTo(at) > STRAYS) {
			Brawl.flyOver(mob, at, Solmeri.STEP + 4);
		} else if (!Brawl.flying(mob) && mob.getNavigation().isDone() && mob.getRandom().nextInt(IDLE_EVERY) == 0) {
			if (mob.getRandom().nextInt(3) == 0) {
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			} else {
				mob.getNavigation().moveTo(at.x + (mob.getRandom().nextDouble() * 2.0 - 1.0) * STROLL, at.y, at.z + mob.getRandom().nextDouble() * STROLL / 2.0, 0.6);
			}
		}
	}

	/** Whether he taught {@code e} his throw. */
	public static boolean taught(@Nullable Entity e) {
		return e instanceof Player player && player.getAttachedOrElse(TAUGHT, false);
	}

	/** {@code npc}'s talk screen, if it is one of them with something of their own to say to {@code player}. */
	static boolean talk(ServerPlayer player, PathfinderMob npc) {
		Hand hand = npc.getAttached(HAND);
		if (hand != null) {
			List<Option> options = new ArrayList<>();
			if (hand.friends().contains(player.getUUID()) && !taught(player)) {
				options.add(Option.of("talk.jaymospowers.solmeri.dob.ask.throw", true, () -> {
					player.setAttached(TAUGHT, true);
					ZFighterNpcs.ask(player, npc, words("throw"), List.of());
				}));
			}
			ZFighterNpcs.ask(player, npc, words("sleeves", hand.farmer()), options);
			return true;
		}
		for (Map.Entry<String, PathfinderMob> e : GUESTS.entrySet()) {
			Known k = player.getAttached(KNOWN);
			if (e.getValue() == npc && k != null && e.getKey().startsWith(player.getStringUUID())) {
				String role = e.getKey().substring(player.getStringUUID().length() + 1);
				ZFighterNpcs.ask(player, npc, words("solmere." + role + (role.equals("dob") ? "" : "." + k.how().name().toLowerCase(Locale.ROOT))), List.of());
				return true;
			}
		}
		return false;
	}

	// ---- on Solmere -------------------------------------------------------------------------------------------------------------

	/** One of them left over from before the server stopped. */
	static boolean astray(PathfinderMob mob) {
		return !making && mob.entityTags().contains(GUEST_TAG) && !GUESTS.containsValue(mob);
	}

	/** Who of the three is met on Solmere, by how it ended. */
	static List<String> met(End how) {
		return switch (how) {
			case HANDED, LOST -> List.of("dob");
			case HID -> List.of("ilvane");
			case WON -> List.of("ilvane", "orrend");
			case LET -> List.of();
		};
	}

	private static void tick(MinecraftServer server) {
		for (Map.Entry<String, Fight> e : new ArrayList<>(FIGHTS.entrySet())) {
			step(e.getKey(), e.getValue());
		}
		if (server.getTickCount() % 40 != 13) {
			return;
		}
		ServerLevel solmere = server.getLevel(Solmere.LEVEL);
		GUESTS.entrySet().removeIf(e -> {
			PathfinderMob mob = e.getValue();
			if (!mob.isRemoved() && mob.isAlive() && solmere != null && solmere.getNearestPlayer(mob, Solmeri.AWAKE) != null) {
				return false;
			}
			mob.discard();
			return true;
		});
		if (solmere == null || !SolmereMap.ready()) {
			return;
		}
		for (ServerPlayer player : solmere.players()) {
			Known k = player.getAttached(KNOWN);
			if (k == null || SolmereVisitors.crossed(player)) {
				continue;
			}
			for (String role : met(k.how())) {
				String key = player.getStringUUID() + "/" + role;
				Someone one = k.them().get(role);
				BlockPos at = one == null || GUESTS.containsKey(key) ? null : door(solmere, player, role);
				if (at != null) {
					PathfinderMob mob = guest(solmere, at, one, role.equals("ilvane"));
					if (mob != null) {
						GUESTS.put(key, mob);
					}
				}
			}
		}
	}

	private static @Nullable PathfinderMob guest(ServerLevel level, BlockPos at, Someone one, boolean female) {
		making = true;
		try {
			PathfinderMob mob = Solmeri.make(level, Vec3.atBottomCenterOf(at), level.getRandom().nextFloat() * 360.0F, Solmeri.WARRIOR, female);
			if (mob != null) {
				mob.addTag(GUEST_TAG);
				// (in the uniform, whatever they were met in)
				CompoundTag look = one.look().copy();
				look.remove("clothes");
				Solmeri.seenBefore(mob, one.name(), look);
			}
			return mob;
		} finally {
			making = false;
		}
	}

	/** A place to stand beside somebody's door near {@code player}, not taken by another of them; null if none is near. */
	static @Nullable BlockPos door(ServerLevel level, ServerPlayer player, String role) {
		int skip = role.equals("orrend") ? 1 : 0;
		for (Solmeri.Home home : Solmeri.HOMES) {
			if (home.standing() > Solmeri.WARRIOR || home.at().distToCenterSqr(player.position()) > DOORS_NEAR * DOORS_NEAR || SolmereVisitors.inCastle(home.at())
				|| !level.isPositionEntityTicking(home.at())) {
				continue;
			}
			BlockPos at = door(level, home, skip);
			if (at != null) {
				return at;
			}
			skip = 0;
		}
		return null;
	}

	/** Beside {@code home}'s door, clear of any of them; the next such place after {@code skip} of them. */
	static @Nullable BlockPos door(ServerLevel level, Solmeri.Home home, int skip) {
		for (BlockPos p : BlockPos.betweenClosed(home.at().offset(-DOOR, -2, -DOOR), home.at().offset(DOOR, 2, DOOR))) {
			if (!(level.getBlockState(p).getBlock() instanceof DoorBlock) || level.getBlockState(p.below()).getBlock() instanceof DoorBlock) {
				continue;
			}
			Direction facing = level.getBlockState(p).getValue(DoorBlock.FACING);
			for (Direction out : List.of(facing.getOpposite(), facing)) {
				BlockPos beside = p.relative(out).relative(out.getClockWise());
				if (stands(level, beside) && GUESTS.values().stream().noneMatch(m -> m.blockPosition().closerThan(beside, 2.0)) && skip-- <= 0) {
					return beside.immutable();
				}
			}
		}
		return null;
	}

	static boolean stands(ServerLevel level, BlockPos at) {
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
			&& level.getFluidState(at).isEmpty() && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty();
	}
}
