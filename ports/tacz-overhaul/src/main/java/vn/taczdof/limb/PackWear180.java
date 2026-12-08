package vn.taczdof.limb;

final class PackWear180 {
   static String category(String var0, String var1) {
      return switch (var1) {
         case "tacz:fn_evolys", "tacz:m249", "tacz:minigun", "tacz:pkm", "tacz:rpk", "k16:k16", "rfp:6p41bp", "rfp:lwmmg", "rfp:m249_t", "rfp:mg43", "rfp:reapr", "rfp:rpl20", "suffuse:pkp", "cib:mg3", "cib:mini", "cib:negev", "cib:pkp", "cib:qjb201", "cib:qjb951", "cib:qjy201", "cib:qjy88", "cib:qjz171", "cib:type11", "cib:type73", "cibs:qjb201_sf2403" -> "mg";
         case "rcp:mk19", "rfp:dshkm", "rfp:m2hb" -> "hmg";
         case "tacz:m320", "tacz:rpg7", "rcp:at4", "rcp:rpg26", "suffuse:aiyasinrpg", "suffuse:m203", "suffuse:m79", "suffuse:pf98a", "suffuse:qlu11", "cib:dprkrpg", "cib:dzj08", "cib:qlu11" -> "heavy";
         default -> var0;
      };
   }

   static int units(int var0, String var1) {
      return "hmg".equals(var1) ? 20 : var0;
   }
}
