package com.jaymoskingdoms.client.inhabitants;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.night.undead.SkeletonLord;
import com.jaymoskingdoms.inhabitants.BarrowBeetle;
import com.jaymoskingdoms.inhabitants.Bogre;
import com.jaymoskingdoms.inhabitants.Draugr;
import com.jaymoskingdoms.inhabitants.Impaler;
import com.jaymoskingdoms.inhabitants.ImpalerGear;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymoskingdoms.inhabitants.WarpedClam;
import com.jaymoskingdoms.inhabitants.Inhabitants;
import com.jaymoskingdoms.monsters.Monsters;
import com.jaymoskingdoms.monsters.SilverSkeleton;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * The renderers of Kingdoms' GeckoLib mobs ({@link Inhabitants}, and the silver skeleton and the Skeleton Lord). One line
 * per mob, an {@link InhabitantRenderer} with its file name, size, shadow and head bone; a mob whose look depends on its
 * state passes that state into the render state ({@code addRenderData}) and reads it back when its bones are set.
 */
public final class InhabitantsClient {
	/** The barrow beetle and the draugr are drawn at their models' size. */
	static final float BEETLE_SHADOW = 0.3F, DRAUGR_SHADOW = 0.5F, SILVER_SHADOW = 0.6F;
	/** The Bogre is drawn a quarter over its model's size (as Inhabitants draws it), with a wide shadow. */
	static final float BOGRE_SCALE = 1.25F, BOGRE_SHADOW = 1.25F;
	/** The Impaler and the Warped Clam are drawn at their models' size (as Inhabitants draws them). */
	static final float IMPALER_SHADOW = 0.9F, CLAM_SHADOW = 0.7F;
	/** The Skeleton Lord's model stands 5 blocks to its crown (8 to the staff's tip): drawn to his 2.9-block height. */
	static final float LORD_SCALE = 0.55F, LORD_SHADOW = 0.9F;
	/** The brood queen is drawn at her model's size (she grows by her own scale as she's hurt). */
	static final float QUEEN_SHADOW = 1.6F;
	/** The Skeleton Lord's crystal bones, shown only while he sleeps as a statue. */
	static final String[] CRYSTALS = {"head_crystals", "crystal_brow", "crystal_hand", "crystal_fingerbase", "crystal_fingertips", "crystal_thumbbase",
		"crystal_thumbtip", "crystal_arm", "crystal_chest", "crystal_waist", "crystal_leg", "crystalized_pauldron", "R_crystalized_pauldron"};
	/** His laugh works his jaw this far (radians), this fast. */
	static final float LAUGH_JAW = 0.35F, LAUGH_JAW_SPEED = 0.9F;

	/**
	 * A draugr's tail (Warrior-born, every one of them), wrapped round its waist and cut short in one of these ways, picked
	 * by its id: whole, gone at the root, cut halfway round, or the tip gone. Most are whole.
	 */
	enum DraugrTail { WHOLE, WHOLE_TOO, ROOT_STUMP, HALF_CUT, TIP_GONE }
	static final String[] DRAUGR_TAIL = {"tail_0", "tail_1", "tail_2", "tail_3", "tail_4"};

	static final DataTicket<Boolean> DRAUGR_AXE = DataTicket.create("jaymoskingdoms_draugr_axe", Boolean.class);
	static final DataTicket<Integer> DRAUGR_RANK = DataTicket.create("jaymoskingdoms_draugr_rank", Integer.class);
	static final DataTicket<Boolean> DRAUGR_LIVING = DataTicket.create("jaymoskingdoms_draugr_living", Boolean.class);
	static final DataTicket<Integer> DRAUGR_MAIMED = DataTicket.create("jaymoskingdoms_draugr_maimed", Integer.class);
	static final DataTicket<Integer> DRAUGR_TAIL_ROLL = DataTicket.create("jaymoskingdoms_draugr_tail", Integer.class);
	/** An inhabitant's id hash, for how rusted its iron is ({@link RustedTextures}). */
	static final DataTicket<Integer> RUST_ROLL = DataTicket.create("jaymoskingdoms_rust_roll", Integer.class);
	static final DataTicket<Boolean> IMPALER_SPIKES = DataTicket.create("jaymoskingdoms_impaler_spikes", Boolean.class);
	static final DataTicket<Integer> IMPALER_COAT = DataTicket.create("jaymoskingdoms_impaler_coat", Integer.class);
	static final DataTicket<Boolean> CLAM_PEARL = DataTicket.create("jaymoskingdoms_clam_pearl", Boolean.class);
	static final DataTicket<Boolean> LORD_DORMANT = DataTicket.create("jaymoskingdoms_lord_dormant", Boolean.class);
	static final DataTicket<Float> LORD_SINCE_WOKE = DataTicket.create("jaymoskingdoms_lord_since_woke", Float.class);

