package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Skills;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * A player's {@link Gravitas} (Andy's picks, 2026-12-24): it wakes at the hands when they beat the Solmeri's ruler, and stays
 * when the throne is lost.
 * <ul>
 * <li><b>It grows</b> by fights won alone against those who can stand up to you ({@link #worth}): about 150 fair ones from the
 * hands to the shoulder ({@link #STEPS}), fewer against the strong. With help a win counts for little.</li>
 * <li><b>It slips</b> a step for a day when you go down or run from a fight, and a step at a time once you have been away from
 * heavy ground for long ({@link #AWAY}); never below the hands, and heavy ground puts that right.</li>
 * <li><b>Flight</b>: jump double-tapped in the air, held in a fall, or tapped once on the way up in a launch ({@link SolmeriFlight}). Short at first, then you must land; free once the plates cover the forearm.</li>
 * <li><b>The body</b>: on ordinary ground you jump two blocks and fall from twice as high unhurt; whoever you land on takes the
 * fall for you; you mend once a fight is over; fighting makes you hungry.</li>
 * <li><b>All of It</b> (the heritage wheel): ten seconds of the whole of it, when nothing throws you back; then a minute of none.
 * Once a player's last move wakes in Powers ({@code mortal.gravitas.WholeGold}) it is their ultimate, on C: fifteen seconds, over the
 * whole body ({@link #whole}).</li>
 * </ul>
 */
public final class GravitasPlayers {
	// ---- tuning ----
	/** The points each step of the arm takes, a fair fight being {@link #FAIR}. */
	static final int FAIR = 100;
	static final int[] STEPS = {0, 1000, 3500, 8000, 15000};
	/** A win counts this much (fair fights) from this many times your own toughness on; less than the first is no fight. */
	static final double[] TOUGHER = {0.75, 2.0, 4.0, 8.0};
	static final int[] COUNTS = {1, 2, 3, 5};
	/** The Solmeri count as this many at least: ordinary, warrior, ruler. */
	static final int[] SOLMERI = {3, 5, 10};
	/** Measuring arms with one of the Solmeri, once a day; as far as the blood that stayed ever gets. */
	static final int MEASURE = 20, FOREARM = 2;
	/** Others did more than this share of the harm: it counts for this much. */
	static final float HELPED = 0.10F, HELPED_COUNTS = 0.2F;
	/** Ticks a setback lasts. Away from heavy ground this long, a step goes, and another every so long after. */
	static final long SETBACK = 24000L, AWAY = 20L * 24000L, AWAY_STEP = 10L * 24000L;
	/** Someone who hurt you this lately (ticks) and is still after you, this far behind (blocks): you ran. */
	static final int RAN_WITHIN = 300;
	static final double RAN = 24.0;
	/** Ground this many times as heavy as home's is heavy ground. */
	static final double HEAVY = 1.4;
	/** How long a flight lasts by step (ticks; free from {@link #FREE} on), and its speeds (blocks a tick). */
	static final int[] FLIGHT = {160, 240};
	public static final int FREE = 2;
	public static final float[] SPEED = {0.40F, 0.45F, 0.50F, 0.58F, 0.66F};
	public static final float SPRINT = 1.4F, CLIMB = 0.35F;
	static final int LANDED = 3, CUSHION = 40, FADE = 80;
	/** On ordinary ground: this much more jump (two blocks high), this much further to fall unhurt. */
	static final double JUMP = 0.14, FALL = 3.0;
	/** A heart every so many ticks, from this long after the last blow. */
	static final int MENDS_EVERY = 40, MENDS_AFTER = 200;
	static final float MENDS = 2.0F, HUNGRY = 1.5F;
	/** How near under you someone has to be to take your fall. */
	static final double UNDER = 0.8;
	/** All of It: how long, and how long until it can be again (the plates are gone in between), ticks. */
	static final int ALL = 200, SPENT = 1200;

	/** On a player: points grown, ticks away from heavy ground, and the game time a setback is over. */
	record Growth(int points, long away, long setback) {
		static final Codec<Growth> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("points").forGetter(Growth::points),
			Codec.LONG.fieldOf("away").forGetter(Growth::away),
			Codec.LONG.fieldOf("setback").forGetter(Growth::setback)).apply(i, Growth::new));
		static final Growth NONE = new Growth(0, 0L, 0L);
	}

	static final AttachmentType<Growth> GROWTH = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_growth"),
		builder -> builder.persistent(Growth.CODEC).copyOnDeath());
	/** On whoever the Reef's star is in ({@link #lend}): the gold they had before it (shape, reach and growth), or nothing. Saved, kept through death. */
	static final AttachmentType<java.util.List<Long>> LENT = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_lent"),
		builder -> builder.persistent(Codec.LONG.listOf()).copyOnDeath());

	/**
	 * On one born to the blood: they have stood on Solmere. Until then the gold stops at the forearm and being away costs them
	 * nothing, since they have never known heavy ground (Andy, 2026-12-24: "they obviously still dont reach full potential until
	 * they reach their homeland").
	 */
	static final AttachmentType<Boolean> HOME_FOUND = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_home_found"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	/** On a player: the last day measuring arms was worth anything. */
	static final AttachmentType<Long> MEASURED = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_measured"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** Client to server: jump was double-tapped (fly, or stop). */
	public record Fly() implements CustomPacketPayload {
		public static final Type<Fly> TYPE = new Type<>(JaymosKingdoms.id("gravitas_fly"));
		public static final StreamCodec<ByteBuf, Fly> CODEC = StreamCodec.unit(new Fly());

		@Override
		public Type<Fly> type() {
			return TYPE;
		}
	}

	/** What goes on with a player now; gone when they leave. */
	private static final class Live {
		/** The last blow given or taken, the end of the cushion under a landing, All of It's end and when it may be again (game time). */
		long blow = Long.MIN_VALUE / 2, cushion, all, ready;
		boolean flying, tired, down;
		int flown, grounded;
		@Nullable LivingEntity striker;
		long struck;
	}

	private static final Map<UUID, Live> LIVE = new HashMap<>();
	/** Who did how much harm to whom, for those a holder may be fighting. */
	private static final Map<LivingEntity, Map<UUID, Float>> HARM = new WeakHashMap<>();

	private GravitasPlayers() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Fly.TYPE, Fly.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Fly.TYPE, (payload, context) -> toggle(context.player()));
		ServerTickEvents.END_SERVER_TICK.register(GravitasPlayers::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(GravitasPlayers::allowDamage);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> harmed(victim, source, taken));
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && player != victim && Gravitas.of(player) != null && fought(victim, player)) {
				HeritagePaths.beaten(player, victim);
				grow(player, victim, helped(victim, player));
			}
			HARM.remove(victim);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> LIVE.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LIVE.clear();
			HARM.clear();
		});
	}

	private static Live live(ServerPlayer player) {
		return LIVE.computeIfAbsent(player.getUUID(), id -> new Live());
	}

	// ---- waking and growing ------------------------------------------------------------------------------------------------

	/** Called by Powers (reflection), every second while {@code player} holds the throne: the plates are theirs from then on. */
	public static void wake(ServerPlayer player) {
		// (the blood is for their next life, and their children)
		Heritage.unlockForLater(player, Heritage.Kind.SOLMERI);
		born(player, 0);
	}

	/** {@code player} has the plates, up to {@code reach} (a Solmeri from birth); as they are if they have them already. */
	static void born(ServerPlayer player, int reach) {
		// (the scourge took it for good: it never comes back in this life)
		if (Gravitas.of(player) != null || Scourge.burnt(player)) {
			return;
		}
		player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(player.getRandom().nextInt(Gravitas.Shape.values().length), reach));
		player.setAttached(GROWTH, new Growth(STEPS[reach], 0L, 0L));
		risen(player);
	}

	/** {@code player} is island-born: a step further up than the hands, if they have grown none yet. */
	static void islandBorn(ServerPlayer player) {
		Gravitas.Data data = Gravitas.of(player);
		if (data != null && data.reach() == 0 && player.getAttachedOrElse(GROWTH, Growth.NONE).points() == 0) {
			player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(data.shape(), 1));
			player.setAttached(GROWTH, new Growth(STEPS[1], 0L, 0L));
		}
	}

	/** Whether {@code player} is of the blood that stayed: never past the forearm, and none the worse for light ground. */
	static boolean stayed(Player player) {
		return HeritageVariants.of(player) == HeritageVariants.Variant.STAYEDBLOOD
			|| Heritage.goldenBlood(player) && HeritageVariants.Variant.STAYEDBLOOD.key().equals(player.getAttached(Heritage.GOLDEN_BEFORE));
	}

	/**
	 * {@code player} lives on as a child of theirs ({@link Lineage}): the plates stay with the elder, and the child's own ({@code own}) are
	 * theirs; so is whether the child was born a lodestone ({@code ownLode}).
	 */
	static void handOver(ServerPlayer player, LivingEntity elder, Gravitas.@Nullable Data own, @Nullable Boolean ownLode) {
		Gravitas.Data had = Gravitas.of(player);
		if (had != null) {
			elder.setAttached(Gravitas.GRAVITAS, had);
		} else {
			elder.removeAttached(Gravitas.GRAVITAS);
		}
		Boolean hadLode = player.getAttached(Gravitas.LODESTONE);
		if (hadLode != null) {
			elder.setAttached(Gravitas.LODESTONE, hadLode);
		} else {
			elder.removeAttached(Gravitas.LODESTONE);
		}
		if (ownLode != null) {
			player.setAttached(Gravitas.LODESTONE, ownLode);
		} else {
			player.removeAttached(Gravitas.LODESTONE);
		}
		LIVE.remove(player.getUUID());
		player.removeAttached(Gravitas.STATE);
		Scourge.newLife(player);
		player.removeAttached(Gravitas.BROKEN);
		player.removeAttached(GROWTH);
		player.removeAttached(HOME_FOUND);
		player.removeAttached(Heritage.GOLDEN_BEFORE);
		player.removeAttached(SolmeriFlight.WINGS);
		player.removeAttached(Gravitas.GRAVITAS);
		for (var gone : java.util.List.of(Attributes.JUMP_STRENGTH, Attributes.SAFE_FALL_DISTANCE, Attributes.KNOCKBACK_RESISTANCE)) {
			Skills.modifier(player, gone, gone == Attributes.JUMP_STRENGTH ? "gravitas_jump" : gone == Attributes.SAFE_FALL_DISTANCE ? "gravitas_fall" : "gravitas_firm", 0.0,
				AttributeModifier.Operation.ADD_VALUE);
		}
		if (own != null) {
			player.setAttached(Gravitas.GRAVITAS, own);
			player.setAttached(GROWTH, new Growth(STEPS[Mth.clamp(own.reach(), 0, Gravitas.SHOULDER)], 0L, 0L));
		}
	}

	/** {@code player} died with the scourge in them ({@link Scourge}): the gold, its growth and what it does to the body are gone. */
	static void strip(ServerPlayer player) {
		LIVE.remove(player.getUUID());
		player.removeAttached(Gravitas.STATE);
		player.removeAttached(Gravitas.BROKEN);
		player.removeAttached(GROWTH);
		player.removeAttached(Gravitas.GRAVITAS);
		Skills.modifier(player, Attributes.JUMP_STRENGTH, "gravitas_jump", 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.SAFE_FALL_DISTANCE, "gravitas_fall", 0.0, AttributeModifier.Operation.ADD_VALUE);
		Skills.modifier(player, Attributes.KNOCKBACK_RESISTANCE, "gravitas_firm", 0.0, AttributeModifier.Operation.ADD_VALUE);
	}

	/**
	 * (Andy's picks, 2026-12-30) The Reef's star is in {@code player}, who isn't of the blood (Powers' {@code StarHost}, by reflection): the
	 * gold to the shoulder till it leaves them. Whatever they had of it before (a throne winner's) is kept in {@link #LENT}.
	 */
	public static void lend(ServerPlayer player) {
		if (player.hasAttached(LENT)) {
			return;
		}
		Gravitas.Data had = Gravitas.of(player);
		Growth grown = player.getAttachedOrElse(GROWTH, Growth.NONE);
		player.setAttached(LENT, had == null ? java.util.List.of() : java.util.List.of((long)had.shape(), (long)had.reach(), (long)grown.points(), grown.away(), grown.setback()));
		player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(had == null ? player.getRandom().nextInt(Gravitas.Shape.values().length) : had.shape(), Gravitas.SHOULDER));
		player.setAttached(GROWTH, new Growth(STEPS[Gravitas.SHOULDER], 0L, 0L));
		risen(player);
	}

	/** The star has left {@code player}: a flight comes down, and the gold is what it was. Called by Powers (reflection). */
	public static void takeBack(ServerPlayer player) {
		java.util.List<Long> before = player.removeAttached(LENT);
		if (before == null) {
			return;
		}
		failed(player);
		strip(player);
		if (before.size() >= 5) {
			player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(before.get(0).intValue(), before.get(1).intValue()));
			player.setAttached(GROWTH, new Growth(before.get(2).intValue(), before.get(3), before.get(4)));
		}
	}

	/** The scourge's pulse made {@code player}'s gold fail: a flight comes down. */
	static void failed(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		if (live != null && live.flying) {
			land(player, live, true);
		}
	}

	/** Called by Powers (reflection): {@code player} beat {@code foe} in a fight the two of them agreed on, who lives. */
	public static void won(ServerPlayer player, LivingEntity foe) {
		if (Gravitas.of(player) != null) {
			// (one who wants the throne learns more from it)
			climb(player, Math.round(worth(foe, player) * FAIR * (1.0F + HeritagePaths.THRONE_LEARNS * HeritagePaths.step(player, HeritagePaths.Path.SM_THRONE))));
			HeritagePaths.deed(player, HeritagePaths.Path.SM_THRONE, HeritagePaths.THRONE_DUEL);
			Gravitas.glint(player);
		}
	}

	/** Called by Powers (reflection): {@code player} measured arms with one of the Solmeri. It is worth a little, once a day. */
	public static void measured(ServerPlayer player) {
		long today = Gravitas.day(player);
		if (Gravitas.of(player) != null && player.getAttachedOrElse(MEASURED, -1L) != today) {
			player.setAttached(MEASURED, today);
			climb(player, MEASURE);
			HeritagePaths.deed(player, HeritagePaths.Path.SM_THRONE, 1);
		}
	}

	/** Whether {@code foe} was fighting {@code player}, and not just cut down. */
	private static boolean fought(LivingEntity foe, ServerPlayer player) {
		return foe instanceof Mob mob && mob.getTarget() == player || foe.getLastHurtMob() == player;
	}

	private static double tough(LivingEntity e) {
		return e.getMaxHealth() * (1.0 + e.getArmorValue() / 20.0);
	}

	/** How many fair fights beating {@code foe} counts for. */
	static int worth(LivingEntity foe, LivingEntity player) {
		double times = tough(foe) / tough(player);
		int counts = 0;
		for (int i = 0; i < TOUGHER.length; i++) {
			if (times >= TOUGHER[i]) {
				counts = COUNTS[i];
			}
		}
		if (foe.entityTags().contains(ZFighterFolk.SOLMERI_TAG)) {
			int standing = ZFighterFolk.solmeriStanding(foe);
			counts = Math.max(counts, standing < SOLMERI.length ? SOLMERI[standing] : 0);
		}
		return counts;
	}

	private static void grow(ServerPlayer player, LivingEntity foe, boolean helped) {
		climb(player, Math.round(worth(foe, player) * FAIR * (helped ? HELPED_COUNTS : 1.0F)));
	}

	/** {@code more} points toward the next step of {@code player}'s arm. */
	private static void climb(ServerPlayer player, int more) {
		Gravitas.Data data = Gravitas.of(player);
		if (data == null || more <= 0) {
			return;
		}
		Growth g = player.getAttachedOrElse(GROWTH, Growth.NONE);
		int points = Math.min(STEPS[STEPS.length - 1], g.points() + more);
		player.setAttached(GROWTH, new Growth(points, g.away(), g.setback()));
		settle(player, data, points);
	}

	/** The gold as far up as {@code points} take it, as far as {@code player} may go now. */
	private static void settle(ServerPlayer player, Gravitas.Data data, int points) {
		int most = stayed(player) || unhomed(player) ? FOREARM : Gravitas.SHOULDER;
		int reach = 0;
		while (reach < most && points >= STEPS[reach + 1]) {
			reach++;
		}
		if (reach > data.reach()) {
			player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(data.shape(), reach));
			risen(player);
		}
	}

	/**
	 * (From {@link TestUnlocks}) {@code player}'s gold as far up as it may ever go for them, any setback over, quietly, and their wings
	 * grown ({@link SolmeriFlight#unlockAll}). One the scourge burnt out has no gold and gets none. {@link #HOME_FOUND} is left as it
	 * is: a Solmeri who has never stood on Solmere still has their homecoming to come.
	 */
	static void unlockAll(ServerPlayer player) {
		Gravitas.Data data = Gravitas.of(player);
		if (data == null) {
			return;
		}
		int most = Math.max(data.reach(), stayed(player) ? FOREARM : Gravitas.SHOULDER);
		player.setAttached(Gravitas.GRAVITAS, new Gravitas.Data(data.shape(), most));
		player.setAttached(GROWTH, new Growth(Math.max(player.getAttachedOrElse(GROWTH, Growth.NONE).points(), STEPS[most]), 0L, 0L));
		Gravitas.back(player, 0);
		SolmeriFlight.unlockAll(player);
	}

	/** Whether {@code player} was born to the blood and has never stood on Solmere: held at the forearm till then. */
	static boolean unhomed(Player player) {
		return Heritage.goldenBlood(player) && !player.getAttachedOrElse(HOME_FOUND, false);
	}

	/** {@code player}, of the blood, stands on Solmere for the first time: the rest of the arm is open to them from now on. */
	private static void homecoming(ServerPlayer player) {
		player.setAttached(HOME_FOUND, true);
		Gravitas.Data data = Gravitas.of(player);
		if (data != null) {
			settle(player, data, player.getAttachedOrElse(GROWTH, Growth.NONE).points());
		}
		player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.jaymoskingdoms.gravitas.homecoming")
			.withStyle(net.minecraft.ChatFormatting.GOLD));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.4F);
	}

	/** The plates have climbed: seen and heard, not said. */
	private static void risen(ServerPlayer player) {
		Gravitas.glint(player);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.5F);
	}

	private static void harmed(LivingEntity victim, DamageSource source, float taken) {
		if (LIVE.isEmpty()) {
			return;
		}
		LivingEntity by = source.getEntity() instanceof LivingEntity e && e != victim ? e : null;
		if (by != null && !(victim instanceof Player && Gravitas.of(victim) == null)) {
			UUID who = by instanceof TamableAnimal pet && pet.getOwner() != null ? pet.getOwner().getUUID() : by.getUUID();
			HARM.computeIfAbsent(victim, k -> new HashMap<>()).merge(who, taken, Float::sum);
		}
		if (by instanceof ServerPlayer player && Gravitas.of(player) != null) {
			live(player).blow = player.level().getGameTime();
		}
		if (victim instanceof ServerPlayer player && Gravitas.of(player) != null) {
			Live live = live(player);
			live.blow = player.level().getGameTime();
			if (by != null) {
				live.striker = by;
				live.struck = live.blow;
			}
		}
	}

	private static boolean helped(LivingEntity victim, ServerPlayer player) {
		float all = 0.0F, own = 0.0F;
		for (Map.Entry<UUID, Float> e : HARM.getOrDefault(victim, Map.of()).entrySet()) {
			all += e.getValue();
			own += e.getKey().equals(player.getUUID()) ? e.getValue() : 0.0F;
		}
		return all > 0.0F && (all - own) / all > HELPED;
	}

	// ---- slipping ----------------------------------------------------------------------------------------------------------

	/** A step back for a day. Called by Powers too (reflection). */
	public static void setBack(ServerPlayer player) {
		Growth g = player.getAttachedOrElse(GROWTH, Growth.NONE);
		player.setAttached(GROWTH, new Growth(g.points(), g.away(), player.level().getGameTime() + SETBACK));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.CHAIN_BREAK, SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	/** How many steps {@code g} is set back at {@code now}. */
	static int back(Growth g, long now) {
		return (now < g.setback() ? 1 : 0) + (g.away() < AWAY ? 0 : 1 + (int)((g.away() - AWAY) / AWAY_STEP));
	}

	static boolean onHeavyGround(LivingEntity e) {
		AttributeInstance gravity = e.getAttribute(Attributes.GRAVITY);
		return gravity != null && gravity.getBaseValue() > 0.0 && gravity.getValue() / gravity.getBaseValue() >= HEAVY;
	}

	// ---- every tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (Gravitas.of(player) == null) {
				continue;
			}
			Live live = live(player);
			long now = player.level().getGameTime();
			if (live.flying) {
				fly(player, live);
			} else if (live.tired && (player.onGround() || player.isInWater())) {
				// (come down on the water, they've come down: out at sea there's no ground to touch)
				live.tired = false;
			}
			if (live.all != 0L && now >= live.all) {
				// spent: bare arms till it may be again
				live.all = 0L;
				Gravitas.set(player, Gravitas.WHOLE | Gravitas.GOLDEN, false);
				Gravitas.set(player, Gravitas.GONE, true);
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 0.4F, 0.7F);
				Skills.modifier(player, Attributes.KNOCKBACK_RESISTANCE, "gravitas_firm", 0.0, AttributeModifier.Operation.ADD_VALUE);
			}
			if ((player.tickCount + player.getId()) % 20 == 0) {
				second(player, live, now);
			}
			if (now - live.blow >= MENDS_AFTER && player.tickCount % MENDS_EVERY == 0 && player.getHealth() < player.getMaxHealth() && player.isAlive()
				&& !Downed.isDowned(player)) {
				player.heal(MENDS);
			}
		}
	}

	private static void second(ServerPlayer player, Live live, long now) {
		if (live.all == 0L && now >= live.ready) {
			Gravitas.set(player, Gravitas.GONE, false);
		}
		boolean down = Downed.isDowned(player) || !player.isAlive();
		if (down && !live.down) {
			setBack(player);
			live.striker = null;
		}
		live.down = down;
		LivingEntity striker = live.striker;
		if (striker != null) {
			if (now - live.struck > RAN_WITHIN || !striker.isAlive() || striker.isRemoved() || striker.level() != player.level()) {
				live.striker = null;
			} else if (striker instanceof Mob mob && mob.getTarget() == player && striker.distanceTo(player) > RAN) {
				live.striker = null;
				setBack(player);
			}
		}
		if (unhomed(player) && player.level().dimension().equals(GoldenHand.SOLMERE)) {
			homecoming(player);
		}
		boolean heavy = onHeavyGround(player);
		Growth g = player.getAttachedOrElse(GROWTH, Growth.NONE);
		long away = heavy || stayed(player) || unhomed(player) ? 0L : g.away() + 20L;
		if (away != g.away()) {
			g = new Growth(g.points(), away, g.setback());
			player.setAttached(GROWTH, g);
		}
		Gravitas.back(player, Math.min(Gravitas.SHOULDER, back(g, now)));
		Gravitas.mend(player);
		if ((player.getAttachedOrElse(Gravitas.STATE, 0) & Gravitas.UP) != 0 && Gravitas.left(player) >= 0) {
			SolmeriKin.seen(player);
		}
		light(player, Attributes.JUMP_STRENGTH, "gravitas_jump", heavy ? 0.0 : JUMP);
		light(player, Attributes.SAFE_FALL_DISTANCE, "gravitas_fall", heavy ? 0.0 : FALL);
	}

	/** (Set only when it changes, so nothing is sent each second.) */
	private static void light(ServerPlayer player, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, String id, double amount) {
		AttributeInstance instance = player.getAttribute(attribute);
		AttributeModifier had = instance == null ? null : instance.getModifier(JaymosKingdoms.id(id));
		if ((had == null ? 0.0 : had.amount()) != amount) {
			Skills.modifier(player, attribute, id, amount, AttributeModifier.Operation.ADD_VALUE);
		}
	}

	/** What fighting does to {@code player}'s hunger (1 out of a fight). */
	public static float exhaustion(ServerPlayer player) {
		if (Gravitas.of(player) == null) {
			return 1.0F;
		}
		Live live = LIVE.get(player.getUUID());
		return live != null && player.level().getGameTime() - live.blow < Gravitas.OVER ? HUNGRY : 1.0F;
	}

	// ---- flight ------------------------------------------------------------------------------------------------------------

	/** Whether {@code e} is flying by it (either side). */
	public static boolean flying(LivingEntity e) {
		return (e.getAttachedOrElse(Gravitas.STATE, 0) & Gravitas.FLIES) != 0;
	}

	static void toggle(ServerPlayer player) {
		if (Gravitas.of(player) == null || !player.isAlive() || player.isSpectator()) {
			return;
		}
		Live live = live(player);
		if (live.flying) {
			land(player, live, false);
			return;
		}
		if (Scourge.failing(player) || live.tired || player.onGround() || player.isPassenger() || player.isFallFlying() || player.getAbilities().mayfly || Downed.isDowned(player)) {
			return;
		}
		WaterTakeOff.begin(player);
		live.flying = true;
		live.flown = 0;
		live.grounded = 0;
		Gravitas.set(player, Gravitas.FLIES, true);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 0.7F, 0.6F);
	}

	/** Whether {@code player} stands where, and as, one who flies by it could take off from the ground (either side). */
	public static boolean mayTakeOff(Player player) {
		return Gravitas.of(player) != null && player.isAlive() && !player.isSpectator() && !Scourge.failing(player) && player.onGround() && !player.isPassenger()
			&& !player.isFallFlying() && !player.getAbilities().mayfly && !Downed.isDowned(player);
	}

	/** Whether {@code player} is in a talk or a scene: a short flight doesn't run out in the middle of one. */
	private static boolean talking(ServerPlayer player) {
		return Conversations.busy(player) || StoryScenes.playing(player) || Menus.asking(player);
	}

	private static void fly(ServerPlayer player, Live live) {
		player.resetFallDistance();
		int step = Gravitas.steady(player);
		float limit = SolmeriFlight.limit(player, step);
		if (player.level().getGameTime() % 20L == 0L) {
			SolmeriFlight.learn(player);
		}
		if (!player.isAlive() || Downed.isDowned(player) || player.isSpectator() || player.isPassenger() || WaterTakeOff.ends(player) || player.isInLava()) {
			land(player, live, false);
		} else if (limit > 0.0F && !talking(player) && ++live.flown >= limit) {
			land(player, live, true);
		} else if (!player.onGround()) {
			live.grounded = 0;
		} else if (++live.grounded >= LANDED) {
			land(player, live, false);
		}
	}

	/** {@code player} is down on their feet at once ({@link SolmeriFlight#slam}), and the fall doesn't hurt them. */
	static void down(ServerPlayer player) {
		Live live = live(player);
		if (live.flying) {
			land(player, live, false);
			live.tired = false;
		}
	}

	/** Out of the air: stopped, or {@code tired} (they must touch the ground, or the water, before the next). */
	private static void land(ServerPlayer player, Live live, boolean tired) {
		live.flying = false;
		live.tired = SolmeriFlight.limit(player, Gravitas.steady(player)) > 0.0F && !player.onGround();
		live.cushion = player.level().getGameTime() + CUSHION;
		Gravitas.set(player, Gravitas.FLIES, false);
		if (!player.onGround() && tired) {
			player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, FADE, 0, false, false, true), player);
		}
	}

	// ---- falls -------------------------------------------------------------------------------------------------------------

	private static boolean allowDamage(LivingEntity victim, DamageSource source, float amount) {
		if (!source.is(DamageTypeTags.IS_FALL) || !(victim instanceof ServerPlayer player) || Gravitas.of(player) == null) {
			return true;
		}
		if (player.level().getGameTime() < live(player).cushion) {
			return false;
		}
		// whoever is under you takes it instead
		ServerLevel level = player.level();
		List<LivingEntity> under = level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(UNDER, UNDER, UNDER), e -> e != player && e.isAlive()
			&& !e.isSpectator() && !(e instanceof TamableAnimal pet && pet.getOwner() == player));
		for (LivingEntity e : under) {
			e.hurtServer(level, level.damageSources().playerAttack(player), amount);
		}
		if (under.isEmpty()) {
			return true;
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.MACE_SMASH_GROUND, SoundSource.PLAYERS, 0.9F, 0.9F);
		return false;
	}

	// ---- All of It ---------------------------------------------------------------------------------------------------------

	/** Ticks till {@code player} can call on All of It again. Called by Powers too (reflection). */
	public static int wait(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		return live == null ? 0 : (int)Math.max(0L, live.ready - player.level().getGameTime());
	}

	/** From the heritage wheel: ten seconds of it, or the whole of it once that has woken in them. */
	static void all(ServerPlayer player) {
		if (!PowersCompat.sprintMove("com.jaymospowers.mortal.gravitas.WholeGold", "wheel", player)) {
			begin(player, ALL, false);
		}
	}

	/** Called by Powers (reflection): the gold covers {@code player}'s whole body for {@code ticks}. False if it can't now. */
	public static boolean whole(ServerPlayer player, int ticks) {
		return begin(player, ticks, true);
	}

	/** How many ticks of the whole gold {@code player} has left (0: none on). Called by Powers (reflection). */
	public static int wholeLeft(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		return live == null || live.all == 0L || !Gravitas.golden(player) ? 0 : (int)Math.max(0L, live.all - player.level().getGameTime());
	}

	/** Called by Powers (reflection): {@code player} has put what was left of it into one blow, and it's over. */
	public static void wholeSpent(ServerPlayer player) {
		Live live = LIVE.get(player.getUUID());
		if (live != null && live.all != 0L) {
			live.all = player.level().getGameTime();
			live.ready = live.all + SPENT;
		}
	}

	private static boolean begin(ServerPlayer player, int ticks, boolean golden) {
		if (Gravitas.of(player) == null || !player.isAlive() || Downed.isDowned(player) || wait(player) > 0 || Scourge.failing(player)) {
			return false;
		}
		Live live = live(player);
		long now = player.level().getGameTime();
		live.all = now + ticks;
		live.ready = now + ticks + SPENT;
		Gravitas.set(player, Gravitas.WHOLE | (golden ? Gravitas.GOLDEN : 0), true);
		Gravitas.show(player, ticks);
		Skills.modifier(player, Attributes.KNOCKBACK_RESISTANCE, "gravitas_firm", 1.0, AttributeModifier.Operation.ADD_VALUE);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.2F, 0.5F);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.6F, 1.2F);
		return true;
	}
}
