package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

/**
 * Gravitas, the power of Powers' Solmeri (Andy, 2026-12-24: "they should all have a similar valor", "similar to the gold
 * warrior plate", "it's part of why they are so strong"). Their own and no {@link Valor}: it needs no pool, no ki and no
 * teacher, and a Z Fighter may have it. In a fight gold plates grow up the arms from the hands ({@code ValorLook} draws them).
 * <ul>
 * <li><b>Reach</b>, how far up they go: the hands, half the forearm, the forearm, the whole arm, over the shoulder. It differs
 * from person to person ({@link #roll}), some ordinary ones outdoing a warrior, and it is what they are proud of. It makes them
 * as strong as Valor's rank of the same reach ({@link Valor#REINFORCE}, {@link Valor#ARMAMENT}).</li>
 * <li><b>Shape</b>, theirs for life: bands block better, scales turn some blows aside, long plates hit harder.</li>
 * <li><b>Cracking</b>: a blow hard enough ({@link #CRACK}) knocks the topmost plates off, and that much of the arm is bare,
 * and that much weaker, until the next day ({@link #mend}).</li>
 * <li><b>The glowing lines</b> are on whoever rules, and nobody else.</li>
 * </ul>
 */
public final class Gravitas {
	/** The plates' shapes; the order is saved. */
	public enum Shape {
		BANDS, SCALES, LONG;

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	// ---- tuning ----
	/** The steps of the arm: the shoulder is the last of them. */
	public static final int SHOULDER = 4;
	/** Out of a hundred, how many reach each step: ordinary ones, warriors, children. The ruler has it all. */
	static final int[][] SPREAD = {{15, 25, 40, 15, 5}, {0, 0, 40, 35, 25}, {60, 30, 10, 0, 0}};
	/** A blow this much of their full health (as it lands) cracks a step's plates off. */
	static final float CRACK = 0.05F;
	/** The same for a player, whose health is a tenth of theirs. */
	static final float CRACK_PLAYER = 0.25F;
	/** A player with it is poor with ki: a blast does this share of its harm. */
	static final float KI = 0.5F;
	private static final Identifier KI_DAMAGE = Identifier.fromNamespaceAndPath("jaymospowers", "zfighter_ki");
	/** What the shapes are worth: less harm in bands, a blow turned aside by scales, more harm with long plates. */
	static final float BANDS = 0.10F, SCALES = 1.0F / 6.0F, LONG = 0.10F;
	/** Ticks after the last blow a fight is over and the plates go in (what is cracked off stays so till the next day, {@link #mend}). */
	static final int OVER = 200;
	/** How long the plates catch the light after a win or a kind word, ticks; how often who is up is looked over. */
	static final int GLINT = 40, STEP = 5;

	/** Somebody's Gravitas: the plates' shape ({@link Shape}) and how far they reach (0 to {@link #SHOULDER}). */
	public record Data(int shape, int reach) {
		static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("shape").forGetter(Data::shape),
			Codec.INT.fieldOf("reach").forGetter(Data::reach)).apply(i, Data::new));