	/** The beaver as Eager Beavers draws it: four-fifths size. */
	static final float BEAVER_SCALE = 0.8F, BEAVER_SHADOW = 0.4F;

	private InhabitantsClient() {
	}

	public static void register() {
		EntityRenderers.register(Inhabitants.BARROW_BEETLE,
			context -> new InhabitantRenderer<BarrowBeetle>(context, "barrow_beetle", 1.0F, BEETLE_SHADOW, "head"));
		EntityRenderers.register(Inhabitants.DRAUGR, DraugrRenderer::new);
		EntityRenderers.register(com.jaymoskingdoms.volcanic.Volcanic.CINDERFOWL,
			context -> new InhabitantRenderer<com.jaymoskingdoms.volcanic.Cinderfowl>(context, "cinderfowl", 1.0F, 0.35F, "head"));
		EntityRenderers.register(com.jaymoskingdoms.savage.Savage.AARDVARK,
			context -> new InhabitantRenderer<com.jaymoskingdoms.savage.Aardvark>(context, "aardvark", 1.0F, 0.45F, "head"));
		EntityRenderers.register(com.jaymoskingdoms.savage.Savage.HYENA,
			context -> new InhabitantRenderer<com.jaymoskingdoms.savage.Hyena>(context, "hyena", 1.0F, 0.5F, "head"));
		EntityRenderers.register(com.jaymoskingdoms.blossomland.BlossomAnimals.GREAT_BEAR,
			context -> new InhabitantRenderer<com.jaymoskingdoms.blossomland.GreatBear>(context, "great_bear", 1.0F, 1.1F, "head"));
		// the beaver carries what it holds (a log, a stick, a sapling) in its front paws, its leg3 bone
		EntityRenderers.register(Inhabitants.BEAVER, context -> {
			InhabitantRenderer<com.jaymoskingdoms.inhabitants.Beaver> r = new InhabitantRenderer<>(context, "beaver", BEAVER_SCALE, BEAVER_SHADOW, "head");
			r.withRenderLayer(new com.geckolib.renderer.layer.builtin.ItemInHandGeoLayer<>(context, r, "leg3", "leg4"));
			return r;
		});
		EntityRenderers.register(com.jaymoskingdoms.wild.nest.SpiderNests.BROOD_QUEEN,
			context -> new InhabitantRenderer<com.jaymoskingdoms.wild.nest.BroodQueen>(context, "brood_queen", 1.0F, QUEEN_SHADOW, "head"));
		com.jaymoskingdoms.client.inhabitants.fts.NetherBeastsClient.register();
		EntityRenderers.register(Inhabitants.RAID_KING, RaidKingRenderer::new);
		EntityRenderers.register(Inhabitants.BOGRE, BogreRenderer::new);
		EntityRenderers.register(Inhabitants.IMPALER, ImpalerRenderer::new);
		EntityRenderers.register(Inhabitants.WARPED_CLAM, ClamRenderer::new);
		EntityRenderers.register(Inhabitants.IMPALER_SPIKE, ThrownItemRenderer::new);
		EntityRenderers.register(ImpalerGear.CONCUSSIVE_ARROW_ENTITY, ConcussiveArrowRenderer::new);
		Concussed.register();
		EntityRenderers.register(Monsters.SILVER_SKELETON, SilverSkeletonRenderer::new);
		RustedTextures.register();
		EntityRenderers.register(SkeletonLord.TYPE, LordRenderer::new);
		EntityRenderers.register(Inhabitants.YOUTH_WISP, YouthWispRenderer::new);
		YouthWispRenderer.registerFlash();
		com.jaymoskingdoms.client.inhabitants.fts.FtsClient.register();
	}

