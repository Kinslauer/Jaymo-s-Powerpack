package com.jaymoskitchen.pw.client.fishing;

import java.util.EnumSet;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.core.Direction;

/**
 * The bodies of the fish, box by box. From Reel n Creel by EsclovrRivulet, CC BY-SA 4.0
 * (https://github.com/EsclovrRivulet/Reel-n-Creel, commit aac06682); this file is under that licence too. Changed: moved and renamed.
 * The licence is in src/main/resources/licenses/reel-n-creel.
 */
@SuppressWarnings("unused")
final class CreelLayers {
    private CreelLayers() {}

    public static LayerDefinition create(String id) {
        return switch (id) {
            case "perch" -> perch();
            case "yellow_perch" -> yellowPerch();
            case "walleye" -> walleye();
            case "smallmouth_bass" -> smallmouthBass();
            case "largemouth_bass" -> largemouthBass();
            case "white_bass" -> whiteBass();
            case "striped_bass" -> stripedBass();
            case "yelloweye_rockfish" -> yelloweyeRockfish();
            case "lingcod" -> lingcod();
            case "rainbow_trout" -> rainbowTrout();
            case "steelhead" -> steelhead();
            case "cutthroat_trout" -> cutthroatTrout();
            case "brown_trout" -> brownTrout();
            case "brook_trout" -> brookTrout();
            case "tiger_trout" -> tigerTrout();
            case "lake_trout" -> lakeTrout();
            case "arctic_char" -> arcticChar();
            case "atlantic_salmon" -> atlanticSalmon();
            case "king_salmon" -> kingSalmon();
            case "coho_salmon" -> cohoSalmon();
            case "chum_salmon" -> chumSalmon();
            case "pink_salmon" -> pinkSalmon();
            case "masu_salmon" -> masuSalmon();
            case "arctic_grayling" -> arcticGrayling();
            case "lake_whitefish" -> lakeWhitefish();
            case "mountain_whitefish" -> mountainWhitefish();
            case "bluegill_sunfish" -> bluegillSunfish();
            case "rock_bass" -> rockBass();
            case "crappie" -> crappie();
            case "northern_pike" -> northernPike();
            case "muskie" -> muskie();
            case "channel_catfish" -> channelCatfish();
            case "bullhead_catfish" -> bullheadCatfish();
            case "burbot" -> burbot();
            case "white_sucker" -> whiteSucker();
            case "shorthead_redhorse" -> shortheadRedhorse();
            case "northern_pikeminnow" -> northernPikeminnow();
            case "creek_chub" -> creekChub();
            case "longnose_dace" -> longnoseDace();
            case "common_carp" -> commonCarp();
            case "pacific_herring" -> pacificHerring();
            case "american_shad" -> americanShad();
            case "threadfin_shad" -> threadfinShad();
            case "goldeye" -> goldeye();
            case "capelin" -> capelin();
            case "white_sturgeon" -> whiteSturgeon();
            case "mahi_mahi" -> mahiMahi();
            case "bluefin_tuna" -> bluefinTuna();
            case "yellowfin_tuna" -> yellowfinTuna();
            case "sailfish" -> sailfish();
            case "tarpon" -> tarpon();
            case "barracuda" -> barracuda();
            case "alligator_gar" -> alligatorGar();
            default -> throw new IllegalArgumentException("no fish model for " + id);
        };
    }

