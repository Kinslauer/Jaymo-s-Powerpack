package com.jaymoskingdoms;

import de.immersivehairgrowth.data.HairAppearance;
import de.immersivehairgrowth.data.HairState;
import de.immersivehairgrowth.network.SyncAppearanceS2C;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Hair Growth (Mellowitsch, MIT; Andy, 2026-12-04: "put immersive hair growth in"), run from our own hair
 * ({@link HairGrowth}). Its 3D hair is drawn on everyone with an MCA look, villagers and players alike, in place of MCA's
 * hair layers: their length, tie and comb style as {@link HairGrowth.State} keeps them, in their hair's colour as MCA has
 * it (genes, an elder's grey, a tailor's dye). Its own growth, first-join menu, key, items and hair spray are off
 * ({@code mixin/ihg}): our hair grows, our tools cut, tie and comb it, and our 3D hair editor opens only from the Hair page
 * of MCA's creator and in a tailor's chair, where what is picked comes here ({@link #apply}). A player who picks one of
 * MCA's own styles wears MCA's flat hair instead ({@link Kind}, {@link HairGrowth#threeD}) until they press Done there.
 * <p>
 * Its lengths run 0 (bald) to 8 (extra long) ({@link HairGrowth#looksLength}); its ties are one or two tails or buns,
 * worn at the top, middle or bottom of the head ({@link #tieShape}). Its hair type (straight, wavy, afro) is picked by
 * each person's UUID unless they chose one in the creator. Only loaded with Immersive Hair Growth and MCA.
 */
public final class HairLooks {
	/** What Immersive Hair Growth's editor may change, while one of our screens of it is open (client side; else its own rule). */
	public static volatile HairState.@Nullable Perms screenPerms;
	/** What each person was last sent as (so nothing is sent twice). */
	private static final Map<UUID, HairAppearance> SENT = new ConcurrentHashMap<>();
	/** Whether each person was last sent as wearing MCA's own hair. */
	private static final Map<UUID, Boolean> SENT_CLASSIC = new ConcurrentHashMap<>();

	private HairLooks() {
	}

	/**
	 * Which hair {@code who} wears (Andy, 2026-12-10: "players should also still be able to choose the default hair options"):
	 * MCA's own flat hair ({@code classic}), drawn by MCA with no 3D hair over it, or the 3D hair. Sent with each look.
	 */
	public record Kind(UUID who, boolean classic) implements CustomPacketPayload {
		public static final Type<Kind> TYPE = new Type<>(JaymosKingdoms.id("hair_kind"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Kind> CODEC = StreamCodec.composite(UUIDUtil.STREAM_CODEC, Kind::who,
			ByteBufCodecs.BOOL, Kind::classic, Kind::new);

		@Override
		public Type<Kind> type() {
			return TYPE;
		}
	}

	/** You picked one of MCA's own styles for yourself (in the creator, a comb's or the tailor's editor): MCA's flat hair is yours now. */
	public record GoClassic() implements CustomPacketPayload {
		public static final Type<GoClassic> TYPE = new Type<>(JaymosKingdoms.id("hair_go_classic"));
		public static final StreamCodec<RegistryFriendlyByteBuf, GoClassic> CODEC = StreamCodec.unit(new GoClassic());

		@Override
		public Type<GoClassic> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Kind.TYPE, Kind.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(GoClassic.TYPE, GoClassic.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(GoClassic.TYPE, (payload, context) -> {
			HairGrowth.classic(context.player(), true);
			resend(context.player());
		});
		// someone with an MCA look comes into a player's sight: drawn our way from now on (a villager met for the first time
		// has MCA's hair turned into ours here)
		EntityTrackingEvents.START_TRACKING.register((tracked, receiver) -> {
			if (tracked instanceof LivingEntity who && who.level() instanceof ServerLevel level && McaHair.has(who)) {
				send(receiver, who, appearance(who, ours(level, who)));
			}
		});
		// your own hair, as soon as you're in (the mod needs to hear from the server, or it keeps a hair of its own)
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> resend(handler.player));
		ServerPlayerEvents.AFTER_RESPAWN.register((from, to, alive) -> resend(to));
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, from, to) -> resend(player));
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (!(entity instanceof Player)) {
				SENT.remove(entity.getUUID());
				SENT_CLASSIC.remove(entity.getUUID());
			}
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			SENT.remove(handler.player.getUUID());
			SENT_CLASSIC.remove(handler.player.getUUID());
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SENT.clear();
			SENT_CLASSIC.clear();
		});
		// as in the mod: a night's sleep musses a comb's style (the length and ties stay)
		EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
			if (entity instanceof ServerPlayer p && McaHair.has(p)) {
				HairGrowth.State s = HairGrowth.state(p.level(), p);
				if (s.shape().style() != 0 || s.shape().bangs() != 0) {
					HairGrowth.show(p, s.withShape(s.shape().withStyle(0, 0)), null);
				}
			}
		});
	}

	/** {@code who}'s hair as we keep it, drawn our way: MCA's own hair layers are turned into ours first, if they still show. */
	private static HairGrowth.State ours(ServerLevel level, LivingEntity who) {
		HairGrowth.State s = who.getAttached(HairGrowth.STATE);
		String[] now = McaHair.layers(who);
		if (s == null || now == null || !Arrays.equals(now, s.shown().toArray(String[]::new))) {
			HairGrowth.show(who, HairGrowth.state(level, who), null);
			s = who.getAttached(HairGrowth.STATE);
		}
		return s;
	}

	/** {@code player}'s hair sent again, to them and everyone who sees them. */
	static void resend(ServerPlayer player) {
		SENT.remove(player.getUUID());
		SENT_CLASSIC.remove(player.getUUID());
		if (McaHair.has(player)) {
			sync(player, ours(player.level(), player));
		} else {
			syncPick(player);
		}
	}

	/**
	 * {@code who}'s hair, saved as {@code s}, is sent to them and everyone who sees them, if it looks any different: the 3D
	 * hair as it is (kept for a player on MCA's own hair too, for when they go back to it) and which of the two they wear.
	 */
	static void sync(LivingEntity who, HairGrowth.State s) {
		HairAppearance a = appearance(who, s);
		boolean classic = !HairGrowth.threeD(who);
		boolean same = a.equals(SENT.put(who.getUUID(), a));
		same &= Boolean.valueOf(classic).equals(SENT_CLASSIC.put(who.getUUID(), classic));
		if (same) {
			return;
		}
		if (who instanceof ServerPlayer p) {
			send(p, who, a);
		}
		for (ServerPlayer other : PlayerLookup.tracking(who)) {
			send(other, who, a);
		}
	}

	/** {@code player}, still in the creator and without an MCA look yet: the hair they picked, as it will be. */
	static void syncPick(ServerPlayer player) {
		sync(player, HairGrowth.picked(player, HairGrowth.stateOrFresh(player)));
	}

	private static void send(ServerPlayer to, LivingEntity who, HairAppearance a) {
		if (ServerPlayNetworking.canSend(to, Kind.TYPE)) {
			// (which kind first: the look that follows is drawn the right way at once)
			ServerPlayNetworking.send(to, new Kind(who.getUUID(), !HairGrowth.threeD(who)));
		}
		if (ServerPlayNetworking.canSend(to, SyncAppearanceS2C.TYPE)) {
			ServerPlayNetworking.send(to, new SyncAppearanceS2C(who.getUUID(), a));
		}
	}

	// ---- our hair as Immersive Hair Growth draws it -----------------------------------------------------------------------

	/** One or two ties, where they sit and what they are: {@code {count, pose, type}} for each of our ties. */
	static int[] tieShape(int tie) {
		return switch (tie) {
			case HairGrowth.BUN -> new int[] {1, HairState.POSE_MID, HairState.TYPE_BUN};
			case HairGrowth.TWO_TAILS -> new int[] {2, HairState.POSE_MID, HairState.TYPE_PONYTAIL};
			// (its braids have no models yet: a braid hangs low, like a queue)
			case HairGrowth.BRAID, HairGrowth.QUEUE -> new int[] {1, HairState.POSE_BOTTOM, HairState.TYPE_PONYTAIL};
			case HairGrowth.TWO_BRAIDS -> new int[] {2, HairState.POSE_BOTTOM, HairState.TYPE_PONYTAIL};
			case HairGrowth.TOPKNOT -> new int[] {1, HairState.POSE_TOP, HairState.TYPE_BUN};
			case HairGrowth.TWO_BUNS -> new int[] {2, HairState.POSE_MID, HairState.TYPE_BUN};
			default -> new int[] {1, HairState.POSE_MID, HairState.TYPE_PONYTAIL};
		};
	}

	/** Where a tied-down afro's bun sits: low at the back of the head, out of the way ({@link HairGrowth#tuck}). */
	static final int LOW = HairState.POSE_BOTTOM;
	/**
	 * One in this many people with afro hair wears it out (Andy, 2026-12-09: "only 2% wear it out"): afro is one head of hair
	 * in five ({@link #structure}), so one villager in fifty. The rest keep it tied down ({@link HairGrowth#TUCKED}).
	 */
	static final int AFRO_OUT_ONE_IN = 10;

	/** Whether {@code who}'s hair is afro. */
	static boolean afro(LivingEntity who, HairGrowth.State s) {
		return "afro".equals(structure(who, s));
	}

	/** Whether {@code who}, if their hair is afro, is one of the few who wear it out (by their UUID). */
	static boolean wearsAfroOut(LivingEntity who) {
		return Math.floorMod(who.getUUID().getMostSignificantBits() >>> 32, (long)AFRO_OUT_ONE_IN) == 0;
	}

	/** {@code who}'s hair type: the one they picked, or one of straight, wavy and afro by their UUID. */
	static String structure(LivingEntity who, HairGrowth.State s) {
		String picked = s.shape().structure();
		if (HairState.STRUCTURES.contains(picked) && !HairState.isStructureLocked(picked)) {
			return picked;
		}
		int r = (int)Math.floorMod(who.getUUID().getLeastSignificantBits() >>> 24, 20L);
		return r < 9 ? "straight" : r < 16 ? "wavy" : "afro";
	}

	/**
	 * {@code s} as Immersive Hair Growth draws it on {@code who}: nothing under a wig; tied hair as its ties at the
	 * length it is (the mod's own ties stop at its medium-long; the longer ones are ours, {@code tools/gen_tied_hair.py}:
	 * Andy, 2026-12-25, "can you tie them all up too?"), loose hair at its length with the comb's style. The
	 * colour is the dye we put on, else the colour picked in the creator, else its default; the colour drawn on an MCA
	 * look is MCA's own all the same (genes, grey, dye), so this one only shows on a plain player skin.
	 */
	static HairAppearance appearance(LivingEntity who, HairGrowth.State s) {
		boolean wig = HairGrowth.wigged(who, s);
		int length = wig ? 0 : HairGrowth.looksLength(s.length());
		boolean tied = !wig && HairGrowth.tied(s);
		int tie = 0, pose = HairState.POSE_MID, type = HairState.TYPE_PONYTAIL;
		if (tied) {
			int[] t = tieShape(s.tie());
			tie = t[0];
			pose = s.shape().pose() >= 0 ? Math.clamp(s.shape().pose(), 0, 2) : t[1];
			type = t[2];
			length = Math.clamp(length, HairState.MIN_TIE_LENGTH, HairState.MAX_LENGTH);
		}
		int style = !tied && length >= HairState.MIN_STYLE_LENGTH && length <= HairGrowth.LONGEST_STYLED ? Math.clamp(s.shape().style(), 0, 4) : 0;
		int bangs = tied ? Math.clamp(s.shape().bangs(), 0, 3) : 0;
		int base = s.shape().natural() != 0 ? s.shape().natural() & 0xFFFFFF : HairState.DEFAULT_COLOR;
		int color = s.dye() != HairGrowth.UNDYED ? s.dye() & 0xFFFFFF : base;
		return new HairAppearance(structure(who, s), length, tie, pose, type, style, bangs, color, base, true, false);
	}

	// ---- its editor: the creator's Hair page and the tailor's chair --------------------------------------------------------

	/**
	 * Immersive Hair Growth's editor sent {@code r} from {@code player} (its {@code ApplyHairC2S}, {@code IhgApplyMixin}).
	 * In MCA's creator it is the hair they start with (type, length, ties, style, colour among the natural ones); in a
	 * tailor's chair it is the tailor's work, picked now and done when the screen closes ({@link HairSalon}): it cuts and
	 * styles, never adds length or changes the type or colour (the chair's dyes do that). Anywhere else it changes nothing:
	 * hair is cut, tied and combed with our tools, someone else's only once they agree ({@link HairStyling}).
	 */
	public static void apply(ServerPlayer player, HairState.Request r, @Nullable UUID target) {
		if (!McaCompat.LOADED || target != null && !target.equals(player.getUUID())) {
			resend(player);
			return;
		}
		HairGrowth.Session session = HairGrowth.session(player);
		if (HairGrowth.inCreator(player)) {
			// Done in the 3D editor puts you back on the 3D hair, from the length your hair has (Andy's pick)
			HairGrowth.classic(player, false);
			creator(player, r);
		} else if (session != null && session.kind() == HairGrowth.Session.SALON && McaHair.has(player)) {
			HairGrowth.classic(player, false);
			salon(player, r, session);
		}
		resend(player);
	}

	private static void creator(ServerPlayer player, HairState.Request r) {
		HairGrowth.State base = HairGrowth.picked(player, HairGrowth.stateOrFresh(player));
		HairAppearance was = appearance(player, base);
		HairGrowth.Shape sh = base.shape();
		String structure = HairState.STRUCTURES.contains(r.structure()) && !HairState.isStructureLocked(r.structure()) ? r.structure()
			: sh.structure();
		// a colour picked (its natural swatches only) is theirs; the default it shows with none picked isn't
		int natural = (r.color() & 0xFFFFFF) != was.baseColor() ? r.color() & 0xFFFFFF : sh.natural();
		float length = r.length() >= 0 ? HairGrowth.rowsOf(r.length()) : base.length();
		int tie = r.tie() > 0 && length >= HairGrowth.TIE_LENGTH ? tieOf(r, base) : HairGrowth.UNTIED;
		HairGrowth.Shape shape = new HairGrowth.Shape(structure, tie == HairGrowth.UNTIED ? r.style() : sh.style(),
			tie != HairGrowth.UNTIED ? r.bangs() : sh.bangs(), tie != HairGrowth.UNTIED ? poseOf(tie, r.tiePose()) : sh.pose(), natural);
		HairGrowth.pick(player, new HairGrowth.Pick(length, tie, shape));
	}

	private static void salon(ServerPlayer player, HairState.Request r, HairGrowth.Session session) {
		HairGrowth.State base = HairGrowth.salonState(player);
		float length = base.length();
		if (r.length() >= 0) {
			length = Math.min(base.length(), HairGrowth.rowsOf(r.length()));
		}
		HairGrowth.State s = base.withLength(length);
		int tie = r.tie() > 0 && length >= HairGrowth.TIE_LENGTH ? tieOf(r, base) : HairGrowth.UNTIED;
		if (tie != base.tie()) {
			// your own ties come back to you; the tailor's are theirs
			s = HairGrowth.untied(player, s, true).withTie(tie, 0);
		}
		HairGrowth.Shape sh = base.shape();
		s = s.withShape(new HairGrowth.Shape(sh.structure(), tie == HairGrowth.UNTIED ? r.style() : sh.style(),
			tie != HairGrowth.UNTIED ? r.bangs() : sh.bangs(), tie != HairGrowth.UNTIED ? poseOf(tie, r.tiePose()) : sh.pose(), sh.natural()));
		if (!s.equals(base)) {
			HairGrowth.salonSet(player, s, null, base.length() - length);
			HairSalon.charge(player, session);
		}
	}

	/** Our tie for the editor's one or two tails or buns: the tie {@code s} has, if the editor shows it the same way. */
	private static int tieOf(HairState.Request r, HairGrowth.State s) {
		int count = Math.clamp(r.tie(), 1, 2);
		boolean bun = r.tieType() == HairState.TYPE_BUN;
		if (s.tie() != HairGrowth.UNTIED) {
			int[] had = tieShape(s.tie());
			if (had[0] == count && (had[2] == HairState.TYPE_BUN) == bun) {
				return s.tie();
			}
		}
		return count == 1 ? bun ? HairGrowth.BUN : HairGrowth.PONYTAIL : bun ? HairGrowth.TWO_BUNS : HairGrowth.TWO_TAILS;
	}

	/** Where {@code tie} sits as picked: -1 if that's where it usually does. */
	private static int poseOf(int tie, int pose) {
		int p = Math.clamp(pose, 0, 2);
		return p == tieShape(tie)[1] ? -1 : p;
	}
}