		public Shape kind() {
			return Shape.values()[Mth.clamp(shape, 0, Shape.values().length - 1)];
		}
	}

	/** On whoever has it: saved, kept through death, synced to all. */
	public static final AttachmentType<Data> GRAVITAS = AttachmentRegistry.create(JaymosKingdoms.id("gravitas"),
		builder -> builder.persistent(Data.CODEC).copyOnDeath().syncWith(ByteBufCodecs.fromCodec(Data.CODEC), AttachmentSyncPredicate.all()));
	/**
	 * (Andy's picks, 2026-12-24) A lodestone: one of the blood born with all of Polestar's kit (Powers' {@code mortal.gravitas.Lodestones}),
	 * dark red bands through their gold. Saved, kept through death, synced to all; true or false once it has been settled, absent before.
	 */
	public static final AttachmentType<Boolean> LODESTONE = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_lodestone"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** One in this many of the Solmeri is a lodestone; one in this many of a lodestone's children. */
	static final int LODESTONE_ONE_IN = 20, LODESTONE_CHILD_ONE_IN = 4;

	/** Plates cracked off: how many steps of them, and the day it last happened on. */
	record Broken(int steps, long day) {
		static final Codec<Broken> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("steps").forGetter(Broken::steps),
			Codec.LONG.fieldOf("day").forGetter(Broken::day)).apply(i, Broken::new));
	}

	/** On whoever has plates cracked off (saved); {@link #STATE} has the steps for the client. */
	static final AttachmentType<Broken> BROKEN = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_broken"), builder -> builder.persistent(Broken.CODEC).copyOnDeath());
	/**
	 * What shows right now, packed (synced to all, not saved): {@link #UP}, {@link #RULES}, {@link #GLINTS}, a
	 * player's {@link #FLIES}, {@link #WHOLE} and {@link #GONE} ({@link GravitasPlayers}), {@link #GOLDEN}: the gold over the whole body
	 * (the ultimate, Powers' {@code mortal.gravitas.WholeGold}); the steps cracked off in bits 4-7, those a
	 * player is set back in bits 8-11.
	 */
	public static final AttachmentType<Integer> STATE = AttachmentRegistry.create(JaymosKingdoms.id("gravitas_state"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int UP = 1, RULES = 2, GLINTS = 4, FLIES = 8, WHOLE = 1 << 12, GONE = 1 << 13, GOLDEN = 1 << 14;
	private static final int CRACKED_AT = 4, BACK_AT = 8, STEPS_MASK = 0xF;

	/** Whose plates are out: until when, and until when they glint (server ticks). */
	private static final class Out {
		int until, glint;
	}

	private static final Map<LivingEntity, Out> OUT = new WeakHashMap<>();

	private Gravitas() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity e && e.hasAttached(BROKEN)) {
				mend(e);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Gravitas::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> OUT.clear());
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> struck(entity, taken));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			OUT.remove(entity);
			if (source.getEntity() instanceof LivingEntity winner && winner != entity && winner.isAlive()) {
				glint(winner);
			}
		});
	}

	// ---- who has it --------------------------------------------------------------------------------------------------------

	/** Called by Powers (reflection): whether {@code e} is a lodestone. Works on both sides. */
	public static boolean lodestone(Entity e) {
		return Boolean.TRUE.equals(e.getAttached(LODESTONE));
	}

	/** Settles whether {@code e} is a lodestone, once: one in {@link #LODESTONE_ONE_IN}. */
	static void settleLodestone(LivingEntity e) {
		if (!e.hasAttached(LODESTONE)) {
			e.setAttached(LODESTONE, e.getRandom().nextInt(LODESTONE_ONE_IN) == 0);
		}
	}

	/** A child of the blood just born: one in {@link #LODESTONE_CHILD_ONE_IN} if a parent is a lodestone, else as anyone. */
	static void inheritLodestone(LivingEntity child, @Nullable Entity mother, @Nullable Entity father) {
		if (of(child) == null) {
			return;
		}
		boolean parent = mother != null && lodestone(mother) || father != null && lodestone(father);
		child.setAttached(LODESTONE, child.getRandom().nextInt(parent ? LODESTONE_CHILD_ONE_IN : LODESTONE_ONE_IN) == 0);
	}

	public static @Nullable Data of(Entity e) {
		return e.getAttached(GRAVITAS);
	}

	/** How far {@code e}'s plates reach with none cracked, or -1 without the power. Called by Powers too (reflection). */
	public static int reach(LivingEntity e) {
		Data data = of(e);
		return data == null ? -1 : Mth.clamp(data.reach(), 0, SHOULDER);
	}

	/** How far {@code e}'s plates reach with what is cracked off gone: -1 for bare arms. */
	public static int left(LivingEntity e) {
		int state = e.getAttachedOrElse(STATE, 0), steady = steady(e);
		// (the scourge makes it fail now and then: bare arms till its next pulse)
		if (steady < 0 || (state & GONE) != 0 || Scourge.failing(e)) {
			return -1;
		}
		return (state & WHOLE) != 0 ? SHOULDER : Math.max(-1, steady - cracked(e));
	}

	/** How far {@code e}'s plates reach with a player's setbacks taken off (never below the hands), whatever is cracked: -1 without the power. */
	public static int steady(LivingEntity e) {
		int reach = reach(e);
		return reach < 0 ? -1 : Math.max(0, reach - (e.getAttachedOrElse(STATE, 0) >> BACK_AT & STEPS_MASK));
	}

	/** {@code e} is set back {@code steps}. */
	static void back(LivingEntity e, int steps) {
		steps(e, BACK_AT, steps);
	}

	private static void steps(LivingEntity e, int at, int steps) {
		put(e, e.getAttachedOrElse(STATE, 0) & ~(STEPS_MASK << at) | steps << at);
	}

	/** How many steps of {@code e}'s plates are cracked off. Called by Powers too (reflection). */
	public static int cracked(Entity e) {
		return e.getAttachedOrElse(STATE, 0) >> CRACKED_AT & STEPS_MASK;
	}

	/** {@code e}'s cracked plates are whole again once the day they broke on is over; till then they are gone. */
	static void mend(LivingEntity e) {
		Broken broken = e.getAttached(BROKEN);
		if (broken == null) {
			return;
		}
		if (day(e) != broken.day()) {
			e.removeAttached(BROKEN);
			broken = null;
		}
		steps(e, CRACKED_AT, broken == null ? 0 : broken.steps());
	}

	static long day(LivingEntity e) {
		return e.level().getOverworldClockTime() / 24000L;
	}

	/** One of the Solmeri is of {@code standing} (0 ordinary, 1 warrior, 2 ruler, 3 child): theirs if they have none, never less than they had. */
	static void give(LivingEntity e, int standing) {
		Data had = of(e);
		RandomSource random = e.getRandom();
		int reach = Math.max(had == null ? 0 : had.reach(), roll(random, standing));
		Data now = new Data(had == null ? random.nextInt(Shape.values().length) : had.shape(), reach);
		if (!now.equals(had)) {
			e.setAttached(GRAVITAS, now);
		}
		settleLodestone(e);
	}

	/** Called by Powers (reflection): {@code e}'s plates reach over both shoulders. */
	public static void whole(LivingEntity e) {
		Data had = of(e);
		e.setAttached(GRAVITAS, new Data(had == null ? 0 : had.shape(), SHOULDER));
	}

	/** {@code e} is born with golden hands, and no more than that; as they are if they have it already. */
	public static void born(LivingEntity e) {
		if (of(e) == null) {
			e.setAttached(GRAVITAS, new Data(e.getRandom().nextInt(Shape.values().length), 0));
		}
		settleLodestone(e);
	}

	static int roll(RandomSource random, int standing) {
		if (standing == 2) {
			return SHOULDER;
		}
		int[] spread = SPREAD[standing == 3 ? 2 : Mth.clamp(standing, 0, 1)];
		int at = random.nextInt(100);
		for (int i = 0; i < spread.length; i++) {
			at -= spread[i];
			if (at < 0) {
				return i;
			}
		}
		return 0;
	}

	/** Called by Powers (reflection): whether {@code e} is the one who rules the Solmeri, whose lines glow. */
	public static void rules(LivingEntity e, boolean rules) {
		if (of(e) != null) {
			set(e, RULES, rules);
		}
	}

	// ---- when it shows -----------------------------------------------------------------------------------------------------

	/** {@code e}'s plates are out for {@code ticks} more at least. Called by Powers too (reflection), for those who show their arms. */
	public static void show(LivingEntity e, int ticks) {
		if (of(e) == null || !e.isAlive() || !(e.level() instanceof ServerLevel level)) {
			return;
		}
		Out out = OUT.computeIfAbsent(e, k -> new Out());
		out.until = Math.max(out.until, level.getServer().getTickCount() + ticks);
		if ((e.getAttachedOrElse(STATE, 0) & UP) == 0) {
			set(e, UP, true);
			if (left(e) >= 0) {
				play(level, e, true);
			}
		}
	}

	/** Whether the gold covers {@code e}'s whole body now. Called by Powers (reflection); works on both sides. */
	public static boolean golden(LivingEntity e) {
		return (e.getAttachedOrElse(STATE, 0) & GOLDEN) != 0;
	}

	/** Called by Powers (reflection), for one of the Solmeri's own (a player's is {@link GravitasPlayers#whole}): the gold over the whole body for {@code ticks}, or with 0 their arms bare, or with less their own again. */
	public static void golden(LivingEntity e, int ticks) {
		if (of(e) == null) {
			return;
		}
		set(e, WHOLE | GOLDEN, ticks > 0);
		set(e, GONE, ticks == 0);
		if (ticks > 0) {
			show(e, ticks);
		}
	}

	/** {@code e}'s plates catch the light for a moment (a win, a kind word). Called by Powers too (reflection). */
	public static void glint(LivingEntity e) {
		if (of(e) == null || !(e.level() instanceof ServerLevel level)) {
			return;
		}
		show(e, GLINT);
		Out out = OUT.get(e);
		if (out != null) {
			out.glint = level.getServer().getTickCount() + GLINT;
			set(e, GLINTS, true);
			level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.5F, 1.4F);
		}
	}

	private static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % STEP != 0 || OUT.isEmpty()) {
			return;
		}
		for (Map.Entry<LivingEntity, Out> entry : new ArrayList<>(OUT.entrySet())) {
			LivingEntity e = entry.getKey();
			Out out = entry.getValue();
			if (e.isRemoved() || !e.isAlive()) {
				OUT.remove(e);
			} else if (now >= out.until) {
				// the fight is over: the plates go in
				OUT.remove(e);
				put(e, e.getAttachedOrElse(STATE, 0) & ~(UP | GLINTS));
			} else if (now >= out.glint) {
				set(e, GLINTS, false);
			}
		}
	}

	static void set(LivingEntity e, int bit, boolean on) {
		int was = e.getAttachedOrElse(STATE, 0);
		put(e, on ? was | bit : was & ~bit);
	}

	private static void put(LivingEntity e, int state) {
		if (e.getAttachedOrElse(STATE, 0) != state) {
			e.setAttached(STATE, state);
		}
	}

	// ---- blows -------------------------------------------------------------------------------------------------------------

	/** What a blow deals (from {@code LivingEntity.hurtServer}, after Valor's): less to one who has it, more from their own hand. */
	public static float dealt(LivingEntity target, DamageSource source, float amount) {
		if (amount <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return amount;
		}
		Data by = source.getEntity() instanceof LivingEntity striker && source.getDirectEntity() == striker && striker != target ? of(striker) : null;
		if (by != null) {
			LivingEntity striker = (LivingEntity)source.getEntity();
			show(striker, OVER);
			int reach = left(striker);
			if (reach >= 0 && !Valor.armed(striker)) {
				amount *= 1.0F + Valor.ARMAMENT[reach] + (by.kind() == Shape.LONG ? LONG : 0.0F);
			}
		}
		if (by == null && source.getEntity() instanceof Player player && of(player) != null && source.typeHolder().is(KI_DAMAGE)) {
			amount *= KI;
		}
		if (target instanceof Player player) {
			amount *= HeritagePaths.ringKeeps(player, source);
		}
		Data data = of(target);
		if (data == null || !(target.level() instanceof ServerLevel level)) {
			return amount;
		}
		if (source.getEntity() != null && source.getEntity() != target) {
			show(target, OVER);
		}
		int reach = left(target);
		// (someone who has a Valor too, and has it up, has that instead of both)
		if (reach < 0 || Valor.reinforced(target)) {
			return amount;
		}
		if (data.kind() == Shape.SCALES && source.getDirectEntity() != null && target.getRandom().nextFloat() < SCALES) {
			// it slides off
			level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.6), target.getZ(), 8, 0.3, 0.3, 0.3, 0.2);
			level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.SHIELD_BLOCK.value(), target.getSoundSource(), 0.7F, 1.5F);
			return 0.0F;
		}
		return amount * (1.0F - Valor.REINFORCE[reach] - (data.kind() == Shape.BANDS ? BANDS : 0.0F));
	}

	/** A blow took {@code taken} off {@code e}: enough at once, and a step's plates fly off with a clang. */
	private static void struck(LivingEntity e, float taken) {
		if (of(e) == null || !(e.level() instanceof ServerLevel level) || !e.isAlive()) {
			return;
		}
		int state = e.getAttachedOrElse(STATE, 0);
		if ((state & (UP | WHOLE)) != UP || left(e) < 0) {
			return;
		}
		if (taken < e.getMaxHealth() * (e instanceof Player ? CRACK_PLAYER : CRACK)) {
			play(level, e, false);
			return;
		}
		e.setAttached(BROKEN, new Broken(cracked(e) + 1, day(e)));
		mend(e);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.RAW_GOLD_BLOCK.defaultBlockState()), e.getX(), e.getY(0.65), e.getZ(), 18, 0.35, 0.2, 0.35, 0.12);
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ANVIL_LAND, e.getSoundSource(), 0.45F, 1.5F);
		level.playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.ITEM_BREAK.value(), e.getSoundSource(), 0.8F, 0.8F);
	}

	/** The plates' sound: going out ({@code raised}), or taking a blow. */
	private static void play(ServerLevel level, LivingEntity e, boolean raised) {
		float pitch = 0.9F + e.getRandom().nextFloat() * 0.2F;
		level.playSound(null, e.getX(), e.getY(), e.getZ(), raised ? SoundEvents.ARMOR_EQUIP_GOLD.value() : SoundEvents.CHAIN_HIT, e.getSoundSource(),
			raised ? 0.9F : 0.7F, pitch * (raised ? 0.7F : 0.85F));
	}

	/** (For the tests.) Whose plates are out. */
	static List<LivingEntity> out() {
		return List.copyOf(OUT.keySet());
	}
}
