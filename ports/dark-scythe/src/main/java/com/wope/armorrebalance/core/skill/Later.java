package com.wope.armorrebalance.core.skill;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;

public final class Later {
   private static final List<Later.Job> JOBS = new ArrayList<>();

   private Later() {
   }

   public static void in(ServerLevel l, int ticks, Runnable what) {
      if (ticks <= 0) {
         what.run();
      } else {
         JOBS.add(new Later.Job(l, l.getGameTime() + ticks, !Skills.unpaid() ? what : () -> Skills.unpaid(() -> {
            what.run();
            return true;
         })));
      }
   }
   public static void tick(ServerLevel l) {
      if (!JOBS.isEmpty()) {
         List<Later.Job> due = new ArrayList<>();
         JOBS.removeIf(j -> j.level == l && l.getGameTime() >= j.at && due.add(j));

         for (Later.Job j : due) {
            j.what.run();
         }
      }
   }
   public static void stopped() {
      JOBS.clear();
   }

   private record Job(ServerLevel level, long at, Runnable what) {
   }
}
