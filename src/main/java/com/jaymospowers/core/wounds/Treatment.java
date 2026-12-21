package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.HoldProgress;
import com.jaymospowers.core.HudBar;
import com.jaymospowers.power.web.KitchenCompat;
import com.jaymospowers.power.zfighter.ZFighterAndroid;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Prediction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Wounds, phase 4 (0.14.4): treating a body, all medieval. Andy (2026-10-20): "I dont want any modern medicine".
 * <ul>
 * <li><b>Using it:</b> use a medicine item ({@link MedicineItems}) in the air for your own body, or on another creature,
 * and the body screen ({@link OpenBody}) opens to pick the part; sneak + use treats the worst part it can help, with no
 * screen. Smelling salts, leeches and poppy (given to another) treat the whole body. Strong spirits (Kitchen's), a
 * honey bottle and a hot blade (cautery) work only with sneak + use: on another, or on yourself while looking down.</li>
 * <li><b>On someone else, hold use</b> (0.15.99, Andy: "you can hold right click with the item on them and it will play
 * and kneeling interaction animation, then apply after a short hold"): held past {@link Downed#TAP_TICKS}, you kneel at
 * their side ({@link Tending}) and treat the worst part (or the whole body) while you hold; letting go stops it. A tap
 * with a bandage, rag, splint or needle opens the body screen instead, to pick the part. Spirits, honey and a hot blade
 * still need sneak (a blade without it is a weapon: a downed enemy's finisher), as before.</li>
 * <li><b>It takes time:</b> each remedy is a channel of {@link Remedy#ticks} with a bar over the hotbar, cancelled by
 * either of you moving more than {@link #MOVE_LIMIT}, by either being hit, by the medicine leaving your hand, or (sneak +
 * use) by letting go of sneak. (0.21.39) Stopped any way but a blow, the bar is kept ({@link HoldProgress}): the next go
 * at the same part with the same remedy carries on. All on the server: the screen's packet only names the part.</li>
 * <li><b>Cautery:</b> a sword or axe held to a lit campfire, fire or lava is red-hot ({@link #HEATED_KEY}, custom data)
 * for {@link #HEAT_TICKS}; a Fire Aspect blade always is. It stops all bleeding on a part at once (the only thing that
 * closes a stump) and burns it for {@link #CAUTERY_BURN}.</li>
 * </ul>
 */
public final class Treatment {
	/**
	 * (Survival picks, lso-heal-time: LSO's bandage and plaster mapped onto ours) A linen bandage heals its part this much
	 * (health points) over this long (ticks); a rag, a clean rag or a grass bandage (the plaster) this much over
	 * {@link #RAG_TICKS}.
	 */
	public static final float BANDAGE_HEAL = 3.0F, RAG_HEAL = 3.0F;
	public static final int BANDAGE_TICKS = 300, RAG_TICKS = 400;
	/** (Andy, 2026-11-23) How long the short Regeneration from a fresh dressing lasts: I for a grass bandage, II for linen, none for a rag. */
	public static final int DRESSING_REGEN_TICKS = 160;
	/**
	 * How many parts one dressing wraps at once (Andy, 2026-11-23: "one can bandage multiple limbs. and it can do so at
	 * the same time"): the part picked, then the worst others it can help ({@link #worst}). A linen bandage, a grass
	 * bandage, a rag.
	 */
	public static final int BANDAGE_LIMBS = 4, GRASS_BANDAGE_LIMBS = 2, RAG_LIMBS = 1;
	/**
	 * No longer used (a linen bandage was once spread over three separate dressings); kept registered so players saved
	 * with it still load cleanly.
	 */
	public static final AttachmentType<Integer> BANDAGE_LEFT = AttachmentRegistry.create(JaymosPowers.id("wounds_bandage_left"),
		builder -> builder.persistent(com.mojang.serialization.Codec.INT));
	/** (0.14.4) A stitch hurts its part this much; cautery burns it this much. */
	public static final float NEEDLE_HURT = 1.0F, CAUTERY_BURN = 2.0F;
	/** A windlass twisted tight on a limb ({@link Remedy#WINDLASS}) pinches it this much (not a stump: there's nothing left to pinch). */
	public static final float WINDLASS_HURT = 1.0F;
	/**
	 * (0.17.93, Andy: androids "use metal parts to repair instead of bandages") An iron or copper ingot worked into an
	 * android's part: its leak stops, a break is set, and it mends this much (health points) at once.
	 */
	public static final float METAL_HEAL = 4.0F;
	/** (0.14.4) Leeches' cost (health off the body). */
	public static final float LEECH_COST = 1.0F;
	/** (0.14.4) Smelling salts: up with this much health (half a heart in head and body), Speed I this long, then dazed (Nausea) this long. */
	public static final float SALTS_HEALTH = 2.0F;
	public static final int SALTS_SPEED_TICKS = 100, SALTS_DAZE_TICKS = 160;
	/** (0.14.4) Smelling salts on a player who has passed out: the chance they come to (the whole vial goes either way). */
	public static final float ROUSE_CHANCE = 0.4F;
	/** (0.14.4) How long a blade stays red-hot from the fire (ticks). */
	public static final int HEAT_TICKS = 600;
	/** (0.14.4) Looking at least this far down (degrees), sneak + use with spirits, honey or a hot blade is on yourself. */
	public static final float SELF_PITCH = 60.0F;
	/**
	 * Andy's survival picks (2026-12-21, "Dress your own cuts lying down"): awake and downed, a dressing or the healer's satchel
	 * works on yourself, your worst wound first ({@link #downedUse}), taking this many times as long; a blow breaks it off,
	 * as it does standing. These remedies can be used so; anything else waits till you're up.
	 */
	public static final int DOWNED_SLOWER = 2;
	static final java.util.Set<Remedy> DOWNED_REMEDIES = java.util.EnumSet.of(Remedy.BANDAGE, Remedy.RAG, Remedy.CLEAN_RAG, Remedy.YARROW,
		Remedy.WINDLASS);

	/** Whether {@code player} could treat themselves lying downed with what's in either hand now (both sides: the downed keys). */
	public static boolean canDressDowned(Player player) {
		return Downed.isDowned(player) && Downed.awake(player)
			&& (downedKit(player, player.getMainHandItem()) || downedKit(player, player.getOffhandItem()));
	}

	/** {@code stack} is a remedy {@link #DOWNED_REMEDIES} allows that helps {@code player} now, or a satchel with something that does. */
	private static boolean downedKit(Player player, ItemStack stack) {
		if (stack.getItem() instanceof Satchel.SatchelItem) {
			return satchelPick(player, player, stack) != null;
		}
		Remedy remedy = remedy(stack, player.level());
		return remedy != null && DOWNED_REMEDIES.contains(remedy) && worst(remedy, player) != null;
	}

	/**
	 * A downed player's use (from {@link Downed}'s slack hands): with a dressing or the satchel, the treatment of their own
	 * worst wound starts (server side). Null if it isn't theirs to make, so Downed goes on to its own say.
	 */
	static @Nullable InteractionResult downedUse(Player player, InteractionHand hand) {
		if (!Downed.isDowned(player) || !Downed.awake(player) || !downedKit(player, player.getItemInHand(hand))) {
			return null;
		}
		if (player instanceof ServerPlayer server) {
			if (player.getItemInHand(hand).getItem() instanceof Satchel.SatchelItem) {
				startSatchelWorst(server, server, hand, false);
			} else {
				Remedy remedy = remedy(player.getItemInHand(hand), player.level());
				if (remedy != null) {
					startWorst(server, server, remedy, hand, false);
				}
			}
		}
		return InteractionResult.SUCCESS;
	}

	/**
	 * (Andy's survival picks, 2026-12-21) The struggle up with a dressing ({@link HealStruggle}): as it's used up it goes on
	 * the worst wound it helps, stemming a cut (or packing a heavy bleed, a layer gone) and healing as a dressing does.
	 */
	static void struggleDress(ServerPlayer player, ItemStack stack) {
		Remedy remedy = remedy(stack, player.level());
		if (remedy != Remedy.BANDAGE && remedy != Remedy.RAG && remedy != Remedy.CLEAN_RAG) {
			return;
		}
		BodyPart part = worst(remedy, player);
		if (part == null) {
			return;
		}
		boolean rag = remedy != Remedy.BANDAGE;
		boolean dirty = remedy == Remedy.RAG;
		if ((Bleeding.bleeding(player) & Breaks.bit(part)) != 0 && !Bleeding.stem(player, part, 1)) {
			Bleeding.pack(player, part, dirty, rag);
			return;
		}
		Bleeding.dress(player, part, MedicineSkill.dressing(player, rag ? RAG_HEAL : BANDAGE_HEAL), rag ? RAG_TICKS : BANDAGE_TICKS, dirty, rag);
	}

	/** (0.14.4) Either of you moving this far (blocks) spoils the treatment; how far past reach you may lean. */
	public static final double MOVE_LIMIT = 0.5, REACH_SLACK = 0.5;
	/** (0.14.4) How often your hands are seen at work (ticks). */
	static final int WORK_TICKS = 15;
	/** (0.14.4) The custom-data key a red-hot blade carries (the game time it was heated). */
	public static final String HEATED_KEY = "jaymospowers:heated";
	/** (0.18.45) Told of every treatment a player finishes on someone else. Jaymo's Kingdoms adds one (by reflection): a villager remembers who dressed their wounds. */
	public static final List<BiConsumer<ServerPlayer, LivingEntity>> TENDED_LISTENERS = new ArrayList<>();
	/** Told of every treatment a player finishes, on themselves too. Jaymo's Kingdoms adds one (by reflection): a wound bound
	 * soon after a blow from the dead may keep the Hollow's blight from settling in. */
	public static final List<BiConsumer<ServerPlayer, LivingEntity>> ANY_TENDED_LISTENERS = new ArrayList<>();

	/** (0.14.4) What a medicine does, and how long it takes (ticks); {@code part}: to one part (else the whole body). */
	public enum Remedy {
		BANDAGE(40, true), RAG(40, true), SPLINT(60, true), NEEDLE(60, true), CAUTERY(20, true), SPIRITS(20, true), HONEY(20, true),
		SALTS(20, false), LEECHES(40, false), POPPY(40, false),
		/** (0.17.93) Metal parts: an android's only repair (sneak + use, like spirits). */
		METAL(40, true),
		/**
		 * (0.19.24) The herbal remedies (docs/Healing-Plan.md): yarrow powder packed into a cut, a knitbone poultice on a
		 * break, a burn salve, a garlic poultice (cleans like honey, and wards off festering), and a clean rag (washed or
		 * boiled: dresses like a rag but never festers).
		 */
		YARROW(40, true), KNITBONE(60, true), SALVE(40, true), GARLIC(40, true), CLEAN_RAG(40, true),
		/**
		 * A windlass (Andy, 2026-12-06, the heavy bleed's other cure): a strip of linen round a limb, twisted tight with a
		 * stick. Stops any bleeding on an arm, leg, foot or wing at once, however heavy, a stump's too. Not the head or body.
		 */
		WINDLASS(40, true),
		/**
		 * A drink or sickbed food drunk straight from a healer's satchel (Andy, 2026-12-16: "medical items should be usable
		 * out of the satchel directly"): willow-bark tea, poppy syrup, bone broth, chamomile tea, a posset. On yourself only,
		 * as long as drinking it takes.
		 */
		DRINK(32, false);

		public final int ticks;
		public final boolean part;

		Remedy(int ticks, boolean part) {
			this.ticks = ticks;
			this.part = part;
		}

		public String key() {
			return "remedy.jaymospowers." + this.name().toLowerCase(java.util.Locale.ROOT);
		}

		/** One of our own medicine items (the body screen is theirs). */
		boolean screen() {
			return this == BANDAGE || this == RAG || this == SPLINT || this == NEEDLE || this == YARROW || this == KNITBONE
				|| this == SALVE || this == GARLIC || this == CLEAN_RAG || this == WINDLASS;
		}
	}

	/** A part's state on the body screen ({@link OpenBody#states}). */
	public static final int BROKEN = 1, BLEEDING = 2, FESTERING = 4, SPLINTED = 8, BANDAGED = 16, MISSING = 32, HELPS = 64;
	/** A heavy bleed's layers on the body screen: the state shifted down this far, {@link Bleeding#HEAVY_MASK} of it (0: none). */
	public static final int HEAVY_SHIFT = 8;

	/**
	 * (0.14.4) Server → client: open the body screen on {@code entity} (its name), its {@code parts} (by
	 * {@link BodyPart#ordinal()}) with their current {@code points}, max {@code caps} (in health points, 2 per heart),
	 * {@code states} ({@link #BROKEN}...), and {@code plan} ({@link BodyPlan#ordinal()}). (0.15.18) {@code look}: opened
	 * from the inventory to look, not with medicine.
	 */
	public record OpenBody(int entity, String name, int plan, List<Integer> parts, List<Float> points, List<Float> caps, List<Integer> states, boolean look,
		Kit kit) implements CustomPacketPayload {
		/** Opened without a satchel: no row of the satchel's medicine. */
		public OpenBody(int entity, String name, int plan, List<Integer> parts, List<Float> points, List<Float> caps, List<Integer> states, boolean look) {
			this(entity, name, plan, parts, points, caps, states, look, Kit.NONE);
		}

		public static final Type<OpenBody> TYPE = new Type<>(JaymosPowers.id("wounds_open_body"));
		private static final StreamCodec<ByteBuf, List<Integer>> INT_LIST = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());
		private static final StreamCodec<ByteBuf, List<Float>> FLOAT_LIST = ByteBufCodecs.FLOAT.apply(ByteBufCodecs.list());
		public static final StreamCodec<ByteBuf, OpenBody> CODEC = StreamCodec.of(
			(buf, p) -> {
				ByteBufCodecs.VAR_INT.encode(buf, p.entity);
				ByteBufCodecs.STRING_UTF8.encode(buf, p.name);
				ByteBufCodecs.VAR_INT.encode(buf, p.plan);
				INT_LIST.encode(buf, p.parts);
				FLOAT_LIST.encode(buf, p.points);
				FLOAT_LIST.encode(buf, p.caps);
				INT_LIST.encode(buf, p.states);
				ByteBufCodecs.BOOL.encode(buf, p.look);
				INT_LIST.encode(buf, p.kit.items());
				INT_LIST.encode(buf, p.kit.counts());
				INT_LIST.encode(buf, p.kit.helps());
				INT_LIST.encode(buf, p.kit.best());
			},
			buf -> new OpenBody(
				ByteBufCodecs.VAR_INT.decode(buf),
				ByteBufCodecs.STRING_UTF8.decode(buf),
				ByteBufCodecs.VAR_INT.decode(buf),
				INT_LIST.decode(buf),
				FLOAT_LIST.decode(buf),
				FLOAT_LIST.decode(buf),
				INT_LIST.decode(buf),
				ByteBufCodecs.BOOL.decode(buf),
				new Kit(INT_LIST.decode(buf), INT_LIST.decode(buf), INT_LIST.decode(buf), INT_LIST.decode(buf))));

		@Override
		public Type<OpenBody> type() {
			return TYPE;
		}
	}

	/**
	 * The healer's satchel's medicine on the body screen, one entry a kind it holds: each kind's item (its registry id),
	 * how many it holds, what it can help ({@link #helps}: a bit per part, by its place on the screen, or {@link #WHOLE}
	 * for one used on the whole body and {@link #USABLE} when it can be now), and for each part on the screen the entry its
	 * best pick would use ({@code best}, -1: nothing it holds helps). All empty when the screen isn't opened with a satchel.
	 */
	public record Kit(List<Integer> items, List<Integer> counts, List<Integer> helps, List<Integer> best) {
		public static final Kit NONE = new Kit(List.of(), List.of(), List.of(), List.of());
		/** In {@link #helps}: used on the whole body (or drunk), not on a part; and usable on this body now. */
		public static final int WHOLE = 1 << 29, USABLE = 1 << 30;

		public int size() {
			return Math.min(Math.min(items.size(), counts.size()), helps.size());
		}
	}

	/**
	 * (0.14.4) Client → server: treat {@code part} (ordinal) of {@code entity} with the medicine in hand. With a healer's
	 * satchel in hand, {@code kit} names the item in it to use (its registry id; -1: its best pick), and {@code part} -1
	 * uses a whole-body remedy or a drink on the whole body.
	 */
	public record Treat(int entity, int part, int kit) implements CustomPacketPayload {
		public static final Type<Treat> TYPE = new Type<>(JaymosPowers.id("wounds_treat"));
		public static final StreamCodec<ByteBuf, Treat> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Treat::entity,
			ByteBufCodecs.VAR_INT, Treat::part,
			ByteBufCodecs.VAR_INT, Treat::kit,
			Treat::new);

		@Override
		public Type<Treat> type() {
			return TYPE;
		}
	}

	/** (0.15.18) Client → server: show me my own body (the inventory's body button). */
	public record LookBody() implements CustomPacketPayload {
		public static final Type<LookBody> TYPE = new Type<>(JaymosPowers.id("wounds_look_body"));
		public static final StreamCodec<ByteBuf, LookBody> CODEC = StreamCodec.unit(new LookBody());

		@Override
		public Type<LookBody> type() {
			return TYPE;
		}
	}

	/** A treatment under way: on whom, which part (null: the whole body), with what, from which hand, from where, how far along. */
	private static final class Session {
		final LivingEntity target;
		@Nullable BodyPart part;
		final Remedy remedy;
		final InteractionHand hand;
		final Vec3 from, targetFrom;
		final boolean sneak;
		/** (0.15.49) How long it takes this healer (Steady Hands, {@link MedicineSkill}). */
		final int need;
		int ticks;
		/**
		 * (0.15.99) Held use on someone else: {@code start}, when use went down, and {@code held}, when it was last seen
		 * held (game times). Not {@code begun} till it's held past a tap; a tap opens the body screen. {@code over}: done (or
		 * nothing to do), kept till use is let go so holding on doesn't start it again.
		 */
		final boolean hold;
		final long start;
		long held;
		boolean begun, over;
		/** (0.21.39) Whether its bar has been carried on from the last hold at the same job ({@link HoldProgress}). */
		boolean resumed;
		/** The medicine drawn from the healer's satchel in {@link #hand} ({@link Satchel}), or null: the medicine in hand itself. */
		net.minecraft.world.item.@Nullable Item kit;

		Session(LivingEntity target, @Nullable BodyPart part, Remedy remedy, InteractionHand hand, Vec3 from, boolean sneak, int need,
			boolean hold, long now) {
			this.target = target;
			this.part = part;
			this.remedy = remedy;
			this.hand = hand;
			this.from = from;
			this.targetFrom = target.position();
			this.sneak = sneak;
			this.need = need;
			this.hold = hold;
			this.start = now;
			this.held = now;
			this.begun = !hold;
		}
	}

	/** (0.21.39) The job a session is in {@link HoldProgress}: who, which part (or the whole body), with what. */
	private static String job(Session s) {
		return "treat:" + s.target.getUUID() + ":" + (s.part == null ? "body" : s.part.name()) + ":" + s.remedy.name();
	}

	/** Player → their treatment. Not saved. */
	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	/** Our use-entity phase: after Downed's (which passes medicine through), before everyone else's. */
	private static final Identifier PHASE = JaymosPowers.id("medicine");

	private Treatment() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(OpenBody.TYPE, OpenBody.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Treat.TYPE, Treat.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Treat.TYPE, (payload, ctx) -> picked(ctx.player(), payload.entity(), payload.part(), payload.kit()));
		PayloadTypeRegistry.serverboundPlay().register(LookBody.TYPE, LookBody.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(LookBody.TYPE, (payload, ctx) -> look(ctx.player()));
		UseEntityCallback.EVENT.addPhaseOrdering(Downed.FIRST, PHASE);
		UseEntityCallback.EVENT.addPhaseOrdering(PHASE, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(PHASE, Treatment::onUseEntity);
		UseItemCallback.EVENT.register(Treatment::onUseItem);
		UseBlockCallback.EVENT.register(Treatment::onUseBlock);
		// a blow to either of you spoils it
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (SESSIONS.isEmpty() || damageTaken <= 0.0F) {
				return;
			}
			for (Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Session> e = it.next();
				Session s = e.getValue();
				if (s.target == entity || entity instanceof Player player && player.getUUID().equals(e.getKey())) {
					it.remove();
					if (s.over) {
						continue;
					}
					// (0.21.39) a blow spoils the work done, not only the hold
					HoldProgress.forget(e.getKey(), job(s));
					ServerPlayer healer = entity.level() instanceof ServerLevel level ? level.getServer().getPlayerList().getPlayer(e.getKey()) : null;
					if (healer != null) {
						stopped(healer, s);
					}
				}
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Treatment::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> SESSIONS.clear());
	}

	// ---- what's in hand ---------------------------------------------------------------------------------------------------

	/** (0.14.4) The remedy {@code stack} is, or null: our kit, Kitchen's strong spirits, a honey bottle, or a red-hot blade. */
	public static @Nullable Remedy remedy(ItemStack stack, Level level) {
		if (stack.isEmpty()) {
			return null;
		}
		if (stack.getItem() instanceof MedicineItems.MedicineItem medicine) {
			return medicine.remedy();
		}
		if (stack.is(MedicineItems.POPPY_SYRUP)) {
			return Remedy.POPPY;
		}
		if (stack.is(Items.HONEY_BOTTLE)) {
			return Remedy.HONEY;
		}
		if (KitchenCompat.isStrongSpirits(stack)) {
			return Remedy.SPIRITS;
		}
		if (stack.is(Items.IRON_INGOT) || stack.is(Items.COPPER_INGOT)) {
			return Remedy.METAL;
		}
		return hot(stack, level) ? Remedy.CAUTERY : null;
	}

	/**
	 * (0.15.98) Whether {@code stack} is medicine on a plain use (no sneak): our kit with its body screen, or the poppy. Spirits,
	 * honey and a red-hot blade are only medicine with sneak, so a plain hold with them is a finisher's ({@code Finishers}).
	 */
	public static boolean treatsOnPlainUse(ItemStack stack, Level level) {
		if (stack.getItem() instanceof Satchel.SatchelItem) {
			// (a healer's satchel is used as the medicine in it)
			return true;
		}
		Remedy remedy = remedy(stack, level);
		return remedy != null && !(remedy.part && !remedy.screen());
	}

	/** (0.14.4) A blade hot enough to sear: heated in a fire within {@link #HEAT_TICKS}, or with Fire Aspect on it. */
	public static boolean hot(ItemStack stack, Level level) {
		if (!Dismember.blade(stack)) {
			return false;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data != null) {
			long heated = data.copyTag().getLongOr(HEATED_KEY, 0L);
			if (heated > 0L && level.getGameTime() - heated < HEAT_TICKS && level.getGameTime() >= heated) {
				return true;
			}
		}
		HolderLookup.RegistryLookup<Enchantment> lookup = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
		ItemEnchantments on = stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
		return lookup.get(Enchantments.FIRE_ASPECT).map(holder -> on.getLevel(holder) > 0).orElse(false);
	}

	private static void heat(ItemStack stack, long now) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
		tag.putLong(HEATED_KEY, now);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	private static void cool(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return;
		}
		CompoundTag tag = data.copyTag();
		if (tag.getLongOr(HEATED_KEY, 0L) == 0L) {
			return;
		}
		tag.putLong(HEATED_KEY, 0L);
		stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
	}

	// ---- what a remedy can help ---------------------------------------------------------------------------------------------

	/** (0.17.93) An android's body: mended with metal, and nothing else works on it. */
	static boolean machine(LivingEntity body) {
		return body instanceof Player player && ZFighterAndroid.android(player);
	}

	/** Whether {@code remedy} can do anything for {@code part} of {@code body}. */
	static boolean helps(Remedy remedy, LivingEntity body, BodyPart part) {
		BodyPlan plan = BodyPlan.of(body);
		if (plan == null || plan.index(part) < 0 || machine(body) != (remedy == Remedy.METAL)) {
			return false;
		}
		int bit = Breaks.bit(part);
		boolean missing = Breaks.missing(body, part);
		boolean bleeding = (Bleeding.bleeding(body) & bit) != 0;
		return switch (remedy) {
			// (a heavy bleed takes another dressing on top of one still healing)
			case BANDAGE, RAG, CLEAN_RAG -> !missing && (bleeding || Wounds.fraction(body, part) < 0.999F)
				&& (!Bleeding.dressed(body, part) || bleeding && Bleeding.heavy(body, part) > 0);
			case WINDLASS -> bleeding && !part.vital();
			case YARROW -> bleeding && !missing;
			case KNITBONE -> Herbal.knittable(body, part);
			case SALVE -> Herbal.salvable(body, part);
			case GARLIC -> ((Bleeding.festering(body) | Bleeding.dirty(body) | Bleeding.bleeding(body)) & bit) != 0;
			case SPLINT -> Breaks.splintable(body, part);
			case NEEDLE -> bleeding && !missing;
			case CAUTERY -> bleeding;
			case SPIRITS, HONEY -> ((Bleeding.festering(body) | Bleeding.dirty(body) | Bleeding.bleeding(body)) & bit) != 0;
			case METAL -> !missing && (bleeding || Breaks.splintable(body, part) || Wounds.fraction(body, part) < 0.999F);
			default -> false;
		};
	}

	/** Whether {@code remedy} (a whole-body one) can do anything for {@code body} given by {@code healer}. */
	static boolean helpsBody(Remedy remedy, Player healer, LivingEntity body) {
		if (machine(body)) {
			return false;
		}
		return switch (remedy) {
			case SALTS -> body != healer && Downed.isDowned(body);
			case LEECHES -> BodyPlan.of(body) != null;
			case POPPY -> body != healer && BodyPlan.of(body) != null;
			case DRINK -> body == healer;
			default -> false;
		};
	}

	/** The worst part {@code remedy} can help: a stump, then festering, then a cut, then the least whole. Null if none. */
	static @Nullable BodyPart worst(Remedy remedy, LivingEntity body) {
		BodyPlan plan = BodyPlan.of(body);
		if (plan == null) {
			return null;
		}
		BodyPart best = null;
		float bestScore = Float.MAX_VALUE;
		int stumps = Bleeding.stumps(body);
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			if (!helps(remedy, body, part)) {
				continue;
			}
			int bit = Breaks.bit(part);
			float score = Wounds.fraction(body, part);
			if ((stumps & bit) != 0) {
				score -= 30.0F;
			} else if (Bleeding.heavy(body, part) > 0 && (Bleeding.bleeding(body) & bit) != 0) {
				score -= 25.0F;
			} else if ((Bleeding.festering(body) & bit) != 0) {
				score -= 20.0F;
			} else if ((Bleeding.bleeding(body) & bit) != 0) {
				score -= 10.0F;
			}
			if (score < bestScore) {
				bestScore = score;
				best = part;
			}
		}
		return best;
	}

	/**
	 * (0.17.9) Someone else's hands (Kingdoms' fight-pit attendant, Andy 2026-10-26: "if you accept he does it for you,
	 * bandaging wherever you may be hurt, or splinting"): every hurt part of {@code body} dressed with a rag or a linen
	 * bandage, every break that can be splinted splinted. Returns how many parts were seen to.
	 */
	public static int tendAll(LivingEntity body, boolean rag) {
		BodyPlan plan = BodyPlan.of(body);
		if (plan == null) {
			return 0;
		}
		Remedy dressing = rag ? Remedy.RAG : Remedy.BANDAGE;
		int seen = 0;
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			if (helps(Remedy.SPLINT, body, part) && Breaks.splint(body, part)) {
				seen++;
			}
			if (helps(dressing, body, part)) {
				Bleeding.stop(body, part, false);
				Bleeding.dress(body, part, rag ? RAG_HEAL : BANDAGE_HEAL, rag ? RAG_TICKS : BANDAGE_TICKS, rag);
				seen++;
			}
		}
		if (seen > 0) {
			dressingRegen(body, rag ? -1 : 1);
		}
		return seen;
	}

	/**
	 * Web Dressing (Web Slinger, Sneak + V held on organic web): whether {@code body} has a cut or hurt part a web
	 * packing could dress, or a break it could splint.
	 */
	public static boolean webDressable(LivingEntity body) {
		return worst(Remedy.CLEAN_RAG, body) != null || worst(Remedy.SPLINT, body) != null;
	}

	/**
	 * Web Dressing: clean organic web packed into the worst cut or hurt part (its bleeding stops, and it heals as a clean
	 * rag does, linen-white, never festering), and the worst break bound in a web splint. Returns how many parts were seen to.
	 */
	public static int webDress(LivingEntity body) {
		int seen = 0;
		BodyPart cut = worst(Remedy.CLEAN_RAG, body);
		if (cut != null) {
			Bleeding.stop(body, cut, false);
			Bleeding.dress(body, cut, RAG_HEAL, RAG_TICKS, false, false);
			seen++;
		}
		BodyPart bone = worst(Remedy.SPLINT, body);
		if (bone != null && Breaks.splint(body, bone)) {
			seen++;
		}
		return seen;
	}

	/**
	 * (Andy, 2026-11-23) "while bandaged you should get a short regen effect. none for rags, with less chance of infection,
	 * regen 1 for grass bandages and regen 2 for clean bandages": Regeneration at {@code amplifier} (0 = I, 1 = II) for
	 * {@link #DRESSING_REGEN_TICKS}; below 0, none.
	 */
	private static void dressingRegen(LivingEntity body, int amplifier) {
		if (amplifier >= 0) {
			body.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.REGENERATION,
				DRESSING_REGEN_TICKS, amplifier));
		}
	}

	/** (0.14.4) Downed's revive steps aside: sneak + use with a remedy that can help this downed one (server side). */
	static boolean claimsDowned(Player player, InteractionHand hand, Entity entity) {
		if (!player.isShiftKeyDown() || !(entity instanceof LivingEntity body)) {
			return false;
		}
		ItemStack held = player.getItemInHand(hand);
		if (held.getItem() instanceof Satchel.SatchelItem) {
			return satchelPick(player, body, held) != null;
		}
		Remedy remedy = remedy(held, player.level());
		if (remedy == null) {
			return false;
		}
		return remedy.part ? worst(remedy, body) != null : helpsBody(remedy, player, body);
	}

	// ---- starting ---------------------------------------------------------------------------------------------------------

	/** A medicine item used in the air ({@link MedicineItems.MedicineItem}): the body screen on yourself, or sneak: your worst part. */
	static void useOnSelf(ServerPlayer player, InteractionHand hand, Remedy remedy) {
		if (Downed.isDowned(player)) {
			// (lying there: Downed's slack hands hand it to downedUse, worst wound first)
			return;
		}
		if (!remedy.part) {
			if (!helpsBody(remedy, player, player)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.not_on_self", Component.translatable(remedy.key()))
					.withStyle(ChatFormatting.GRAY));
				return;
			}
			start(player, player, null, remedy, hand, false);
			return;
		}
		if (player.isShiftKeyDown()) {
			startWorst(player, player, remedy, hand, true);
		} else {
			open(player, player, remedy, false);
		}
	}

	private static void startWorst(ServerPlayer player, LivingEntity body, Remedy remedy, InteractionHand hand, boolean sneak) {
		BodyPart part = worst(remedy, body);
		if (part == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.nothing_to_treat", body.getDisplayName(),
				Component.translatable(remedy.key())).withStyle(ChatFormatting.GRAY));
			return;
		}
		start(player, body, part, remedy, hand, sneak);
	}

	private static InteractionResult onUseEntity(Player player, Level world, InteractionHand hand, Entity entity,
		net.minecraft.world.phys.@Nullable EntityHitResult hit) {
		if (Downed.isDowned(player) || player.isSpectator() || !(entity instanceof LivingEntity body) || BodyPlan.of(body) == null) {
			return InteractionResult.PASS;
		}
		ItemStack held = player.getItemInHand(hand);
		if (held.getItem() instanceof Satchel.SatchelItem) {
			return satchelOnEntity(player, world, hand, body, held);
		}
		Remedy remedy = remedy(held, world);
		// (0.17.93) an ingot is only medicine to an android (an iron golem's repair, or a trade, goes on as ever)
		if (remedy == null || remedy == Remedy.METAL && !machine(body)) {
			return InteractionResult.PASS;
		}
		boolean sneak = player.isShiftKeyDown();
		// spirits, honey and a blade are only medicine with sneak (else they're drunk, or swung)
		if (!sneak && remedy.part && !remedy.screen()) {
			return InteractionResult.PASS;
		}
		if (world.isClientSide() || !(player instanceof ServerPlayer server)) {
			return InteractionResult.SUCCESS;
		}
		if (Downed.isDowned(body) && sneak && !claimsDowned(player, hand, body)) {
			// (nothing it can do for them: Downed's revive takes it, but it ran first and passed; a revive needs the hold anyway)
			return InteractionResult.PASS;
		}
		long now = world.getGameTime();
		Session old = SESSIONS.get(server.getUUID());
		if (old != null && !old.hold && old.target == body) {
			// (already at a part picked on the body screen)
			return InteractionResult.SUCCESS;
		}
		if (old != null && old.hold && old.target == body && old.hand == hand && old.remedy == remedy) {
			// (0.15.99) still holding use on them (the client repeats it while held)
			old.held = now;
			return InteractionResult.SUCCESS;
		}
		// (0.15.99) held, it's the worst part (or the whole body) with you kneeling at their side; a tap, the body screen
		SESSIONS.put(server.getUUID(), new Session(body, null, remedy, hand, server.position(), sneak, Satchel.shorten(server, MedicineSkill.ticks(server, remedy.ticks)), true, now));
		return InteractionResult.SUCCESS;
	}

	/** (0.15.99) Use let go on someone before it was a hold: the body screen for our kit, else how it's done. */
	private static void tapped(ServerPlayer player, Session s) {
		if (s.kit != null) {
			open(player, s.target, null, false, s.hand);
		} else if (s.remedy.screen()) {
			open(player, s.target, s.remedy, false);
		} else {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.hold_to_treat", Component.translatable(s.remedy.key()),
				s.target.getDisplayName()).withStyle(ChatFormatting.GRAY));
		}
	}

	/** (0.15.99) A hold on someone, held past a tap: settle what it treats and begin. False if there's nothing it can do. */
	private static boolean begin(ServerPlayer player, Session s) {
		LivingEntity body = s.target;
		if (s.remedy.part && !(s.kit != null && s.part != null && helps(s.remedy, body, s.part))) {
			s.part = worst(s.remedy, body);
		}
		if (s.remedy.part ? s.part == null : !helpsBody(s.remedy, player, body)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.nothing_to_treat", body.getDisplayName(),
				Component.translatable(s.remedy.key())).withStyle(ChatFormatting.GRAY));
			return false;
		}
		s.begun = true;
		announce(player, body, s.part, s.remedy, s.kit);
		return true;
	}

	/** Spirits, honey or a hot blade, sneak + use looking down: on yourself. */
	private static InteractionResult onUseItem(Player player, Level world, InteractionHand hand) {
		if (!player.isShiftKeyDown() || player.getXRot() < SELF_PITCH || Downed.isDowned(player)) {
			return InteractionResult.PASS;
		}
		ItemStack stack = player.getItemInHand(hand);
		if (stack.getItem() instanceof MedicineItems.MedicineItem) {
			// (their own use does it)
			return InteractionResult.PASS;
		}
		Remedy remedy = remedy(stack, world);
		if (remedy != Remedy.SPIRITS && remedy != Remedy.HONEY && remedy != Remedy.CAUTERY && !(remedy == Remedy.METAL && machine(player))) {
			return InteractionResult.PASS;
		}
		if (player instanceof ServerPlayer server) {
			startWorst(server, server, remedy, hand, true);
		}
		return InteractionResult.SUCCESS;
	}

	/** A blade held to a lit campfire or a fire (or, sneaking, to the face of a block a fire or lava touches) comes away red-hot. */
	private static InteractionResult onUseBlock(Player player, Level world, InteractionHand hand, net.minecraft.world.phys.BlockHitResult hit) {
		ItemStack stack = player.getItemInHand(hand);
		// (the fire itself, or, sneaking, a block a fire burns against: an axe on any other log still strips it)
		if (player.isSpectator() || !Dismember.blade(stack) || !fiery(world, hit.getBlockPos())
			&& !(player.isShiftKeyDown() && fiery(world, hit.getBlockPos().relative(hit.getDirection())))) {
			return InteractionResult.PASS;
		}
		if (world instanceof ServerLevel level) {
			heat(stack, level.getGameTime());
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.6F);
			BlockPos pos = hit.getBlockPos();
			level.sendParticles(ParticleTypes.FLAME, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 6, 0.2, 0.1, 0.2, 0.01);
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.heated", stack.getHoverName()).withStyle(ChatFormatting.GOLD));
		}
		return InteractionResult.SUCCESS;
	}

	private static boolean fiery(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return CampfireBlock.isLitCampfire(state) || state.is(BlockTags.FIRE) || state.getFluidState().is(FluidTags.LAVA);
	}

	/**
	 * (0.15.18) The inventory's body button: the player's own body screen, to look. Medicine for a part in hand still
	 * marks what it could help, so they can treat from there.
	 */
	private static void look(ServerPlayer player) {
		if (player.isSpectator() || !player.isAlive()) {
			return;
		}
		Remedy held = null;
		for (InteractionHand hand : InteractionHand.values()) {
			Remedy remedy = remedy(player.getItemInHand(hand), player.level());
			if (remedy != null && remedy.part) {
				held = remedy;
				break;
			}
		}
		// (no medicine for a part in hand, but a healer's satchel: what it holds, in its row)
		open(player, player, held, true, held == null ? satchelHand(player) : null);
	}

	/** The body screen, for {@code body}, with what {@code remedy} (if any) could help marked. */
	private static void open(ServerPlayer player, LivingEntity body, @Nullable Remedy remedy, boolean look) {
		open(player, body, remedy, look, null);
	}

	/** {@link #open}; with {@code satchel}, the hand holding a healer's satchel, its medicine in a row along the foot. */
	private static void open(ServerPlayer player, LivingEntity body, @Nullable Remedy remedy, boolean look, @Nullable InteractionHand satchel) {
		BodyPlan plan = BodyPlan.of(body);
		if (satchel != null && (plan == null || !ServerPlayNetworking.canSend(player, OpenBody.TYPE))) {
			// (no screen to show: the satchel's best for the worst, as sneak + use)
			startSatchelWorst(player, body, satchel, false);
			return;
		}
		if (plan == null || !ServerPlayNetworking.canSend(player, OpenBody.TYPE)) {
			if (remedy == null) {
				return;
			}
			// (no screen to show: the worst part, as sneak + use)
			InteractionHand hand = hand(player, remedy);
			if (hand != null) {
				startWorst(player, body, remedy, hand, false);
			}
			return;
		}
		List<Integer> parts = new ArrayList<>();
		List<Float> points = new ArrayList<>();
		List<Float> caps = new ArrayList<>();
		List<Integer> states = new ArrayList<>();
		int broken = Breaks.broken(body), splinted = Breaks.splinted(body), bleeding = Bleeding.bleeding(body), festering = Bleeding.festering(body);
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			int bit = Breaks.bit(part);
			int state = 0;
			state |= (broken & bit) != 0 ? BROKEN : 0;
			state |= (bleeding & bit) != 0 ? BLEEDING : 0;
			state |= (bleeding & bit) != 0 ? Bleeding.heavy(body, part) << HEAVY_SHIFT : 0;
			state |= (festering & bit) != 0 ? FESTERING : 0;
			state |= (splinted & bit) != 0 ? SPLINTED : 0;
			state |= Bleeding.dressed(body, part) ? BANDAGED : 0;
			state |= Breaks.missing(body, part) ? MISSING : 0;
			state |= remedy != null && helps(remedy, body, part) ? HELPS : 0;
			state |= satchel != null && satchelBest(player, body, part, player.getItemInHand(satchel)) != null ? HELPS : 0;
			parts.add(part.ordinal());
			points.add(Wounds.points(body, part));
			caps.add(Wounds.cap(body, plan, i));
			states.add(state);
		}
		Kit kit = satchel == null ? Kit.NONE : kit(player, body, plan, player.getItemInHand(satchel));
		ServerPlayNetworking.send(player, new OpenBody(body.getId(), body.getDisplayName().getString(), plan.ordinal(), parts, points, caps, states, look, kit));
	}

	/** The hand holding {@code remedy} (the main hand first). */
	private static @Nullable InteractionHand hand(Player player, Remedy remedy) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (remedy(player.getItemInHand(hand), player.level()) == remedy) {
				return hand;
			}
		}
		return null;
	}

	/** A part picked on the body screen ({@link Treat}): checked again here, then treated. */
	private static void picked(ServerPlayer player, int id, int ordinal, int kit) {
		if (ordinal < -1 || ordinal >= BodyPart.values().length || Downed.isDowned(player) || !player.isAlive()) {
			return;
		}
		Entity entity = player.level().getEntity(id);
		if (!(entity instanceof LivingEntity body) || !body.isAlive() || body != player && !player.isWithinEntityInteractionRange(body, REACH_SLACK)) {
			return;
		}
		InteractionHand satchel = satchelHand(player);
		if (satchel != null && (kit >= 0 || ordinal < 0 || remedyHand(player) == null)) {
			pickedFromSatchel(player, body, ordinal < 0 ? null : BodyPart.values()[ordinal], kit, satchel);
			return;
		}
		if (ordinal < 0) {
			return;
		}
		BodyPart part = BodyPart.values()[ordinal];
		for (InteractionHand hand : InteractionHand.values()) {
			Remedy remedy = remedy(player.getItemInHand(hand), player.level());
			if (remedy != null && remedy.screen()) {
				if (helps(remedy, body, part)) {
					start(player, body, part, remedy, hand, false);
				} else {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.cannot_help", part.displayName(),
						Component.translatable(remedy.key())).withStyle(ChatFormatting.GRAY));
				}
				return;
			}
		}
	}

	private static void start(ServerPlayer player, LivingEntity body, @Nullable BodyPart part, Remedy remedy, InteractionHand hand, boolean sneak) {
		start(player, body, part, remedy, hand, sneak, null);
	}

	/** {@link #start}, with {@code kit} drawn from the healer's satchel in {@code hand} (null: the medicine in hand). */
	private static void start(ServerPlayer player, LivingEntity body, @Nullable BodyPart part, Remedy remedy, InteractionHand hand, boolean sneak,
		net.minecraft.world.item.@Nullable Item kit) {
		Session old = SESSIONS.get(player.getUUID());
		if (old != null && old.target == body && old.part == part && old.remedy == remedy && old.kit == kit) {
			// (already at it: use repeats while held)
			return;
		}
		int need = need(player, remedy);
		if (body == player && Downed.isDowned(player)) {
			// (lying down, hands that shake: it takes twice as long)
			need *= DOWNED_SLOWER;
		}
		Session s = new Session(body, part, remedy, hand, player.position(), sneak, need, false, player.level().getGameTime());
		s.kit = kit;
		SESSIONS.put(player.getUUID(), s);
		announce(player, body, part, remedy, kit);
	}

	/** How long {@code remedy} takes {@code player}: their skill, a quarter less with a satchel carried; a drink as long as drinking takes. */
	private static int need(Player player, Remedy remedy) {
		return remedy == Remedy.DRINK ? remedy.ticks : Satchel.shorten(player, MedicineSkill.ticks(player, remedy.ticks));
	}

	private static void announce(ServerPlayer player, LivingEntity body, @Nullable BodyPart part, Remedy remedy) {
		announce(player, body, part, remedy, null);
	}

	/** What a treatment is done with, in words: the remedy, or a drink from the satchel by its own name. */
	private static Component what(Remedy remedy, net.minecraft.world.item.@Nullable Item kit) {
		return remedy == Remedy.DRINK && kit != null ? new ItemStack(kit).getHoverName() : Component.translatable(remedy.key());
	}

	private static void announce(ServerPlayer player, LivingEntity body, @Nullable BodyPart part, Remedy remedy, net.minecraft.world.item.@Nullable Item kit) {
		Component what = part == null ? body.getDisplayName() : part.displayName();
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.treating", what(remedy, kit), what)
			.withStyle(ChatFormatting.GRAY));
		if (body instanceof ServerPlayer patient && patient != player) {
			patient.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.treated_by", player.getDisplayName(),
				what(remedy, kit)).withStyle(ChatFormatting.GRAY));
		}
	}

	private static void stopped(ServerPlayer player, Session s) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.treat_stopped").withStyle(ChatFormatting.GRAY));
	}

	// ---- the healer's satchel ----------------------------------------------------------------------------------------------
	/*
	 * Andy (2026-12-16): "medical items should be usable out of the satchel directly, so you can just use that and heal
	 * directly out of it, instead of pulling items out like a bundle". The satchel in hand is used as medicine: in the air
	 * for your own body, on someone for theirs, sneak for the worst wound, held on someone to kneel and treat. It picks
	 * what it holds that's best for a part ({@link #satchelBest}); the body screen shows what it holds in a row to pick
	 * another by hand, and its drinks are drunk from there.
	 */

	/** What to try first for each kind of hurt, best first: a heavy bleed, a cut, festering or dirt, a break, a burn, a plain hurt. */
	private static final List<java.util.function.Supplier<net.minecraft.world.item.Item>> FOR_HEAVY = List.of(() -> MedicineItems.WINDLASS,
		() -> MedicineItems.NEEDLE_AND_THREAD, () -> MedicineItems.LINEN_BANDAGE, () -> MedicineItems.YARROW_POWDER, () -> MedicineItems.CLEAN_RAG,
		() -> MedicineItems.GRASS_BANDAGE, () -> MedicineItems.RAG);
	private static final List<java.util.function.Supplier<net.minecraft.world.item.Item>> FOR_CUT = List.of(() -> MedicineItems.LINEN_BANDAGE,
		() -> MedicineItems.YARROW_POWDER, () -> MedicineItems.CLEAN_RAG, () -> MedicineItems.GRASS_BANDAGE, () -> MedicineItems.RAG,
		() -> MedicineItems.NEEDLE_AND_THREAD, () -> MedicineItems.WINDLASS);
	private static final List<java.util.function.Supplier<net.minecraft.world.item.Item>> FOR_DIRT = List.of(() -> MedicineItems.GARLIC_POULTICE);
	private static final List<java.util.function.Supplier<net.minecraft.world.item.Item>> FOR_BREAK = List.of(() -> MedicineItems.SPLINT,
		() -> MedicineItems.KNITBONE_POULTICE);
	private static final List<java.util.function.Supplier<net.minecraft.world.item.Item>> FOR_BURN = List.of(() -> MedicineItems.BURN_SALVE);
	private static final List<java.util.function.Supplier<net.minecraft.world.item.Item>> FOR_HURT = List.of(() -> MedicineItems.LINEN_BANDAGE,
		() -> MedicineItems.CLEAN_RAG, () -> MedicineItems.GRASS_BANDAGE, () -> MedicineItems.RAG);

	/** A pick out of the satchel: the item, the remedy it is, and the part (null: the whole body). */
	record SatchelPick(net.minecraft.world.item.Item item, Remedy remedy, @Nullable BodyPart part) {
	}

	/** The hand holding a healer's satchel (the main hand first), or null. */
	static @Nullable InteractionHand satchelHand(Player player) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (player.getItemInHand(hand).getItem() instanceof Satchel.SatchelItem) {
				return hand;
			}
		}
		return null;
	}

	/** The hand holding medicine with a body screen of its own (the main hand first), or null. */
	private static @Nullable InteractionHand remedyHand(Player player) {
		for (InteractionHand hand : InteractionHand.values()) {
			Remedy remedy = remedy(player.getItemInHand(hand), player.level());
			if (remedy != null && remedy.screen()) {
				return hand;
			}
		}
		return null;
	}

	/** The remedy {@code item} from a satchel is on {@code body} given by {@code healer}: a drink is drunk by the healer alone. */
	static @Nullable Remedy satchelRemedy(net.minecraft.world.item.Item item, Player healer, LivingEntity body) {
		if (item instanceof MedicineItems.MedicineItem medicine) {
			return medicine.remedy();
		}
		if (item == MedicineItems.POPPY_SYRUP && body != healer) {
			return Remedy.POPPY;
		}
		if (item instanceof MedicineItems.DrinkItem || item instanceof MedicineItems.SickbedItem) {
			return body == healer ? Remedy.DRINK : null;
		}
		return null;
	}

	/** The best of what {@code satchel} holds for {@code part} of {@code body}, or null if nothing in it helps that part. */
	static @Nullable SatchelPick satchelBest(Player healer, LivingEntity body, BodyPart part, ItemStack satchel) {
		List<net.minecraft.world.item.Item> held = Satchel.kinds(satchel);
		if (held.isEmpty() || BodyPlan.of(body) == null || BodyPlan.of(body).index(part) < 0) {
			return null;
		}
		int bit = Breaks.bit(part);
		boolean bleeding = (Bleeding.bleeding(body) & bit) != 0;
		List<List<java.util.function.Supplier<net.minecraft.world.item.Item>>> order = new ArrayList<>();
		if (bleeding && Bleeding.heavy(body, part) > 0) {
			order.add(FOR_HEAVY);
		}
		if (bleeding) {
			order.add(FOR_CUT);
		}
		if (((Bleeding.festering(body) | Bleeding.dirty(body)) & bit) != 0) {
			order.add(FOR_DIRT);
		}
		if ((Breaks.broken(body) & bit) != 0) {
			order.add(FOR_BREAK);
		}
		if (Herbal.salvable(body, part)) {
			order.add(FOR_BURN);
		}
		order.add(FOR_HURT);
		for (List<java.util.function.Supplier<net.minecraft.world.item.Item>> list : order) {
			for (java.util.function.Supplier<net.minecraft.world.item.Item> want : list) {
				net.minecraft.world.item.Item item = want.get();
				if (!held.contains(item)) {
					continue;
				}
				Remedy remedy = satchelRemedy(item, healer, body);
				if (remedy != null && remedy.part && helps(remedy, body, part)) {
					return new SatchelPick(item, remedy, part);
				}
			}
		}
		// (anything else it holds that helps the part, in the order it holds them)
		for (net.minecraft.world.item.Item item : held) {
			Remedy remedy = satchelRemedy(item, healer, body);
			if (remedy != null && remedy.part && helps(remedy, body, part)) {
				return new SatchelPick(item, remedy, part);
			}
		}
		return null;
	}

	/**
	 * The satchel's pick for {@code body}'s worst wound: the worst part it can help (a stump, a heavy bleed, festering, a cut,
	 * then the least whole, as {@link #worst}) and its best for it; with nothing for a part, smelling salts for someone
	 * downed. Null if nothing it holds helps.
	 */
	static @Nullable SatchelPick satchelPick(Player healer, LivingEntity body, ItemStack satchel) {
		BodyPlan plan = BodyPlan.of(body);
		if (plan == null) {
			return null;
		}
		SatchelPick best = null;
		float bestScore = Float.MAX_VALUE;
		int stumps = Bleeding.stumps(body);
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			SatchelPick pick = satchelBest(healer, body, part, satchel);
			if (pick == null) {
				continue;
			}
			int bit = Breaks.bit(part);
			float score = Wounds.fraction(body, part);
			if ((stumps & bit) != 0) {
				score -= 30.0F;
			} else if (Bleeding.heavy(body, part) > 0 && (Bleeding.bleeding(body) & bit) != 0) {
				score -= 25.0F;
			} else if ((Bleeding.festering(body) & bit) != 0) {
				score -= 20.0F;
			} else if ((Bleeding.bleeding(body) & bit) != 0) {
				score -= 10.0F;
			} else if ((Breaks.broken(body) & bit) != 0) {
				score -= 5.0F;
			}
			if (score < bestScore) {
				bestScore = score;
				best = pick;
			}
		}
		if (best == null && Satchel.countOf(satchel, MedicineItems.SMELLING_SALTS) > 0 && helpsBody(Remedy.SALTS, healer, body)) {
			best = new SatchelPick(MedicineItems.SMELLING_SALTS, Remedy.SALTS, null);
		}
		return best;
	}

	/** The satchel's row for the body screen ({@link Kit}). */
	private static Kit kit(Player healer, LivingEntity body, BodyPlan plan, ItemStack satchel) {
		List<net.minecraft.world.item.Item> held = Satchel.kinds(satchel);
		List<Integer> items = new ArrayList<>(), counts = new ArrayList<>(), helps = new ArrayList<>(), best = new ArrayList<>();
		for (net.minecraft.world.item.Item item : held) {
			Remedy remedy = satchelRemedy(item, healer, body);
			int mask = 0;
			if (remedy != null && remedy.part) {
				for (int i = 0; i < plan.size(); i++) {
					if (helps(remedy, body, plan.part(i))) {
						mask |= 1 << i;
					}
				}
			} else {
				// (on the whole body, or drunk; a drink offered someone else does nothing)
				mask |= Kit.WHOLE;
				if (remedy != null && helpsBody(remedy, healer, body)) {
					mask |= Kit.USABLE;
				}
			}
			items.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getId(item));
			counts.add(Satchel.countOf(satchel, item));
			helps.add(mask);
		}
		for (int i = 0; i < plan.size(); i++) {
			SatchelPick pick = satchelBest(healer, body, plan.part(i), satchel);
			best.add(pick == null ? -1 : held.indexOf(pick.item()));
		}
		return new Kit(items, counts, helps, best);
	}

	/** The healer's satchel used in the air ({@link Satchel.SatchelItem}): your own body screen with its row, or sneak: your worst wound. */
	static void useSatchelOnSelf(ServerPlayer player, InteractionHand hand) {
		if (Downed.isDowned(player)) {
			// (lying there: Downed's slack hands hand it to downedUse, worst wound first)
			return;
		}
		if (player.isShiftKeyDown()) {
			startSatchelWorst(player, player, hand, true);
		} else {
			open(player, player, null, false, hand);
		}
	}

	private static void startSatchelWorst(ServerPlayer player, LivingEntity body, InteractionHand hand, boolean sneak) {
		SatchelPick pick = satchelPick(player, body, player.getItemInHand(hand));
		if (pick == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.satchel_nothing", body.getDisplayName())
				.withStyle(ChatFormatting.GRAY));
			return;
		}
		start(player, body, pick.part(), pick.remedy(), hand, sneak, pick.item());
	}

	/** The healer's satchel used on someone: as medicine is, its pick for their worst wound held, the body screen on a tap. */
	private static InteractionResult satchelOnEntity(Player player, Level world, InteractionHand hand, LivingEntity body, ItemStack satchel) {
		if (hand == InteractionHand.OFF_HAND && !player.getMainHandItem().isEmpty()) {
			// (one carried in the off hand treats others only with nothing in the main: talking, trading and fighting go on)
			return InteractionResult.PASS;
		}
		if (world.isClientSide() || !(player instanceof ServerPlayer server)) {
			return InteractionResult.SUCCESS;
		}
		boolean sneak = player.isShiftKeyDown();
		SatchelPick pick = satchelPick(server, body, satchel);
		if (Downed.isDowned(body) && sneak && pick == null) {
			// (nothing it can do for them: a revive needs the hold anyway)
			return InteractionResult.PASS;
		}
		long now = world.getGameTime();
		Session old = SESSIONS.get(server.getUUID());
		if (old != null && !old.hold && old.target == body) {
			// (already at a part picked on the body screen)
			return InteractionResult.SUCCESS;
		}
		if (old != null && old.hold && old.target == body && old.hand == hand && old.kit != null) {
			// still holding use on them (the client repeats it while held)
			old.held = now;
			return InteractionResult.SUCCESS;
		}
		if (pick == null) {
			// nothing in it helps them: the body screen, to see what's wrong
			open(server, body, null, false, hand);
			return InteractionResult.SUCCESS;
		}
		Session s = new Session(body, pick.part(), pick.remedy(), hand, server.position(), sneak, need(server, pick.remedy()), true, now);
		s.kit = pick.item();
		SESSIONS.put(server.getUUID(), s);
		return InteractionResult.SUCCESS;
	}

	/** Something picked on the body screen opened with a satchel: {@code kit} (a registry id, -1: its best) on {@code part} (null: the whole body). */
	private static void pickedFromSatchel(ServerPlayer player, LivingEntity body, @Nullable BodyPart part, int kit, InteractionHand hand) {
		ItemStack satchel = player.getItemInHand(hand);
		net.minecraft.world.item.Item item = kit < 0 ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.byId(kit);
		if (item != null && Satchel.countOf(satchel, item) <= 0) {
			return;
		}
		if (part == null) {
			Remedy remedy = item == null ? null : satchelRemedy(item, player, body);
			if (remedy == null || remedy.part || !helpsBody(remedy, player, body)) {
				return;
			}
			start(player, body, null, remedy, hand, false, item);
			return;
		}
		SatchelPick pick;
		if (item == null) {
			pick = satchelBest(player, body, part, satchel);
		} else {
			Remedy remedy = satchelRemedy(item, player, body);
			pick = remedy != null && remedy.part && helps(remedy, body, part) ? new SatchelPick(item, remedy, part) : null;
		}
		if (pick == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.satchel_cannot", part.displayName())
				.withStyle(ChatFormatting.GRAY));
			return;
		}
		start(player, body, part, pick.remedy(), hand, false, pick.item());
	}

	// ---- the channel ------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (SESSIONS.isEmpty()) {
			return;
		}
		// (a copy: finishing one can hurt someone, and a hurt ends sessions)
		for (Map.Entry<UUID, Session> e : new ArrayList<>(SESSIONS.entrySet())) {
			UUID id = e.getKey();
			Session s = e.getValue();
			if (SESSIONS.get(id) != s) {
				continue;
			}
			ServerPlayer player = server.getPlayerList().getPlayer(id);
			if (player == null || !player.isAlive() || Downed.isDowned(player) && (s.target != player || !Downed.awake(player))
				|| !(player.level() instanceof ServerLevel level)) {
				SESSIONS.remove(id);
				continue;
			}
			LivingEntity body = s.target;
			if (s.hold) {
				// (0.15.99) held use on someone: let go, it stops (or, a tap, the body screen)
				if (level.getGameTime() - s.held > Downed.REVIVE_GRACE) {
					SESSIONS.remove(id);
					if (s.begun && !s.over) {
						stopped(player, s);
					} else if (s.held - s.start < Downed.TAP_TICKS && body.isAlive() && player.isWithinEntityInteractionRange(body, REACH_SLACK)) {
						tapped(player, s);
					}
					continue;
				}
				if (s.over) {
					continue;
				}
				if (!s.begun) {
					if (s.held - s.start < Downed.TAP_TICKS) {
						continue;
					}
					if (!body.isAlive()) {
						SESSIONS.remove(id);
						continue;
					}
					if (!begin(player, s)) {
						s.over = true;
						continue;
					}
				}
			}
			ItemStack stack = player.getItemInHand(s.hand);
			boolean spoiled = !body.isAlive() || body.isRemoved() || body.level() != level
				|| !(s.kit != null ? stack.getItem() instanceof Satchel.SatchelItem && Satchel.countOf(stack, s.kit) > 0 : remedy(stack, level) == s.remedy)
				|| player.position().distanceTo(s.from) > MOVE_LIMIT
				|| body != player && (body.position().distanceTo(s.targetFrom) > MOVE_LIMIT || !player.isWithinEntityInteractionRange(body, REACH_SLACK))
				|| s.sneak && !player.isShiftKeyDown()
				|| s.part != null && !helps(s.remedy, body, s.part)
				|| s.part == null && !helpsBody(s.remedy, player, body);
			if (spoiled) {
				SESSIONS.remove(id);
				stopped(player, s);
				continue;
			}
			if (!s.resumed) {
				// (0.21.39) let go before, at the same part with the same remedy: the bar carries on where it stopped
				s.resumed = true;
				s.ticks = Math.min(HoldProgress.get(id, job(s)), s.need - 1);
			}
			s.ticks++;
			HoldProgress.set(id, job(s), s.ticks);
			// (0.15.99) down on one knee at their side (lying downed, they tend themselves where they lie)
			if (!Downed.isDowned(player)) {
				Tending.keep(player, body);
			}
			if (s.ticks % WORK_TICKS == 0) {
				player.swing(s.hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), s.remedy == Remedy.DRINK ? SoundEvents.GENERIC_DRINK.value() : SoundEvents.WOOL_PLACE,
					SoundSource.PLAYERS, 0.5F, 0.8F + level.getRandom().nextFloat() * 0.4F);
			}
			if (s.ticks < s.need) {
				if (s.ticks % 2 == 0) {
					HudBar.hold(player, "treating", s.ticks / (float) s.need, HudBar.GREY,
						Component.translatable("bar.jaymospowers.treating", what(s.remedy, s.kit)), true);
				}
				continue;
			}
			if (s.hold) {
				// (held: let go before the next)
				s.over = true;
			} else {
				SESSIONS.remove(id);
			}
			HoldProgress.forget(id, job(s));
			if (s.kit == null) {
				apply(level, player, s, stack);
				continue;
			}
			// out of the satchel: one of what it holds is used, and what's left of it goes back in
			ItemStack drawn = Satchel.first(stack, s.kit);
			if (drawn.isEmpty()) {
				stopped(player, s);
				continue;
			}
			try {
				apply(level, player, s, drawn);
			} finally {
				Satchel.putBack(stack, s.kit, drawn);
			}
		}
	}

	/** The treatment done: what the remedy does, and what it costs. */
	private static void apply(ServerLevel level, ServerPlayer player, Session s, ItemStack stack) {
		LivingEntity body = s.target;
		BodyPart part = s.part;
		net.minecraft.world.item.Item used = stack.getItem();
		Component done = Component.translatable("message.jaymospowers.wounds.treated." + s.remedy.name().toLowerCase(java.util.Locale.ROOT),
			part == null ? body.getDisplayName() : part.displayName());
		switch (s.remedy) {
			case BANDAGE, RAG, CLEAN_RAG -> {
				boolean rag = s.remedy != Remedy.BANDAGE;
				int limbs = !rag ? BANDAGE_LIMBS : used == MedicineItems.GRASS_BANDAGE ? GRASS_BANDAGE_LIMBS : RAG_LIMBS;
				// the part picked first, then the worst others this dressing can help, all in the one go
				for (BodyPart next = part != null ? part : worst(s.remedy, body); next != null && limbs-- > 0; next = limbs > 0 ? worst(s.remedy, body) : null) {
					boolean heavy = Bleeding.heavy(body, next) > 0 && (Bleeding.bleeding(body) & Breaks.bit(next)) != 0;
					if (!Bleeding.stem(body, next, 1)) {
						// a heavy bleed: the whole dressing is packed into it, a layer gone, and it still bleeds
						Bleeding.pack(body, next, s.remedy == Remedy.RAG, rag);
						done = Component.translatable("message.jaymospowers.wounds.packed", next.displayName(), Bleeding.heavy(body, next));
						break;
					}
					// (0.15.49) Field Dresser: a better dressing. (0.19.24) a clean rag looks like a rag but is not dirty
					Bleeding.dress(body, next, MedicineSkill.dressing(player, rag ? RAG_HEAL : BANDAGE_HEAL), rag ? RAG_TICKS : BANDAGE_TICKS,
						s.remedy == Remedy.RAG, rag);
					if (heavy) {
						// (its last layer: the dressing that stemmed it goes no further)
						break;
					}
				}
				dressingRegen(body, used == MedicineItems.LINEN_BANDAGE ? 1 : used == MedicineItems.GRASS_BANDAGE ? 0 : -1);
				stack.consume(1, player);
			}
			case YARROW -> {
				if (!Bleeding.stem(body, part, 1)) {
					done = Component.translatable("message.jaymospowers.wounds.packed", part.displayName(), Bleeding.heavy(body, part));
				}
				// (survival picks: LSO's healing herbs) and the part heals a little over time
				// (a Druid with the plant's Field Guide page: stronger, Herbal.hand)
				Herbal.mendOver(body, part, Herbal.HERB_HEAL * Herbal.hand(player, "yarrow"), Herbal.HERB_TICKS);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GRASS_BREAK, SoundSource.PLAYERS, 0.7F, 1.2F);
				stack.consume(1, player);
			}
			case KNITBONE -> {
				Herbal.knit(body, part, Herbal.hand(player, "comfrey"));
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.SLIME_BLOCK_PLACE, SoundSource.PLAYERS, 0.6F, 1.2F);
				stack.consume(1, player);
			}
			case SALVE -> {
				Herbal.salve(body, part, Herbal.hand(player, "plantain"));
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.4F, 1.6F);
				stack.consume(1, player);
			}
			case GARLIC -> {
				Bleeding.clean(body, part, Math.round(Herbal.GARLIC_WARD_TICKS * Herbal.hand(player, "wild_garlic")));
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GRASS_BREAK, SoundSource.PLAYERS, 0.7F, 0.8F);
				stack.consume(1, player);
			}
			case SPLINT -> {
				if (Breaks.splint(body, part) && MedicineSkill.bonesetter(player)) {
					// (0.15.49) Bonesetter: set well, the limb starts to mend at once
					Wounds.healPart(body, part, MedicineSkill.BONESETTER_HEAL);
				}
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.8F, 0.9F);
				stack.consume(1, player);
			}
			case NEEDLE -> {
				if (!Bleeding.stem(body, part, Bleeding.NEEDLE_LAYERS)) {
					done = Component.translatable("message.jaymospowers.wounds.packed", part.displayName(), Bleeding.heavy(body, part));
				}
				Wounds.hurtPart(body, part, MedicineSkill.hurt(player, NEEDLE_HURT), null);
				stack.hurtAndBreak(1, player, s.hand);
			}
			case WINDLASS -> {
				boolean stump = Breaks.missing(body, part);
				Bleeding.windlass(body, part);
				if (!stump) {
					Wounds.hurtPart(body, part, MedicineSkill.hurt(player, WINDLASS_HURT), null);
				}
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.LEAD_TIED, SoundSource.PLAYERS, 0.8F, 0.7F);
				stack.consume(1, player);
			}
			case CAUTERY -> {
				Bleeding.stop(body, part, true);
				Wounds.hurtPart(body, part, MedicineSkill.hurt(player, CAUTERY_BURN), null);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 1.0F, 0.8F);
				level.sendParticles(ParticleTypes.SMOKE, body.getX(), body.getY() + body.getBbHeight() * 0.5, body.getZ(), 10, 0.2, 0.2, 0.2, 0.01);
				// (the flesh takes the heat out of it)
				cool(stack);
				stack.hurtAndBreak(1, player, s.hand);
			}
			case SPIRITS, HONEY -> {
				Bleeding.clean(body, part);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.PLAYERS, 0.5F, 1.4F);
				stack.consume(1, player);
				player.getInventory().placeItemBackInInventory(new ItemStack(Items.GLASS_BOTTLE), Prediction.SERVER_ONLY);
			}
			case SALTS -> {
				Pain.jolt(body);
				if (Downed.passedOut(body) && body instanceof Player) {
					// (a deep swoon: a chance, and the whole vial)
					stack.hurtAndBreak(stack.getMaxDamage() - stack.getDamageValue(), player, s.hand);
					// (0.15.49) Lifesaver: they always come to
					if (!MedicineSkill.lifesaver(player) && level.getRandom().nextFloat() >= ROUSE_CHANCE) {
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.salts_failed", body.getDisplayName())
							.withStyle(ChatFormatting.GRAY));
						return;
					}
				} else {
					stack.hurtAndBreak(1, player, s.hand);
				}
				if (Downed.rouse(level, body, SALTS_HEALTH)) {
					body.addEffect(new MobEffectInstance(MobEffects.SPEED, SALTS_SPEED_TICKS, 0));
					body.addEffect(new MobEffectInstance(MobEffects.NAUSEA, SALTS_DAZE_TICKS, 0));
					MedicineSkill.broughtRound(player, body);
					if (body != player) {
						for (BiConsumer<ServerPlayer, LivingEntity> listener : Downed.BROUGHT_ROUND_LISTENERS) {
							listener.accept(player, body);
						}
					}
				}
			}
			case LEECHES -> {
				Wounds.hurtPart(body, BodyPart.BODY, LEECH_COST, null);
				Pain.leeches(body);
				if (MedicineSkill.bleedBadBlood(player, body)) {
					// (0.15.49) a Plague Doctor's leeches draw out the plague and poison
					level.sendParticles(ParticleTypes.SQUID_INK, body.getX(), body.getY() + body.getBbHeight() * 0.5, body.getZ(), 8, 0.2, 0.2, 0.2, 0.01);
					done = Component.translatable("message.jaymospowers.wounds.leeches_bad_blood", body.getDisplayName());
				}
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.PLAYERS, 0.6F, 1.3F);
				stack.consume(1, player);
			}
			case METAL -> {
				Bleeding.stop(body, part, false);
				Breaks.splint(body, part);
				Wounds.healPart(body, part, METAL_HEAL);
				level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.ANVIL_USE, SoundSource.PLAYERS, 0.5F, 1.6F);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, body.getX(), body.getY() + body.getBbHeight() * 0.5, body.getZ(), 8, 0.2, 0.3, 0.2, 0.05);
				stack.consume(1, player);
			}
			case POPPY -> {
				stack.consume(1, player);
				player.getInventory().placeItemBackInInventory(new ItemStack(Items.GLASS_BOTTLE), Prediction.SERVER_ONLY);
				Pain.poppy(level, body);
			}
			case DRINK -> {
				// drunk as from the hand: its effects, the food in it, and its bowl or bottle back
				net.minecraft.world.item.component.UseRemainder rest = stack.get(DataComponents.USE_REMAINDER);
				Component drunk = stack.getHoverName();
				ItemStack one = stack.copyWithCount(1);
				stack.consume(1, player);
				one.finishUsingItem(level, player);
				if (rest != null) {
					player.getInventory().placeItemBackInInventory(rest.convertInto().create(), Prediction.SERVER_ONLY);
				}
				done = Component.translatable("message.jaymospowers.wounds.treated.drink", drunk);
			}
		}
		player.sendOverlayMessage(done.copy().withStyle(ChatFormatting.GREEN));
		if (s.remedy == Remedy.DRINK) {
			// (a drink is no one tended)
			return;
		}
		// (0.19.24) the stack in hand ran out: the next of it comes from a healer's satchel
		if (player.getItemInHand(s.hand).isEmpty()) {
			Satchel.refill(player, s.hand, used);
		}
		// (0.15.49) a little Survival experience (Kingdoms)
		MedicineSkill.treated(player);
		for (BiConsumer<ServerPlayer, LivingEntity> listener : ANY_TENDED_LISTENERS) {
			listener.accept(player, body);
		}
		if (body != player) {
			for (BiConsumer<ServerPlayer, LivingEntity> listener : TENDED_LISTENERS) {
				listener.accept(player, body);
			}
		}
	}
}