    public static LayerDefinition perch() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -5F, 0F, 3F, 5F, 6F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(18, 0).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(18, 7).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -6F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(24, 3).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(12, 5).addBox(0F, -3F, 0F, 0F, 3F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 18F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(12, 11).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(18, 11).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(24, 9).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(24, 9).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(22, 14).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(22, 14).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition yellowPerch() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -5F, 0F, 3F, 5F, 7F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(8, 12).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 4F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(20, 12).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(18, 21).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -6F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 12).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(20, 0).addBox(0F, -3F, 0F, 0F, 3F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 18F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(0, 21).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 21).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(12, 21).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(12, 21).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(24, 21).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(24, 21).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition walleye() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 7F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(20, 0).addBox(-1F, -4F, 0F, 2F, 3F, 6F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(32, 11).addBox(-1F, -3F, -2F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(48, 0).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 6F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(36, 0).addBox(0F, -3F, 0F, 0F, 3F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -4F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(10, 11).addBox(0F, -2F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(18, 11).addBox(0F, 0F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(26, 11).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -3F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(26, 11).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -3F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(40, 11).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(40, 11).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 64, 32);
    }

    public static LayerDefinition smallmouthBass() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -5F, 0F, 3F, 5F, 6F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 19).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -4F, -4F, 2F, 4F, 4F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 26).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(12, 11).addBox(0F, -3F, 0F, 0F, 3F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 18F, -2F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(12, 19).addBox(0F, -3F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(20, 19).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(26, 19).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(26, 19).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(6, 26).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(6, 26).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition largemouthBass() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -5F, 0F, 3F, 5F, 6F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 19).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -4F, -4F, 2F, 4F, 4F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 26).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(12, 11).addBox(0F, -3F, 0F, 0F, 3F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 18F, -2F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(12, 19).addBox(0F, -3F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(20, 19).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(26, 19).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(26, 19).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(6, 26).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(6, 26).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition whiteBass() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -6F, 0F, 3F, 6F, 6F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 12).addBox(-1F, -5F, 0F, 2F, 4F, 4F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(12, 12).addBox(-1F, -5F, -3F, 2F, 5F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(18, 20).addBox(-1F, -4F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -6F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -6F, 0F, 0F, 6F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(22, 12).addBox(0F, -3F, 0F, 0F, 3F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 17F, -2F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(0, 20).addBox(0F, -3F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 20).addBox(0F, 0F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(12, 20).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(12, 20).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(24, 20).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 20F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(24, 20).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 20F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition stripedBass() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -5F, 0F, 3F, 5F, 8F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(22, 0).addBox(-1F, -4F, 0F, 2F, 3F, 6F), PartPose.offset(0F, 23F, 4F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 13).addBox(-1F, -4F, -4F, 2F, 4F, 4F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(34, 13).addBox(-1F, -3F, -2F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -8F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(50, 0).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 6F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(38, 0).addBox(0F, -3F, 0F, 0F, 3F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 18F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(12, 13).addBox(0F, -3F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(20, 13).addBox(0F, 0F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(28, 13).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -3F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(28, 13).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -3F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(42, 13).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(42, 13).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 64, 32);
    }

    public static LayerDefinition yelloweyeRockfish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -6F, 0F, 3F, 6F, 6F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(20, 12).addBox(-1F, -5F, 0F, 2F, 4F, 4F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(8, 12).addBox(-1F, -5F, -4F, 2F, 5F, 4F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(20, 22).addBox(-1F, -4F, -1F, 2F, 3F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 12).addBox(0F, -6F, 0F, 0F, 6F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -4F, 0F, 0F, 4F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 17F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(0, 22).addBox(0F, -3F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(8, 22).addBox(0F, 0F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(14, 22).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(14, 22).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 29).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 20F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 29).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 20F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition lingcod() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 8F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(38, 0).addBox(-1F, -4F, 0F, 2F, 3F, 6F), PartPose.offset(0F, 23F, 5F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 12).addBox(-1F, -4F, -5F, 2F, 4F, 5F), PartPose.offset(0F, 23F, -3F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(44, 12).addBox(-1F, -3F, -2F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -8F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(14, 12).addBox(0F, -5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 6F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(22, 0).addBox(0F, -2F, 0F, 0F, 2F, 8F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(22, 12).addBox(0F, -2F, 0F, 0F, 2F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 0F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(34, 12).addBox(0F, 0F, 0F, 0F, 2F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(52, 12).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -3F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(52, 12).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -3F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(56, 12).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(56, 12).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 21F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 64, 32);
    }

    public static LayerDefinition rainbowTrout() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition steelhead() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition cutthroatTrout() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition brownTrout() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition brookTrout() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition tigerTrout() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition lakeTrout() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition arcticChar() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition atlanticSalmon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition kingSalmon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition cohoSalmon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition chumSalmon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition pinkSalmon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(10, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(0, 22).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(16, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(20, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(20, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(24, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(24, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        PartDefinition hump = root.addOrReplaceChild("hump", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -1F, 0F, 2F, 1F, 3F), PartPose.offset(0F, 19F, -4F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition masuSalmon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition arcticGrayling() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(8, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(22, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 19).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 10).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -4F, 0F, 0F, 4F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -3F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 19).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 19).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 19).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 19).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 19).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 19).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition lakeWhitefish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition mountainWhitefish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, -3F, 2F, 4F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 5F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(22, 18).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 3F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition bluegillSunfish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(16, 16).addBox(-0.5F, -4F, 0F, 1F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(16, 0).addBox(-1F, -5F, -3F, 2F, 5F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -6F, 0F, 2F, 6F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 9).addBox(-1F, -5F, 0F, 2F, 4F, 3F).texOffs(10, 16).addBox(-1F, -4F, 3F, 2F, 2F, 1F), PartPose.offset(0F, 23F, 0F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(10, 0).addBox(0F, -3F, 0F, 0F, 6F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(22, 9).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 17F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(10, 9).addBox(0F, -3F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(16, 9).addBox(0F, 0F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(28, 9).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -3F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(28, 9).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -3F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 16).addBox(-2F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 21.5F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 16).mirror().addBox(0F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1F, 21.5F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition rockBass() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(20, 9).addBox(-1F, -4F, 0F, 2F, 3F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(12, 0).addBox(-1.5F, -5F, -3F, 3F, 5F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -6F, 0F, 3F, 6F, 3F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 9).addBox(-1.5F, -5F, 0F, 3F, 4F, 2F).texOffs(8, 15).addBox(-1.5F, -4F, 2F, 3F, 2F, 1F), PartPose.offset(0F, 23F, 0F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(10, 9).addBox(0F, -2F, 0F, 0F, 4F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3F, 3F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(14, 9).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 17F, -3F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(26, 9).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(0, 15).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(4, 15).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -3F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(4, 15).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -3F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(16, 15).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 21.5F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(16, 15).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 21.5F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition crappie() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 16).addBox(-1F, -4F, 0F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -7F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(10, 0).addBox(-1F, -5F, -3F, 2F, 5F, 3F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -6F, 0F, 2F, 6F, 3F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 9).addBox(-1F, -5F, 0F, 2F, 4F, 3F).texOffs(12, 16).addBox(-1F, -4F, 3F, 2F, 2F, 1F), PartPose.offset(0F, 23F, 1F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(20, 0).addBox(0F, -3F, 0F, 0F, 6F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3F, 4F));
        PartDefinition dorsalSpiny = root.addOrReplaceChild("dorsal_spiny", CubeListBuilder.create().texOffs(22, 9).addBox(0F, -3F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 17F, -2F));
        PartDefinition dorsalSoft = bodyBack.addOrReplaceChild("dorsal_soft", CubeListBuilder.create().texOffs(10, 9).addBox(0F, -4F, 0F, 0F, 4F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(16, 9).addBox(0F, 0F, 0F, 0F, 4F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(8, 16).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(8, 16).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(18, 16).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 21.5F, -2F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(18, 16).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1F, 21.5F, -2F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition northernPike() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 27).addBox(-1.5F, -3F, 0F, 3F, 2F, 2F).texOffs(16, 21).addBox(-1.5F, -3F, 2F, 3F, 3F, 2F), PartPose.offset(0F, 23F, -13F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(16, 12).addBox(-1.5F, -4F, -4F, 3F, 4F, 4F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 8F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 12).addBox(-1F, -4F, 0F, 2F, 3F, 6F), PartPose.offset(0F, 23F, 3F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(22, 0).addBox(0F, -3.5F, 0F, 0F, 7F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 6F));
        PartDefinition dorsal = bodyBack.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(0, 21).addBox(0F, -2F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(8, 21).addBox(0F, 0F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 27).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 27).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 27).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -5F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 27).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -5F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition muskie() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 27).addBox(-1.5F, -3F, 0F, 3F, 2F, 2F).texOffs(16, 21).addBox(-1.5F, -3F, 2F, 3F, 3F, 2F), PartPose.offset(0F, 23F, -13F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(16, 12).addBox(-1.5F, -4F, -4F, 3F, 4F, 4F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 8F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 12).addBox(-1F, -4F, 0F, 2F, 3F, 6F), PartPose.offset(0F, 23F, 3F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(22, 0).addBox(0F, -3.5F, 0F, 0F, 7F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 6F));
        PartDefinition dorsal = bodyBack.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(0, 21).addBox(0F, -2F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(8, 21).addBox(0F, 0F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 27).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 27).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 27).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -5F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 27).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -5F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition channelCatfish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(52, 12).addBox(-2F, -2F, 0F, 4F, 2F, 1F), PartPose.offset(0F, 23F, -13F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 12).addBox(-2.5F, -3F, -5F, 5F, 3F, 5F), PartPose.offset(0F, 23F, -7F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 8F), PartPose.offset(0F, 23F, -7F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(32, 0).addBox(-1F, -4F, 0F, 2F, 3F, 7F), PartPose.offset(0F, 23F, 1F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(22, 0).addBox(0F, -3.5F, 0F, 0F, 7F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 7F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(42, 12).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -6F));
        PartDefinition adipose = bodyBack.addOrReplaceChild("adipose", CubeListBuilder.create().texOffs(10, 20).addBox(0F, -1F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 4F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(20, 12).addBox(0F, 0F, 0F, 0F, 2F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(48, 12).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(48, 12).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 20).addBox(-2F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22.5F, -7F, 0F, 0F, -0.4712F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 20).mirror().addBox(0F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22.5F, -7F, 0F, 0F, 0.4712F));
        PartDefinition barbelJawRight = root.addOrReplaceChild("barbel_jaw_right", CubeListBuilder.create().texOffs(32, 12).addBox(0F, -0.5F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-2.55F, 22.5F, -12F, -0.1F, -0.06F, 0F));
        PartDefinition barbelJawLeft = root.addOrReplaceChild("barbel_jaw_left", CubeListBuilder.create().texOffs(32, 12).addBox(0F, -0.5F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(2.55F, 22.5F, -12F, -0.1F, 0.06F, 0F));
        PartDefinition barbelChinOuterRight = root.addOrReplaceChild("barbel_chin_outer_right", CubeListBuilder.create().texOffs(14, 20).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-1.25F, 23F, -11F, -0.9F, -0.2F, 0F));
        PartDefinition barbelChinOuterLeft = root.addOrReplaceChild("barbel_chin_outer_left", CubeListBuilder.create().texOffs(14, 20).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(1.25F, 23F, -11F, -0.9F, 0.2F, 0F));
        PartDefinition barbelChinInnerRight = root.addOrReplaceChild("barbel_chin_inner_right", CubeListBuilder.create().texOffs(16, 20).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -11F, -1F, -0.05F, 0F));
        PartDefinition barbelChinInnerLeft = root.addOrReplaceChild("barbel_chin_inner_left", CubeListBuilder.create().texOffs(16, 20).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -11F, -1F, 0.05F, 0F));
        PartDefinition barbelNasalRight = root.addOrReplaceChild("barbel_nasal_right", CubeListBuilder.create().texOffs(18, 20).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-1F, 21F, -12.5F, 1F, -0.2F, 0F));
        PartDefinition barbelNasalLeft = root.addOrReplaceChild("barbel_nasal_left", CubeListBuilder.create().texOffs(18, 20).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(1F, 21F, -12.5F, 1F, 0.2F, 0F));
        return LayerDefinition.create(mesh, 64, 32);
    }

    public static LayerDefinition bullheadCatfish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(10, 15).addBox(-1.5F, -2F, 0F, 3F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 8).addBox(-2F, -3F, -4F, 4F, 3F, 4F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 4F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(16, 8).addBox(-1F, -4F, 0F, 2F, 3F, 3F), PartPose.offset(0F, 23F, 2F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(14, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 3F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(6, 15).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -2F));
        PartDefinition adipose = bodyBack.addOrReplaceChild("adipose", CubeListBuilder.create().texOffs(28, 15).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(26, 8).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(18, 15).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(18, 15).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(20, 15).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22.5F, -2F, 0F, 0F, -0.4712F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(20, 15).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22.5F, -2F, 0F, 0F, 0.4712F));
        PartDefinition barbelJawRight = root.addOrReplaceChild("barbel_jaw_right", CubeListBuilder.create().texOffs(0, 15).addBox(0F, -0.5F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-2.05F, 22.5F, -6F, -0.15F, -0.08F, 0F));
        PartDefinition barbelJawLeft = root.addOrReplaceChild("barbel_jaw_left", CubeListBuilder.create().texOffs(0, 15).addBox(0F, -0.5F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(2.05F, 22.5F, -6F, -0.15F, 0.08F, 0F));
        PartDefinition barbelChinOuterRight = root.addOrReplaceChild("barbel_chin_outer_right", CubeListBuilder.create().texOffs(30, 15).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-1F, 23F, -5.5F, -0.9F, -0.2F, 0F));
        PartDefinition barbelChinOuterLeft = root.addOrReplaceChild("barbel_chin_outer_left", CubeListBuilder.create().texOffs(30, 15).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(1F, 23F, -5.5F, -0.9F, 0.2F, 0F));
        PartDefinition barbelChinInnerRight = root.addOrReplaceChild("barbel_chin_inner_right", CubeListBuilder.create().texOffs(0, 19).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.4F, 23F, -5.5F, -1F, -0.05F, 0F));
        PartDefinition barbelChinInnerLeft = root.addOrReplaceChild("barbel_chin_inner_left", CubeListBuilder.create().texOffs(0, 19).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.4F, 23F, -5.5F, -1F, 0.05F, 0F));
        PartDefinition barbelNasalRight = root.addOrReplaceChild("barbel_nasal_right", CubeListBuilder.create().texOffs(2, 19).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.8F, 21F, -6.5F, 1F, -0.2F, 0F));
        PartDefinition barbelNasalLeft = root.addOrReplaceChild("barbel_nasal_left", CubeListBuilder.create().texOffs(2, 19).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.8F, 21F, -6.5F, 1F, 0.2F, 0F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition burbot() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(22, 23).addBox(-1.5F, -2F, 0F, 3F, 2F, 1F), PartPose.offset(0F, 23F, -9F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 17).addBox(-2F, -3F, -3F, 4F, 3F, 3F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -3F, 0F, 3F, 3F, 7F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -3F, 0F, 2F, 2F, 5F), PartPose.offset(0F, 23F, 2F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(14, 10).addBox(0F, -2F, 0F, 0F, 4F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 5F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(0, 29).addBox(0F, -1F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 20F, -4F));
        PartDefinition dorsalSecond = root.addOrReplaceChild("dorsal_second", CubeListBuilder.create().texOffs(10, 23).addBox(0F, -1F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 20F, -1F));
        PartDefinition dorsalSecondRear = bodyBack.addOrReplaceChild("dorsal_second_rear", CubeListBuilder.create().texOffs(14, 17).addBox(0F, -1F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3F, 0F));
        PartDefinition analFront = root.addOrReplaceChild("anal_front", CubeListBuilder.create().texOffs(16, 23).addBox(0F, 0F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 23F, -1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(0, 23).addBox(0F, 0F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(8, 29).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -6F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(8, 29).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -6F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(10, 29).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22.5F, -5F, 0F, 0F, -0.4712F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(10, 29).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22.5F, -5F, 0F, 0F, 0.4712F));
        PartDefinition barbelChin = root.addOrReplaceChild("barbel_chin", CubeListBuilder.create().texOffs(4, 29).addBox(0F, -0.5F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0F, 23F, -8F, -1F, 0F, 0F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition whiteSucker() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 17).addBox(-1F, -3F, 0F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -9F));
        PartDefinition lips = root.addOrReplaceChild("lips", CubeListBuilder.create().texOffs(24, 17).addBox(-1F, -1F, 0F, 2F, 1F, 1F), PartPose.offset(0F, 23F, -8F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(12, 10).addBox(-1.5F, -3F, -3F, 3F, 3F, 3F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 10).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 2F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -3F, 0F, 0F, 6F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 4F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(24, 10).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -2F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(8, 17).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(12, 17).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(12, 17).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(16, 17).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(16, 17).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition shortheadRedhorse() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(8, 18).addBox(-1F, -3F, 0F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -9F));
        PartDefinition lips = root.addOrReplaceChild("lips", CubeListBuilder.create().texOffs(22, 18).addBox(-1F, -1F, 0F, 2F, 1F, 1F), PartPose.offset(0F, 23F, -9F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(20, 11).addBox(-1.5F, -3F, -3F, 3F, 3F, 3F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 7F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 2F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(20, 0).addBox(0F, -3F, 0F, 0F, 6F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 4F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(12, 11).addBox(0F, -3F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -3F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(0, 18).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(4, 18).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(4, 18).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -5F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 18).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -5F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition northernPikeminnow() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, 0F, 2F, 3F, 2F), PartPose.offset(0F, 23F, -9F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 10).addBox(-1.5F, -4F, -4F, 3F, 4F, 4F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(8, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 5F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(14, 10).addBox(-1F, -4F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, 2F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -3F, 0F, 0F, 6F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 4F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(8, 18).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, 0F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(12, 18).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(16, 18).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, 0F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(16, 18).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, 0F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(20, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(20, 18).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition creekChub() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(12, 7).addBox(-1F, -3F, 0F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -6F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, -3F, 3F, 4F, 3F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(12, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 3F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 7).addBox(-1F, -3F, 0F, 2F, 2F, 2F), PartPose.offset(0F, 23F, 1F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(24, 0).addBox(0F, -2F, 0F, 0F, 4F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 2F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(8, 7).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(18, 7).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(20, 7).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(20, 7).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(22, 7).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -2F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(22, 7).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -2F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition longnoseDace() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(0, 7).addBox(-1F, -3F, 0F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -6F));
        PartDefinition lips = root.addOrReplaceChild("lips", CubeListBuilder.create().texOffs(0, 11).addBox(-1F, -1F, 0F, 2F, 1F, 1F), PartPose.offset(0F, 23F, -5F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(18, 0).addBox(-1.5F, -3F, -2F, 3F, 3F, 2F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(6, 0).addBox(-1.5F, -3F, 0F, 3F, 3F, 3F), PartPose.offset(0F, 23F, -2F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(8, 7).addBox(-1F, -3F, 0F, 2F, 2F, 2F), PartPose.offset(0F, 23F, 1F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -2F, 0F, 0F, 4F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 2F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(16, 7).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 20F, -1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(20, 7).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(22, 7).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(22, 7).addBox(0F, 0F, 0F, 0F, 2F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(24, 7).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -2F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(24, 7).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -2F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition commonCarp() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(24, 21).addBox(-1.5F, -3F, 0F, 3F, 2F, 1F), PartPose.offset(0F, 23F, -9F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 13).addBox(-2F, -5F, -3F, 4F, 5F, 3F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-2F, -6F, 0F, 4F, 6F, 7F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(14, 13).addBox(-1.5F, -5F, 0F, 3F, 4F, 4F), PartPose.offset(0F, 23F, 2F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(22, 0).addBox(0F, -3F, 0F, 0F, 6F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3F, 4F));
        PartDefinition dorsal = root.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(0, 21).addBox(0F, -2F, 0F, 0F, 2F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 17F, -3F));
        PartDefinition dorsalRear = bodyBack.addOrReplaceChild("dorsal_rear", CubeListBuilder.create().texOffs(10, 21).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(16, 21).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(20, 21).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(20, 21).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 28).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-2F, 22F, -5F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 28).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(2F, 22F, -5F, 0F, 0F, 0.7854F));
        PartDefinition barbelCornerRight = root.addOrReplaceChild("barbel_corner_right", CubeListBuilder.create().texOffs(8, 28).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-1.55F, 22F, -8.5F, -0.5F, -0.2F, 0F));
        PartDefinition barbelCornerLeft = root.addOrReplaceChild("barbel_corner_left", CubeListBuilder.create().texOffs(8, 28).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(1.55F, 22F, -8.5F, -0.5F, 0.2F, 0F));
        PartDefinition barbelLipRight = root.addOrReplaceChild("barbel_lip_right", CubeListBuilder.create().texOffs(10, 28).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-1.55F, 21F, -8.9F, -0.9F, -0.3F, 0F));
        PartDefinition barbelLipLeft = root.addOrReplaceChild("barbel_lip_left", CubeListBuilder.create().texOffs(10, 28).addBox(0F, -0.5F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(1.55F, 21F, -8.9F, -0.9F, 0.3F, 0F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition pacificHerring() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -3F, 0F, 2F, 3F, 6F), PartPose.offset(0F, 23F, -4F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 9).addBox(-0.5F, -3F, 0F, 1F, 2F, 2F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(22, 0).addBox(-1F, -3F, -2F, 2F, 3F, 2F), PartPose.offset(0F, 23F, -4F));
        PartDefinition jaw = root.addOrReplaceChild("jaw", CubeListBuilder.create().texOffs(26, 9).addBox(-0.5F, -2F, -1F, 1F, 1F, 1F), PartPose.offset(0F, 23F, -6F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(16, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 2F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(6, 9).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 20F, -2F));
        PartDefinition analFin = root.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(10, 9).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 23F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(14, 9).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(14, 9).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(18, 9).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 22F, -4F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(18, 9).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1F, 22F, -4F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition americanShad() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -5F, 0F, 2F, 5F, 7F), PartPose.offset(0F, 23F, -4.5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(10, 12).addBox(-0.5F, -5F, 0F, 1F, 3F, 2F), PartPose.offset(0F, 23F, 2.5F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 12).addBox(-1F, -5F, -3F, 2F, 5F, 3F), PartPose.offset(0F, 23F, -4.5F));
        PartDefinition jaw = root.addOrReplaceChild("jaw", CubeListBuilder.create().texOffs(8, 20).addBox(-0.5F, -2F, -1F, 1F, 1F, 1F), PartPose.offset(0F, 23F, -7.5F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(18, 0).addBox(0F, -3.5F, 0F, 0F, 7F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3.5F, 2F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(16, 12).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 18F, -2.5F));
        PartDefinition analFin = root.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(22, 12).addBox(0F, 0F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 23F, -0.5F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(28, 12).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -1.5F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(28, 12).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -1.5F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 20).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 22F, -4.5F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 20).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1F, 22F, -4.5F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition threadfinShad() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(6, 0).addBox(-1F, -3F, 0F, 2F, 3F, 4F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(4, 8).addBox(-0.5F, -3F, 0F, 1F, 2F, 1F), PartPose.offset(0F, 23F, 1F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(18, 0).addBox(-1F, -3F, -2F, 2F, 3F, 2F), PartPose.offset(0F, 23F, -3F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -2.5F, 0F, 0F, 5F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 1F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(0, 8).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 20F, -2F));
        PartDefinition dorsalThread = dorsalFin.addOrReplaceChild("dorsal_thread", CubeListBuilder.create().texOffs(8, 8).addBox(0F, -1F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 2F));
        PartDefinition analFin = root.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(26, 0).addBox(0F, 0F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 23F, -2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(12, 8).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -2F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(12, 8).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -2F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(16, 8).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 22F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(16, 8).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1F, 22F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition goldeye() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -4F, 0F, 2F, 4F, 8F), PartPose.offset(0F, 23F, -5F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(18, 12).addBox(-0.5F, -4F, 0F, 1F, 3F, 2F), PartPose.offset(0F, 23F, 3F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(10, 12).addBox(-1F, -4F, -2F, 2F, 4F, 2F), PartPose.offset(0F, 23F, -5F));
        PartDefinition nose = root.addOrReplaceChild("nose", CubeListBuilder.create().texOffs(0, 18).addBox(-1F, -3F, -1F, 2F, 2F, 1F), PartPose.offset(0F, 23F, -7F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(20, 0).addBox(0F, -3F, 0F, 0F, 6F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 2F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(24, 12).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, 1F));
        PartDefinition analFin = root.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(0, 12).addBox(0F, 0F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 23F, -2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -3F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(6, 18).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -3F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(10, 18).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 22F, -5F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(10, 18).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1F, 22F, -5F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition capelin() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1F, -2F, 0F, 2F, 2F, 5F), PartPose.offset(0F, 23F, -3F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 7).addBox(-0.5F, -2F, 0F, 1F, 1F, 2F), PartPose.offset(0F, 23F, 2F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(18, 0).addBox(-1F, -2F, -2F, 2F, 2F, 2F), PartPose.offset(0F, 23F, -3F));
        PartDefinition jaw = root.addOrReplaceChild("jaw", CubeListBuilder.create().texOffs(22, 7).addBox(-0.5F, -1F, -1F, 1F, 1F, 1F), PartPose.offset(0F, 23F, -5F));
        PartDefinition adiposeFin = bodyBack.addOrReplaceChild("adipose_fin", CubeListBuilder.create().texOffs(26, 7).addBox(0F, -1F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 1F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(14, 0).addBox(0F, -2F, 0F, 0F, 4F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1.5F, 2F));
        PartDefinition dorsalFin = root.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(26, 0).addBox(0F, -2F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 21F, -1F));
        PartDefinition analFin = root.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(6, 7).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 23F, 0F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(10, 7).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 23F, -1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(10, 7).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 23F, -1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 7).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 22F, -3F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 7).addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(1F, 22F, -3F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 32, 32);
    }

    public static LayerDefinition whiteSturgeon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(16, 35).addBox(-1F, -4F, -11F, 2F, 1F, 1F).texOffs(42, 28).addBox(-1F, -4F, -10F, 2F, 2F, 2F).texOffs(30, 28).addBox(-2F, -4F, -8F, 4F, 2F, 2F).texOffs(8, 28).addBox(-3F, -4F, -6F, 6F, 3F, 2F).texOffs(24, 16).addBox(-3F, -5F, -4F, 6F, 4F, 4F), PartPose.offset(0F, 23F, -11F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-3F, -5F, 0F, 6F, 5F, 11F).texOffs(22, 35).addBox(-0.5F, -6F, 1F, 1F, 1F, 1F).texOffs(22, 35).addBox(-0.5F, -6F, 5F, 1F, 1F, 1F).texOffs(22, 35).addBox(-0.5F, -6F, 9F, 1F, 1F, 1F), PartPose.offset(0F, 23F, -11F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(0, 16).addBox(-2F, -5F, 0F, 4F, 4F, 8F).texOffs(22, 35).addBox(-0.5F, -6F, 2F, 1F, 1F, 1F), PartPose.offset(0F, 23F, 0F));
        PartDefinition tailStalk = bodyBack.addOrReplaceChild("tail_stalk", CubeListBuilder.create().texOffs(44, 16).addBox(-1F, -4F, 0F, 2F, 2F, 6F), PartPose.offset(0F, 0F, 8F));
        PartDefinition tailFin = tailStalk.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(34, 0).addBox(0F, -6F, 0F, 0F, 6F, 8F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 6F));
        PartDefinition dorsalFin = bodyBack.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(0, 28).addBox(0F, -3F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 4F));
        PartDefinition analFin = bodyBack.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(24, 28).addBox(0F, 0F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 5F));
        PartDefinition pelvicRight = bodyBack.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(50, 28).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-1F, -1F, 1F, 0F, 0F, 0.5F));
        PartDefinition pelvicLeft = bodyBack.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(50, 28).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(1F, -1F, 1F, 0F, 0F, -0.5F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 35).mirror().addBox(-3F, 0F, 0F, 3F, 0F, 3F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(-3F, 21F, -11F, 0F, 0F, -0.5498F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 35).addBox(0F, 0F, 0F, 3F, 0F, 3F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(3F, 21F, -11F, 0F, 0F, 0.5498F));
        PartDefinition barbels = root.addOrReplaceChild("barbels", CubeListBuilder.create().texOffs(12, 35).addBox(-1.75F, 0F, 0F, 0.5F, 1.5F, 0.5F).texOffs(12, 35).addBox(-0.75F, 0F, 0F, 0.5F, 1.5F, 0.5F).texOffs(12, 35).addBox(0.25F, 0F, 0F, 0.5F, 1.5F, 0.5F).texOffs(12, 35).addBox(1.25F, 0F, 0F, 0.5F, 1.5F, 0.5F), PartPose.offset(0F, 22F, -17F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition mahiMahi() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(14, 0).addBox(-2F, -8F, 0F, 4F, 8F, 7F), PartPose.offset(0F, 23F, -11F));
        PartDefinition head = bodyFront.addOrReplaceChild("head", CubeListBuilder.create().texOffs(50, 31).addBox(-1.5F, -4F, -6F, 3F, 3F, 1F).texOffs(36, 0).addBox(-2F, -8F, -5F, 4F, 8F, 5F), PartPose.offset(0F, 0F, 0F));
        PartDefinition bodyMid = bodyFront.addOrReplaceChild("body_mid", CubeListBuilder.create().texOffs(0, 19).addBox(-2F, -6F, 0F, 4F, 6F, 6F), PartPose.offset(0F, 0F, 7F));
        PartDefinition bodyBack = bodyMid.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(34, 19).addBox(-1.5F, -5F, 0F, 3F, 4F, 5F), PartPose.offset(0F, 0F, 6F));
        PartDefinition tailStalk = bodyBack.addOrReplaceChild("tail_stalk", CubeListBuilder.create().texOffs(34, 31).addBox(-1F, -4F, 0F, 2F, 2F, 3F), PartPose.offset(0F, 0F, 5F));
        PartDefinition dorsalFin1 = head.addOrReplaceChild("dorsal_fin_1", CubeListBuilder.create().texOffs(28, 31).addBox(0F, -3F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -8F, -3F));
        PartDefinition dorsalFin2 = bodyFront.addOrReplaceChild("dorsal_fin_2", CubeListBuilder.create().texOffs(20, 19).addBox(0F, -3F, 0F, 0F, 3F, 7F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -8F, 0F));
        PartDefinition dorsalFin3 = bodyMid.addOrReplaceChild("dorsal_fin_3", CubeListBuilder.create().texOffs(50, 19).addBox(0F, -3F, 0F, 0F, 3F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -6F, 0F));
        PartDefinition dorsalFin4 = bodyBack.addOrReplaceChild("dorsal_fin_4", CubeListBuilder.create().texOffs(0, 31).addBox(0F, -2F, 0F, 0F, 2F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition dorsalFin5 = tailStalk.addOrReplaceChild("dorsal_fin_5", CubeListBuilder.create().texOffs(44, 31).addBox(0F, -2F, 0F, 0F, 2F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 0F));
        PartDefinition analFin1 = bodyMid.addOrReplaceChild("anal_fin_1", CubeListBuilder.create().texOffs(20, 31).addBox(0F, 0F, 0F, 0F, 2F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 2F));
        PartDefinition analFin2 = bodyBack.addOrReplaceChild("anal_fin_2", CubeListBuilder.create().texOffs(10, 31).addBox(0F, 0F, 0F, 0F, 2F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition analFin3 = tailStalk.addOrReplaceChild("anal_fin_3", CubeListBuilder.create().texOffs(10, 38).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 0F));
        PartDefinition tailFin = tailStalk.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -9F, 0F, 0F, 12F, 7F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 3F));
        PartDefinition pectoralRight = bodyFront.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(0, 38).addBox(-2F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-2F, -2F, 1F, 0F, 0.35F, -0.7854F));
        PartDefinition pectoralLeft = bodyFront.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(0, 38).mirror().addBox(0F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(2F, -2F, 1F, 0F, -0.35F, 0.7854F));
        PartDefinition pelvicRight = bodyFront.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(14, 38).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-0.8F, 0F, 1F, 0F, 0.2F, -1.2F));
        PartDefinition pelvicLeft = bodyFront.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(14, 38).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(0.8F, 0F, 1F, 0F, -0.2F, 1.2F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition bluefinTuna() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-3.5F, -12F, 0F, 7F, 12F, 9F), PartPose.offset(0F, 23F, -13F));
        PartDefinition head = bodyFront.addOrReplaceChild("head", CubeListBuilder.create().texOffs(48, 41).addBox(-2F, -9F, -8F, 4F, 6F, 1F).texOffs(12, 21).addBox(-3F, -11F, -7F, 6F, 10F, 7F), PartPose.offset(0F, 0F, 0F));
        PartDefinition bodyMid = bodyFront.addOrReplaceChild("body_mid", CubeListBuilder.create().texOffs(32, 0).addBox(-3.5F, -12F, 0F, 7F, 12F, 8F), PartPose.offset(0F, 0F, 9F));
        PartDefinition bodyBack = bodyMid.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(38, 21).addBox(-3F, -11F, 0F, 6F, 10F, 7F), PartPose.offset(0F, 0F, 8F));
        PartDefinition tailStalk = bodyBack.addOrReplaceChild("tail_stalk", CubeListBuilder.create().texOffs(0, 41).addBox(-2F, -9F, 0F, 4F, 6F, 5F), PartPose.offset(0F, 0F, 7F));
        PartDefinition dorsalFin = bodyFront.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(18, 41).addBox(0F, -4F, 0F, 0F, 4F, 7F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -12F, 5F));
        PartDefinition secondDorsal = bodyMid.addOrReplaceChild("second_dorsal", CubeListBuilder.create().texOffs(32, 41).addBox(0F, -4F, 0F, 0F, 4F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -12F, 4F));
        PartDefinition analFin = bodyMid.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(40, 41).addBox(0F, 0F, 0F, 0F, 4F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 5F));
        PartDefinition tailFin = tailStalk.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 21).addBox(0F, -15F, 0F, 0F, 14F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 5F));
        PartDefinition pectoralRight = bodyFront.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(26, 52).addBox(-2F, 0F, 0F, 2F, 0F, 4F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-3.5F, -7F, 3F, 0F, 0.25F, -0.45F));
        PartDefinition pectoralLeft = bodyFront.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(26, 52).mirror().addBox(0F, 0F, 0F, 2F, 0F, 4F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(3.5F, -7F, 3F, 0F, -0.25F, 0.45F));
        PartDefinition pelvicRight = bodyFront.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(44, 52).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, 0F, 4F, 0F, 0.2F, -1.1F));
        PartDefinition pelvicLeft = bodyFront.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(44, 52).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1F, 0F, 4F, 0F, -0.2F, 1.1F));
        PartDefinition finletsTop1 = bodyBack.addOrReplaceChild("finlets_top_1", CubeListBuilder.create().texOffs(0, 52).addBox(0F, -1F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -11F, 2F));
        PartDefinition finletsTop2 = tailStalk.addOrReplaceChild("finlets_top_2", CubeListBuilder.create().texOffs(10, 52).addBox(0F, -1F, 0F, 0F, 1F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -9F, 0F));
        PartDefinition finletsBottom1 = bodyBack.addOrReplaceChild("finlets_bottom_1", CubeListBuilder.create().texOffs(18, 52).addBox(0F, 0F, 0F, 0F, 1F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 3F));
        PartDefinition finletsBottom2 = tailStalk.addOrReplaceChild("finlets_bottom_2", CubeListBuilder.create().texOffs(38, 52).addBox(0F, 0F, 0F, 0F, 1F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -3F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition yellowfinTuna() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(12, 0).addBox(-3.5F, -10F, 0F, 7F, 10F, 9F), PartPose.offset(0F, 23F, -13F));
        PartDefinition head = bodyFront.addOrReplaceChild("head", CubeListBuilder.create().texOffs(58, 20).addBox(-2F, -8F, -8F, 4F, 5F, 1F).texOffs(74, 0).addBox(-3F, -10F, -7F, 6F, 9F, 7F), PartPose.offset(0F, 0F, 0F));
        PartDefinition bodyMid = bodyFront.addOrReplaceChild("body_mid", CubeListBuilder.create().texOffs(44, 0).addBox(-3.5F, -10F, 0F, 7F, 10F, 8F), PartPose.offset(0F, 0F, 9F));
        PartDefinition bodyBack = bodyMid.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(100, 0).addBox(-3F, -9F, 0F, 6F, 8F, 7F), PartPose.offset(0F, 0F, 8F));
        PartDefinition tailStalk = bodyBack.addOrReplaceChild("tail_stalk", CubeListBuilder.create().texOffs(28, 20).addBox(-2F, -7F, 0F, 4F, 5F, 5F), PartPose.offset(0F, 0F, 7F));
        PartDefinition dorsalFin = bodyFront.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(46, 20).addBox(0F, -3F, 0F, 0F, 3F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -10F, 5F));
        PartDefinition secondDorsal = bodyMid.addOrReplaceChild("second_dorsal", CubeListBuilder.create().texOffs(0, 20).addBox(0F, -6F, 0F, 0F, 6F, 7F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -10F, 4F));
        PartDefinition analFin = bodyMid.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(14, 20).addBox(0F, 0F, 0F, 0F, 6F, 7F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 5F));
        PartDefinition tailFin = tailStalk.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -12F, 0F, 0F, 14F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 5F));
        PartDefinition pectoralRight = bodyFront.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(78, 20).addBox(-2F, 0F, 0F, 2F, 0F, 5F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-3.5F, -6F, 3F, 0F, 0.25F, -0.45F));
        PartDefinition pectoralLeft = bodyFront.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(78, 20).mirror().addBox(0F, 0F, 0F, 2F, 0F, 5F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(3.5F, -6F, 3F, 0F, -0.25F, 0.45F));
        PartDefinition pelvicRight = bodyFront.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(104, 20).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1F, -1F, 4F, 0F, 0.2F, -1.1F));
        PartDefinition pelvicLeft = bodyFront.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(104, 20).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1F, -1F, 4F, 0F, -0.2F, 1.1F));
        PartDefinition finletsTop1 = bodyBack.addOrReplaceChild("finlets_top_1", CubeListBuilder.create().texOffs(100, 20).addBox(0F, -1F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -9F, 5F));
        PartDefinition finletsTop2 = tailStalk.addOrReplaceChild("finlets_top_2", CubeListBuilder.create().texOffs(68, 20).addBox(0F, -1F, 0F, 0F, 1F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -7F, 0F));
        PartDefinition finletsBottom1 = bodyBack.addOrReplaceChild("finlets_bottom_1", CubeListBuilder.create().texOffs(112, 20).addBox(0F, 0F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 6F));
        PartDefinition finletsBottom2 = tailStalk.addOrReplaceChild("finlets_bottom_2", CubeListBuilder.create().texOffs(92, 20).addBox(0F, 0F, 0F, 0F, 1F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 0F));
        return LayerDefinition.create(mesh, 128, 64);
    }

    public static LayerDefinition sailfish() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 18).addBox(-2F, -6F, 0F, 4F, 6F, 8F), PartPose.offset(0F, 23F, -8F));
        PartDefinition head = bodyFront.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 32).addBox(-0.5F, -4F, -15F, 1F, 1F, 9F).texOffs(28, 42).addBox(-1F, -4F, -6F, 2F, 2F, 2F).texOffs(38, 32).addBox(-2F, -5F, -4F, 4F, 5F, 4F), PartPose.offset(0F, 0F, 0F));
        PartDefinition bodyMid = bodyFront.addOrReplaceChild("body_mid", CubeListBuilder.create().texOffs(24, 18).addBox(-2F, -6F, 0F, 4F, 6F, 7F), PartPose.offset(0F, 0F, 8F));
        PartDefinition bodyBack = bodyMid.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(20, 32).addBox(-1.5F, -5F, 0F, 3F, 4F, 6F), PartPose.offset(0F, 0F, 7F));
        PartDefinition tailStalk = bodyBack.addOrReplaceChild("tail_stalk", CubeListBuilder.create().texOffs(0, 42).addBox(-1.5F, -4F, 0F, 3F, 2F, 4F), PartPose.offset(0F, 0F, 6F));
        PartDefinition sail1 = bodyFront.addOrReplaceChild("sail_1", CubeListBuilder.create().texOffs(12, 0).addBox(0F, -9F, 0F, 0F, 9F, 8F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -6F, 0F));
        PartDefinition sail2 = bodyMid.addOrReplaceChild("sail_2", CubeListBuilder.create().texOffs(28, 0).addBox(0F, -9F, 0F, 0F, 9F, 7F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -6F, 0F));
        PartDefinition sail3 = bodyBack.addOrReplaceChild("sail_3", CubeListBuilder.create().texOffs(46, 18).addBox(0F, -6F, 0F, 0F, 6F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -5F, 0F));
        PartDefinition secondDorsal = tailStalk.addOrReplaceChild("second_dorsal", CubeListBuilder.create().texOffs(36, 42).addBox(0F, -1F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition analFin = bodyMid.addOrReplaceChild("anal_fin", CubeListBuilder.create().texOffs(54, 32).addBox(0F, 0F, 0F, 0F, 3F, 4F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition secondAnal = tailStalk.addOrReplaceChild("second_anal", CubeListBuilder.create().texOffs(40, 42).addBox(0F, 0F, 0F, 0F, 1F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 0F));
        PartDefinition tailFin = tailStalk.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -9F, 0F, 0F, 12F, 6F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition pectoralRight = bodyFront.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(14, 42).addBox(-2F, 0F, 0F, 2F, 0F, 5F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-2F, -2F, 0F, 0F, 0.3F, -0.6F));
        PartDefinition pectoralLeft = bodyFront.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(14, 42).mirror().addBox(0F, 0F, 0F, 2F, 0F, 5F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(2F, -2F, 0F, 0F, -0.3F, 0.6F));
        PartDefinition pelvicRight = bodyFront.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(62, 32).addBox(0F, 0F, 0F, 0F, 6F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.5F, 0F, 1F, 0.8F, 0F, 0F));
        PartDefinition pelvicLeft = bodyFront.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(62, 32).addBox(0F, 0F, 0F, 0F, 6F, 1F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.5F, 0F, 1F, 0.8F, 0F, 0F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition tarpon() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(16, 0).addBox(-2.5F, -10F, 0F, 5F, 10F, 9F), PartPose.offset(0F, 23F, -13F));
        PartDefinition head = bodyFront.addOrReplaceChild("head", CubeListBuilder.create().texOffs(24, 46).addBox(-2F, -8F, -9F, 4F, 4F, 3F).texOffs(42, 26).addBox(-2.5F, -9F, -6F, 5F, 7F, 3F).texOffs(44, 14).addBox(-2.5F, -10F, -3F, 5F, 9F, 3F), PartPose.offset(0F, 0F, 0F));
        PartDefinition bodyMid = bodyFront.addOrReplaceChild("body_mid", CubeListBuilder.create().texOffs(16, 19).addBox(-2.5F, -10F, 0F, 5F, 10F, 8F), PartPose.offset(0F, 0F, 9F));
        PartDefinition bodyBack = bodyMid.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(44, 0).addBox(-2F, -9F, 0F, 4F, 8F, 6F), PartPose.offset(0F, 0F, 8F));
        PartDefinition tailStalk = bodyBack.addOrReplaceChild("tail_stalk", CubeListBuilder.create().texOffs(24, 37).addBox(-1.5F, -7F, 0F, 3F, 5F, 4F), PartPose.offset(0F, 0F, 6F));
        PartDefinition dorsalFin = bodyMid.addOrReplaceChild("dorsal_fin", CubeListBuilder.create().texOffs(0, 37).addBox(0F, -5F, 0F, 0F, 5F, 12F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -10F, 1F));
        PartDefinition analFin1 = bodyMid.addOrReplaceChild("anal_fin_1", CubeListBuilder.create().texOffs(38, 37).addBox(0F, 0F, 0F, 0F, 1F, 1F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 7F));
        PartDefinition analFin2 = bodyBack.addOrReplaceChild("anal_fin_2", CubeListBuilder.create().texOffs(42, 36).addBox(0F, 0F, 0F, 0F, 5F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 0F));
        PartDefinition tailFin = tailStalk.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 0).addBox(0F, -12F, 0F, 0F, 17F, 8F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 0F, 4F));
        PartDefinition pectoralRight = bodyFront.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(52, 36).addBox(-2F, 0F, 0F, 2F, 0F, 4F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-2.5F, -1F, 0F, 0F, 0.3F, -0.7F));
        PartDefinition pectoralLeft = bodyFront.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(52, 36).mirror().addBox(0F, 0F, 0F, 2F, 0F, 4F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(2.5F, -1F, 0F, 0F, -0.3F, 0.7F));
        PartDefinition pelvicRight = bodyMid.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(52, 44).addBox(-2F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.2F, 0F, 0F, 0F, 0.2F, -1.1F));
        PartDefinition pelvicLeft = bodyMid.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(52, 44).mirror().addBox(0F, 0F, 0F, 2F, 0F, 3F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.2F, 0F, 0F, 0F, -0.2F, 1.1F));
        PartDefinition jaw = head.addOrReplaceChild("jaw", CubeListBuilder.create().texOffs(52, 40).addBox(-1.5F, -1F, -3F, 3F, 1F, 3F), PartPose.offset(0F, -3F, -5F));
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition barracuda() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(52, 16).addBox(-1F, -2F, 0F, 2F, 1F, 1F).texOffs(38, 16).addBox(-1F, -2F, 1F, 2F, 2F, 1F).texOffs(16, 16).addBox(-1.5F, -3F, 2F, 3F, 3F, 2F), PartPose.offset(0F, 23F, -15F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 16).addBox(-1.5F, -4F, -2F, 3F, 4F, 2F), PartPose.offset(0F, 23F, -9F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -4F, 0F, 3F, 4F, 12F), PartPose.offset(0F, 23F, -9F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(40, 0).addBox(-1F, -4F, 0F, 2F, 3F, 7F), PartPose.offset(0F, 23F, 3F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(30, 0).addBox(0F, -4.5F, 0F, 0F, 9F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2.5F, 7F));
        PartDefinition dorsal = bodyBack.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(26, 16).addBox(0F, -3F, 0F, 0F, 3F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 1F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(30, 16).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -1F, 1F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(34, 16).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -5F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(34, 16).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -5F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(44, 16).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-1.5F, 22F, -9F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(44, 16).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(1.5F, 22F, -9F, 0F, 0F, 0.7854F));
        PartDefinition dorsalFront = root.addOrReplaceChild("dorsal_front", CubeListBuilder.create().texOffs(10, 16).addBox(0F, -3F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, 19F, -5F));
        return LayerDefinition.create(mesh, 64, 32);
    }

    public static LayerDefinition alligatorGar() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition snout = root.addOrReplaceChild("snout", CubeListBuilder.create().texOffs(18, 28).addBox(-1.5F, -3F, 0F, 3F, 2F, 2F).texOffs(6, 28).addBox(-2F, -3F, 2F, 4F, 3F, 2F).texOffs(46, 16).addBox(-2F, -4F, 4F, 4F, 4F, 2F), PartPose.offset(0F, 23F, -21F));
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create().texOffs(30, 16).addBox(-2F, -5F, -4F, 4F, 5F, 4F), PartPose.offset(0F, 23F, -11F));
        PartDefinition bodyFront = root.addOrReplaceChild("body_front", CubeListBuilder.create().texOffs(0, 0).addBox(-2F, -6F, 0F, 4F, 6F, 10F), PartPose.offset(0F, 23F, -11F));
        PartDefinition bodyMid = root.addOrReplaceChild("body_mid", CubeListBuilder.create().texOffs(28, 0).addBox(-2F, -6F, 0F, 4F, 6F, 10F), PartPose.offset(0F, 23F, -1F));
        PartDefinition bodyBack = root.addOrReplaceChild("body_back", CubeListBuilder.create().texOffs(10, 16).addBox(-1.5F, -6F, 0F, 3F, 4F, 7F), PartPose.offset(0F, 23F, 9F));
        PartDefinition tailFin = bodyBack.addOrReplaceChild("tail_fin", CubeListBuilder.create().texOffs(0, 16).addBox(0F, -3.5F, 0F, 0F, 7F, 5F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -4F, 7F));
        PartDefinition dorsal = bodyBack.addOrReplaceChild("dorsal", CubeListBuilder.create().texOffs(58, 16).addBox(0F, -3F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -6F, 3F));
        PartDefinition anal = bodyBack.addOrReplaceChild("anal", CubeListBuilder.create().texOffs(0, 28).addBox(0F, 0F, 0F, 0F, 3F, 3F, EnumSet.of(Direction.WEST)), PartPose.offset(0F, -2F, 2F));
        PartDefinition pelvicRight = root.addOrReplaceChild("pelvic_right", CubeListBuilder.create().texOffs(28, 28).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(-0.75F, 23F, -1F, 0F, 0F, 0.35F));
        PartDefinition pelvicLeft = root.addOrReplaceChild("pelvic_left", CubeListBuilder.create().texOffs(28, 28).addBox(0F, 0F, 0F, 0F, 2F, 2F, EnumSet.of(Direction.WEST)), PartPose.offsetAndRotation(0.75F, 23F, -1F, 0F, 0F, -0.35F));
        PartDefinition pectoralRight = root.addOrReplaceChild("pectoral_right", CubeListBuilder.create().texOffs(32, 28).addBox(-2F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)), PartPose.offsetAndRotation(-2F, 22F, -11F, 0F, 0F, -0.7854F));
        PartDefinition pectoralLeft = root.addOrReplaceChild("pectoral_left", CubeListBuilder.create().texOffs(32, 28).mirror().addBox(0F, 0F, 0F, 2F, 0F, 2F, EnumSet.of(Direction.DOWN)).mirror(false), PartPose.offsetAndRotation(2F, 22F, -11F, 0F, 0F, 0.7854F));
        return LayerDefinition.create(mesh, 64, 64);
    }
}
