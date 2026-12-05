---
status: done
task: Raise shallow Country Roads crossings and slope the banks
branch: shared checkout
started: 2026-12-04
owns:
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/countryroads/RoadGradeMixin.java
  - kingdoms/src/main/java/com/jaymoskingdoms/mixin/countryroads/RoadBankMixin.java
  - kingdoms/src/main/resources/jaymoskingdoms.countryroads.mixins.json
---
# Shallow road crossings

Andy showed a road below the waterline beside a stone bridge. Grade shallow crossings along the road plan, support the path, and taper the submerged shoulders into the bed.

Clean isolated Kingdoms build passed. Standalone checks passed for ramps across chunk boundaries, protected bridge spans, both canvas height conventions, and water over supported gravel banks. No game run or deployment.
