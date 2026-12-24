package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Who rules the {@link Solmeri} (Andy's picks, 2026-12-23).
 * <ul>
 * <li><b>Winning it.</b> A visitor who earned their stay ({@link SolmereDuel}) asks the ruler in the throne hall and fights them
 * alone; or fights a way in, with every guard of the castle on them, and beats the ruler all the same. Beaten, the ruler kneels
 * and lives on beside the throne. A challenger who falls may ask again in a week.</li>
 * <li><b>Holding it.</b> The Solmeri obey whoever holds it. A goat horn, any of them, calls three warriors down out of the sky,
 * wherever its holder is, and sends them off again; one who falls is made up for in three days.</li>
 * <li><b>Keeping it.</b> About every ten days (of its holder's time in the world) one of them as strong as a ruler comes to
 * where the holder is and says so, and comes back a day later to fight. Lost, the throne is theirs, the warriors go, and the
 * holder has to win it back.</li>
 * </ul>
 */
public final class SolmereThrone {
	// ---- tuning ----
	/** Between challengers, a challenger's notice, and how long someone who lost must wait to ask again (ticks). */
	static final int CHALLENGE_EVERY = 10 * 24000, NOTICE = 24000;
	static final long ASK_AGAIN = 7 * 24000L;
	/** How many warriors answer the horn; a fallen one is made up for after this long. */
	static final int WARRIORS = 3;
	static final long MADE_UP = 3 * 24000L;
	/** Before the blows of an asked-for fight (ticks), and how far from the ruler its challenger may go. */
	static final int COUNT = 60;
	static final double LEAVES = 80.0;
	/** A challenger, or a warrior, further off than this (or in another world) comes again from the sky. */
	static final double LOST = 80.0;
	static final double SAYS_FROM = 5.0, FOLLOWS = 7.0, FLIES_AFTER = 14.0, GUARDS = 24.0;
	/** How long they kneel; how long one who leaves climbs before they are gone; how long one stuck is waited for. */
	static final int KNEELS = 200, LEAVING = 80, STUCK = 600;
	static final double KNEEL_RANGE = 48.0, BOSS_SEEN = 96.0;
	/** Out of the sky: this far up, this far to the side. */
	static final double SKY_UP = 38.0, SKY_OFF = 14.0;
	/** On one who was called or came to challenge: not of any home, and never kept past a restart. */
	static final String CALLED_TAG = "jaymospowers_solmeri_called";

	/**
	 * The throne: who holds it (none: one of their own), how often one of their own has taken it, the ticks till the next
	 * challenger comes to say so, the ticks till the one who did comes to fight (-1: none did), when each fallen warrior is made
	 * up for, whether the warriors are called, and the look and name of the last challenger (who is the ruler if they won).
	 */
	record Reign(Optional<UUID> holder, int crown, int quiet, int due, List<Long> fallen, boolean called, CompoundTag look, String name) {
		static final Codec<Reign> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.optionalFieldOf("holder").forGetter(Reign::holder),
			Codec.INT.fieldOf("crown").forGetter(Reign::crown),
			Codec.INT.fieldOf("quiet").forGetter(Reign::quiet),
			Codec.INT.fieldOf("due").forGetter(Reign::due),
			Codec.LONG.listOf().fieldOf("fallen").forGetter(Reign::fallen),
			Codec.BOOL.fieldOf("called").forGetter(Reign::called),
			CompoundTag.CODEC.fieldOf("look").forGetter(Reign::look),
			Codec.STRING.fieldOf("name").forGetter(Reign::name)).apply(i, Reign::new));
		static final Reign NONE = new Reign(Optional.empty(), 0, CHALLENGE_EVERY, -1, List.of(), false, new CompoundTag(), "");

		Reign times(int quiet, int due) {
			return new Reign(holder, crown, quiet, due, fallen, called, look, name);
		}

		Reign fallen(List<Long> fallen) {
			return new Reign(holder, crown, quiet, due, List.copyOf(fallen), called, look, name);
		}

		Reign called(boolean called) {
			return new Reign(holder, crown, quiet, due, fallen, called, look, name);
		}

		Reign challenger(CompoundTag look, String name) {
			return new Reign(holder, crown, quiet, due, fallen, called, look, name);
		}
	}

	/** On Solmere. */
	static final AttachmentType<Reign> REIGN = AttachmentRegistry.create(JaymosPowers.id("solmere_reign"), builder -> builder.persistent(Reign.CODEC));
	/** On a ruler of theirs: which of them ({@link Reign#crown}). */
	static final AttachmentType<Integer> CROWN = AttachmentRegistry.create(JaymosPowers.id("solmere_crown"), builder -> builder.persistent(Codec.INT));
	/** On a player: when they may ask the ruler again (game time). */
	static final AttachmentType<Long> NEXT = AttachmentRegistry.create(JaymosPowers.id("solmere_throne_next"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** A fight for the throne that was asked for. */
	private record Bout(UUID player, PathfinderMob ruler, long begins) {
	}

	private static @Nullable Bout bout;

	private enum Stage {
		TO_SAY, TO_FIGHT, COUNT, FIGHT
	}

	/** One who has come for the holder's throne. */
	private static final class Challenger {
		PathfinderMob mob;
		Stage stage;
		long since;

		Challenger(PathfinderMob mob, Stage stage, long since) {
			this.mob = mob;
			this.stage = stage;
			this.since = since;
		}
	}

	private static @Nullable Challenger challenger;
	/** The warriors who answered the horn. */
	private static final List<PathfinderMob> CALLED = new ArrayList<>();
	/** Those going off again, and when they are gone; those kneeling, and until when. */
	private static final Map<PathfinderMob, Long> GOING = new HashMap<>(), KNEELING = new WeakHashMap<>();
	private static final Map<PathfinderMob, ServerBossEvent> BARS = new HashMap<>();
	/** True while one of these is being made (it is in the world a moment before it is known here). */
	private static boolean making;

	private SolmereThrone() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereThrone::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			bout = null;
			challenger = null;
			CALLED.clear();
			GOING.clear();
			KNEELING.clear();
			BARS.clear();
		});
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SolmereThrone::allowDamage);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !yields(entity, source));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				died(player);
			}
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (player instanceof ServerPlayer p && p.getItemInHand(hand).is(Items.GOAT_HORN) && !p.getCooldowns().isOnCooldown(p.getItemInHand(hand)) && holds(p)) {
				horn(p);
			}
			return InteractionResult.PASS;
		});
	}

	// ---- the throne -------------------------------------------------------------------------------------------------------

	private static @Nullable ServerLevel solmere(MinecraftServer server) {
		return server.getLevel(Solmere.LEVEL);
	}

	static Reign reign(MinecraftServer server) {
		ServerLevel level = solmere(server);
		return level == null ? Reign.NONE : level.getAttachedOrElse(REIGN, Reign.NONE);
	}

	private static void set(MinecraftServer server, Reign reign) {
		ServerLevel level = solmere(server);
		if (level != null) {
			level.setAttached(REIGN, reign);
		}
	}

	/** Whether {@code player} holds the throne of the Solmeri. */
	public static boolean holds(ServerPlayer player) {
		return reign(player.level().getServer()).holder().filter(player.getUUID()::equals).isPresent();
	}

	/** Where the ruler belongs: on the seat, or beside it while a player holds the throne. */
	static BlockPos place(ServerLevel level, BlockPos seat) {
		if (reign(level.getServer()).holder().isEmpty()) {
			return seat;
		}
		for (int dz = 4; dz >= 2; dz--) {
			for (int side : new int[] {dz, -dz}) {
				BlockPos at = seat.offset(1, 0, side);
				if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty()
					&& !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) {
					return at;
				}
			}
		}
		return seat;
	}

	/** {@code mob} is the ruler now: the last challenger to have won, if one has. */
	static void seated(ServerLevel level, PathfinderMob mob) {
		Reign r = reign(level.getServer());
		mob.setAttached(CROWN, r.crown());
		if (r.crown() > 0) {
			Solmeri.seenBefore(mob, r.name(), r.look());
		}
	}

	/** A ruler of before, once another of theirs has the throne: a warrior like the rest. */
	static void unseated(ServerLevel level, PathfinderMob mob) {
		if (Solmeri.standing(mob) != Solmeri.RULER || mob.entityTags().contains(CALLED_TAG)
			|| mob.getAttachedOrElse(CROWN, 0) >= reign(level.getServer()).crown()) {
			return;
		}
		List<Integer> guards = new ArrayList<>();
		for (int i = 0; i < Solmeri.HOMES.size(); i++) {
			if (Solmeri.HOMES.get(i).standing() == Solmeri.WARRIOR && SolmereVisitors.inCastle(Solmeri.HOMES.get(i).at())) {
				guards.add(i);
			}
		}
		Solmeri.become(mob, Solmeri.WARRIOR);
		if (!guards.isEmpty()) {
			mob.setAttached(Solmeri.HOME, guards.get(mob.getRandom().nextInt(guards.size())));
		}
	}

	/** {@code player} takes the throne (they beat its ruler, or an operator says so). */
	static void crown(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		dismiss(server);
		set(server, new Reign(Optional.of(player.getUUID()), reign(server).crown(), CHALLENGE_EVERY, -1, List.of(), false, new CompoundTag(), ""));
		SolmereVisitors.earn(player);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.throne").withStyle(ChatFormatting.GOLD));
		player.level().playSound(null, player.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** (An operator's.) The next challenger comes now; if one has given notice, their day is up. False if no player holds the throne. */
	static boolean hasten(MinecraftServer server) {
		Reign r = reign(server);
		if (r.holder().isEmpty()) {
			return false;
		}
		set(server, r.due() >= 0 ? r.times(r.quiet(), 0) : r.times(0, -1));
		return true;
	}

	// ---- asked for --------------------------------------------------------------------------------------------------------

	/** Whether {@code player} may ask {@code ruler} for the throne now. */
	static boolean mayAsk(ServerPlayer player, LivingEntity ruler) {
		return bout == null && Solmeri.standing(ruler) == Solmeri.RULER && !ruler.entityTags().contains(CALLED_TAG) && SolmereVisitors.earned(player)
			&& reign(player.level().getServer()).holder().isEmpty() && !SolmereVisitors.crossed(player)
			&& player.level().getGameTime() >= player.getAttachedOrElse(NEXT, 0L);
	}

	static void begin(ServerPlayer player, PathfinderMob ruler) {
		if (mayAsk(player, ruler)) {
			bout = new Bout(player.getUUID(), ruler, player.level().getGameTime() + COUNT);
			player.sendOverlayMessage(Component.literal("3"));
		}
	}

	/** The fight asked for is over with nobody the winner: the challenger fell, or ran. */
	private static void lost(@Nullable ServerPlayer player, String line) {
		Bout b = bout;
		bout = null;
		if (b == null) {
			return;
		}
		b.ruler().setTarget(null);
		b.ruler().setLastHurtByMob(null);
		ZFighterStrings.release(b.ruler());
		if (player != null) {
			player.setAttached(NEXT, b.ruler().level().getGameTime() + ASK_AGAIN);
		}
		Solmeri.say(b.ruler(), Solmeri.line(b.ruler(), line, 2));
	}

	// ---- what the rest ask ------------------------------------------------------------------------------------------------

	/** Whether {@code mob} is in this now: its fight, its walk and its rest are said here. */
	static boolean busy(PathfinderMob mob) {
		return bout != null && bout.ruler() == mob || challenger != null && challenger.mob == mob || CALLED.contains(mob) || GOING.containsKey(mob) || KNEELING.containsKey(mob);
	}

	/** Whether {@code e} is one of the warriors who answered the horn. */
	static boolean serves(Entity e) {
		return e instanceof PathfinderMob mob && CALLED.contains(mob);
	}

	/** One who was called or came to challenge, that nobody here knows. */
	static boolean astray(PathfinderMob mob) {
		return !making && mob.entityTags().contains(CALLED_TAG) && !busy(mob) && !SolmereTesters.is(mob);
	}

	/** Whether {@code player} may strike {@code victim} without crossing them all. */
	static boolean allowed(ServerPlayer player, LivingEntity victim) {
		return bout != null && bout.ruler() == victim && bout.player().equals(player.getUUID()) || challenger != null && challenger.mob == victim
			|| victim instanceof PathfinderMob mob && CALLED.contains(mob);
	}

	static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob mob) {
		long now = level.getGameTime();
		if (KNEELING.containsKey(mob) || GOING.containsKey(mob)) {
			return null;
		}
		if (bout != null && bout.ruler() == mob) {
			return now >= bout.begins() ? level.getPlayerByUUID(bout.player()) : null;
		}
		if (challenger != null && challenger.mob == mob) {
			return challenger.stage == Stage.FIGHT && holder(level) instanceof ServerPlayer p && p.isAlive() ? p : null;
		}
		ServerPlayer owner = holder(level);
		if (owner == null || !CALLED.contains(mob)) {
			return null;
		}
		LivingEntity hit = owner.getLastHurtMob(), by = owner.getLastHurtByMob();
		if (foeOfOurs(owner, mob, hit) && owner.tickCount - owner.getLastHurtMobTimestamp() < 200) {
			return hit;
		}
		if (foeOfOurs(owner, mob, by) && owner.tickCount - owner.getLastHurtByMobTimestamp() < 200) {
			return by;
		}
		if (foeOfOurs(owner, mob, mob.getTarget())) {
			return mob.getTarget();
		}
		for (Mob m : level.getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(GUARDS), m -> m.getTarget() == owner)) {
			if (foeOfOurs(owner, mob, m)) {
				return m;
			}
		}
		LivingEntity mine = mob.getLastHurtByMob();
		return foeOfOurs(owner, mob, mine) ? mine : null;
	}

	/** (A challenger's fight is the holder's own: the warriors stand off.) */
	private static boolean foeOfOurs(ServerPlayer owner, PathfinderMob mob, @Nullable LivingEntity e) {
		return e != null && e != owner && e.isAlive() && e.level() == mob.level() && !Solmeri.is(e) && e.distanceTo(owner) < GUARDS * 2.0
			&& !(e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()));
	}

	private static @Nullable ServerPlayer holder(ServerLevel level) {
		return reign(level.getServer()).holder().map(id -> level.getPlayerByUUID(id)).orElse(null) instanceof ServerPlayer p ? p : null;
	}

	/** What {@code mob} does with no one to fight, if it is in this. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		if (KNEELING.containsKey(mob)) {
			mob.getNavigation().stop();
			mob.setShiftKeyDown(true);
			return true;
		}
		if (GOING.containsKey(mob)) {
			Brawl.flyOver(mob, mob.position().add(0.0, 30.0, 0.0), Solmeri.STEP + 4);
			return true;
		}
		if (bout != null && bout.ruler() == mob) {
			mob.getNavigation().stop();
			if (level.getPlayerByUUID(bout.player()) instanceof ServerPlayer p) {
				mob.getLookControl().setLookAt(p, 30.0F, 30.0F);
			}
			return true;
		}
		ServerPlayer holder = holder(level);
		if (challenger != null && challenger.mob == mob) {
			if (holder != null) {
				comes(level, challenger, holder, now);
			}
			return true;
		}
		if (!CALLED.contains(mob)) {
			return false;
		}
		if (holder != null) {
			double d = mob.distanceTo(holder);
			if (d > FLIES_AFTER || Brawl.flying(mob) && d > SAYS_FROM) {
				Brawl.flyTo(mob, holder);
			} else if (d > FOLLOWS) {
				mob.getNavigation().moveTo(holder, 1.1);
			} else if (!Brawl.flying(mob)) {
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(holder, 30.0F, 30.0F);
			}
		}
		return true;
	}

	/** A challenger on the way to the holder, and what they have to say there. */
	private static void comes(ServerLevel level, Challenger c, ServerPlayer holder, long now) {
		c.mob.getLookControl().setLookAt(holder, 30.0F, 30.0F);
		if (c.stage == Stage.COUNT) {
			if (now >= c.since + COUNT) {
				c.stage = Stage.FIGHT;
				c.since = now;
			}
			return;
		}
		if (c.stage == Stage.FIGHT) {
			return;
		}
		if (c.mob.distanceTo(holder) > SAYS_FROM) {
			Brawl.flyTo(c.mob, holder);
			return;
		}
		MinecraftServer server = level.getServer();
		if (c.stage == Stage.TO_SAY) {
			Solmeri.say(c.mob, Solmeri.line(c.mob, "throne.notice", 3));
			holder.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.notice").withStyle(ChatFormatting.GOLD));
			set(server, reign(server).times(0, NOTICE));
			challenger = null;
			go(c.mob, now);
		} else {
			Solmeri.say(c.mob, Solmeri.line(c.mob, "throne.time", 3));
			c.stage = Stage.COUNT;
			c.since = now;
		}
	}

	// ---- how it goes ------------------------------------------------------------------------------------------------------

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (victim instanceof PathfinderMob mob && KNEELING.containsKey(mob)) {
			return false;
		}
		Bout b = bout;
		if (b == null || b.ruler() != victim || !(source.getEntity() instanceof LivingEntity by) || amount <= 0.0F) {
			return true;
		}
		if (by.getUUID().equals(b.player())) {
			return victim.level().getGameTime() >= b.begins();
		}
		// a helper: it isn't a fight for the throne any more, and every guard joins in
		bout = null;
		if (victim.level().getPlayerByUUID(b.player()) instanceof ServerPlayer player) {
			player.setAttached(NEXT, victim.level().getGameTime() + ASK_AGAIN);
			SolmereVisitors.cross(player, "throne");
		}
		return true;
	}

	/** A ruler, or a challenger, about to die of a player's blow kneels instead; true if so. */
	private static boolean yields(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof PathfinderMob mob) || !(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		MinecraftServer server = level.getServer();
		boolean came = challenger != null && challenger.mob == mob;
		if (!came && (!Solmeri.is(mob) || Solmeri.standing(mob) != Solmeri.RULER || mob.entityTags().contains(CALLED_TAG))) {
			return false;
		}
		LivingEntity by = source.getEntity() instanceof LivingEntity e ? e : mob.getLastHurtByMob();
		Reign r = reign(server);
		if (came) {
			// (whatever felled them, they lost)
			mob.setHealth(mob.getMaxHealth() * 0.2F);
			challenger = null;
			set(server, r.times(CHALLENGE_EVERY, -1));
			kneel(mob, level.getGameTime());
			Solmeri.say(mob, Solmeri.line(mob, "throne.beaten", 2));
			return true;
		}
		if (!(by instanceof ServerPlayer player) || r.holder().isPresent()) {
			return false;
		}
		mob.setHealth(mob.getMaxHealth() * 0.2F);
		bout = null;
		long now = level.getGameTime();
		crown(player);
		for (PathfinderMob other : Solmeri.in(level)) {
			if (other.distanceTo(mob) < KNEEL_RANGE && !Solmeri.child(other)) {
				kneel(other, now);
			}
		}
		Solmeri.say(mob, Solmeri.line(mob, "throne.yours", 2));
		return true;
	}

	private static void kneel(PathfinderMob mob, long now) {
		KNEELING.put(mob, now + KNEELS);
		mob.setTarget(null);
		mob.setLastHurtByMob(null);
		ZFighterStrings.release(mob);
		mob.setShiftKeyDown(true);
	}

	/** {@code player} is dead: a fight for the throne they were in is lost, and the throne with it if it was theirs. */
	private static void died(ServerPlayer player) {
		if (bout != null && bout.player().equals(player.getUUID())) {
			lost(player, "throne.fell");
		}
		if (challenger != null && (challenger.stage == Stage.FIGHT || challenger.stage == Stage.COUNT) && holds(player)) {
			usurped(player);
		}
	}

	/** The challenger has won: the throne is one of theirs again. */
	private static void usurped(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Challenger c = challenger;
		Reign r = reign(server);
		challenger = null;
		dismiss(server);
		set(server, new Reign(Optional.empty(), r.crown() + 1, CHALLENGE_EVERY, -1, List.of(), false, r.look(), r.name()));
		ServerLevel solmere = solmere(server);
		if (solmere != null) {
			Solmeri.empty(solmere, 0);
		}
		// (they may ask for it back: beating the ruler is how, and no warrior need be beaten again)
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.usurped").withStyle(ChatFormatting.RED));
		if (c != null) {
			Solmeri.say(c.mob, Solmeri.line(c.mob, "throne.mine", 2));
			go(c.mob, c.mob.level().getGameTime());
		}
	}

	/** One of the called is dead ({@link Solmeri}). */
	static void fell(ServerLevel level, LivingEntity entity) {
		if (entity instanceof PathfinderMob mob && CALLED.remove(mob)) {
			MinecraftServer server = level.getServer();
			List<Long> fallen = new ArrayList<>(reign(server).fallen());
			fallen.add(level.getGameTime() + MADE_UP);
			set(server, reign(server).fallen(fallen));
		}
	}

	// ---- the horn ---------------------------------------------------------------------------------------------------------

	private static void horn(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		Reign r = reign(server);
		if (r.called()) {
			dismiss(server);
			set(server, r.called(false));
			return;
		}
		long now = player.level().getGameTime();
		if (r.fallen().stream().filter(t -> t > now).count() >= WARRIORS) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.none_left"));
			return;
		}
		set(server, r.called(true));
	}

	/** The called go off again. */
	private static void dismiss(MinecraftServer server) {
		for (PathfinderMob mob : CALLED) {
			if (!mob.isRemoved()) {
				go(mob, mob.level().getGameTime());
			}
		}
		CALLED.clear();
	}

	static void go(PathfinderMob mob, long now) {
		mob.setTarget(null);
		ZFighterStrings.release(mob);
		KNEELING.remove(mob);
		mob.setShiftKeyDown(false);
		GOING.put(mob, now + LEAVING);
	}

	/** One of them come out of the sky by {@code player} (or, with no sky there, stepping out close by); null if there is nowhere. */
	static @Nullable PathfinderMob come(ServerPlayer player, int standing) {
		ServerLevel level = player.level();
		Vec3 at = arrival(level, player);
		if (at == null) {
			return null;
		}
		making = true;
		try {
			PathfinderMob mob = Solmeri.make(level, at, player.getYRot() + 180.0F, standing);
			if (mob != null) {
				mob.addTag(CALLED_TAG);
				Brawl.flyTo(mob, player);
			}
			return mob;
		} finally {
			making = false;
		}
	}

	private static @Nullable Vec3 arrival(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		boolean sky = level.canSeeSky(player.blockPosition().above());
		for (int tries = 0; tries < 24; tries++) {
			double turn = random.nextDouble() * Math.PI * 2.0, off = sky ? SKY_OFF : 3.0 + random.nextDouble() * 5.0;
			Vec3 at = player.position().add(Math.cos(turn) * off, sky ? SKY_UP : 0.0, Math.sin(turn) * off);
			if (sky) {
				at = new Vec3(at.x, Math.min(at.y, level.getMaxY() - 4.0), at.z);
			}
			BlockPos block = BlockPos.containing(at);
			if (level.isLoaded(block) && level.getBlockState(block).getCollisionShape(level, block).isEmpty()
				&& level.getBlockState(block.above()).getCollisionShape(level, block.above()).isEmpty()) {
				return at;
			}
		}
		return null;
	}

	// ---- every tick -------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 == 0) {
			bars();
		}
		if (!GOING.isEmpty() || !KNEELING.isEmpty()) {
			resting();
		}
		if (bout != null) {
			bout(server);
		}
		if (server.getTickCount() % 20 == 0) {
			reigning(server);
		}
	}

	private static void resting() {
		for (Iterator<Map.Entry<PathfinderMob, Long>> it = GOING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<PathfinderMob, Long> e = it.next();
			if (e.getKey().isRemoved() || e.getKey().level().getGameTime() >= e.getValue()) {
				it.remove();
				e.getKey().discard();
			}
		}
		List<PathfinderMob> up = new ArrayList<>();
		for (Map.Entry<PathfinderMob, Long> e : KNEELING.entrySet()) {
			if (e.getKey().level().getGameTime() >= e.getValue()) {
				up.add(e.getKey());
			}
		}
		for (PathfinderMob mob : up) {
			KNEELING.remove(mob);
			mob.setShiftKeyDown(false);
			if (mob.entityTags().contains(CALLED_TAG) && !CALLED.contains(mob)) {
				// (a beaten challenger goes home)
				go(mob, mob.level().getGameTime());
			}
		}
	}

	private static void bout(MinecraftServer server) {
		Bout b = bout;
		ServerPlayer player = server.getPlayerList().getPlayer(b.player());
		if (b.ruler().isRemoved() || !b.ruler().isAlive()) {
			bout = null;
		} else if (player == null || player.level() != b.ruler().level() || player.distanceTo(b.ruler()) > LEAVES) {
			lost(player, "throne.ran");
		} else {
			long left = b.begins() - player.level().getGameTime();
			if (left > 0L && left % 20L == 0L) {
				player.sendOverlayMessage(Component.literal(Long.toString(left / 20L)));
			}
		}
	}

	/** Every second: the challengers' time, and the warriors who ought to be with the holder. */
	private static void reigning(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			SolmereArms.throne(player);
		}
		Reign r = reign(server);
		ServerPlayer holder = r.holder().map(server.getPlayerList()::getPlayer).orElse(null);
		if (holder == null || !holder.isAlive() || holder.isSpectator()) {
			if (challenger != null) {
				challenger.mob.discard();
				challenger = null;
			}
			CALLED.forEach(Entity::discard);
			CALLED.clear();
			return;
		}
		long now = holder.level().getGameTime();
		if (r.called()) {
			followers(server, r, holder, now);
		}
		Challenger c = challenger;
		if (c != null) {
			boolean stuck = c.stage != Stage.FIGHT && now - c.since > STUCK;
			if (c.mob.isRemoved() || c.mob.level() != holder.level() || c.mob.distanceTo(holder) > LOST || stuck) {
				// (wherever the holder goes, they come after)
				float health = c.mob.getHealth();
				PathfinderMob again = come(holder, Solmeri.RULER);
				if (again != null) {
					Solmeri.seenBefore(again, r.name(), r.look());
					again.setHealth(health);
					PathfinderMob was = c.mob;
					c.mob = again;
					c.since = now;
					was.discard();
				}
			}
			return;
		}
		if (r.due() < 0) {
			if (r.quiet() > 0) {
				set(server, r.times(r.quiet() - 20, -1));
				return;
			}
			PathfinderMob mob = come(holder, Solmeri.RULER);
			if (mob != null) {
				set(server, r.challenger(Solmeri.look(mob), mob.getName().getString()));
				challenger = new Challenger(mob, Stage.TO_SAY, now);
			}
		} else if (r.due() > 0) {
			set(server, r.times(0, Math.max(0, r.due() - 20)));
		} else {
			PathfinderMob mob = come(holder, Solmeri.RULER);
			if (mob != null) {
				Solmeri.seenBefore(mob, r.name(), r.look());
				challenger = new Challenger(mob, Stage.TO_FIGHT, now);
			}
		}
	}

	private static void followers(MinecraftServer server, Reign r, ServerPlayer holder, long now) {
		List<Long> fallen = new ArrayList<>(r.fallen());
		if (fallen.removeIf(t -> t <= now)) {
			set(server, r.fallen(fallen));
		}
		for (int i = CALLED.size() - 1; i >= 0; i--) {
			PathfinderMob mob = CALLED.get(i);
			if (mob.isRemoved() || mob.level() != holder.level() || mob.distanceTo(holder) > LOST) {
				float health = mob.getHealth();
				CALLED.remove(i);
				mob.discard();
				PathfinderMob again = come(holder, Solmeri.WARRIOR);
				if (again != null) {
					again.setHealth(Math.max(1.0F, health));
					CALLED.add(again);
				}
			}
		}
		if (CALLED.size() < WARRIORS - fallen.size()) {
			PathfinderMob mob = come(holder, Solmeri.WARRIOR);
			if (mob != null) {
				CALLED.add(mob);
			}
		}
	}

	/** The bar over a ruler, or a challenger, who is fighting. */
	private static void bars() {
		for (PathfinderMob mob : Solmeri.loaded()) {
			if (Solmeri.standing(mob) == Solmeri.RULER && mob.getTarget() != null && mob.isAlive() && !BARS.containsKey(mob)) {
				BARS.put(mob, new ServerBossEvent(mob.getUUID(), mob.getDisplayName(), BossEvent.BossBarColor.WHITE, BossEvent.BossBarOverlay.NOTCHED_10));
			}
		}
		for (Iterator<Map.Entry<PathfinderMob, ServerBossEvent>> it = BARS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<PathfinderMob, ServerBossEvent> e = it.next();
			PathfinderMob mob = e.getKey();
			ServerBossEvent bar = e.getValue();
			if (mob.isRemoved() || !mob.isAlive() || mob.getTarget() == null || !(mob.level() instanceof ServerLevel level)) {
				bar.removeAllPlayers();
				it.remove();
				continue;
			}
			bar.setProgress(mob.getHealth() / mob.getMaxHealth());
			for (ServerPlayer player : level.players()) {
				boolean near = player.distanceTo(mob) <= BOSS_SEEN;
				if (near != bar.getPlayers().contains(player)) {
					if (near) {
						bar.addPlayer(player);
					} else {
						bar.removePlayer(player);
					}
				}
			}
		}
	}

	/** (For the tests.) The one who has come for the throne, and those the horn called. */
	static @Nullable PathfinderMob challenger() {
		return challenger == null ? null : challenger.mob;
	}

	static List<PathfinderMob> called() {
		return List.copyOf(CALLED);
	}
}
