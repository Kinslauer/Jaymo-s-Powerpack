package com.jaymoskingdoms;

import com.jaymoskingdoms.night.vampires.Accusations;
import com.jaymoskingdoms.player.faith.Patrons;
import com.jaymoskingdoms.player.faith.Rites;
import com.jaymoskingdoms.player.faith.Turning;
import com.jaymoskingdoms.player.training.Lessons;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.454) Andy: "move some of these options to the interact menu" (Ask the way plus the action options). What used to
 * be talk-menu answers that do something rather than say something are buttons on MCA's Interact page now, each shown
 * only when it applies: seek an audience (a ruler, or a realm's guard who walks you there, {@link Audiences}), a
 * pedlar's wares and tribute to a tribe ({@link Pedlars}, {@link Tribes}), and a sworn captain sent spying or raiding
 * ({@link SwornCaptains}). (0.7.498) Ask about Money ({@link MoneyTalk}). Ask the Way ({@link Directions}) has its own page.
 * <p>Which apply is worked out here as you right-click a villager and sent ahead of MCA's screen ({@link Offered}); the
 * client hides the rest ({@code McaActionButtonsMixin}). A button pressed comes back as MCA command {@code act.<action>}
 * ({@code McaCommandMixin}), checked again here before it's done.
 */
public final class InteractActions {
	/** MCA's command prefix, and the actions in the order their buttons stand. */
	public static final String COMMAND = "act.";
	public static final String AUDIENCE = "audience", WARES = "wares", TRIBUTE = "tribute", SPY = "spy", RAID = "raid", PLANT = "plant";
	/** (0.7.498) Ask about Money: emeralds or coin ({@link MoneyTalk}). */
	public static final String MONEY = "money";
	/** (0.7.513) The cleric's Leaving Rite ({@link Rites}). */
	public static final String RITE = "rite";
	/** (0.7.519) Hear the Envoy: a realm's envoy waiting in a player's hall ({@link Envoys}). */
	public static final String ENVOY = "envoy";
	/** (0.7.523) Keep Your Word: hand over what you promised to bring ({@link Promises}). */
	public static final String PROMISE = "promise";
	/** Ask About the Old War: a court wizard tells the story of the long defence, as a film ({@code LoreFilms}). */
	public static final String STORY = "story";
	/** Talk Them Round ({@link Persuasion}), Make a Night of It ({@link Carousing}), Ask for Lessons ({@link Lessons}), Consult ({@link Research}),
	 * Ask a Favour ({@link StartPerks}), Where Were You ({@link Liars}), Show Papers ({@link ForgedPapers}) and Ask for Alms ({@link Lifestyle}). */
	public static final String ROUND = "round", NIGHT = "night", TEACH = "teach", CONSULT = "consult", FAVOUR = "favour", ALIBI = "alibi", PAPERS = "papers", ALMS = "alms";
	/** Show the Lord's Seal and Show a Deed: the other two forged papers ({@link ForgedPapers}). */
	public static final String SEAL = "seal", DEED = "deed";
	/** Take the Helm and Hire as Captain: someone else to sail your ship ({@link Helmsmen}). */
	public static final String HELM = Helmsmen.HELM, HIRE_HELM = Helmsmen.HIRE;
	/** Buy Passage: aboard a blossom trader lying off a harbour ({@link BlossomTraders}), or from a boatman out to the isles and back ({@link Ferries}). */
	public static final String PASSAGE = BlossomTraders.ACTION;
	/** Buy a Chart of the Isles: a Tideborn ashore sells a chart of the nearest island village ({@link Ferries}). */
	public static final String ISLE_CHART = Ferries.CHART_ACTION;
	/** Ask About Steel: a Blossom smith tells the next step of their steel ({@link BlossomSteel}). */
	public static final String STEEL = BlossomSteel.ACTION;
	/** Clean the Goods: a speakeasy's fence takes the realms' marks off stolen things, for a cut ({@link StolenGoods}). */
	public static final String CLEAN = "clean";
	/** Ask About the Weather: a cartographer tells which season is coming ({@link WeatherWise}). */
	public static final String WEATHER = "weather";
	/** Ask About the East: one who made the crossing tells of it, or says they never went ({@link MohkneeTravellers}). */
	public static final String EAST = MohkneeTravellers.ACTION;
	/** Ask About the Wok: a Mohknee cook teaches the wok and the steamer, for a small fee ({@link WokLessons}). */
	public static final String WOK = WokLessons.ACTION;
	/** Offer a Painting / Sell the Painting: a work in hand sold to a noble, or a stolen one to a fence ({@link ArtDealing}). */
	public static final String OFFER_WORK = ArtDealing.OFFER, FENCE_WORK = ArtDealing.FENCE;
	/** Ask for a Job (a fence), Commission a Sketch / Fine Work / Masterwork and Collect the Commission (a painter): {@link ArtDealing}, {@link Painters}. */
	public static final String FENCE_JOB = ArtDealing.JOB, COMMISSION_SKETCH = Painters.COMMISSION + "sketch", COMMISSION_FINE = Painters.COMMISSION + "fine",
		COMMISSION_MASTER = Painters.COMMISSION + "master", COLLECT_WORK = Painters.COLLECT;
	/** Buy Her: the raft trader sells you his raft ({@link TraderRafts}). */
	public static final String BUY_RAFT = TraderRafts.ACTION;
	/** Fit Parts: a smith fits brass implants, for coin (Jaymo's Powers' fitting menu, {@link com.jaymoskingdoms.tinker.ImplantFitting}). */
	public static final String FIT_PARTS = com.jaymoskingdoms.tinker.ImplantFitting.ACTION;
	/** Ask About the Sword: a great house's lord, on its named sword ({@link HouseBlades}). */
	public static final String HOUSE_BLADE = HouseBlades.ACTION;
	public static final List<String> ALL = List.of(AUDIENCE, WARES, TRIBUTE, SPY, RAID, PLANT, MONEY, RITE, ENVOY, PROMISE, STORY,
		ROUND, NIGHT, TEACH, CONSULT, FAVOUR, ALIBI, PAPERS, ALMS, SEAL, DEED, HELM, HIRE_HELM, PASSAGE, ISLE_CHART, STEEL, CLEAN, WEATHER, EAST, WOK,
		OFFER_WORK, FENCE_WORK, FENCE_JOB, COMMISSION_SKETCH, COMMISSION_FINE, COMMISSION_MASTER, COLLECT_WORK, BUY_RAFT, FIT_PARTS, HOUSE_BLADE);

	/** Which of {@link #ALL} a villager ({@code entityId}) offers the player now. */
	public record Offered(int entityId, List<String> actions) implements CustomPacketPayload {
		public static final Type<Offered> TYPE = new Type<>(JaymosKingdoms.id("interact_actions"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Offered> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Offered::entityId,
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Offered::actions,
			Offered::new);

		@Override
		public Type<Offered> type() {
			return TYPE;
		}
	}

	private InteractActions() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(Offered.TYPE, Offered.CODEC);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (!level.isClientSide() && hand == InteractionHand.MAIN_HAND && McaCompat.LOADED && entity instanceof Villager v
				&& player instanceof ServerPlayer sp && ServerPlayNetworking.canSend(sp, Offered.TYPE)) {
				ServerPlayNetworking.send(sp, new Offered(v.getId(), offered(sp, v)));
			}
			return InteractionResult.PASS;
		});
	}

	/** What {@code v} offers {@code player} on the Interact page. */
	static List<String> offered(ServerPlayer player, Villager v) {
		List<String> out = new ArrayList<>();
		for (String a : ALL) {
			if (offers(player, v, a)) {
				out.add(a);
			}
		}
		if (FarmFamily.is(v) && !v.isBaby()) {
			// (not a button of ours: MCA's Work button, shown for them as for family, McaFarmWorkButtonMixin)
			out.add(FarmFamily.WORK_OFFER);
		}
		return out;
	}

	static boolean offers(ServerPlayer player, LivingEntity v, String action) {
		return switch (action) {
			case AUDIENCE -> Rulers.is(v) || Audiences.canAsk(v);
			case WARES -> RoadTraders.is(v) || Pedlars.pedlar(v) || com.jaymoskingdoms.nether.CinderForge.ignis(v) || GreenMarket.merchant(v);
			case TRIBUTE -> Tribes.takesTribute(player, v);
			case SPY, RAID, PLANT -> SwornCaptains.takesOrders(player, v);
			case MONEY -> v instanceof Villager villager && Directions.offers(villager);
			case RITE -> Accusations.priest(v) && player.level() instanceof ServerLevel l && Turning.rite(player, Patrons.today(l.getServer())) != null;
			case ENVOY -> Envoys.hearable(player, v);
			case PROMISE -> v instanceof Villager villager && Promises.handable(player, villager);
			case STORY -> CourtWizards.is(v) && com.jaymoskingdoms.films.LoreFilms.canPlay(player);
			case ROUND -> Persuasion.offers(player, v);
			case NIGHT -> Carousing.offers(player, v);
			case TEACH -> Lessons.offers(player, v);
			case CONSULT -> Research.sage(v);
			case FAVOUR -> StartPerks.offers(player, v);
			case ALIBI -> Liars.askable(v);
			case PAPERS -> Liars.askable(v) && guardRealm(player, v) != null && ForgedPapers.holds(player, ForgedPapers.PASS);
			case ALMS -> Lifestyle.alms(player, v);
			case SEAL -> Liars.askable(v) && Downed.isGuard(v) && guardRealm(player, v) != null && ForgedPapers.holds(player, ForgedPapers.SEAL);
			case DEED -> Liars.askable(v) && Downed.isGuard(v) && guardRealm(player, v) != null && ForgedPapers.holds(player, ForgedPapers.DEED)
				&& !ForgedPapers.householder(player, guardRealm(player, v));
			case HELM -> Helmsmen.offersHelm(player, v);
			case HIRE_HELM -> Helmsmen.offersHire(player, v);
			case PASSAGE -> ShipRounds.offers(player, v) || BlossomTraders.offers(player, v) || SteamAirships.offers(player, v) || Ferries.offers(player, v);
			case ISLE_CHART -> Ferries.offersChart(player, v);
			case BUY_RAFT -> TraderRafts.offers(player, v);
			case FIT_PARTS -> com.jaymoskingdoms.tinker.ImplantFitting.offers(player, v);
			case STEEL -> BlossomSteel.offers(player, v);
			case EAST -> MohkneeTravellers.offers(player, v);
			case WOK -> WokLessons.offers(player, v);
			case HOUSE_BLADE -> HouseBlades.offers(player, v);
			case CLEAN -> v.entityTags().contains(Underworld.FENCE_TAG) && StolenGoods.carries(player, -1);
			case OFFER_WORK -> ArtDealing.offersBuy(player, v);
			case FENCE_WORK -> ArtDealing.offersFence(player, v);
			case FENCE_JOB -> ArtDealing.offersJob(v);
			case COMMISSION_SKETCH, COMMISSION_FINE, COMMISSION_MASTER -> Painters.offersCommission(player, v);
			case COLLECT_WORK -> Painters.offersCollect(player, v);
			case WEATHER -> WeatherWise.is(v) && KitchenCompat.season(v.level()) != null;
			default -> false;
		};
	}

	/**
	 * {@code player} pressed {@code action} on {@code v}'s Interact page: done if it still applies. What they say goes back
	 * (for MCA's chat), or null if they've nothing to say (or it no longer applies).
	 */
	public static @Nullable Component act(ServerPlayer player, PathfinderMob v, String action) {
		if (!offers(player, v, action)) {
			return null;
		}
		switch (action) {
			case AUDIENCE -> {
				if (Rulers.is(v)) {
					Rulers.audience(player, v);
				} else {
					Audiences.request(player, v);
				}
				return null;
			}
			case WARES -> {
				if (RoadTraders.is(v)) {
					// a road trader's counter: only what his packs hold
					RoadTraders.trade(player, v);
					return null;
				}
				if (com.jaymoskingdoms.nether.CinderForge.ignis(v) && v instanceof Villager villager) {
					// (0.7.478) Ignis Vael's wares
					com.jaymoskingdoms.nether.CinderForge.trade(player, villager);
					return null;
				}
				if (GreenMarket.merchant(v)) {
					// (0.7.490) a greenskin camp's market stall, priced in bent ingots
					GreenMarket.trade(player, v);
					return null;
				}
				Pedlars.trade(player, v);
				return null;
			}
			case TRIBUTE -> {
				return Tribes.tribute(player, v);
			}
			case SPY -> {
				return SwornCaptains.order(player, v, SwornCaptains.SPY_ANSWER);
			}
			case RAID -> {
				return SwornCaptains.order(player, v, SwornCaptains.RAID_ANSWER);
			}
			case PLANT -> {
				return SwornCaptains.order(player, v, SwornCaptains.PLANT_ANSWER);
			}
			case MONEY -> {
				return MoneyTalk.answer(player, (Villager)v);
			}
			case RITE -> {
				if (McaBridge.heartsOf((Villager)v, player) < Directions.REFUSE_HEARTS) {
					RefusalHints.hint(player, v, RefusalHints.Cause.DISLIKE);
					return Component.translatable("talk.jaymoskingdoms.rite.refuse");
				}
				Rites.offer(player, (Villager)v);
				return null;
			}
			case ENVOY -> {
				Envoys.hear(player, v);
				return null;
			}
			case PROMISE -> {
				return Promises.handOver(player, (Villager)v);
			}
			case STORY -> {
				com.jaymoskingdoms.films.LoreFilms.told(player, v);
				return null;
			}
			case ROUND -> {
				Persuasion.ask(player, (Villager)v);
				return null;
			}
			case NIGHT -> {
				Carousing.ask(player, v);
				return null;
			}
			case TEACH -> {
				Lessons.ask(player, v);
				return null;
			}
			case CONSULT -> {
				Research.open(player, v, null);
				return null;
			}
			case FAVOUR -> {
				StartPerks.ask(player, v);
				return null;
			}
			case ALIBI -> {
				Liars.alibiMenu(player, v);
				return null;
			}
			case PAPERS -> {
				if (player.level() instanceof ServerLevel level && guardRealm(player, v) != null) {
					ForgedPapers.atGate(level, player, v, guardRealm(player, v));
				}
				return null;
			}
			case ALMS -> {
				Lifestyle.giveAlms(player, v);
				return null;
			}
			case HELM -> {
				Helmsmen.talk(player, v);
				return null;
			}
			case HIRE_HELM -> {
				Helmsmen.hire(player, v);
				return null;
			}
			case PASSAGE -> {
				if (ShipRounds.offers(player, v)) {
					ShipRounds.talk(player, v);
					return null;
				}
				if (SteamAirships.offers(player, v)) {
					SteamAirships.talk(player, v);
					return null;
				}
				if (Ferries.offers(player, v)) {
					Ferries.talk(player, v);
					return null;
				}
				BlossomTraders.talk(player, v);
				return null;
			}
			case ISLE_CHART -> {
				Ferries.talkChart(player, v);
				return null;
			}
			case BUY_RAFT -> {
				TraderRafts.talk(player, v);
				return null;
			}
			case FIT_PARTS -> {
				com.jaymoskingdoms.tinker.ImplantFitting.ask(player, v);
				return null;
			}
			case STEEL -> {
				BlossomSteel.talk(player, v);
				return null;
			}
			case EAST -> {
				MohkneeTravellers.talk(player, v);
				return null;
			}
			case HOUSE_BLADE -> {
				HouseBlades.talk(player, v);
				return null;
			}
			case WOK -> {
				WokLessons.talk(player, v);
				return null;
			}
			case CLEAN -> {
				return StolenGoods.clean(player, v);
			}
			case OFFER_WORK -> {
				return ArtDealing.offer(player, v);
			}
			case FENCE_WORK -> {
				return ArtDealing.fence(player, v);
			}
			case FENCE_JOB -> {
				return ArtDealing.askJob(player, v);
			}
			case COMMISSION_SKETCH, COMMISSION_FINE, COMMISSION_MASTER -> {
				Artworks.Grade grade = Painters.commissionGrade(action);
				return grade == null ? null : Painters.commission(player, v, grade);
			}
			case COLLECT_WORK -> {
				return Painters.collect(player, v);
			}
			case WEATHER -> {
				WeatherWise.ask(player, (Villager)v);
				return null;
			}
			case SEAL, DEED -> {
				Faction realm = guardRealm(player, v);
				if (player.level() instanceof ServerLevel level && realm != null) {
					if (action.equals(SEAL)) {
						ForgedPapers.seal(level, player, v, realm);
					} else {
						ForgedPapers.deed(level, player, v, realm);
					}
				}
				return null;
			}
			default -> {
				return null;
			}
		}
	}

	/** The realm {@code guard} keeps the law for, or null. */
	private static @Nullable Faction guardRealm(ServerPlayer player, LivingEntity guard) {
		return player.level() instanceof ServerLevel level ? Theft.lawAt(level, guard.blockPosition()) : null;
	}
}