	/**
	 * Its sword and shield, or its axe; its tail, cut short its own way. A lore film's living Warrior-born
	 * ({@link Draugr#stageLiving}) wears its look's {@code draugr_living_<n>.png} (the same gear in better condition) and a
	 * whole tail.
	 */
	/** The Dead Traveler, its buckler's rim and its helm rusted as much as its id says. */
	static final class SilverSkeletonRenderer extends InhabitantRenderer<SilverSkeleton> {
		static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/silver_skeleton.png");

		SilverSkeletonRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<SilverSkeleton>(JaymosKingdoms.id("silver_skeleton")) {
				@Override
				public Identifier getTextureResource(GeoRenderState state) {
					return RustedTextures.rusted(TEXTURE, RustedTextures.stage(state.getOrDefaultGeckolibData(RUST_ROLL, 0), 1));
				}
			}, 1.0F, SILVER_SHADOW, "head");
		}

		@Override
		public void addRenderData(SilverSkeleton skeleton, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(skeleton, related, state, partialTick);
			state.addGeckolibData(RUST_ROLL, skeleton.getUUID().hashCode());
		}
	}

	static final class DraugrRenderer extends InhabitantRenderer<Draugr> {
		/** The least rust a draugr's iron has (of {@link RustedTextures#STAGES}): they are all long in the tomb. */
		static final int DRAUGR_LEAST_RUST = 2;
		/** Its three looks (tools/gen_tomb_undead.py DRAUGR_LOOKS), dead and alive, picked by its id. */
		static final int LOOKS = 3;
		/** Jaymo's Kitchen's missing-part bits, lowest first. */
		static final String[] CORPSE_PARTS = {"head", "right_arm", "left_arm", "right_leg", "left_leg"};
		static final Identifier[] DEAD = new Identifier[LOOKS], LIVING = new Identifier[LOOKS];

		static {
			for (int i = 0; i < LOOKS; i++) {
				DEAD[i] = JaymosKingdoms.id(i == 0 ? "textures/entity/draugr.png" : "textures/entity/draugr_" + i + ".png");
				LIVING[i] = JaymosKingdoms.id("textures/entity/draugr_living_" + i + ".png");
			}
		}

		DraugrRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<Draugr>(JaymosKingdoms.id("draugr")) {
				@Override
				public Identifier getTextureResource(GeoRenderState state) {
					int roll = state.getOrDefaultGeckolibData(DRAUGR_TAIL_ROLL, 0);
					int look = look(roll);
					if (state.getOrDefaultGeckolibData(DRAUGR_LIVING, false)) {
						return LIVING[look];
					}
					// the dead's iron rusted, each one its own way (a chieftain's bronze is left alone)
					return RustedTextures.rusted(DEAD[look], RustedTextures.stage(roll, DRAUGR_LEAST_RUST));
				}
			}, 1.0F, DRAUGR_SHADOW, "head");
		}

		@Override
		public void addRenderData(Draugr draugr, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(draugr, related, state, partialTick);
			state.addGeckolibData(DRAUGR_AXE, draugr.axe());
			state.addGeckolibData(DRAUGR_RANK, draugr.rank().ordinal());
			state.addGeckolibData(DRAUGR_TAIL_ROLL, draugr.getUUID().hashCode());
			state.addGeckolibData(DRAUGR_LIVING, draugr.living());
			state.addGeckolibData(DRAUGR_MAIMED, draugr.maimed());
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			boolean axe = info.getOrDefaultGeckolibData(DRAUGR_AXE, false);
			// each rank's own arms and dress: the archer's bow, the wight's cloak, the scourge's staff and hood (no horns
			// through it), the hall-guard's second sword and crest
			Draugr.Rank rank = Draugr.Rank.values()[info.getOrDefaultGeckolibData(DRAUGR_RANK, 0)];
			boolean warrior = rank == Draugr.Rank.WARRIOR, scourge = rank == Draugr.Rank.SCOURGE;
			snapshots.ifPresent("axe", bone -> bone.skipRender(!warrior || !axe));
			snapshots.ifPresent("sword", bone -> bone.skipRender(warrior ? axe
				: rank != Draugr.Rank.WIGHT && rank != Draugr.Rank.HALL_GUARD && rank != Draugr.Rank.SKIRMISHER));
			snapshots.ifPresent("shield", bone -> bone.skipRender(!warrior || axe));
			snapshots.ifPresent("bow", bone -> bone.skipRender(rank != Draugr.Rank.ARCHER));
			snapshots.ifPresent("staff", bone -> bone.skipRender(!scourge));
			snapshots.ifPresent("hood", bone -> bone.skipRender(!scourge));
			snapshots.ifPresent("cloak", bone -> bone.skipRender(!scourge && rank != Draugr.Rank.WIGHT));
			snapshots.ifPresent("sword_left", bone -> bone.skipRender(rank != Draugr.Rank.HALL_GUARD));
			snapshots.ifPresent("crest", bone -> bone.skipRender(rank != Draugr.Rank.HALL_GUARD));
			// the light ranks go without the mail and pauldrons, in a leather kilt: the archer in a cap and jerkin with a
			// quiver, the skirmisher in the jerkin under the horned helm, the brawler bare-headed and stripped to the waist
			boolean archer = rank == Draugr.Rank.ARCHER, brawler = rank == Draugr.Rank.BRAWLER, light = rank.light();
			snapshots.ifPresent("helm", bone -> bone.skipRender(archer || brawler));
			for (String heavy : new String[] {"right_pauldron", "left_pauldron", "mail", "mail_skirt"}) {
				snapshots.ifPresent(heavy, bone -> bone.skipRender(light));
			}
			snapshots.ifPresent("torso", bone -> bone.skipRender(!light));
			snapshots.ifPresent("kilt", bone -> bone.skipRender(!light));
			snapshots.ifPresent("jerkin", bone -> bone.skipRender(!light || brawler));
			snapshots.ifPresent("cap", bone -> bone.skipRender(!archer));
			snapshots.ifPresent("quiver", bone -> bone.skipRender(!archer));
			boolean hornless = scourge || archer || brawler;
			snapshots.ifPresent("right_horn", bone -> bone.skipRender(hornless));
			// (and the bronze chieftain's left horn is broken off)
			snapshots.ifPresent("left_horn", bone -> bone.skipRender(hornless || look(info.getOrDefaultGeckolibData(DRAUGR_TAIL_ROLL, 0)) == 1));
			// a body lying dead that has had a limb pulled off it (Jaymo's Kitchen)
			int lost = com.jaymoskingdoms.client.KitchenParts.missing(info.renderState());
			for (int i = 0; i < CORPSE_PARTS.length; i++) {
				if ((lost & 1 << i) != 0) {
					snapshots.ifPresent(CORPSE_PARTS[i], bone -> bone.skipRender(true).skipChildrenRender(true));
				}
			}
			// a lore film's finisher took its head or its weapon arm
			int maimed = info.getOrDefaultGeckolibData(DRAUGR_MAIMED, 0);
			if ((maimed & Draugr.MAIM_HEAD) != 0) {
				snapshots.ifPresent("head", bone -> bone.skipRender(true).skipChildrenRender(true));
			}
			if ((maimed & Draugr.MAIM_ARM) != 0) {
				snapshots.ifPresent("right_arm", bone -> bone.skipRender(true).skipChildrenRender(true));
			}
			if (info.getOrDefaultGeckolibData(DRAUGR_LIVING, false)) {
				// alive: no ribs through the mail, the tail whole
				snapshots.ifPresent("ribs", bone -> bone.skipRender(true));
				return;
			}
			int roll = info.getOrDefaultGeckolibData(DRAUGR_TAIL_ROLL, 0);
			switch (DraugrTail.values()[Math.floorMod(roll, DraugrTail.values().length)]) {
				case ROOT_STUMP -> cut(snapshots, 1);
				case HALF_CUT -> cut(snapshots, 3);
				case TIP_GONE -> cut(snapshots, 4);
				default -> {
				}
			}
		}

		/** Which of its looks a draugr wears, from its id (apart from the bits its tail is cut by). */
		static int look(int roll) {
			return Math.floorMod(roll >>> 12, LOOKS);
		}

		/** The tail ends before this segment. */
		private static void cut(BoneSnapshots snapshots, int segment) {
			snapshots.ifPresent(DRAUGR_TAIL[segment], bone -> bone.skipRender(true).skipChildrenRender(true));
		}
	}

	/** The Raid-King at his model's size (about 3.3 blocks); he falls by his own death animation. */
	static final class RaidKingRenderer extends InhabitantRenderer<com.jaymoskingdoms.inhabitants.RaidKing> {
		RaidKingRenderer(EntityRendererProvider.Context context) {
			super(context, "raid_king", 1.0F, 0.9F, "head");
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	/** It falls by its own death animation, so it isn't tipped over on its side as well. */
	static final class BogreRenderer extends InhabitantRenderer<Bogre> {
		BogreRenderer(EntityRendererProvider.Context context) {
			super(context, "bogre", BOGRE_SCALE, BOGRE_SHADOW, "head");
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	/**
	 * Its coat (textures/entity/impaler/{@code coat}.png), its eyes and mouth glowing in the dark (each coat's
	 * {@code _glowmask}), and its arm bare of spikes once it has thrown them all (they grow back).
	 */
	static final class ImpalerRenderer extends InhabitantRenderer<Impaler> {
		static final Identifier[] COATS = new Identifier[Impaler.Coat.values().length];

		static {
			for (Impaler.Coat coat : Impaler.Coat.values()) {
				COATS[coat.ordinal()] = JaymosKingdoms.id("textures/entity/impaler/" + coat.texture + ".png");
			}
		}

		ImpalerRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<Impaler>(JaymosKingdoms.id("impaler")) {
				@Override
				public Identifier getTextureResource(GeoRenderState state) {
					return COATS[Mth.clamp(state.getOrDefaultGeckolibData(IMPALER_COAT, 0), 0, COATS.length - 1)];
				}
			}, 1.0F, IMPALER_SHADOW, "head");
			this.withRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		public void addRenderData(Impaler impaler, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(impaler, related, state, partialTick);
			state.addGeckolibData(IMPALER_SPIKES, impaler.spikes() > 0);
			state.addGeckolibData(IMPALER_COAT, impaler.coat().ordinal());
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			boolean spikes = info.getOrDefaultGeckolibData(IMPALER_SPIKES, true);
			snapshots.ifPresent("spikes8", bone -> bone.skipRender(!spikes));
		}
	}

	/** Its pearl, and the glow inside, only once it has grown one. It has no head to turn. */
	static final class ClamRenderer extends InhabitantRenderer<WarpedClam> {
		ClamRenderer(EntityRendererProvider.Context context) {
			super(context, "warped_clam", 1.0F, CLAM_SHADOW, null);
		}

		@Override
		public void addRenderData(WarpedClam clam, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(clam, related, state, partialTick);
			state.addGeckolibData(CLAM_PEARL, clam.pearl());
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			boolean pearl = info.getOrDefaultGeckolibData(CLAM_PEARL, false);
			snapshots.ifPresent("pearl", bone -> bone.skipRender(!pearl));
			snapshots.ifPresent("glowLayer", bone -> bone.skipRender(!pearl));
		}
	}

	/** His crystals only while he sleeps; his jaw working while he laughs. */
	static final class LordRenderer extends InhabitantRenderer<SkeletonLord> {
		LordRenderer(EntityRendererProvider.Context context) {
			super(context, "skeleton_lord", LORD_SCALE, LORD_SHADOW, "head");
		}

		@Override
		public void addRenderData(SkeletonLord lord, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(lord, related, state, partialTick);
			state.addGeckolibData(LORD_DORMANT, lord.dormant());
			state.addGeckolibData(LORD_SINCE_WOKE, lord.sinceWoke() + partialTick);
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			boolean dormant = info.getOrDefaultGeckolibData(LORD_DORMANT, false);
			for (String crystal : CRYSTALS) {
				snapshots.ifPresent(crystal, bone -> bone.skipRender(!dormant));
			}
			float sinceWoke = info.getOrDefaultGeckolibData(LORD_SINCE_WOKE, 1000.0F);
			if (!dormant && sinceWoke < SkeletonLord.WAKE_TICKS) {
				snapshots.ifPresent("jaw", bone -> bone.setRotX(bone.getRotX() + Math.abs(Mth.sin(sinceWoke * LAUGH_JAW_SPEED)) * LAUGH_JAW));
			}
		}
	}
}
