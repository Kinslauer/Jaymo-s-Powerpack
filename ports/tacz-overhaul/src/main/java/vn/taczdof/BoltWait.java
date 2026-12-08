package vn.taczdof;

final class BoltWait {
   private boolean seen;
   private boolean done;

   boolean update(boolean var1, boolean var2) {
      if (this.done) {
         return false;
      } else if (var1) {
         this.seen = true;
         return false;
      } else if (this.seen && var2) {
         this.done = true;
         return true;
      } else {
         return false;
      }
   }
}
