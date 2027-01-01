package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Rearm;
import com.jaymoskingdoms.forms.Lasso;
import com.jaymoskingdoms.money.Coinage;
import com.jaymoskingdoms.money.Money;
import com.jaymoskingdoms.player.faith.Vows;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Held before the punishment, then heard (Andy, 2026-12-17, after Sword Hero: "everyone is held before their punishment, in a
 * real cell"; his picks h1 to h10 and c7 on the realm cells page).
 *
 * <p><b>The charge sheet</b> ({@link #SHEET}). Every crime a realm's people see goes on the sheet that realm keeps on you:
 * what it was, how many times, and who saw it ({@link #note}, from {@link Theft}, {@link Busts}, {@link StolenGoods} and the
 * cells). Stolen goods found on you and a cell broken out of are evidence of themselves. Each witness remembers you.
 *
 * <p><b>Taken in</b> ({@link #takeIn}). Nobody is flogged or beheaded where the guard caught them any more: whoever is
 * taken, by yielding, by being downed, from a search, is held first. Bound, they walk on the guard's rope through the
 * streets to the trapdoor by the seat (or to the seat, in a village); a downed one is carried over his shoulder. Below, the
 * jailer takes their weapons, tools, armour and coin into the evidence chest ({@link #takeGear}) and shuts them in a cell
 * (in a village, the pit). One taken out cold wakes in the cell. A guard downed on the way drops the rope, and they're loose.
 *
 * <p><b>The wait</b> ({@link #hearingAt}). The ruler hears cases by day: taken in by day, within the hour; by night, in the
 * morning. Lying down on the cell's straw ({@link #rest}) is black for a moment and the jailer comes straight away (only your
 * own wait: the world's time goes on). Before the hearing the jailer can be bribed to lose a charge ({@link #bribeJailer}),
 * and outside, a witness can be paid or frightened into keeping quiet ({@link #hush}, {@link #scare}).
 *
 * <p><b>The hearing</b>. The jailer walks them on his rope to the rail of the court room, and the ruler comes down to the
 * bench (with no ruler about, the jailer reads it in the ruler's name). Each charge is read; one with no living witness who
 * hasn't fled, been paid or been frightened off is dropped, unless it's its own evidence. Nothing standing, they walk free.
 * Otherwise the ruler gives the sentence and the paper opens ({@link Paper}): the charges, the ruler's name and the
 * choice. Pay the fine and take half the lashes, take all the lashes, or bribe the court out of the lashes (a noble's court
 * can't be bought, and the bribe is one more charge). A heavier record adds days in the cells, then banishment, then the
 * block (murders, or a third escape). No choice within a minute is all the lashes. The crier cries it after.
 *
 * <p><b>Lashes</b> ({@link #lash}). Each one hurts, never past four health; then slow and weak for a minute for every five,
 * and welts on the back ({@link #WELTS}) until they heal. A village has no court room or whip: its hearing is at the seat,
 * and its punishment is the stocks on the green ({@link Stocks}), where people stare and throw rotten food.
 *
 * <p><b>Crooks too</b> ({@link #holdCrook}). A villager crook the guards take is shut in a cell the same way and heard at the
 * next hearing ({@link Arrests#hear}); one put in the cells serves days there and is let go up the stair.
 */
public final class Hearings {
	// ---- tuning --------------------------------------------------------------------------------------------------------
	/** Charges older than this many days fall off the sheet; a sheet holds at most this many; a charge at most this many witnesses. */
	static final int SHEET_DAYS = 10, SHEET_MOST = 12, WITNESS_MOST = 6;
	/** Court sits from and to these times of day; taken in by day, heard within this (ticks); by night, at this time of morning. */
	static final long COURT_FROM = 500L, COURT_TO = 11000L, DAY_WAIT_LEAST = 200L, DAY_WAIT_MORE = 800L, MORNING = 1000L;
	/** Lying down on the straw: black this long, and the hearing this soon after. */
	static final int REST_OUT = 80, REST_SOON = 100;
	/** The escort: how far the rope reaches, how hard it pulls, how far is past snapping; how long before he gives up walking it. */
	static final double LEAD_REACH = 3.0, LEAD_PULL = 0.12, LEAD_PULL_MOST = 0.45, LEAD_SNAP = 12.0, ARRIVE = 3.0;
	static final long ESCORT_TICKS = 20L * 150, FETCH_TICKS = 20L * 30;
	/** (carry pick c6) Off a guard's shoulder this soon (ticks) after struggling is struggling free of him. */
	static final long STRUGGLED_TICKS = 40L;
	/** The pace of a guard leading someone. */
	static final double LEAD_SPEED = 0.9;
	static final float VILLAGER_SPEED = 0.6F;
	/** At the hearing: ticks between lines read; the paper's minute. */
	static final int LINE_TICKS = 50, PAPER_TICKS = 20 * 60;
	/** Charge weights: points for a light, medium and heavy crime. */
	static final int LIGHT = 1, MEDIUM = 2, HEAVY = 4;
	/** Lashes: this many for each point, at least and at most this many; between lashes (ticks); never below this health. */
	static final int LASHES_PER_POINT = 5, LASHES_LEAST = 5, LASHES_MOST = 60, LASH_GAP = 14;
	static final float LASH_HURT = 1.0F, LASH_SPARES = 4.0F;
	/** Slow and weak a minute for every this many lashes; welts a minute a lash, at least this long (ticks). */
	static final int LASHES_A_MINUTE = 5;
	static final long WELT_PER_LASH = 1200L, WELT_LEAST = 20L * 60 * 10;
	/** The fine: emeralds' worth a point and a past offence; the court's bribe: this many fines; the jailer's price (emeralds). */
	static final long FINE_PER_POINT = 2, BRIBE_TIMES = 2, JAILER_BRIBE = 4, HUSH_PRICE = 2;
	/** Past this many points, days in the cells (one each two points over, at most this many); banished from this many. */
	static final int DAYS_FROM = 8, DAYS_MOST = 5, BANISH_FROM = 16, BANISH_RECORD = 8;
	/** The block: two murders standing, or a third escape. */
	static final int BLOCK_MURDERS = 2, BLOCK_ESCAPES = 3;
	/** A frightened witness: the chance it works, more with a weapon in hand. */
	static final float SCARE_CHANCE = 0.45F, SCARE_ARMED = 0.25F;
	/** A witness this far from the seat when the hearing comes has fled. */
	static final double FLED = 192.0;
	/** A crook put in the cells serves this many days. */
	static final int CROOK_DAYS = 3;
	/** How far words carry at a hearing. */
	static final double SPEECH = 20.0;
	/** Lines each (lang {@code hearing.jaymoskingdoms.<key>.<n>}). */
	static final int LINES = 3;
	/** The mark on a prisoner's things in the evidence chest: whose they are. */
	static final String EVIDENCE = "jaymoskingdoms_evidence";

	// ---- the charge sheet ------------------------------------------------------------------------------------------------

	/** One charge: the crime's cry ({@code crime.jaymoskingdoms.<cry>}), how often, who saw it, whether it's its own evidence, its points, when last. */
	public record Charge(String cry, int count, List<String> witnesses, boolean evidence, int weight, long last) {
		static final Codec<Charge> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("cry").forGetter(Charge::cry),
			Codec.INT.fieldOf("count").forGetter(Charge::count),
			Codec.STRING.listOf().fieldOf("witnesses").forGetter(Charge::witnesses),
			Codec.BOOL.fieldOf("evidence").forGetter(Charge::evidence),
			Codec.INT.fieldOf("weight").forGetter(Charge::weight),
			Codec.LONG.fieldOf("last").forGetter(Charge::last)
		).apply(i, Charge::new));
	}

	/** On a player: each realm's charges against them, by realm id. Saved, kept through death. */
	static final AttachmentType<Map<String, List<Charge>>> SHEET = AttachmentRegistry.create(JaymosKingdoms.id("charge_sheet"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Charge.CODEC.listOf())).copyOnDeath());
	/** On a mob: the players it saw at a crime (so it can speak at their hearing, and its death is noted). Saved. */
	static final AttachmentType<List<String>> SAW = AttachmentRegistry.create(JaymosKingdoms.id("saw_crimes"),
		builder -> builder.persistent(Codec.STRING.listOf()));
	/**
	 * On the Overworld: witnesses who've died ({@code uuid}), and witnesses paid or frightened into keeping quiet about a player
	 * ({@code witness|player}), each with the day. Saved.
	 */
	static final AttachmentType<Map<String, Long>> GONE = AttachmentRegistry.create(JaymosKingdoms.id("witnesses_gone"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	static final AttachmentType<Map<String, Long>> HUSHED = AttachmentRegistry.create(JaymosKingdoms.id("witnesses_hushed"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	// ---- held ----------------------------------------------------------------------------------------------------------

	/** Held for a hearing in {@code realm}'s cells: when (the Overworld's clock), and whether the jailer's been paid already. */
	record Held(int realm, long hearing, boolean bribed) {
		static final Codec<Held> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Held::realm),
			Codec.LONG.fieldOf("hearing").forGetter(Held::hearing),
			Codec.BOOL.fieldOf("bribed").forGetter(Held::bribed)
		).apply(i, Held::new));
	}

	/** On a player held for a hearing. Saved, kept through death. */
	static final AttachmentType<Held> HELD = AttachmentRegistry.create(JaymosKingdoms.id("held_for_hearing"),
		builder -> builder.persistent(Held.CODEC).copyOnDeath());
	/** On a player: the game time their back's welts heal by. Saved, synced to everyone (drawn on the skin, WeltsLook). */
	public static final AttachmentType<Long> WELTS = AttachmentRegistry.create(JaymosKingdoms.id("welts"),
		builder -> builder.persistent(Codec.LONG).syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));
	/** On a player: what a village's lock-up keeps for them (it has no evidence chest). Saved, kept through death. */
	static final AttachmentType<List<ItemStack>> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("kept_gear"),
		builder -> builder.persistent(ItemStack.CODEC.listOf()).copyOnDeath());
	/** On a player: escapes from each realm's custody, by realm id. Saved, kept through death. */
	static final AttachmentType<Map<String, Integer>> ESCAPES = AttachmentRegistry.create(JaymosKingdoms.id("escapes"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)).copyOnDeath());

	/** A crook held in the cells: for what, how notorious, when heard (clock), who brought them, a sentence fixed, where, serving until (game time; 0: waiting). */
	record Crook(int realm, String crime, int notoriety, long hearing, Optional<UUID> bringer, Optional<String> fixed, BlockPos cell, long until) {
		static final Codec<Crook> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("realm").forGetter(Crook::realm),
			Codec.STRING.fieldOf("crime").forGetter(Crook::crime),
			Codec.INT.fieldOf("notoriety").forGetter(Crook::notoriety),
			Codec.LONG.fieldOf("hearing").forGetter(Crook::hearing),
			UUIDUtil.CODEC.optionalFieldOf("bringer").forGetter(Crook::bringer),
			Codec.STRING.optionalFieldOf("fixed").forGetter(Crook::fixed),
			BlockPos.CODEC.fieldOf("cell").forGetter(Crook::cell),
			Codec.LONG.fieldOf("until").forGetter(Crook::until)
		).apply(i, Crook::new));
	}

	/** On the Overworld: crooks held in the cells, by their UUID. Saved. */
	static final AttachmentType<Map<String, Crook>> CROOKS = AttachmentRegistry.create(JaymosKingdoms.id("held_crooks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Crook.CODEC)));

	// ---- the paper -----------------------------------------------------------------------------------------------------

	/** A charge as the paper shows it. */
	public record Line(String cry, int count, boolean witnessed, boolean dropped) {
		static final StreamCodec<RegistryFriendlyByteBuf, Line> CODEC = StreamCodec.composite(
			ByteBufCodecs.STRING_UTF8, Line::cry, ByteBufCodecs.VAR_INT, Line::count, ByteBufCodecs.BOOL, Line::witnessed, ByteBufCodecs.BOOL,
			Line::dropped, Line::new);
	}

	/**
	 * Server to client: the sentence paper. The realm and the ruler, the charges, the fine and the lashes (half and all; in a
	 * village, minutes in the stocks), what the record adds (days, banishment, the block), whether the fine can be paid, the
	 * court's bribe, and the seconds left to choose.
	 */
	public record Paper(Component realm, Component ruler, List<Line> charges, Component fine, int lashes, int half, int days, boolean banish,
		boolean block, boolean canPay, Component bribe, boolean bribable, boolean village, int seconds) implements CustomPacketPayload {
		public static final Type<Paper> TYPE = new Type<>(JaymosKingdoms.id("sentence_paper"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Paper> CODEC = CustomPacketPayload.codec((p, buf) -> {
			ComponentSerialization.STREAM_CODEC.encode(buf, p.realm);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.ruler);
			Line.CODEC.apply(ByteBufCodecs.list()).encode(buf, p.charges);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.fine);
			buf.writeVarInt(p.lashes);
			buf.writeVarInt(p.half);
			buf.writeVarInt(p.days);
			buf.writeBoolean(p.banish);
			buf.writeBoolean(p.block);
			buf.writeBoolean(p.canPay);
			ComponentSerialization.STREAM_CODEC.encode(buf, p.bribe);
			buf.writeBoolean(p.bribable);
			buf.writeBoolean(p.village);
			buf.writeVarInt(p.seconds);
		}, buf -> new Paper(ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
			Line.CODEC.apply(ByteBufCodecs.list()).decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readVarInt(), buf.readVarInt(),
			buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean(),
			buf.readBoolean(), buf.readVarInt()));

		@Override
		public Type<Paper> type() {
			return TYPE;
		}
	}

	/** The paper's choices. */
	public static final int PAY = 0, LASHES = 1, BRIBE = 2;

	/** Client to server: the choice made on the paper. */
	public record Answer(int choice) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = new Type<>(JaymosKingdoms.id("sentence_answer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = CustomPacketPayload.codec((p, buf) -> buf.writeVarInt(p.choice),
			buf -> new Answer(buf.readVarInt()));

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}

	// ---- what's under way (not saved: a restart puts those in custody straight in, and hearings start over) ------------

	/** A guard walking a prisoner in. */
	private static final class Escort {
		final UUID player;
		final PathfinderMob guard;
		final int realm;
		final BlockPos to;
		final long until;
		/** Over the guard's shoulder (Powers' carry); false once they're roped and led instead. */
		boolean carried;

		Escort(UUID player, PathfinderMob guard, int realm, BlockPos to, long until, boolean carried) {
			this.player = player;
			this.guard = guard;
			this.realm = realm;
			this.to = to;
			this.until = until;
			this.carried = carried;
		}
	}

	private enum Stage { FETCH, LEAD, READ, PAPER, PUNISH, DONE }

	/** What the court decided. */
	private static final class Verdict {
		int points, lashes, days;
		long fine;
		boolean banish, block, village;
		String main = "theft";
	}

	/** A player's hearing under way. */
	private static final class Hearing {
		final UUID player;
		final int realm;
		@Nullable PathfinderMob jailer;
		@Nullable PathfinderMob ruler;
		Stage stage = Stage.FETCH;
		long since, next;
		int line;
		final List<Charge> charges = new ArrayList<>();
		final List<Boolean> standing = new ArrayList<>();
		@Nullable Verdict verdict;
		int lashesLeft, lashesGiven;
		long fineToPay;
		boolean bribeTried;
		/** Where they stand to be heard (the rail; a village's seat), once they're there. */
		@Nullable Vec3 spot;

		Hearing(UUID player, int realm) {
			this.player = player;
			this.realm = realm;
		}
	}

	private static final Map<UUID, Escort> ESCORTS = new HashMap<>();
	private static final Map<UUID, Hearing> HEARINGS = new HashMap<>();
	/** Players being taken in this moment (their pack's search notes a charge, StolenGoods#takenIn). */
	private static final Set<UUID> TAKING = new HashSet<>();
	/** Players seen yielding to a guard at the last look (taken in if they still are at the next). */
	private static final Set<UUID> YIELDING = new HashSet<>();
	/** Rulers brought down to the bench, and where they were. */
	private static final Map<UUID, Bench> RULER_WAS = new HashMap<>();
	/** Where a ruler brought down to the bench stood, and the realm whose hearing he sits for. */
	private record Bench(int realm, Vec3 was) {
	}

	private Hearings() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Paper.TYPE, Paper.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Answer.TYPE, Answer.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Answer.TYPE, (payload, context) -> answered(context.player(), payload.choice()));
		ServerTickEvents.END_SERVER_TICK.register(Hearings::tick);
		// hands bound: on the rope, at the rail, in the stocks
		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> bound(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> bound(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseItemCallback.EVENT.register((player, level, hand) -> bound(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> bound(player) ? InteractionResult.FAIL : InteractionResult.PASS);
		PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> !bound(player));
		// a witness's death is noted: they won't be at anyone's hearing
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.hasAttached(SAW) && entity.level() instanceof ServerLevel level) {
				ServerLevel overworld = Factions.level(level.getServer());
				Map<String, Long> gone = new HashMap<>(overworld.getAttachedOrElse(GONE, Map.of()));
				gone.put(entity.getUUID().toString(), day(level.getServer()));
				overworld.setAttached(GONE, gone);
			}
		});
		// one walked in who leaves the game is in custody all the same: put in the cell
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			YIELDING.remove(handler.player.getUUID());
			Escort e = ESCORTS.remove(handler.player.getUUID());
			if (e != null) {
				Faction f = Factions.get(server, e.realm);
				if (f != null) {
					untie(handler.player, e);
					put(Factions.level(server), handler.player, f, null);
				}
			}
			Hearing h = HEARINGS.remove(handler.player.getUUID());
			if (h != null) {
				// (heard again when they're back: the next hearing comes soon)
				rulerDone(Factions.level(server), h.realm);
				Held held = handler.player.getAttached(HELD);
				if (held != null) {
					handler.player.setAttached(HELD, new Held(held.realm(), clock(server) + REST_SOON, held.bribed()));
				}
			}
		});
		// back in the game while held: in the cell (they left from the rail, the rope or the stocks)
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			Busts.Jail jail = handler.player.getAttached(Busts.JAILED);
			if (jail != null && handler.player.hasAttached(HELD)) {
				Vec3 c = Vec3.atBottomCenterOf(jail.cell());
				handler.player.teleportTo(Factions.level(server), c.x, c.y, c.z, Set.of(), handler.player.getYRot(), 0.0F, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ESCORTS.clear();
			HEARINGS.clear();
			TAKING.clear();
			YIELDING.clear();
			RULER_WAS.clear();
			Stocks.clear();
		});
	}

	// ---- small things ------------------------------------------------------------------------------------------------------

	private static long clock(MinecraftServer server) {
		return server.overworld().getOverworldClockTime();
	}

	private static long day(MinecraftServer server) {
		return Math.floorDiv(clock(server), 24000L);
	}

	/** Points for a crime of weight {@code w}. */
	static int points(Theft.Weight w) {
		return w == Theft.Weight.HEAVY ? HEAVY : w == Theft.Weight.MEDIUM ? MEDIUM : LIGHT;
	}

	/** Whether {@code player} is held for a hearing (waiting, or being heard). */
	static boolean held(Player player) {
		return player.hasAttached(HELD);
	}

	/** Whether {@code player} is held and still waiting (not being heard yet). */
	static boolean awaiting(Player player) {
		return player.hasAttached(HELD) && !HEARINGS.containsKey(player.getUUID());
	}

	/** Whether {@code player} is out of their cell under guard just now (fetched, at the rail): no break-out. */
	static boolean outOfCell(Player player) {
		return HEARINGS.containsKey(player.getUUID()) || ESCORTS.containsKey(player.getUUID()) || Stocks.in(player);
	}

	/** Hands bound: on a guard's rope, at the rail, or in the stocks. */
	static boolean bound(Player player) {
		if (player.level().isClientSide()) {
			return false;
		}
		Hearing h = HEARINGS.get(player.getUUID());
		return ESCORTS.containsKey(player.getUUID()) || h != null && h.stage != Stage.FETCH || Stocks.in(player);
	}

	/** Whether {@code player} is being taken in this moment ({@link StolenGoods#takenIn} notes what it finds instead of jailing). */
	static boolean taking(Player player) {
		return TAKING.contains(player.getUUID());
	}

	/** Whether {@code mob} is busy with a hearing (the jailer fetching, the ruler on the bench). */
	static boolean busy(Entity mob) {
		for (Hearing h : HEARINGS.values()) {
			if (h.jailer == mob || h.ruler == mob) {
				return true;
			}
		}
		return RULER_WAS.containsKey(mob.getUUID());
	}

	/** Whether {@code ruler} sits on the bench just now (he stands still for it, {@link Arrests#judging}). */
	static boolean judging(Entity ruler) {
		return RULER_WAS.containsKey(ruler.getUUID());
	}

	private static void say(ServerLevel level, @Nullable Entity who, String key, int color, Object... args) {
		if (who != null) {
			Speech.say(level, who, Component.translatable("hearing.jaymoskingdoms." + key + "." + level.getRandom().nextInt(LINES), args), color, SPEECH);
		}
	}

	private static Component crime(String cry) {
		return chargeName(cry);
	}

	/** ", three times over" (nothing for once). */
	private static Component times(int count) {
		return count > 1 ? Component.translatable("hearing.jaymoskingdoms.times", count) : Component.empty();
	}

	/** A charge's name on the paper and at the hearing ({@code charge.jaymoskingdoms.<cry>}). */
	public static Component chargeName(String cry) {
		return Component.translatableWithFallback("charge.jaymoskingdoms." + cry, cry.replace('_', ' '));
	}

	// ---- the sheet ---------------------------------------------------------------------------------------------------------

	/**
	 * {@code f}'s people saw {@code player} at {@code cry} (worth {@code weight} points): on the sheet, with who saw it
	 * ({@code saw}; golems can't speak to it, and players aren't asked); {@code evidence}, it needs no witness.
	 */
	static void note(ServerPlayer player, Faction f, String cry, int weight, Collection<? extends Entity> saw, boolean evidence) {
		if (f.type() == FactionType.BARBARIAN) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		long now = clock(server);
		List<String> who = new ArrayList<>();
		for (Entity e : saw) {
			if (e instanceof LivingEntity && !(e instanceof IronGolem) && !(e instanceof Player) && who.size() < WITNESS_MOST) {
				who.add(e.getUUID().toString());
				List<String> seen = new ArrayList<>(e.getAttachedOrElse(SAW, List.of()));
				String me = player.getUUID().toString();
				if (!seen.contains(me)) {
					seen.add(me);
					while (seen.size() > 16) {
						seen.removeFirst();
					}
					e.setAttached(SAW, seen);
				}
			}
		}
		Map<String, List<Charge>> sheet = new HashMap<>(player.getAttachedOrElse(SHEET, Map.of()));
		String key = Integer.toString(f.id());
		List<Charge> list = new ArrayList<>();
		Charge same = null;
		for (Charge c : sheet.getOrDefault(key, List.of())) {
			if (now - c.last() > SHEET_DAYS * 24000L) {
				continue;
			}
			if (c.cry().equals(cry)) {
				same = c;
			} else {
				list.add(c);
			}
		}
		if (same != null) {
			List<String> ws = new ArrayList<>(same.witnesses());
			for (String w : who) {
				if (!ws.contains(w) && ws.size() < WITNESS_MOST) {
					ws.add(w);
				}
			}
			list.add(new Charge(cry, same.count() + 1, List.copyOf(ws), same.evidence() || evidence, Math.max(same.weight(), weight), now));
		} else {
			list.add(new Charge(cry, 1, List.copyOf(who), evidence, weight, now));
		}
		while (list.size() > SHEET_MOST) {
			list.removeFirst();
		}
		sheet.put(key, List.copyOf(list));
		player.setAttached(SHEET, Map.copyOf(sheet));
	}

	/** {@code f}'s charges against {@code player}. */
	static List<Charge> sheet(Player player, Faction f) {
		return player.getAttachedOrElse(SHEET, Map.<String, List<Charge>>of()).getOrDefault(Integer.toString(f.id()), List.of());
	}

	static void clearSheet(ServerPlayer player, Faction f) {
		Map<String, List<Charge>> sheet = new HashMap<>(player.getAttachedOrElse(SHEET, Map.of()));
		sheet.remove(Integer.toString(f.id()));
		player.setAttached(SHEET, Map.copyOf(sheet));
	}

	/** Whether {@code witness} will speak against {@code player} at a hearing in {@code f}: alive, not fled, paid or frightened. */
	private static boolean speaks(ServerLevel level, Faction f, String witness, UUID player) {
		ServerLevel overworld = Factions.level(level.getServer());
		if (overworld.getAttachedOrElse(GONE, Map.<String, Long>of()).containsKey(witness)
			|| overworld.getAttachedOrElse(HUSHED, Map.<String, Long>of()).containsKey(witness + "|" + player)) {
			return false;
		}
		UUID id;
		try {
			id = UUID.fromString(witness);
		} catch (IllegalArgumentException e) {
			return false;
		}
		Entity e = level.getEntity(id);
		if (e == null) {
			// (not about just now: at home, at work; they come to speak)
			return true;
		}
		return e.isAlive() && e.position().distanceTo(Vec3.atCenterOf(f.seat())) <= FLED;
	}

	/** The first who'll speak to {@code c}, or null. */
	private static @Nullable String speaker(ServerLevel level, Faction f, Charge c, UUID player) {
		for (String w : c.witnesses()) {
			if (speaks(level, f, w, player)) {
				return w;
			}
		}
		return null;
	}

	// ---- witnesses kept quiet (h9) -------------------------------------------------------------------------------------

	/** The acts (past the 64th) {@code player} has for {@code who}: keep a witness quiet, bribe the jailer. */
	static long offered(ServerPlayer player, LivingEntity who) {
		long out = 0L;
		if (!held(player) && witnessTo(who, player) && !Factions.level(player.level().getServer())
			.getAttachedOrElse(HUSHED, Map.<String, Long>of()).containsKey(who.getUUID() + "|" + player.getUUID())) {
			out |= Hails.Act.HUSH_WITNESS.hiBit() | Hails.Act.SCARE_WITNESS.hiBit();
		}
		Held held = player.getAttached(HELD);
		if (held != null && !held.bribed() && awaiting(player) && who.entityTags().contains(Gaols.TAG) && who instanceof Worker w
			&& w.factionId() == held.realm()) {
			out |= Hails.Act.BRIBE_JAILER.hiBit();
		}
		return out;
	}

	private static boolean witnessTo(LivingEntity who, Player player) {
		return who.getAttachedOrElse(SAW, List.<String>of()).contains(player.getUUID().toString());
	}

	private static void hushed(ServerLevel level, LivingEntity witness, ServerPlayer player) {
		ServerLevel overworld = Factions.level(level.getServer());
		Map<String, Long> hushed = new HashMap<>(overworld.getAttachedOrElse(HUSHED, Map.of()));
		hushed.put(witness.getUUID() + "|" + player.getUUID(), day(level.getServer()));
		// (old ones go: a sheet's charges don't last longer than this)
		long today = day(level.getServer());
		hushed.values().removeIf(d -> today - d > SHEET_DAYS);
		overworld.setAttached(HUSHED, hushed);
	}

	/** {@code player} pays {@code witness} to forget what they saw: coin, and a guard won't take it. */
	static void hush(ServerLevel level, ServerPlayer player, Mob witness) {
		if (!witnessTo(witness, player)) {
			return;
		}
		Faction f = Factions.level(level.getServer()) == level && witness instanceof Worker w ? Factions.get(level.getServer(), w.factionId()) : null;
		if (Downed.isGuard(witness) || Liars.honest(witness)) {
			say(level, witness, "hush.refused", Speech.RED);
			if (f != null) {
				Reputation.change(player, f, -2);
			}
			return;
		}
		long price = Money.worth(HUSH_PRICE);
		if (!Money.charge(player, f, price)) {
			say(level, witness, "hush.short", Speech.WHITE, Money.text(f, price));
			return;
		}
		hushed(level, witness, player);
		say(level, witness, "hush.taken", Speech.YELLOW);
		level.playSound(null, witness.getX(), witness.getY(), witness.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	/** {@code player} frightens {@code witness} into keeping quiet: it works or it doesn't, and then it's one more charge. */
	static void scare(ServerLevel level, ServerPlayer player, Mob witness) {
		if (!witnessTo(witness, player)) {
			return;
		}
		Faction f = witness instanceof Worker w ? Factions.get(level.getServer(), w.factionId()) : null;
		float chance = Downed.isGuard(witness) ? 0.0F : SCARE_CHANCE + (Rearm.isWeapon(player.getMainHandItem()) ? SCARE_ARMED : 0.0F);
		if (f != null) {
			Reputation.change(player, f, -2);
		}
		if (level.getRandom().nextFloat() < chance) {
			hushed(level, witness, player);
			say(level, witness, "scare.taken", Speech.WHITE);
			level.playSound(null, witness.getX(), witness.getY(), witness.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 0.8F, 1.3F);
			return;
		}
		say(level, witness, "scare.refused", Speech.RED);
		if (f != null) {
			note(player, f, "threats", LIGHT, List.of(witness), false);
		}
	}

	// ---- the jailer bribed (h7) --------------------------------------------------------------------------------------

	/** Whether {@code f}'s court can't be bought: a noble's, or a noble tyrant's. */
	static boolean unbribable(MinecraftServer server, Faction f) {
		return NobleTyrants.law(server, f) != null || Tempers.of(f) == Tempers.Temper.NOBLE || Tempers.of(f) == Tempers.Temper.NOBLE_TYRANT;
	}

	/** {@code player}, held, offers {@code jailer} coin to lose a charge before the hearing. */
	static void bribeJailer(ServerLevel level, ServerPlayer player, Mob jailer) {
		Held held = player.getAttached(HELD);
		Faction f = held == null ? null : Factions.get(level.getServer(), held.realm());
		if (held == null || f == null || held.bribed() || !awaiting(player)) {
			return;
		}
		player.setAttached(HELD, new Held(held.realm(), held.hearing(), true));
		if (unbribable(level.getServer(), f)) {
			// (a noble's court: refused, and it's one more charge)
			say(level, jailer, "bribe.refused", Speech.RED);
			note(player, f, "bribery", MEDIUM, List.of(jailer), false);
			return;
		}
		List<Charge> charges = new ArrayList<>(sheet(player, f));
		int lose = -1;
		for (int i = charges.size() - 1; i >= 0; i--) {
			if (!charges.get(i).evidence()) {
				lose = i;
				break;
			}
		}
		long price = Money.worth(JAILER_BRIBE);
		if (lose < 0) {
			say(level, jailer, "bribe.cant", Speech.WHITE);
			player.setAttached(HELD, held);
			return;
		}
		if (!Money.charge(player, f, price)) {
			say(level, jailer, "bribe.short", Speech.WHITE, Money.text(f, price));
			player.setAttached(HELD, held);
			return;
		}
		Charge lost = charges.remove(lose);
		Map<String, List<Charge>> sheet = new HashMap<>(player.getAttachedOrElse(SHEET, Map.of()));
		sheet.put(Integer.toString(f.id()), List.copyOf(charges));
		player.setAttached(SHEET, Map.copyOf(sheet));
		say(level, jailer, "bribe.taken", Speech.YELLOW, crime(lost.cry()));
	}

	// ---- taken in (h1, h2, h3) ---------------------------------------------------------------------------------------

	/** Where a prisoner of {@code f} is walked to: the trapdoor by the seat, or (a village) the seat. */
	static BlockPos door(ServerLevel level, Faction f) {
		Gaols.Gaol g = Gaols.of(level, f);
		return g.pit() ? f.seat() : g.hatch();
	}

	/**
	 * {@code player} is taken in by {@code guard} of {@code f} (null: nobody to walk them, they're put straight in) for
	 * {@code crime} (null: what's on the sheet already), having {@code yielded} or not: held for the hearing.
	 */
	public static void takeIn(ServerLevel level, ServerPlayer player, Faction f, @Nullable PathfinderMob guard, @Nullable String crime, boolean yielded) {
		if (held(player) || ESCORTS.containsKey(player.getUUID()) || Busts.jailed(player) || f.type() == FactionType.BARBARIAN) {
			return;
		}
		String key = Integer.toString(f.id());
		if (guard != null) {
			// a forged pardon shown to the guard who takes you: let go if it holds, forgery if it's spotted
			Truth.court(level, guard.position());
			int pardon = ForgedPapers.pardon(level, player, guard, f);
			if (pardon == 1) {
				Busts.drop(player, key);
				Theft.clearWanted(player, f.id());
				callOff(level, player);
				return;
			}
			if (pardon == 2) {
				note(player, f, "forgery", MEDIUM, List.of(guard), true);
			}
		}
		List<Entity> by = guard == null ? List.of() : List.of(guard);
		if (crime != null && sheet(player, f).stream().noneMatch(c -> c.cry().equals(crime))) {
			note(player, f, crime, MEDIUM, by, guard == null);
		}
		if (sheet(player, f).isEmpty()) {
			// (wanted, with nothing seen on the sheet: defying the guard is what they're held for)
			note(player, f, "defiance", LIGHT, by, true);
		}
		Karma.atone(player, yielded ? Karma.YIELD_MALICE : Karma.SENTENCED_MALICE, yielded ? Karma.YIELD_BLOOD : Karma.SENTENCED_BLOOD, "sentenced");
		Busts.drop(player, key);
		Theft.clearWanted(player, f.id());
		callOff(level, player);
		Busts.confiscate(player);
		// their pack gone through for stolen goods: what's found is one more charge (Andy's guard-search pick p1)
		TAKING.add(player.getUUID());
		try {
			StolenGoods.takenIn(level, player, f, guard);
		} finally {
			TAKING.remove(player.getUUID());
		}
		if (guard == null || !guard.isAlive() || Downed.isDowned(guard) || player.level() != level) {
			put(level, player, f, null);
			return;
		}
		boolean carried = Downed.isDowned(player);
		guard.setTarget(null);
		guard.getNavigation().stop();
		if (carried) {
			// (Andy's carry pick c1, 2026-12-19: "you need to be ragdolled overshoulder, not sitting on them") over the guard's
			// shoulder, limp, as rescuers and captors carry: Powers' own carry, drawn as a ragdoll
			if (!PowersCompat.npcLift(guard, player)) {
				put(level, player, f, guard);
				return;
			}
		} else {
			player.setAttached(Lasso.HOLDER, guard.getId());
		}
		ESCORTS.put(player.getUUID(), new Escort(player.getUUID(), guard, f.id(), door(level, f), level.getGameTime() + ESCORT_TICKS, carried));
		say(level, guard, carried ? "taken.carried" : "taken.bound", Speech.RED);
		player.sendOverlayMessage(Component.translatable(carried ? "message.jaymoskingdoms.hearing.carried" : "message.jaymoskingdoms.hearing.bound")
			.withStyle(ChatFormatting.GRAY));
	}

	/**
	 * (From {@link HeldBack#gaol}, out cold) {@code player} is taken to {@code f}'s cells out cold: held for the hearing, put
	 * in a cell (their gear in the evidence chest); returns where they wake.
	 */
	static BlockPos takeInCold(ServerLevel level, ServerPlayer player, Faction f, @Nullable Mob guard) {
		String key = Integer.toString(f.id());
		if (sheet(player, f).isEmpty()) {
			note(player, f, "assault", LIGHT, guard == null ? List.of() : List.of(guard), guard == null);
		}
		Busts.drop(player, key);
		Theft.clearWanted(player, f.id());
		Busts.confiscate(player);
		TAKING.add(player.getUUID());
		try {
			StolenGoods.takenIn(level, player, f, guard);
		} finally {
			TAKING.remove(player.getUUID());
		}
		return lockIn(level, player, f);
	}

	/** Everyone after {@code player} is called off. */
	private static void callOff(ServerLevel level, ServerPlayer player) {
		for (Mob m : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(Theft.PURSUIT_RANGE), m -> m.getTarget() == player)) {
			m.setTarget(null);
		}
	}

	/** Shut in {@code f}'s cells for the hearing: in a cell, their gear taken, and the hearing set; returns where they stand. */
	private static BlockPos lockIn(ServerLevel level, ServerPlayer player, Faction f) {
		BlockPos stand = Gaols.lockUp(level, f, player, null);
		player.setAttached(Busts.JAILED, new Busts.Jail(f.id(), stand, Long.MAX_VALUE));
		long at = hearingAt(level.getServer(), level.getRandom());
		player.setAttached(HELD, new Held(f.id(), at, false));
		int taken = takeGear(level, player, f);
		Deeds.done(player, "cells.held");
		boolean soon = at - clock(level.getServer()) <= DAY_WAIT_LEAST + DAY_WAIT_MORE;
		player.sendSystemMessage(Component.translatable(soon ? "message.jaymoskingdoms.hearing.held.soon" : "message.jaymoskingdoms.hearing.held.morning",
			f.name()).withStyle(ChatFormatting.GOLD));
		if (taken > 0) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.gear_taken").withStyle(ChatFormatting.GRAY));
		}
		return stand;
	}

	/** Put in the cell now (walked down by {@code by}, or with nobody to walk them). */
	private static void put(ServerLevel level, ServerPlayer player, Faction f, @Nullable PathfinderMob by) {
		BlockPos stand = lockIn(level, player, f);
		Vec3 c = Vec3.atBottomCenterOf(stand);
		player.teleportTo(level, c.x, c.y, c.z, Set.of(), player.getYRot(), 0.0F, false);
		level.playSound(null, c.x, c.y, c.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.7F);
		if (Downed.isDowned(player)) {
			// (carried down: they're seen to and got up in the cell)
			player.addTag(Downed.REVIVE_TAG);
			player.addTag(Downed.BANDAGED_TAG);
		}
		if (by != null) {
			say(level, by, "taken.below", Speech.WHITE);
		}
	}

	/** When {@code realm}'s next hearing is, by the Overworld's clock: within the hour by day, next morning by night. */
	static long hearingAt(MinecraftServer server, RandomSource random) {
		long now = clock(server);
		long time = Math.floorMod(now, 24000L);
		if (time >= COURT_FROM && time < COURT_TO) {
			return now + DAY_WAIT_LEAST + random.nextInt((int) DAY_WAIT_MORE);
		}
		return now + Math.floorMod(MORNING - time, 24000L);
	}

	// ---- the evidence chest (h3) -------------------------------------------------------------------------------------

	/** What the jailer takes off a prisoner: weapons, tools, armour and coin. */
	static boolean taken(ItemStack stack) {
		return !stack.isEmpty() && (Rearm.isWeapon(stack) || stack.has(DataComponents.TOOL) || stack.is(Items.SHIELD) || stack.is(Items.SHEARS)
			|| stack.is(Items.FLINT_AND_STEEL) || stack.has(DataComponents.EQUIPPABLE) && !stack.is(Items.CARVED_PUMPKIN) || Coinage.isMoney(stack));
	}

	private static boolean mine(ItemStack stack, UUID owner) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && owner.toString().equals(data.copyTag().getStringOr(EVIDENCE, ""));
	}

	private static ItemStack marked(ItemStack stack, UUID owner) {
		ItemStack out = stack.copy();
		CustomData.update(DataComponents.CUSTOM_DATA, out, tag -> tag.putString(EVIDENCE, owner.toString()));
		return out;
	}

	private static ItemStack unmarked(ItemStack stack) {
		ItemStack out = stack.copy();
		CustomData data = out.get(DataComponents.CUSTOM_DATA);
		if (data != null) {
			CompoundTag tag = data.copyTag();
			tag.remove(EVIDENCE);
			if (tag.isEmpty()) {
				out.remove(DataComponents.CUSTOM_DATA);
			} else {
				out.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
			}
		}
		return out;
	}

	/** The containers {@code f}'s evidence goes in: the evidence chest's two halves and the guard room's barrel (none for a village). */
	private static List<Container> stores(ServerLevel level, Faction f) {
		List<Container> out = new ArrayList<>();
		Gaols.Gaol g = Gaols.known(level.getServer(), f.id());
		if (g == null || g.pit()) {
			return out;
		}
		for (BlockPos p : new BlockPos[] {g.chest(), g.chest2(), g.at().offset(Gaols.GUARD_X, 0, -Gaols.ROOM_HALF)}) {
			if (level.getBlockEntity(p) instanceof Container c) {
				out.add(c);
			}
		}
		return out;
	}

	/** The jailer takes {@code player}'s weapons, tools, armour and coin into the evidence chest (a village keeps them). How many. */
	static int takeGear(ServerLevel level, ServerPlayer player, Faction f) {
		List<ItemStack> took = new ArrayList<>();
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND}) {
			ItemStack s = player.getItemBySlot(slot);
			if (!s.isEmpty() && (slot != EquipmentSlot.OFFHAND || taken(s))) {
				took.add(s.copy());
				player.setItemSlot(slot, ItemStack.EMPTY);
			}
		}
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (taken(s)) {
				took.add(s.copy());
				inv.setItem(i, ItemStack.EMPTY);
			}
		}
		if (took.isEmpty()) {
			return 0;
		}
		List<ItemStack> left = new ArrayList<>();
		List<Container> stores = stores(level, f);
		for (ItemStack s : took) {
			ItemStack m = marked(s, player.getUUID());
			boolean in = false;
			for (Container c : stores) {
				for (int i = 0; i < c.getContainerSize() && !in; i++) {
					if (c.getItem(i).isEmpty()) {
						c.setItem(i, m);
						in = true;
					}
				}
				if (in) {
					c.setChanged();
					break;
				}
			}
			if (!in) {
				left.add(s);
			}
		}
		if (!left.isEmpty()) {
			List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(KEPT, List.of()));
			kept.addAll(left);
			player.setAttached(KEPT, List.copyOf(kept));
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.8F, 0.8F);
		return took.size();
	}

	/** {@code player}'s things given back as they're let out (what's still in the chest: a break-out takes them back by hand). */
	static void giveBack(ServerLevel level, ServerPlayer player, @Nullable Faction f) {
		List<ItemStack> back = new ArrayList<>();
		if (f != null) {
			for (Container c : stores(level, f)) {
				for (int i = 0; i < c.getContainerSize(); i++) {
					if (mine(c.getItem(i), player.getUUID())) {
						back.add(unmarked(c.getItem(i)));
						c.setItem(i, ItemStack.EMPTY);
					}
				}
				c.setChanged();
			}
		}
		List<ItemStack> kept = player.getAttached(KEPT);
		if (kept != null) {
			back.addAll(kept);
			player.removeAttached(KEPT);
		}
		for (ItemStack s : back) {
			if (!player.getInventory().add(s)) {
				player.spawnAtLocation(level, s);
			}
		}
		if (!back.isEmpty()) {
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.gear_back").withStyle(ChatFormatting.GRAY));
		}
	}

	/** The coin of {@code player}'s in the evidence (in milli). */
	private static long keptCoin(ServerLevel level, ServerPlayer player, Faction f) {
		long sum = 0L;
		for (Container c : stores(level, f)) {
			for (int i = 0; i < c.getContainerSize(); i++) {
				if (mine(c.getItem(i), player.getUUID())) {
					sum += Coinage.held(c.getItem(i));
				}
			}
		}
		for (ItemStack s : player.getAttachedOrElse(KEPT, List.<ItemStack>of())) {
			sum += Coinage.held(s);
		}
		return sum;
	}

	/** Whether {@code player} can pay {@code milli}: from the purse, then from the coin taken off them. */
	private static boolean canPay(ServerLevel level, ServerPlayer player, Faction f, long milli) {
		return Money.count(player, f) + keptCoin(level, player, f) >= milli || player.hasInfiniteMaterials();
	}

	/** {@code player} pays {@code milli}: what's in their purse first, the rest from the coin taken off them (change goes back with it). */
	static boolean pay(ServerLevel level, ServerPlayer player, Faction f, long milli) {
		if (!canPay(level, player, f, milli)) {
			return false;
		}
		long left = milli - Money.chargeUpTo(player, f, milli);
		if (left <= 0L) {
			return true;
		}
		long took = 0L;
		for (Container c : stores(level, f)) {
			for (int i = 0; i < c.getContainerSize() && took < left; i++) {
				ItemStack s = c.getItem(i);
				if (mine(s, player.getUUID()) && Coinage.held(s) > 0L) {
					took += Coinage.held(s);
					c.setItem(i, ItemStack.EMPTY);
				}
			}
			c.setChanged();
		}
		if (took < left) {
			List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(KEPT, List.of()));
			for (Iterator<ItemStack> it = kept.iterator(); it.hasNext() && took < left;) {
				ItemStack s = it.next();
				if (Coinage.held(s) > 0L) {
					took += Coinage.held(s);
					it.remove();
				}
			}
			player.setAttached(KEPT, List.copyOf(kept));
		}
		if (took > left) {
			List<ItemStack> kept = new ArrayList<>(player.getAttachedOrElse(KEPT, List.of()));
			kept.addAll(Money.stacks(f, took - left));
			player.setAttached(KEPT, List.copyOf(kept));
		}
		return true;
	}

	/** Things a player took back from the chest by hand lose the chest's mark. */
	private static void unmarkCarried(ServerPlayer player) {
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack s = inv.getItem(i);
			if (!s.isEmpty() && s.has(DataComponents.CUSTOM_DATA) && mine(s, player.getUUID())) {
				inv.setItem(i, unmarked(s));
			}
		}
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!ESCORTS.isEmpty()) {
			for (Iterator<Escort> it = ESCORTS.values().iterator(); it.hasNext();) {
				if (!escort(level, it.next(), now)) {
					it.remove();
				}
			}
		}
		if (!HEARINGS.isEmpty()) {
			for (Iterator<Hearing> it = HEARINGS.values().iterator(); it.hasNext();) {
				Hearing h = it.next();
				if (!hear(level, h, now)) {
					it.remove();
					rulerDone(level, h.realm);
				}
			}
		}
		Stocks.tick(level, now);
		if (now % 20L != 0L) {
			return;
		}
		long clock = clock(server);
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Held held = player.getAttached(HELD);
			if (held == null) {
				if (now % 100L == 0L) {
					unmarkCarried(player);
				}
				if (!ESCORTS.containsKey(player.getUUID()) && !Busts.jailed(player) && player.level() == level && now % 40L == 0L) {
					catchWanted(level, player);
				}
				continue;
			}
			if (!Busts.jailed(player) && !HEARINGS.containsKey(player.getUUID()) && !Stocks.in(player)) {
				// out of the cell before the hearing: broken out (Busts let them know)
				player.removeAttached(HELD);
				continue;
			}
			if (!HEARINGS.containsKey(player.getUUID()) && clock >= held.hearing() && player.level() == level && player.isAlive()
				&& !Downed.isDowned(player)) {
				Faction f = Factions.get(server, held.realm());
				if (f == null) {
					player.removeAttached(HELD);
					player.removeAttached(Busts.JAILED);
					continue;
				}
				begin(level, player, f, now);
			}
		}
		if (now % 100L == 0L) {
			crooks(level, now, clock);
		}
	}

	/**
	 * A player wanted in a realm, with charges on its sheet and none of Busts' (those are caught there): downed by its guard,
	 * or yielding to one (sneaking, empty-handed), they're taken in.
	 */
	private static void catchWanted(ServerLevel level, ServerPlayer player) {
		if (!player.isShiftKeyDown()) {
			YIELDING.remove(player.getUUID());
		}
		Map<String, List<Charge>> sheet = player.getAttachedOrElse(SHEET, Map.of());
		if (sheet.isEmpty()) {
			return;
		}
		Map<String, String> busts = player.getAttachedOrElse(Busts.CHARGES, Map.of());
		for (String key : sheet.keySet()) {
			if (busts.containsKey(key)) {
				continue;
			}
			int realm;
			try {
				realm = Integer.parseInt(key);
			} catch (NumberFormatException e) {
				continue;
			}
			if (!Theft.wanted(player, realm)) {
				continue;
			}
			Faction f = Factions.get(level.getServer(), realm);
			if (f == null || f.type() == FactionType.BARBARIAN) {
				continue;
			}
			boolean downed = Downed.isDowned(player);
			boolean yielding = !downed && player.isShiftKeyDown() && player.getMainHandItem().isEmpty();
			if (!downed && !yielding || downed && Unmasking.awaits(player)) {
				// (masked: the guards see who it is first)
				continue;
			}
			List<Worker> near = Underworld.guards(level, f, player.getBoundingBox().inflate(downed ? 6.0 : 3.0));
			if (near.isEmpty()) {
				continue;
			}
			if (yielding) {
				// (held a moment, as Busts' yielding is: one look isn't giving yourself up)
				if (!YIELDING.remove(player.getUUID())) {
					YIELDING.add(player.getUUID());
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bust.yielding").withStyle(ChatFormatting.GRAY));
					return;
				}
				if (!Vows.allows(player, "yield")) {
					// (a pact that forbids it: refused, as Busts does)
					return;
				}
			}
			takeIn(level, player, f, near.getFirst().mob(), null, yielding);
			return;
		}
	}

	// ---- the walk in (h2) --------------------------------------------------------------------------------------------

	private static void untie(ServerPlayer player, Escort e) {
		if (e.carried) {
			if (PowersCompat.npcDragging(e.guard) == player) {
				PowersCompat.npcLetGo(e.guard);
			}
		} else {
			player.removeAttached(Lasso.HOLDER);
		}
	}

	/** One tick of a walk in; false when it's over. */
	private static boolean escort(ServerLevel level, Escort e, long now) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(e.player);
		Faction f = Factions.get(level.getServer(), e.realm);
		if (player == null || f == null || !player.isAlive()) {
			return false;
		}
		PathfinderMob guard = e.guard;
		if (!guard.isAlive() || guard.isRemoved() || Downed.isDowned(guard) || guard.level() != player.level()) {
			// the guard's down: the rope drops, and they're loose (and wanted again)
			untie(player, e);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.loose").withStyle(ChatFormatting.YELLOW));
			escaped(player, f);
			Theft.arrest(player, level, f, Theft.HUNT_TICKS);
			return false;
		}
		if (now > e.until || guard.position().distanceTo(Vec3.atBottomCenterOf(e.to)) <= ARRIVE) {
			untie(player, e);
			if (!e.to.equals(f.seat())) {
				level.playSound(null, e.to, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.8F, 1.0F);
			}
			put(level, player, f, guard);
			return false;
		}
		if (now % 10L == 0L) {
			double pace = player.distanceTo(guard) > 5.0 ? LEAD_SPEED * 0.6 : LEAD_SPEED;
			walk(guard, e.to, pace);
		}
		if (e.carried && PowersCompat.npcDragging(guard) != player) {
			// off the guard's shoulder
			if (!Downed.isDowned(player)) {
				// (Andy's carry pick c7) come round on the way: set down, roped, and led the rest of it
				e.carried = false;
				player.setAttached(Lasso.HOLDER, guard.getId());
				say(level, guard, "taken.came_round", Speech.RED);
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.hearing.came_round").withStyle(ChatFormatting.GRAY));
			} else if (now - PowersCompat.struggledFreeAt(player) <= STRUGGLED_TICKS) {
				// (Andy's carry pick c6) struggled off his shoulder: loose, and wanted for defying them
				say(level, guard, "taken.struggled", Speech.RED);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.struggled_free").withStyle(ChatFormatting.YELLOW));
				escaped(player, f);
				Theft.arrest(player, level, f, Theft.HUNT_TICKS);
				return false;
			} else if (!PowersCompat.npcLift(guard, player)) {
				// slipped off some other way (a ledge, a door) and can't be taken up again: straight in
				put(level, player, f, guard);
				return false;
			}
		}
		if (e.carried) {
			return true;
		}
		lead(level, player, guard, now);
		return true;
	}

	/** On a rope from {@code holder}: past its reach it draws taut and pulls them along; far past it, they're set by them. */
	private static void lead(ServerLevel level, ServerPlayer player, Entity holder, long now) {
		double over = player.distanceTo(holder) - LEAD_REACH;
		if (over > LEAD_SNAP) {
			Vec3 at = holder.position();
			player.teleportTo(level, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), false);
			player.setDeltaMovement(Vec3.ZERO);
			return;
		}
		if (over > 0.0) {
			Vec3 in = holder.position().subtract(player.position()).normalize();
			Vec3 v = Tug.motion(player);
			double toward = v.dot(in);
			if (toward < 0.0) {
				v = v.subtract(in.scale(toward));
			}
			player.setDeltaMovement(v.add(in.scale(Math.min(LEAD_PULL_MOST, over * LEAD_PULL))));
			player.needsSync = true;
			player.syncVelocity = true;
			if (now % 20L == 0L) {
				level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.4F, 0.8F);
			}
		}
	}

	private static void walk(PathfinderMob mob, BlockPos to, double pace) {
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, VILLAGER_SPEED, 1);
		} else {
			mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, pace);
		}
	}

	/** {@code player} got away from {@code f}'s custody: an escape on the record, and on the sheet. */
	static void escaped(ServerPlayer player, Faction f) {
		Map<String, Integer> escapes = new HashMap<>(player.getAttachedOrElse(ESCAPES, Map.of()));
		escapes.merge(Integer.toString(f.id()), 1, Integer::sum);
		player.setAttached(ESCAPES, Map.copyOf(escapes));
		note(player, f, "escape", MEDIUM, List.of(), true);
		player.removeAttached(HELD);
	}

	// ---- lying down to wait (h4) -------------------------------------------------------------------------------------

	/** {@code player} lies down on the straw while held: black for a moment, and the jailer comes now. False if they're not waiting. */
	static boolean rest(ServerPlayer player) {
		Held held = player.getAttached(HELD);
		if (held == null || !awaiting(player)) {
			return false;
		}
		MinecraftServer server = player.level().getServer();
		long soon = clock(server) + REST_SOON;
		if (held.hearing() > soon) {
			player.setAttached(HELD, new Held(held.realm(), soon, held.bribed()));
		}
		if (!PowersCompat.sceneOut(player, "message.jaymoskingdoms.hearing.rest", REST_OUT)) {
			player.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, REST_OUT, 0, false, false));
		}
		return true;
	}

	// ---- the hearing (h5, h9) ----------------------------------------------------------------------------------------

	/** {@code player}'s hearing begins: the jailer comes for them (a village's: brought up to the seat). */
	private static void begin(ServerLevel level, ServerPlayer player, Faction f, long now) {
		Hearing h = new Hearing(player.getUUID(), f.id());
		h.since = now;
		Gaols.Gaol g = Gaols.of(level, f);
		if (g.pit()) {
			// a village: up out of the pit to the seat, before whoever speaks for it
			Vec3 up = Speakeasy.release(level, f);
			player.teleportTo(level, up.x, up.y, up.z, Set.of(), player.getYRot(), 0.0F, false);
			h.spot = up;
			h.jailer = presider(level, f, player);
			h.ruler = h.jailer;
			h.stage = Stage.READ;
			h.next = now + LINE_TICKS;
		} else {
			h.jailer = Gaols.jailerOf(level, f);
			Busts.Jail jail = player.getAttached(Busts.JAILED);
			if (h.jailer != null && jail != null) {
				Gaols.At at = Gaols.cellAt(level, jail.cell());
				if (at != null) {
					walk(h.jailer, at.gaol().before(at.cell()), LEAD_SPEED);
				}
			} else {
				toRail(level, player, g, null);
				h.stage = Stage.READ;
				h.next = now + LINE_TICKS;
			}
			h.ruler = bringRuler(level, f, g);
		}
		HEARINGS.put(player.getUUID(), h);
		readCharges(level, player, f, h);
	}

	/** Whoever speaks for a village at a hearing: its ruler, else a guard near the seat; null if there's nobody. */
	private static @Nullable PathfinderMob presider(ServerLevel level, Faction f, ServerPlayer player) {
		PathfinderMob ruler = Rulers.of(level, f);
		if (ruler != null && Rulers.target(ruler) == null && ruler.distanceTo(player) < 48.0) {
			return ruler;
		}
		List<Worker> guards = Underworld.guards(level, f, new AABB(f.seat()).inflate(48.0));
		return guards.isEmpty() ? null : guards.getFirst().mob();
	}

	/** {@code f}'s ruler, come down to the bench for the hearing; null if he isn't about (the jailer reads it in his name). */
	private static @Nullable PathfinderMob bringRuler(ServerLevel level, Faction f, Gaols.Gaol g) {
		PathfinderMob ruler = Rulers.of(level, f);
		if (ruler == null || Rulers.target(ruler) != null || Downed.isDowned(ruler) || ruler.level() != level) {
			return null;
		}
		if (!RULER_WAS.containsKey(ruler.getUUID())) {
			RULER_WAS.put(ruler.getUUID(), new Bench(f.id(), ruler.position()));
		}
		Vec3 bench = Vec3.atBottomCenterOf(g.bench()).add(0.0, 0.5, 0.0);
		ruler.getNavigation().stop();
		ruler.teleportTo(bench.x, bench.y, bench.z);
		return ruler;
	}

	/** {@code realm}'s ruler, brought down to its bench, goes back to where he was (other realms' stay on theirs). */
	static void sendRulerBack(ServerLevel level, int realm) {
		for (Iterator<Map.Entry<UUID, Bench>> it = RULER_WAS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Bench> e = it.next();
			if (e.getValue().realm() != realm) {
				continue;
			}
			it.remove();
			if (level.getEntity(e.getKey()) instanceof Mob ruler && ruler.isAlive()) {
				Vec3 was = e.getValue().was();
				ruler.teleportTo(was.x, was.y, was.z);
			}
		}
	}

	/** A player's hearing in {@code realm} is over: its ruler goes back up, unless another player's or a crook's court is under way there. */
	private static void rulerDone(ServerLevel level, int realm) {
		if (HEARINGS.values().stream().noneMatch(o -> o.realm == realm) && !Arrests.inCourt(realm)) {
			sendRulerBack(level, realm);
		}
	}

	/** (From {@link Arrests}) a crook's hearing in {@code realm} is over: its ruler goes back up, unless a player's is under way there. */
	static void rulerFree(ServerLevel level, int realm) {
		if (HEARINGS.values().stream().noneMatch(o -> o.realm == realm)) {
			sendRulerBack(level, realm);
		}
	}

	/** {@code player} stood at the rail (by {@code jailer}, if there is one). */
	private static void toRail(ServerLevel level, ServerPlayer player, Gaols.Gaol g, @Nullable PathfinderMob jailer) {
		Vec3 rail = Vec3.atBottomCenterOf(g.rail());
		player.teleportTo(level, rail.x, rail.y, rail.z, Set.of(), 180.0F, 0.0F, false);
		if (jailer != null) {
			Vec3 dock = Vec3.atBottomCenterOf(g.dock());
			jailer.getNavigation().stop();
			jailer.teleportTo(dock.x, dock.y, dock.z);
		}
	}

	/** The charges read: each with its witness, or dropped for want of one. */
	private static void readCharges(ServerLevel level, ServerPlayer player, Faction f, Hearing h) {
		h.charges.clear();
		h.standing.clear();
		for (Charge c : sheet(player, f)) {
			h.charges.add(c);
			h.standing.add(c.evidence() || speaker(level, f, c, player.getUUID()) != null);
		}
	}

	/** One tick of a hearing; false when it's over. */
	private static boolean hear(ServerLevel level, Hearing h, long now) {
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(h.player);
		Faction f = Factions.get(level.getServer(), h.realm);
		if (player == null || f == null || !player.isAlive() || player.level() != level) {
			return false;
		}
		Gaols.Gaol g = Gaols.known(level.getServer(), f.id());
		if (g == null) {
			return false;
		}
		holdStill(level, h, player, g);
		switch (h.stage) {
			case FETCH -> {
				Busts.Jail jail = player.getAttached(Busts.JAILED);
				Gaols.At at = jail == null ? null : Gaols.cellAt(level, jail.cell());
				if (h.jailer == null || !h.jailer.isAlive() || at == null) {
					toRail(level, player, g, h.jailer);
					h.stage = Stage.READ;
					h.next = now + LINE_TICKS;
					return true;
				}
				BlockPos before = at.gaol().before(at.cell());
				if (h.jailer.position().distanceTo(Vec3.atBottomCenterOf(before)) <= 2.2 || now - h.since > FETCH_TICKS) {
					Gaols.open(level, jail.cell());
					say(level, h.jailer, "fetch", Speech.WHITE);
					player.setAttached(Lasso.HOLDER, h.jailer.getId());
					h.stage = Stage.LEAD;
					h.since = now;
				} else if (now % 10L == 0L) {
					walk(h.jailer, before, LEAD_SPEED);
				}
			}
			case LEAD -> {
				if (h.jailer == null || !h.jailer.isAlive()) {
					player.removeAttached(Lasso.HOLDER);
					toRail(level, player, g, null);
					h.stage = Stage.READ;
					h.next = now + LINE_TICKS;
					return true;
				}
				lead(level, player, h.jailer, now);
				if (h.jailer.position().distanceTo(Vec3.atBottomCenterOf(g.dock())) <= 2.0 && player.position().distanceTo(Vec3.atBottomCenterOf(g.rail())) <= 2.5
					|| now - h.since > FETCH_TICKS) {
					player.removeAttached(Lasso.HOLDER);
					toRail(level, player, g, h.jailer);
					h.stage = Stage.READ;
					h.next = now + LINE_TICKS;
				} else if (now % 10L == 0L) {
					walk(h.jailer, g.dock(), LEAD_SPEED * 0.8);
				}
			}
			case READ -> {
				if (now < h.next) {
					return true;
				}
				h.next = now + LINE_TICKS;
				read(level, player, f, g, h);
			}
			case PAPER -> {
				if (now >= h.next) {
					// no choice within the minute: all the lashes
					choose(level, player, f, g, h, LASHES);
				}
			}
			case PUNISH -> {
				if (now >= h.next) {
					return punish(level, player, f, g, h, now);
				}
			}
			case DONE -> {
				return false;
			}
		}
		return true;
	}

	/** At the rail: they stay there, and the bench and the jailer look at them. */
	private static void holdStill(ServerLevel level, Hearing h, ServerPlayer player, Gaols.Gaol g) {
		if (h.stage != Stage.FETCH && h.stage != Stage.LEAD && h.stage != Stage.DONE && !Stocks.in(player)) {
			Vec3 at = h.spot != null ? h.spot : Vec3.atBottomCenterOf(g.rail());
			if (player.position().distanceTo(at) > 1.5) {
				// (bound, and the jailer's hand on them: they don't walk off)
				player.teleportTo(level, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), false);
				player.setDeltaMovement(Vec3.ZERO);
			}
		}
		if (h.ruler != null && h.ruler.isAlive()) {
			h.ruler.getNavigation().stop();
			h.ruler.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
		if (h.stage != Stage.FETCH && h.stage != Stage.LEAD && h.jailer != null && h.jailer.isAlive()) {
			h.jailer.getNavigation().stop();
			h.jailer.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
	}

	/** The next line of the hearing: who it is, each charge, then the verdict. */
	private static void read(ServerLevel level, ServerPlayer player, Faction f, Gaols.Gaol g, Hearing h) {
		PathfinderMob reader = h.jailer != null && h.jailer.isAlive() ? h.jailer : h.ruler;
		PathfinderMob bench = h.ruler != null && h.ruler.isAlive() ? h.ruler : reader;
		if (h.line == 0) {
			Truth.court(level, player.position());
			say(level, reader, h.ruler != null && h.ruler != h.jailer ? "present" : "present.name", Speech.YELLOW, Post.nameOf(player), h.charges.size(), f.name());
			h.line++;
			return;
		}
		int i = h.line - 1;
		if (i < h.charges.size()) {
			Charge c = h.charges.get(i);
			if (!h.standing.get(i)) {
				say(level, bench, "dropped", Speech.GOLD, crime(c.cry()));
			} else if (c.evidence()) {
				say(level, reader, "evidence", Speech.YELLOW, crime(c.cry()), times(c.count()));
			} else {
				String w = speaker(level, f, c, player.getUUID());
				Entity who = w == null ? null : level.getEntity(UUID.fromString(w));
				Component name = who != null ? who.getDisplayName() : Component.translatable("hearing.jaymoskingdoms.someone");
				say(level, reader, "witness", Speech.YELLOW, crime(c.cry()), times(c.count()), name);
				if (who instanceof Mob m && m.distanceTo(player) < SPEECH) {
					say(level, m, "swears", Speech.WHITE);
				}
			}
			h.line++;
			return;
		}
		Verdict v = verdict(level, player, f, g, h);
		h.verdict = v;
		if (v == null) {
			// nothing stands: they walk free
			say(level, bench, "acquit", Speech.GOLD);
			TownCrier.verdict(level, f, player, crime(h.charges.isEmpty() ? "defiance" : h.charges.getFirst().cry()), "pardon");
			clearSheet(player, f);
			free(level, player, f, g);
			h.stage = Stage.DONE;
			return;
		}
		say(level, bench, v.block ? "verdict.block" : v.banish ? "verdict.banish" : v.days > 0 ? "verdict.cells" : "verdict.lashes", Speech.RED,
			v.lashes, v.days);
		h.stage = Stage.PAPER;
		h.next = level.getGameTime() + PAPER_TICKS;
		sendPaper(level, player, f, h, v);
	}

	/** What the court gives {@code player} for what stands; null if nothing stands. */
	private static @Nullable Verdict verdict(ServerLevel level, ServerPlayer player, Faction f, Gaols.Gaol g, Hearing h) {
		Verdict v = new Verdict();
		int murders = 0, best = -1;
		for (int i = 0; i < h.charges.size(); i++) {
			if (!h.standing.get(i)) {
				continue;
			}
			Charge c = h.charges.get(i);
			v.points += c.weight() * c.count();
			if (c.cry().equals("murder")) {
				murders += c.count();
			}
			if (c.weight() * c.count() > best) {
				best = c.weight() * c.count();
				v.main = c.cry();
			}
		}
		if (v.points <= 0) {
			return null;
		}
		String key = Integer.toString(f.id());
		int record = player.getAttachedOrElse(Busts.OFFENCES, Map.<String, Integer>of()).getOrDefault(key, 0);
		int escapes = player.getAttachedOrElse(ESCAPES, Map.<String, Integer>of()).getOrDefault(key, 0);
		boolean noble = NobleTyrants.law(level.getServer(), f) != null;
		Tempers.Temper temper = noble ? Tempers.Temper.NOBLE_TYRANT : Tempers.of(f);
		int lean = Arrests.TEMPER_LEAN[temper == null ? Arrests.TEMPER_LEAN.length - 1 : temper.ordinal()];
		v.village = g.pit();
		// (Andy's pick b7) someone of standing spoke for them before the court: lighter all round
		int spoken = Breakouts.spokenFor(player, f);
		v.lashes = Math.clamp(v.points * LASHES_PER_POINT + record * 2 + lean / 5 - spoken * LASHES_PER_POINT, LASHES_LEAST, LASHES_MOST);
		v.fine = Money.worth(FINE_PER_POINT * Math.max(1, v.points + record - spoken));
		int heavy = v.points + record - spoken;
		v.days = heavy >= DAYS_FROM ? Math.min(DAYS_MOST, (heavy - DAYS_FROM) / 2 + 1) : 0;
		v.banish = heavy >= BANISH_FROM || record >= BANISH_RECORD;
		v.block = !v.village && (murders >= BLOCK_MURDERS || escapes >= BLOCK_ESCAPES);
		return v;
	}

	private static void sendPaper(ServerLevel level, ServerPlayer player, Faction f, Hearing h, Verdict v) {
		List<Line> lines = new ArrayList<>();
		for (int i = 0; i < h.charges.size(); i++) {
			Charge c = h.charges.get(i);
			lines.add(new Line(c.cry(), c.count(), c.evidence() || !c.witnesses().isEmpty(), !h.standing.get(i)));
		}
		Component ruler = h.ruler != null && h.ruler != h.jailer ? h.ruler.getDisplayName()
			: Component.translatable("hearing.jaymoskingdoms.in_the_name", f.name());
		long bribe = v.fine * BRIBE_TIMES;
		int seconds = (int) Math.max(0L, (h.next - level.getGameTime()) / 20L);
		ServerPlayNetworking.send(player, new Paper(Component.literal(f.name()), ruler, lines, Money.text(f, v.fine), v.lashes, half(v.lashes), v.days, v.banish, v.block,
			canPay(level, player, f, v.fine), Money.text(f, bribe), !v.block && !h.bribeTried, v.village, seconds));
	}

	private static int half(int lashes) {
		return Math.max(1, lashes / 2);
	}

	/** The paper's answer, from the client. */
	private static void answered(ServerPlayer player, int choice) {
		Hearing h = HEARINGS.get(player.getUUID());
		if (h == null || h.stage != Stage.PAPER) {
			return;
		}
		ServerLevel level = Factions.level(player.level().getServer());
		Faction f = Factions.get(level.getServer(), h.realm);
		Gaols.Gaol g = f == null ? null : Gaols.known(level.getServer(), f.id());
		if (f != null && g != null) {
			choose(level, player, f, g, h, choice);
		}
	}

	/** {@code choice} made (or the minute run out): the fine and half, all the lashes, or the bribe. */
	private static void choose(ServerLevel level, ServerPlayer player, Faction f, Gaols.Gaol g, Hearing h, int choice) {
		Verdict v = h.verdict;
		if (v == null) {
			return;
		}
		PathfinderMob bench = h.ruler != null && h.ruler.isAlive() ? h.ruler : h.jailer;
		h.lashesLeft = v.block ? 0 : v.lashes;
		if (choice == BRIBE && !v.block && !h.bribeTried) {
			h.bribeTried = true;
			if (unbribable(level.getServer(), f)) {
				// (h7) a noble's court can't be bought: one more charge, and the paper again without the bribe
				say(level, bench, "bribe.court_refused", Speech.RED);
				v.lashes = Math.min(LASHES_MOST, v.lashes + MEDIUM * LASHES_PER_POINT);
				v.fine += Money.worth(FINE_PER_POINT * MEDIUM);
				h.next = level.getGameTime() + PAPER_TICKS;
				sendPaper(level, player, f, h, v);
				return;
			}
			if (pay(level, player, f, v.fine * BRIBE_TIMES)) {
				say(level, bench, "bribe.court_taken", Speech.YELLOW);
				h.lashesLeft = 0;
			} else {
				// (not enough: the lashes after all)
				say(level, bench, "bribe.court_short", Speech.WHITE);
			}
		} else if (choice == PAY && !v.block) {
			if (pay(level, player, f, v.fine)) {
				h.lashesLeft = half(v.lashes);
				player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.paid", Money.textPaid(f, v.fine)).withStyle(ChatFormatting.YELLOW));
			}
		}
		h.lashesGiven = 0;
		h.stage = Stage.PUNISH;
		h.next = level.getGameTime() + 20L;
		if (v.village && h.lashesLeft > 0) {
			// a village: the stocks on the green, a minute for every five lashes
			int minutes = Math.max(1, h.lashesLeft / LASHES_A_MINUTE);
			h.lashesLeft = 0;
			Stocks.put(level, player, f, minutes * 1200L);
		}
	}

	/** The sentence carried out: lashes one by one, then the rest. False when it's all done. */
	private static boolean punish(ServerLevel level, ServerPlayer player, Faction f, Gaols.Gaol g, Hearing h, long now) {
		Verdict v = h.verdict;
		if (v == null) {
			return false;
		}
		if (Stocks.in(player)) {
			h.next = now + 20L;
			return true;
		}
		if (h.lashesLeft > 0) {
			if (Downed.isDowned(player)) {
				h.next = now + 40L;
				return true;
			}
			PathfinderMob by = h.jailer != null && h.jailer.isAlive() ? h.jailer : null;
			if (by != null) {
				// (Andy's pick w1) the court's whip, off the guard-room wall
				CourtWhips.take(level, by, g);
			}
			lash(level, player, by);
			h.lashesLeft--;
			h.lashesGiven++;
			h.next = now + LASH_GAP;
			if (h.lashesLeft == 0) {
				lashed(level, player, h.lashesGiven);
				if (by != null) {
					CourtWhips.putBack(level, by);
				}
			}
			return true;
		}
		finish(level, player, f, g, h, v);
		return false;
	}

	/** One lash of the whip ({@link CourtWhips}: the arm over, the crack, the flinch): it hurts, never past {@link #LASH_SPARES}. */
	static void lash(ServerLevel level, LivingEntity body, @Nullable LivingEntity by) {
		CourtWhips.lash(level, by, body);
		if (body.getHealth() > LASH_SPARES) {
			body.hurtServer(level, by != null ? level.damageSources().mobAttack(by) : level.damageSources().generic(), LASH_HURT);
		}
		CourtWhips.flinch(body, by);
	}

	/** After {@code lashes}: slow and weak a while, and welts on the back until they heal (h8). */
	static void lashed(ServerLevel level, ServerPlayer player, int lashes) {
		int ticks = Math.max(1, lashes / LASHES_A_MINUTE) * 1200;
		player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ticks, 0));
		player.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, ticks, 0));
		long heal = level.getGameTime() + Math.max(WELT_LEAST, lashes * WELT_PER_LASH);
		Long was = player.getAttached(WELTS);
		player.setAttached(WELTS, was == null ? heal : Math.max(was, heal));
	}

	/** The rest of the sentence: back to the cells for days, banished, the block, or let go; the crier cries it. */
	private static void finish(ServerLevel level, ServerPlayer player, Faction f, Gaols.Gaol g, Hearing h, Verdict v) {
		String key = Integer.toString(f.id());
		Map<String, Integer> record = new HashMap<>(player.getAttachedOrElse(Busts.OFFENCES, Map.of()));
		record.merge(key, 1, Integer::sum);
		player.setAttached(Busts.OFFENCES, Map.copyOf(record));
		clearSheet(player, f);
		Component name = Post.nameOf(player);
		PathfinderMob by = h.jailer != null && h.jailer.isAlive() ? h.jailer : h.ruler;
		if (!v.block) {
			// (Andy's Kingdom Come pick w5) the third sentence in a realm: the brand
			Brands.sentenced(level, player, f, record.get(key), by);
		}
		if (v.block) {
			// (h10) only after the hearing, and down first (Andy's ruling: decapitations only ever on the downed)
			TownCrier.verdict(level, f, player, crime(v.main), "execute");
			Post.news(level.getServer(), Component.translatable("news.jaymoskingdoms.underworld.executed", name, f.name()));
			player.removeAttached(HELD);
			player.removeAttached(Busts.JAILED);
			PowersCompat.knockOut(level, player, 200);
			if (by != null) {
				by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			if (Downed.isDowned(player)) {
				player.addTag(Arrests.HEADLESS_TAG);
				Busts.behead(player);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.NEUTRAL, 1.0F, 0.8F);
			player.kill(level);
			return;
		}
		if (v.banish) {
			TownCrier.verdict(level, f, player, crime(v.main), "exile");
			free(level, player, f, g);
			Banishments.banish(level, player, f, by);
			return;
		}
		if (v.days > 0) {
			TownCrier.verdict(level, f, player, crime(v.main), "jail");
			Post.news(level.getServer(), Component.translatable("news.jaymoskingdoms.underworld.jailed", name, f.name()));
			player.removeAttached(HELD);
			BlockPos stand = Gaols.lockUp(level, f, player, null);
			player.setAttached(Busts.JAILED, new Busts.Jail(f.id(), stand, level.getGameTime() + v.days * 24000L));
			Vec3 c = Vec3.atBottomCenterOf(stand);
			player.teleportTo(level, c.x, c.y, c.z, Set.of(), player.getYRot(), 0.0F, false);
			level.playSound(null, c.x, c.y, c.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.7F);
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.days", v.days, f.name()).withStyle(ChatFormatting.RED));
			return;
		}
		TownCrier.verdict(level, f, player, crime(v.main), "flog");
		free(level, player, f, g);
	}

	/** Let go: their things back, out of the cells (the court room's stair is behind them; a village's seat is where they stand). */
	private static void free(ServerLevel level, ServerPlayer player, Faction f, Gaols.Gaol g) {
		player.removeAttached(HELD);
		Breakouts.heard(player, f);
		player.removeAttached(Busts.JAILED);
		player.removeAttached(Lasso.HOLDER);
		giveBack(level, player, f);
		Deeds.done(player, "cells.served");
		player.sendSystemMessage(Component.translatable(g.pit() ? "message.jaymoskingdoms.hearing.free.village" : "message.jaymoskingdoms.hearing.free",
			f.name()).withStyle(ChatFormatting.YELLOW));
		if (!g.pit()) {
			// (Andy's pick j2) the stair door is the jailer's: he sees them up and out
			Gaols.release(level, f, player);
		}
	}

	// ---- crooks held (h1) --------------------------------------------------------------------------------------------

	/** Where {@code realm}'s held crooks stand (to share the cells out), leaving out {@code except}. */
	static List<BlockPos> crookCells(MinecraftServer server, int realm, UUID except) {
		List<BlockPos> out = new ArrayList<>();
		for (Map.Entry<String, Crook> e : Factions.level(server).getAttachedOrElse(CROOKS, Map.<String, Crook>of()).entrySet()) {
			if (e.getValue().realm() == realm && !e.getKey().equals(except.toString())) {
				out.add(e.getValue().cell());
			}
		}
		return out;
	}

	/** The crook held as {@code id}, or null. */
	static @Nullable Crook crook(MinecraftServer server, UUID id) {
		return Factions.level(server).getAttachedOrElse(CROOKS, Map.<String, Crook>of()).get(id.toString());
	}

	/** Every crook held, by UUID. */
	static Map<String, Crook> crooks(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(CROOKS, Map.of());
	}

	/** (From {@link Breakouts}) {@code id} is no longer held: let out of a cell where they stand (a door opened, their fine paid). */
	static void letGo(MinecraftServer server, UUID id) {
		putCrook(server, id, null);
	}

	/** {@code id}'s record weighs {@code by} lighter at their hearing (a cellmate who told on a plot, {@link CellTalk}). */
	static void lighten(MinecraftServer server, UUID id, int by) {
		Crook c = crook(server, id);
		if (c != null) {
			putCrook(server, id, new Crook(c.realm(), c.crime(), Math.max(0, c.notoriety() - by), c.hearing(), c.bringer(), c.fixed(), c.cell(), c.until()));
		}
	}

	private static void putCrook(MinecraftServer server, UUID id, @Nullable Crook c) {
		ServerLevel overworld = Factions.level(server);
		Map<String, Crook> all = new HashMap<>(overworld.getAttachedOrElse(CROOKS, Map.of()));
		if (c == null) {
			all.remove(id.toString());
		} else {
			all.put(id.toString(), c);
		}
		overworld.setAttached(CROOKS, all);
	}

	/** Whether {@code e} is a crook held in the cells. */
	static boolean heldCrook(Entity e) {
		return e.level() instanceof ServerLevel level && Factions.level(level.getServer()).getAttachedOrElse(CROOKS, Map.<String, Crook>of())
			.containsKey(e.getUUID().toString());
	}

	/**
	 * (From {@link Arrests}) {@code crook}, walked to the trapdoor (or to a village's seat) for {@code crime}, is shut in a cell
	 * for the next hearing ({@code fixed}: a sentence already decided).
	 */
	static void holdCrook(ServerLevel level, PathfinderMob crook, Faction f, String crime, int notoriety, @Nullable UUID bringer, @Nullable String fixed) {
		BlockPos stand = Gaols.lockUpMob(level, f, crook);
		Vec3 c = Vec3.atBottomCenterOf(stand);
		crook.getNavigation().stop();
		crook.teleportTo(c.x, c.y, c.z);
		crook.setPersistenceRequired();
		level.playSound(null, c.x, c.y, c.z, SoundEvents.IRON_DOOR_CLOSE, SoundSource.NEUTRAL, 1.0F, 0.7F);
		putCrook(level.getServer(), crook.getUUID(), new Crook(f.id(), crime, notoriety, hearingAt(level.getServer(), level.getRandom()),
			Optional.ofNullable(bringer), Optional.ofNullable(fixed), stand, 0L));
		// (Andy's pick b6) some held are held wrongly: the real thief, or a witness who lied, walks free in the town
		JailQuests.held(level, crook, f, crime, bringer);
	}

	/** (From {@link Arrests#punish}) {@code crook} is put in the cells: back in one, for {@link #CROOK_DAYS} days. */
	static void serveCrook(ServerLevel level, PathfinderMob crook, Faction f, String crime) {
		BlockPos stand = Gaols.lockUpMob(level, f, crook);
		Vec3 c = Vec3.atBottomCenterOf(stand);
		crook.getNavigation().stop();
		crook.teleportTo(c.x, c.y, c.z);
		crook.setPersistenceRequired();
		putCrook(level.getServer(), crook.getUUID(), new Crook(f.id(), crime, 0, 0L, Optional.empty(), Optional.empty(), stand,
			level.getGameTime() + CROOK_DAYS * 24000L));
	}

	/**
	 * (FieldRansoms, Andy's field-battle pick a3) {@code knight}, taken in a field battle, shut in one of {@code f}'s cells
	 * for ransom: {@code price} (in the crook's notoriety's place) until {@code due}, when their own realm pays it if it can.
	 */
	static void holdRansom(ServerLevel level, PathfinderMob knight, Faction f, int price, long due) {
		BlockPos stand = Gaols.lockUpMob(level, f, knight);
		Vec3 c = Vec3.atBottomCenterOf(stand);
		knight.getNavigation().stop();
		knight.teleportTo(c.x, c.y, c.z);
		knight.setPersistenceRequired();
		putCrook(level.getServer(), knight.getUUID(), new Crook(f.id(), FieldRansoms.CRIME, price, 0L, Optional.empty(), Optional.empty(), stand, due));
	}

	/** (FieldRansoms) {@code id}, held for ransom, kept another while: until {@code due}. */
	static void ransomDue(MinecraftServer server, UUID id, long due) {
		Crook c = crook(server, id);
		if (c != null) {
			putCrook(server, id, new Crook(c.realm(), c.crime(), c.notoriety(), c.hearing(), c.bringer(), c.fixed(), c.cell(), due));
		}
	}

	/** {@code crook} goes up out of the cells (pardoned, sent into exile, or let out): set down by the trapdoor (or the seat). */
	static void upTheStair(ServerLevel level, PathfinderMob crook, Faction f) {
		BlockPos door = door(level, f);
		Vec3 out = door.equals(f.seat()) ? Speakeasy.release(level, f) : Vec3.atBottomCenterOf(door);
		crook.getNavigation().stop();
		crook.teleportTo(out.x, out.y, out.z);
		putCrook(level.getServer(), crook.getUUID(), null);
	}

	/** Held crooks: heard when their hearing comes, let out when their days are up. */
	private static void crooks(ServerLevel level, long now, long clock) {
		Map<String, Crook> all = Factions.level(level.getServer()).getAttachedOrElse(CROOKS, Map.of());
		if (all.isEmpty()) {
			return;
		}
		for (Map.Entry<String, Crook> e : Map.copyOf(all).entrySet()) {
			Crook c = e.getValue();
			UUID id;
			try {
				id = UUID.fromString(e.getKey());
			} catch (IllegalArgumentException ex) {
				putCrook(level.getServer(), UUID.randomUUID(), null);
				continue;
			}
			Entity entity = level.getEntity(id);
			Faction f = Factions.get(level.getServer(), c.realm());
			if (f == null) {
				putCrook(level.getServer(), id, null);
				continue;
			}
			if (!(entity instanceof PathfinderMob crook)) {
				continue;
			}
			if (!crook.isAlive()) {
				putCrook(level.getServer(), id, null);
				continue;
			}
			if (Arrests.held(crook)) {
				continue;
			}
			if (FieldRansoms.CRIME.equals(c.crime())) {
				// (Andy's field-battle pick a3) a knight held for ransom: kept till it's paid
				FieldRansoms.held(level, crook, f, c, now);
				continue;
			}
			if (c.until() > 0L) {
				if (now >= c.until()) {
					// their days are up: let out, up the stair
					Speech.say(level, crook, Component.translatable("hearing.jaymoskingdoms.crook_out." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH);
					upTheStair(level, crook, f);
				} else if (crook.position().distanceTo(Vec3.atBottomCenterOf(c.cell())) > 4.0) {
					// (wandered out of a door left open: back in)
					Vec3 at = Vec3.atBottomCenterOf(c.cell());
					crook.teleportTo(at.x, at.y, at.z);
				}
				continue;
			}
			if (clock < c.hearing()) {
				if (crook.position().distanceTo(Vec3.atBottomCenterOf(c.cell())) > 4.0) {
					Vec3 at = Vec3.atBottomCenterOf(c.cell());
					crook.teleportTo(at.x, at.y, at.z);
				}
				continue;
			}
			hearCrook(level, crook, f, c);
		}
	}

	/** {@code crook}'s hearing: brought before the bench (a village's seat) and heard as the guards' audiences are. */
	private static void hearCrook(ServerLevel level, PathfinderMob crook, Faction f, Crook held) {
		Gaols.Gaol g = Gaols.of(level, f);
		putCrook(level.getServer(), crook.getUUID(), null);
		// (Andy's pick b7) someone of standing spoke for them: their record weighs less
		int spoken = Breakouts.spokenFor(level.getServer(), crook.getUUID());
		Crook c = new Crook(held.realm(), held.crime(), Math.max(0, held.notoriety() - spoken), held.hearing(), held.bringer(), held.fixed(), held.cell(),
			held.until());
		if (g.pit()) {
			List<Worker> guards = Underworld.guards(level, f, new AABB(f.seat()).inflate(48.0));
			Vec3 up = Speakeasy.release(level, f);
			crook.teleportTo(up.x, up.y, up.z);
			if (guards.isEmpty()) {
				// nobody to hear it: let go
				return;
			}
			Arrests.hear(level, crook, guards.getFirst().mob(), f, c.crime(), c.notoriety(), c.bringer().orElse(null), c.fixed().orElse(null), false);
			return;
		}
		PathfinderMob jailer = Gaols.jailerOf(level, f);
		if (jailer == null) {
			List<Worker> guards = Underworld.guards(level, f, new AABB(f.seat()).inflate(64.0));
			jailer = guards.isEmpty() ? null : guards.getFirst().mob();
		}
		if (jailer == null) {
			// nobody to take them up: heard at the next hearing
			putCrook(level.getServer(), crook.getUUID(), new Crook(c.realm(), c.crime(), c.notoriety(), hearingAt(level.getServer(), level.getRandom()) + 24000L,
				c.bringer(), c.fixed(), c.cell(), 0L));
			return;
		}
		Vec3 rail = Vec3.atBottomCenterOf(g.rail()), dock = Vec3.atBottomCenterOf(g.dock());
		crook.getNavigation().stop();
		crook.teleportTo(rail.x, rail.y, rail.z);
		jailer.getNavigation().stop();
		jailer.teleportTo(dock.x, dock.y, dock.z);
		bringRuler(level, f, g);
		Arrests.hear(level, crook, jailer, f, c.crime(), c.notoriety(), c.bringer().orElse(null), c.fixed().orElse(null), true);
	}

	// ---- the stocks' rotten food (Stocks) ------------------------------------------------------------------------------

	/** {@code by} throws something rotten at {@code at} in the stocks. */
	static void pelt(ServerLevel level, Villager by, ServerPlayer at) {
		Snowball ball = new Snowball(level, by, new ItemStack(level.getRandom().nextBoolean() ? Items.ROTTEN_FLESH : Items.POISONOUS_POTATO));
		Vec3 to = at.position().add(0.0, at.getBbHeight() * 0.8, 0.0);
		double dx = to.x - by.getX(), dz = to.z - by.getZ(), dy = to.y - ball.getY();
		double flat = Math.sqrt(dx * dx + dz * dz);
		ball.shoot(dx, dy + flat * 0.2, dz, 0.9F, 4.0F);
		by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.NEUTRAL, 0.6F, 0.6F);
		level.addFreshEntity(ball);
	}

	/** The stocks' frame by a village's seat: two posts and a beam over the head, put up once. */
	static void frame(ServerLevel level, BlockPos at) {
		BlockState post = Blocks.OAK_FENCE.defaultBlockState();
		for (BlockPos p : new BlockPos[] {at.west(), at.east()}) {
			for (int y = 0; y < 2; y++) {
				if (level.getBlockState(p.above(y)).canBeReplaced()) {
					level.setBlockAndUpdate(p.above(y), post);
				}
			}
		}
		BlockState beam = Blocks.OAK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM);
		for (BlockPos p : new BlockPos[] {at.west().above(2), at.above(2), at.east().above(2)}) {
			if (level.getBlockState(p).canBeReplaced()) {
				level.setBlockAndUpdate(p, beam);
			}
		}
	}

	// ---- a charge withdrawn (hit-back pick a5) ------------------------------------------------------------------------

	/**
	 * (From {@link Retaliation}) One count of {@code cry} against {@code player} in {@code f} is withdrawn: the one they struck
	 * had it coming. With nothing else on {@code f}'s sheet, a guard walking or carrying them in lets them go where they are,
	 * and one held for a hearing is heard at once (the court finds nothing stands, and they walk free).
	 */
	static void pardon(ServerLevel level, ServerPlayer player, Faction f, String cry) {
		Map<String, List<Charge>> all = new HashMap<>(player.getAttachedOrElse(SHEET, Map.of()));
		String key = Integer.toString(f.id());
		List<Charge> list = new ArrayList<>(all.getOrDefault(key, List.of()));
		for (int i = 0; i < list.size(); i++) {
			Charge c = list.get(i);
			if (c.cry().equals(cry)) {
				if (c.count() > 1) {
					list.set(i, new Charge(c.cry(), c.count() - 1, c.witnesses(), c.evidence(), c.weight(), c.last()));
				} else {
					list.remove(i);
				}
				break;
			}
		}
		if (list.isEmpty()) {
			all.remove(key);
		} else {
			all.put(key, List.copyOf(list));
		}
		player.setAttached(SHEET, Map.copyOf(all));
		if (!list.isEmpty()) {
			return;
		}
		Escort e = ESCORTS.get(player.getUUID());
		if (e != null && e.realm == f.id()) {
			ESCORTS.remove(player.getUUID());
			untie(player, e);
			e.guard.getNavigation().stop();
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.pardoned.walk", f.name()).withStyle(ChatFormatting.YELLOW));
			return;
		}
		Held h = player.getAttached(HELD);
		if (h != null && h.realm() == f.id() && !HEARINGS.containsKey(player.getUUID())) {
			player.setAttached(HELD, new Held(h.realm(), clock(level.getServer()), h.bribed()));
			player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.hearing.pardoned.held", f.name()).withStyle(ChatFormatting.YELLOW));
		}
	}
}
